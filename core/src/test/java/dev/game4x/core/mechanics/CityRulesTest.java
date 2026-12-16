package dev.game4x.core.mechanics;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.mechanics.CityFounding.FoundCity;
import dev.game4x.core.util.Bits;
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

    /**
     * Имя, которое на карте уже носит другой город, получает «New »: списки цивилизаций пересекаются (Lugdunum у
     * римлян и кельтов), одну цивилизацию могут взять двое.
     */
    @Test
    void takenCityNameGetsNewInFront() {
        CivDef rome = new CivDef("rome", "Rome", "Roman", "Caesar", Set.of(), List.of("Roma", "Lugdunum"), List.of());
        CivDef celts = new CivDef("celts", "Celts", "Celtic", "Brennus", Set.of(), List.of("Lugdunum", "Alesia"),
                List.of());
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, cover, new byte[grid.tileCount()],
                Rivers.of(grid, List.of())).withResources(RESOURCES, resource);
        World world = new World(map, RULES, List.of(), List.of(), List.of(rome, celts, rome));

        assertThat(CityFounding.found(world, 1, at(10, 10), null)).isNotEqualTo(World.NONE);
        assertThat(CityFounding.found(world, 0, at(20, 10), null)).isNotEqualTo(World.NONE);
        assertThat(CityFounding.nextCityName(world, 0)).isEqualTo("New Lugdunum");
        assertThat(CityFounding.found(world, 0, at(30, 10), null)).isNotEqualTo(World.NONE);
        assertThat(world.cities().name(2)).isEqualTo("New Lugdunum");
        // Третий игрок той же цивилизации: «Roma» уже есть.
        assertThat(CityFounding.found(world, 2, at(20, 30), null)).isNotEqualTo(World.NONE);
        assertThat(world.cities().name(3)).isEqualTo("New Roma");
        assertThat(CityFounding.nextCityName(world, 2)).isEqualTo("New New Lugdunum");
    }

    @Test
    void cityNeedsDryLandThatAllowsCitiesAwayFromOtherCities() {
        ground[at(10, 10)] = COAST;
        relief[at(14, 10)] = MOUNTAINS;
        relief[at(18, 10)] = HILLS;
        cover[at(18, 10)] = FOREST;
        World world = world(RULES);

        assertThat(CityFounding.canFound(world, 0, at(10, 10))).isEqualTo(FoundCity.WATER);
        assertThat(CityFounding.canFound(world, 0, at(14, 10))).isEqualTo(FoundCity.TERRAIN);
        assertThat(CityFounding.canFound(world, 0, at(18, 10))).isEqualTo(FoundCity.OK);
        assertThat(CityFounding.canFound(world, 5, at(18, 10))).isEqualTo(FoundCity.UNKNOWN_PLAYER);

        int city = CityFounding.found(world, 0, at(20, 20), "First");
        assertThat(city).isZero();
        assertThat(CityFounding.canFound(world, 0, at(20, 20))).isEqualTo(FoundCity.OCCUPIED);
        // Вплотную нельзя ни через сторону, ни через угол; через клетку — можно.
        assertThat(CityFounding.canFound(world, 0, at(21, 21))).isEqualTo(FoundCity.TOO_CLOSE);
        assertThat(CityFounding.canFound(world, 1, at(20, 18))).isEqualTo(FoundCity.TOO_CLOSE);
        assertThat(CityFounding.canFound(world, 0, at(22, 22))).isEqualTo(FoundCity.OK);
        assertThat(CityFounding.canFound(world, 1, at(22, 22))).isEqualTo(FoundCity.OK);
        // Отказ ничего не меняет.
        assertThat(CityFounding.found(world, 0, at(21, 21), "Second")).isEqualTo(World.NONE);
        assertThat(world.cities().count()).isEqualTo(1);
    }

    @Test
    void markedTooCloseTilesGiveTheSameVerdictAsCheckingEveryCity() {
        ground[at(10, 10)] = COAST;
        relief[at(14, 10)] = MOUNTAINS;
        World world = world(RULES);
        int version = world.cityVersion();
        CityFounding.found(world, 0, at(20, 20), "First");
        CityFounding.found(world, 1, at(1, 1), "Edge");
        assertThat(world.cityVersion()).isNotEqualTo(version);
        long[] tooClose = Bits.create(world.map().grid().tileCount());
        CityFounding.markTooClose(world, tooClose);

        for (int player = 0; player < world.playerCount(); player++) {
            for (int tile = 0; tile < world.map().grid().tileCount(); tile++) {
                assertThat(CityFounding.canFound(world, player, tile, tooClose))
                        .isEqualTo(CityFounding.canFound(world, player, tile));
            }
        }
    }

    @Test
    void foreignTerritoryIsClosedForSettling() {
        // Территория шире запрета на соседство: клетка в двух шагах уже чужая.
        World world = world(new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 2, 20, 40, 60, 2));
        CityFounding.found(world, 0, at(20, 20), "First");

        assertThat(CityFounding.canFound(world, 1, at(22, 22))).isEqualTo(FoundCity.FOREIGN_TERRITORY);
        assertThat(CityFounding.canFound(world, 0, at(22, 22))).isEqualTo(FoundCity.OK);
        assertThat(CityFounding.canFound(world, 1, at(26, 26))).isEqualTo(FoundCity.OK);
    }

    @Test
    void firstCityIsCapitalAndClaimsLandAround() {
        World world = world(RULES);
        int first = CityFounding.found(world, 0, at(20, 20), "First");
        int second = CityFounding.found(world, 0, at(24, 20), "Second");
        int rival = CityFounding.found(world, 1, at(22, 22), "Rival");

        assertThat(world.cities().isCapital(first)).isTrue();
        assertThat(world.cities().isCapital(second)).isFalse();
        assertThat(world.cities().isCapital(rival)).isTrue();
        assertThat(world.cities().name(second)).isEqualTo("Second");
        assertThat(world.cities().population(first)).isEqualTo(1);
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

    /** Найдено прогоном без окна: город работал клетку в границах соседа, соседа снесли — клетка ничья. */
    @Test
    void razedCityFreesTilesThatOtherCitiesWorkedInItsBorders() {
        World world = world(RULES);
        int first = CityFounding.found(world, 0, at(20, 20), "First");
        int second = CityFounding.found(world, 0, at(24, 20), "Second");
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (world.tileWorker(tile) == second) {
                world.setTileWorker(tile, World.NONE);
            }
        }
        world.setTileWorker(at(21, 19), second);
        assertThat(world.tileBorderCity(at(21, 19))).isEqualTo(first);

        CityTransfer.raze(world, first);
        second = world.cityAt(at(24, 20));

        assertThat(world.tileOwner(at(21, 19))).isEqualTo(World.NONE);
        assertThat(world.tileWorker(at(21, 19))).isEqualTo(World.NONE);
        // Житель не остался без дела: нашёл клетку в своих границах.
        assertThat(CityWorkers.workingCitizens(world, second)).isEqualTo(1);
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (world.tileWorker(tile) == second) {
                assertThat(world.tileOwner(tile)).isZero();
            }
        }
    }

    /** Правила Civ3 с культурой: границы растут на 10, 100, 1000, не больше трёх раз. */
    private static final GameRules CULTURE_RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50, List.of(), 2, 3, 20, 10, 3);

    private int owned(World world, int city) {
        int count = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            count += world.tileBorderCity(tile) == city ? 1 : 0;
        }
        return count;
    }

    @Test
    void borderLevelIsDecimalLogarithmOfCulture() {
        assertThat(CityBorders.borderLevel(CULTURE_RULES, 0)).isZero();
        assertThat(CityBorders.borderLevel(CULTURE_RULES, 9)).isZero();
        assertThat(CityBorders.borderLevel(CULTURE_RULES, 10)).isEqualTo(1);
        assertThat(CityBorders.borderLevel(CULTURE_RULES, 99)).isEqualTo(1);
        assertThat(CityBorders.borderLevel(CULTURE_RULES, 100)).isEqualTo(2);
        assertThat(CityBorders.borderLevel(CULTURE_RULES, 1000)).isEqualTo(3);
        // Выше наибольшего уровня границы не растут; без основания порогов культура их не двигает.
        assertThat(CityBorders.borderLevel(CULTURE_RULES, Integer.MAX_VALUE)).isEqualTo(3);
        assertThat(CityBorders.borderLevel(RULES, 1000)).isZero();
    }

    @Test
    void bordersHaveTheShapesOfCiv3() {
        World world = world(CULTURE_RULES);
        int[] area = new int[81];

        assertThat(CityBorders.borderArea(world, at(20, 20), 0, area)).isEqualTo(1);
        assertThat(CityBorders.borderArea(world, at(20, 20), 1, area)).isEqualTo(9);
        assertThat(CityBorders.borderArea(world, at(20, 20), 3, area)).isEqualTo(37);
        assertThat(CityBorders.borderArea(world, at(20, 20), 4, area)).isEqualTo(61);
        // Радиус 2 — та же 21 клетка, что и рабочая округа.
        int count = CityBorders.borderArea(world, at(20, 20), 2, area);
        int[] work = new int[CityWorkers.MAX_WORK_AREA];
        int workCount = CityWorkers.workArea(world, at(20, 20), work);
        assertThat(Arrays.stream(area, 0, count).sorted().toArray())
                .isEqualTo(Arrays.stream(work, 0, workCount).sorted().toArray());
        // У края карты округа обрезается.
        assertThat(CityBorders.borderArea(world, at(0, 0), 1, area)).isEqualTo(4);
    }

    @Test
    void cultureWidensBordersAtPowersOfTen() {
        World world = world(CULTURE_RULES);
        int city = CityFounding.found(world, 0, at(20, 20), "First");
        assertThat(owned(world, city)).isEqualTo(9);
        assertThat(CityBorders.nextBorderCulture(world, city)).isEqualTo(10);

        CityBorders.setCulture(world, city, 9);
        assertThat(owned(world, city)).isEqualTo(9);
        CityBorders.setCulture(world, city, 10);
        assertThat(owned(world, city)).isEqualTo(21);
        // Два шага через стороны — в границах, два шага через углы — нет.
        assertThat(world.tileOwner(at(22, 22))).isZero();
        assertThat(world.tileOwner(at(24, 20))).isEqualTo(World.NONE);
        assertThat(CityBorders.nextBorderCulture(world, city)).isEqualTo(100);

        // Сразу через два порога; с потерей культуры границы остаются.
        CityBorders.setCulture(world, city, 1000);
        assertThat(owned(world, city)).isEqualTo(61);
        assertThat(CityBorders.nextBorderCulture(world, city)).isZero();
        CityBorders.setCulture(world, city, 0);
        assertThat(owned(world, city)).isEqualTo(61);
    }

    @Test
    void wideningBordersTakeOnlyUnclaimedLandAndPutIdleCitizensToWork() {
        World world = world(CULTURE_RULES);
        int first = CityFounding.place(world, 0, at(20, 20), 12, "First", true);
        int rival = CityFounding.found(world, 1, at(26, 20), "Rival");
        // Восемь клеток вокруг города — восемь работников из двенадцати жителей.
        assertThat(CityWorkers.workingCitizens(world, first)).isEqualTo(8);

        CityBorders.setCulture(world, first, 100);

        // Клетки соперника остались за ним, его город — тоже.
        assertThat(world.tileBorderCity(at(24, 20))).isEqualTo(rival);
        assertThat(world.tileBorderCity(at(26, 20))).isEqualTo(rival);
        assertThat(owned(world, rival)).isEqualTo(9);
        assertThat(world.tileBorderCity(at(16, 20))).isEqualTo(first);
        assertThat(CityWorkers.workingCitizens(world, first)).isEqualTo(12);
    }

    @Test
    void workAreaIsFatCrossOfTwentyOneTiles() {
        World world = world(RULES);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, at(20, 20), area);

        assertThat(count).isEqualTo(21);
        List<Integer> tiles = Arrays.stream(area, 0, count).boxed().toList();
        assertThat(tiles).doesNotHaveDuplicates().contains(at(20, 20), at(22, 22), at(22, 20), at(23, 21));
        assertThat(tiles).allMatch(tile -> grid.distance(tile, at(20, 20)) <= 2);
        // Четыре дальних угла квадрата 5×5 — два шага строго вверх, вниз, влево или вправо.
        assertThat(tiles).doesNotContain(at(20, 16), at(20, 24), at(16, 20));
        // У края карты округа меньше.
        assertThat(CityWorkers.workArea(world, at(0, 0), area)).isLessThan(21);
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
        int capital = CityFounding.found(world, 0, at(20, 20), "Capital");
        int town = CityFounding.found(world, 0, at(30, 20), "Town");
        int plain = CityFounding.found(world, 0, at(30, 30), "Plain");

        // Столица на холмах с золотом: еда как у всех, щит ресурса сверху, торговля — ресурс важнее столичной.
        assertThat(yields(world, at(20, 20))).containsExactly(2, 2, 5);
        assertThat(yields(world, at(30, 20))).containsExactly(2, 1, 2);
        assertThat(yields(world, at(30, 30))).containsExactly(2, 1, 1);

        world.cities().setPopulation(plain, 7);
        assertThat(yields(world, at(30, 30))).containsExactly(2, 2, 2);
        world.cities().setPopulation(plain, 13);
        assertThat(yields(world, at(30, 30))).containsExactly(2, 3, 3);
        assertThat(world.cities().isCapital(capital)).isTrue();
        assertThat(world.cities().isCapital(town)).isFalse();
    }

    @Test
    void citizensWorkBestFreeTilesInsideOwnBorders() {
        resource[at(21, 21)] = 0;
        cover[at(19, 19)] = FOREST;
        resource[at(22, 22)] = 0;
        World world = world(RULES);
        int city = CityFounding.found(world, 0, at(20, 20), "City");

        // Один житель — одна клетка: пшеница рядом. Пшеница в двух шагах вне территории.
        assertThat(world.tileWorker(at(21, 21))).isEqualTo(city);
        assertThat(world.tileWorker(at(22, 22))).isEqualTo(World.NONE);
        assertThat(CityYield.cityFood(world, city)).isEqualTo(2 + 4);
        assertThat(CityYield.cityShields(world, city)).isEqualTo(1);
        assertThat(CityYield.cityCommerce(world, city)).isEqualTo(4);
        assertThat(CityYield.cityFoodSurplus(world, city)).isEqualTo(4);

        world.cities().setPopulation(city, 3);
        CityWorkers.assignWorkers(world, city);
        int worked = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            worked += world.tileWorker(tile) == city ? 1 : 0;
        }
        assertThat(worked).isEqualTo(3);
        // Лес (1 еда, 2 щита) проигрывает лугу (2 еды): еда важнее.
        assertThat(world.tileWorker(at(19, 19))).isEqualTo(World.NONE);
        assertThat(CityYield.cityFood(world, city)).isEqualTo(2 + 4 + 2 + 2);

        // Жителей больше, чем клеток в территории: лишним работать негде.
        world.cities().setPopulation(city, 12);
        CityWorkers.assignWorkers(world, city);
        worked = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            worked += world.tileWorker(tile) == city ? 1 : 0;
        }
        assertThat(worked).isEqualTo(8);
    }

    @Test
    void neighbouringCitiesDoNotWorkTheSameTile() {
        World world = world(RULES);
        int first = CityFounding.found(world, 0, at(20, 20), "First");
        int second = CityFounding.found(world, 0, at(22, 22), "Second");
        world.cities().setPopulation(first, 8);
        world.cities().setPopulation(second, 8);
        CityWorkers.assignWorkers(world, first);
        CityWorkers.assignWorkers(world, second);

        // Клетка между городами в рабочей округе обоих, но обрабатывает её один.
        assertThat(world.tileWorker(at(21, 21))).isEqualTo(first);
        assertThat(world.cityAt(at(22, 22))).isEqualTo(second);
        assertThat(world.tileWorker(at(22, 22))).isEqualTo(World.NONE);
    }

    private static int[] yields(World world, int tile) {
        return new int[] {CityYield.food(world, tile), CityYield.shields(world, tile),
                CityYield.commerce(world, tile)};
    }
}
