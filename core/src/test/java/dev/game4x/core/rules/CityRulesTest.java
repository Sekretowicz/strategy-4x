package dev.game4x.core.rules;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.rules.CityRules.FoundCity;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CityRulesTest {

    private static final byte GRASS = 0;
    private static final byte COAST = 1;
    private static final byte HILLS = 2;
    private static final byte MOUNTAINS = 3;
    private static final byte FOREST = 4;
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of()),
            new TerrainDef("mountains", TerrainAxis.RELIEF, "Mountains", 3, false, 0, 1, 0, 100,
                    Set.of(TerrainDef.TAG_NO_CITIES)),
            new TerrainDef("forest", TerrainAxis.COVER, "Forest", 2, false, 1, 2, 0, 25, Set.of()));
    private static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("wheat", "Wheat", ResourceDef.Kind.BONUS, 2, 0, 0, 0, Set.of("grassland")),
            new ResourceDef("gold", "Gold", ResourceDef.Kind.BONUS, 0, 1, 4, 0, Set.of("hills")));
    /** Правила Civ3: посёлок до 6, город до 12, города не вплотную, территория на шаг, работа на два. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final byte[] relief = new byte[grid.tileCount()];
    private final byte[] cover = new byte[grid.tileCount()];
    private final byte[] resource = new byte[grid.tileCount()];

    CityRulesTest() {
        Arrays.fill(relief, WorldMap.NONE);
        Arrays.fill(cover, WorldMap.NONE);
        Arrays.fill(resource, WorldMap.NONE);
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(GameRules rules, Edge... rivers) {
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, cover, new byte[grid.tileCount()],
                Rivers.of(grid, List.of(rivers))).withResources(RESOURCES, resource);
        return new World(map, rules, 2);
    }

    @Test
    void cityNeedsDryLandThatAllowsCitiesAwayFromOtherCities() {
        ground[at(10, 10)] = COAST;
        relief[at(14, 10)] = MOUNTAINS;
        relief[at(18, 10)] = HILLS;
        cover[at(18, 10)] = FOREST;
        World world = world(RULES);

        assertThat(CityRules.canFound(world, 0, at(10, 10))).isEqualTo(FoundCity.WATER);
        assertThat(CityRules.canFound(world, 0, at(14, 10))).isEqualTo(FoundCity.TERRAIN);
        assertThat(CityRules.canFound(world, 0, at(18, 10))).isEqualTo(FoundCity.OK);
        assertThat(CityRules.canFound(world, 5, at(18, 10))).isEqualTo(FoundCity.UNKNOWN_PLAYER);

        int city = CityRules.found(world, 0, at(20, 20), "First");
        assertThat(city).isZero();
        assertThat(CityRules.canFound(world, 0, at(20, 20))).isEqualTo(FoundCity.OCCUPIED);
        // Вплотную нельзя ни через сторону, ни через угол; через клетку — можно.
        assertThat(CityRules.canFound(world, 0, at(21, 21))).isEqualTo(FoundCity.TOO_CLOSE);
        assertThat(CityRules.canFound(world, 1, at(20, 18))).isEqualTo(FoundCity.TOO_CLOSE);
        assertThat(CityRules.canFound(world, 0, at(22, 22))).isEqualTo(FoundCity.OK);
        assertThat(CityRules.canFound(world, 1, at(22, 22))).isEqualTo(FoundCity.OK);
        // Отказ ничего не меняет.
        assertThat(CityRules.found(world, 0, at(21, 21), "Second")).isEqualTo(World.NONE);
        assertThat(world.cityCount()).isEqualTo(1);
    }

    @Test
    void foreignTerritoryIsClosedForSettling() {
        // Территория шире запрета на соседство: клетка в двух шагах уже чужая.
        World world = world(new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 2, 20, 40, 60, 2));
        CityRules.found(world, 0, at(20, 20), "First");

        assertThat(CityRules.canFound(world, 1, at(22, 22))).isEqualTo(FoundCity.FOREIGN_TERRITORY);
        assertThat(CityRules.canFound(world, 0, at(22, 22))).isEqualTo(FoundCity.OK);
        assertThat(CityRules.canFound(world, 1, at(26, 26))).isEqualTo(FoundCity.OK);
    }

    @Test
    void firstCityIsCapitalAndClaimsLandAround() {
        World world = world(RULES);
        int first = CityRules.found(world, 0, at(20, 20), "First");
        int second = CityRules.found(world, 0, at(24, 20), "Second");
        int rival = CityRules.found(world, 1, at(22, 22), "Rival");

        assertThat(world.isCapital(first)).isTrue();
        assertThat(world.isCapital(second)).isFalse();
        assertThat(world.isCapital(rival)).isTrue();
        assertThat(world.cityName(second)).isEqualTo("Second");
        assertThat(world.cityPopulation(first)).isEqualTo(1);
        assertThat(world.cityAt(at(20, 20))).isEqualTo(first);
        assertThat(world.cityCountOf(0)).isEqualTo(2);

        for (TilePos near : grid.neighbors(new TilePos(20, 20))) {
            assertThat(world.tileOwner(grid.indexOf(near))).isZero();
            assertThat(world.tileBorderCity(grid.indexOf(near))).isEqualTo(first);
        }
        assertThat(world.tileOwner(at(20, 24))).isEqualTo(World.NONE);
        // Клетка (21,21) уже у первого города: соперник её не отбирает, но свою получает.
        assertThat(world.tileOwner(at(21, 21))).isZero();
        assertThat(world.tileOwner(at(22, 22))).isEqualTo(1);
        assertThat(world.tileOwner(at(23, 23))).isEqualTo(1);
    }

    @Test
    void workAreaIsFatCrossOfTwentyOneTiles() {
        World world = world(RULES);
        int[] area = new int[CityRules.MAX_WORK_AREA];
        int count = CityRules.workArea(world, at(20, 20), area);

        assertThat(count).isEqualTo(21);
        List<Integer> tiles = Arrays.stream(area, 0, count).boxed().toList();
        assertThat(tiles).doesNotHaveDuplicates().contains(at(20, 20), at(22, 22), at(22, 20), at(23, 21));
        assertThat(tiles).allMatch(tile -> grid.distance(tile, at(20, 20)) <= 2);
        // Четыре дальних угла квадрата 5×5 — два шага строго вверх, вниз, влево или вправо.
        assertThat(tiles).doesNotContain(at(20, 16), at(20, 24), at(16, 20));
        // У края карты округа меньше.
        assertThat(CityRules.workArea(world, at(0, 0), area)).isLessThan(21);
    }

    @Test
    void tileYieldComesFromTopLayerPlusResourceAndRiver() {
        relief[at(10, 10)] = HILLS;
        cover[at(12, 10)] = FOREST;
        relief[at(14, 10)] = HILLS;
        cover[at(14, 10)] = FOREST;
        resource[at(16, 10)] = 0;
        relief[at(18, 10)] = HILLS;
        resource[at(18, 10)] = 1;
        World world = world(RULES, Edge.of(new TilePos(20, 10), new TilePos(21, 11)));

        assertThat(yields(world, at(8, 10))).containsExactly(2, 0, 0);
        assertThat(yields(world, at(10, 10))).containsExactly(1, 0, 0);
        assertThat(yields(world, at(12, 10))).containsExactly(1, 2, 0);
        // Лес на холмах даёт урожай леса; защищают и холмы, и лес.
        assertThat(yields(world, at(14, 10))).containsExactly(1, 2, 0);
        assertThat(world.map().defenseBonusPercent(at(14, 10))).isEqualTo(75);
        assertThat(world.map().defenseBonusPercent(at(10, 10))).isEqualTo(50);
        assertThat(world.map().defenseBonusPercent(at(8, 10))).isEqualTo(10);
        assertThat(yields(world, at(16, 10))).containsExactly(4, 0, 0);
        assertThat(yields(world, at(18, 10))).containsExactly(1, 1, 4);
        // Река прибавляет торговлю обоим берегам.
        assertThat(yields(world, at(20, 10))).containsExactly(2, 0, 1);
        assertThat(yields(world, at(21, 11))).containsExactly(2, 0, 1);
    }

    @Test
    void cityCenterYieldIgnoresTerrainAndGrowsWithCity() {
        relief[at(20, 20)] = HILLS;
        resource[at(20, 20)] = 1;
        World world = world(RULES, Edge.of(new TilePos(30, 20), new TilePos(31, 21)));
        int capital = CityRules.found(world, 0, at(20, 20), "Capital");
        int town = CityRules.found(world, 0, at(30, 20), "Town");
        int plain = CityRules.found(world, 0, at(30, 30), "Plain");

        // Столица на холмах с золотом: еда как у всех, щит ресурса сверху, торговля — ресурс важнее столичной.
        assertThat(yields(world, at(20, 20))).containsExactly(2, 2, 5);
        assertThat(yields(world, at(30, 20))).containsExactly(2, 1, 2);
        assertThat(yields(world, at(30, 30))).containsExactly(2, 1, 1);

        world.setCityPopulation(plain, 7);
        assertThat(yields(world, at(30, 30))).containsExactly(2, 2, 2);
        world.setCityPopulation(plain, 13);
        assertThat(yields(world, at(30, 30))).containsExactly(2, 3, 3);
        assertThat(world.isCapital(capital)).isTrue();
        assertThat(world.isCapital(town)).isFalse();
    }

    @Test
    void citizensWorkBestFreeTilesInsideOwnBorders() {
        resource[at(21, 21)] = 0;
        cover[at(19, 19)] = FOREST;
        resource[at(22, 22)] = 0;
        World world = world(RULES);
        int city = CityRules.found(world, 0, at(20, 20), "City");

        // Один житель — одна клетка: пшеница рядом. Пшеница в двух шагах вне территории.
        assertThat(world.tileWorker(at(21, 21))).isEqualTo(city);
        assertThat(world.tileWorker(at(22, 22))).isEqualTo(World.NONE);
        assertThat(CityRules.cityFood(world, city)).isEqualTo(2 + 4);
        assertThat(CityRules.cityShields(world, city)).isEqualTo(1);
        assertThat(CityRules.cityCommerce(world, city)).isEqualTo(4);
        assertThat(CityRules.cityFoodSurplus(world, city)).isEqualTo(4);

        world.setCityPopulation(city, 3);
        CityRules.assignWorkers(world, city);
        int worked = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            worked += world.tileWorker(tile) == city ? 1 : 0;
        }
        assertThat(worked).isEqualTo(3);
        // Лес (1 еда, 2 щита) проигрывает лугу (2 еды): еда важнее.
        assertThat(world.tileWorker(at(19, 19))).isEqualTo(World.NONE);
        assertThat(CityRules.cityFood(world, city)).isEqualTo(2 + 4 + 2 + 2);

        // Жителей больше, чем клеток в территории: лишним работать негде.
        world.setCityPopulation(city, 12);
        CityRules.assignWorkers(world, city);
        worked = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            worked += world.tileWorker(tile) == city ? 1 : 0;
        }
        assertThat(worked).isEqualTo(8);
    }

    @Test
    void neighbouringCitiesDoNotWorkTheSameTile() {
        World world = world(RULES);
        int first = CityRules.found(world, 0, at(20, 20), "First");
        int second = CityRules.found(world, 0, at(22, 22), "Second");
        world.setCityPopulation(first, 8);
        world.setCityPopulation(second, 8);
        CityRules.assignWorkers(world, first);
        CityRules.assignWorkers(world, second);

        // Клетка между городами в рабочей округе обоих, но обрабатывает её один.
        assertThat(world.tileWorker(at(21, 21))).isEqualTo(first);
        assertThat(world.cityAt(at(22, 22))).isEqualTo(second);
        assertThat(world.tileWorker(at(22, 22))).isEqualTo(World.NONE);
    }

    private static int[] yields(World world, int tile) {
        return new int[] {CityRules.food(world, tile), CityRules.shields(world, tile),
                CityRules.commerce(world, tile)};
    }
}
