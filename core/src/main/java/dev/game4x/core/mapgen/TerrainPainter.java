package dev.game4x.core.mapgen;

import dev.game4x.core.grid.Regions;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.util.IndexSort;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntToDoubleFunction;
import java.util.stream.IntStream;

/**
 * Вторая фаза генерации: по готовой раскладке суши и воды назначает рельеф каждой клетке.
 * Величины клетки (высота, тепло, влага) зависят только от её позиции и считаются параллельно.
 *
 * <p>Параллельные шаги пишут только в массивы «элемент на клетку»; наборы битов ({@link Bits})
 * заполняются последовательно, параллельно их только читают.
 *
 * <p>Пороги климата пока заданы константами здесь; когда таблица устоится, переедут в data/.
 */
final class TerrainPainter {

    private static final String[] REQUIRED = {
            "desert", "plains", "grassland", "tundra", "flood_plain", "hills", "mountains",
            "forest", "jungle", "marsh", "coast", "sea", "ocean"
    };

    /** Теплота (0 — полюс, 1 — экватор), ниже которой горы покрыты снегом. */
    private static final double SNOW_LINE = 0.38;
    /** Теплота, ниже которой лес бывает хвойным. */
    private static final double PINE_LINE = 0.5;
    /** Порог шума для хвойных пятен: около половины леса в холодных краях. */
    private static final double PINE_PATCHES = 0.5;
    /** На столько клеток суши приходится один исток реки при обычном числе водоёмов. */
    private static final double LAND_TILES_PER_RIVER = 90.0;
    /** Прибавка влажности клетке за каждую её сторону с рекой. */
    private static final double RIVERSIDE_MOISTURE = 0.06;
    /** Сколько строк у верхнего и нижнего края карты занимает морской лёд. */
    private static final int POLAR_ICE_ROWS = 2;
    /** При такой и большей температуре мира полярных льдов нет. */
    private static final int HOT_WORLD_WITHOUT_ICE = 60;

    private final GridTopology grid;
    private final MapGenParams params;
    private final PositionNoise noise;
    private final long[] land;
    private final boolean parallel;
    private final int tileCount;
    private final int[] neighbors;
    private final int directions;

    private final byte desert;
    private final byte plains;
    private final byte grassland;
    private final byte tundra;
    private final byte hills;
    private final byte mountains;
    private final byte forest;
    private final byte jungle;
    private final byte marsh;
    private final byte coast;
    private final byte sea;
    private final byte ocean;
    private final byte floodPlain;

    /** Три оси клетки, как их хранит {@code WorldMap}: грунт, высота, покров. */
    final byte[] ground;
    final byte[] relief;
    final byte[] cover;
    final byte[] features;
    /** Реки: у каждой клетки маска сторон, вдоль которых течёт река (см. {@code Rivers}). */
    byte[] riverSides;
    /** Расстояние до ближайшего озера или внутреннего моря. */
    private int[] toInlandWater;
    /** Вода, в которую впадают реки: океан и внутренние моря, но не озёра. */
    private long[] riverSink;

    TerrainPainter(GridTopology grid, MapGenParams params, PositionNoise noise, long[] land,
                   List<TerrainDef> terrainTypes, boolean parallel) {
        this.grid = grid;
        this.params = params;
        this.noise = noise;
        this.land = land;
        this.parallel = parallel;
        this.tileCount = grid.tileCount();
        this.neighbors = grid.neighborTable();
        this.directions = grid.directions();
        this.ground = new byte[tileCount];
        this.relief = new byte[tileCount];
        this.cover = new byte[tileCount];
        Arrays.fill(relief, WorldMap.NONE);
        Arrays.fill(cover, WorldMap.NONE);
        this.features = new byte[tileCount];
        this.riverSides = new byte[tileCount];
        for (String id : REQUIRED) {
            indexOf(terrainTypes, id);
        }
        desert = indexOf(terrainTypes, "desert");
        plains = indexOf(terrainTypes, "plains");
        grassland = indexOf(terrainTypes, "grassland");
        tundra = indexOf(terrainTypes, "tundra");
        hills = indexOf(terrainTypes, "hills");
        mountains = indexOf(terrainTypes, "mountains");
        forest = indexOf(terrainTypes, "forest");
        jungle = indexOf(terrainTypes, "jungle");
        marsh = indexOf(terrainTypes, "marsh");
        coast = indexOf(terrainTypes, "coast");
        sea = indexOf(terrainTypes, "sea");
        ocean = indexOf(terrainTypes, "ocean");
        floodPlain = indexOf(terrainTypes, "flood_plain");
    }

    private static byte indexOf(List<TerrainDef> terrainTypes, String id) {
        for (int i = 0; i < terrainTypes.size(); i++) {
            if (terrainTypes.get(i).id().equals(id)) {
                if (terrainTypes.get(i).axis() != TerrainAxis.ofStandardId(id)) {
                    throw new IllegalArgumentException("Map generator needs terrain type '" + id + "' to be "
                            + TerrainAxis.ofStandardId(id));
                }
                return (byte) i;
            }
        }
        throw new IllegalArgumentException("Map generator needs terrain type '" + id + "'");
    }

    void paint() {
        paintWater();
        paintLand();
        if (params.tundraOnlyBordersGrassland()) {
            softenTundraBorders();
        }
        floodDesertRiversides();
    }

    /** Пустыня у реки — пойма: как в Civ3, любая клетка пустыни, вдоль стороны которой течёт река. */
    private void floodDesertRiversides() {
        for (int tile = 0; tile < tileCount; tile++) {
            if (riverSides[tile] != 0 && ground[tile] == desert && relief[tile] == WorldMap.NONE) {
                ground[tile] = floodPlain;
            }
        }
    }

    private IntStream tiles() {
        IntStream range = IntStream.range(0, tileCount);
        return parallel ? range.parallel() : range;
    }

    /**
     * Вода делится по удалённости от суши: всё, что касается берега, — побережье, дальше полоса
     * моря, дальше океан. Замкнутый водоём океаном не бывает: в большом будет море, в малом —
     * только побережье.
     */
    private void paintWater() {
        int[] toLand = Regions.distanceFrom(grid, tile -> Bits.get(land, tile));
        Regions bodies = Regions.label(grid, tile -> !Bits.get(land, tile));
        boolean[] open = bodies.openToWorld(grid);
        toInlandWater = Regions.distanceFrom(grid, tile -> !Bits.get(land, tile) && !open[bodies.regionOf(tile)]);
        riverSink = Bits.create(tileCount);
        for (int tile = 0; tile < tileCount; tile++) {
            int body = bodies.regionOf(tile);
            if (body != Regions.NONE && (open[body] || bodies.sizeOf(body) > MapGenParams.LAKE_MAX_TILES)) {
                Bits.set(riverSink, tile);
            }
        }
        // Лёд у полюсов есть, только если у мира есть полюса и он не слишком жаркий.
        boolean polarIce = !grid.wrapsY() && params.temperature() < HOT_WORLD_WITHOUT_ICE;
        byte seaIce = TileFeature.maskOf(TileFeature.SEA_ICE);
        tiles().filter(tile -> !Bits.get(land, tile)).forEach(tile -> {
            int x = grid.x(tile);
            int y = grid.y(tile);
            // Глубина — расстояние до суши, размытое шумом: иначе граница моря и океана повторяла бы
            // берег. Отмели (шельф) остаются морем и вдали от берега.
            double depth = toLand[tile] + 5 * (noise.fractal(Layer.SEA_WIDTH, x, y, 14) - 0.5);
            boolean shelf = toLand[tile] <= 8 && noise.fractal(Layer.SHELF, x, y, 20) > 0.6;
            byte type = toLand[tile] <= 1 ? coast
                    : depth <= 3 || shelf || !open[bodies.regionOf(tile)] ? sea
                    : ocean;
            ground[tile] = type;
            if (polarIce && (y < POLAR_ICE_ROWS || y >= grid.height() - POLAR_ICE_ROWS)) {
                features[tile] = seaIce;
            }
        });
    }

    /**
     * Хребет: 1 на линии, где шум проходит через середину, и спадает до 0 за {@code width} клеток
     * от неё. Расстояние до линии оценивается через наклон шума, поэтому хребет одинаково узкий
     * и там, где шум меняется круто, и там, где полого — иначе на пологих местах вырастали плато.
     */
    private double ridge(int layer, int tile, int cell, double width) {
        double here = noise.fractal(layer, grid.x(tile), grid.y(tile), cell);
        double slope = 0;
        for (int d = tile * directions, end = d + directions; d < end; d++) {
            int n = neighbors[d];
            if (n != GridTopology.NO_TILE) {
                slope = Math.max(slope, Math.abs(noise.fractal(layer, grid.x(n), grid.y(n), cell) - here));
            }
        }
        double distance = Math.abs(here - 0.5) / (slope + 0.003);
        return Math.max(0, 1 - distance / width);
    }

    /**
     * Рельеф суши раздаётся долями, а не порогами: параметры задают, какая часть суши станет
     * тундрой, пустыней, лесом и так далее, а шум и широта решают только, ГДЕ это окажется.
     * Поэтому «влажность +40» всегда значит одно и то же, каким бы ни выпал шум.
     */
    private void paintLand() {
        int[] toWater = Regions.distanceFrom(grid, tile -> !Bits.get(land, tile));
        double[] elevation = new double[tileCount];
        double[] warmth = new double[tileCount];
        double[] moisture = new double[tileCount];
        int lastRow = Math.max(1, grid.height() - 1);

        tiles().filter(tile -> Bits.get(land, tile)).forEach(tile -> {
            int x = grid.x(tile);
            int y = grid.y(tile);
            double inland = Math.min(toWater[tile], 5) / 5.0;
            // Длинные хребты и короткие отроги; маска оставляет горы не везде, а отдельными системами.
            double ridges = Math.max(ridge(Layer.RIDGE, tile, 22, 1.6), 0.55 * ridge(Layer.RIDGE_FINE, tile, 10, 1.1));
            double range = clamp((noise.fractal(Layer.RANGE_MASK, x, y, 28) - 0.36) / 0.2, 0, 1);
            elevation[tile] = 0.55 * ridges * range + 0.35 * noise.fractal(Layer.ELEVATION, x, y, 8)
                    + 0.10 * inland + 0.10 * noise.value(Layer.ELEVATION + 5, x, y);

            // 0 на экваторе (середина карты по высоте), 1 на полюсах.
            double latitude = Math.abs(2.0 * y / lastRow - 1);
            // Шум заметный: иначе климатические пояса шли бы ровными полосами.
            warmth[tile] = 1 - latitude + 0.45 * (noise.fractal(Layer.TEMPERATURE, x, y, 16) - 0.5);
            // У воды влажнее. По широте — как на Земле: у экватора пояс дождей, в субтропиках пояс пустынь.
            double rainBelt = Math.max(0, 1 - latitude / 0.18);
            double dryBelt = Math.max(0, 1 - Math.abs(latitude - 0.33) / 0.16);
            moisture[tile] = noise.fractal(Layer.MOISTURE, x, y, 12) + 0.10 / toWater[tile]
                    + 0.15 * rainBelt - 0.15 * dryBelt;
        });

        // Номера клеток суши по возрастанию: на этом порядке держится однозначность ranked().
        int[] landTiles = new int[Bits.count(land)];
        for (int tile = 0, at = 0; tile < tileCount; tile++) {
            if (Bits.get(land, tile)) {
                landTiles[at++] = tile;
            }
        }
        double wet = params.wetness() / 100.0;
        double hot = params.temperature() / 100.0;

        // Возвышенности — самые высокие клетки суши.
        long[] mountainTile = Bits.create(tileCount);
        long[] hillTile = Bits.create(tileCount);
        int[] byHeight = ranked(landTiles, tile -> elevation[tile]);
        int mountainTiles = landTiles.length * params.mountainsPercent() / 100;
        int hillTiles = landTiles.length * params.hillsPercent() / 100;
        for (int rank = 0; rank < mountainTiles + hillTiles; rank++) {
            relief[byHeight[rank]] = rank < mountainTiles ? mountains : hills;
            Bits.set(rank < mountainTiles ? mountainTile : hillTile, byHeight[rank]);
        }

        // Реки: число истоков растёт с площадью суши и с параметром «водоёмы». Вдоль реки влажнее.
        double waterBodies = params.waterBodiesPercent() / 100.0;
        riverSides = RiverCarver.carve(grid, land, riverSink, elevation, mountainTile, hillTile, noise,
                (int) Math.round(landTiles.length / LAND_TILES_PER_RIVER * waterBodies), waterBodies);
        for (int tile : landTiles) {
            for (int sides = Integer.bitCount(riverSides[tile]); sides > 0; sides--) {
                moisture[tile] += RIVERSIDE_MOISTURE;
            }
        }

        // Нижний слой. Тундра — самые холодные клетки, но только в высоких широтах.
        double tundraShare = hot >= 0 ? 0.10 * (1 - hot) : 0.10 + 0.25 * -hot;
        int[] byCold = ranked(landTiles, tile -> -warmth[tile]);
        int tundraTiles = (int) (landTiles.length * tundraShare);
        for (int tile : landTiles) {
            ground[tile] = grassland;
        }
        for (int rank = 0; rank < tundraTiles && warmth[byCold[rank]] < 0.45; rank++) {
            ground[byCold[rank]] = tundra;
        }
        // Остальное делится по влажности: самое сухое — пустыня, затем равнина, остальное — луг.
        double desertShare = wet >= 0 ? 0.20 - 0.18 * wet : 0.20 + 0.35 * -wet;
        double plainsShare = wet >= 0 ? 0.32 - 0.10 * wet : 0.32 - 0.04 * -wet;
        int[] temperate = select(landTiles, tile -> ground[tile] != tundra);
        // Пустыню определяет сухость, а не жара: иначе вся пустыня собиралась бы на экваторе.
        // Холод только запрещает её: сухие места у тундры остаются равниной, а не песком.
        int[] byDryness = ranked(temperate, tile -> -moisture[tile] - 0.8 * Math.max(0, 0.45 - warmth[tile]));
        int desertTiles = (int) (temperate.length * desertShare);
        int plainsTiles = (int) (temperate.length * plainsShare);
        for (int rank = 0; rank < desertTiles + plainsTiles; rank++) {
            ground[byDryness[rank]] = rank < desertTiles ? desert : plains;
        }

        // Растительность — каждая своей долей от ровной суши; делится по очереди. В горах не растёт
        // ничего, на холмах — лес и джунгли, но не болота.
        long[] taken = mountainTile.clone();
        int flat = landTiles.length - mountainTiles - hillTiles;
        // Джунгли — тёплый влажный луг.
        plant(jungle, (int) (flat * clamp(0.05 + 0.04 * wet + 0.04 * hot, 0, 0.20)), taken, landTiles,
                tile -> ground[tile] == grassland && warmth[tile] > 0.62,
                tile -> warmth[tile] + moisture[tile]
                        + 0.8 * noise.fractal(Layer.VEGETATION, grid.x(tile), grid.y(tile), 6));
        // Болота — сырые низины, охотнее у воды, а у озёр особенно.
        plant(marsh, (int) (flat * clamp(0.05 + 0.04 * wet, 0, 0.15)), taken, landTiles,
                tile -> ground[tile] == grassland && relief[tile] == WorldMap.NONE && warmth[tile] > 0.25,
                tile -> moisture[tile] - elevation[tile] + 0.25 / toWater[tile]
                        + (toInlandWater[tile] <= 2 ? 0.7 / toInlandWater[tile] : 0)
                        + 0.9 * noise.fractal(Layer.MARSH, grid.x(tile), grid.y(tile), 5));
        // Лес растёт на лугу, равнине и тундре. Равнина суше луга по определению, поэтому получает
        // поправку: иначе почти весь лес доставался бы лугу.
        plant(forest, (int) (flat * clamp(0.24 + 0.12 * wet, 0.04, 0.45)), taken, landTiles,
                tile -> ground[tile] != desert,
                tile -> moisture[tile] + (ground[tile] == grassland ? 0 : 0.10)
                        + noise.fractal(Layer.VEGETATION + 5, grid.x(tile), grid.y(tile), 6));

        // В холодных краях горы в снегу, а лес хвойный.
        byte snowCapped = TileFeature.maskOf(TileFeature.SNOW_CAPPED);
        byte pineForest = TileFeature.maskOf(TileFeature.PINE_FOREST);
        for (int tile : landTiles) {
            if (relief[tile] == mountains && warmth[tile] < SNOW_LINE) {
                features[tile] = snowCapped;
            } else if (cover[tile] == forest && warmth[tile] < PINE_LINE
                    && noise.fractal(Layer.PINE, grid.x(tile), grid.y(tile), 5) > PINE_PATCHES) {
                // Не сплошь: хвойный лес идёт пятнами вперемежку с лиственным, в том числе на тундре.
                features[tile] = pineForest;
            }
        }
    }

    /** Отдаёт типу {@code count} самых подходящих из ещё свободных клеток. */
    private void plant(byte type, int count, long[] taken, int[] landTiles,
                       IntPredicate eligible, IntToDoubleFunction suitability) {
        int[] candidates = select(landTiles, tile -> !Bits.get(taken, tile) && eligible.test(tile));
        int[] best = ranked(candidates, suitability);
        for (int rank = 0; rank < Math.min(count, best.length); rank++) {
            cover[best[rank]] = type;
            Bits.set(taken, best[rank]);
        }
    }

    /** Подходящие клетки в исходном порядке. */
    private static int[] select(int[] tiles, IntPredicate wanted) {
        int[] result = new int[tiles.length];
        int count = 0;
        for (int tile : tiles) {
            if (wanted.test(tile)) {
                result[count++] = tile;
            }
        }
        return Arrays.copyOf(result, count);
    }

    /**
     * Клетки по убыванию оценки; при равенстве — по номеру, чтобы порядок был однозначным.
     *
     * @param tilesToRank номера клеток по возрастанию
     */
    private int[] ranked(int[] tilesToRank, IntToDoubleFunction score) {
        double[] scores = new double[tileCount];
        IntStream stream = IntStream.of(tilesToRank);
        (parallel ? stream.parallel() : stream).forEach(tile -> scores[tile] = score.applyAsDouble(tile));
        int[] result = tilesToRank.clone();
        IndexSort.byScoreDescending(result, scores);
        return result;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Пустыня и равнина рядом с тундрой становятся лугом. */
    private void softenTundraBorders() {
        byte[] before = ground.clone();
        tiles().filter(tile -> before[tile] == desert || before[tile] == plains).forEach(tile -> {
            for (int d = tile * directions, end = d + directions; d < end; d++) {
                int n = neighbors[d];
                if (n != GridTopology.NO_TILE && before[n] == tundra) {
                    ground[tile] = grassland;
                    return;
                }
            }
        });
    }
}
