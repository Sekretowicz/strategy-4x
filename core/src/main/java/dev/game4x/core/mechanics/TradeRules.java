package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;

/**
 * Торговая сеть: какие ресурсы дошли до какого города. Как в Civ3, ресурс достаётся городу, когда
 * от клетки ресурса до города можно пройти по дорогам. Клетка ресурса должна быть в границах игрока
 * или под его колонией, и на ней самой должна быть дорога (город и колония — сами себе дорога).
 * Дороги годятся свои и ничьи: через чужую территорию сеть не идёт.
 * Города игрока с гаванью ({@link BuildingDef#TAG_WATER_TRADE}) связаны, когда между ними можно
 * проплыть по воде, доступной игроку: побережье — сразу, море и океан ({@link TerrainDef#TAG_SEA},
 * {@link TerrainDef#TAG_OCEAN}) — с технологией, у которой метка {@link TechDef#TAG_SEA_TRADE} или
 * {@link TechDef#TAG_OCEAN_TRADE}; кому открыт океан, тому открыто и море. Чьи это воды,
 * сеть не спрашивает. Города с аэропортом ({@link BuildingDef#TAG_AIR_TRADE}) связаны воздухом, где
 * бы ни стояли.
 *
 * <p>Сеть пересчитывается целиком, когда мир сказал, что она устарела ({@link World#tradeStale}):
 * менялись дороги, границы, города, постройки, колонии, сделки или изучена технология. Ресурсы,
 * отданные по сделке ({@link DealRules.Kind#RESOURCE}), идут из сети столицы отдавшего в сеть столицы
 * получателя; путь между столицами — {@link #linked}. Море не спрашивает, разведана ли клетка и нет ли
 * на пути чужих кораблей.
 */
public final class TradeRules {

    private TradeRules() {
    }

    /** Дошёл ли ресурс (номер в списке ресурсов карты) до города. */
    public static boolean has(World world, int city, int resource) {
        refresh(world);
        return world.trade().cityResource(city, resource);
    }

    /**
     * Сколько источников ресурса в сети города: клеток с ним в границах игрока или под его колониями,
     * до которых дошли дороги. Правилам довольно одного; число показывает экран города.
     */
    public static int sources(World world, int city, int resource) {
        refresh(world);
        return world.trade().cityResourceCount(city, resource);
    }

    /**
     * Связан ли город торговой сетью со столицей владельца: только такие города получают ресурсы по
     * сделкам и участвуют в торговле с другими игроками. Столица связана сама с собой; без столицы — никто.
     */
    public static boolean connected(World world, int city) {
        int capital = DiplomacyRules.capital(world, world.cities().owner(city));
        if (capital == World.NONE) {
            return false;
        }
        refresh(world);
        return world.trade().cityNetwork(city) == world.trade().cityNetwork(capital);
    }

    /** Сколько видов роскоши дошло до города. */
    public static int luxuries(World world, int city) {
        refresh(world);
        return world.trade().cityLuxuries(city);
    }

    /**
     * Идёт ли сеть через клетку: дорога, город или колония стороны, на земле сторон или ничьей. У сети
     * одного игрока обе стороны — он сам.
     */
    private static boolean open(World world, int player, int other, int tile) {
        int owner = world.tileOwner(tile);
        if (owner != World.NONE && !side(owner, player, other)) {
            return false;
        }
        return Job.ROAD.in(world.tileImprovements(tile)) || world.cityAt(tile) != World.NONE
                || Job.COLONY.in(world.tileImprovements(tile))
                && (owns(world, player, tile) || owns(world, other, tile));
    }

    /** Достаётся ли игроку ресурс клетки: она в его границах или под его колонией. */
    private static boolean owns(World world, int player, int tile) {
        if (world.tileOwner(tile) == player) {
            return true;
        }
        int colony = world.colonies().at(tile);
        return colony != World.NONE && world.colonies().owner(colony) == player;
    }

    /** Глубина воды для сети: биты у типа грунта и у игрока; суша — ноль. */
    private static final int COAST = 1;
    private static final int SEA = 2;
    private static final int OCEAN = 4;

    /** Глубина воды по типам рельефа: {@link #COAST}, {@link #SEA}, {@link #OCEAN}; у суши ноль. */
    private static byte[] depths(WorldMap map) {
        byte[] depth = new byte[map.terrainTypes().size()];
        for (int type = 0; type < depth.length; type++) {
            TerrainDef terrain = map.terrainTypes().get(type);
            if (terrain.isWater()) {
                depth[type] = (byte) (terrain.tags().contains(TerrainDef.TAG_OCEAN) ? OCEAN
                        : terrain.tags().contains(TerrainDef.TAG_SEA) ? SEA : COAST);
            }
        }
        return depth;
    }

    /** Через какую воду идёт сеть игрока: побережье — всегда, море и океан — по технологиям. */
    private static int waters(World world, int player) {
        int waters = COAST;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (world.players().knows(player, tech)) {
                TechDef def = world.techs().get(tech);
                waters |= def.tags().contains(TechDef.TAG_SEA_TRADE) ? SEA : 0;
                waters |= def.tags().contains(TechDef.TAG_OCEAN_TRADE) ? SEA | OCEAN : 0;
            }
        }
        return waters;
    }

    /**
     * Связаны ли столицы двух игроков торговым путём: по дорогам через земли обоих и ничьи, по воде
     * между гаванями обоих (вода — та, что открыта хоть одному из двоих) и воздухом между их аэропортами.
     * Через землю третьих игроков путь не идёт; воюющие не торгуют. Без столицы у кого-то — нет.
     */
    public static boolean linked(World world, int player, int other) {
        int from = DiplomacyRules.capital(world, player);
        int to = DiplomacyRules.capital(world, other);
        if (from == World.NONE || to == World.NONE || DiplomacyRules.atWar(world, player, other)) {
            return false;
        }
        int tiles = world.map().grid().tileCount();
        int[] root = new int[tiles];
        Arrays.fill(root, World.NONE);
        flood(world, player, other, world.cities().tile(from), root, new int[tiles], depths(world.map()),
                waters(world, player) | waters(world, other), null, 0);
        return root[world.cities().tile(to)] != World.NONE;
    }

    /**
     * Сколько источников ресурса игрок может отдать: свои в сети его столицы, ещё не отданные. Полученные
     * от других дальше не отдаются.
     */
    public static int exportable(World world, int player, int resource) {
        int capital = DiplomacyRules.capital(world, player);
        if (capital == World.NONE) {
            return 0;
        }
        refresh(world);
        return world.trade().cityResourceBalance(capital, resource) - DealRules.received(world, player, resource);
    }

    /**
     * Разлив сети от клетки города {@code city}: клетки, куда она дошла, получают в {@code root} номер этого
     * города. Сеть идёт по земле игроков {@code player} и {@code other} (у сети одного игрока они равны) и
     * по ничьей. Если {@code resources} не {@code null}, ресурсы клеток игрока {@code player} считаются в
     * строку города.
     */
    private static void flood(World world, int player, int other, int start, int[] root, int[] queue, byte[] depth,
                              int waters, byte[] resources, int city) {
        WorldMap map = world.map();
        GridTopology grid = map.grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int types = map.resourceTypes().size();
        int cities = world.cities().count();
        int mark = world.cityAt(start);
        int head = 0;
        int tail = 0;
        queue[tail++] = start;
        root[start] = mark;
        while (head < tail) {
            int tile = queue[head++];
            if (depth[map.groundIndex(tile)] != 0) {
                // Клетка воды: сеть плывёт дальше по доступной воде и выходит в гавани сторон.
                for (int d = 0; d < directions; d++) {
                    int next = neighbors[tile * directions + d];
                    if (next == GridTopology.NO_TILE || root[next] != World.NONE) {
                        continue;
                    }
                    int port = world.cityAt(next);
                    if ((depth[map.groundIndex(next)] & waters) != 0 || port != World.NONE
                            && side(world.cities().owner(port), player, other)
                            && BuildingRules.hasTag(world, port, BuildingDef.TAG_WATER_TRADE)) {
                        root[next] = mark;
                        queue[tail++] = next;
                    }
                }
                continue;
            }
            int resource = map.resourceIndex(tile);
            if (resources != null && resource != WorldMap.NO_TYPE && owns(world, player, tile)
                    && resources[city * types + resource] < Byte.MAX_VALUE) {
                resources[city * types + resource]++;
            }
            int here = world.cityAt(tile);
            boolean mine = here != World.NONE && side(world.cities().owner(here), player, other);
            // Из города стороны с гаванью сеть выходит на воду, какая открыта по науке.
            boolean harbor = mine && BuildingRules.hasTag(world, here, BuildingDef.TAG_WATER_TRADE);
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next != GridTopology.NO_TILE && root[next] == World.NONE && (open(world, player, other, next)
                        || harbor && (depth[map.groundIndex(next)] & waters) != 0)) {
                    root[next] = mark;
                    queue[tail++] = next;
                }
            }
            // Из города стороны с аэропортом сеть шагает в другие такие города сторон.
            boolean air = mine && BuildingRules.hasTag(world, here, BuildingDef.TAG_AIR_TRADE);
            for (int far = 0; air && far < cities; far++) {
                int there = world.cities().tile(far);
                if (side(world.cities().owner(far), player, other) && root[there] == World.NONE
                        && BuildingRules.hasTag(world, far, BuildingDef.TAG_AIR_TRADE)) {
                    root[there] = mark;
                    queue[tail++] = there;
                }
            }
        }
    }

    private static boolean side(int owner, int player, int other) {
        return owner == player || owner == other;
    }

    private static void refresh(World world) {
        if (!world.trade().stale()) {
            return;
        }
        WorldMap map = world.map();
        GridTopology grid = map.grid();
        int types = map.resourceTypes().size();
        int cities = world.cities().count();
        byte[] resources = new byte[cities * types];
        short[] luxuries = new short[Math.max(1, cities)];
        // Метка клетки — город, от которого до неё дошёл разлив; у каждого игрока свой разлив.
        int[] root = new int[grid.tileCount()];
        int[] queue = new int[grid.tileCount()];
        // Сеть города: номер города, с которого начался её разлив.
        int[] network = new int[Math.max(1, cities)];
        byte[] depth = depths(map);
        for (int player = 0; player < world.playerCount() && types > 0; player++) {
            boolean fresh = false;
            int waters = waters(world, player);
            for (int city = 0; city < cities; city++) {
                if (world.cities().owner(city) != player) {
                    continue;
                }
                if (!fresh) {
                    Arrays.fill(root, World.NONE);
                    fresh = true;
                }
                int start = world.cities().tile(city);
                if (root[start] != World.NONE) {
                    // Город в уже разлитой сети: ему достаётся то же, что её первому городу.
                    network[city] = root[start];
                    System.arraycopy(resources, root[start] * types, resources, city * types, types);
                    continue;
                }
                network[city] = city;
                flood(world, player, player, start, root, queue, depth, waters, resources, city);
            }
        }
        exchange(world, resources, network, types);
        for (int city = 0; city < cities; city++) {
            for (int resource = 0; resource < types; resource++) {
                luxuries[city] += resources[city * types + resource] > 0
                        && map.resourceTypes().get(resource).kind() == ResourceDef.Kind.LUXURY ? 1 : 0;
            }
        }
        world.trade().set(resources, luxuries, network);
    }

    /**
     * Обмен ресурсами по сделкам: полученный источник прибавляется всем городам в сети столицы получателя,
     * отданный — вычитается у городов в сети столицы отдавшего. Держится ли путь, проверяет конец хода
     * ({@link DealRules#endTurn}); до него ресурс идёт по подписанному.
     */
    private static void exchange(World world, byte[] resources, int[] network, int types) {
        int cities = world.cities().count();
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (!world.diplomacy().dealExists(deal)) {
                continue;
            }
            int first = world.diplomacy().dealFirst(deal);
            for (long item : world.diplomacy().dealItems(deal)) {
                if (DealRules.kind(item) != DealRules.Kind.RESOURCE) {
                    continue;
                }
                int giver = DealRules.giver(item);
                int taker = giver == first ? world.diplomacy().dealSecond(deal) : first;
                int resource = DealRules.arg(item);
                int from = DiplomacyRules.capital(world, giver);
                int to = DiplomacyRules.capital(world, taker);
                for (int city = 0; city < cities && from != World.NONE && to != World.NONE; city++) {
                    int index = city * types + resource;
                    if (world.cities().owner(city) == taker && network[city] == network[to]
                            && resources[index] < Byte.MAX_VALUE) {
                        resources[index]++;
                    } else if (world.cities().owner(city) == giver && network[city] == network[from]
                            && resources[index] > Byte.MIN_VALUE) {
                        resources[index]--;
                    }
                }
            }
        }
    }
}
