package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.MoveCost;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Правила юнитов: шаг и его цена, путь до цели, движение по пути. Часть бывшего {@code UnitRules}.
 */
public final class UnitMovement {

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

    /**
     * Может ли юнит вообще стоять на клетке, без оглядки на расстояние и очки движения. Самолёт — только
     * на базе или на своём авианосце ({@link AirRules#canLand}).
     * Корабль может зайти в свой город на берегу. Чужой город без юнитов открыт для того, кто
     * способен его занять, см. {@link #canCapture}. Сухопутный может встать на воду, где его возьмёт
     * на борт свой корабль ({@link TransportRules#transportFor}).
     */
    public static Move canStand(World world, int unit, int tile) {
        WorldMap map = world.map();
        int owner = world.units().owner(unit);
        int city = world.cityAt(tile);
        if (city != World.NONE && world.cities().owner(city) != owner && !canCapture(world, unit, tile)) {
            return Move.FOREIGN;
        }
        if (world.units().air(unit)) {
            // Самолёт стоит только на базе (свой город, аэродром) или на своём авианосце (AirRules).
            return AirRules.canLand(world, unit, tile) ? Move.OK : Move.TERRAIN;
        }
        boolean sea = world.units().sea(unit);
        boolean ownCity = city != World.NONE && world.cities().owner(city) == owner;
        boolean boards = !sea && map.isWater(tile) && TransportRules.transportFor(world, unit, tile) != World.NONE;
        if (map.isWater(tile) != sea && !(sea && ownCity) && !boards || !sea && !boards && map.impassable(tile)) {
            return Move.TERRAIN;
        }
        int other = world.units().firstAt(tile);
        if (other != World.NONE && world.units().owner(other) != owner) {
            return Move.FOREIGN;
        }
        return Move.OK;
    }

    /**
     * Может ли юнит занять город на клетке: город чужой, юнитов в нём нет, а сам юнит —
     * сухопутный и умеет нападать. Варвары городов не занимают; не занять и город того, с кем мир
     * зафиксирован сценарием.
     */
    public static boolean canCapture(World world, int unit, int tile) {
        int city = world.cityAt(tile);
        UnitDef def = world.units().def(unit);
        return city != World.NONE && world.cities().owner(city) != world.units().owner(unit)
                && world.units().owner(unit) != world.barbarianPlayer()
                && !DiplomacyRules.lockedPeace(world, world.units().owner(unit), world.cities().owner(city))
                && world.units().firstAt(tile) == World.NONE && def.attack() > 0
                && world.units().land(unit);
    }

    /**
     * Занял бы юнит шагом на клетку город того, с кем мир ({@link #canCapture}): такой шаг объявляет войну. Пути и
     * походы по ним через такой город не идут — война мимоходом, по дороге к другой цели, не начинается; занять его
     * можно только шагом прямо в него или путём, который в нём кончается (но не приказом идти: тот исполняется вслепую).
     */
    public static boolean seizesInPeace(World world, int unit, int tile) {
        return canCapture(world, unit, tile)
                && !DiplomacyRules.atWar(world, world.units().owner(unit), world.cities().owner(world.cityAt(tile)));
    }

    /** Может ли юнит прямо сейчас шагнуть на соседнюю клетку. */
    public static Move canMove(World world, int unit, int tile) {
        if (!world.units().exists(unit)) {
            return Move.NO_UNIT;
        }
        if (world.map().grid().distance(world.units().tile(unit), tile) != 1) {
            return Move.NOT_ADJACENT;
        }
        if (world.units().moves(unit) <= 0) {
            return Move.NO_MOVES;
        }
        return canStand(world, unit, tile);
    }

    /**
     * Шаг на соседнюю клетку. Стоит столько очков движения, сколько стоит вход на клетку; если
     * очков осталось меньше, шаг всё равно делается и забирает остаток — как в Civ3. Шаг в чужой
     * город без защитников занимает его, шаг в лагерь варваров без защитников — разоряет лагерь.
     *
     * @return {@link Move#OK}, если юнит шагнул; иначе причина отказа, и ничего не меняется
     */
    public static Move move(World world, int unit, int tile) {
        Move verdict = canMove(world, unit, tile);
        if (verdict == Move.OK) {
            if (canCapture(world, unit, tile)) {
                // Захват города у того, с кем мир, — объявление войны.
                DiplomacyRules.provoke(world, world.units().owner(unit), world.cities().owner(world.cityAt(tile)));
                CityTransfer.capture(world, world.cityAt(tile), world.units().owner(unit));
            }
            int cost = stepCost(world, unit, world.units().tile(unit), tile);
            // Ушёл с клетки — работу на ней бросил; укрепившийся и часовой, сойдя с места, уже не они.
            world.units().setJob(unit, 0);
            int order = world.units().order(unit);
            if (order == UnitOrder.FORTIFY.ordinal() || order == UnitOrder.SENTRY.ordinal()) {
                UnitOrders.wake(world, unit);
            }
            // Корабль везёт груз с собой; сухопутный на воде садится на корабль, на суше — сходит.
            TransportRules.relocate(world, unit, tile);
            world.units().setMoves(unit, Math.max(0, world.units().moves(unit) - cost));
            BarbarianRules.disperse(world, unit);
            WorkRules.overrun(world, unit);
        }
        return verdict;
    }

    /**
     * Очки движения юнита в начале хода (мелкие): из типа, а кораблю — с прибавкой чудес владельца
     * ({@link Stat#SHIP_MOVES}: Магеллан, Великий маяк).
     */
    public static int fullMoves(World world, int unit) {
        UnitDef def = world.units().def(unit);
        int owner = world.units().owner(unit);
        int bonus = def.tags().contains(UnitTags.TAG_SEA) && owner < world.playerCount()
                ? BuildingRules.empireFlat(world, owner, Stat.SHIP_MOVES) : 0;
        return (def.moves() + bonus) * world.moveScale();
    }

    /**
     * На каком ходу, считая нынешний первым, юнит дойдёт до конца пути.
     *
     * @param path путь от клетки юнита, как его выдаёт {@link #path}
     * @return 1 — дойдёт в этом ходу; 0 — путь пуст
     */
    public static int turnsToReach(World world, int unit, int[] path) {
        if (path.length == 0) {
            return 0;
        }
        int full = fullMoves(world, unit);
        int moves = world.units().moves(unit);
        int turns = 1;
        for (int i = 1; i < path.length; i++) {
            if (moves <= 0) {
                turns++;
                moves = full;
            }
            moves -= stepCost(world, unit, path[i - 1], path[i]);
        }
        return turns;
    }

    /** Сколько мелких очков движения стоит юниту шаг с клетки, где он стоит, на соседнюю. */
    public static int stepCost(World world, int unit, int tile) {
        return stepCost(world, unit, world.units().tile(unit), tile);
    }

    /**
     * Сколько мелких очков движения ({@link World#moveScale()} в одном обычном) стоит юниту шаг
     * с клетки на соседнюю. Летающим и кораблям рельеф не важен. Сухопутному шаг по дороге — когда
     * дорога есть на обеих клетках (под городом она есть всегда) — стоит одно мелкое очко, каким бы
     * ни был рельеф, а по железной дороге — ничего: юнит едет по ней, пока у него осталось хоть одно
     * очко. Посадка на корабль (шаг на воду) стоит одно очко, высадка — как шаг на рельеф берега.
     */
    public static int stepCost(World world, int unit, int from, int tile) {
        int scale = world.moveScale();
        if (!world.units().land(unit) || world.map().isWater(tile)) {
            return scale;
        }
        if (WorkRules.has(world, from, Job.RAILROAD) && WorkRules.has(world, tile, Job.RAILROAD)) {
            return 0;
        }
        if (scale > 1 && WorkRules.has(world, from, Job.ROAD) && WorkRules.has(world, tile, Job.ROAD)) {
            return 1;
        }
        return world.map().moveCost(tile) * scale;
    }

    /**
     * Ведёт юнита по приказу идти: по пути, проложенному раньше, а заново — когда пути нет, он ведёт не
     * отсюда или не туда, или когда очередной шаг перекрыт (тогда — один раз за ход). Так юнит не ищет путь
     * каждый ход, но и не замечает новых дорог, пока идёт: как в Civ3.
     *
     * @return сколько шагов сделано
     */
    static int follow(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (world.units().tile(unit) == goal) {
            return 0;
        }
        int[] path = world.units().path(unit);
        int at = world.units().pathAt(unit);
        boolean fresh = false;
        if (path == null || at >= path.length || path[at] != world.units().tile(unit) || path[path.length - 1] != goal) {
            path = path(world, unit, goal, pathfinder, scratch);
            at = 0;
            fresh = true;
        }
        int steps = 0;
        while (at + 1 < path.length) {
            // Приказ идти исполняется в конце хода, без спроса: город того, с кем мир, он не занимает даже в конце
            // пути — к нему шли, когда он был своим или чужим с защитником (переход города, гарнизон ушёл).
            int next = path[at + 1];
            Move result = seizesInPeace(world, unit, next) ? Move.FOREIGN : move(world, unit, next);
            if (result == Move.OK) {
                at++;
                steps++;
            } else if (result == Move.NO_MOVES || fresh || !world.units().exists(unit)) {
                break;
            } else {
                // С тех пор как путь проложили, его перекрыли: ищем заново отсюда.
                path = path(world, unit, goal, pathfinder, scratch);
                at = 0;
                fresh = true;
            }
        }
        if (world.units().exists(unit)) {
            world.units().setPath(unit, path.length == 0 ? null : path, at);
        }
        return steps;
    }

    /**
     * Юнит идёт по готовому пути: клетка с номером 0 — та, где он стоит, — и дальше по порядку, пока шаги удаются,
     * но не дальше клетки с номером {@code last}. Так стопка идёт по пути, найденному один раз для всех.
     *
     * @return сколько шагов сделано
     */
    public static int moveAlong(World world, int unit, int[] path, int last) {
        if (!world.units().exists(unit) || path.length == 0 || path[0] != world.units().tile(unit)) {
            return 0;
        }
        int steps = 0;
        for (int i = 1; i <= last && i < path.length; i++) {
            if (i < path.length - 1 && seizesInPeace(world, unit, path[i]) || move(world, unit, path[i]) != Move.OK) {
                break;
            }
            steps++;
        }
        return steps;
    }

    /**
     * Ведёт юнита к цели кратчайшим путём, пока в этом ходу хватает очков движения.
     *
     * @param scratch рабочая память поиска пути этого потока
     * @return сколько шагов сделано; 0 — пути нет, юнит уже на месте или ходить ему нечем
     */
    public static int moveToward(World world, int unit, int goal, Pathfinder pathfinder,
                                 Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit) || world.units().tile(unit) == goal) {
            return 0;
        }
        int[] path = path(world, unit, goal, pathfinder, scratch);
        int steps = 0;
        for (int i = 1; i < path.length && move(world, unit, path[i]) == Move.OK; i++) {
            steps++;
        }
        return steps;
    }

    static final int[] NO_PATH = new int[0];

    /** Кратчайший путь юнита до цели, включая клетку, где он стоит; пустой — пути нет. */
    public static int[] path(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        // На саму цель не встать — пути нет; поиск понял бы это, лишь обойдя всё, куда можно дойти.
        if (goal != world.units().tile(unit) && canStand(world, unit, goal) != Move.OK) {
            return NO_PATH;
        }
        // Через город того, с кем мир, путь не идёт: шаг в него объявил бы войну (seizesInPeace).
        MoveCost cost = (from, to) -> canStand(world, unit, to) == Move.OK
                && (to == goal || !seizesInPeace(world, unit, to)) ? stepCost(world, unit, from, to)
                : MoveCost.IMPASSABLE;
        // Шаг по железной дороге бесплатный: с ней оценка «не меньше очка за шаг» уже неверна.
        return pathfinder.findPath(world.units().tile(unit), goal, cost, world.hasRailroads() ? 0 : 1, scratch);
    }

    /**
     * Кратчайший путь сухопутного юнита до цели, где клетки с войсками и рабочими тех, с кем война, не преграда: их
     * можно разбить или взять в плен. Города не обходит: сквозь чужой город пути нет. Пустой — пути нет и так.
     */
    public static int[] pathThroughEnemies(World world, int unit, int goal, Pathfinder pathfinder,
                                           Pathfinder.Scratch scratch) {
        if (goal != world.units().tile(unit) && canStand(world, unit, goal) != Move.OK) {
            return NO_PATH;
        }
        MoveCost cost = (from, to) -> canStand(world, unit, to) == Move.OK
                && (to == goal || !seizesInPeace(world, unit, to)) || enemyInTheField(world, unit, to)
                ? stepCost(world, unit, from, to) : MoveCost.IMPASSABLE;
        return pathfinder.findPath(world.units().tile(unit), goal, cost, world.hasRailroads() ? 0 : 1, scratch);
    }

    /** Стоит ли на клетке суши вне города тот, с кем у юнита война. */
    public static boolean enemyInTheField(World world, int unit, int tile) {
        int other = world.units().firstAt(tile);
        return other != World.NONE && world.cityAt(tile) == World.NONE && !world.map().isWater(tile)
                && !world.map().impassable(tile) && world.units().owner(other) != world.units().owner(unit)
                && DiplomacyRules.atWar(world, world.units().owner(unit), world.units().owner(other));
    }

    private UnitMovement() {
    }
}
