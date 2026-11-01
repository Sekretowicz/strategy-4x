package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.BombardRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.TransportRules;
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
 *
 * <p>Корабль, которому противник не по силам в прямом бою, стреляет по нему издали: встаёт на краю своей дальности
 * ({@link #mark}, {@link #stand}), залп даёт {@link Barrage}. Обстрел тратит весь ход, поэтому отход — следующим ходом:
 * раненый идёт чиниться в порт. Кроме городов целью обстрела служат улучшения на чужом берегу.
 *
 * <p>Авианосец с самолётами идёт к вражескому городу у той же воды и держится от него на {@link #STANDOFF_PERCENT}
 * радиуса самолётов; ближний свободный боевой корабль идёт с ним охраной. Пустой или раненый — в порт, где на него
 * садятся самолёты ({@link AirWing}).
 */
public final class CoastGuard implements Fleet {

    /** Гружёный транспорт — добыча во столько раз желаннее. */
    private static final int LOADED_PREY = 3;
    /** Город — цель своего похода — для обстрела во столько раз желаннее. */
    private static final int CAMPAIGN_SHORE = 4;
    /** Пустой транспорт — добыча во столько раз желаннее боевого корабля. */
    private static final int EMPTY_PREY = 2;
    /** Чужое улучшение для обстрела стоит такой доли города, в тысячных. */
    private static final int IMPROVEMENT_SHORE = 300;
    /** Авианосец держится на такой доле радиуса самолётов от цели, в процентах. */
    private static final int STANDOFF_PERCENT = 70;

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
        int side = 2 * weights.huntRange() + 1;
        int[] area = new int[side * side];
        boolean[] guards = new boolean[world.unitSlots()];
        sailCarriers(world, player, guards, area, pathfinder, scratch);
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!patrol(world, player, unit) || world.unitMoves(unit) <= 0 || guards[unit]) {
                continue;
            }
            int prey = prey(world, unit);
            int mark = prey == World.NONE ? mark(world, unit) : World.NONE;
            int shore = prey == World.NONE && mark == World.NONE ? shore(world, unit, area) : World.NONE;
            if (prey != World.NONE) {
                hunt(world, unit, prey, pathfinder, scratch, random, trace);
            } else if (mark != World.NONE || shore != World.NONE) {
                int near = stand(world, unit, mark != World.NONE ? mark : shore, area);
                if (near != World.NONE && near != world.unitTile(unit)) {
                    UnitRules.moveToward(world, unit, near, pathfinder, scratch);
                }
            } else if (world.unitOrder(unit) != UnitOrder.SENTRY.ordinal()
                    || world.cityAt(world.unitTile(unit)) == World.NONE) {
                goHome(world, unit, pathfinder, scratch);
            }
        }
    }

    /** Авианосцы вне замыслов: с самолётами — к цели с охраной, пустые и раненые — в порт. */
    private void sailCarriers(World world, int player, boolean[] guards, int[] area, Pathfinder pathfinder,
                              Pathfinder.Scratch scratch) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!Forces.free(world, player, unit) || !TransportRules.isCarrier(world.unitDef(unit))
                    || world.unitMoves(unit) <= 0) {
                continue;
            }
            int reach = planeRange(world, unit);
            int goal = reach == 0 || world.unitHitPoints(unit) < world.unitMaxHitPoints(unit)
                    ? World.NONE : coast(world, unit, area, true);
            if (goal == World.NONE) {
                if (world.unitOrder(unit) != UnitOrder.SENTRY.ordinal()
                        || world.cityAt(world.unitTile(unit)) == World.NONE) {
                    goHome(world, unit, pathfinder, scratch);
                }
                continue;
            }
            sail(world, unit, goal, Math.max(1, reach * STANDOFF_PERCENT / 100), pathfinder, scratch);
            guard(world, unit, guards, pathfinder, scratch);
        }
    }

    /** Наименьший радиус самолётов на борту; ноль — на борту пусто. */
    private static int planeRange(World world, int carrier) {
        int reach = 0;
        for (int unit = world.firstUnitAt(world.unitTile(carrier)); unit != World.NONE; unit = world.nextUnit(unit)) {
            if (world.unitCarrier(unit) == carrier) {
                int range = world.unitDef(unit).range();
                reach = reach == 0 ? range : Math.min(reach, range);
            }
        }
        return reach;
    }

    /** Идёт к цели, пока не окажется от неё на стоянке. */
    private static void sail(World world, int ship, int goal, int standoff, Pathfinder pathfinder,
                             Pathfinder.Scratch scratch) {
        GridTopology grid = world.map().grid();
        int near = approach(world, ship, goal);
        if (near == World.NONE || grid.distance(world.unitTile(ship), goal) <= standoff) {
            return;
        }
        int[] path = UnitRules.path(world, ship, near, pathfinder, scratch);
        for (int i = 1; i < path.length && grid.distance(world.unitTile(ship), goal) > standoff; i++) {
            if (UnitRules.move(world, ship, path[i]) != UnitRules.Move.OK) {
                return;
            }
        }
    }

    /** Ближний свободный боевой корабль идёт к авианосцу охраной: в этот ход он занят. */
    private void guard(World world, int carrier, boolean[] guards, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        GridTopology grid = world.map().grid();
        int player = world.unitOwner(carrier);
        int tile = world.unitTile(carrier);
        int body = Forces.bodyOf(world, tile);
        int best = World.NONE;
        int bestDistance = weights.huntRange() + 1;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!patrol(world, player, unit) || guards[unit] || world.unitMoves(unit) <= 0
                    || Forces.bodyOf(world, world.unitTile(unit)) != body) {
                continue;
            }
            int distance = grid.distance(world.unitTile(unit), tile);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = unit;
            }
        }
        if (best != World.NONE) {
            guards[best] = true;
            UnitRules.moveToward(world, best, tile, pathfinder, scratch);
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
            UnitDef def = world.unitDef(other);
            boolean wanted = world.cargoCount(other) > 0 || TransportRules.isCarrier(def);
            long score = (wanted ? LOADED_PREY : Forces.transport(def) ? EMPTY_PREY : 1) * 1000L / (1 + distance);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /**
     * Вражеский корабль, с которым целому кораблю с обстрелом в прямом бою не тягаться (эсминец против линкора), но
     * которого он может ранить издали: дорогой — раньше дешёвого, ближний — раньше дальнего.
     *
     * @return клетка или {@link World#NONE}
     */
    private int mark(World world, int ship) {
        UnitDef def = world.unitDef(ship);
        if (!BombardRules.shooter(def) || world.unitHitPoints(ship) < world.unitMaxHitPoints(ship)) {
            return World.NONE;
        }
        GridTopology grid = world.map().grid();
        int player = world.unitOwner(ship);
        int from = world.unitTile(ship);
        int body = Forces.bodyOf(world, from);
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
                    || BombardRules.victim(world, def, tile) == World.NONE) {
                continue;
            }
            long score = world.unitDef(other).cost() * 1000L / (1 + distance);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /**
     * Откуда кораблю стрелять по клетке: вода в его дальности, как можно дальше от цели, а при равенстве — ближе к
     * кораблю.
     *
     * @return клетка или {@link World#NONE}
     */
    private static int stand(World world, int ship, int target, int[] area) {
        GridTopology grid = world.map().grid();
        int from = world.unitTile(ship);
        int body = Forces.bodyOf(world, from);
        int count = grid.area(target, world.unitDef(ship).bombardRange(), area);
        int best = World.NONE;
        int bestFar = 0;
        int bestNear = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile == target || !world.map().isWater(tile) || world.waterBodyOf(tile) != body
                    || tile != from && UnitRules.canStand(world, ship, tile) != UnitRules.Move.OK) {
                continue;
            }
            int far = grid.distance(tile, target);
            int near = grid.distance(from, tile);
            if (best == World.NONE || far > bestFar || far == bestFar && near < bestNear) {
                best = tile;
                bestFar = far;
                bestNear = near;
            }
        }
        return best;
    }

    /**
     * Что на вражеском берегу у той же воды корабль пойдёт обстреливать. Без обстрела или с раненым корпусом — ничего:
     * раненый чинится в порту.
     *
     * @return клетка или {@link World#NONE}
     */
    private int shore(World world, int ship, int[] area) {
        if (!BombardRules.shooter(world.unitDef(ship)) || world.unitHitPoints(ship) < world.unitMaxHitPoints(ship)) {
            return World.NONE;
        }
        return coast(world, ship, area, false);
    }

    /**
     * Лучшая цель на вражеском берегу: город — цель своего похода — в первую очередь, ближний — раньше дальнего;
     * улучшения на берегу не дальше {@code huntRange} ценятся слабее городов.
     *
     * @param citiesOnly только города: цель для самолётов авианосца, а не для пушек
     * @return клетка или {@link World#NONE}
     */
    private int coast(World world, int ship, int[] area, boolean citiesOnly) {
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
        if (citiesOnly) {
            return best;
        }
        int count = grid.area(from, weights.huntRange(), area);
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            int owner = world.tileOwner(tile);
            int improvements = world.tileImprovements(tile);
            if (owner == World.NONE || owner == player || owner >= world.playerCount() || improvements == 0
                    || world.map().isWater(tile) || world.cityAt(tile) != World.NONE
                    || Job.bombed(improvements) == improvements || !DiplomacyRules.atWar(world, player, owner)
                    || BombardRules.targetOwner(world, player, tile) != owner || !Forces.touches(world, tile, body)) {
                continue;
            }
            long score = (long) IMPROVEMENT_SHORE / (1 + grid.distance(from, tile));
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
