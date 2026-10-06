package dev.game4x.core.rules;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Работы рабочих по правилам Civ3: дорога, шахта, орошение. У работы есть объём в «базовых ходах
 * рабочего», умноженный на цену входа на клетку; рабочий, занятый работой, в конце каждого хода
 * вкладывает в неё свою норму, несколько рабочих на клетке складываются. Когда объём набран, на
 * клетке остаётся улучшение, а рабочие свободны; лишний вклад пропадает.
 *
 * <p>Улучшение прибавляет клетке урожай: орошение — еду, шахта — щиты, дорога — торговлю; сколько
 * именно, записано у верхнего слоя рельефа, и ноль значит «здесь так нельзя». Шахта и орошение
 * на одной клетке не уживаются: новое заменяет старое.
 */
public final class WorkRules {

    /** Метки типа юнита: какие работы он умеет. */
    public static final String TAG_ROAD = "work_road";
    public static final String TAG_MINE = "work_mine";
    public static final String TAG_IRRIGATION = "work_irrigation";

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
        NO_WATER
    }

    private WorkRules() {
    }

    private static String tag(Job job) {
        return switch (job) {
            case ROAD -> TAG_ROAD;
            case MINE -> TAG_MINE;
            case IRRIGATION -> TAG_IRRIGATION;
        };
    }

    /** Сколько урожая улучшение прибавило бы клетке; ноль — на этом рельефе его не сделать. */
    public static int bonus(World world, int tile, Job job) {
        TerrainDef terrain = world.map().terrainAt(tile);
        return switch (job) {
            case ROAD -> terrain.roadCommerce();
            case MINE -> terrain.mineShields();
            case IRRIGATION -> terrain.irrigationFood();
        };
    }

    /** Есть ли на клетке улучшение. */
    public static boolean has(World world, int tile, Job job) {
        return (world.tileImprovements(tile) & job.bit()) != 0;
    }

    /** Может ли юнит прямо сейчас взяться за работу на клетке, где стоит. */
    public static Work canWork(World world, int unit, Job job) {
        if (!world.unitExists(unit)) {
            return Work.NO_UNIT;
        }
        JobDef def = world.rules().job(job);
        if (def == null || !world.unitDef(unit).tags().contains(tag(job))) {
            return Work.CANNOT;
        }
        int tech = world.techIndex(def.requiresTech());
        if (tech != World.NONE && !world.knows(world.unitOwner(unit), tech)) {
            return Work.NO_TECH;
        }
        int tile = world.unitTile(unit);
        WorldMap map = world.map();
        if (map.isWater(tile) || world.cityAt(tile) != World.NONE || bonus(world, tile, job) <= 0) {
            return Work.TERRAIN;
        }
        if (has(world, tile, job)) {
            return Work.DONE;
        }
        if (job == Job.IRRIGATION && !hasWaterSource(world, tile)) {
            return Work.NO_WATER;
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
        int left = bucket(world, tile, Job.values()[job - 1]) - world.tileJobProgress(tile);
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
        if (world.tileJob(tile) != job.ordinal() + 1) {
            world.setTileJob(tile, job.ordinal() + 1, 0);
        }
        world.setUnitJob(unit, job.ordinal() + 1);
        world.setUnitMoves(unit, 0);
        return Work.OK;
    }

    /** Конец хода: занятые рабочие вкладывают свою норму; законченные работы оставляют улучшения. */
    public static void endTurn(World world) {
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
            if (job == world.unitJob(unit)
                    && world.tileJobProgress(tile) >= bucket(world, tile, Job.values()[job - 1])) {
                complete(world, tile, Job.values()[job - 1]);
            }
            // Работа на клетке кончилась или её сменили на другую — рабочий свободен.
            if (world.tileJob(tile) != world.unitJob(unit)) {
                world.setUnitJob(unit, 0);
            }
        }
    }

    private static void complete(World world, int tile, Job job) {
        int mask = world.tileImprovements(tile) | job.bit();
        if (job == Job.MINE) {
            mask &= ~Job.IRRIGATION.bit();
        } else if (job == Job.IRRIGATION) {
            mask &= ~Job.MINE.bit();
        }
        world.setTileImprovements(tile, mask);
        world.setTileJob(tile, 0, 0);
    }
}
