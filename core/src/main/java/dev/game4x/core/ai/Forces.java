package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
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

    /**
     * Боевой корабль охраны — не транспорт для ИИ, не авианосец и не ракетоносец: их дело — груз. Боевой
     * корабль с местом на борту (эсминец «WWII in the Pacific»), не записанный транспортом, — охрана.
     */
    static boolean warship(UnitDef def) {
        return def.tags().contains(UnitTags.TAG_SEA) && def.attack() > 0 && UnitRole.NAVAL_POWER.of(def)
                && !transport(def) && !TransportRules.isCarrier(def) && !TransportRules.isMissileCarrier(def);
    }

    /** Транспорт, который ходит без охраны: у него обе морские роли (галера Civ3). */
    static boolean selfEscorting(UnitDef def) {
        return transport(def) && def.attack() > 0 && UnitRole.NAVAL_POWER.of(def);
    }

    /** Юнит игрока ничем не занят: без работы, вне корабля, приказ — разве что стоять. */
    static boolean free(World world, int player, int unit) {
        if (!world.units().exists(unit) || world.units().owner(unit) != player || world.units().job(unit) != 0
                || world.units().carrier(unit) != World.NONE) {
            return false;
        }
        int order = world.units().order(unit);
        return order == UnitOrder.NONE.ordinal() || order == UnitOrder.FORTIFY.ordinal()
                || order == UnitOrder.SENTRY.ordinal();
    }

    /** Состоит ли юнит в замысле с этой клеткой-целью и этим приказом. */
    static boolean member(World world, int player, int unit, UnitOrder order, int targetTile) {
        return world.units().exists(unit) && world.units().owner(unit) == player && world.units().order(unit) == order.ordinal()
                && world.units().goal(unit) == targetTile;
    }

    /** Отдаёт юниту приказ замысла. */
    static void enlist(World world, int unit, UnitOrder order, int targetTile, int stage) {
        world.units().setJob(unit, 0);
        world.units().setOrder(unit, order.ordinal(), targetTile, stage);
    }

    /** Все юниты замысла снова свободны. */
    static void release(World world, int player, int targetTile) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (member(world, player, unit, UnitOrder.ASSAULT, targetTile)
                    || member(world, player, unit, UnitOrder.FERRY, targetTile)
                    || member(world, player, unit, UnitOrder.ESCORT, targetTile)) {
                UnitOrders.wake(world, unit);
            }
        }
    }

    /** Сумма атаки нападающих замысла. */
    static long power(World world, int player, int targetTile) {
        return power(world, player, UnitOrder.ASSAULT, targetTile);
    }

    /** Сумма атаки нападающих с этим приказом и этой целью. */
    static long power(World world, int player, UnitOrder order, int targetTile) {
        long power = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (member(world, player, unit, order, targetTile) && attacker(world.units().def(unit))) {
                power += CombatRules.attackPower(world, unit);
            }
        }
        return power;
    }

    /**
     * Близко ли корабль к порту похода, чтобы служить ему: не дальше, чем гавани, которые строят походу корабли
     * ({@code ProductionPlanner.Weights.shipyardReach}). Одинокий корабль издалека топят по пути: охрану для порта на
     * Филиппинах звали с западного побережья США, её топили, звали следующую, а транспорты с войсками стояли в порту.
     */
    static boolean nearPort(World world, int tile, int port) {
        return nearPort(world, tile, port, ProductionPlanner.Weights.DEFAULT.shipyardReach());
    }

    /** То же с другой досягаемостью ({@code reach} клеток). */
    static boolean nearPort(World world, int tile, int port, int reach) {
        return world.map().grid().distance(tile, port) <= reach;
    }

    /**
     * Один ли театр у двух мест сбора (своего города или порта): один материк. На одном театре ждать постройки
     * может лишь один замысел. Театр по общей воде (материк или вода не дальше {@code shipyardReach}) пробовали:
     * Австралия выходила одним театром с Бирмой и снова не воевала (WW2, 10 seed: союзники 0 побед из 10).
     */
    static boolean sameTheatre(World world, int a, int b) {
        return world.continentOf(a) == world.continentOf(b);
    }

    /**
     * Может ли город на этой клетке строить для замысла с таким местом сбора: бойцов — с того же материка, корабли —
     * у той же воды не дальше {@code reach} клеток.
     */
    static boolean serves(World world, int tile, int muster, int reach) {
        return sameTheatre(world, tile, muster) || sharesWater(world, tile, muster) && nearPort(world, tile, muster, reach);
    }

    /**
     * Может ли боец такого типа хотя бы измотать защитников города: шанс победы над худшим для него защитником не ниже
     * {@code wearPermille}. Сумма сил группы — ещё не шансы: десять слабых бойцов, у каждого из которых шанса нет,
     * дойдя до стен, снимали осаду, а цель на следующий ход снова выходила лучшей (Китай в «WWII in the Pacific»).
     */
    static boolean wears(World world, UnitDef type, int targetTile, int wearPermille) {
        return CombatRules.odds(world, type, targetTile) * 1000 >= wearPermille;
    }

    /** Есть ли в группе с этой целью нападающий, который может измотать защитников ({@link #wears}). */
    static boolean groupWears(World world, int player, int targetTile, int wearPermille) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (member(world, player, unit, UnitOrder.ASSAULT, targetTile) && attacker(world.units().def(unit))
                    && wears(world, world.units().def(unit), targetTile, wearPermille)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Сколько атаки соберёт полная группа игрока: {@code slots} сильнейших его нападающих, где на каждое место — уже
     * имеющийся боец или, если он слабее, лучший тип, какой строят города (набор сменяет слабейших ещё не выступивших
     * бойцами посильнее, {@link ForceRecruiter}). Оценка «лучший тип на все места» обещала больше, чем группа
     * набирала: в неё шли бойцы, какие есть, и полная группа бросала поход на 85–97 % нужной атаки («Napoleonic
     * Europe»: 17 из 26 брошенных походов).
     */
    static long groupCapacity(World world, int player, int slots) {
        long built = 0;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            long power = (long) def.attack() * def.hitPoints();
            if (power <= built || !attacker(def)) {
                continue;
            }
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().owner(city) == player && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                    built = power;
                    break;
                }
            }
        }
        long[] own = new long[world.units().slots()];
        int count = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && attacker(world.units().def(unit))) {
                own[count++] = CombatRules.attackPower(world, unit);
            }
        }
        java.util.Arrays.sort(own, 0, count);
        long capacity = 0;
        for (int slot = 0; slot < slots; slot++) {
            capacity += Math.max(built, slot < count ? own[count - 1 - slot] : 0);
        }
        return capacity;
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
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().owner(city) == player && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                    best = power;
                    break;
                }
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && attacker(world.units().def(unit))) {
                best = Math.max(best, CombatRules.attackPower(world, unit));
            }
        }
        return best;
    }

    /**
     * Тип лучшего нападающего игрока — тот же выбор, что в {@link #bestAttacker}, но по типам: из тех, что
     * строят его города, и тех, что у него есть.
     *
     * @return номер типа; {@link World#NONE} — нападать нечем
     */
    static int champion(World world, int player) {
        int best = World.NONE;
        long bestPower = 0;
        long owned = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().type(unit) < Long.SIZE) {
                owned |= 1L << world.units().type(unit);
            }
        }
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            long power = (long) def.attack() * def.hitPoints();
            if (power <= bestPower || !attacker(def)) {
                continue;
            }
            boolean has = type < Long.SIZE ? (owned >>> type & 1) != 0 : owns(world, player, type);
            for (int city = 0; !has && city < world.cities().count(); city++) {
                has = world.cities().owner(city) == player && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK;
            }
            if (has) {
                best = type;
                bestPower = power;
            }
        }
        return best;
    }

    private static boolean owns(World world, int player, int type) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().type(unit) == type) {
                return true;
            }
        }
        return false;
    }

    /**
     * Нападение юнита ИИ: тот же {@link CombatRules#attack}, но о состоявшемся бое узнаёт трасса
     * ({@link MilitaryTrace#battle}) — клиент показывает его сценой.
     */
    static void fight(World world, int unit, int tile, java.util.random.RandomGenerator random,
                      CombatRules.Rounds rounds, MilitaryTrace trace) {
        if (CombatRules.canAttack(world, unit, tile) != CombatRules.Attack.OK) {
            CombatRules.attack(world, unit, tile, random, rounds);
            return;
        }
        int defender = CombatRules.defender(world, unit, tile);
        int attackerType = world.units().type(unit);
        int attackerOwner = world.units().owner(unit);
        int from = world.units().tile(unit);
        int attackerHp = world.units().hitPoints(unit);
        int attackerFullHp = world.units().maxHitPoints(unit);
        int defenderType = world.units().type(defender);
        int defenderOwner = world.units().owner(defender);
        int defenderHp = world.units().hitPoints(defender);
        int defenderFullHp = world.units().maxHitPoints(defender);
        CombatRules.attack(world, unit, tile, random, rounds);
        if (rounds.count() > 0) {
            boolean won = world.units().exists(unit) && rounds.retreated() != CombatRules.Rounds.ATTACKER;
            trace.battle(unit, attackerType, attackerOwner, from, attackerHp, attackerFullHp, defender, defenderType,
                    defenderOwner, tile, defenderHp, defenderFullHp, rounds, won,
                    won && world.units().tile(unit) == tile);
        }
    }

    /**
     * Город-цель замысла, каков он сейчас. Номер города в замысле устаревает, стоит какому-нибудь городу
     * исчезнуть (взятый город в одного жителя разрушается, выбывшая держава теряет все), — клетка цели нет.
     *
     * @return номер города на клетке цели; {@link World#NONE} — города там больше нет
     */
    static int target(World world, Campaign campaign) {
        return campaign.city() == World.NONE ? World.NONE : world.cityAt(campaign.targetTile());
    }

    /** Цель достигнута: город на клетке цели теперь свой или разрушен. */
    static boolean done(World world, Campaign campaign) {
        int city = target(world, campaign);
        return city == World.NONE || world.cities().owner(city) == campaign.player();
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
        int first = world.units().firstAt(tile);
        return first != World.NONE && world.units().owner(first) != player;
    }
}
