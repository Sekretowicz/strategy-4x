package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.TransportRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

/**
 * Общие вопросы военного ИИ к миру: кто чей боец, кто в каком замысле, сколько у группы силы. Чистые
 * функции, кроме {@link #enlist} и {@link #release}, которые пишут приказы.
 */
final class Forces {

    /** Работа приказа {@code ASSAULT}: группа ещё собирается. */
    static final int GATHERING = 0;
    /** Работа приказа {@code ASSAULT}: группа выступила; у {@code FERRY} и {@code ESCORT} — конвой в море. */
    static final int UNDER_WAY = 1;

    private Forces() {
    }

    static boolean land(UnitDef def) {
        return TransportRules.isLand(def);
    }

    /** Сухопутный нападающий: его ИИ берёт в ударную группу. */
    static boolean attacker(UnitDef def) {
        return def.attack() > 0 && land(def) && UnitRole.OFFENSE.of(def);
    }

    /** Сухопутный защитник: прикрывает стопку группы. */
    static boolean cover(UnitDef def) {
        return land(def) && UnitRole.garrison(def) && !attacker(def);
    }

    /** Транспорт для ИИ: возит сухопутных и записан транспортом. */
    static boolean transport(UnitDef def) {
        return TransportRules.isTransport(def) && UnitRole.NAVAL_TRANSPORT.of(def);
    }

    /** Боевой корабль охраны — не транспорт. */
    static boolean warship(UnitDef def) {
        return def.tags().contains(UnitRules.TAG_SEA) && def.attack() > 0 && UnitRole.NAVAL_POWER.of(def)
                && !TransportRules.isTransport(def);
    }

    /** Транспорт, который ходит без охраны: у него обе морские роли (галера Civ3). */
    static boolean selfEscorting(UnitDef def) {
        return transport(def) && def.attack() > 0 && UnitRole.NAVAL_POWER.of(def);
    }

    /** Юнит игрока ничем не занят: без работы, вне корабля, приказ — разве что стоять. */
    static boolean free(World world, int player, int unit) {
        if (!world.unitExists(unit) || world.unitOwner(unit) != player || world.unitJob(unit) != 0
                || world.unitCarrier(unit) != World.NONE) {
            return false;
        }
        int order = world.unitOrder(unit);
        return order == UnitOrder.NONE.ordinal() || order == UnitOrder.FORTIFY.ordinal()
                || order == UnitOrder.SENTRY.ordinal();
    }

    /** Состоит ли юнит в замысле с этой клеткой-целью и этим приказом. */
    static boolean member(World world, int player, int unit, UnitOrder order, int targetTile) {
        return world.unitExists(unit) && world.unitOwner(unit) == player && world.unitOrder(unit) == order.ordinal()
                && world.unitGoal(unit) == targetTile;
    }

    /** Отдаёт юниту приказ замысла. */
    static void enlist(World world, int unit, UnitOrder order, int targetTile, int stage) {
        world.setUnitJob(unit, 0);
        world.setUnitOrder(unit, order.ordinal(), targetTile, stage);
    }

    /** Все юниты замысла снова свободны. */
    static void release(World world, int player, int targetTile) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (member(world, player, unit, UnitOrder.ASSAULT, targetTile)
                    || member(world, player, unit, UnitOrder.FERRY, targetTile)
                    || member(world, player, unit, UnitOrder.ESCORT, targetTile)) {
                UnitRules.wake(world, unit);
            }
        }
    }

    /** Сумма атаки нападающих замысла. */
    static long power(World world, int player, int targetTile) {
        long power = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (member(world, player, unit, UnitOrder.ASSAULT, targetTile) && attacker(world.unitDef(unit))) {
                power += CombatRules.attackPower(world, unit);
            }
        }
        return power;
    }

    /**
     * Сила лучшего нападающего игрока ({@code атака × здоровье}): из тех, что строят его города, и тех,
     * что у него уже есть. Ноль — нападать нечем.
     */
    static long bestAttacker(World world, int player) {
        long best = 0;
        // Типы перебираются снаружи: роль типа спрашивается один раз, а тип слабее найденного городам не предлагается.
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            long power = (long) def.attack() * def.hitPoints();
            if (power <= best || !attacker(def)) {
                continue;
            }
            for (int city = 0; city < world.cityCount(); city++) {
                if (world.cityOwner(city) == player && CityRules.canBuild(world, city, type) == CityRules.Build.OK) {
                    best = power;
                    break;
                }
            }
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == player && attacker(world.unitDef(unit))) {
                best = Math.max(best, CombatRules.attackPower(world, unit));
            }
        }
        return best;
    }

    /** Граничит ли клетка (или сама есть) с водоёмом этого номера. */
    static boolean touches(World world, int tile, int body) {
        if (world.map().isWater(tile)) {
            return world.waterBodyOf(tile) == body;
        }
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next) && world.waterBodyOf(next) == body) {
                return true;
            }
        }
        return false;
    }

    /** Есть ли у двух клеток общий водоём: корабль от одной доплывёт до другой. */
    static boolean sharesWater(World world, int a, int b) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        if (world.map().isWater(a)) {
            return touches(world, b, world.waterBodyOf(a));
        }
        for (int d = 0; d < directions; d++) {
            int next = neighbors[a * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next) && touches(world, b, world.waterBodyOf(next))) {
                return true;
            }
        }
        return false;
    }

    /** Водоём клетки: у воды — свой, у суши (корабль в порту) — первой соседней воды; -1 — воды рядом нет. */
    static int bodyOf(World world, int tile) {
        if (world.map().isWater(tile)) {
            return world.waterBodyOf(tile);
        }
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next)) {
                return world.waterBodyOf(next);
            }
        }
        return -1;
    }

    /** Стоит ли на клетке чей-то юнит, кроме юнитов игрока. */
    static boolean foreign(World world, int player, int tile) {
        int first = world.firstUnitAt(tile);
        return first != World.NONE && world.unitOwner(first) != player;
    }
}
