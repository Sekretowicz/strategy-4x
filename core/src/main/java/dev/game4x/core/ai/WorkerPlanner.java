package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.MoveCost;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.mechanics.WorkRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;

/**
 * Чем ИИ занимает рабочих: какую клетку и чем улучшать. Выгода улучшения — разница урожая клетки
 * с ним и без него, как её считают правила ({@link CityYield#food(World, int, int)} и соседние):
 * всё, что правила делают с урожаем (рельеф, ресурс, позже — форма правления), учтено само.
 * Разница переводится в цену весами города, которому клетка достанется ({@link YieldWeights}), и
 * делится на срок — дорогу до клетки и саму работу.
 *
 * <p>Сверх урожая ценятся дороги между своими городами и к ресурсам: по ним ходят юниты.
 *
 * <p>Рабочие берегутся: клетки рядом с враждебными бойцами не берутся, а когда на материках игрока много
 * варваров ({@link WorkerNeed#barbariansMany}), рабочие не выходят за его границы.
 *
 * <p>Один экземпляр — на один ход одного игрока: он помнит, какие клетки уже заняты другими
 * рабочими ({@link #reserve}).
 */
public final class WorkerPlanner {

    /**
     * Числа выбора работы.
     *
     * @param idlePercent  сколько от своей выгоды стоит улучшение клетки, которую город может
     *                     обрабатывать, но сейчас не обрабатывает
     * @param link         цена дороги на клетке, которой не хватает на пути между своими городами
     *                     или от города к ресурсу; соизмерима с ценой урожая в {@link YieldWeights}
     * @param searchTurns  дальше стольких ходов пути рабочий работу не ищет
     * @param luxuryLink   цена дороги на клетке, которой не хватает, чтобы до города дошёл ресурс,
     *                     какого у игрока ещё нет: для роскоши это довольные жители во всех городах сети
     * @param colony       цена колонии на таком ресурсе вне границ
     * @param colonyRange  дальше стольких шагов от своих городов колоний не ставят
     * @param colonyCitiesPercent колонии ставит только держава, у которой городов больше стольких процентов от
     *                     оптимального числа ({@code GameRules.optimalCities}): раньше рабочий, ушедший в
     *                     колонию, — потеря, которую маленькие города не возместят ({@link WorkerNeed#priority})
     */
    public record Weights(int idlePercent, int link, int searchTurns, int luxuryLink, int colony, int colonyRange,
                          int colonyCitiesPercent) {

        public static final Weights DEFAULT = new Weights(40, 5, 6, 16, 20, 6, 25);
    }

    /** Что рабочему делать: работа, клетка, на которой её делать, и выгода в расчёте на ход ({@link #choose}). */
    public record Task(int tile, Job job, long score) {
    }

    /** Работы, которые ИИ делает ради урожая, дорог и ресурсов; крепости — дело военного ИИ. */
    private static final Job[] JOBS = {Job.IRRIGATION, Job.MINE, Job.ROAD, Job.COLONY, Job.RAILROAD};

    private final World world;
    private final int player;
    private final Weights weights;
    private final WorldMap map;
    private final GridTopology grid;
    /** Свой город, который может обрабатывать клетку, или {@link World#NONE}. */
    private final short[] servedBy;
    /** Клетки, на которых не хватает дороги между своими городами или к ресурсу. */
    private final long[] wantsRoad;
    /** Из них те, чья дорога приведёт в сеть ресурс, какого у игрока ещё нет. */
    private final long[] wantsResourceRoad;
    /** Ресурсы, уже дошедшие хоть до одного города игрока: бит на вид. */
    private final long[] supplied;
    /** Клетки, которыми уже занят или к которым идёт другой рабочий. */
    private final long[] taken;
    /** Клетки, куда рабочих не посылать: {@link #danger}. */
    private final long[] danger;
    /** Риск плена по клеткам в процентах ({@link #danger(World, int, Reach, int[])}); {@code null} — не учитывать. */
    private final int[] risk;
    /** Варваров на материках игрока много: за свои границы рабочие не выходят ({@link WorkerNeed}). */
    private final boolean stayInside;
    /** Городов у игрока уже достаточно, чтобы отдавать рабочих в колонии ({@link Weights#colonyCitiesPercent}). */
    private final boolean colonies;

    public WorkerPlanner(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        this(world, player, Weights.DEFAULT, new int[world.map().grid().tileCount()], pathfinder, scratch);
    }

    private WorkerPlanner(World world, int player, Weights weights, int[] risk, Pathfinder pathfinder,
                          Pathfinder.Scratch scratch) {
        this(world, player, weights, danger(world, player, new Reach(world.map().grid()), risk), risk, pathfinder,
                scratch);
    }

    /**
     * @param danger клетки, куда рабочих не посылать, — {@link #danger}
     * @param risk   риск плена по клеткам, в процентах, — {@link #danger(World, int, Reach, int[])}; {@code null} — не
     *               учитывать
     */
    public WorkerPlanner(World world, int player, long[] danger, int[] risk, Pathfinder pathfinder,
                         Pathfinder.Scratch scratch) {
        this(world, player, Weights.DEFAULT, danger, risk, pathfinder, scratch);
    }

    public WorkerPlanner(World world, int player, Weights weights, long[] danger, int[] risk, Pathfinder pathfinder,
                         Pathfinder.Scratch scratch) {
        this.world = world;
        this.player = player;
        this.weights = weights;
        this.map = world.map();
        this.grid = map.grid();
        int tiles = grid.tileCount();
        this.servedBy = new short[tiles];
        this.wantsRoad = Bits.create(tiles);
        this.wantsResourceRoad = Bits.create(tiles);
        this.supplied = Bits.create(Math.max(1, map.resourceTypes().size()));
        for (int city = 0; city < world.cities().count(); city++) {
            for (int resource = 0; world.cities().owner(city) == player && resource < map.resourceTypes().size();
                    resource++) {
                if (TradeRules.has(world, city, resource)) {
                    Bits.set(supplied, resource);
                }
            }
        }
        this.taken = Bits.create(tiles);
        Arrays.fill(servedBy, (short) World.NONE);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != player) {
                continue;
            }
            int count = CityWorkers.workArea(world, world.cities().tile(city), area);
            for (int i = 0; i < count; i++) {
                // Клетку, которую обрабатывают, держит тот, кто обрабатывает; ничью — первый из городов.
                int worker = world.tileWorker(area[i]);
                if (worker == city || worker == World.NONE && servedBy[area[i]] == World.NONE) {
                    servedBy[area[i]] = (short) city;
                }
            }
        }
        WorkerNeed.Weights need = WorkerNeed.Weights.DEFAULT;
        this.stayInside = WorkerNeed.barbariansMany(world, player, need);
        this.colonies = 100L * world.cityCountOf(player)
                > (long) world.rules().optimalCities() * weights.colonyCitiesPercent();
        this.danger = danger;
        this.risk = risk;
        planRoads(pathfinder, scratch);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player) {
                continue;
            }
            if (world.units().job(unit) != 0) {
                Bits.set(taken, world.units().tile(unit));
            } else if (world.units().order(unit) == UnitOrder.GO_TO.ordinal() && isWorker(world, unit)) {
                Bits.set(taken, world.units().goal(unit));
            }
        }
    }

    /**
     * Нужен ли игроку ресурс этой клетки: это роскошь, ни до одного его города ещё не дошедшая.
     * Стратегические ресурсы правилам пока не нужны, и ИИ ради них не старается.
     */
    private boolean missing(int tile) {
        int resource = map.resourceIndex(tile);
        return resource != WorldMap.NO_TYPE && map.resourceTypes().get(resource).kind() == ResourceDef.Kind.LUXURY
                && !Bits.get(supplied, resource);
    }

    /** Ближайший свой город к клетке или {@link World#NONE}. */
    private int nearestCity(int tile) {
        int nearest = World.NONE;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && (nearest == World.NONE
                    || grid.distance(tile, world.cities().tile(city)) < grid.distance(tile, world.cities().tile(nearest)))) {
                nearest = city;
            }
        }
        return nearest;
    }

    /** Умеет ли юнит хоть одну из работ, которыми распоряжается этот планировщик. */
    public static boolean isWorker(World world, int unit) {
        for (Job job : JOBS) {
            if (world.units().def(unit).tags().contains(job.tag())) {
                return true;
            }
        }
        return false;
    }

    /** Враждебный рабочим юнит: сухопутный боец того, с кем игрок воюет (варвары — всегда). */
    static boolean hostile(World world, int player, int unit) {
        return world.units().exists(unit) && world.units().owner(unit) != player && world.units().land(unit)
                && world.units().def(unit).attack() > 0
                && dev.game4x.core.diplomacy.DiplomacyRules.atWar(world, player, world.units().owner(unit));
    }

    /**
     * Клетки, куда рабочих игрока не посылать, — {@link #danger(World, int, Reach, int[])} без риска по клеткам.
     */
    public static long[] danger(World world, int player, Reach reach) {
        return danger(world, player, reach, null);
    }

    /**
     * Клетки, куда рабочих игрока не посылать, и риск плена на остальных.
     *
     * <p>Варвары охотятся на рабочих ({@link BarbarianAi}): опасно всё не дальше
     * {@code WorkerNeed.Weights.dangerRadius} шагов от варвара, а от тех, кто до рабочих дотянется за ход, — всё, куда
     * он за ход дойдёт и ударит, с учётом дорог (по дороге варвар проходит втрое дальше).
     *
     * <p>Войска держав, с которыми война, берут рабочих в плен, но отбить пленного может тот, кто за ход дотянется до
     * клетки. Риск клетки — {@code угроза / (угроза + отпор)}: сумма атаки вражеских бойцов, которые за ход
     * дойдут до неё и ударят, против той же суммы своих. Запрет — только где угроза есть, а отпора нет. Раньше
     * опасным было всё в двух шагах от врага и в его разливе за ход: у Китая в «WWII in the Pacific» это была вся
     * обрабатываемая земля, и его рабочие 50 ходов простояли в городах.
     *
     * <p>Разлив ({@link Reach}) — только от бойцов, которые дотянутся до клеток, где рабочие могут работать: иначе
     * тысячи юнитов войны стоили бы по разливу каждый.
     *
     * @param risk куда записать риск плена по клеткам, в процентах; {@code null} — не нужен
     */
    public static long[] danger(World world, int player, Reach reach, int[] risk) {
        GridTopology grid = world.map().grid();
        long[] danger = Bits.create(grid.tileCount());
        int radius = WorkerNeed.Weights.DEFAULT.dangerRadius();
        int[] around = new int[(2 * radius + 1) * (2 * radius + 1)];
        int[] workers = new int[16];
        int workerCount = 0;
        // Сколько клеток рабочий пройдёт за ход по дорогам: враг опасен и там, куда рабочий только собирается.
        int stride = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && isWorker(world, unit)) {
                if (workerCount == workers.length) {
                    workers = Arrays.copyOf(workers, workerCount * 2);
                }
                workers[workerCount++] = world.units().tile(unit);
                stride = Math.max(stride, world.units().def(unit).moves() * world.moveScale());
            }
        }
        if (risk != null) {
            Arrays.fill(risk, 0);
        }
        // Работу рабочий ищет на столько ходов пути: дальше риск не нужен.
        int search = stride * Weights.DEFAULT.searchTurns();
        long[] threat = null;
        long[] guard = null;
        // Чей удар уже прибавлен к клетке: номер юнита; клетка, достигнутая с разных сторон, считается раз.
        int[] counted = null;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!hostile(world, player, unit)) {
                continue;
            }
            int tile = world.units().tile(unit);
            int full = world.units().def(unit).moves() * world.moveScale();
            if (world.units().owner(unit) == world.barbarianPlayer()) {
                int count = grid.area(tile, radius, around);
                for (int i = 0; i < count; i++) {
                    Bits.set(danger, around[i]);
                }
                if (near(grid, tile, full + 1 + stride, workers, workerCount)) {
                    strikes(world, unit, reach, danger, null, null);
                }
            } else if (near(grid, tile, full + 1 + search, workers, workerCount)) {
                if (threat == null) {
                    threat = new long[grid.tileCount()];
                    counted = new int[grid.tileCount()];
                    Arrays.fill(counted, World.NONE);
                }
                strikes(world, unit, reach, null, threat, counted);
            }
        }
        if (threat == null) {
            return danger;
        }
        guard = new long[grid.tileCount()];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().land(unit)
                    && world.units().def(unit).attack() > 0 && !isWorker(world, unit)
                    && near(grid, world.units().tile(unit), world.units().def(unit).moves() * world.moveScale() + 1 + search,
                    workers, workerCount)) {
                strikes(world, unit, reach, null, guard, counted);
            }
        }
        for (int tile = 0; tile < threat.length; tile++) {
            if (threat[tile] > 0 && guard[tile] == 0) {
                Bits.set(danger, tile);
            }
            if (risk != null && threat[tile] > 0) {
                risk[tile] = (int) (threat[tile] * 100 / (threat[tile] + guard[tile]));
            }
        }
        return danger;
    }

    /** Не дальше ли {@code range} шагов клетка хоть от одного из рабочих. */
    private static boolean near(GridTopology grid, int tile, int range, int[] workers, int count) {
        for (int i = 0; i < count; i++) {
            if (grid.distance(tile, workers[i]) <= range) {
                return true;
            }
        }
        return false;
    }

    /**
     * Куда боец за ход дойдёт и ударит: клетки разлива и их соседи. Отмечает их в {@code marks} или прибавляет к ним
     * его атаку в {@code power} — по разу на клетку ({@code counted} помнит, чей удар уже прибавлен).
     */
    private static void strikes(World world, int unit, Reach reach, long[] marks, long[] power, int[] counted) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int attack = power == null ? 0 : CombatRules.attackPower(world, unit);
        // С остатком очков шаг делается всё равно: опасна клетка, достигнутая хоть с одним мелким очком, и соседи её.
        reach.flood(world, unit, world.units().def(unit).moves() * world.moveScale() - 1);
        for (int i = 0; i < reach.count(); i++) {
            int reached = reach.tile(i);
            mark(marks, power, counted, unit, reached, attack);
            for (int d = 0; d < directions; d++) {
                int next = neighbors[reached * directions + d];
                if (next != GridTopology.NO_TILE) {
                    mark(marks, power, counted, unit, next, attack);
                }
            }
        }
    }

    private static void mark(long[] marks, long[] power, int[] counted, int unit, int tile, int attack) {
        if (marks != null) {
            Bits.set(marks, tile);
        } else if (counted[tile] != unit) {
            counted[tile] = unit;
            power[tile] += attack;
        }
    }

    /** Клетка занята рабочим: остальным она больше не предлагается. */
    public void reserve(int tile) {
        Bits.set(taken, tile);
    }

    /** Занята ли клетка рабочим ({@link #reserve}). */
    public boolean taken(int tile) {
        return Bits.get(taken, tile);
    }

    /**
     * Отмечает клетки, где нужна дорога: путь от каждого своего города к ближайшему из основанных
     * раньше него (так сеть получается связной и без лишних петель), от ресурсов к их городу и от
     * своих колоний к ближайшему городу. Дорога к ресурсу, какого у игрока ещё нет, отмечена особо.
     */
    private void planRoads(Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (world.rules().job(Job.ROAD) == null) {
            return;
        }
        // Дорогу ведём по суше и не через чужую землю; готовая дорога почти ничего не стоит.
        MoveCost cost = (from, to) -> {
            int owner = world.tileOwner(to);
            if (map.isWater(to) || map.impassable(to) || owner != World.NONE && owner != player) {
                return MoveCost.IMPASSABLE;
            }
            return WorkRules.has(world, to, Job.ROAD) ? 1 : 2 + 2 * map.moveCost(to);
        };
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != player) {
                continue;
            }
            int nearest = World.NONE;
            for (int other = 0; other < city; other++) {
                if (world.cities().owner(other) == player && (nearest == World.NONE
                        || grid.distance(world.cities().tile(city), world.cities().tile(other))
                        < grid.distance(world.cities().tile(city), world.cities().tile(nearest)))) {
                    nearest = other;
                }
            }
            if (nearest != World.NONE) {
                mark(pathfinder.findPath(world.cities().tile(city), world.cities().tile(nearest), cost, 1, scratch));
            }
        }
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ResourceDef resource = map.resourceAt(tile);
            int city = world.tileBorderCity(tile);
            if (resource != null && resource.kind() != ResourceDef.Kind.BONUS && world.tileOwner(tile) == player
                    && city != World.NONE && world.cityAt(tile) == World.NONE && !map.isWater(tile)) {
                mark(pathfinder.findPath(tile, world.cities().tile(city), cost, 1, scratch), missing(tile));
            }
        }
        for (int colony = 0; colony < world.colonies().count(); colony++) {
            int tile = world.colonies().tile(colony);
            int city = world.colonies().owner(colony) == player ? nearestCity(tile) : World.NONE;
            if (city != World.NONE) {
                mark(pathfinder.findPath(tile, world.cities().tile(city), cost, 1, scratch), missing(tile));
            }
        }
    }

    private void mark(int[] path) {
        mark(path, false);
    }

    private void mark(int[] path, boolean resource) {
        for (int tile : path) {
            // Колонии дорога на своей клетке не нужна: она сама себе дорога.
            if (!WorkRules.has(world, tile, Job.ROAD) && world.colonies().at(tile) == World.NONE) {
                Bits.set(wantsRoad, tile);
                if (resource) {
                    Bits.set(wantsResourceRoad, tile);
                }
            }
        }
    }

    /**
     * Лучшая работа для рабочего в пределах досягаемости: наибольшая выгода в расчёте на ход.
     *
     * @param reach рабочая память разлива этого потока
     * @return работа и клетка (может быть та, где юнит стоит) или {@code null}, если делать нечего
     */
    public Task choose(int unit, Reach reach) {
        int full = world.units().def(unit).moves() * world.moveScale();
        reach.flood(world, unit, weights.searchTurns() * full);
        int rate = WorkRules.rate(world, unit);
        int bestTile = GridTopology.NO_TILE;
        Job bestJob = null;
        long bestScore = 0;
        for (Job job : JOBS) {
            if (WorkRules.able(world, unit, job) != WorkRules.Work.OK) {
                continue;
            }
            for (int i = 0; i < reach.count(); i++) {
                int tile = reach.tile(i);
                if (Bits.get(taken, tile) || !doable(tile, job)) {
                    continue;
                }
                int value = value(tile, job);
                if (value <= 0) {
                    continue;
                }
                int done = WorkRules.progress(world, tile, job);
                int work = Math.max(1, (WorkRules.bucket(world, tile, job) - done + rate - 1) / rate);
                long score = value * 100L / (Reach.turns(world, unit, reach.cost(tile)) + work);
                // Рабочего могут взять в плен: выгода — лишь с той долей, с какой он уцелеет.
                score = risk == null ? score : score * (100 - risk[tile]) / 100;
                // Работы и клетки перебираются в постоянном порядке: при равенстве остаётся первая.
                if (score > bestScore) {
                    bestScore = score;
                    bestTile = tile;
                    bestJob = job;
                }
            }
        }
        return bestJob == null ? null : new Task(bestTile, bestJob, bestScore);
    }

    /**
     * Сколько шагов от клетки до ближайшего враждебного бойца ({@link #hostile}); {@link Integer#MAX_VALUE} — их нет.
     * Перебор всех юнитов: звать только для немногих клеток.
     */
    public static int hostileDistance(World world, int player, int tile) {
        GridTopology grid = world.map().grid();
        int nearest = Integer.MAX_VALUE;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (hostile(world, player, unit)) {
                nearest = Math.min(nearest, grid.distance(tile, world.units().tile(unit)));
            }
        }
        return nearest;
    }

    /** Клетки, куда рабочих не посылать ({@link #danger}); общие с планировщиком, не менять. */
    public long[] danger() {
        return danger;
    }

    /** Можно ли сделать работу на клетке — то же, что спросит {@link WorkRules#canWork}, но без юнита на ней. */
    private boolean doable(int tile, Job job) {
        int owner = world.tileOwner(tile);
        // Рядом враг — не туда; при многих варварах — ничего за своими границами, даже колоний и дорог к роскоши.
        if (Bits.get(danger, tile) || stayInside && owner != player) {
            return false;
        }
        if (job == Job.COLONY) {
            // Колония — на ничьём ресурсе, какого у игрока нет, не слишком далеко от своих городов.
            // Ближайший город ищется перебором городов, поэтому спрашивается последним: клеток с нужным ресурсом мало.
            if (!colonies || !missing(tile) || !WorkRules.suits(world, tile, job)
                    || WorkRules.has(world, tile, job)) {
                return false;
            }
            int city = nearestCity(tile);
            return city != World.NONE && grid.distance(tile, world.cities().tile(city)) <= weights.colonyRange();
        }
        return (owner == player || owner == World.NONE && Bits.get(wantsRoad, tile))
                && WorkRules.suits(world, tile, job) && !WorkRules.has(world, tile, job)
                && (job != Job.IRRIGATION || WorkRules.hasWaterSource(world, tile))
                && (job != Job.RAILROAD || WorkRules.has(world, tile, Job.ROAD));
    }

    /**
     * Цена улучшения клетки в сотых: прибавка урожая в весах города, которому клетка достанется, плюс
     * цена нужной дороги. Отрицательная — улучшение вытеснит то, что нужнее.
     */
    public int value(int tile, Job job) {
        if (job == Job.COLONY) {
            return 100 * weights.colony();
        }
        // В сотых, чтобы доля для необрабатываемой клетки не съедала малые прибавки.
        int value = job != Job.ROAD || !Bits.get(wantsRoad, tile) ? 0
                : 100 * (Bits.get(wantsResourceRoad, tile) ? weights.luxuryLink() : weights.link());
        int city = servedBy[tile];
        if (city == World.NONE) {
            return value;
        }
        int before = world.tileImprovements(tile);
        int after = job.addTo(before);
        int food = CityYield.food(world, tile, after) - CityYield.food(world, tile, before);
        int shields = CityYield.shields(world, tile, after) - CityYield.shields(world, tile, before);
        int commerce = CityYield.commerce(world, tile, after) - CityYield.commerce(world, tile, before);
        int gain = YieldWeights.value(YieldWeights.of(world, city), food, shields, commerce);
        // Возделанное заменяется, только если замена выгодна и по постоянным весам: веса города меняются с ним
        // (упёрся в предел роста — щиты дороже еды), и рабочие перекапывали одни и те же луга туда-обратно, шахту
        // на орошение и обратно («Napoleonic Europe»: половина рабочих Пруссии к 30-му ходу).
        if (job.layer() == Job.Layer.FIELD && Job.Layer.FIELD.of(before) != 0
                && YieldWeights.value(YieldWeights.BALANCED, food, shields, commerce) <= 0) {
            gain = Math.min(gain, 0);
        }
        // Клетка, на которой никто не стоит, даст урожай не сразу: когда город вырастет.
        return value + gain * (world.tileWorker(tile) == city ? 100 : weights.idlePercent());
    }
}
