package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitCommands;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.world.World;

/**
 * Поселенцы за море. Поселенец, которому на своём материке места нет ({@link CitySites#best} ничего не дал, и
 * {@code AiPlayer} поставил его часовым), идёт в свой порт, садится на свободный транспорт ИИ ({@link Forces#transport})
 * и плывёт к лучшему месту на другом берегу ({@link CitySites#overseas}); у места сходит на сушу, а город основывает
 * обычным порядком ({@code AiPlayer.settle}: на новом материке место уже найдётся). Транспорта в порту нет —
 * зовётся свободный с той же воды, а нет и его — порт строит ({@link #waiting}, {@code ProductionPlanner}). Поселенец,
 * которому нет места и за морем, после {@link Weights#patience} ходов ожидания вливается жителем в ближайший свой
 * город, где есть место: жители не стоят часовыми до конца партии.
 * <p>
 * Своего состояния нет: транспорт помнит место приказом {@link UnitOrder#COLONIZE} (цель — клетка места; нет места —
 * клетка своего порта, куда он везёт поселенцев назад), поселенец — тем, что он на борту.
 */
final class Colonists {

    /**
     * @param patience сколько ходов поселенец без места ждёт часовым, прежде чем влиться в город: за это время
     *                 место может освободиться (город разрушен, границы сдвинулись) или найтись корабль
     * @param tries    сколько мест за морем пробовать, пока не найдётся то, куда доплыть
     */
    record Weights(int patience, int tries) {
        static final Weights DEFAULT = new Weights(10, 3);
    }

    private Colonists() {
    }

    /** Ход поселенцев игрока за море; зовётся после того, как поселенцы искали место на своём материке. */
    static void play(World world, int player, CitySites sites, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                     MilitaryTrace trace) {
        play(world, player, sites, pathfinder, scratch, trace, Weights.DEFAULT);
    }

    static void play(World world, int player, CitySites sites, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                     MilitaryTrace trace, Weights weights) {
        int speed = speed(world, player);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (stranded(world, player, unit)) {
                embark(world, unit, sites, speed, pathfinder, scratch, trace, weights);
            }
        }
        for (int ship = 0; ship < world.units().slots(); ship++) {
            if (adrift(world, player, ship)) {
                steer(world, ship, sites, speed, pathfinder, scratch);
            }
            if (world.units().exists(ship) && world.units().owner(ship) == player
                    && world.units().order(ship) == UnitOrder.COLONIZE.ordinal()) {
                sail(world, ship, sites, speed, pathfinder, scratch);
            }
        }
    }

    /**
     * Доля транспортов с поселенцами, которая доходит до места, в процентах: {@code 100 × свой / (свой + враги)}, где
     * враги — флоты тех, с кем война (с варварами она всегда), свой — свой флот плюс сам транспорт (лучший, какой
     * игрок может строить или имеет). Без войны на море — сто: без охраны транспорт топят только враги
     * (standard3: из ~3500 потерянных транспортов варвары потопили ~100, остальное — флоты держав).
     */
    static int safety(World world, int player, MilitaryPower forces) {
        long enemies = 0;
        for (int rival = 0; rival < world.playerCount() + 1; rival++) {
            if (rival != player && world.diplomacy().atWar(player, rival)) {
                enemies += forces.navy(rival);
            }
        }
        long ship = 0;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (Forces.transport(def) && available(world, player, type)) {
                ship = Math.max(ship, MilitaryPower.naval(def) * MilitaryPower.fresh(world, def));
            }
        }
        long own = forces.navy(player) + ship;
        return enemies + own <= 0 ? 100 : (int) (100 * own / (enemies + own));
    }

    /** Поселенец без места: часовой на суше (так его оставляет {@code AiPlayer.settle}). */
    static boolean stranded(World world, int player, int unit) {
        return world.units().exists(unit) && world.units().owner(unit) == player
                && world.units().def(unit).tags().contains(UnitTags.TAG_FOUNDS_CITY)
                && world.units().carrier(unit) == World.NONE && world.units().order(unit) == UnitOrder.SENTRY.ordinal();
    }

    /**
     * Сколько поселенцев ждут корабля в порту на клетке — и есть ли им куда плыть. Мест на транспортах, что стоят
     * здесь или плывут сюда, за вычетом; городу — строить транспорт на остаток.
     */
    static int waiting(World world, int player, int port, CitySites sites) {
        int settlers = 0;
        for (int unit = world.units().firstAt(port); unit != World.NONE; unit = world.units().next(unit)) {
            settlers += stranded(world, player, unit) ? 1 : 0;
        }
        if (settlers == 0 || sites.overseas(port, speed(world, player), GridTopology.NO_TILE) == GridTopology.NO_TILE) {
            return 0;
        }
        for (int ship = 0; ship < world.units().slots(); ship++) {
            if (world.units().exists(ship) && world.units().owner(ship) == player && Forces.transport(world.units().def(ship))
                    && (world.units().tile(ship) == port && Forces.free(world, player, ship)
                    || world.units().order(ship) == UnitOrder.GO_TO.ordinal() && world.units().goal(ship) == port)) {
                settlers -= TransportRules.freeSpace(world, ship);
            }
        }
        return Math.max(0, settlers);
    }

    /**
     * Свободный транспорт игрока вне порта с поселенцем на борту: везти его некуда было (место пропало, порта нет) —
     * так поселенец стоял бы на борту до конца партии (standard3 seed 113: Персия без городов с галерой в море).
     */
    private static boolean adrift(World world, int player, int ship) {
        if (!world.units().exists(ship) || world.units().owner(ship) != player || !Forces.free(world, player, ship)
                || world.units().cargoCount(ship) == 0 || world.cityAt(world.units().tile(ship)) != World.NONE) {
            return false;
        }
        for (int unit = world.units().firstAt(world.units().tile(ship)); unit != World.NONE; unit = world.units().next(unit)) {
            if (world.units().carrier(unit) == ship && world.units().def(unit).tags().contains(UnitTags.TAG_FOUNDS_CITY)) {
                return true;
            }
        }
        return false;
    }

    /** Транспорту с поселенцами без цели — место за морем с той воды, где он стоит, иначе свой порт. */
    private static void steer(World world, int ship, CitySites sites, int speed, Pathfinder pathfinder,
                              Pathfinder.Scratch scratch) {
        int player = world.units().owner(ship);
        int here = world.units().tile(ship);
        int site = sites.overseas(here, speed, GridTopology.NO_TILE);
        site = site == GridTopology.NO_TILE ? GridTopology.NO_TILE
                : reachable(world, ship, here, sites, speed, site, pathfinder, scratch);
        if (site != GridTopology.NO_TILE) {
            Forces.enlist(world, ship, UnitOrder.COLONIZE, site, 0);
            sites.reserve(site);
            return;
        }
        int port = nearestOwnPort(world, player, here);
        if (port != World.NONE) {
            Forces.enlist(world, ship, UnitOrder.COLONIZE, port, 0);
        }
    }

    /** Поселенец без места: в порт, на борт и в путь; места нет и за морем — после ожидания в город жителем. */
    private static void embark(World world, int unit, CitySites sites, int speed, Pathfinder pathfinder,
                               Pathfinder.Scratch scratch, MilitaryTrace trace, Weights weights) {
        int player = world.units().owner(unit);
        int here = world.units().tile(unit);
        int port = world.cityAt(here) != World.NONE && world.cities().owner(world.cityAt(here)) == player
                && coastal(world, here) ? here : nearestPort(world, player, here, sites, speed);
        int site = port == World.NONE ? GridTopology.NO_TILE : sites.overseas(port, speed, GridTopology.NO_TILE);
        if (site == GridTopology.NO_TILE) {
            if (world.turn() - world.units().orderTurn(unit) >= weights.patience()) {
                retire(world, unit, pathfinder, scratch, trace);
            }
            return;
        }
        if (port != here) {
            // К порту — приказом «идти»: дойдя, поселенец снова станет свободным и снова часовым без места.
            UnitOrders.goTo(world, unit, port, pathfinder, scratch);
            return;
        }
        int ship = shipAt(world, player, port, unit);
        if (ship == World.NONE) {
            call(world, player, port);
            return;
        }
        boolean fresh = world.units().order(ship) != UnitOrder.COLONIZE.ordinal();
        if (TransportRules.board(world, unit, ship) != TransportRules.Board.OK) {
            return;
        }
        if (fresh) {
            // Место выбирается по первому поселенцу; севшие следом найдут себе место рядом, сойдя на берег.
            int target = reachable(world, ship, port, sites, speed, site, pathfinder, scratch);
            if (target == GridTopology.NO_TILE) {
                TransportRules.unload(world, unit);
                UnitOrders.sentry(world, unit);
                return;
            }
            Forces.enlist(world, ship, UnitOrder.COLONIZE, target, 0);
            sites.reserve(target);
        }
        trace.colonistsSailed(player, ship, 1, world.units().goal(ship));
    }

    /**
     * Первое из лучших мест за морем, у которого есть вода, куда транспорт доплывёт; пробует не больше {@code tries}
     * мест.
     */
    private static int reachable(World world, int ship, int port, CitySites sites, int speed, int first,
                                 Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        int site = first;
        for (int attempt = 0; site != GridTopology.NO_TILE && attempt < Weights.DEFAULT.tries(); attempt++) {
            if (shore(world, ship, site, pathfinder, scratch).length > 0) {
                return site;
            }
            site = sites.overseas(port, speed, site);
        }
        return GridTopology.NO_TILE;
    }

    /** Транспорт везёт поселенцев к месту и высаживает их; место пропало — к другому или назад в порт. */
    private static void sail(World world, int ship, CitySites sites, int speed, Pathfinder pathfinder,
                             Pathfinder.Scratch scratch) {
        int player = world.units().owner(ship);
        if (world.units().cargoCount(ship) == 0) {
            UnitOrders.wake(world, ship);
            return;
        }
        int goal = world.units().goal(ship);
        int city = world.cityAt(goal);
        boolean home = city != World.NONE && world.cities().owner(city) == player;
        if (!home && (CityFounding.canFound(world, player, goal) != CityFounding.FoundCity.OK || occupied(world, player, goal))) {
            // Место заняли, пока плыли: другое с этой же воды или домой.
            int next = sites.overseas(world.units().tile(ship), speed, goal);
            next = next == GridTopology.NO_TILE ? GridTopology.NO_TILE
                    : reachable(world, ship, world.units().tile(ship), sites, speed, next, pathfinder, scratch);
            int port = next == GridTopology.NO_TILE ? nearestOwnPort(world, player, world.units().tile(ship)) : World.NONE;
            if (next == GridTopology.NO_TILE && port == World.NONE) {
                // Ни места, ни своего порта: поселенцы сходят на любую сушу рядом и ищут место пешком.
                beach(world, ship);
                UnitOrders.wake(world, ship);
                return;
            }
            goal = next != GridTopology.NO_TILE ? next : port;
            home = next == GridTopology.NO_TILE;
            Forces.enlist(world, ship, UnitOrder.COLONIZE, goal, 0);
            if (!home) {
                sites.reserve(goal);
            }
        }
        if (home) {
            if (world.units().tile(ship) != goal) {
                UnitMovement.moveToward(world, ship, goal, pathfinder, scratch);
            }
            if (world.units().tile(ship) == goal) {
                for (int unit = world.units().firstAt(goal); unit != World.NONE; ) {
                    int next = world.units().next(unit);
                    if (world.units().carrier(unit) == ship) {
                        TransportRules.unload(world, unit);
                    }
                    unit = next;
                }
                UnitOrders.wake(world, ship);
            }
            return;
        }
        GridTopology grid = world.map().grid();
        if (grid.distance(world.units().tile(ship), goal) > 1) {
            int[] path = shore(world, ship, goal, pathfinder, scratch);
            UnitMovement.moveAlong(world, ship, path, path.length - 1);
        }
        if (grid.distance(world.units().tile(ship), goal) == 1) {
            land(world, ship, goal);
        }
    }

    /** Поселенцы сходят на место (или на сушу рядом с ним); дошедший до места с ходом в запасе основывает город. */
    private static void land(World world, int ship, int site) {
        int tile = world.units().tile(ship);
        for (int unit = world.units().firstAt(tile); unit != World.NONE; ) {
            int next = world.units().next(unit);
            if (world.units().carrier(unit) == ship && world.units().moves(unit) > 0) {
                if (UnitMovement.move(world, unit, site) != UnitMovement.Move.OK) {
                    ashore(world, unit, site);
                }
                if (world.units().exists(unit) && world.units().carrier(unit) == World.NONE) {
                    UnitOrders.wake(world, unit);
                    if (world.units().tile(unit) == site && world.units().moves(unit) > 0
                            && UnitCommands.canFoundCity(world, unit) == CityFounding.FoundCity.OK) {
                        UnitCommands.foundCity(world, unit, null);
                    }
                }
            }
            unit = next;
        }
        if (world.units().cargoCount(ship) == 0) {
            UnitOrders.wake(world, ship);
        }
    }

    /** На место не сойти (там чужой юнит): на любую соседнюю сушу того же материка. */
    private static void ashore(World world, int unit, int site) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.units().tile(unit);
        for (int d = 0; d < directions; d++) {
            int next = neighbors[from * directions + d];
            if (next != GridTopology.NO_TILE && !world.map().isWater(next)
                    && world.continentOf(next) == world.continentOf(site)
                    && UnitMovement.move(world, unit, next) == UnitMovement.Move.OK) {
                return;
            }
        }
    }

    /**
     * На клетке стоит чужой юнит: поселенцу туда не сойти, пока тот не уйдёт. Без этой проверки четыре галеры четырёх
     * держав стояли у островка в одну клетку с поселенцами на борту до конца партии (standard3 seed 102).
     */
    static boolean occupied(World world, int player, int tile) {
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (world.units().owner(unit) != player) {
                return true;
            }
        }
        return false;
    }

    /** Груз сходит с корабля на любую соседнюю сушу, куда можно ступить. */
    private static void beach(World world, int ship) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.units().tile(ship);
        for (int unit = world.units().firstAt(from); unit != World.NONE; ) {
            int next = world.units().next(unit);
            if (world.units().carrier(unit) == ship) {
                for (int d = 0; d < directions; d++) {
                    int tile = neighbors[from * directions + d];
                    if (tile != GridTopology.NO_TILE && !world.map().isWater(tile)
                            && UnitMovement.move(world, unit, tile) == UnitMovement.Move.OK) {
                        UnitOrders.wake(world, unit);
                        break;
                    }
                }
            }
            unit = next;
        }
    }

    /** Путь корабля до ближней к нему воды у места; пустой — не доплыть. */
    private static int[] shore(World world, int ship, int site, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.units().tile(ship);
        int[] best = new int[0];
        for (int d = 0; d < directions; d++) {
            int water = neighbors[site * directions + d];
            if (water == GridTopology.NO_TILE || !world.map().isWater(water)) {
                continue;
            }
            if (water == from) {
                return new int[] {from};
            }
            int[] path = UnitMovement.path(world, ship, water, pathfinder, scratch);
            if (path.length > 0 && (best.length == 0 || path.length < best.length)) {
                best = path;
            }
        }
        return best;
    }

    /** Свободный транспорт ИИ в порту с местом для поселенца — или тот, что уже берёт поселенцев здесь. */
    private static int shipAt(World world, int player, int port, int settler) {
        for (int ship = world.units().firstAt(port); ship != World.NONE; ship = world.units().next(ship)) {
            if (world.units().owner(ship) == player && Forces.transport(world.units().def(ship)) && world.units().moves(ship) > 0
                    && TransportRules.room(world, ship, settler) > 0
                    && (Forces.free(world, player, ship) && world.units().cargoCount(ship) == 0
                    || world.units().order(ship) == UnitOrder.COLONIZE.ordinal())) {
                return ship;
            }
        }
        return World.NONE;
    }

    /** Зовёт в порт ближний свободный пустой транспорт с той же воды, если сюда ещё никто не идёт. */
    private static void call(World world, int player, int port) {
        GridTopology grid = world.map().grid();
        int nearest = World.NONE;
        for (int ship = 0; ship < world.units().slots(); ship++) {
            if (!world.units().exists(ship) || world.units().owner(ship) != player || !Forces.transport(world.units().def(ship))) {
                continue;
            }
            if (world.units().order(ship) == UnitOrder.GO_TO.ordinal() && world.units().goal(ship) == port) {
                return;
            }
            if (Forces.free(world, player, ship) && world.units().cargoCount(ship) == 0
                    && Forces.sharesWater(world, world.units().tile(ship), port)
                    && (nearest == World.NONE || grid.distance(world.units().tile(ship), port)
                    < grid.distance(world.units().tile(nearest), port))) {
                nearest = ship;
            }
        }
        if (nearest != World.NONE) {
            // Путь проложит конец хода; без пути приказ снимется сам, и корабль снова свободен.
            world.units().setJob(nearest, 0);
            world.units().setOrder(nearest, UnitOrder.GO_TO.ordinal(), port, 0);
        }
    }

    /** Ближний свой порт на материке поселенца, откуда есть место за морем; {@link World#NONE} — нет такого. */
    private static int nearestPort(World world, int player, int tile, CitySites sites, int speed) {
        GridTopology grid = world.map().grid();
        int continent = world.continentOf(tile);
        int best = World.NONE;
        for (int city = 0; city < world.cities().count(); city++) {
            int port = world.cities().tile(city);
            if (world.cities().owner(city) == player && world.continentOf(port) == continent && coastal(world, port)
                    && (best == World.NONE || grid.distance(tile, port) < grid.distance(tile, best))
                    && sites.overseas(port, speed, GridTopology.NO_TILE) != GridTopology.NO_TILE) {
                best = port;
            }
        }
        return best;
    }

    /** Ближний свой порт у воды, где стоит корабль. */
    private static int nearestOwnPort(World world, int player, int water) {
        GridTopology grid = world.map().grid();
        int best = World.NONE;
        for (int city = 0; city < world.cities().count(); city++) {
            int port = world.cities().tile(city);
            if (world.cities().owner(city) == player && Forces.sharesWater(world, water, port)
                    && (best == World.NONE || grid.distance(water, port) < grid.distance(water, best))) {
                best = port;
            }
        }
        return best;
    }

    /** Город у моря (не у одного озера): отсюда ходят корабли. */
    static boolean coastal(World world, int tile) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next) && !world.freshWater(next)) {
                return true;
            }
        }
        return false;
    }

    /** Есть ли у игрока юнит этого типа или город, который может его строить. */
    private static boolean available(World world, int player, int type) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().type(unit) == type) {
                return true;
            }
        }
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                return true;
            }
        }
        return false;
    }

    /** Скорость самого быстрого транспорта ИИ, какой игрок может строить или имеет, в клетках за ход. */
    private static int speed(World world, int player) {
        int speed = 1;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && Forces.transport(world.units().def(unit))) {
                speed = Math.max(speed, world.units().def(unit).moves());
            }
        }
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (Forces.transport(def) && def.moves() > speed) {
                for (int city = 0; city < world.cities().count(); city++) {
                    if (world.cities().owner(city) == player && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                        speed = def.moves();
                        break;
                    }
                }
            }
        }
        return speed;
    }

    /** Поселенец вливается жителем в свой город, где он стоит, или идёт в ближний город с местом. */
    private static void retire(World world, int unit, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                               MilitaryTrace trace) {
        int player = world.units().owner(unit);
        int city = world.cityAt(world.units().tile(unit));
        if (UnitCommands.joinCity(world, unit) == UnitCommands.Join.OK) {
            trace.settlerJoined(player, city);
            return;
        }
        GridTopology grid = world.map().grid();
        int tile = world.units().tile(unit);
        int added = world.units().def(unit).populationCost();
        int nearest = World.NONE;
        for (int other = 0; other < world.cities().count(); other++) {
            if (world.cities().owner(other) == player && world.continentOf(world.cities().tile(other)) == world.continentOf(tile)
                    && world.cities().population(other) + added <= BuildingRules.maxPopulation(world, other)
                    && (nearest == World.NONE
                    || grid.distance(tile, world.cities().tile(other)) < grid.distance(tile, world.cities().tile(nearest)))) {
                nearest = other;
            }
        }
        if (nearest != World.NONE) {
            UnitMovement.moveToward(world, unit, world.cities().tile(nearest), pathfinder, scratch);
            if (UnitCommands.joinCity(world, unit) == UnitCommands.Join.OK) {
                trace.settlerJoined(player, nearest);
            }
        }
    }
}
