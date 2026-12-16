package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BombardRules;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Береговая охрана: пока игрок воюет с тем, до кого можно доплыть, ему нужен боевой корабль на каждые
 * {@code coastPerShip} своих городов у общей с врагом воды (не больше {@code maxPatrols}). Свободный боевой
 * корабль ищет вражеский корабль не дальше {@code huntRange} клеток в той же воде, который ему по силам
 * (шанс победы не ниже {@link #need}: гружёный транспорт и авианосец — {@link #VALUABLE_PERMILLE}, корабль у своего
 * берега — {@link #DEFEND_PERMILLE}, иначе {@code attackPermille}; атака меньше половины {@code huntPercent} защиты
 * клетки, приведённой к порогу, отсеивается без расчёта шанса), — сначала гружёный транспорт — и бьёт его; добычи нет — корабль с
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
 * <p>Авианосец с самолётами встаёт не дальше {@link #STANDOFF_PERCENT} радиуса самолётов от вражеского города у той
 * же воды — там, где чужой налёт слабее прикрытия ({@link #station}); ближний свободный боевой корабль идёт с ним
 * охраной. Пустой, раненый или кому везде верная гибель — в порт, где на него садятся самолёты ({@link AirWing}).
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
    /**
     * Гружёный транспорт и авианосец бьют уже при таком шансе, в тысячных: размен боевого корабля на транспорт с
     * войсками или на авианосец с крылом выгоден.
     */
    private static final int VALUABLE_PERMILLE = 300;
    /** Вражеский корабль у своего берега бьют уже при таком шансе, в тысячных: берег защищают, а не ждут. */
    private static final int DEFEND_PERMILLE = 350;
    /** «У своего берега» — не дальше стольких клеток от своего города. */
    private static final int DEFEND_RADIUS = 4;

    private final MilitaryAi.Weights weights;

    public CoastGuard(MilitaryAi.Weights weights) {
        this.weights = weights;
    }

    @Override
    public int wanted(World world, int player) {
        int coastal = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && exposed(world, player, world.cities().tile(city))) {
                coastal++;
            }
        }
        return Math.min(weights.maxPatrols(), (coastal + weights.coastPerShip() - 1) / weights.coastPerShip());
    }

    /** Может ли до города доплыть враг: у него есть город у той же воды. */
    private static boolean exposed(World world, int player, int tile) {
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            if (owner != player && owner < world.playerCount() && world.diplomacy().atWar(player, owner)
                    && Forces.sharesWater(world, tile, world.cities().tile(city))) {
                return true;
            }
        }
        return false;
    }

    /** Боевой корабль игрока вне замыслов. */
    static boolean patrol(World world, int player, int unit) {
        return Forces.free(world, player, unit) && Forces.warship(world.units().def(unit));
    }

    @Override
    public void command(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        int side = 2 * weights.huntRange() + 1;
        int[] area = new int[side * side];
        boolean[] guards = new boolean[world.units().slots()];
        sailCarriers(world, player, guards, pathfinder, scratch);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!patrol(world, player, unit) || world.units().moves(unit) <= 0 || guards[unit]) {
                continue;
            }
            int prey = prey(world, unit);
            int mark = prey == World.NONE ? mark(world, unit) : World.NONE;
            int shore = prey == World.NONE && mark == World.NONE ? shore(world, unit, area) : World.NONE;
            if (prey != World.NONE) {
                hunt(world, unit, prey, pathfinder, scratch, random, trace);
            } else if (mark != World.NONE || shore != World.NONE) {
                int near = stand(world, unit, mark != World.NONE ? mark : shore, area);
                if (near != World.NONE && near != world.units().tile(unit)) {
                    UnitMovement.moveToward(world, unit, near, pathfinder, scratch);
                }
            } else if (world.units().order(unit) != UnitOrder.SENTRY.ordinal()
                    || world.cityAt(world.units().tile(unit)) == World.NONE) {
                goHome(world, unit, pathfinder, scratch);
            }
        }
    }

    /** Авианосцы вне замыслов: с самолётами — на стоянку у цели с охраной, пустые и раненые — в порт. */
    private void sailCarriers(World world, int player, boolean[] guards, Pathfinder pathfinder,
                              Pathfinder.Scratch scratch) {
        long[] threat = null;
        long[] cover = null;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.free(world, player, unit) || !TransportRules.isCarrier(world.units().def(unit))
                    || world.units().moves(unit) <= 0) {
                continue;
            }
            int reach = planeRange(world, unit);
            int stand = World.NONE;
            if (reach > 0 && world.units().hitPoints(unit) == world.units().maxHitPoints(unit) && wave(world, unit)) {
                if (threat == null) {
                    threat = ProductionPlanner.Weights.DEFAULT.forces(world).airThreatMap(player);
                    cover = MilitaryPower.airCoverMap(world, player);
                }
                stand = station(world, unit, Math.max(1, reach * STANDOFF_PERCENT / 100), threat, cover);
            }
            if (stand == World.NONE) {
                if (world.units().order(unit) != UnitOrder.SENTRY.ordinal()
                        || world.cityAt(world.units().tile(unit)) == World.NONE) {
                    goHome(world, unit, pathfinder, scratch);
                }
                continue;
            }
            if (stand != world.units().tile(unit)) {
                UnitMovement.moveToward(world, unit, stand, pathfinder, scratch);
            }
            guard(world, unit, guards, pathfinder, scratch);
        }
    }

    /**
     * Стоянка авианосца: у каждого вражеского города у той же воды — клетка не дальше {@code standoff} с наименьшим
     * риском {@code налёт / (налёт + прикрытие + корпус)} (налёт — {@link MilitaryPower#airThreatMap}, прикрытие —
     * истребители на суше и на борту), при равенстве — ближняя; из стоянок — лучшая по {@code (1 − риск) / (1 + путь)},
     * город — цель своего похода — желаннее. Так авианосец бьёт туда, где у врага слабая авиация, а у сильной без своих
     * истребителей не стоит.
     *
     * @return клетка или {@link World#NONE}: стоять негде или везде верная гибель
     */
    private static int station(World world, int carrier, int standoff, long[] threat, long[] cover) {
        GridTopology grid = world.map().grid();
        int player = world.units().owner(carrier);
        int from = world.units().tile(carrier);
        int body = Forces.bodyOf(world, from);
        long deck = 0;
        for (int unit = world.units().firstAt(from); unit != World.NONE; unit = world.units().next(unit)) {
            if (world.units().carrier(unit) == carrier && AirRules.fighter(world.units().def(unit))) {
                deck += world.units().def(unit).attack();
            }
        }
        int coverPercent = ProductionPlanner.Weights.DEFAULT.coverPercent();
        // Корпус сам держит удар: защита на здоровье — в тех же единицах, что обстрел на скорострельность у налёта.
        long hull = (long) world.units().def(carrier).defense() * world.units().maxHitPoints(carrier);
        int[] area = new int[(2 * standoff + 1) * (2 * standoff + 1)];
        int best = World.NONE;
        long bestScore = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            int target = world.cities().tile(city);
            int owner = world.cities().owner(city);
            if (owner == player || owner >= world.playerCount() || !DiplomacyRules.atWar(world, player, owner)
                    || !Forces.touches(world, target, body)) {
                continue;
            }
            int count = grid.area(target, standoff, area);
            int stand = World.NONE;
            long safest = 0;
            int nearest = 0;
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                if (!world.map().isWater(tile) || world.waterBodyOf(tile) != body
                        || tile != from && UnitMovement.canStand(world, carrier, tile) != UnitMovement.Move.OK) {
                    continue;
                }
                long shield = (cover[tile] + deck) * coverPercent / 100 + hull;
                long risk = threat[tile] * 1000 / (threat[tile] + shield);
                int distance = grid.distance(from, tile);
                if (stand == World.NONE || risk < safest || risk == safest && distance < nearest) {
                    stand = tile;
                    safest = risk;
                    nearest = distance;
                }
            }
            if (stand == World.NONE) {
                continue;
            }
            long score = (campaignTarget(world, player, target) ? CAMPAIGN_SHORE : 1) * (1000 - safest) * 1000L
                    / (1 + nearest);
            if (score > bestScore) {
                bestScore = score;
                best = stand;
            }
        }
        return best;
    }

    /**
     * Наберут ли самолёты на палубах авианосцев игрока на этой клетке волну, которая открывает цель
     * ({@link Barrage#MIN_WING}, или все палубы, если их меньше): по одному самолёту не летают, и авианосец с остатком
     * сбитого крыла стоял бы в море без дела, а в порту на него сядут новые.
     */
    private static boolean wave(World world, int carrier) {
        int player = world.units().owner(carrier);
        int aboard = 0;
        int decks = 0;
        for (int unit = world.units().firstAt(world.units().tile(carrier)); unit != World.NONE; unit = world.units().next(unit)) {
            if (world.units().owner(unit) != player) {
                continue;
            }
            decks += TransportRules.isCarrier(world.units().def(unit)) ? world.units().def(unit).capacity() : 0;
            aboard += world.units().carrier(unit) != World.NONE ? 1 : 0;
        }
        return aboard >= Math.min(Barrage.MIN_WING, decks);
    }

    /** Наименьший радиус самолётов на борту; ноль — на борту пусто. */
    private static int planeRange(World world, int carrier) {
        int reach = 0;
        for (int unit = world.units().firstAt(world.units().tile(carrier)); unit != World.NONE; unit = world.units().next(unit)) {
            if (world.units().carrier(unit) == carrier) {
                int range = world.units().def(unit).range();
                reach = reach == 0 ? range : Math.min(reach, range);
            }
        }
        return reach;
    }

    /** Ближний свободный боевой корабль идёт к авианосцу охраной: в этот ход он занят. */
    private void guard(World world, int carrier, boolean[] guards, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        GridTopology grid = world.map().grid();
        int player = world.units().owner(carrier);
        int tile = world.units().tile(carrier);
        int body = Forces.bodyOf(world, tile);
        int best = World.NONE;
        int bestDistance = weights.huntRange() + 1;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!patrol(world, player, unit) || guards[unit] || world.units().moves(unit) <= 0
                    || Forces.bodyOf(world, world.units().tile(unit)) != body) {
                continue;
            }
            int distance = grid.distance(world.units().tile(unit), tile);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = unit;
            }
        }
        if (best != World.NONE) {
            guards[best] = true;
            UnitMovement.moveToward(world, best, tile, pathfinder, scratch);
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
        int player = world.units().owner(ship);
        int from = world.units().tile(ship);
        int body = Forces.bodyOf(world, from);
        long power = CombatRules.attackPower(world, ship);
        int best = World.NONE;
        long bestScore = 0;
        for (int other = 0; other < world.units().slots(); other++) {
            if (!world.units().exists(other) || !world.units().def(other).tags().contains(UnitTags.TAG_SEA)
                    || !DiplomacyRules.atWar(world, player, world.units().owner(other))) {
                continue;
            }
            int tile = world.units().tile(other);
            int distance = grid.distance(from, tile);
            if (distance > weights.huntRange() || !world.map().isWater(tile) || world.waterBodyOf(tile) != body) {
                continue;
            }
            // Шанс, а не «атака не меньше защиты»: с прежним фильтром броненосец (5.6) никогда не шёл на броненосец и
            // конвой под охраной не трогали — морских боёв было ~90 на партию standard3 при ~1300 боевых кораблях.
            int need = need(world, player, tile);
            if (power * 100 < (long) CombatRules.defensePower(world, tile) * weights.huntPercent() * need
                    / weights.attackPermille() / 2
                    || chanceFrom(world, ship, tile) * 1000 < need) {
                continue;
            }
            UnitDef def = world.units().def(other);
            boolean wanted = world.units().cargoCount(other) > 0 || TransportRules.isCarrier(def);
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
        UnitDef def = world.units().def(ship);
        if (!BombardRules.shooter(def) || world.units().hitPoints(ship) < world.units().maxHitPoints(ship)) {
            return World.NONE;
        }
        GridTopology grid = world.map().grid();
        int player = world.units().owner(ship);
        int from = world.units().tile(ship);
        int body = Forces.bodyOf(world, from);
        int best = World.NONE;
        long bestScore = 0;
        for (int other = 0; other < world.units().slots(); other++) {
            if (!world.units().exists(other) || !world.units().def(other).tags().contains(UnitTags.TAG_SEA)
                    || !DiplomacyRules.atWar(world, player, world.units().owner(other))) {
                continue;
            }
            int tile = world.units().tile(other);
            int distance = grid.distance(from, tile);
            if (distance > weights.huntRange() || !world.map().isWater(tile) || world.waterBodyOf(tile) != body
                    || BombardRules.victim(world, def, tile) == World.NONE) {
                continue;
            }
            long score = world.units().def(other).cost() * 1000L / (1 + distance);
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
        int from = world.units().tile(ship);
        int body = Forces.bodyOf(world, from);
        int count = grid.area(target, world.units().def(ship).bombardRange(), area);
        int best = World.NONE;
        int bestFar = 0;
        int bestNear = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile == target || !world.map().isWater(tile) || world.waterBodyOf(tile) != body
                    || tile != from && UnitMovement.canStand(world, ship, tile) != UnitMovement.Move.OK) {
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
        if (!BombardRules.shooter(world.units().def(ship)) || world.units().hitPoints(ship) < world.units().maxHitPoints(ship)) {
            return World.NONE;
        }
        return coast(world, ship, area);
    }

    /**
     * Лучшая цель на вражеском берегу: город — цель своего похода — в первую очередь, ближний — раньше дальнего;
     * улучшения на берегу не дальше {@code huntRange} ценятся слабее городов.
     *
     * @return клетка или {@link World#NONE}
     */
    private int coast(World world, int ship, int[] area) {
        GridTopology grid = world.map().grid();
        int player = world.units().owner(ship);
        int from = world.units().tile(ship);
        int body = Forces.bodyOf(world, from);
        int best = World.NONE;
        long bestScore = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            int tile = world.cities().tile(city);
            int owner = world.cities().owner(city);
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
        for (int unit = 0; unit < world.units().slots(); unit++) {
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
        if (grid.distance(world.units().tile(ship), prey) > 1) {
            int near = approach(world, ship, prey);
            if (near != World.NONE) {
                UnitMovement.moveToward(world, ship, near, pathfinder, scratch);
            }
        }
        if (grid.distance(world.units().tile(ship), prey) != 1 || world.units().moves(ship) <= 0
                || CombatRules.winChance(world, ship, prey) * 1000 < need(world, world.units().owner(ship), prey)) {
            return;
        }
        CombatRules.Rounds rounds = new CombatRules.Rounds();
        int player = world.units().owner(ship);
        Forces.fight(world, ship, prey, random, rounds, trace);
        trace.hunted(player, ship, prey,
                world.units().exists(ship) && rounds.retreated() != CombatRules.Rounds.ATTACKER);
    }

    /**
     * Какой шанс победы нужен, чтобы бить корабли на клетке, в тысячных: гружёный транспорт или авианосец —
     * {@link #VALUABLE_PERMILLE}, корабль у своего берега — {@link #DEFEND_PERMILLE}, иначе — {@code attackPermille}.
     */
    private int need(World world, int player, int tile) {
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (world.units().owner(unit) != player && (world.units().cargoCount(unit) > 0
                    || TransportRules.isCarrier(world.units().def(unit)))) {
                return Math.min(VALUABLE_PERMILLE, weights.attackPermille());
            }
        }
        GridTopology grid = world.map().grid();
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && grid.distance(world.cities().tile(city), tile) <= DEFEND_RADIUS) {
                return Math.min(DEFEND_PERMILLE, weights.attackPermille());
            }
        }
        return weights.attackPermille();
    }

    /** Шанс победы над кораблями на клетке, если подойти к ней ({@link #approach}); подойти некуда — ноль. */
    private static double chanceFrom(World world, int ship, int tile) {
        int from = approach(world, ship, tile);
        return from == World.NONE ? 0 : CombatRules.winChanceFrom(world, ship, from, tile);
    }

    /** Свободная клетка воды рядом с добычей, ближайшая к кораблю. */
    private static int approach(World world, int ship, int prey) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.units().tile(ship);
        int best = World.NONE;
        for (int d = 0; d < directions; d++) {
            int tile = neighbors[prey * directions + d];
            if (tile != GridTopology.NO_TILE && world.map().isWater(tile)
                    && (tile == from || UnitMovement.canStand(world, ship, tile) == UnitMovement.Move.OK)
                    && (best == World.NONE || grid.distance(from, tile) < grid.distance(from, best))) {
                best = tile;
            }
        }
        return best;
    }

    /** Идёт в ближайший свой порт у своей воды и встаёт там часовым. */
    private static void goHome(World world, int ship, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        int player = world.units().owner(ship);
        int from = world.units().tile(ship);
        int city = world.cityAt(from);
        if (city != World.NONE && world.cities().owner(city) == player) {
            UnitOrders.sentry(world, ship);
            return;
        }
        GridTopology grid = world.map().grid();
        int body = Forces.bodyOf(world, from);
        int home = World.NONE;
        for (int other = 0; other < world.cities().count(); other++) {
            int tile = world.cities().tile(other);
            if (world.cities().owner(other) == player && Forces.touches(world, tile, body)
                    && (home == World.NONE || grid.distance(from, tile) < grid.distance(from, home))) {
                home = tile;
            }
        }
        if (home == World.NONE) {
            return;
        }
        UnitMovement.moveToward(world, ship, home, pathfinder, scratch);
        if (world.units().tile(ship) == home) {
            UnitOrders.sentry(world, ship);
        }
    }
}
