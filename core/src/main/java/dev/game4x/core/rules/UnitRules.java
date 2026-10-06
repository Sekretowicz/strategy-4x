package dev.game4x.core.rules;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.path.MoveCost;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Правила юнитов: куда юнит может шагнуть, сколько это стоит, как он основывает город, и что
 * происходит в конце хода. На клетку с чужими юнитами зайти нельзя — на неё нападают
 * ({@link CombatRules}); чужой город без защитников сухопутный боевой юнит занимает, просто войдя.
 *
 * <p>Проверки — чистые функции от состояния мира; мир меняют {@link #move}, {@link #moveToward},
 * {@link #foundCity} и {@link #endTurn}, вызывать их можно только последовательно.
 */
public final class UnitRules {

    /** Юнит ходит по воде, а не по суше. */
    public static final String TAG_SEA = "sea";
    /** Юнит летает: рельеф ему не мешает. */
    public static final String TAG_AIR = "air";
    /** Юнит умеет основать город, исчезая при этом. */
    public static final String TAG_FOUNDS_CITY = "founds_city";

    /**
     * Юнита можно строить в городах. Пока технологий нет, метку ставит тот, кто готовит данные:
     * импорт Civ3 — тем, кому в оригинале не нужна технология. Появятся технологии — метку сменит
     * требование.
     */
    public static final String TAG_BUILDABLE = "buildable";

    /** Почему юнит не может сделать шаг; {@link #OK} — может. */
    public enum Move {
        OK,
        /** Такого юнита нет. */
        NO_UNIT,
        /** Клетка не соседняя. */
        NOT_ADJACENT,
        /** В этом ходу очков движения не осталось. */
        NO_MOVES,
        /** Рельеф не для этого юнита: вода для сухопутного, суша для корабля, непроходимое. */
        TERRAIN,
        /** На клетке чужие юниты или чужой город, который этот юнит занять не может. */
        FOREIGN
    }

    private UnitRules() {
    }

    /**
     * Может ли юнит вообще стоять на клетке, без оглядки на расстояние и очки движения.
     * Корабль может зайти в свой город на берегу. Чужой город без юнитов открыт для того, кто
     * способен его занять, см. {@link #canCapture}.
     */
    public static Move canStand(World world, int unit, int tile) {
        WorldMap map = world.map();
        UnitDef def = world.unitDef(unit);
        int owner = world.unitOwner(unit);
        int city = world.cityAt(tile);
        if (city != World.NONE && world.cityOwner(city) != owner && !canCapture(world, unit, tile)) {
            return Move.FOREIGN;
        }
        if (!def.tags().contains(TAG_AIR)) {
            boolean sea = def.tags().contains(TAG_SEA);
            boolean ownCity = city != World.NONE && world.cityOwner(city) == owner;
            if (map.isWater(tile) != sea && !(sea && ownCity) || !sea && map.impassable(tile)) {
                return Move.TERRAIN;
            }
        }
        int other = world.firstUnitAt(tile);
        if (other != World.NONE && world.unitOwner(other) != owner) {
            return Move.FOREIGN;
        }
        return Move.OK;
    }

    /**
     * Может ли юнит занять город на клетке: город чужой, юнитов в нём нет, а сам юнит —
     * сухопутный и умеет нападать.
     */
    public static boolean canCapture(World world, int unit, int tile) {
        int city = world.cityAt(tile);
        UnitDef def = world.unitDef(unit);
        return city != World.NONE && world.cityOwner(city) != world.unitOwner(unit)
                && world.firstUnitAt(tile) == World.NONE && def.attack() > 0
                && !def.tags().contains(TAG_SEA) && !def.tags().contains(TAG_AIR);
    }

    /** Может ли юнит прямо сейчас шагнуть на соседнюю клетку. */
    public static Move canMove(World world, int unit, int tile) {
        if (!world.unitExists(unit)) {
            return Move.NO_UNIT;
        }
        if (world.map().grid().distance(world.unitTile(unit), tile) != 1) {
            return Move.NOT_ADJACENT;
        }
        if (world.unitMoves(unit) <= 0) {
            return Move.NO_MOVES;
        }
        return canStand(world, unit, tile);
    }

    /**
     * Шаг на соседнюю клетку. Стоит столько очков движения, сколько стоит вход на клетку; если
     * очков осталось меньше, шаг всё равно делается и забирает остаток — как в Civ3. Шаг в чужой
     * город без защитников занимает его.
     *
     * @return {@link Move#OK}, если юнит шагнул; иначе причина отказа, и ничего не меняется
     */
    public static Move move(World world, int unit, int tile) {
        Move verdict = canMove(world, unit, tile);
        if (verdict == Move.OK) {
            if (canCapture(world, unit, tile)) {
                CityRules.capture(world, world.cityAt(tile), world.unitOwner(unit));
            }
            int cost = stepCost(world, unit, world.unitTile(unit), tile);
            world.setUnitTile(unit, tile);
            world.setUnitMoves(unit, Math.max(0, world.unitMoves(unit) - cost));
            // Ушёл с клетки — работу на ней бросил.
            world.setUnitJob(unit, 0);
        }
        return verdict;
    }

    /** Сколько мелких очков движения стоит юниту шаг с клетки, где он стоит, на соседнюю. */
    public static int stepCost(World world, int unit, int tile) {
        return stepCost(world, unit, world.unitTile(unit), tile);
    }

    /**
     * Сколько мелких очков движения ({@link World#moveScale()} в одном обычном) стоит юниту шаг
     * с клетки на соседнюю. Летающим и кораблям рельеф не важен. Сухопутному шаг по дороге — когда
     * дорога или город есть на обеих клетках — стоит одно мелкое очко, каким бы ни был рельеф.
     */
    public static int stepCost(World world, int unit, int from, int tile) {
        UnitDef def = world.unitDef(unit);
        int scale = world.moveScale();
        if (def.tags().contains(TAG_AIR) || def.tags().contains(TAG_SEA)) {
            return scale;
        }
        if (scale > 1 && hasRoad(world, from) && hasRoad(world, tile)) {
            return 1;
        }
        return world.map().moveCost(tile) * scale;
    }

    /** Клетка с дорогой; город — тоже дорога. */
    private static boolean hasRoad(World world, int tile) {
        return WorkRules.has(world, tile, Job.ROAD) || world.cityAt(tile) != World.NONE;
    }

    /**
     * Ведёт юнита к цели кратчайшим путём, пока в этом ходу хватает очков движения.
     *
     * @param scratch рабочая память поиска пути этого потока
     * @return сколько шагов сделано; 0 — пути нет, юнит уже на месте или ходить ему нечем
     */
    public static int moveToward(World world, int unit, int goal, Pathfinder pathfinder,
                                 Pathfinder.Scratch scratch) {
        if (!world.unitExists(unit) || world.unitTile(unit) == goal) {
            return 0;
        }
        int[] path = path(world, unit, goal, pathfinder, scratch);
        int steps = 0;
        for (int i = 1; i < path.length && move(world, unit, path[i]) == Move.OK; i++) {
            steps++;
        }
        return steps;
    }

    /** Кратчайший путь юнита до цели, включая клетку, где он стоит; пустой — пути нет. */
    public static int[] path(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        MoveCost cost = (from, to) -> canStand(world, unit, to) == Move.OK ? stepCost(world, unit, from, to)
                : MoveCost.IMPASSABLE;
        return pathfinder.findPath(world.unitTile(unit), goal, cost, 1, scratch);
    }

    /**
     * Юнит пропускает ход: остаётся на месте и в этом ходу больше не ходит.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean skipTurn(World world, int unit) {
        if (!world.unitExists(unit)) {
            return false;
        }
        world.setUnitMoves(unit, 0);
        return true;
    }

    /**
     * Игрок распускает юнита: тот исчезает насовсем.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean disband(World world, int unit) {
        if (!world.unitExists(unit)) {
            return false;
        }
        world.removeUnit(unit);
        return true;
    }

    /** Может ли юнит основать город там, где стоит. */
    public static CityRules.FoundCity canFoundCity(World world, int unit) {
        if (!world.unitExists(unit) || !world.unitDef(unit).tags().contains(TAG_FOUNDS_CITY)) {
            return CityRules.FoundCity.UNKNOWN_PLAYER;
        }
        return CityRules.canFound(world, world.unitOwner(unit), world.unitTile(unit));
    }

    /**
     * Поселенец основывает город на своей клетке и исчезает.
     *
     * @return номер нового города или {@link World#NONE}, если основать нельзя
     */
    public static int foundCity(World world, int unit, String name) {
        if (canFoundCity(world, unit) != CityRules.FoundCity.OK) {
            return World.NONE;
        }
        int city = CityRules.found(world, world.unitOwner(unit), world.unitTile(unit), name);
        world.removeUnit(unit);
        return city;
    }

    /**
     * Конец хода для всего мира: города растут или голодают и строят, игроки получают налоги и колбы, юниты лечатся и получают
     * очки движения на следующий ход. Пока все игроки ходят одновременно, отдельных очередей нет.
     */
    public static void endTurn(World world) {
        for (int city = 0; city < world.cityCount(); city++) {
            CityRules.endTurn(world, city);
        }
        for (int player = 0; player < world.playerCount(); player++) {
            ResearchRules.endTurn(world, player);
        }
        WorkRules.endTurn(world);
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit)) {
                UnitDef def = world.unitDef(unit);
                // Юнит, простоявший весь ход на месте, лечится.
                int full = world.unitMaxHitPoints(unit);
                if (world.unitMoves(unit) == def.moves() * world.moveScale() && world.unitHitPoints(unit) < full) {
                    world.setUnitHitPoints(unit,
                            Math.min(full, world.unitHitPoints(unit) + world.rules().healPerTurn()));
                }
                world.setUnitMoves(unit, def.moves() * world.moveScale());
            }
        }
        world.advanceTurn();
    }

    /**
     * Следующий после данного юнит игрока, которому в этом ходу ещё есть чем ходить и который
     * не занят работой.
     *
     * @param after юнит, с которого начинать перебор, или {@link World#NONE}
     * @return номер юнита или {@link World#NONE}, если все уже сходили
     */
    public static int nextUnitToMove(World world, int player, int after) {
        int slots = world.unitSlots();
        for (int i = 1; i <= slots; i++) {
            int unit = Math.floorMod(after + i, Math.max(1, slots));
            if (world.unitExists(unit) && world.unitOwner(unit) == player && world.unitMoves(unit) > 0
                    && world.unitJob(unit) == 0) {
                return unit;
            }
        }
        return World.NONE;
    }
}
