package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.MoveCost;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;

/**
 * Чем ИИ занимает рабочих: какую клетку и чем улучшать. Выгода улучшения — разница урожая клетки
 * с ним и без него, как её считают правила ({@link CityRules#food(World, int, int)} и соседние):
 * всё, что правила делают с урожаем (рельеф, ресурс, позже — форма правления), учтено само.
 * Разница переводится в цену весами города, которому клетка достанется ({@link YieldWeights}), и
 * делится на срок — дорогу до клетки и саму работу.
 *
 * <p>Сверх урожая ценятся дороги между своими городами и к ресурсам: по ним ходят юниты.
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
     */
    public record Weights(int idlePercent, int link, int searchTurns) {

        public static final Weights DEFAULT = new Weights(40, 5, 6);
    }

    /** Что рабочему делать: работа и клетка, на которой её делать. */
    public record Task(int tile, Job job) {
    }

    /** Работы, которые ИИ делает ради урожая и дорог; крепости — дело военного ИИ. */
    private static final Job[] JOBS = {Job.IRRIGATION, Job.MINE, Job.ROAD};

    private final World world;
    private final int player;
    private final Weights weights;
    private final WorldMap map;
    private final GridTopology grid;
    /** Свой город, который может обрабатывать клетку, или {@link World#NONE}. */
    private final short[] servedBy;
    /** Клетки, на которых не хватает дороги между своими городами или к ресурсу. */
    private final long[] wantsRoad;
    /** Клетки, которыми уже занят или к которым идёт другой рабочий. */
    private final long[] taken;

    public WorkerPlanner(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        this(world, player, Weights.DEFAULT, pathfinder, scratch);
    }

    public WorkerPlanner(World world, int player, Weights weights, Pathfinder pathfinder,
                         Pathfinder.Scratch scratch) {
        this.world = world;
        this.player = player;
        this.weights = weights;
        this.map = world.map();
        this.grid = map.grid();
        int tiles = grid.tileCount();
        this.servedBy = new short[tiles];
        this.wantsRoad = Bits.create(tiles);
        this.taken = Bits.create(tiles);
        Arrays.fill(servedBy, (short) World.NONE);
        int[] area = new int[CityRules.MAX_WORK_AREA];
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != player) {
                continue;
            }
            int count = CityRules.workArea(world, world.cityTile(city), area);
            for (int i = 0; i < count; i++) {
                // Клетку, которую обрабатывают, держит тот, кто обрабатывает; ничью — первый из городов.
                int worker = world.tileWorker(area[i]);
                if (worker == city || worker == World.NONE && servedBy[area[i]] == World.NONE) {
                    servedBy[area[i]] = (short) city;
                }
            }
        }
        planRoads(pathfinder, scratch);
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player) {
                continue;
            }
            if (world.unitJob(unit) != 0) {
                Bits.set(taken, world.unitTile(unit));
            } else if (world.unitOrder(unit) == UnitOrder.GO_TO.ordinal() && isWorker(world, unit)) {
                Bits.set(taken, world.unitGoal(unit));
            }
        }
    }

    /** Умеет ли юнит хоть одну из работ, которыми распоряжается этот планировщик. */
    public static boolean isWorker(World world, int unit) {
        for (Job job : JOBS) {
            if (world.unitDef(unit).tags().contains(job.tag())) {
                return true;
            }
        }
        return false;
    }

    /** Клетка занята рабочим: остальным она больше не предлагается. */
    public void reserve(int tile) {
        Bits.set(taken, tile);
    }

    /**
     * Отмечает клетки, где нужна дорога: путь от каждого своего города к ближайшему из основанных
     * раньше него (так сеть получается связной и без лишних петель) и от ресурсов к их городу.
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
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != player) {
                continue;
            }
            int nearest = World.NONE;
            for (int other = 0; other < city; other++) {
                if (world.cityOwner(other) == player && (nearest == World.NONE
                        || grid.distance(world.cityTile(city), world.cityTile(other))
                        < grid.distance(world.cityTile(city), world.cityTile(nearest)))) {
                    nearest = other;
                }
            }
            if (nearest != World.NONE) {
                mark(pathfinder.findPath(world.cityTile(city), world.cityTile(nearest), cost, 1, scratch));
            }
        }
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ResourceDef resource = map.resourceAt(tile);
            int city = world.tileBorderCity(tile);
            if (resource != null && resource.kind() != ResourceDef.Kind.BONUS && world.tileOwner(tile) == player
                    && city != World.NONE && world.cityAt(tile) == World.NONE && !map.isWater(tile)) {
                mark(pathfinder.findPath(tile, world.cityTile(city), cost, 1, scratch));
            }
        }
    }

    private void mark(int[] path) {
        for (int tile : path) {
            if (!WorkRules.has(world, tile, Job.ROAD)) {
                Bits.set(wantsRoad, tile);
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
        int full = world.unitDef(unit).moves() * world.moveScale();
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
                int done = world.tileJob(tile) == job.stored() ? world.tileJobProgress(tile) : 0;
                int work = Math.max(1, (WorkRules.bucket(world, tile, job) - done + rate - 1) / rate);
                long score = value * 100L / (Reach.turns(world, unit, reach.cost(tile)) + work);
                // Работы и клетки перебираются в постоянном порядке: при равенстве остаётся первая.
                if (score > bestScore) {
                    bestScore = score;
                    bestTile = tile;
                    bestJob = job;
                }
            }
        }
        return bestJob == null ? null : new Task(bestTile, bestJob);
    }

    /** Можно ли сделать работу на клетке — то же, что спросит {@link WorkRules#canWork}, но без юнита на ней. */
    private boolean doable(int tile, Job job) {
        int owner = world.tileOwner(tile);
        return (owner == player || owner == World.NONE && Bits.get(wantsRoad, tile))
                && WorkRules.suits(world, tile, job) && !WorkRules.has(world, tile, job)
                && (job != Job.IRRIGATION || WorkRules.hasWaterSource(world, tile));
    }

    /**
     * Цена улучшения клетки в сотых: прибавка урожая в весах города, которому клетка достанется, плюс
     * цена нужной дороги. Отрицательная — улучшение вытеснит то, что нужнее.
     */
    public int value(int tile, Job job) {
        // В сотых, чтобы доля для необрабатываемой клетки не съедала малые прибавки.
        int value = job == Job.ROAD && Bits.get(wantsRoad, tile) ? 100 * weights.link() : 0;
        int city = servedBy[tile];
        if (city == World.NONE) {
            return value;
        }
        int before = world.tileImprovements(tile);
        int after = job.addTo(before);
        int gain = YieldWeights.value(YieldWeights.of(world, city),
                CityRules.food(world, tile, after) - CityRules.food(world, tile, before),
                CityRules.shields(world, tile, after) - CityRules.shields(world, tile, before),
                CityRules.commerce(world, tile, after) - CityRules.commerce(world, tile, before));
        // Клетка, на которой никто не стоит, даст урожай не сразу: когда город вырастет.
        return value + gain * (world.tileWorker(tile) == city ? 100 : weights.idlePercent());
    }
}
