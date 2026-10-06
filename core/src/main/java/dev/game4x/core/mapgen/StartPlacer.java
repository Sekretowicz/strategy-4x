package dev.game4x.core.mapgen;

import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.util.IndexSort;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;
import java.util.List;

/**
 * Выбирает стартовые позиции игроков: места с хорошей землёй вокруг, как можно дальше друг от друга.
 *
 * <p>Сначала каждой клетке ставится оценка — насколько плодородна её округа; затем из лучшей
 * четверти клеток позиции берутся по одной: каждая следующая — самая удалённая от уже выбранных.
 * Числа пока заданы константами здесь; когда устоятся, переедут в data/.
 */
final class StartPlacer {

    /** Округа, по которой оценивается место: будущие рабочие клетки города. */
    private static final int HOME_RADIUS = 2;
    /** На массиве суши меньше этого старта нет: расти там некуда. */
    private static final int MIN_LANDMASS_TILES = 40;
    /** Из какой доли лучших клеток выбираются позиции. */
    private static final double GOOD_SHARE = 0.25;
    /** Ближе друг к другу старты не ставятся никогда. */
    private static final int MIN_DISTANCE = 6;
    /** Оценка клетки за реку вдоль её стороны: пресная вода. */
    private static final int RIVER_VALUE = 2;
    private static final int RESOURCE_VALUE = 2;

    private StartPlacer() {
    }

    /**
     * @return номера клеток стартовых позиций, по одной на игрока, в порядке выбора
     * @throws IllegalArgumentException если игрокам на карте не хватает места
     */
    static int[] place(GridTopology grid, MapGenParams params, long[] land, byte[] ground, byte[] relief,
                       byte[] cover, byte[] riverSides, byte[] resource, List<TerrainDef> terrainTypes) {
        int players = params.players();
        if (players == 0) {
            return new int[0];
        }
        int tileCount = grid.tileCount();
        // Ценность клетки как рабочей, по типам рельефа: считается один раз.
        int[] groundValue = new int[terrainTypes.size()];
        int[] reliefValue = new int[terrainTypes.size()];
        int[] coverValue = new int[terrainTypes.size()];
        boolean[] homeGround = new boolean[terrainTypes.size()];
        for (int type = 0; type < terrainTypes.size(); type++) {
            TerrainDef def = terrainTypes.get(type);
            String id = def.id();
            groundValue[type] = switch (id) {
                case "grassland", "flood_plain" -> 3;
                case "plains" -> 2;
                case "desert", "tundra" -> 0;
                default -> 1;
            };
            reliefValue[type] = id.equals("hills") ? -1 : -3;
            coverValue[type] = id.equals("forest") ? -1 : -2;
            homeGround[type] = id.equals("grassland") || id.equals("plains") || id.equals("flood_plain");
        }
        int[] tileValue = new int[tileCount];
        for (int tile = 0; tile < tileCount; tile++) {
            int value = groundValue[ground[tile] & 0xFF];
            if (relief[tile] != WorldMap.NONE) {
                value += reliefValue[relief[tile] & 0xFF];
            }
            if (cover[tile] != WorldMap.NONE) {
                value += coverValue[cover[tile] & 0xFF];
            }
            value += riverSides[tile] != 0 ? RIVER_VALUE : 0;
            value += resource[tile] != WorldMap.NONE ? RESOURCE_VALUE : 0;
            tileValue[tile] = Math.max(0, value);
        }

        Regions landmasses = Regions.label(grid, tile -> Bits.get(land, tile));
        int[] around = new int[(2 * HOME_RADIUS + 1) * (2 * HOME_RADIUS + 1)];
        int[] candidates = new int[tileCount];
        int count = 0;
        double[] quality = new double[tileCount];
        for (int tile = 0; tile < tileCount; tile++) {
            // Город ставят на ровную открытую хорошую землю достаточно большого массива суши.
            if (!Bits.get(land, tile) || relief[tile] != WorldMap.NONE || cover[tile] != WorldMap.NONE
                    || !homeGround[ground[tile] & 0xFF]
                    || landmasses.sizeOf(landmasses.regionOf(tile)) < MIN_LANDMASS_TILES) {
                continue;
            }
            int sum = 0;
            for (int i = 0, n = grid.area(tile, HOME_RADIUS, around); i < n; i++) {
                sum += tileValue[around[i]];
            }
            quality[tile] = sum;
            candidates[count++] = tile;
        }
        candidates = Arrays.copyOf(candidates, count);
        IndexSort.byScoreDescending(candidates, quality);
        int good = Math.max(Math.min(count, players), (int) (count * GOOD_SHARE));

        int[] starts = new int[players];
        int[] nearest = new int[tileCount];
        Arrays.fill(nearest, Integer.MAX_VALUE);
        for (int player = 0; player < players; player++) {
            // Первая позиция — лучшее место карты; следующая — самая далёкая от занятых,
            // при равной удалённости — лучшая по качеству (кандидаты уже в этом порядке).
            int best = GridTopology.NO_TILE;
            for (int i = 0; i < good; i++) {
                int tile = candidates[i];
                if (best == GridTopology.NO_TILE || nearest[tile] > nearest[best]) {
                    best = tile;
                }
            }
            if (best == GridTopology.NO_TILE || player > 0 && nearest[best] < MIN_DISTANCE) {
                throw new IllegalArgumentException("Map parameters cannot be satisfied: no room for "
                        + players + " players, only " + player + " fit");
            }
            starts[player] = best;
            for (int i = 0; i < good; i++) {
                nearest[candidates[i]] = Math.min(nearest[candidates[i]], grid.distance(candidates[i], best));
            }
        }
        return starts;
    }
}
