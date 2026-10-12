package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.rules.AirRules;
import dev.game4x.core.rules.BombardRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Обстрел ИИ: каждый стрелок игрока ({@link BombardRules#shooter}), у которого остался ход, бьёт по клетке в
 * своей дальности, где стоит враг, которого выстрел может ранить. Цель — та, где сильнее оборона (там обстрел
 * нужнее штурму), при равенстве — меньший номер клетки. Войны обстрелом ИИ не начинает и по жителям,
 * постройкам и улучшениям не стреляет: город он хочет взять целым. Ракета тратится только там, где шанс
 * выстрела не ниже {@link #MISSILE_PERMILLE}.
 *
 * <p>Зовётся дважды за ход игрока: до походов — сухопутные стрелки (размягчить оборону перед штурмом), после
 * всех передвижений — корабли (обстрел тратит ход, а конвою ещё плыть).
 *
 * <p>Авиация ({@link #fly}, до всех): бомбардировщик бьёт по клетке в радиусе действия, где стоит враг,
 * которого бомбы могут ранить, — сперва по цели своего похода, потом по городу, потом где оборона сильнее; на
 * клетку, где его скорее всего собьют юниты ПВО ({@link #FLAK_PERMILLE}), не летит. Истребители, пока у врага
 * есть чем бомбить, делятся на базе пополам: чётные по порядку в стопке дежурят, нечётные бомбят; без целей
 * дежурят все. Самолёты ИИ с базы на базу не переводит.
 */
final class Barrage {

    /** Ниже такого шанса выстрела (в тысячных) ракету ИИ не тратит. */
    private static final int MISSILE_PERMILLE = 400;

    /** На клетку, где юниты ПВО собьют самолёт с таким шансом (в тысячных) или выше, ИИ не летит. */
    private static final int FLAK_PERMILLE = 400;
    /** Прибавки к оценке цели бомбёжки: цель своего похода и чужой город. */
    private static final long CAMPAIGN_TARGET = 1_000_000;
    private static final long CITY_TARGET = 10_000;

    private Barrage() {
    }

    /** Есть ли у тех, с кем игрок воюет, чем бомбить: тогда истребителям есть кого перехватывать. */
    private static boolean threatened(World world, int player) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) != player && world.unitAir(unit)
                    && AirRules.bomber(world.unitDef(unit))
                    && DiplomacyRules.atWar(world, player, world.unitOwner(unit))) {
                return true;
            }
        }
        return false;
    }

    /** Дежурить ли этому истребителю: он чётный по порядку среди истребителей игрока на своей клетке. */
    private static boolean onDuty(World world, int player, int fighter) {
        int place = 0;
        for (int unit = world.firstUnitAt(world.unitTile(fighter)); unit != fighter; unit = world.nextUnit(unit)) {
            if (world.unitOwner(unit) == player && AirRules.fighter(world.unitDef(unit))) {
                place++;
            }
        }
        return (place & 1) == 0;
    }

    /** Ход авиации игрока: кому дежурить, кому и куда бомбить. */
    static void fly(World world, int player, RandomGenerator random, MilitaryTrace trace) {
        int[] goals = new int[8];
        int goalCount = 0;
        boolean planes = false;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player) {
                continue;
            }
            planes |= world.unitAir(unit);
            if (world.unitOrder(unit) == UnitOrder.ASSAULT.ordinal() && goalCount < goals.length) {
                int goal = world.unitGoal(unit);
                boolean known = false;
                for (int i = 0; i < goalCount; i++) {
                    known |= goals[i] == goal;
                }
                if (!known) {
                    goals[goalCount++] = goal;
                }
            }
        }
        if (!planes) {
            return;
        }
        boolean threatened = threatened(world, player);
        int[] area = null;
        AirRules.Sortie sortie = new AirRules.Sortie();
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player || !world.unitAir(unit)
                    || world.unitMoves(unit) <= 0) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            boolean fighter = AirRules.fighter(def);
            if (fighter && threatened && onDuty(world, player, unit)) {
                if (!AirRules.patrolling(world, unit)) {
                    AirRules.patrol(world, unit);
                }
                continue;
            }
            int best = World.NONE;
            long bestScore = 0;
            if (AirRules.bomber(def)) {
                int range = def.range();
                int side = 2 * range + 1;
                if (area == null || area.length < side * side) {
                    area = new int[side * side];
                }
                int count = world.map().grid().area(world.unitTile(unit), range, area);
                for (int i = 0; i < count; i++) {
                    int tile = area[i];
                    int owner = BombardRules.targetOwner(world, player, tile);
                    if (owner == World.NONE || !DiplomacyRules.atWar(world, player, owner)
                            || AirRules.canBomb(world, unit, tile) != BombardRules.Bombard.OK
                            || BombardRules.victim(world, def, tile) == World.NONE
                            || AirRules.flakPermille(world, def, tile) >= FLAK_PERMILLE) {
                        continue;
                    }
                    long score = 1 + CombatRules.defensePower(world, tile)
                            + (world.cityAt(tile) != World.NONE ? CITY_TARGET : 0);
                    for (int g = 0; g < goalCount; g++) {
                        score += goals[g] == tile ? CAMPAIGN_TARGET : 0;
                    }
                    if (score > bestScore || score == bestScore && tile < best) {
                        bestScore = score;
                        best = tile;
                    }
                }
            }
            int type = world.unitTypeIndex(unit);
            int base = world.unitTile(unit);
            int fullHp = world.unitMaxHitPoints(unit);
            // Кто перехватит, известно до вылета; после боя погибшего в мире уже нет.
            int guard = best == World.NONE ? World.NONE : AirRules.interceptor(world, player, best);
            int guardType = guard == World.NONE ? World.NONE : world.unitTypeIndex(guard);
            int guardOwner = guard == World.NONE ? World.NONE : world.unitOwner(guard);
            int guardFullHp = guard == World.NONE ? 0 : world.unitMaxHitPoints(guard);
            if (best != World.NONE
                    && AirRules.bomb(world, unit, best, random, sortie) == BombardRules.Bombard.OK) {
                trace.sortie(unit, type, player, base, best, fullHp, sortie, world.unitExists(unit), guardType,
                        guardOwner, guardFullHp);
                trace.bombed(player, type, best, sortie.stopped, sortie.shotDown, sortie.interceptorLost,
                        sortie.strike.unitHits, sortie.strike.unitsKilled);
            } else if (fighter && !AirRules.patrolling(world, unit)) {
                AirRules.patrol(world, unit);
            }
        }
    }

    /**
     * Есть ли у игрока стрелок или бомбардировщик, достающий до клетки и способный там кого-нибудь ранить: пока такой есть,
     * оборона клетки будет слабеть от хода к ходу.
     */
    static boolean supports(World world, int player, int tile) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            int reach = BombardRules.shooter(def) ? def.bombardRange() : AirRules.bomber(def) ? def.range() : 0;
            if (reach > 0 && world.map().grid().distance(world.unitTile(unit), tile) <= reach
                    && BombardRules.victim(world, def, tile) != World.NONE) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param ships стреляют корабли; иначе — сухопутные стрелки
     */
    static void fire(World world, int player, boolean ships, RandomGenerator random, MilitaryTrace trace) {
        int[] area = null;
        BombardRules.Result result = new BombardRules.Result();
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player || world.unitMoves(unit) <= 0
                    || world.unitSea(unit) != ships) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            if (!BombardRules.shooter(def)) {
                continue;
            }
            int type = world.unitTypeIndex(unit);
            int range = def.bombardRange();
            int side = 2 * range + 1;
            if (area == null || area.length < side * side) {
                area = new int[side * side];
            }
            int count = world.map().grid().area(world.unitTile(unit), range, area);
            int best = World.NONE;
            long bestScore = 0;
            boolean oneShot = def.tags().contains(BombardRules.TAG_ONE_SHOT);
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                int owner = BombardRules.targetOwner(world, player, tile);
                if (owner == World.NONE || !DiplomacyRules.atWar(world, player, owner)
                        || BombardRules.canBombard(world, unit, tile) != BombardRules.Bombard.OK) {
                    continue;
                }
                int chance = BombardRules.hitPermille(world, unit, tile);
                if (chance < (oneShot ? MISSILE_PERMILLE : 0)) {
                    continue;
                }
                long score = 1 + CombatRules.defensePower(world, tile);
                if (score > bestScore || score == bestScore && tile < best) {
                    bestScore = score;
                    best = tile;
                }
            }
            int from = world.unitTile(unit);
            int order = world.unitOrder(unit);
            int goal = world.unitGoal(unit);
            int stage = world.unitOrderJob(unit);
            if (best != World.NONE
                    && BombardRules.bombard(world, unit, best, random, result) == BombardRules.Bombard.OK) {
                // Выстрел будит стрелка, а приказ замысла или похода — его место в отряде: возвращаем.
                if (world.unitExists(unit) && (order == UnitOrder.ASSAULT.ordinal() || order == UnitOrder.HUNT.ordinal())) {
                    world.setUnitOrder(unit, order, goal, stage);
                }
                trace.volley(unit, type, player, from, best, world.unitExists(unit));
                trace.bombarded(player, type, best, result.unitHits, result.unitsKilled);
            }
        }
    }
}
