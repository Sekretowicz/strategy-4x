package dev.game4x.core.rules;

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
 * ничего не стоит ({@link UnitRules#stepCost}), шахте и орошению на той же клетке она прибавляет урожай.
 * Под городом владельца, до которого эти ресурсы дошли, она появляется сама. Что у работы своего (метка, урожай, поле
 * записи улучшений клетки — улучшения одного поля вытесняют друг друга), записано в {@link Job}.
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
        if (!world.unitExists(unit)) {
            return Work.NO_UNIT;
        }
        JobDef def = world.rules().job(job);
        if (def == null || !world.unitDef(unit).tags().contains(job.tag())) {
            return Work.CANNOT;
        }
        int tech = world.techIndex(def.requiresTech());
        if (tech != World.NONE && !world.knows(world.unitOwner(unit), tech)) {
            return Work.NO_TECH;
        }
        return supplied(world, world.unitOwner(unit), job) ? Work.OK : Work.NO_RESOURCE;
    }

    /** Дошли ли ресурсы, нужные работе, все разом хотя бы до одного города игрока. */
    public static boolean supplied(World world, int player, Job job) {
        int[] needed = world.jobResources(job);
        if (needed.length == 0) {
            return true;
        }
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player && supplied(world, city, needed)) {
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
        int tile = world.unitTile(unit);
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
                && world.tileOwner(tile) != world.unitOwner(unit)) {
            return Work.FOREIGN;
        }
        if (world.unitMoves(unit) <= 0) {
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
        CivDef civ = world.playerCiv(world.unitOwner(unit));
        int rate = world.rules().workerRate();
        return civ != null && civ.traits().contains(CivDef.INDUSTRIOUS) ? rate * 3 / 2 : rate;
    }

    /**
     * Через сколько ходов работа на клетке будет закончена теми, кто ею сейчас занят.
     *
     * @return число ходов, не меньше одного; 0 — на клетке никто не работает
     */
    public static int turnsLeft(World world, int tile) {
        int job = world.tileJob(tile);
        if (job == 0) {
            return 0;
        }
        int rate = 0;
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            rate += world.unitJob(unit) == job ? rate(world, unit) : 0;
        }
        if (rate == 0) {
            return 0;
        }
        int left = bucket(world, tile, Job.of(job)) - world.tileJobProgress(tile);
        return Math.max(1, (left + rate - 1) / rate);
    }

    /**
     * Юнит берётся за работу на своей клетке и в этом ходу больше не ходит. Если на клетке шла
     * другая работа, она брошена: вложенное пропадает.
     *
     * @return {@link Work#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Work start(World world, int unit, Job job) {
        Work verdict = canWork(world, unit, job);
        if (verdict != Work.OK) {
            return verdict;
        }
        int tile = world.unitTile(unit);
        if (world.tileJob(tile) != job.stored()) {
            world.setTileJob(tile, job.stored(), 0);
        }
        world.setUnitJob(unit, job.stored());
        world.setUnitMoves(unit, 0);
        // Взялся за работу сам — прежний приказ отменён; тянущий дорогу до цели продолжает его.
        if (world.unitOrder(unit) != UnitOrder.ROUTE.ordinal()) {
            world.setUnitOrder(unit, 0, World.NONE, 0);
        }
        return Work.OK;
    }

    /**
     * Конец хода: занятые рабочие вкладывают свою норму; законченные работы оставляют улучшения. Под
     * городами, чей владелец уже умеет класть железную дорогу и чьи ресурсы для неё дошли до города,
     * дорога становится железной сама.
     */
    public static void endTurn(World world) {
        JobDef rail = world.rules().job(Job.RAILROAD);
        int railTech = rail == null ? World.NONE : world.techIndex(rail.requiresTech());
        for (int city = 0; rail != null && city < world.cityCount(); city++) {
            int tile = world.cityTile(city);
            if (!has(world, tile, Job.RAILROAD)
                    && (railTech == World.NONE || world.knows(world.cityOwner(city), railTech))
                    && supplied(world, city, world.jobResources(Job.RAILROAD))) {
                world.setTileImprovements(tile, Job.RAILROAD.addTo(world.tileImprovements(tile)));
            }
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitJob(unit) == 0) {
                continue;
            }
            int tile = world.unitTile(unit);
            if (world.tileJob(tile) == world.unitJob(unit)) {
                world.setTileJob(tile, world.tileJob(tile), world.tileJobProgress(tile) + rate(world, unit));
            }
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitJob(unit) == 0) {
                continue;
            }
            int tile = world.unitTile(unit);
            int job = world.tileJob(tile);
            if (job == world.unitJob(unit) && job == Job.COLONY.stored() && world.tileOwner(tile) != World.NONE) {
                // Пока строилась колония, клетку забрали чьи-то границы, а в границах колонии не бывает
                // (CityRules.claimBorders их сносит): работа пропадает, рабочий свободен.
                world.setTileJob(tile, 0, 0);
            } else if (job == world.unitJob(unit)
                    && world.tileJobProgress(tile) >= bucket(world, tile, Job.of(job))) {
                complete(world, tile, Job.of(job));
                if (job == Job.COLONY.stored()) {
                    // Колонию основал этот рабочий: он уходит в неё.
                    world.addColony(tile, world.unitOwner(unit));
                    world.removeUnit(unit);
                    continue;
                }
                if (job == Job.AIRFIELD.stored()) {
                    // Аэродром тоже забирает рабочего; колония на той же клетке уступает ему место.
                    dropColony(world, tile);
                    complete(world, tile, Job.AIRFIELD);
                    world.removeUnit(unit);
                    continue;
                }
            }
            // Работа на клетке кончилась или её сменили на другую — рабочий свободен.
            if (world.tileJob(tile) != world.unitJob(unit)) {
                world.setUnitJob(unit, 0);
            }
        }
    }

    /**
     * Убирает колонию с клетки, если она там есть: клетка попала в чьи-то границы или в колонию
     * вошёл враг.
     *
     * @return была ли колония
     */
    static boolean dropColony(World world, int tile) {
        int colony = world.colonyAt(tile);
        if (colony == World.NONE) {
            return false;
        }
        world.removeColony(colony);
        if (Job.COLONY.in(world.tileImprovements(tile))) {
            world.setTileImprovements(tile, Job.COLONY.layer().clear(world.tileImprovements(tile)));
        }
        return true;
    }

    /** Юнит, вошедший в чужую колонию, уничтожает её. */
    static boolean overrun(World world, int unit) {
        int colony = world.colonyAt(world.unitTile(unit));
        return colony != World.NONE && world.colonyOwner(colony) != world.unitOwner(unit)
                && dropColony(world, world.unitTile(unit));
    }

    private static void complete(World world, int tile, Job job) {
        world.setTileImprovements(tile, job.addTo(world.tileImprovements(tile)));
        world.setTileJob(tile, 0, 0);
    }
}
