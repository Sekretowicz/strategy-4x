package dev.game4x.core.mapgen;

import dev.game4x.core.grid.Regions;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.SquareGrid;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MapGeneratorTest {

    private static final List<TerrainDef> TERRAINS = terrains();
    private static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("wheat", "Wheat", ResourceDef.Kind.BONUS, 2, 0, 0, 0, Set.of("grassland", "plains", "flood_plain")),
            new ResourceDef("fish", "Fish", ResourceDef.Kind.BONUS, 2, 0, 0, 0, Set.of("coast", "sea")),
            new ResourceDef("iron", "Iron", ResourceDef.Kind.STRATEGIC, 0, 1, 0, 150, Set.of("hills", "mountains")),
            new ResourceDef("gems", "Gems", ResourceDef.Kind.LUXURY, 0, 0, 4, 0, Set.of("jungle", "mountains", "forest")),
            new ResourceDef("wine", "Wine", ResourceDef.Kind.LUXURY, 0, 0, 1, 0, Set.of("grassland", "hills", "plains")));
    private static final GridTopology GRID = new DiamondGrid(120, 90, true);
    /** Умолчание {@link MapGenParams#islandMaxTiles()}: массив суши крупнее — континент. */
    private static final int ISLAND_MAX_TILES = 24;

    @Test
    void sameSeedGivesSameMap() {
        MapGenParams params = MapGenParams.builder(42).waterBodiesPercent(250).build();

        assertThat(ids(generate(GRID, params))).isEqualTo(ids(generate(GRID, params)));
        assertThat(ids(generate(GRID, params))).isNotEqualTo(ids(generate(GRID, MapGenParams.builder(43).build())));
    }

    @Test
    void resultDoesNotDependOnThreads() {
        MapGenParams params = MapGenParams.builder(7).continents(4).waterBodiesPercent(250).build();

        WorldMap parallel = MapGenerator.generate(GRID, params, TERRAINS, true);
        WorldMap sequential = MapGenerator.generate(GRID, params, TERRAINS, false);

        assertThat(ids(parallel)).isEqualTo(ids(sequential));
    }

    @ParameterizedTest
    @CsvSource({"1", "2", "3", "5", "8"})
    void makesExactlyRequestedNumberOfContinents(int continents) {
        for (long seed = 1; seed <= 6; seed++) {
            MapGenParams params = MapGenParams.builder(seed).continents(continents)
                    .islandsPercent(400).waterBodiesPercent(200).build();
            WorldMap map = generate(GRID, params);

            assertThat(continentSizes(map)).as("seed %d", seed).hasSize(continents);
        }
    }

    @Test
    void landShareIsCloseToRequested() {
        for (int landPercent : new int[] {15, 30, 50}) {
            WorldMap map = generate(GRID, MapGenParams.builder(5).landPercent(landPercent).build());
            long land = tiles(map).stream().filter(pos -> !map.terrainAt(pos).isWater()).count();
            double share = 100.0 * land / GRID.tileCount();

            assertThat(share).as("requested %d%%", landPercent).isBetween(landPercent * 0.8, landPercent + 1.0);
        }
    }

    @Test
    void inlandWaterIsEnclosedAndHasNoOcean() {
        for (long seed = 1; seed <= 6; seed++) {
            MapGenParams params = MapGenParams.builder(seed).continents(2).landPercent(40)
                    .waterBodiesPercent(300).build();
            WorldMap map = generate(GRID, params);
            Regions water = Regions.label(GRID, tile -> map.terrainAt(GRID.posAt(tile)).isWater());
            int worldOcean = water.largest();

            assertThat(inlandSeas(map)).as("seed %d", seed).isNotEmpty();
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                if (water.regionOf(tile) != Regions.NONE && water.regionOf(tile) != worldOcean) {
                    assertThat(map.terrainAt(GRID.posAt(tile)).id()).isIn("coast", "sea");
                }
            }
        }
    }

    @Test
    void moreWaterBodiesMeansMoreLakesRiversAndInlandSeas() {
        int[] percent = {0, 50, 100, 250};
        int[] lakes = new int[percent.length];
        int[] rivers = new int[percent.length];
        int[] seas = new int[percent.length];
        for (int i = 0; i < percent.length; i++) {
            for (long seed = 1; seed <= 8; seed++) {
                WorldMap map = generate(GRID, MapGenParams.builder(seed).landPercent(45)
                        .waterBodiesPercent(percent[i]).build());
                lakes[i] += enclosedWaterBodies(map).size() - inlandSeas(map).size();
                rivers[i] += map.rivers().edgeCount();
                seas[i] += inlandSeas(map).size();
            }
        }

        assertThat(lakes[0]).isZero();
        assertThat(rivers[0]).isZero();
        assertThat(seas[0]).isZero();
        assertThat(lakes).isSorted().doesNotHaveDuplicates();
        assertThat(rivers).isSorted().doesNotHaveDuplicates();
        // Море на обычной карте — редкость, на «мокрой» — по нескольку на карту.
        assertThat(seas[2]).isBetween(1, 8);
        assertThat(seas[3]).isGreaterThan(seas[2] * 3);
    }

    @Test
    void inlandWaterMayHaveIslandsUnlessIslandsAreOff() {
        int islands = 0;
        int withoutIslands = 0;
        for (long seed = 1; seed <= 6; seed++) {
            MapGenParams.Builder params = MapGenParams.builder(seed).continents(2).landPercent(45)
                    .waterBodiesPercent(300);
            islands += inlandIslands(generate(GRID, params.build()));
            withoutIslands += inlandIslands(generate(GRID, params.islandsPercent(0).build()));
        }

        assertThat(islands).isGreaterThan(3);
        assertThat(withoutIslands).isZero();
    }

    /** Сколько массивов суши лежит внутри замкнутых водоёмов: вся вода вокруг них — не мировой океан. */
    private static int inlandIslands(WorldMap map) {
        GridTopology grid = map.grid();
        Regions land = Regions.label(grid, tile -> !map.isWater(tile));
        Regions water = Regions.label(grid, map::isWater);
        int ocean = water.largest();
        boolean[] touchesOcean = new boolean[land.count()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (land.regionOf(tile) == Regions.NONE) {
                continue;
            }
            for (int d = 0; d < grid.directions(); d++) {
                int neighbor = grid.neighborTable()[tile * grid.directions() + d];
                if (neighbor != GridTopology.NO_TILE && water.regionOf(neighbor) == ocean) {
                    touchesOcean[land.regionOf(tile)] = true;
                }
            }
        }
        int count = 0;
        for (int region = 0; region < land.count(); region++) {
            if (!touchesOcean[region]) {
                assertThat(land.sizeOf(region)).isLessThanOrEqualTo(3);
                count++;
            }
        }
        return count;
    }

    @Test
    void bigInlandSeaHasOpenWaterInTheMiddle() {
        MapGenParams params = MapGenParams.builder(3).continents(1).landPercent(45)
                .waterBodiesPercent(300).build();
        WorldMap map = generate(GRID, params);
        Regions water = Regions.label(GRID, tile -> map.terrainAt(GRID.posAt(tile)).isWater());
        int worldOcean = water.largest();

        boolean inlandSeaTile = false;
        for (int tile = 0; tile < GRID.tileCount(); tile++) {
            int body = water.regionOf(tile);
            inlandSeaTile |= body != Regions.NONE && body != worldOcean && water.sizeOf(body) >= 40
                    && map.terrainAt(GRID.posAt(tile)).id().equals("sea");
        }
        assertThat(inlandSeaTile).isTrue();
    }

    @Test
    void withoutWaterBodiesThereIsNoEnclosedWater() {
        for (long seed = 1; seed <= 6; seed++) {
            WorldMap map = generate(GRID, MapGenParams.builder(seed).waterBodiesPercent(0).build());

            assertThat(enclosedWaterBodies(map)).as("seed %d", seed).isEmpty();
        }
    }

    @Test
    void lakesComeInDifferentSizes() {
        WorldMap map = generate(GRID, MapGenParams.builder(2).landPercent(45).continents(2)
                .waterBodiesPercent(300).build());
        List<Integer> lakes = enclosedWaterBodies(map);

        assertThat(lakes).hasSizeGreaterThan(10);
        assertThat(lakes).anyMatch(size -> size == 1);
        assertThat(lakes).anyMatch(size -> size >= 4);
    }

    @Test
    void islandDensityAndSizeFollowParameters() {
        int few = islandSizes(generate(GRID, MapGenParams.builder(6).islandsPercent(50).build())).size();
        List<Integer> many = islandSizes(generate(GRID, MapGenParams.builder(6).islandsPercent(500).build()));
        int none = islandSizes(generate(GRID, MapGenParams.builder(6).islandsPercent(0).build())).size();

        assertThat(none).isZero();
        assertThat(few).isEqualTo(2);
        assertThat(many).hasSizeBetween(15, 20);
        assertThat(many).allMatch(size -> size <= ISLAND_MAX_TILES);
        assertThat(many).anyMatch(size -> size >= 5);
    }

    @Test
    void islandsScaleWithMapSizeAndContinents() {
        MapGenParams three = MapGenParams.builder(4).build();
        int small = islandSizes(generate(new DiamondGrid(100, 80, true), three)).size();
        int large = islandSizes(generate(new DiamondGrid(200, 160, true), three)).size();
        int manyContinents = islandSizes(generate(new DiamondGrid(200, 160, true),
                MapGenParams.builder(4).continents(7).build())).size();

        // Карта вчетверо больше — островов примерно вчетверо больше; больше континентов — ещё больше.
        assertThat(large).isBetween(small * 3, small * 5);
        assertThat(manyContinents).isGreaterThan(large);
    }

    @Test
    void marshesGatherAroundLakes() {
        int nearLake = 0;
        int nearLakeMarsh = 0;
        double overall = 0;
        for (long seed = 1; seed <= 5; seed++) {
            WorldMap map = generate(GRID, MapGenParams.builder(seed).landPercent(45).waterBodiesPercent(300).build());
            Regions water = Regions.label(GRID, tile -> map.terrainAt(GRID.posAt(tile)).isWater());
            int ocean = water.largest();
            int[] toLake = Regions.distanceFrom(GRID, tile -> water.regionOf(tile) != Regions.NONE && water.regionOf(tile) != ocean);
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                TilePos pos = GRID.posAt(tile);
                if (toLake[tile] == 1 && map.baseTerrainAt(pos).id().equals("grassland")) {
                    nearLake++;
                    nearLakeMarsh += map.terrainAt(pos).id().equals("marsh") ? 1 : 0;
                }
            }
            overall += shareOfLand(map, "marsh") / 5;
        }

        assertThat((double) nearLakeMarsh / nearLake).isGreaterThan(overall * 3);
    }

    @Test
    void forestsOutnumberJunglesAndGrowOnThreeKindsOfLand() {
        WorldMap map = generate(GRID, MapGenParams.builder(12).landPercent(45).build());
        List<String> forestBases = new ArrayList<>();
        for (TilePos pos : tiles(map)) {
            if (map.terrainAt(pos).id().equals("forest")) {
                forestBases.add(map.baseTerrainAt(pos).id());
            }
        }

        assertThat(shareOfLand(map, "forest")).isGreaterThan(shareOfLand(map, "jungle") * 3);
        assertThat(forestBases).contains("grassland", "plains", "tundra").doesNotContain("desert");
        long onPlains = forestBases.stream().filter("plains"::equals).count();
        assertThat((double) onPlains / forestBases.size()).isGreaterThan(0.2);
    }

    @Test
    void coldForestsMixPineAndBroadleaf() {
        int pine = 0;
        int broadleaf = 0;
        for (long seed = 1; seed <= 5; seed++) {
            WorldMap map = generate(GRID, MapGenParams.builder(seed).landPercent(45).temperature(-60).build());
            for (TilePos pos : tiles(map)) {
                if (map.terrainAt(pos).id().equals("forest") && map.baseTerrainAt(pos).id().equals("tundra")) {
                    if (map.hasFeature(pos, TileFeature.PINE_FOREST)) {
                        pine++;
                    } else {
                        broadleaf++;
                    }
                }
            }
        }

        assertThat(pine).isPositive();
        assertThat(broadleaf).isPositive();
        assertThat((double) pine / (pine + broadleaf)).isBetween(0.25, 0.75);
    }

    @Test
    void riversRunBetweenLandTilesDownToWater() {
        DiamondGrid grid = new DiamondGrid(120, 90, true);
        for (long seed = 1; seed <= 4; seed++) {
            WorldMap map = generate(grid, MapGenParams.builder(seed).landPercent(45).build());
            List<Edge> rivers = map.rivers().edges();

            assertThat(rivers).as("seed %d", seed).hasSizeGreaterThan(20);
            assertThat(rivers).allMatch(edge -> !map.terrainAt(edge.a()).isWater() && !map.terrainAt(edge.b()).isWater());

            // Каждая река дотекает до воды: идём от любой её границы по соседним границам с рекой.
            Set<TilePos> wet = new HashSet<>();
            Map<TilePos, List<TilePos>> links = new HashMap<>();
            for (TilePos corner : riverCorners(grid, map)) {
                if (grid.tilesAround(corner).stream().anyMatch(tile -> map.terrainAt(tile).isWater())) {
                    wet.add(corner);
                }
                for (TilePos next : grid.cornerNeighbors(corner)) {
                    grid.edgeBetween(corner, next).filter(edge -> map.rivers().between(edge.a(), edge.b()))
                            .ifPresent(edge -> links.computeIfAbsent(corner, key -> new ArrayList<>()).add(next));
                }
            }
            Set<TilePos> reached = new HashSet<>(wet);
            List<TilePos> frontier = new ArrayList<>(wet);
            while (!frontier.isEmpty()) {
                TilePos corner = frontier.remove(frontier.size() - 1);
                for (TilePos next : links.getOrDefault(corner, List.of())) {
                    if (reached.add(next)) {
                        frontier.add(next);
                    }
                }
            }
            assertThat(reached).as("seed %d", seed).containsAll(links.keySet());
        }
    }

    @Test
    void desertAlongRiverBecomesFloodPlain() {
        int floodPlains = 0;
        for (long seed = 1; seed <= 4; seed++) {
            WorldMap map = generate(GRID, MapGenParams.builder(seed).landPercent(45).wetness(-40).build());
            for (TilePos pos : tiles(map)) {
                String terrain = map.terrainAt(pos).id();
                if (terrain.equals("flood_plain")) {
                    floodPlains++;
                    assertThat(map.rivers().borders(pos)).isTrue();
                    // Пойма — сама грунт: ровная и открытая.
                    assertThat(map.baseTerrainAt(pos).id()).isEqualTo("flood_plain");
                }
                // Обратное тоже верно: ровной пустыни у реки не остаётся.
                if (terrain.equals("desert")) {
                    assertThat(map.rivers().borders(pos)).isFalse();
                }
            }
        }
        assertThat(floodPlains).isPositive();
    }

    @Test
    void riversStartAtMountainsOrLakes() {
        DiamondGrid grid = new DiamondGrid(120, 90, true);
        int sources = 0;
        int atMountainOrLake = 0;
        for (long seed = 1; seed <= 4; seed++) {
            WorldMap map = generate(grid, MapGenParams.builder(seed).landPercent(45).mountainsPercent(8).build());
            // Исток — угол, в котором сходится ровно одна граница с рекой и рядом нет моря.
            for (TilePos corner : riverCorners(grid, map)) {
                long riverSides = grid.cornerNeighbors(corner).stream()
                        .filter(next -> grid.edgeBetween(corner, next)
                                .filter(edge -> map.rivers().between(edge.a(), edge.b())).isPresent())
                        .count();
                List<TilePos> around = grid.tilesAround(corner);
                boolean atSea = around.stream().anyMatch(tile -> map.terrainAt(tile).id().matches("sea|ocean")
                        || map.terrainAt(tile).id().equals("coast") && isOpenWater(map, tile));
                if (riverSides != 1 || atSea) {
                    continue;
                }
                sources++;
                boolean relief = around.stream().anyMatch(tile -> map.reliefAt(grid.indexOf(tile)) != null);
                boolean lake = around.stream().anyMatch(tile -> map.terrainAt(tile).isWater());
                atMountainOrLake += relief || lake ? 1 : 0;
            }
        }

        assertThat(sources).isGreaterThan(20);
        assertThat((double) atMountainOrLake / sources).isGreaterThan(0.8);
    }

    /** Принадлежит ли клетка воды мировому океану, а не озеру. */
    private static boolean isOpenWater(WorldMap map, TilePos pos) {
        GridTopology grid = map.grid();
        Regions water = Regions.label(grid, tile -> map.terrainAt(grid.posAt(tile)).isWater());
        return water.regionOf(grid.indexOf(pos)) == water.largest();
    }

    @Test
    void riversAreTheSameOnAnyNumberOfThreads() {
        MapGenParams params = MapGenParams.builder(9).build();

        assertThat(MapGenerator.generate(GRID, params, TERRAINS, true).rivers().edges())
                .isEqualTo(MapGenerator.generate(GRID, params, TERRAINS, false).rivers().edges());
    }

    /** Углы клеток, в которых сходится хотя бы одна граница с рекой. */
    private static Set<TilePos> riverCorners(DiamondGrid grid, WorldMap map) {
        Set<TilePos> result = new HashSet<>();
        for (Edge edge : map.rivers().edges()) {
            List<TilePos> shared = new ArrayList<>(grid.corners(edge.a()));
            shared.retainAll(grid.corners(edge.b()));
            result.addAll(shared);
        }
        return result;
    }

    @Test
    void straitsAreAtLeastAsWideAsRequested() {
        for (int strait : new int[] {2, 5}) {
            WorldMap map = generate(GRID, MapGenParams.builder(8).continents(4).minStraitTiles(strait).build());
            Regions land = Regions.label(GRID, tile -> !map.terrainAt(GRID.posAt(tile)).isWater());

            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                if (land.regionOf(tile) == Regions.NONE) {
                    continue;
                }
                for (TilePos near : GRID.area(GRID.posAt(tile), strait)) {
                    int other = land.regionOf(GRID.indexOf(near));
                    assertThat(other == Regions.NONE || other == land.regionOf(tile))
                            .as("landmasses closer than %d tiles at %s", strait, near).isTrue();
                }
            }
        }
    }

    @Test
    void wetnessShiftsSharesOfDesertAndGrassland() {
        double[] desert = new double[3];
        double[] green = new double[3];
        double[] marsh = new double[3];
        int[] wetness = {-100, 0, 100};
        for (int i = 0; i < wetness.length; i++) {
            WorldMap map = generate(GRID, MapGenParams.builder(12).wetness(wetness[i]).build());
            desert[i] = shareOfLand(map, "desert");
            green[i] = shareOfLand(map, "grassland") + shareOfLand(map, "forest")
                    + shareOfLand(map, "jungle") + shareOfLand(map, "marsh");
            marsh[i] = shareOfLand(map, "marsh");
        }

        assertThat(desert[0]).isGreaterThan(desert[1] + 0.1);
        assertThat(desert[1]).isGreaterThan(desert[2] + 0.05);
        assertThat(green[2]).isGreaterThan(green[1] + 0.05);
        assertThat(green[1]).isGreaterThan(green[0] + 0.1);
        assertThat(marsh[2]).isGreaterThan(marsh[0]);
    }

    @Test
    void desertsLieInSubtropicsNotOnEquator() {
        int[] desert = new int[2];
        int[] land = new int[2];
        for (long seed = 1; seed <= 8; seed++) {
            WorldMap map = generate(GRID, MapGenParams.builder(seed).landPercent(45).build());
            for (TilePos pos : tiles(map)) {
                double latitude = Math.abs(2.0 * pos.y() / (GRID.height() - 1) - 1);
                int band = latitude < 0.15 ? 0 : latitude > 0.22 && latitude < 0.45 ? 1 : -1;
                if (band < 0 || map.terrainAt(pos).isWater()) {
                    continue;
                }
                land[band]++;
                if (map.baseTerrainAt(pos).id().equals("desert")) {
                    desert[band]++;
                }
            }
        }
        double equator = (double) desert[0] / land[0];
        double subtropics = (double) desert[1] / land[1];

        assertThat(subtropics).isGreaterThan(equator * 2);
        assertThat(equator).isLessThan(0.12);
    }

    @Test
    void marshesAreComparableToJungles() {
        WorldMap map = generate(GRID, MapGenParams.builder(12).build());

        assertThat(shareOfLand(map, "marsh")).isGreaterThan(0.02);
        assertThat(shareOfLand(map, "marsh")).isGreaterThan(shareOfLand(map, "jungle") * 0.5);
    }

    @Test
    void temperatureShiftsShareOfTundra() {
        double cold = shareOfLand(generate(GRID, MapGenParams.builder(12).temperature(-100).build()), "tundra");
        double normal = shareOfLand(generate(GRID, MapGenParams.builder(12).temperature(0).build()), "tundra");
        double hot = shareOfLand(generate(GRID, MapGenParams.builder(12).temperature(100).build()), "tundra");

        assertThat(cold).isGreaterThan(normal);
        assertThat(normal).isGreaterThan(hot);
        assertThat(hot).isZero();
    }

    @Test
    void waterNextToLandIsAlwaysCoast() {
        WorldMap map = generate(GRID, MapGenParams.builder(11).waterBodiesPercent(250).build());

        for (TilePos pos : tiles(map)) {
            if (map.terrainAt(pos).isWater()) {
                continue;
            }
            assertThat(map.baseTerrainAt(pos).isWater()).isFalse();
            for (TilePos n : GRID.neighbors(pos)) {
                if (map.terrainAt(n).isWater()) {
                    assertThat(map.terrainAt(n).id()).isEqualTo("coast");
                }
            }
        }
    }

    @Test
    void mountainsAndHillsTakeRequestedShareOfLand() {
        WorldMap map = generate(GRID, MapGenParams.builder(9).hillsPercent(20).mountainsPercent(10).build());
        long land = tiles(map).stream().filter(pos -> !map.terrainAt(pos).isWater()).count();
        int mountains = 0;
        int hills = 0;
        int forestedHills = 0;
        for (int tile = 0; tile < GRID.tileCount(); tile++) {
            String relief = map.reliefAt(tile) == null ? "" : map.reliefAt(tile).id();
            mountains += relief.equals("mountains") ? 1 : 0;
            hills += relief.equals("hills") ? 1 : 0;
            forestedHills += relief.equals("hills") && map.coverAt(tile) != null ? 1 : 0;
            // В горах ничего не растёт, болот на холмах нет.
            assertThat(relief.equals("mountains") && map.coverAt(tile) != null).isFalse();
            assertThat(!relief.isEmpty() && map.coverAt(tile) != null && map.coverAt(tile).id().equals("marsh"))
                    .isFalse();
        }

        assertThat(mountains).isEqualTo(land * 10 / 100);
        assertThat(hills).isEqualTo(land * 20 / 100);
        // Высота и покров независимы: часть холмов под лесом или джунглями.
        assertThat(forestedHills).isBetween(hills / 20, hills * 3 / 4);
    }

    @Test
    void tundraBordersOnlyGrasslandWhenAsked() {
        WorldMap map = generate(GRID, MapGenParams.builder(4).temperature(-60).build());

        long tundra = 0;
        for (TilePos pos : tiles(map)) {
            if (!map.baseTerrainAt(pos).id().equals("tundra")) {
                continue;
            }
            tundra++;
            for (TilePos n : GRID.neighbors(pos)) {
                assertThat(map.baseTerrainAt(n).id()).isNotIn("desert", "plains");
            }
        }
        assertThat(tundra).isPositive();
    }

    @Test
    void worksOnWorldClosedInBothDirections() {
        GridTopology torus = new DiamondGrid(120, 90, true, true);
        for (long seed = 1; seed <= 4; seed++) {
            WorldMap map = generate(torus, MapGenParams.builder(seed).continents(3).waterBodiesPercent(250).build());

            assertThat(continentSizes(map)).as("seed %d", seed).hasSize(3);
            assertThat(shareOfLand(map, "grassland")).isPositive();
            assertThat(tiles(map)).anyMatch(pos -> map.terrainAt(pos).id().equals("ocean"));
        }
    }

    @Test
    void mountainsFormRangesNotPlateaus() {
        WorldMap map = generate(GRID, MapGenParams.builder(7).landPercent(50).continents(2).mountainsPercent(12).build());
        int mountains = 0;
        int surrounded = 0;
        for (TilePos pos : tiles(map)) {
            if (!map.terrainAt(pos).id().equals("mountains")) {
                continue;
            }
            mountains++;
            if (GRID.neighbors(pos).stream().allMatch(n -> map.terrainAt(n).id().equals("mountains"))) {
                surrounded++;
            }
        }

        assertThat(mountains).isPositive();
        assertThat((double) surrounded / mountains).isLessThan(0.08);
    }

    @Test
    void polesAreCoveredWithSeaIceUnlessWorldWrapsVertically() {
        WorldMap withPoles = generate(GRID, MapGenParams.builder(3).build());
        WorldMap torus = generate(new DiamondGrid(120, 90, true, true), MapGenParams.builder(3).build());
        WorldMap hot = generate(GRID, MapGenParams.builder(3).temperature(80).build());

        assertThat(tiles(withPoles)).filteredOn(pos -> withPoles.hasFeature(pos, TileFeature.SEA_ICE))
                .isNotEmpty()
                .allMatch(pos -> withPoles.terrainAt(pos).isWater() && (pos.y() < 2 || pos.y() >= 88));
        assertThat(tiles(torus)).noneMatch(pos -> torus.hasFeature(pos, TileFeature.SEA_ICE));
        assertThat(tiles(hot)).noneMatch(pos -> hot.hasFeature(pos, TileFeature.SEA_ICE));
    }

    @Test
    void landKeepsAwayFromPoles() {
        int nearPole = 0;
        int land = 0;
        for (long seed = 1; seed <= 8; seed++) {
            WorldMap map = generate(GRID, MapGenParams.builder(seed).landPercent(50).islandsPercent(300).build());
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                if (map.isWater(tile)) {
                    continue;
                }
                int rows = Math.min(GRID.y(tile), GRID.height() - 1 - GRID.y(tile));
                assertThat(rows).as("seed %d", seed).isGreaterThanOrEqualTo(6);
                land++;
                nearPole += rows < 8 ? 1 : 0;
            }
        }
        // В восьми строках у полюсов (18% карты) суши в разы меньше, чем вышло бы при равномерном размещении.
        assertThat((double) nearPole / land).isLessThan(0.05);
    }

    @Test
    void resourcesLieOnTheirTerrainApartFromEachOther() {
        MapGenParams params = MapGenParams.builder(4).landPercent(45).waterBodiesPercent(0).build();
        WorldMap map = MapGenerator.generate(GRID, params, TERRAINS, RESOURCES, true);

        Map<String, Integer> counts = new HashMap<>();
        for (int tile = 0; tile < GRID.tileCount(); tile++) {
            ResourceDef resource = map.resourceAt(tile);
            if (resource == null) {
                continue;
            }
            counts.merge(resource.id(), 1, Integer::sum);
            assertThat(resource.terrains()).contains(map.terrainAt(tile).id());
            // Вплотную стоят только месторождения одного гнезда роскоши.
            for (TilePos n : GRID.neighbors(GRID.posAt(tile))) {
                ResourceDef near = map.resourceAt(GRID.indexOf(n));
                assertThat(near == null || near == resource && resource.kind() == ResourceDef.Kind.LUXURY)
                        .as("different resources side by side at %s", n).isTrue();
            }
        }
        assertThat(counts.keySet()).containsExactlyInAnyOrder("wheat", "fish", "iron", "gems", "wine");
        assertThat(counts.get("wheat")).isGreaterThan(8);
    }

    @Test
    void landmassWithoutCitySiteHasNoResources() {
        int barren = 0;
        for (long seed = 1; seed <= 6; seed++) {
            MapGenParams params = MapGenParams.builder(seed).landPercent(40).islandsPercent(500)
                    .mountainsPercent(35).players(6).build();
            WorldMap map = MapGenerator.generate(GRID, params, TERRAINS, RESOURCES, true);
            Regions land = Regions.label(GRID, tile -> !map.isWater(tile));
            boolean[] habitable = new boolean[land.count()];
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                if (land.regionOf(tile) != Regions.NONE && map.allowsCity(tile)) {
                    habitable[land.regionOf(tile)] = true;
                }
            }
            for (boolean value : habitable) {
                barren += value ? 0 : 1;
            }
            // Горам в тесте разрешено железо, но со скалы без места под город его не забрать.
            // Ресурс на воде — только там, куда дотянется город: в двух клетках от места под него.
            int[] toCitySite = Regions.distanceFrom(GRID, map::allowsCity);
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                if (land.regionOf(tile) != Regions.NONE && !habitable[land.regionOf(tile)]) {
                    assertThat(map.resourceAt(tile)).as("seed %d, %s", seed, GRID.posAt(tile)).isNull();
                }
                if (map.isWater(tile) && map.resourceAt(tile) != null) {
                    assertThat(toCitySite[tile]).as("seed %d, %s", seed, GRID.posAt(tile)).isLessThanOrEqualTo(2);
                }
            }
        }
        assertThat(barren).isPositive();
    }

    @Test
    void coastHasNoWaterTilesBoxedInByLandOnAllFourSides() {
        int pinholes = 0;
        int alternatingRows = 0;
        for (long seed = 1; seed <= 8; seed++) {
            WorldMap map = generate(GRID, MapGenParams.builder(seed).landPercent(50).continents(2)
                    .waterBodiesPercent(0).build());
            int[] table = GRID.neighborTable();
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                if (!map.isWater(tile)) {
                    continue;
                }
                int landSides = 0;
                for (int d = 1; d < 8; d += 2) {
                    int n = table[tile * 8 + d];
                    landSides += n != GridTopology.NO_TILE && !map.isWater(n) ? 1 : 0;
                }
                int rows = Math.min(GRID.y(tile), GRID.height() - 1 - GRID.y(tile));
                pinholes += landSides == 4 && rows >= 12 ? 1 : 0;
                // У полюсов суша с водой раньше чередовались через строку.
                alternatingRows += landSides == 4 && rows < 12 ? 1 : 0;
            }
        }
        assertThat(pinholes).isZero();
        assertThat(alternatingRows).isLessThan(4);
    }

    @Test
    void luxuriesLieInNestsOfSeveralDeposits() {
        int deposits = 0;
        int withCompany = 0;
        for (long seed = 1; seed <= 5; seed++) {
            WorldMap map = MapGenerator.generate(GRID, MapGenParams.builder(seed).landPercent(45).players(6).build(),
                    TERRAINS, RESOURCES, true);
            int[] around = new int[81];
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                ResourceDef resource = map.resourceAt(tile);
                if (resource == null || resource.kind() != ResourceDef.Kind.LUXURY) {
                    continue;
                }
                deposits++;
                int same = 0;
                for (int i = 0, n = GRID.area(tile, 4, around); i < n; i++) {
                    same += map.resourceAt(around[i]) == resource ? 1 : 0;
                }
                // В счёт входит и сама клетка: в гнезде не меньше трёх месторождений.
                withCompany += same >= 3 ? 1 : 0;
            }
        }

        assertThat(deposits).isGreaterThan(40);
        assertThat((double) withCompany / deposits).isGreaterThan(0.85);
    }

    @Test
    void bonusResourceAmountFollowsParameterAndDoesNotDependOnThreads() {
        MapGenParams.Builder params = MapGenParams.builder(4).landPercent(45);
        int none = bonusCount(MapGenerator.generate(GRID, params.bonusResourcesPercent(0).build(), TERRAINS, RESOURCES, true));
        int usual = bonusCount(MapGenerator.generate(GRID, params.bonusResourcesPercent(100).build(), TERRAINS, RESOURCES, true));
        int rich = bonusCount(MapGenerator.generate(GRID, params.bonusResourcesPercent(200).build(), TERRAINS, RESOURCES, true));

        assertThat(none).isZero();
        assertThat(usual).isGreaterThan(30);
        assertThat(rich).isBetween(usual * 3 / 2, usual * 5 / 2);
        // Редкие ресурсы от этой настройки не зависят; без списка ресурсов их нет вовсе.
        assertThat(resourceCount(MapGenerator.generate(GRID, params.bonusResourcesPercent(0).build(), TERRAINS,
                RESOURCES, true))).isPositive();
        assertThat(resourceCount(generate(GRID, params.build()))).isZero();

        WorldMap parallel = MapGenerator.generate(GRID, params.players(5).build(), TERRAINS, RESOURCES, true);
        WorldMap sequential = MapGenerator.generate(GRID, params.players(5).build(), TERRAINS, RESOURCES, false);
        for (int tile = 0; tile < GRID.tileCount(); tile++) {
            assertThat(parallel.resourceIndex(tile)).isEqualTo(sequential.resourceIndex(tile));
        }
        for (int player = 0; player < 5; player++) {
            assertThat(parallel.startTile(player)).isEqualTo(sequential.startTile(player));
        }
    }

    @Test
    void islandsInInlandSeasUsuallyHoldRareResource() {
        int islands = 0;
        int withRare = 0;
        for (long seed = 1; seed <= 8; seed++) {
            MapGenParams params = MapGenParams.builder(seed).continents(2).landPercent(45)
                    .waterBodiesPercent(300).build();
            WorldMap map = MapGenerator.generate(GRID, params, TERRAINS, RESOURCES, true);
            Regions land = Regions.label(GRID, tile -> !map.isWater(tile));
            Regions water = Regions.label(GRID, map::isWater);
            int ocean = water.largest();
            boolean[] onOcean = new boolean[land.count()];
            boolean[] rare = new boolean[land.count()];
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                int mass = land.regionOf(tile);
                if (mass == Regions.NONE) {
                    continue;
                }
                rare[mass] |= map.resourceAt(tile) != null && map.resourceAt(tile).kind() != ResourceDef.Kind.BONUS;
                for (TilePos n : GRID.neighbors(GRID.posAt(tile))) {
                    onOcean[mass] |= water.regionOf(GRID.indexOf(n)) == ocean;
                }
            }
            for (int mass = 0; mass < land.count(); mass++) {
                islands += onOcean[mass] ? 0 : 1;
                withRare += !onOcean[mass] && rare[mass] ? 1 : 0;
            }
        }

        assertThat(islands).isGreaterThan(3);
        // Редких ресурсов в тесте всего три, и не всякий остров им подходит по рельефу.
        assertThat((double) withRare / islands).isGreaterThan(0.3);
    }

    @Test
    void startPositionsAreOnGoodLandFarApart() {
        for (long seed = 1; seed <= 5; seed++) {
            MapGenParams params = MapGenParams.builder(seed).landPercent(40).players(6).build();
            WorldMap map = MapGenerator.generate(GRID, params, TERRAINS, RESOURCES, true);

            assertThat(map.startCount()).isEqualTo(6);
            int closest = Integer.MAX_VALUE;
            for (int a = 0; a < 6; a++) {
                int tile = map.startTile(a);
                assertThat(map.groundAt(tile).id()).as("seed %d", seed).isIn("grassland", "plains", "flood_plain");
                assertThat(map.reliefAt(tile)).isNull();
                assertThat(map.coverAt(tile)).isNull();
                for (int b = 0; b < a; b++) {
                    closest = Math.min(closest, GRID.distance(tile, map.startTile(b)));
                }
            }
            assertThat(closest).as("seed %d", seed).isGreaterThanOrEqualTo(10);
        }
        assertThat(generate(GRID, MapGenParams.builder(1).build()).startCount()).isZero();
        assertThatThrownBy(() -> generate(new DiamondGrid(40, 30, true),
                MapGenParams.builder(1).continents(1).islandsPercent(0).players(40).build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("players");
    }

    @Test
    void resourceWithFrequencyInDataAppearsThatManyTimesPerPlayer() {
        // У железа в данных 150%: полтора месторождения на игрока.
        for (int players : new int[] {4, 8}) {
            WorldMap map = MapGenerator.generate(GRID,
                    MapGenParams.builder(4).landPercent(45).waterBodiesPercent(0).players(players).build(),
                    TERRAINS, RESOURCES, true);
            int iron = 0;
            for (int tile = 0; tile < GRID.tileCount(); tile++) {
                iron += map.resourceAt(tile) != null && map.resourceAt(tile).id().equals("iron") ? 1 : 0;
            }
            assertThat(iron).as("%d players", players).isEqualTo(players * 3 / 2);
        }
    }

    private static int bonusCount(WorldMap map) {
        int count = 0;
        for (int tile = 0; tile < map.grid().tileCount(); tile++) {
            count += map.resourceAt(tile) != null && map.resourceAt(tile).kind() == ResourceDef.Kind.BONUS ? 1 : 0;
        }
        return count;
    }

    private static int resourceCount(WorldMap map) {
        int count = 0;
        for (int tile = 0; tile < map.grid().tileCount(); tile++) {
            count += map.resourceAt(tile) != null ? 1 : 0;
        }
        return count;
    }

    @Test
    void worksOnAnyTopology() {
        GridTopology square = new SquareGrid(70, 50, false);
        WorldMap map = generate(square, MapGenParams.builder(1).continents(2).build());

        assertThat(continentSizes(map)).hasSize(2);
    }

    @Test
    void rejectsParametersThatCannotBeSatisfied() {
        GridTopology tiny = new DiamondGrid(24, 24, false);

        assertThatThrownBy(() -> generate(tiny, MapGenParams.builder(1).continents(12).build()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be satisfied");
        assertThatThrownBy(() -> MapGenParams.builder(1).continents(0).build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MapGenerator.generate(GRID, MapGenParams.builder(1).build(), TERRAINS.subList(0, 5)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("terrain type");
    }

    private static WorldMap generate(GridTopology grid, MapGenParams params) {
        return MapGenerator.generate(grid, params, TERRAINS);
    }

    /** Размеры массивов суши крупнее острова. */
    private static List<Integer> continentSizes(WorldMap map) {
        GridTopology grid = map.grid();
        Regions land = Regions.label(grid, tile -> !map.terrainAt(grid.posAt(tile)).isWater());
        List<Integer> sizes = new ArrayList<>();
        for (int region = 0; region < land.count(); region++) {
            if (land.sizeOf(region) > ISLAND_MAX_TILES) {
                sizes.add(land.sizeOf(region));
            }
        }
        return sizes;
    }

    /** Размеры массивов суши не крупнее острова. */
    private static List<Integer> islandSizes(WorldMap map) {
        GridTopology grid = map.grid();
        Regions land = Regions.label(grid, tile -> !map.terrainAt(grid.posAt(tile)).isWater());
        List<Integer> sizes = new ArrayList<>();
        for (int region = 0; region < land.count(); region++) {
            if (land.sizeOf(region) <= ISLAND_MAX_TILES) {
                sizes.add(land.sizeOf(region));
            }
        }
        return sizes;
    }

    /** Размеры водоёмов, не соединённых с мировым океаном. */
    private static List<Integer> enclosedWaterBodies(WorldMap map) {
        GridTopology grid = map.grid();
        Regions water = Regions.label(grid, tile -> map.terrainAt(grid.posAt(tile)).isWater());
        List<Integer> sizes = new ArrayList<>();
        for (int body = 0; body < water.count(); body++) {
            if (body != water.largest()) {
                sizes.add(water.sizeOf(body));
            }
        }
        return sizes;
    }

    /** Размеры замкнутых водоёмов крупнее любого озера. */
    private static List<Integer> inlandSeas(WorldMap map) {
        return enclosedWaterBodies(map).stream().filter(size -> size > MapGenParams.LAKE_MAX_TILES).toList();
    }

    /** Доля клеток суши с данным рельефом (с точки зрения правил: лес на лугу — это лес). */
    private static double shareOfLand(WorldMap map, String terrainId) {
        long land = tiles(map).stream().filter(pos -> !map.terrainAt(pos).isWater()).count();
        long matching = tiles(map).stream().filter(pos -> map.terrainAt(pos).id().equals(terrainId)).count();
        return (double) matching / land;
    }

    private static List<TilePos> tiles(WorldMap map) {
        List<TilePos> result = new ArrayList<>();
        for (int i = 0; i < map.grid().tileCount(); i++) {
            result.add(map.grid().posAt(i));
        }
        return result;
    }

    private static List<String> ids(WorldMap map) {
        List<String> result = new ArrayList<>();
        for (TilePos pos : tiles(map)) {
            result.add(map.terrainAt(pos).id() + "/" + map.baseTerrainAt(pos).id());
        }
        return result;
    }

    private static List<TerrainDef> terrains() {
        List<TerrainDef> result = new ArrayList<>();
        for (String id : List.of("desert", "plains", "grassland", "tundra", "flood_plain", "hills", "mountains",
                "forest", "jungle", "marsh")) {
            result.add(new TerrainDef(id, TerrainAxis.ofStandardId(id), id, 1, false, 0, 0, 0, 0,
                    id.equals("mountains") ? Set.of(TerrainDef.TAG_NO_CITIES) : Set.of()));
        }
        for (String id : List.of("coast", "sea", "ocean")) {
            result.add(new TerrainDef(id, TerrainAxis.ofStandardId(id), id, 1, false, 0, 0, 0, 0, Set.of(TerrainDef.TAG_WATER)));
        }
        return result;
    }
}
