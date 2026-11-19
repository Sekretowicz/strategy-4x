package dev.game4x.core.ai;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

/**
 * Разведка ИИ: чтобы познакомиться с другими державами (без знакомства нет ни переговоров, ни войны), юниты
 * должны попасть в поле зрения друг друга. Карту ИИ знает и так — разведка эмулирует именно встречу.
 * Ходят разведчики (роль {@link UnitRole#EXPLORE}; строят их экспансионисты) и, пока разведчика нет, свободные
 * бойцы — по одному за ход, если в городе остаётся другой страж и державе не до войны. Идут к ближайшей
 * разведанной клетке на краю тумана по суше; когда все живые державы знакомы, разведка кончается.
 */
final class Scouting {

    /** Очки разведчика в производстве (см. {@code ProductionPlanner.Term.SCOUT}). */
    static final long SCOUT_VALUE = 500;
    /** Сколько бойцов сразу может быть в разведке. */
    private static final int MAX_FIGHTERS = 2;

    private Scouting() {
    }

    /** Разведчик ли этот тип: роль «разведка», не боец и не рабочий. */
    static boolean isScout(UnitDef def) {
        return UnitRole.EXPLORE.of(def) && !UnitRole.garrison(def) && !def.tags().contains(UnitRules.TAG_FOUNDS_CITY)
                && !def.tags().contains(UnitRules.TAG_SEA) && !def.tags().contains(UnitRules.TAG_AIR);
    }

    /** Нужен ли державе разведчик в производстве: экспансионисты, туман, есть незнакомые. */
    static boolean wantsScout(World world, int player) {
        CivDef civ = world.playerCiv(player);
        return civ != null && civ.traits().contains(CivDef.EXPANSIONIST) && unmet(world, player);
    }

    /** Есть ли живая держава, с которой знакомства ещё нет (только с туманом). */
    static boolean unmet(World world, int player) {
        if (!world.fog()) {
            return false;
        }
        for (int other = 0; other < world.playerCount(); other++) {
            if (other != player && world.playerAlive(other) && !world.hasContact(player, other)) {
                return true;
            }
        }
        return false;
    }

    /** Отправляет свободных разведчиков и, если их нет, лишних бойцов к краю неразведанного. */
    static void play(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (world.playerHuman(player)) {
            return;
        }
        if (!unmet(world, player)) {
            recall(world, player);
            return;
        }
        int scouts = 0;
        int fighters = 0;
        boolean war = false;
        for (int other = 0; other < world.playerCount(); other++) {
            war |= other != player && world.playerAlive(other) && world.atWar(player, other);
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            if (isScout(def)) {
                scouts++;
                if (Forces.free(world, player, unit)) {
                    explore(world, player, unit, pathfinder, scratch);
                }
            } else if (UnitRole.garrison(def) && world.cityAt(world.unitTile(unit)) == World.NONE
                    && (world.unitOrder(unit) == UnitOrder.GO_TO.ordinal() || paused(world, unit))) {
                fighters++;
                // Дошёл до края тумана и стоит: идёт дальше (в город его без нужды не отзывают).
                if (paused(world, unit) && !explore(world, player, unit, pathfinder, scratch)) {
                    world.setUnitOrder(unit, UnitOrder.NONE.ordinal(), World.NONE, 0);
                }
            }
        }
        if (scouts > 0 || war || fighters >= MAX_FIGHTERS) {
            return;
        }
        // Один лишний боец за ход: тот, что стоит в городе не последним.
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (Forces.free(world, player, unit) && UnitRole.garrison(world.unitDef(unit))
                    && world.cityAt(world.unitTile(unit)) != World.NONE
                    && world.cityOwner(world.cityAt(world.unitTile(unit))) == player
                    && spare(world, player, unit) && explore(world, player, unit, pathfinder, scratch)) {
                return;
            }
        }
    }

    /** Стоит ли в городе другой свободный боец кроме этого. */
    private static boolean spare(World world, int player, int unit) {
        for (int other = world.firstUnitAt(world.unitTile(unit)); other != World.NONE; other = world.nextUnit(other)) {
            if (other != unit && Forces.free(world, player, other) && UnitRole.garrison(world.unitDef(other))) {
                return true;
            }
        }
        return false;
    }

    /** Идёт к ближайшей клетке на краю тумана; {@code false} — идти некуда. */
    private static boolean explore(World world, int player, int unit, Pathfinder pathfinder,
                                   Pathfinder.Scratch scratch) {
        int goal = frontier(world, player, world.unitTile(unit));
        if (goal == World.NONE) {
            return false;
        }
        UnitRules.goTo(world, unit, goal, pathfinder, scratch);
        // Боец, дошедший за этот же ход, не должен остаться «без дела»: его отправили бы домой. Отметка — часовой,
        // у которого целью своя клетка (у обычного часового цели нет).
        if (world.unitExists(unit) && world.unitOrder(unit) == UnitOrder.NONE.ordinal()
                && UnitRole.garrison(world.unitDef(unit))) {
            world.setUnitOrder(unit, UnitOrder.SENTRY.ordinal(), world.unitTile(unit), 0);
        }
        return true;
    }

    /** Боец, остановившийся в разведке: часовой с целью на своей клетке. */
    private static boolean paused(World world, int unit) {
        return world.unitOrder(unit) == UnitOrder.SENTRY.ordinal() && world.unitGoal(unit) == world.unitTile(unit)
                && world.unitJob(unit) == 0;
    }

    /** Все знакомы: остановившиеся бойцы идут домой — приказ снят, дальше их ведёт общий порядок. */
    private static void recall(World world, int player) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == player && paused(world, unit)) {
                world.setUnitOrder(unit, UnitOrder.NONE.ordinal(), World.NONE, 0);
            }
        }
    }

    /** Ближайшая по суше разведанная клетка с неразведанной соседкой, не та, где юнит стоит; иначе {@link World#NONE}. */
    static int frontier(World world, int player, int from) {
        LandReach reach = new LandReach(world, player, from);
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int best = World.NONE;
        int bestSteps = LandReach.UNREACHED;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int steps = reach.steps(tile);
            if (tile == from || steps == LandReach.UNREACHED || steps >= bestSteps || !world.explored(player, tile)) {
                continue;
            }
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next != GridTopology.NO_TILE && !world.explored(player, next)) {
                    best = tile;
                    bestSteps = steps;
                    break;
                }
            }
        }
        return best;
    }
}
