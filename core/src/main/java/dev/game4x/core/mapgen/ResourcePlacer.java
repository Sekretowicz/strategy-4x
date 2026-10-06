package dev.game4x.core.mapgen;

import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.util.IndexSort;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;
import java.util.List;

/**
 * Раскладывает ресурсы по готовой карте. Как и рельеф, ресурсы раздаются долями: у каждого ресурса
 * своя доля подходящих ему клеток, а шум решает только, где именно они окажутся.
 *
 * <p>Редкие ресурсы (роскошь и стратегические) лежат пятнами: один край богат одним, другой —
 * другим. Бонусные рассыпаны равномерно. Два ресурса рядом не кладутся.
 *
 * <p>Если у ресурса в данных задана частота (сколько месторождений на игрока), берётся она;
 * доли для остальных пока заданы константами здесь и позже переедут в data/.
 */
final class ResourcePlacer {

    /**
     * Какая доля подходящих клеток получает ресурс при обычной настройке, по ролям ресурса.
     * Только для ресурсов, у которых частота не задана в данных ({@code appearancePercent} 0).
     */
    private static final double BONUS_SHARE = 1 / 60.0;
    private static final double LUXURY_SHARE = 1 / 220.0;
    private static final double STRATEGIC_SHARE = 1 / 180.0;
    /** Если число игроков не задано, считаем по одному на столько клеток суши. */
    private static final double LAND_TILES_PER_PLAYER = 200.0;
    /** Ресурсы на воде — только у берега: дальше до них никто не дотянется. */
    private static final int WATER_RESOURCE_REACH = 2;
    /** Размер пятен, которыми лежат редкие ресурсы. */
    private static final int RARE_PATCH = 9;
    /** Шанс редкого ресурса на острове посреди внутреннего моря при обычной настройке. */
    private static final double INLAND_ISLAND_CHANCE = 0.8;
    /** В каком порядке раздаются роли: редкому ресурсу место нужнее. */
    private static final ResourceDef.Kind[] ORDER = {
            ResourceDef.Kind.STRATEGIC, ResourceDef.Kind.LUXURY, ResourceDef.Kind.BONUS
    };

    private final GridTopology grid;
    private final PositionNoise noise;
    private final long[] land;
    private final List<ResourceDef> resources;
    private final int tileCount;
    private final int[] neighbors;
    private final int directions;
    private final double amount;
    /** На сколько игроков рассчитаны ресурсы, частота которых задана «на игрока». */
    private final double players;
    /** Самый заметный тип рельефа клетки: по нему ресурс решает, подходит ли ему клетка. */
    private final int[] topType;
    /** Для ресурса {@code r} и типа рельефа {@code t} бит {@code r * типов + t}: подходит ли. */
    private final long[] fits;
    private final int typeCount;
    private final int[] toLand;
    private final byte[] resource;

    private ResourcePlacer(GridTopology grid, MapGenParams params, PositionNoise noise, long[] land,
                           byte[] ground, byte[] relief, byte[] cover, List<TerrainDef> terrainTypes,
                           List<ResourceDef> resources) {
        this.grid = grid;
        this.noise = noise;
        this.land = land;
        this.resources = resources;
        this.tileCount = grid.tileCount();
        this.neighbors = grid.neighborTable();
        this.directions = grid.directions();
        this.amount = params.resourcesPercent() / 100.0;
        this.players = params.players() > 0 ? params.players() : Bits.count(land) / LAND_TILES_PER_PLAYER;
        this.typeCount = terrainTypes.size();
        this.topType = new int[tileCount];
        for (int tile = 0; tile < tileCount; tile++) {
            byte top = cover[tile] != WorldMap.NONE ? cover[tile] : relief[tile] != WorldMap.NONE ? relief[tile]
                    : ground[tile];
            topType[tile] = top & 0xFF;
        }
        this.fits = Bits.create(resources.size() * typeCount);
        for (int r = 0; r < resources.size(); r++) {
            for (int type = 0; type < typeCount; type++) {
                if (resources.get(r).terrains().contains(terrainTypes.get(type).id())) {
                    Bits.set(fits, r * typeCount + type);
                }
            }
        }
        this.toLand = Regions.distanceFrom(grid, tile -> Bits.get(land, tile));
        this.resource = new byte[tileCount];
        Arrays.fill(resource, WorldMap.NONE);
    }

    /** @return номер ресурса в {@code resources} для каждой клетки или {@link WorldMap#NONE} */
    static byte[] place(GridTopology grid, MapGenParams params, PositionNoise noise, long[] land,
                        byte[] ground, byte[] relief, byte[] cover, List<TerrainDef> terrainTypes,
                        List<ResourceDef> resources) {
        if (resources.size() > 255) {
            throw new IllegalArgumentException("At most 255 resource types per map");
        }
        ResourcePlacer placer = new ResourcePlacer(grid, params, noise, land, ground, relief, cover,
                terrainTypes, resources);
        if (placer.amount > 0 && !resources.isEmpty()) {
            placer.enrichInlandIslands();
            for (ResourceDef.Kind kind : ORDER) {
                for (int r = 0; r < resources.size(); r++) {
                    if (resources.get(r).kind() == kind) {
                        placer.scatter(r);
                    }
                }
            }
        }
        return placer.resource;
    }

    /**
     * Остров посреди внутреннего моря — награда тому, кто до него доберётся: с большой вероятностью
     * там лежит редкий ресурс. Лучше подходящий к рельефу острова, но если такого нет — любой редкий.
     */
    private void enrichInlandIslands() {
        Regions landmasses = Regions.label(grid, tile -> Bits.get(land, tile));
        Regions waters = Regions.label(grid, tile -> !Bits.get(land, tile));
        boolean[] open = waters.openToWorld(grid);
        // Массив суши, у которого есть берег мирового океана, — не остров внутреннего моря.
        boolean[] onOcean = new boolean[landmasses.count()];
        int[] firstTile = new int[landmasses.count()];
        Arrays.fill(firstTile, GridTopology.NO_TILE);
        for (int tile = 0; tile < tileCount; tile++) {
            int mass = landmasses.regionOf(tile);
            if (mass == Regions.NONE) {
                continue;
            }
            if (firstTile[mass] == GridTopology.NO_TILE) {
                firstTile[mass] = tile;
            }
            for (int d = tile * directions, end = d + directions; d < end; d++) {
                int n = neighbors[d];
                if (n == GridTopology.NO_TILE || waters.regionOf(n) != Regions.NONE && open[waters.regionOf(n)]) {
                    onOcean[mass] = true;
                }
            }
        }
        int[] rare = new int[resources.size()];
        for (int mass = 0; mass < onOcean.length; mass++) {
            int tile = firstTile[mass];
            int x = grid.x(tile);
            int y = grid.y(tile);
            if (onOcean[mass] || noise.value(Layer.RESOURCE, x, y) >= INLAND_ISLAND_CHANCE * amount) {
                continue;
            }
            int fitting = 0;
            for (int pass = 0; pass < 2 && fitting == 0; pass++) {
                for (int r = 0; r < resources.size(); r++) {
                    boolean suits = pass == 1 || Bits.get(fits, r * typeCount + topType[tile]);
                    if (resources.get(r).kind() != ResourceDef.Kind.BONUS && suits) {
                        rare[fitting++] = r;
                    }
                }
            }
            if (fitting > 0) {
                resource[tile] = (byte) rare[(int) (noise.value(Layer.RESOURCE + 1, x, y) * fitting)];
            }
        }
    }

    /** Отдаёт ресурсу его долю подходящих клеток — самые удачные по шуму этого ресурса. */
    private void scatter(int r) {
        ResourceDef def = resources.get(r);
        boolean rare = def.kind() != ResourceDef.Kind.BONUS;
        int[] candidates = new int[tileCount];
        int count = 0;
        for (int tile = 0; tile < tileCount; tile++) {
            if (resource[tile] == WorldMap.NONE && Bits.get(fits, r * typeCount + topType[tile])
                    && (Bits.get(land, tile) || toLand[tile] <= WATER_RESOURCE_REACH)) {
                candidates[count++] = tile;
            }
        }
        candidates = Arrays.copyOf(candidates, count);
        double share = switch (def.kind()) {
            case BONUS -> BONUS_SHARE;
            case LUXURY -> LUXURY_SHARE;
            case STRATEGIC -> STRATEGIC_SHARE;
        };
        // Частота из данных — «столько-то на игрока»; иначе своя доля подходящих клеток.
        int wanted = (int) Math.round(def.appearancePercent() > 0
                ? def.appearancePercent() / 100.0 * players * amount
                : count * share * amount);
        if (wanted == 0) {
            return;
        }
        // У каждого ресурса свой слой шума, иначе все ресурсы легли бы в одни и те же места.
        int layer = Layer.RESOURCE + 10 + 2 * r;
        double[] score = new double[tileCount];
        for (int tile : candidates) {
            int x = grid.x(tile);
            int y = grid.y(tile);
            score[tile] = rare ? noise.smooth(layer, x, y, RARE_PATCH) + 0.25 * noise.value(layer + 1, x, y)
                    : noise.value(layer, x, y);
        }
        IndexSort.byScoreDescending(candidates, score);
        for (int i = 0; i < count && wanted > 0; i++) {
            int tile = candidates[i];
            if (!hasResourceNearby(tile)) {
                resource[tile] = (byte) r;
                wanted--;
            }
        }
    }

    private boolean hasResourceNearby(int tile) {
        for (int d = tile * directions, end = d + directions; d < end; d++) {
            int n = neighbors[d];
            if (n != GridTopology.NO_TILE && resource[n] != WorldMap.NONE) {
                return true;
            }
        }
        return false;
    }
}
