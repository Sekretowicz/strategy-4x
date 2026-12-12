package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BombardRules;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Обстрел ИИ: каждый стрелок игрока ({@link BombardRules#shooter}), у которого остался ход, бьёт по клетке в
 * своей дальности, где стоит враг, которого выстрел может ранить. Цель — та, где сильнее оборона (там обстрел
 * нужнее штурму), при равенстве — меньший номер клетки. Войны обстрелом ИИ не начинает. Сухопутные по жителям,
 * постройкам и улучшениям не стреляют: город ИИ хочет взять целым. Корабли стреляют и по ним: сначала по вражеским
 * кораблям, потом по юнитам, потом по городу и улучшениям, кроме цели своего похода. Ракета тратится только там, где
 * шанс выстрела не ниже {@link #MISSILE_PERMILLE}.
 *
 * <p>Зовётся дважды за ход игрока: до походов — сухопутные стрелки (размягчить оборону перед штурмом), после
 * всех передвижений — корабли (обстрел тратит ход, а конвою ещё плыть).
 *
 * <p>Авиация ({@link #fly}, до всех): бомбардировщик бьёт по клетке в радиусе действия, где стоит враг,
 * которого бомбы могут ранить ({@link #airValue}): сперва по цели своего похода, потом по городу, потом по другим
 * целям на суше, и только когда их нет — по кораблям (авианосцы и гружёные транспорты, раненые — раньше). Новую цель
 * открывает волна не меньше {@link #MIN_WING} самолётов: по одному ИИ не летает, пока может собрать больше. На клетку,
 * где его скорее всего собьют юниты ПВО ({@link #FLAK_PERMILLE}), не летит. Истребители, пока у врага
 * есть чем бомбить, делятся на базе пополам: чётные по порядку в стопке дежурят, нечётные бомбят; без целей
 * дежурят все. Кто остался без дела, перелетает ({@link AirWing#rebase}).
 */
final class Barrage {

    /** Ниже такого шанса выстрела (в тысячных) ракету ИИ не тратит. */
    private static final int MISSILE_PERMILLE = 400;

    /** На клетку, где юниты ПВО собьют самолёт с таким шансом (в тысячных) или выше, ИИ не летит. */
    private static final int FLAK_PERMILLE = 400;
    /** Прибавки к оценке цели бомбёжки: цель своего похода и чужой город. */
    private static final long CAMPAIGN_TARGET = 1_000_000;
    private static final long CITY_TARGET = 10_000;
    /** Прибавка любой цели на суше: корабли бомбят, только когда на суше бить некого. */
    private static final long LAND_TARGET = 10_000;
    /** Авианосец и гружёный транспорт — цель бомбёжки во столько раз желаннее. */
    private static final int PRIME_SHIP = 3;
    /** Со скольких самолётов волна открывает новую цель (или со всех, что у игрока есть, если их меньше). */
    static final int MIN_WING = 3;
    /** Прибавки к оценке цели обстрела с корабля. */
    private static final long SHIP_TARGET = 1_000_000;
    private static final long BARE_CITY = 2;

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

    /** Клетки-цели походов игрока: не больше длины {@code goals}; возвращает их число. */
    private static int goals(World world, int player, int[] goals) {
        int count = 0;
        for (int unit = 0; unit < world.unitSlots() && count < goals.length; unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == player
                    && world.unitOrder(unit) == UnitOrder.ASSAULT.ordinal()
                    && !contains(goals, count, world.unitGoal(unit))) {
                goals[count++] = world.unitGoal(unit);
            }
        }
        return count;
    }

    private static boolean contains(int[] tiles, int count, int tile) {
        for (int i = 0; i < count; i++) {
            if (tiles[i] == tile) {
                return true;
            }
        }
        return false;
    }

    /** Оценка цели бомбёжки: всё на суше важнее любого корабля. */
    private static long airValue(World world, int tile, int[] goals, int goalCount) {
        if (world.map().isWater(tile)) {
            return shipValue(world, tile);
        }
        return 1 + LAND_TARGET + CombatRules.defensePower(world, tile)
                + (world.cityAt(tile) != World.NONE ? CITY_TARGET : 0)
                + (contains(goals, goalCount, tile) ? CAMPAIGN_TARGET : 0);
    }

    /** Ценность лучшего корабля на клетке: цена на здоровье — кого проще добить; ноль — кораблей нет. */
    private static long shipValue(World world, int tile) {
        long best = 0;
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            UnitDef def = world.unitDef(unit);
            if (world.unitCarrier(unit) == World.NONE && world.unitSea(unit)) {
                boolean prime = TransportRules.isCarrier(def) || world.cargoCount(unit) > 0;
                best = Math.max(best, 1 + (prime ? PRIME_SHIP : 1) * (long) def.cost()
                        / Math.max(1, world.unitHitPoints(unit)));
            }
        }
        return best;
    }

    /** Сколько самолётов игрока с ходом ещё могут долететь до клетки. */
    private static int wing(World world, int player, int tile, boolean threatened) {
        int count = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            count += striker(world, player, unit, threatened)
                    && AirRules.canBomb(world, unit, tile) == BombardRules.Bombard.OK ? 1 : 0;
        }
        return count;
    }

    /** Полетит ли самолёт бомбить, а не дежурить. */
    private static boolean striker(World world, int player, int unit, boolean threatened) {
        return world.unitExists(unit) && world.unitOwner(unit) == player && world.unitAir(unit)
                && AirRules.bomber(world.unitDef(unit))
                && !(AirRules.fighter(world.unitDef(unit)) && threatened && onDuty(world, player, unit));
    }

    /** Ход авиации игрока: кому дежурить, кому и куда бомбить, кому перелететь. */
    static void fly(World world, int player, RandomGenerator random, MilitaryTrace trace) {
        boolean planes = false;
        for (int unit = 0; unit < world.unitSlots() && !planes; unit++) {
            planes = world.unitExists(unit) && world.unitOwner(unit) == player && world.unitAir(unit);
        }
        if (!planes) {
            return;
        }
        int[] goals = new int[8];
        int goalCount = goals(world, player, goals);
        boolean threatened = threatened(world, player);
        int strikers = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            strikers += striker(world, player, unit, threatened) ? 1 : 0;
        }
        int[] opened = new int[strikers];
        int openedCount = 0;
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
                    long score = airValue(world, tile, goals, goalCount);
                    if (score > bestScore || score == bestScore && tile < best) {
                        bestScore = score;
                        best = tile;
                    }
                }
            }
            if (best != World.NONE && !contains(opened, openedCount, best)) {
                if (wing(world, player, best, threatened) < Math.min(MIN_WING, strikers)) {
                    best = World.NONE;
                } else if (openedCount < opened.length) {
                    opened[openedCount++] = best;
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
        AirWing.rebase(world, player, threatened);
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
        int[] goals = new int[8];
        int goalCount = ships ? goals(world, player, goals) : 0;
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
                // Ранить некого: корабль бьёт и по городу и улучшениям, кроме города, который хочет взять целым.
                boolean bare = ships && chance < 0 && !oneShot && !contains(goals, goalCount, tile)
                        && (world.cityAt(tile) != World.NONE
                        || Job.bombed(world.tileImprovements(tile)) != world.tileImprovements(tile));
                if (!bare && chance < (oneShot ? MISSILE_PERMILLE : 0)) {
                    continue;
                }
                long score = bare ? 1 + (world.cityAt(tile) != World.NONE ? BARE_CITY : 0)
                        : 1 + BARE_CITY + CombatRules.defensePower(world, tile)
                        + (ships && world.map().isWater(tile) ? SHIP_TARGET + shipValue(world, tile) : 0);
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
