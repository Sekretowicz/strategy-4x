package dev.game4x.core.mechanics;

import dev.game4x.core.ai.CitizenPlanner;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.BuildingDef.Kind;
import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MoodRulesTest {

    private static final byte COAST = 1;
    /** Равнина даёт 2 еды и щит, торговли не даёт: торговля города — только его центр. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("wine", "Wine", ResourceDef.Kind.LUXURY, 0, 0, 0, 0, Set.of()),
            new ResourceDef("furs", "Furs", ResourceDef.Kind.LUXURY, 0, 0, 0, 0, Set.of()),
            new ResourceDef("dyes", "Dyes", ResourceDef.Kind.LUXURY, 0, 0, 0, 0, Set.of()),
            new ResourceDef("wheat", "Wheat", ResourceDef.Kind.BONUS, 0, 0, 0, 0, Set.of()));
    private static final int WARRIOR = 0;
    private static final int WORKER = 1;
    private static final int CATAPULT = 2;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(UnitTags.TAG_BUILDABLE, WorkRules.TAG_COLONY), List.of(),
                    List.of()),
            new UnitDef("catapult", 40, 0, 0, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of(), List.of()));
    /**
     * Двое рождаются довольными, полиция успокаивает не больше двоих, развлекатель даёт одно лицо;
     * житель, отданный принудительному труду, — 20 щитов и 20 ходов обиды. Колония ставится за ход.
     */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50,
            List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.COLONY, 1, null)), 2, 1, 20, 10, 6)
            .withMood(new MoodParams(2, 2, 1, 6, 20, 20));

    private static final Set<String> PLAIN = Set.of(BuildingDef.TAG_BUILDABLE);
    private static final int TEMPLE = 0;
    private static final int ORACLE = 1;
    private static final int MARKET = 2;
    private static final int GARDENS = 3;
    private static final int BACH = 4;
    private static final int CIRCUS = 5;
    private static final List<BuildingDef> BUILDINGS = List.of(
            building("temple", Kind.IMPROVEMENT, PLAIN, List.of(), 1),
            building("oracle", Kind.WONDER, PLAIN,
                    List.of(new Modifier(Stat.CONTENT_OF, TagQuery.any("temple"), 100)), 0),
            building("marketplace", Kind.IMPROVEMENT, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_LUXURY_TRADE),
                    List.of(), 0),
            building("gardens", Kind.WONDER, PLAIN, List.of(new Modifier(Stat.CONTENT_EMPIRE, null, 0, 1)), 3),
            building("bach", Kind.WONDER, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_CONTINENTAL),
                    List.of(new Modifier(Stat.CONTENT_EMPIRE, null, 0, 2)), 2),
            building("circus", Kind.IMPROVEMENT, PLAIN, List.of(), 4));

    private static BuildingDef building(String id, Kind kind, Set<String> tags, List<Modifier> modifiers, int happy) {
        return new BuildingDef(id, id, kind, 10, 0, 0, null, null, null, 0, null, tags, modifiers, happy);
    }

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final byte[] resources = new byte[grid.tileCount()];

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid)).withResources(RESOURCES, resources);
        World world = new World(map, RULES, UNITS, List.of(), Arrays.asList(new CivDef[2]), BUILDINGS);
        // Вся торговля — в казну: развлечения появляются только там, где тест их заводит сам.
        ResearchRules.setScienceRate(world, 0, 0);
        // Наместник в настроение не вмешивается: правила проверяются как есть.
        world.players().setPlayerGovernor(0, 0);
        world.players().setPlayerGovernor(1, 0);
        return world;
    }

    private static void road(World world, int tile) {
        world.setTileImprovements(tile, Job.ROAD.addTo(world.tileImprovements(tile)));
    }

    /** Город из стольких жителей, все на клетках. */
    private int city(World world, int x, int y, int population) {
        int city = CityFounding.found(world, 0, at(x, y), "Town");
        world.cities().setPopulation(city, population);
        CityWorkers.assignWorkers(world, city);
        assertThat(CityWorkers.workingCitizens(world, city)).isEqualTo(population);
        return city;
    }

    private static void assertMood(World world, int city, int happy, int content, int unhappy, int entertainers) {
        long mood = MoodRules.mood(world, city);
        assertThat(new int[] {MoodRules.happy(mood), MoodRules.content(mood), MoodRules.unhappy(mood),
                MoodRules.entertainers(mood)}).containsExactly(happy, content, unhappy, entertainers);
    }

    public MoodRulesTest() {
        Arrays.fill(resources, WorldMap.NONE);
    }

    @Test
    void firstCitizensAreBornContentTheRestUnhappy() {
        World world = world();
        int city = city(world, 20, 20, 2);
        assertMood(world, city, 0, 2, 0, 0);
        assertThat(MoodRules.disorder(world, city)).isFalse();

        world.cities().setPopulation(city, 5);
        CityWorkers.assignWorkers(world, city);
        assertMood(world, city, 0, 2, 3, 0);
        assertThat(MoodRules.disorder(world, city)).isTrue();
    }

    @Test
    void rulesWithoutMoodKeepEveryoneContent() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        World world = new World(map, RULES.withMood(MoodParams.NONE), UNITS, 2);
        int city = city(world, 20, 20, 8);

        assertMood(world, city, 0, 8, 0, 0);
        assertThat(MoodRules.disorder(world, city)).isFalse();
        assertThat(CityYield.cityShields(world, city)).isPositive();
    }

    @Test
    void buildingsAndGarrisonMakeUnhappyContent() {
        World world = world();
        int city = city(world, 20, 20, 6);
        assertMood(world, city, 0, 2, 4, 0);

        world.addBuilding(city, TEMPLE);
        assertMood(world, city, 0, 3, 3, 0);
        // Оракул удваивает храмы владельца.
        world.addBuilding(city, ORACLE);
        assertThat(MoodRules.buildingFaces(world, city, TEMPLE)).isEqualTo(2);
        assertMood(world, city, 0, 4, 2, 0);

        // Рабочий не полиция; из трёх воинов считаются двое — предел правил.
        world.addUnit(WORKER, 0, world.cities().tile(city));
        assertThat(MoodRules.policeFaces(world, city)).isZero();
        for (int i = 0; i < 3; i++) {
            world.addUnit(WARRIOR, 0, world.cities().tile(city));
        }
        assertThat(MoodRules.policeFaces(world, city)).isEqualTo(2);
        assertMood(world, city, 0, 6, 0, 0);
        // Лишние довольные лица пропадают: счастливым от них никто не становится.
        world.addBuilding(city, CIRCUS);
        assertMood(world, city, 0, 6, 0, 0);
    }

    @Test
    void luxuriesReachCityByRoadAndMarketMultipliesThem() {
        resources[at(21, 21)] = 0;
        resources[at(19, 19)] = 1;
        // Тот же вид второй раз и бонусный ресурс лиц не дают.
        resources[at(21, 19)] = 1;
        resources[at(19, 21)] = 3;
        resources[at(30, 30)] = 2;
        World world = world();
        int city = city(world, 20, 20, 5);

        // Роскошь в границах без дороги на клетке до города не доходит.
        assertThat(TradeRules.luxuries(world, city)).isZero();
        assertMood(world, city, 0, 2, 3, 0);
        road(world, at(21, 21));
        road(world, at(19, 19));
        road(world, at(21, 19));
        road(world, at(19, 21));
        assertThat(TradeRules.luxuries(world, city)).isEqualTo(2);
        assertThat(TradeRules.has(world, city, 1)).isTrue();
        assertThat(TradeRules.has(world, city, 3)).isTrue();
        assertThat(TradeRules.has(world, city, 2)).isFalse();
        assertMood(world, city, 2, 0, 3, 0);
        assertThat(MoodRules.disorder(world, city)).isTrue();

        // У второго города свой вид роскоши; пока города не связаны дорогой, каждому — своё.
        int second = CityFounding.found(world, 0, at(30, 28), "Second");
        road(world, at(30, 30));
        assertThat(TradeRules.luxuries(world, second)).isEqualTo(1);
        assertThat(TradeRules.luxuries(world, city)).isEqualTo(2);
        for (int step = 2; step <= 9; step++) {
            road(world, at(20 + step, 20 + step));
        }
        assertThat(TradeRules.luxuries(world, second)).isEqualTo(3);
        assertThat(MoodRules.luxuryFaces(world, city)).isEqualTo(3);
        // С рынком три вида дают четыре лица: двое довольных счастливы, оставшиеся два лица
        // вполсилы делают довольным одного недовольного.
        world.addBuilding(city, MARKET);
        assertThat(MoodRules.luxuryFaces(world, city)).isEqualTo(4);
        assertMood(world, city, 2, 1, 2, 0);
        assertThat(MoodRules.disorder(world, city)).isFalse();
        // Дорогу перерезали — третий вид пропал.
        world.setTileImprovements(at(25, 25), 0);
        assertThat(TradeRules.luxuries(world, city)).isEqualTo(2);
    }

    @Test
    void roadThroughForeignLandDoesNotCarryTrade() {
        resources[at(30, 30)] = 2;
        World world = world();
        int city = city(world, 20, 20, 2);
        CityFounding.found(world, 0, at(30, 28), "Second");
        CityFounding.found(world, 1, at(25, 25), "Foreign");
        road(world, at(30, 30));
        for (int step = 1; step <= 9; step++) {
            road(world, at(20 + step, 20 + step));
        }

        assertThat(TradeRules.luxuries(world, city)).isZero();
    }

    @Test
    void colonyBringsResourceFromOutsideBordersUntilBordersOrEnemyReachIt() {
        resources[at(20, 26)] = 0;
        resources[at(21, 21)] = 3;
        World world = world();
        int city = city(world, 20, 20, 2);
        int worker = world.addUnit(WORKER, 0, at(21, 21));
        // Не на бонусном ресурсе и не в своих границах.
        assertThat(WorkRules.canWork(world, worker, Job.COLONY)).isEqualTo(WorkRules.Work.TERRAIN);
        world.setUnitTile(worker, at(20, 26));
        assertThat(WorkRules.start(world, worker, Job.COLONY)).isEqualTo(WorkRules.Work.OK);
        WorkRules.endTurn(world);

        // Рабочий ушёл в колонию.
        assertThat(world.units().exists(worker)).isFalse();
        assertThat(world.colonies().at(at(20, 26))).isNotEqualTo(World.NONE);
        assertThat(world.colonies().owner(world.colonies().at(at(20, 26)))).isZero();
        assertThat(MapSnapshot.of(world).players().colonyCount()).isEqualTo(1);
        // Без дороги от колонии до города ресурс не доходит.
        assertThat(TradeRules.luxuries(world, city)).isZero();
        road(world, at(20, 22));
        road(world, at(20, 24));
        assertThat(TradeRules.luxuries(world, city)).isEqualTo(1);

        // Вошёл чужой юнит — колонии нет.
        int enemy = world.addUnit(WARRIOR, 1, at(21, 27));
        world.units().setMoves(enemy, world.moveScale());
        assertThat(UnitMovement.move(world, enemy, at(20, 26))).isEqualTo(UnitMovement.Move.OK);
        assertThat(world.colonies().count()).isZero();
        assertThat(WorkRules.has(world, at(20, 26), Job.COLONY)).isFalse();
        assertThat(TradeRules.luxuries(world, city)).isZero();
    }

    @Test
    void colonyDisappearsWhenBordersCoverIt() {
        resources[at(20, 26)] = 0;
        World world = world();
        city(world, 20, 20, 2);
        world.colonies().add(at(20, 26), 0);
        world.setTileImprovements(at(20, 26), Job.COLONY.code());

        CityFounding.found(world, 0, at(20, 28), "Second");

        assertThat(world.colonies().count()).isZero();
        assertThat(WorkRules.has(world, at(20, 26), Job.COLONY)).isFalse();
    }

    /** Найдено прогоном без окна: границы накрыли клетку, пока шла работа, — колония в границах не встаёт. */
    @Test
    void colonyUnderWayStopsWhenBordersCoverIt() {
        resources[at(20, 26)] = 0;
        World world = world();
        city(world, 20, 20, 2);
        int worker = world.addUnit(WORKER, 0, at(20, 26));
        assertThat(WorkRules.start(world, worker, Job.COLONY)).isEqualTo(WorkRules.Work.OK);

        CityFounding.found(world, 1, at(20, 28), "Neighbour");
        WorkRules.endTurn(world);

        assertThat(world.colonies().count()).isZero();
        assertThat(WorkRules.has(world, at(20, 26), Job.COLONY)).isFalse();
        assertThat(world.units().exists(worker)).isTrue();
        assertThat(world.units().job(worker)).isZero();
    }

    @Test
    void hurryingCostsCitizensWhoAreRememberedForTwentyTurns() {
        World world = world();
        int city = city(world, 20, 20, 6);
        world.addBuilding(city, CIRCUS);
        assertThat(CityProduction.setProduction(world, city, CATAPULT)).isTrue();
        assertThat(CityHurry.hurryCitizens(world, city)).isEqualTo(2);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.OK);

        assertThat(CityHurry.hurry(world, city)).isEqualTo(CityHurry.Hurry.OK);

        assertThat(world.cities().population(city)).isEqualTo(4);
        assertThat(world.cities().shieldStock(city)).isEqualTo(40);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.NOT_NECESSARY);
        // Двоих отданных город помнит: оба рождённых довольными недовольны, и цирка едва хватает.
        assertThat(MoodRules.resentful(world, city)).isEqualTo(2);
        assertThat(MoodRules.causes(world, city)).isEqualTo(2 | 2 << 16);
        assertMood(world, city, 0, 4, 0, 0);
        world.removeBuilding(city, CIRCUS);
        assertMood(world, city, 0, 0, 4, 0);
        world.addBuilding(city, CIRCUS);

        int units = world.units().slots();
        CityProduction.endTurn(world, city);
        assertThat(world.units().slots()).isEqualTo(units + 1);
        // Через двадцать ходов забыт один, ещё через двадцать — второй.
        world.cities().setResentment(city, 21);
        assertThat(MoodRules.resentful(world, city)).isEqualTo(2);
        world.cities().setResentment(city, 20);
        assertThat(MoodRules.resentful(world, city)).isEqualTo(1);
        world.cities().setResentment(city, 1);
        CityProduction.endTurn(world, city);
        assertThat(MoodRules.resentful(world, city)).isZero();
    }

    @Test
    void hurryIsRefusedForWondersDisorderAndTooManyCitizens() {
        World world = world();
        int city = city(world, 20, 20, 2);
        CityProduction.setProduction(world, city, CATAPULT);
        // Два жителя из двух — больше половины города.
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.TOO_MANY);

        world.cities().setPopulation(city, 6);
        CityWorkers.assignWorkers(world, city);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.DISORDER);
        world.addBuilding(city, CIRCUS);
        BuildingRules.setConstruction(world, city, GARDENS);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.WONDER);
        assertThat(CityHurry.hurry(world, city)).isEqualTo(CityHurry.Hurry.WONDER);
        assertThat(world.cities().population(city)).isEqualTo(6);
    }

    @Test
    void governorKeepsOrderWhenToldTo() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        world.cities().setGovernor(city, CityGovernor.MOODS);
        world.cities().setPopulation(city, 6);

        // Расставляя жителей, наместник двоих оставляет развлекать: иначе беспорядки.
        CityWorkers.assignWorkers(world, city);
        assertMood(world, city, 2, 0, 2, 2);
        // Причина ушла — жители возвращаются на клетки.
        world.addBuilding(city, CIRCUS);
        assertThat(CityWorkers.keepOrder(world, city)).isTrue();
        assertMood(world, city, 0, 6, 0, 0);
        // Без поручения наместник не вмешивается.
        world.cities().setGovernor(city, 0);
        world.removeBuilding(city, CIRCUS);
        assertThat(CityWorkers.keepOrder(world, city)).isFalse();
        assertThat(MoodRules.disorder(world, city)).isTrue();
    }

    @Test
    void governorEmphasisChangesWhichTilesAreWorked() {
        // Берег даёт торговлю, равнина — еду и щит.
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (grid.x(tile) > 20) {
                ground[tile] = COAST;
            }
        }
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        int plain = CityYield.cityCommerce(world, city);

        world.cities().setGovernor(city, CityGovernor.COMMERCE);
        CityWorkers.assignWorkers(world, city);

        assertThat(CityYield.cityCommerce(world, city)).isGreaterThan(plain);
    }

    @Test
    void citizenTakenOffTileEntertains() {
        World world = world();
        int city = city(world, 20, 20, 5);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        for (int i = 0, taken = 0; i < count && taken < 2; i++) {
            if (world.tileWorker(area[i]) == city) {
                CityWorkers.toggleWorker(world, city, area[i]);
                taken++;
            }
        }

        assertThat(CityYield.cityLuxury(world, city)).isEqualTo(2);
        assertMood(world, city, 2, 0, 1, 2);
        assertThat(MoodRules.disorder(world, city)).isFalse();
    }

    @Test
    void entertainmentShareOfCommerceGivesHappyFaces() {
        World world = world();
        int city = city(world, 20, 20, 4);
        assertMood(world, city, 0, 2, 2, 0);

        // Столица даёт четыре торговли; половина на развлечения — два счастливых лица.
        ResearchRules.setLuxuryRate(world, 0, 50);
        assertThat(CityYield.cityLuxury(world, city)).isEqualTo(2);
        assertMood(world, city, 2, 0, 2, 0);
        assertThat(CityYield.cityTaxes(world, city)).isEqualTo(2);
    }

    @Test
    void cityInDisorderYieldsNothingAndStoresNoFood() {
        World world = world();
        int city = city(world, 20, 20, 5);
        assertThat(MoodRules.disorder(world, city)).isTrue();
        assertThat(CityYield.cityFoodSurplus(world, city)).isPositive();

        assertThat(CityYield.cityShields(world, city)).isZero();
        assertThat(CityYield.cityCommerce(world, city)).isZero();
        assertThat(CityYield.cityTaxes(world, city)).isZero();
        assertThat(CityYield.cityScience(world, city)).isZero();
        CityProduction.endTurn(world, city);
        assertThat(world.cities().foodStock(city)).isZero();
        assertThat(world.cities().shieldStock(city)).isZero();
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.cities().cityDisorder(city)).isTrue();
        assertThat(snapshot.cities().cityUnhappy(city)).isEqualTo(3);

        // Порядок вернулся — город снова работает.
        world.addBuilding(city, CIRCUS);
        assertThat(CityYield.cityShields(world, city)).isPositive();
        CityProduction.endTurn(world, city);
        assertThat(world.cities().foodStock(city)).isPositive();
        assertThat(world.cities().shieldStock(city)).isPositive();
    }

    @Test
    void wonderCalmsOtherCitiesOfOwnerAndContinentalOneOnlyItsContinent() {
        // Полоса воды делит карту на два материка.
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (grid.x(tile) >= 24 && grid.x(tile) <= 27) {
                ground[tile] = COAST;
            }
        }
        World world = world();
        int home = city(world, 10, 10, 6);
        int near = city(world, 16, 16, 6);
        int overseas = city(world, 34, 16, 6);
        assertThat(world.continentOf(world.cities().tile(home))).isEqualTo(world.continentOf(world.cities().tile(near)))
                .isNotEqualTo(world.continentOf(world.cities().tile(overseas)));

        world.addBuilding(home, GARDENS);
        assertThat(MoodRules.buildingFaces(world, home)).isEqualTo(3);
        assertThat(MoodRules.buildingFaces(world, near)).isEqualTo(1);
        assertThat(MoodRules.buildingFaces(world, overseas)).isEqualTo(1);

        world.addBuilding(home, BACH);
        assertThat(MoodRules.buildingFaces(world, home)).isEqualTo(5);
        assertThat(MoodRules.buildingFaces(world, near)).isEqualTo(3);
        assertThat(MoodRules.buildingFaces(world, overseas)).isEqualTo(1);

        // Чужому городу чудо не помогает.
        int foreign = CityFounding.found(world, 1, at(10, 30), "Foreign");
        assertThat(MoodRules.buildingFaces(world, foreign)).isZero();
    }

    @Test
    void cityCelebratesWhenHappyOutnumberContentAndNobodyIsUnhappy() {
        resources[at(21, 21)] = 0;
        resources[at(19, 19)] = 1;
        resources[at(21, 19)] = 2;
        World world = world();
        int city = city(world, 20, 20, 6);
        road(world, at(21, 21));
        road(world, at(19, 19));
        road(world, at(21, 19));
        world.addBuilding(city, CIRCUS);
        assertMood(world, city, 3, 3, 0, 0);
        assertThat(MoodRules.celebrating(world, city)).isFalse();

        world.addBuilding(city, MARKET);
        assertMood(world, city, 4, 2, 0, 0);
        assertThat(MoodRules.celebrating(world, city)).isTrue();
        // Маленький город не празднует.
        world.cities().setPopulation(city, 5);
        CityWorkers.assignWorkers(world, city);
        assertThat(MoodRules.celebrating(world, city)).isFalse();
    }

    @Test
    void aiTakesCitizensOffTilesUntilCityIsCalm() {
        World world = world();
        int city = city(world, 20, 20, 6);
        assertThat(MoodRules.disorder(world, city)).isTrue();

        CitizenPlanner.assign(world, city);

        assertThat(MoodRules.disorder(world, city)).isFalse();
        // Двое снятых: четверо на клетках — двое довольны, двое недовольны, и два счастливых лица.
        assertMood(world, city, 2, 0, 2, 2);
        // Храм и гарнизон возвращают жителей на клетки.
        world.addBuilding(city, CIRCUS);
        CitizenPlanner.assign(world, city);
        assertMood(world, city, 0, 6, 0, 0);
    }
}
