package dev.game4x.core.rules;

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
 * Дороги годятся свои и ничьи: через чужую территорию сеть не идёт (дипломатии нет, чужой — враг).
 * Города игрока с гаванью ({@link BuildingDef#TAG_WATER_TRADE}) связаны, когда между ними можно
 * проплыть по воде, доступной игроку: побережье — сразу, море и океан ({@link TerrainDef#TAG_SEA},
 * {@link TerrainDef#TAG_OCEAN}) — с технологией, у которой метка {@link TechDef#TAG_SEA_TRADE} или
 * {@link TechDef#TAG_OCEAN_TRADE}; кому открыт океан, тому открыто и море. Чьи это воды,
 * сеть не спрашивает. Города с аэропортом ({@link BuildingDef#TAG_AIR_TRADE}) связаны воздухом, где
 * бы ни стояли.
 *
 * <p>Сеть пересчитывается целиком, когда мир сказал, что она устарела ({@link World#tradeStale}):
 * менялись дороги, границы, города, постройки, колонии или изучена технология. Обмена между
 * игроками нет; море не спрашивает, разведана ли клетка и нет ли на пути чужих кораблей.
 */
public final class TradeRules {

    private TradeRules() {
    }

    /** Дошёл ли ресурс (номер в списке ресурсов карты) до города. */
    public static boolean has(World world, int city, int resource) {
        refresh(world);
        return world.cityResource(city, resource);
    }

    /**
     * Сколько источников ресурса в сети города: клеток с ним в границах игрока или под его колониями,
     * до которых дошли дороги. Правилам довольно одного; число показывает экран города.
     */
    public static int sources(World world, int city, int resource) {
        refresh(world);
        return world.cityResourceCount(city, resource);
    }

    /** Сколько видов роскоши дошло до города. */
    public static int luxuries(World world, int city) {
        refresh(world);
        return world.cityLuxuries(city);
    }

    /** Идёт ли сеть игрока через клетку: дорога, его город или его колония, на своей или ничьей земле. */
    private static boolean open(World world, int player, int tile) {
        int owner = world.tileOwner(tile);
        if (owner != player && owner != World.NONE) {
            return false;
        }
        return Job.ROAD.in(world.tileImprovements(tile)) || world.cityAt(tile) != World.NONE
                || Job.COLONY.in(world.tileImprovements(tile)) && owns(world, player, tile);
    }

    /** Достаётся ли игроку ресурс клетки: она в его границах или под его колонией. */
    private static boolean owns(World world, int player, int tile) {
        if (world.tileOwner(tile) == player) {
            return true;
        }
        int colony = world.colonyAt(tile);
        return colony != World.NONE && world.colonyOwner(colony) == player;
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
            if (world.knows(player, tech)) {
                TechDef def = world.techs().get(tech);
                waters |= def.tags().contains(TechDef.TAG_SEA_TRADE) ? SEA : 0;
                waters |= def.tags().contains(TechDef.TAG_OCEAN_TRADE) ? SEA | OCEAN : 0;
            }
        }
        return waters;
    }

    private static void refresh(World world) {
        if (!world.tradeStale()) {
            return;
        }
        WorldMap map = world.map();
        GridTopology grid = map.grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int types = map.resourceTypes().size();
        int cities = world.cityCount();
        byte[] resources = new byte[cities * types];
        short[] luxuries = new short[Math.max(1, cities)];
        // Метка клетки — город, от которого до неё дошёл разлив; у каждого игрока свой разлив.
        int[] root = new int[grid.tileCount()];
        int[] queue = new int[grid.tileCount()];
        byte[] depth = depths(map);
        for (int player = 0; player < world.playerCount() && types > 0; player++) {
            boolean fresh = false;
            int waters = waters(world, player);
            for (int city = 0; city < cities; city++) {
                if (world.cityOwner(city) != player) {
                    continue;
                }
                if (!fresh) {
                    Arrays.fill(root, World.NONE);
                    fresh = true;
                }
                int start = world.cityTile(city);
                if (root[start] != World.NONE) {
                    // Город в уже разлитой сети: ему достаётся то же, что её первому городу.
                    System.arraycopy(resources, root[start] * types, resources, city * types, types);
                    continue;
                }
                int head = 0;
                int tail = 0;
                queue[tail++] = start;
                root[start] = city;
                while (head < tail) {
                    int tile = queue[head++];
                    if (depth[map.groundIndex(tile)] != 0) {
                        // Клетка воды: сеть плывёт дальше по доступной воде и выходит в свои гавани.
                        for (int d = 0; d < directions; d++) {
                            int next = neighbors[tile * directions + d];
                            if (next == GridTopology.NO_TILE || root[next] != World.NONE) {
                                continue;
                            }
                            int port = world.cityAt(next);
                            if ((depth[map.groundIndex(next)] & waters) != 0 || port != World.NONE
                                    && world.cityOwner(port) == player
                                    && BuildingRules.hasTag(world, port, BuildingDef.TAG_WATER_TRADE)) {
                                root[next] = city;
                                queue[tail++] = next;
                            }
                        }
                        continue;
                    }
                    int resource = map.resourceIndex(tile);
                    if (resource != WorldMap.NO_TYPE && owns(world, player, tile)
                            && resources[city * types + resource] < Byte.MAX_VALUE) {
                        resources[city * types + resource]++;
                    }
                    int here = world.cityAt(tile);
                    boolean mine = here != World.NONE && world.cityOwner(here) == player;
                    // Из своего города с гаванью сеть выходит на воду, какая игроку по науке.
                    boolean harbor = mine && BuildingRules.hasTag(world, here, BuildingDef.TAG_WATER_TRADE);
                    for (int d = 0; d < directions; d++) {
                        int next = neighbors[tile * directions + d];
                        if (next != GridTopology.NO_TILE && root[next] == World.NONE && (open(world, player, next)
                                || harbor && (depth[map.groundIndex(next)] & waters) != 0)) {
                            root[next] = city;
                            queue[tail++] = next;
                        }
                    }
                    // Из своего города с аэропортом сеть шагает в другие такие города.
                    boolean air = mine && BuildingRules.hasTag(world, here, BuildingDef.TAG_AIR_TRADE);
                    for (int other = 0; air && other < cities; other++) {
                        int there = world.cityTile(other);
                        if (world.cityOwner(other) == player && root[there] == World.NONE
                                && BuildingRules.hasTag(world, other, BuildingDef.TAG_AIR_TRADE)) {
                            root[there] = city;
                            queue[tail++] = there;
                        }
                    }
                }
            }
        }
        for (int city = 0; city < cities; city++) {
            for (int resource = 0; resource < types; resource++) {
                luxuries[city] += resources[city * types + resource] != 0
                        && map.resourceTypes().get(resource).kind() == ResourceDef.Kind.LUXURY ? 1 : 0;
            }
        }
        world.setTrade(resources, luxuries);
    }
}
