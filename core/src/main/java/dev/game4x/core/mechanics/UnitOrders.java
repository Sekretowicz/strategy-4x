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
 * Правила юнитов: постоянные приказы (укрепиться, часовой, идти, тянуть дорогу), стопка, очередь хода. Часть бывшего {@code UnitRules}.
 */
public final class UnitOrders {

    /** Отменяет приказ юнита: игрок снова распоряжается им сам. Работу на клетке юнит не бросает. */
    public static void wake(World world, int unit) {
        if (world.units().exists(unit)) {
            world.units().setOrder(unit, UnitOrder.NONE.ordinal(), World.NONE, 0);
        }
    }

    /**
     * Юнит укрепляется на своей клетке: стоит, пока его не разбудят, и получает прибавку к защите
     * ({@code GameRules.fortifyDefensePercent}). Работу, если был ею занят, бросает.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean fortify(World world, int unit) {
        return stand(world, unit, UnitOrder.FORTIFY);
    }

    /**
     * Юнит становится часовым: стоит без прибавки к защите, пока рядом не окажется чужой юнит —
     * тогда приказ снимается сам, и юнит снова ждёт игрока.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean sentry(World world, int unit) {
        return stand(world, unit, UnitOrder.SENTRY);
    }

    static boolean stand(World world, int unit, UnitOrder order) {
        if (!world.units().exists(unit)) {
            return false;
        }
        world.units().setJob(unit, 0);
        world.units().setOrder(unit, order.ordinal(), World.NONE, 0);
        return true;
    }

    /**
     * Приказ идти к клетке: юнит идёт кратчайшим путём, сколько хватает хода, и продолжает в начале
     * следующих ходов, пока не дойдёт. На врага по этому приказу не нападает.
     *
     * @return сколько шагов сделано сразу; приказ остаётся, пока юнит не дошёл и путь есть
     */
    public static int goTo(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit)) {
            return 0;
        }
        world.units().setOrder(unit, UnitOrder.GO_TO.ordinal(), goal, 0);
        return advance(world, unit, pathfinder, scratch);
    }

    /**
     * Приказ тянуть улучшение до клетки (дорогу — «Road to»): юнит идёт к цели кратчайшим путём и
     * на каждой клетке пути, начиная со своей, делает работу, если её там ещё нет и сделать её можно.
     * Клетки, где работа не нужна или невозможна (город, вода), он просто проходит.
     *
     * @return может ли юнит эту работу вообще ({@link WorkRules.Work#OK}); иначе причина отказа, и приказ не отдан
     */
    public static WorkRules.Work route(World world, int unit, int goal, Job job, Pathfinder pathfinder,
                                       Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit)) {
            return WorkRules.Work.NO_UNIT;
        }
        WorkRules.Work able = WorkRules.able(world, unit, job);
        if (able != WorkRules.Work.OK) {
            return able;
        }
        world.units().setOrder(unit, UnitOrder.ROUTE.ordinal(), goal, job.stored());
        advance(world, unit, pathfinder, scratch);
        return WorkRules.Work.OK;
    }

    /**
     * Юнит делает то, что в этом ходу велит его приказ идти или тянуть улучшение. Приказ снимается,
     * когда выполнен или стал невыполним (пути нет, работу делать нельзя).
     *
     * @return сколько шагов сделано
     */
    public static int advance(World world, int unit, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit)) {
            return 0;
        }
        int order = world.units().order(unit);
        int goal = world.units().goal(unit);
        if (order == UnitOrder.GO_TO.ordinal()) {
            int steps = UnitMovement.follow(world, unit, goal, pathfinder, scratch);
            // Дошёл — приказ выполнен; не сделал ни шага, хотя ход есть, — пути нет.
            if (world.units().tile(unit) == goal || steps == 0 && world.units().moves(unit) > 0) {
                wake(world, unit);
            }
            return steps;
        }
        if (order != UnitOrder.ROUTE.ordinal()) {
            return 0;
        }
        Job job = Job.of(world.units().orderJob(unit));
        int steps = 0;
        while (world.units().job(unit) == 0) {
            WorkRules.Work verdict = job == null ? WorkRules.Work.CANNOT : WorkRules.canWork(world, unit, job);
            if (verdict == WorkRules.Work.OK) {
                WorkRules.start(world, unit, job);
                break;
            }
            if (verdict == WorkRules.Work.NO_MOVES) {
                break;
            }
            if (verdict == WorkRules.Work.CANNOT || verdict == WorkRules.Work.NO_TECH
                    || verdict == WorkRules.Work.NO_RESOURCE) {
                wake(world, unit);
                break;
            }
            // Железную дорогу тянут и там, где дороги ещё нет: сначала кладётся она.
            if (verdict == WorkRules.Work.NO_ROAD && WorkRules.start(world, unit, Job.ROAD) == WorkRules.Work.OK) {
                break;
            }
            // Здесь работа уже сделана или невозможна: идём дальше.
            if (world.units().tile(unit) == goal) {
                wake(world, unit);
                break;
            }
            int[] path = UnitMovement.path(world, unit, goal, pathfinder, scratch);
            if (path.length < 2 || UnitMovement.move(world, unit, path[1]) != UnitMovement.Move.OK) {
                if (world.units().moves(unit) > 0) {
                    wake(world, unit);
                }
                break;
            }
            steps++;
        }
        return steps;
    }

    /**
     * Юнит пропускает ход: остаётся на месте и в этом ходу больше не ходит.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean skipTurn(World world, int unit) {
        if (!world.units().exists(unit)) {
            return false;
        }
        world.units().setMoves(unit, 0);
        return true;
    }

    /**
     * Кто пойдёт вместе с юнитом по приказу всей стопке («Move units in stack», а с {@code sameType} — «Move units of
     * same type»): юниты того же игрока на его клетке, которым в этом ходу ещё есть чем ходить, той же стихии
     * (суша, море, воздух) и с тем же носителем — груз корабля с сухопутными на берегу не идёт. Чем заняты,
     * не важно: приказ идти снимает и укрепление, и работу. Сам юнит — первый, остальные — в порядке стопки.
     *
     * @return номера юнитов; пусто, если самому юниту ходить нечем
     */
    public static int[] stack(World world, int unit, boolean sameType) {
        if (!world.units().exists(unit) || world.units().moves(unit) <= 0) {
            return new int[0];
        }
        int tile = world.units().tile(unit);
        int count = 1;
        for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
            count += other != unit && joins(world, unit, other, sameType) ? 1 : 0;
        }
        int[] stack = new int[count];
        stack[0] = unit;
        int at = 1;
        for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
            if (other != unit && joins(world, unit, other, sameType)) {
                stack[at++] = other;
            }
        }
        return stack;
    }

    static boolean joins(World world, int unit, int other, boolean sameType) {
        return world.units().owner(other) == world.units().owner(unit) && world.units().moves(other) > 0
                && world.units().air(other) == world.units().air(unit) && world.units().sea(other) == world.units().sea(unit)
                && world.units().carrier(other) == world.units().carrier(unit)
                && (!sameType || world.units().type(other) == world.units().type(unit));
    }

    /**
     * Следующий после данного юнит игрока, которому в этом ходу ещё есть чем ходить и который
     * не занят ни работой, ни постоянным приказом.
     *
     * @param after юнит, с которого начинать перебор, или {@link World#NONE}
     * @return номер юнита или {@link World#NONE}, если все уже сходили
     */
    public static int nextUnitToMove(World world, int player, int after) {
        return unitToMove(world, player, after, 1);
    }

    /** То же, что {@link #nextUnitToMove}, но в обратном порядке: юнит перед данным. */
    public static int previousUnitToMove(World world, int player, int before) {
        return unitToMove(world, player, before == World.NONE ? 0 : before, -1);
    }

    static int unitToMove(World world, int player, int from, int step) {
        int slots = world.units().slots();
        for (int i = 1; i <= slots; i++) {
            int unit = Math.floorMod(from + step * i, Math.max(1, slots));
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().moves(unit) > 0
                    && world.units().job(unit) == 0 && world.units().order(unit) == 0) {
                return unit;
            }
        }
        return World.NONE;
    }

    private UnitOrders() {
    }
}
