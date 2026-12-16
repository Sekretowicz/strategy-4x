package dev.game4x.core.mechanics;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Работы рабочих по правилам Civ3: дорога, железная дорога, шахта, орошение, крепость. У работы есть объём в «базовых ходах
 * рабочего», умноженный на цену входа на клетку; рабочий, занятый работой, в конце каждого хода
 * вкладывает в неё свою норму, несколько рабочих на клетке складываются. Когда объём набран, на
 * клетке остаётся улучшение, а рабочие свободны; лишний вклад пропадает.
 *
 * <p>Улучшение прибавляет клетке урожай: орошение — еду, шахта — щиты, дорога — торговлю; сколько
 * именно, записано у верхнего слоя рельефа, и ноль значит «здесь так нельзя». Шахта и орошение
 * на одной клетке не уживаются: новое заменяет старое. Крепость урожая не даёт — она прибавляет
 * защиту ({@link CombatRules}) и ставится на любой суше. Железная дорога кладётся только поверх дороги
 * и требует ресурсов (в Civ3 — железа и угля), дошедших хотя бы до одного города владельца; шаг по ней
 * ничего не стоит ({@link UnitMovement#stepCost}), шахте и орошению на той же клетке она прибавляет урожай.
 * Под городом владельца, до которого эти ресурсы дошли, она появляется сама. Что у работы своего (метка, урожай, поле
 * записи улучшений клетки — улучшения одного поля вытесняют друг друга), записано в {@link Job}.
 *
 * <p>Вырубка леса и расчистка джунглей и болот снимают покров клетки ({@link TerrainDef#clearedBy}: какая работа какой
 * покров снимает); за вырубку ближайший город владельца рабочего получает щиты ({@link JobDef#shields}).
 *
 * <p>На клетке разом идёт до {@link Job#SLOTS} работ — по одной на место ({@link Job#slot}): разные рабочие строят
 * дорогу и шахту одновременно, а шахта, начатая на месте орошения, его вытесняет — вложенное в орошение пропадает.
 */
public final class WorkRules {

    /** Метки типа юнита: какие работы он умеет; те же, что {@link Job#tag()}. */
    /** С этого начинаются метки всех работ: по нему узнаётся рабочий. */
    public static final String TAG_PREFIX = "work_";
    public static final String TAG_ROAD = "work_road";
    public static final String TAG_MINE = "work_mine";
    public static final String TAG_IRRIGATION = "work_irrigation";
    public static final String TAG_FORTRESS = "work_fortress";
    public static final String TAG_COLONY = "work_colony";
    public static final String TAG_RAILROAD = "work_railroad";
    public static final String TAG_AIRFIELD = "work_airfield";
    public static final String TAG_CLEAR_FOREST = "work_clear_forest";
    public static final String TAG_CLEAR_WETLANDS = "work_clear_wetlands";

    /** Почему юнит не может взяться за работу; {@link #OK} — может. */
    public enum Work {
        OK,
        /** Такого юнита нет. */
        NO_UNIT,
        /** Юнит этого не умеет или такой работы нет в правилах. */
        CANNOT,
        /** Владелец не знает нужной технологии. */
        NO_TECH,
        /** В этом ходу очков движения не осталось. */
        NO_MOVES,
        /** Здесь так нельзя: вода, город или рельеф не тот. */
        TERRAIN,
        /** Это улучшение на клетке уже есть. */
        DONE,
        /** Орошать не от чего: рядом нет ни реки, ни озера, ни орошённой клетки. */
        NO_WATER,
        /** Ни до одного города владельца не дошли ресурсы, нужные работе. */
        NO_RESOURCE,
        /** Железную дорогу кладут поверх дороги, а её здесь нет. */
        NO_ROAD,
        /** Клетка в чужих границах: аэродром ставят на своей или ничьей земле. */
        FOREIGN
    }

    private WorkRules() {
    }

    /** Сколько урожая улучшение прибавило бы клетке; ноль — урожая оно здесь не даёт. */
    public static int bonus(World world, int tile, Job job) {
        TerrainDef terrain = world.map().terrainAt(tile);
        return switch (job.yield()) {
            case COMMERCE -> terrain.roadCommerce();
            case SHIELDS -> terrain.mineShields();
            case FOOD -> terrain.irrigationFood();
            case NONE -> 0;
        };
    }

    /**
     * Годится ли клетка для улучшения: суша без города; улучшение ради урожая — только там, где
     * рельеф этот урожай даёт.
     */
    public static boolean suits(World world, int tile, Job job) {
        if (world.map().isWater(tile) || world.cityAt(tile) != World.NONE) {
            return false;
        }
        if (job == Job.COLONY) {
            // Колония — только на ничьей клетке с ресурсом, который есть смысл везти: не бонусным.
            ResourceDef resource = world.map().resourceAt(tile);
            return resource != null && resource.kind() != ResourceDef.Kind.BONUS
                    && world.tileOwner(tile) == World.NONE;
        }
        if (job.layer() == null) {
            // Снять можно только покров, который эта работа снимает.
            TerrainDef cover = world.map().coverAt(tile);
            return cover != null && cover.clearedBy() == job;
        }
        return job.yield() == Job.Yield.NONE || bonus(world, tile, job) > 0;
    }

    /** Есть ли на клетке улучшение. */
    public static boolean has(World world, int tile, Job job) {
        return job.in(world.tileImprovements(tile));
    }

    /**
     * Умеет ли юнит эту работу вообще, где бы он ни стоял: тип юнита её умеет, она есть в правилах,
     * владелец знает нужную технологию.
     */
    public static Work able(World world, int unit, Job job) {
        if (!world.units().exists(unit)) {
            return Work.NO_UNIT;
        }
        JobDef def = world.rules().job(job);
        if (def == null || !world.units().def(unit).tags().contains(job.tag())) {
            return Work.CANNOT;
        }
        int tech = world.techIndex(def.requiresTech());
        if (tech != World.NONE && !world.players().knows(world.units().owner(unit), tech)) {
            return Work.NO_TECH;
        }
        return supplied(world, world.units().owner(unit), job) ? Work.OK : Work.NO_RESOURCE;
    }

    /** Дошли ли ресурсы, нужные работе, все разом хотя бы до одного города игрока. */
    public static boolean supplied(World world, int player, Job job) {
        int[] needed = world.jobResources(job);
        if (needed.length == 0) {
            return true;
        }
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && supplied(world, city, needed)) {
                return true;
            }
        }
        return false;
    }

    private static boolean supplied(World world, int city, int[] needed) {
        for (int resource : needed) {
            if (!TradeRules.has(world, city, resource)) {
                return false;
            }
        }
        return true;
    }

    /** Может ли юнит прямо сейчас взяться за работу на клетке, где стоит. */
    public static Work canWork(World world, int unit, Job job) {
        Work able = able(world, unit, job);
        if (able != Work.OK) {
            return able;
        }
        int tile = world.units().tile(unit);
        if (!suits(world, tile, job)) {
            return Work.TERRAIN;
        }
        if (has(world, tile, job)) {
            return Work.DONE;
        }
        if (job == Job.IRRIGATION && !hasWaterSource(world, tile)) {
            return Work.NO_WATER;
        }
        if (job == Job.RAILROAD && !has(world, tile, Job.ROAD)) {
            return Work.NO_ROAD;
        }
        if (job == Job.AIRFIELD && world.tileOwner(tile) != World.NONE
                && world.tileOwner(tile) != world.units().owner(unit)) {
            return Work.FOREIGN;
        }
        if (world.units().moves(unit) <= 0) {
            return Work.NO_MOVES;
        }
        return Work.OK;
    }

    /**
     * Есть ли от чего оросить клетку: вдоль неё течёт река, либо через сторону с ней граничит
     * озеро, орошённая клетка или город, у которого самого есть река или озеро.
     */
    public static boolean hasWaterSource(World world, int tile) {
        WorldMap map = world.map();
        if (map.rivers().borders(tile)) {
            return true;
        }
        GridTopology grid = map.grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next == GridTopology.NO_TILE || grid.touchesAtCorner(d)) {
                continue;
            }
            if (world.freshWater(next) || has(world, next, Job.IRRIGATION)) {
                return true;
            }
            if (world.cityAt(next) != World.NONE && (map.rivers().borders(next) || touchesLake(world, next))) {
                return true;
            }
        }
        return false;
    }

    private static boolean touchesLake(World world, int tile) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && !grid.touchesAtCorner(d) && world.freshWater(next)) {
                return true;
            }
        }
        return false;
    }

    /** Объём работы на клетке: чем дороже вход на клетку, тем больше. */
    public static int bucket(World world, int tile, Job job) {
        JobDef def = world.rules().job(job);
        return def == null ? 0 : def.turns() * world.map().moveCost(tile);
    }

    /** Сколько работы юнит вкладывает за ход: трудолюбивые — в полтора раза больше. */
    public static int rate(World world, int unit) {
        CivDef civ = world.players().playerCiv(world.units().owner(unit));
        int rate = world.rules().workerRate();
        return civ != null && civ.traits().contains(CivDef.INDUSTRIOUS) ? rate * 3 / 2 : rate;
    }

    /** Сколько уже вложено в работу на клетке; 0 — она там не идёт. */
    public static int progress(World world, int tile, Job job) {
        return world.tileJob(tile, job.slot()) == job.stored() ? world.tileJobProgress(tile, job.slot()) : 0;
    }

    /**
     * Через сколько ходов работа на клетке будет закончена теми, кто ею сейчас занят.
     *
     * @return число ходов, не меньше одного; 0 — этой работой на клетке никто не занят
     */
    public static int turnsLeft(World world, int tile, Job job) {
        int rate = 0;
        if (world.tileJob(tile, job.slot()) == job.stored()) {
            for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
                rate += world.units().job(unit) == job.stored() ? rate(world, unit) : 0;
            }
        }
        return rate == 0 ? 0 : turns(bucket(world, tile, job) - progress(world, tile, job), rate);
    }

    /**
     * Через сколько ходов работа на клетке юнита будет закончена, если он за неё возьмётся (или продолжит её):
     * вместе с теми, кто ею там уже занят, и с тем, что в неё уже вложено.
     *
     * @return число ходов, не меньше одного
     */
    public static int turnsWith(World world, int unit, Job job) {
        int tile = world.units().tile(unit);
        int rate = rate(world, unit);
        if (world.tileJob(tile, job.slot()) == job.stored()) {
            for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
                rate += other != unit && world.units().job(other) == job.stored() ? rate(world, other) : 0;
            }
        }
        return turns(bucket(world, tile, job) - progress(world, tile, job), Math.max(1, rate));
    }

    private static int turns(int left, int rate) {
        return Math.max(1, (left + rate - 1) / rate);
    }

    /**
     * Юнит берётся за работу на своей клетке и в этом ходу больше не ходит. Если на том же месте клетки
     * ({@link Job#slot}) шла другая работа, она брошена: вложенное пропадает. Работы на других местах идут дальше.
     *
     * @return {@link Work#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Work start(World world, int unit, Job job) {
        Work verdict = canWork(world, unit, job);
        if (verdict != Work.OK) {
            return verdict;
        }
        int tile = world.units().tile(unit);
        if (world.tileJob(tile, job.slot()) != job.stored()) {
            world.setTileJob(tile, job.slot(), job.stored(), 0);
        }
        world.units().setJob(unit, job.stored());
        world.units().setMoves(unit, 0);
        // Взялся за работу сам — прежний приказ отменён; тянущий дорогу до цели продолжает его.
        if (world.units().order(unit) != UnitOrder.ROUTE.ordinal()) {
            world.units().setOrder(unit, 0, World.NONE, 0);
        }
        return Work.OK;
    }

    /**
     * Конец хода: занятые рабочие вкладывают свою норму; законченные работы оставляют улучшения или снимают
     * покров. Под городами, чей владелец уже умеет класть железную дорогу и чьи ресурсы для неё дошли до города,
     * дорога становится железной сама.
     */
    public static void endTurn(World world) {
        JobDef rail = world.rules().job(Job.RAILROAD);
        int railTech = rail == null ? World.NONE : world.techIndex(rail.requiresTech());
        for (int city = 0; rail != null && city < world.cities().count(); city++) {
            int tile = world.cities().tile(city);
            if (!has(world, tile, Job.RAILROAD)
                    && (railTech == World.NONE || world.players().knows(world.cities().owner(city), railTech))
                    && supplied(world, city, world.jobResources(Job.RAILROAD))) {
                world.setTileImprovements(tile, Job.RAILROAD.addTo(world.tileImprovements(tile)));
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().job(unit) == 0) {
                continue;
            }
            int tile = world.units().tile(unit);
            int slot = Job.of(world.units().job(unit)).slot();
            if (world.tileJob(tile, slot) == world.units().job(unit)) {
                world.setTileJob(tile, slot, world.units().job(unit), world.tileJobProgress(tile, slot) + rate(world, unit));
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().job(unit) == 0) {
                continue;
            }
            int tile = world.units().tile(unit);
            Job own = Job.of(world.units().job(unit));
            int slot = own.slot();
            int job = world.tileJob(tile, slot);
            if (job == world.units().job(unit) && own == Job.COLONY && world.tileOwner(tile) != World.NONE) {
                // Пока строилась колония, клетку забрали чьи-то границы, а в границах колонии не бывает
                // (CityBorders.claimBorders их сносит): работа пропадает, рабочий свободен.
                world.setTileJob(tile, slot, 0, 0);
            } else if (job == world.units().job(unit) && world.tileJobProgress(tile, slot) >= bucket(world, tile, own)) {
                if (own.layer() == null) {
                    clear(world, tile, own, world.units().owner(unit));
                } else {
                    complete(world, tile, own);
                }
                if (own == Job.COLONY) {
                    // Колонию основал этот рабочий: он уходит в неё.
                    world.colonies().add(tile, world.units().owner(unit));
                    world.removeUnit(unit);
                    continue;
                }
                if (own == Job.AIRFIELD) {
                    // Аэродром тоже забирает рабочего; колония на той же клетке уступает ему место.
                    dropColony(world, tile);
                    complete(world, tile, Job.AIRFIELD);
                    world.removeUnit(unit);
                    continue;
                }
            }
            // Работа на клетке кончилась или её сменили на другую — рабочий свободен.
            if (world.tileJob(tile, slot) != world.units().job(unit)) {
                world.units().setJob(unit, 0);
            }
        }
    }

    /**
     * Покров клетки снят: щиты работы ({@link JobDef#shields}) уходят ближайшему городу игрока, слушатель мира
     * узнаёт об этом.
     */
    private static void clear(World world, int tile, Job job, int player) {
        world.clearCover(tile);
        world.setTileJob(tile, job.slot(), 0, 0);
        int shields = world.rules().job(job).shields();
        int city = shields > 0 ? nearestCity(world, tile, player) : World.NONE;
        if (city != World.NONE) {
            world.cities().setShieldStock(city, world.cities().shieldStock(city) + shields);
        }
        world.events().coverCleared(tile, player, city, city == World.NONE ? 0 : shields);
    }

    /** Ближайший к клетке город игрока; из равноудалённых — с меньшим номером; {@link World#NONE} — городов нет. */
    public static int nearestCity(World world, int tile, int player) {
        GridTopology grid = world.map().grid();
        int best = World.NONE;
        int bestDistance = Integer.MAX_VALUE;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != player) {
                continue;
            }
            int distance = grid.distance(tile, world.cities().tile(city));
            if (distance < bestDistance) {
                best = city;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * Убирает колонию с клетки, если она там есть: клетка попала в чьи-то границы или в колонию
     * вошёл враг.
     *
     * @return была ли колония
     */
    static boolean dropColony(World world, int tile) {
        int colony = world.colonies().at(tile);
        if (colony == World.NONE) {
            return false;
        }
        world.colonies().remove(colony);
        if (Job.COLONY.in(world.tileImprovements(tile))) {
            world.setTileImprovements(tile, Job.COLONY.layer().clear(world.tileImprovements(tile)));
        }
        return true;
    }

    /** Юнит, вошедший в чужую колонию, уничтожает её. */
    static boolean overrun(World world, int unit) {
        int colony = world.colonies().at(world.units().tile(unit));
        return colony != World.NONE && world.colonies().owner(colony) != world.units().owner(unit)
                && dropColony(world, world.units().tile(unit));
    }

    private static void complete(World world, int tile, Job job) {
        world.setTileImprovements(tile, job.addTo(world.tileImprovements(tile)));
        world.setTileJob(tile, job.slot(), 0, 0);
    }
}
