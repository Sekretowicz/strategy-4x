package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.world.World;

/**
 * Перелёты авиации ИИ. Самолёты с ходом после вылетов идут туда, где они нужнее. Бомбардировщики — на свою базу с
 * гарнизоном, откуда достают больше целей, умноженных на бомбардировщиков, что уже там стоят: так авиация сама собирается
 * большими стаками у фронта. На авианосец с местом в том же порту — в первую очередь, без целей в радиусе — на
 * авианосец с местом в перелёте или на базу ближе к врагу. Истребители там,
 * где врагу бомбить нечем, — на авианосец с местом; дежурные — в город, где чужая угроза
 * ({@link MilitaryPower#airThreat}) на прикрытие больше всего.
 */
final class AirWing {

    private AirWing() {
    }

    /** Клетки чужих городов и кораблей тех, с кем игрок воюет. */
    private static int[] targets(World world, int player) {
        int[] tiles = new int[world.cities().count() + world.units().slots()];
        int count = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            if (owner != player && owner < world.playerCount() && DiplomacyRules.atWar(world, player, owner)) {
                tiles[count++] = world.cities().tile(city);
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().sea(unit) && world.units().owner(unit) != player
                    && world.units().owner(unit) < world.playerCount()
                    && DiplomacyRules.atWar(world, player, world.units().owner(unit))) {
                tiles[count++] = world.units().tile(unit);
            }
        }
        return java.util.Arrays.copyOf(tiles, count);
    }

    /** Свой город с сухопутным бойцом: только там самолёты не пропадут вместе с базой. */
    private static boolean held(World world, int player, int city) {
        if (world.cities().owner(city) != player) {
            return false;
        }
        for (int unit = world.units().firstAt(world.cities().tile(city)); unit != World.NONE; unit = world.units().next(unit)) {
            if (UnitRole.garrison(world.units().def(unit))) {
                return true;
            }
        }
        return false;
    }

    private static int inRange(GridTopology grid, int[] targets, int tile, int range) {
        int count = 0;
        for (int target : targets) {
            count += grid.distance(tile, target) <= range ? 1 : 0;
        }
        return count;
    }

    private static int nearest(GridTopology grid, int[] targets, int tile) {
        int best = Integer.MAX_VALUE;
        for (int target : targets) {
            best = Math.min(best, grid.distance(tile, target));
        }
        return best;
    }

    /** Чистый бомбардировщик игрока на земле с ходом: истребители сторожат, с палубы не снимаем. */
    private static boolean idleBomber(World world, int player, int unit) {
        return world.units().exists(unit) && world.units().owner(unit) == player && world.units().air(unit)
                && AirRules.bomber(world.units().def(unit)) && !AirRules.fighter(world.units().def(unit))
                && world.units().moves(unit) > 0 && world.units().carrier(unit) == World.NONE;
    }

    /** Сколько бомбардировщиков игрока на клетке. */
    private static int stack(World world, int player, int tile) {
        int count = 0;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            count += world.units().owner(unit) == player && world.units().air(unit) && AirRules.bomber(world.units().def(unit))
                    && !AirRules.fighter(world.units().def(unit)) ? 1 : 0;
        }
        return count;
    }

    /** Авианосец игрока с местом в перелёте от самолёта или рядом с ним. */
    private static int deck(World world, int player, int plane) {
        GridTopology grid = world.map().grid();
        int best = World.NONE;
        int bestDistance = Integer.MAX_VALUE;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player
                    || !TransportRules.isCarrier(world.units().def(unit)) || TransportRules.hangarSpace(world, unit) == 0) {
                continue;
            }
            int distance = grid.distance(world.units().tile(plane), world.units().tile(unit));
            if (distance <= world.units().def(plane).rebase() && distance < bestDistance) {
                bestDistance = distance;
                best = unit;
            }
        }
        return best;
    }

    /** Самолёт садится на авианосец: в том же порту — посадкой, иначе перелётом. */
    private static boolean land(World world, int plane, int carrier) {
        return world.units().tile(plane) == world.units().tile(carrier)
                ? TransportRules.board(world, plane, carrier) == TransportRules.Board.OK
                : AirRules.rebase(world, plane, world.units().tile(carrier)) == AirRules.Rebase.OK;
    }

    /** Самолёты игрока с ходом перелетают. Зовётся после вылетов, когда ясно, кому нечего делать. */
    static void rebase(World world, int player, boolean threatened) {
        int[] targets = targets(world, player);
        GridTopology grid = world.map().grid();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!idleBomber(world, player, unit)) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            int here = world.units().tile(unit);
            // Авианосец с местом в том же порту ждёт крыло: без него он не выйдет, а база на суше найдётся и потом.
            // И без целей: иначе палубы в порту стояли пустыми, а порт без конца строил им крыло (ancient, вечный мир:
            // тысячи бомбардировщиков на земле у десятка авианосцев).
            int waiting = TransportRules.carrierFor(world, unit, here);
            if (waiting != World.NONE && TransportRules.board(world, unit, waiting) == TransportRules.Board.OK
                    || targets.length == 0) {
                continue;
            }
            long hereScore = (long) inRange(grid, targets, here, def.range()) * stack(world, player, here);
            int best = World.NONE;
            long bestScore = hereScore;
            int closest = World.NONE;
            int closestDistance = nearest(grid, targets, here);
            for (int city = 0; city < world.cities().count(); city++) {
                int tile = world.cities().tile(city);
                if (tile == here || !held(world, player, city) || grid.distance(here, tile) > def.rebase()) {
                    continue;
                }
                long score = (long) inRange(grid, targets, tile, def.range()) * (1 + stack(world, player, tile));
                if (score > bestScore) {
                    bestScore = score;
                    best = tile;
                }
                int distance = nearest(grid, targets, tile);
                if (distance < closestDistance) {
                    closestDistance = distance;
                    closest = tile;
                }
            }
            if (best != World.NONE) {
                AirRules.rebase(world, unit, best);
            } else if (hereScore == 0) {
                int carrier = deck(world, player, unit);
                if ((carrier == World.NONE || !land(world, unit, carrier)) && closest != World.NONE) {
                    AirRules.rebase(world, unit, closest);
                }
            }
        }
        board(world, player);
        if (threatened) {
            cover(world, player);
        }
    }

    /** Истребители там, где врагу нечем бомбить, садятся на авианосец с местом: без самолётов он из порта не выйдет. */
    private static void board(World world, int player) {
        boolean space = false;
        for (int unit = 0; unit < world.units().slots() && !space; unit++) {
            space = world.units().exists(unit) && world.units().owner(unit) == player
                    && TransportRules.hangarSpace(world, unit) > 0;
        }
        if (!space) {
            return;
        }
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player || !world.units().air(unit)
                    || !AirRules.fighter(world.units().def(unit)) || world.units().moves(unit) <= 0
                    || world.units().carrier(unit) != World.NONE || forces.airThreat(player, world.units().tile(unit)) > 0) {
                continue;
            }
            int carrier = deck(world, player, unit);
            if (carrier != World.NONE) {
                land(world, unit, carrier);
            }
        }
    }

    /** Дежурные истребители — туда, где угроза на прикрытие больше, чем у них на базе. */
    private static void cover(World world, int player) {
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        int cities = world.cities().count();
        long[] threat = new long[cities];
        for (int city = 0; city < cities; city++) {
            threat[city] = world.cities().owner(city) == player ? forces.airThreat(player, world.cities().tile(city)) : 0;
        }
        GridTopology grid = world.map().grid();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player || !AirRules.patrolling(world, unit)
                    || world.units().moves(unit) <= 0 || world.units().carrier(unit) != World.NONE) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            int here = world.units().tile(unit);
            long own = forces.airThreat(player, here);
            // Сам истребитель в прикрытии базы не считается: иначе он сравнивал бы себя с теми, кто без него.
            long need = own * 100 / (100 + Math.max(0, MilitaryPower.airCover(world, player, here) - def.attack()));
            int best = World.NONE;
            long bestNeed = need;
            for (int city = 0; city < cities; city++) {
                int tile = world.cities().tile(city);
                if (threat[city] == 0 || tile == here || !held(world, player, city)
                        || grid.distance(here, tile) > def.rebase()) {
                    continue;
                }
                long there = threat[city] * 100 / (100 + MilitaryPower.airCover(world, player, tile));
                if (there > bestNeed) {
                    bestNeed = there;
                    best = tile;
                }
            }
            if (best != World.NONE && AirRules.rebase(world, unit, best) == AirRules.Rebase.OK) {
                AirRules.patrol(world, unit);
            }
        }
    }
}
