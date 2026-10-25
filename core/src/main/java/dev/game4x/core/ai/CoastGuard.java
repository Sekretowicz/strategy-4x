package dev.game4x.core.ai;

import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Береговая охрана: пока игрок воюет с тем, до кого можно доплыть, ему нужен боевой корабль на каждые
 * {@code coastPerShip} своих городов у общей с врагом воды (не больше {@code maxPatrols}). Свободный боевой
 * корабль ищет вражеский корабль не дальше {@code huntRange} клеток в той же воде, который ему по силам
 * (атака не меньше {@code huntPercent} защиты клетки), — сначала гружёный транспорт — и бьёт его, если шанс не ниже {@code attackPermille}; добычи нет — корабль с
 * обстрелом и целым корпусом идёт к вражескому городу у той же воды и встаёт рядом: по городу бьёт
 * {@link Barrage} после всех передвижений (сначала по цели своего похода, иначе по ближнему городу; корабль у
 * чужих стен размягчает оборону штурму и без похода). Остальные и раненые идут в ближайший свой порт у этой воды и
 * встают там часовыми (проснутся, когда враг подойдёт; раненый там чинится). С варварами воюют все, поэтому их
 * корабли — тоже добыча, но ради одних варваров флот не строится.
 */
public final class CoastGuard implements Fleet {

    /** Гружёный транспорт — добыча во столько раз желаннее. */
    private static final int LOADED_PREY = 3;
    /** Город — цель своего похода — для обстрела во столько раз желаннее. */
    private static final int CAMPAIGN_SHORE = 4;

    private final MilitaryAi.Weights weights;

    public CoastGuard(MilitaryAi.Weights weights) {
        this.weights = weights;
    }

    @Override
    public int wanted(World world, int player) {
        int coastal = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player && exposed(world, player, world.cityTile(city))) {
                coastal++;
            }
        }
        return Math.min(weights.maxPatrols(), (coastal + weights.coastPerShip() - 1) / weights.coastPerShip());
    }

    /** Может ли до города доплыть враг: у него есть город у той же воды. */
    private static boolean exposed(World world, int player, int tile) {
        for (int city = 0; city < world.cityCount(); city++) {
            int owner = world.cityOwner(city);
            if (owner != player && owner < world.playerCount() && world.atWar(player, owner)
                    && Forces.sharesWater(world, tile, world.cityTile(city))) {
                return true;
            }
        }
        return false;
    }

    /** Боевой корабль игрока вне замыслов. */
    static boolean patrol(World world, int player, int unit) {
        return Forces.free(world, player, unit) && Forces.warship(world.unitDef(unit));
    }

    @Override
    public void command(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!patrol(world, player, unit) || world.unitMoves(unit) <= 0) {
                continue;
            }
            int prey = prey(world, unit);
            int shore = prey == World.NONE ? shore(world, unit) : World.NONE;
            if (prey != World.NONE) {
                hunt(world, unit, prey, pathfinder, scratch, random, trace);
            } else if (shore != World.NONE) {
                int near = approach(world, unit, shore);
                if (near != World.NONE && near != world.unitTile(unit)) {
                    UnitRules.moveToward(world, unit, near, pathfinder, scratch);
                }
            } else if (world.unitOrder(unit) != UnitOrder.SENTRY.ordinal()
                    || world.cityAt(world.unitTile(unit)) == World.NONE) {
                goHome(world, unit, pathfinder, scratch);
            }
        }
    }

    /**
     * Лучшая добыча корабля: клетка вражеского корабля в той же воде не дальше {@code huntRange}, который
     * по грубой оценке ему по силам; гружёный транспорт — в первую очередь, ближний — раньше дальнего.
     *
     * @return клетка или {@link World#NONE}
     */
    private int prey(World world, int ship) {
        GridTopology grid = world.map().grid();
        int player = world.unitOwner(ship);
        int from = world.unitTile(ship);
        int body = Forces.bodyOf(world, from);
        long power = CombatRules.attackPower(world, ship);
        int best = World.NONE;
        long bestScore = 0;
        for (int other = 0; other < world.unitSlots(); other++) {
            if (!world.unitExists(other) || !world.unitDef(other).tags().contains(UnitRules.TAG_SEA)
                    || !DiplomacyRules.atWar(world, player, world.unitOwner(other))) {
                continue;
            }
            int tile = world.unitTile(other);
            int distance = grid.distance(from, tile);
            if (distance > weights.huntRange() || !world.map().isWater(tile) || world.waterBodyOf(tile) != body
                    || power * 100 < (long) CombatRules.defensePower(world, tile) * weights.huntPercent()) {
                continue;
            }
            long score = (world.cargoCount(other) > 0 ? LOADED_PREY : 1) * 1000L / (1 + distance);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /**
     * Вражеский город у той же воды, который корабль пойдёт обстреливать: цель своего похода — в первую очередь,
     * ближний — раньше дальнего. Без обстрела или с раненым корпусом — никакой: раненый чинится в порту.
     *
     * @return клетка города или {@link World#NONE}
     */
    private static int shore(World world, int ship) {
        if (world.unitDef(ship).bombard() <= 0 || world.unitHitPoints(ship) < world.unitMaxHitPoints(ship)) {
            return World.NONE;
        }
        GridTopology grid = world.map().grid();
        int player = world.unitOwner(ship);
        int from = world.unitTile(ship);
        int body = Forces.bodyOf(world, from);
        int best = World.NONE;
        long bestScore = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            int tile = world.cityTile(city);
            int owner = world.cityOwner(city);
            if (owner == player || owner >= world.playerCount() || !DiplomacyRules.atWar(world, player, owner)
                    || !Forces.touches(world, tile, body)) {
                continue;
            }
            long score = (campaignTarget(world, player, tile) ? CAMPAIGN_SHORE : 1) * 1000L
                    / (1 + grid.distance(from, tile));
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /** Идёт ли на эту клетку поход игрока: у какого-нибудь его юнита приказ штурма с этой целью. */
    private static boolean campaignTarget(World world, int player, int tile) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, tile)) {
                return true;
            }
        }
        return false;
    }

    /** Подходит к добыче и бьёт, если дошёл и шанс хорош. */
    private void hunt(World world, int ship, int prey, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                      RandomGenerator random, MilitaryTrace trace) {
        GridTopology grid = world.map().grid();
        if (grid.distance(world.unitTile(ship), prey) > 1) {
            int near = approach(world, ship, prey);
            if (near != World.NONE) {
                UnitRules.moveToward(world, ship, near, pathfinder, scratch);
            }
        }
        if (grid.distance(world.unitTile(ship), prey) != 1 || world.unitMoves(ship) <= 0
                || CombatRules.winChance(world, ship, prey) * 1000 < weights.attackPermille()) {
            return;
        }
        CombatRules.Rounds rounds = new CombatRules.Rounds();
        int player = world.unitOwner(ship);
        Forces.fight(world, ship, prey, random, rounds, trace);
        trace.hunted(player, ship, prey,
                world.unitExists(ship) && rounds.retreated() != CombatRules.Rounds.ATTACKER);
    }

    /** Свободная клетка воды рядом с добычей, ближайшая к кораблю. */
    private static int approach(World world, int ship, int prey) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.unitTile(ship);
        int best = World.NONE;
        for (int d = 0; d < directions; d++) {
            int tile = neighbors[prey * directions + d];
            if (tile != GridTopology.NO_TILE && world.map().isWater(tile)
                    && (tile == from || UnitRules.canStand(world, ship, tile) == UnitRules.Move.OK)
                    && (best == World.NONE || grid.distance(from, tile) < grid.distance(from, best))) {
                best = tile;
            }
        }
        return best;
    }

    /** Идёт в ближайший свой порт у своей воды и встаёт там часовым. */
    private static void goHome(World world, int ship, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        int player = world.unitOwner(ship);
        int from = world.unitTile(ship);
        int city = world.cityAt(from);
        if (city != World.NONE && world.cityOwner(city) == player) {
            UnitRules.sentry(world, ship);
            return;
        }
        GridTopology grid = world.map().grid();
        int body = Forces.bodyOf(world, from);
        int home = World.NONE;
        for (int other = 0; other < world.cityCount(); other++) {
            int tile = world.cityTile(other);
            if (world.cityOwner(other) == player && Forces.touches(world, tile, body)
                    && (home == World.NONE || grid.distance(from, tile) < grid.distance(from, home))) {
                home = tile;
            }
        }
        if (home == World.NONE) {
            return;
        }
        UnitRules.moveToward(world, ship, home, pathfinder, scratch);
        if (world.unitTile(ship) == home) {
            UnitRules.sentry(world, ship);
        }
    }
}
