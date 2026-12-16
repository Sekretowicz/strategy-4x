package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Перевозка ударной группы морем. Бойцы, транспорты и корабли охраны сходятся в порт. Конвой отплывает,
 * когда в порту на транспорты помещаются бойцы с нужной атакой ({@code launchPercent}) и с ними есть
 * боевой корабль; без охраны выходят только транспорты с обеими морскими ролями (галеры Civ3). Тогда
 * игрок объявляет войну, бойцы садятся на борт, и конвой идёт к воде у места высадки одной клеткой:
 * шаг делают все корабли разом, пока у всех есть ход, — охрана на той же клетке защищает транспорт.
 * В конце пути морская пехота, если корабль у самого города, бьёт по нему с борта, остальные сходят
 * на берег рядом с городом и дальше идут сухопутной группой ({@link StackAssault}). Опустевшие корабли
 * свободны: замысел снова наберёт их и поведёт в порт за подкреплением.
 */
public final class Convoy implements Commander {

    private final MilitaryAi.Weights weights;

    public Convoy(MilitaryAi.Weights weights) {
        this.weights = weights;
    }

    @Override
    public void command(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        toPort(world, campaign, pathfinder, scratch);
        if (!anyLoaded(world, campaign)) {
            depart(world, campaign, trace);
        }
        sail(world, campaign, pathfinder, scratch, trace);
        land(world, campaign, random, trace);
    }

    /** Бойцы, пустые транспорты и ещё не вышедшая охрана идут в порт. */
    private static void toPort(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        int player = campaign.player();
        int target = campaign.targetTile();
        int port = campaign.muster();
        SharedPaths paths = new SharedPaths();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().tile(unit) == port) {
                continue;
            }
            boolean troop = Forces.member(world, player, unit, UnitOrder.ASSAULT, target)
                    && world.units().orderJob(unit) == Forces.GATHERING && world.units().carrier(unit) == World.NONE
                    && world.continentOf(world.units().tile(unit)) == world.continentOf(port);
            boolean ship = Forces.member(world, player, unit, UnitOrder.FERRY, target) && world.units().cargoCount(unit) == 0
                    || Forces.member(world, player, unit, UnitOrder.ESCORT, target)
                    && world.units().orderJob(unit) == Forces.GATHERING;
            if (troop || ship) {
                paths.moveToward(world, unit, port, pathfinder, scratch);
            }
        }
    }

    private static boolean anyLoaded(World world, Campaign campaign) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, campaign.player(), unit, UnitOrder.FERRY, campaign.targetTile())
                    && world.units().cargoCount(unit) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Посадка и отплытие, когда в порту хватает сил, мест и охраны. */
    private void depart(World world, Campaign campaign, MilitaryTrace trace) {
        int player = campaign.player();
        int target = campaign.targetTile();
        int port = campaign.muster();
        // Кто едет: сначала нападающие посильнее, потом прикрытие; сколько поместится на транспорты в порту.
        int[] troops = new int[world.units().slots()];
        int count = 0;
        int places = 0;
        boolean alone = true;
        int escorts = 0;
        for (int unit = world.units().firstAt(port); unit != World.NONE; unit = world.units().next(unit)) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target) && world.units().carrier(unit) == World.NONE) {
                troops[count++] = unit;
            } else if (Forces.member(world, player, unit, UnitOrder.FERRY, target) && world.units().moves(unit) > 0) {
                places += TransportRules.freeSpace(world, unit);
                alone &= Forces.selfEscorting(world.units().def(unit));
            } else if (Forces.member(world, player, unit, UnitOrder.ESCORT, target) && world.units().moves(unit) > 0) {
                escorts++;
            }
        }
        if (count == 0 || places == 0) {
            return;
        }
        sortByAttack(world, troops, count);
        long power = 0;
        int going = Math.min(count, places);
        for (int i = 0; i < going; i++) {
            power += Forces.attacker(world.units().def(troops[i])) ? CombatRules.attackPower(world, troops[i]) : 0;
        }
        // Следующая волна идёт на подмогу первой: её сила считается вместе с теми, кто уже в пути и на берегу.
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target) && Forces.attacker(world.units().def(unit))
                    && (world.units().carrier(unit) != World.NONE || world.units().orderJob(unit) == Forces.UNDER_WAY)) {
                power += CombatRules.attackPower(world, unit);
            }
        }
        if (power * 100 < campaign.need() * weights.launchPercent() || escorts == 0 && !alone
                || !Forces.groupWears(world, player, target, weights.wearPermille())) {
            return;
        }
        for (int i = 0; i < going; i++) {
            for (int ship = world.units().firstAt(port); ship != World.NONE; ship = world.units().next(ship)) {
                if (Forces.member(world, player, ship, UnitOrder.FERRY, target) && world.units().moves(ship) > 0
                        && TransportRules.board(world, troops[i], ship) == TransportRules.Board.OK) {
                    break;
                }
            }
        }
        int loaded = 0;
        boolean selfEscorting = true;
        for (int unit = world.units().firstAt(port); unit != World.NONE; unit = world.units().next(unit)) {
            boolean ferry = Forces.member(world, player, unit, UnitOrder.FERRY, target) && world.units().cargoCount(unit) > 0;
            if (ferry || Forces.member(world, player, unit, UnitOrder.ESCORT, target) && world.units().moves(unit) > 0) {
                world.units().setOrder(unit, world.units().order(unit), target, Forces.UNDER_WAY);
            }
            loaded += ferry ? 1 : 0;
            selfEscorting &= !ferry || Forces.selfEscorting(world.units().def(unit));
        }
        DiplomacyRules.declareWar(world, player, campaign.enemy());
        trace.launched(campaign, going);
        trace.departed(campaign, loaded, escorts, selfEscorting);
    }

    /** Сортирует бойцов: нападающие по атаке, от сильного, за ними прикрытие; при равенстве — по номеру. */
    private static void sortByAttack(World world, int[] units, int count) {
        for (int i = 1; i < count; i++) {
            int unit = units[i];
            long key = weight(world, unit);
            int j = i - 1;
            while (j >= 0 && (weight(world, units[j]) < key || weight(world, units[j]) == key && units[j] > unit)) {
                units[j + 1] = units[j];
                j--;
            }
            units[j + 1] = unit;
        }
    }

    private static long weight(World world, int unit) {
        return Forces.attacker(world.units().def(unit)) ? 1 + CombatRules.attackPower(world, unit) : 0;
    }

    /** Конвои идут к воде у места высадки: все корабли клетки — шаг в шаг. */
    private static void sail(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                             MilitaryTrace trace) {
        int player = campaign.player();
        int target = campaign.targetTile();
        int[] ships = new int[world.units().slots()];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.FERRY, target) || world.units().cargoCount(unit) == 0
                    || leaderOf(world, campaign, world.units().tile(unit)) != unit) {
                continue;
            }
            int tile = world.units().tile(unit);
            int count = 0;
            int escorts = 0;
            boolean selfEscorting = true;
            for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
                boolean ferry = Forces.member(world, player, other, UnitOrder.FERRY, target)
                        && world.units().cargoCount(other) > 0;
                boolean escort = Forces.member(world, player, other, UnitOrder.ESCORT, target)
                        && world.units().orderJob(other) == Forces.UNDER_WAY;
                if (ferry || escort) {
                    ships[count++] = other;
                    escorts += escort ? 1 : 0;
                    selfEscorting &= !ferry || Forces.selfEscorting(world.units().def(other));
                }
            }
            if (!arrived(world, campaign, tile)) {
                int[] path = UnitMovement.path(world, unit, campaign.drop(), pathfinder, scratch);
                for (int step = 1; step < path.length; step++) {
                    boolean able = true;
                    for (int i = 0; i < count; i++) {
                        able &= UnitMovement.canMove(world, ships[i], path[step]) == UnitMovement.Move.OK;
                    }
                    if (!able) {
                        break;
                    }
                    for (int i = 0; i < count; i++) {
                        UnitMovement.move(world, ships[i], path[step]);
                    }
                    if (arrived(world, campaign, path[step])) {
                        break;
                    }
                }
            }
            for (int i = 0; i < count; i++) {
                if (Forces.member(world, player, ships[i], UnitOrder.FERRY, target)) {
                    trace.sailed(campaign, ships[i], world.units().cargoCount(ships[i]), escorts,
                            escorts == 0 && !selfEscorting);
                }
            }
        }
    }

    /** Первый по номеру гружёный транспорт замысла на клетке: он ведёт конвой. */
    private static int leaderOf(World world, Campaign campaign, int tile) {
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (Forces.member(world, campaign.player(), unit, UnitOrder.FERRY, campaign.targetTile())
                    && world.units().cargoCount(unit) > 0) {
                int leader = unit;
                for (int other = world.units().next(unit); other != World.NONE; other = world.units().next(other)) {
                    if (other < leader && Forces.member(world, campaign.player(), other, UnitOrder.FERRY,
                            campaign.targetTile()) && world.units().cargoCount(other) > 0) {
                        leader = other;
                    }
                }
                return leader;
            }
        }
        return World.NONE;
    }

    /**
     * Дошёл ли конвой: стоит у места высадки или у самого города — там, откуда есть что делать: рядом суша у
     * города, куда можно сойти, или на борту морская пехота, которая ударит с воды. Иначе конвой вставал у
     * города на воде без берега под высадку и стоял там без конца (прогон «WWII in the Pacific», Коми).
     */
    private static boolean arrived(World world, Campaign campaign, int tile) {
        if (tile == campaign.drop()) {
            return true;
        }
        GridTopology grid = world.map().grid();
        int target = campaign.targetTile();
        if (grid.distance(tile, target) != 1) {
            return false;
        }
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (world.units().carrier(unit) != World.NONE && world.units().owner(unit) == campaign.player()
                    && world.units().def(unit).tags().contains(UnitTags.TAG_AMPHIBIOUS)) {
                return true;
            }
        }
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && next != target && !world.map().isWater(next)
                    && (grid.distance(next, target) <= 1 || next == campaign.landing())
                    && !Forces.foreign(world, campaign.player(), next)) {
                return true;
            }
        }
        return false;
    }

    /** Высадка: морская пехота бьёт с борта, остальные сходят рядом с городом. */
    private void land(World world, Campaign campaign, RandomGenerator random, MilitaryTrace trace) {
        int player = campaign.player();
        int target = campaign.targetTile();
        GridTopology grid = world.map().grid();
        for (int ship = 0; ship < world.units().slots(); ship++) {
            if (!Forces.member(world, player, ship, UnitOrder.FERRY, target) || world.units().cargoCount(ship) == 0
                    || !arrived(world, campaign, world.units().tile(ship))) {
                continue;
            }
            int tile = world.units().tile(ship);
            for (int unit = world.units().firstAt(tile); unit != World.NONE; ) {
                int next = world.units().next(unit);
                if (world.units().carrier(unit) == ship && world.units().moves(unit) > 0) {
                    UnitDef def = world.units().def(unit);
                    double chance = def.tags().contains(UnitTags.TAG_AMPHIBIOUS) && grid.distance(tile, target) == 1
                            ? CombatRules.winChance(world, unit, target) : -1;
                    if (chance * 1000 >= weights.wearPermille() && (chance * 1000 >= weights.attackPermille()
                            || ahead(world, campaign, tile))) {
                        StackAssault.strike(world, campaign, unit, true, random, trace);
                        if (Forces.done(world, campaign)) {
                            trace.captured(campaign);
                            Forces.release(world, player, target);
                            return;
                        }
                    } else {
                        disembark(world, campaign, unit, trace);
                    }
                }
                unit = next;
            }
            if (world.units().cargoCount(ship) == 0) {
                UnitOrders.wake(world, ship);
                if (!anyLoadedAt(world, campaign, tile)) {
                    for (int escort = world.units().firstAt(tile); escort != World.NONE; escort = world.units().next(escort)) {
                        if (Forces.member(world, player, escort, UnitOrder.ESCORT, target)) {
                            UnitOrders.wake(world, escort);
                        }
                    }
                }
            }
        }
    }

    /** Хватает ли у бойцов на борту перевеса, чтобы бить и с шансом пониже. */
    private boolean ahead(World world, Campaign campaign, int tile) {
        long power = 0;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (Forces.member(world, campaign.player(), unit, UnitOrder.ASSAULT, campaign.targetTile())
                    && world.units().def(unit).tags().contains(UnitTags.TAG_AMPHIBIOUS)) {
                power += CombatRules.attackPower(world, unit);
            }
        }
        return power * 100 >= (long) CombatRules.defensePower(world, campaign.targetTile()) * weights.siegePercent();
    }

    private static boolean anyLoadedAt(World world, Campaign campaign, int tile) {
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (Forces.member(world, campaign.player(), unit, UnitOrder.FERRY, campaign.targetTile())
                    && world.units().cargoCount(unit) > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Боец сходит на соседнюю сушу рядом с городом — где защищаться легче всего; пустой город он занимает
     * сразу; если город в глубине материка — в место высадки (свой плацдарм). Сошедший выступает
     * сухопутной группой.
     */
    private static void disembark(World world, Campaign campaign, int unit, MilitaryTrace trace) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.units().tile(unit);
        int target = campaign.targetTile();
        int best = World.NONE;
        int bestScore = Integer.MIN_VALUE;
        for (int d = 0; d < directions; d++) {
            int tile = neighbors[from * directions + d];
            if (tile == GridTopology.NO_TILE || world.map().isWater(tile)) {
                continue;
            }
            boolean near = grid.distance(tile, target) <= 1;
            if (!near && tile != campaign.landing() || UnitMovement.canMove(world, unit, tile) != UnitMovement.Move.OK) {
                continue;
            }
            // Рядом с целью лучше, чем на месте высадки вдали от неё (своём плацдарме).
            int score = tile == target ? Integer.MAX_VALUE
                    : world.map().defenseBonusPercent(tile) + (near ? 1000 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        if (best != World.NONE && UnitMovement.move(world, unit, best) == UnitMovement.Move.OK) {
            Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.UNDER_WAY);
            trace.landed(campaign, unit, best);
        }
    }
}
