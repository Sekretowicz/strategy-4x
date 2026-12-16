package dev.game4x.core.mechanics;

import dev.game4x.core.ai.AiPlayer;
import dev.game4x.core.ai.Reach;
import dev.game4x.core.ai.WorkerPlanner;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Формы правления, ускорение за золото, гавани и аэропорты в торговой сети, колонии и ускорение у ИИ. */
class GovernmentAndTradeTest {

    private static final byte COAST = 1;
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of(), 0, 0, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("sea", TerrainAxis.GROUND, "Sea", 1, false, 1, 0, 2, 0,
                    Set.of(TerrainDef.TAG_WATER, TerrainDef.TAG_SEA)),
            new TerrainDef("ocean", TerrainAxis.GROUND, "Ocean", 1, false, 1, 0, 0, 0,
                    Set.of(TerrainDef.TAG_WATER, TerrainDef.TAG_OCEAN)));
    private static final byte SEA = 2;
    private static final byte OCEAN = 3;
    private static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("wine", "Wine", ResourceDef.Kind.LUXURY, 0, 0, 0, 0, Set.of()),
            new ResourceDef("furs", "Furs", ResourceDef.Kind.LUXURY, 0, 0, 0, 0, Set.of()));
    private static final int WARRIOR = 0;
    private static final int WORKER = 1;
    private static final int CATAPULT = 2;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(WorkRules.TAG_ROAD, WorkRules.TAG_COLONY), List.of(),
                    List.of()),
            new UnitDef("catapult", 40, 0, 0, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()));
    private static final int REPUBLIC_TECH = 0;
    private static final int ASTRONOMY = 1;
    private static final int NAVIGATION = 2;
    private static final List<TechDef> TECHS = List.of(
            new TechDef("the_republic", "The Republic", 1, 0, List.of(), false),
            new TechDef("astronomy", "Astronomy", 1, 0, List.of(), false, Set.of(TechDef.TAG_SEA_TRADE)),
            new TechDef("navigation", "Navigation", 1, 0, List.of(), false, Set.of(TechDef.TAG_OCEAN_TRADE)));
    private static final int ANARCHY = 0;
    private static final int DESPOTISM = 1;
    private static final int REPUBLIC = 2;
    private static final List<GovernmentDef> GOVERNMENTS = List.of(
            new GovernmentDef("anarchy", "Anarchy", null, GovernmentDef.Hurry.NONE, 0, false, true),
            new GovernmentDef("despotism", "Despotism", null, GovernmentDef.Hurry.LABOR, 2, true, false),
            new GovernmentDef("republic", "Republic", "the_republic", GovernmentDef.Hurry.GOLD, 0, false, false));
    /** Анархия длится три хода; недостающий щит стоит два золотых. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50,
            List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.COLONY, 1, null)), 2, 1, 20, 10, 6)
            .withMood(new MoodParams(2, 2, 1, 6, 20, 20, 2)).withGovernments(GOVERNMENTS, 3);

    private static final Set<String> PLAIN = Set.of(BuildingDef.TAG_BUILDABLE);
    private static final int HARBOR = 0;
    private static final int AIRPORT = 1;
    private static final int CIRCUS = 2;
    private static final List<BuildingDef> BUILDINGS = List.of(
            building("harbor", Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_WATER_TRADE), 0),
            building("airport", Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_AIR_TRADE), 0),
            building("circus", PLAIN, 4));

    private static BuildingDef building(String id, Set<String> tags, int happy) {
        return new BuildingDef(id, id, BuildingDef.Kind.IMPROVEMENT, 10, 0, 0, null, null, null, 0, null, tags,
                List.of(), happy);
    }

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final byte[] resources = new byte[grid.tileCount()];
    private final Pathfinder pathfinder = new Pathfinder(grid);
    private final Pathfinder.Scratch scratch = pathfinder.newScratch();
    private final Reach reach = new Reach(grid);

    GovernmentAndTradeTest() {
        Arrays.fill(resources, WorldMap.NONE);
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(CivDef... civs) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid)).withResources(RESOURCES, resources);
        World world = new World(map, RULES, UNITS, TECHS,
                civs.length == 0 ? Arrays.asList(new CivDef[2]) : Arrays.asList(civs), BUILDINGS);
        ResearchRules.setScienceRate(world, 0, 0);
        return world;
    }

    private static void road(World world, int tile) {
        world.setTileImprovements(tile, Job.ROAD.addTo(world.tileImprovements(tile)));
    }

    /** Полоса воды делит карту на два материка. */
    private void sea() {
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (grid.x(tile) >= 24 && grid.x(tile) <= 27) {
                ground[tile] = COAST;
            }
        }
    }

    @Test
    void networkCountsSourcesOfResource() {
        sea();
        resources[at(21, 21)] = 0;
        resources[at(23, 21)] = 0;
        World world = world();
        int home = CityFounding.found(world, 0, at(22, 20), "Home");
        int overseas = CityFounding.found(world, 0, at(29, 21), "Overseas");
        assertThat(TradeRules.sources(world, home, 0)).isZero();

        // Источник считается, когда до него дошла дорога; вид роскоши при этом один.
        road(world, at(21, 21));
        assertThat(TradeRules.sources(world, home, 0)).isEqualTo(1);
        road(world, at(23, 21));
        assertThat(TradeRules.sources(world, home, 0)).isEqualTo(2);
        assertThat(TradeRules.luxuries(world, home)).isEqualTo(1);
        assertThat(TradeRules.sources(world, overseas, 0)).isZero();

        // Город, связанный морем, видит те же источники.
        world.addBuilding(home, HARBOR);
        world.addBuilding(overseas, HARBOR);
        assertThat(TradeRules.sources(world, overseas, 0)).isEqualTo(2);
        assertThat(MapSnapshot.of(world).cities().cityResourceCount(overseas, 0)).isEqualTo(2);
    }

    @Test
    void harborsLinkCitiesOnTheSameSeaAndAirportsLinkAnyCities() {
        sea();
        resources[at(21, 21)] = 0;
        World world = world();
        int home = CityFounding.found(world, 0, at(22, 20), "Home");
        int overseas = CityFounding.found(world, 0, at(29, 21), "Overseas");
        int inland = CityFounding.found(world, 0, at(36, 20), "Inland");
        road(world, at(21, 21));
        assertThat(TradeRules.luxuries(world, home)).isEqualTo(1);
        assertThat(TradeRules.luxuries(world, overseas)).isZero();

        // Гавань нужна на обоих берегах.
        world.addBuilding(home, HARBOR);
        assertThat(TradeRules.luxuries(world, overseas)).isZero();
        world.addBuilding(overseas, HARBOR);
        assertThat(TradeRules.luxuries(world, overseas)).isEqualTo(1);
        // Городу вдали от моря гавань не поможет, аэропорт — да.
        world.addBuilding(inland, HARBOR);
        assertThat(TradeRules.luxuries(world, inland)).isZero();
        world.addBuilding(inland, AIRPORT);
        world.addBuilding(home, AIRPORT);
        assertThat(TradeRules.luxuries(world, inland)).isEqualTo(1);
        world.removeBuilding(home, HARBOR);
        assertThat(TradeRules.luxuries(world, overseas)).isZero();
    }

    /** Середина полосы воды — глубокая: от берега до берега по одному побережью не проплыть. */
    private void deep(byte water) {
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (grid.x(tile) == 25 || grid.x(tile) == 26) {
                ground[tile] = water;
            }
        }
    }

    @Test
    void seaAndOceanCarryTradeOnlyWithTheirTechs() {
        sea();
        deep(SEA);
        resources[at(21, 21)] = 0;
        World world = world();
        int home = CityFounding.found(world, 0, at(22, 20), "Home");
        int along = CityFounding.found(world, 0, at(22, 30), "Along");
        int overseas = CityFounding.found(world, 0, at(29, 21), "Overseas");
        road(world, at(21, 21));
        world.addBuilding(home, HARBOR);
        world.addBuilding(along, HARBOR);
        world.addBuilding(overseas, HARBOR);

        // Вдоль своего берега гавани связаны сразу, через море — нет.
        assertThat(TradeRules.luxuries(world, along)).isEqualTo(1);
        assertThat(TradeRules.luxuries(world, overseas)).isZero();
        // Чужая наука моря не открывает.
        world.players().learn(1, ASTRONOMY);
        assertThat(TradeRules.luxuries(world, overseas)).isZero();
        world.players().learn(0, ASTRONOMY);
        assertThat(TradeRules.luxuries(world, overseas)).isEqualTo(1);
    }

    @Test
    void oceanTechOpensSeaToo() {
        sea();
        deep(SEA);
        resources[at(21, 21)] = 0;
        World world = world();
        int home = CityFounding.found(world, 0, at(22, 20), "Home");
        int overseas = CityFounding.found(world, 0, at(29, 21), "Overseas");
        road(world, at(21, 21));
        world.addBuilding(home, HARBOR);
        world.addBuilding(overseas, HARBOR);

        world.players().learn(0, NAVIGATION);

        assertThat(TradeRules.luxuries(world, overseas)).isEqualTo(1);
    }

    @Test
    void oceanNeedsItsOwnTech() {
        sea();
        deep(OCEAN);
        resources[at(21, 21)] = 0;
        World world = world();
        int home = CityFounding.found(world, 0, at(22, 20), "Home");
        int overseas = CityFounding.found(world, 0, at(29, 21), "Overseas");
        road(world, at(21, 21));
        world.addBuilding(home, HARBOR);
        world.addBuilding(overseas, HARBOR);

        world.players().learn(0, ASTRONOMY);
        assertThat(TradeRules.luxuries(world, overseas)).isZero();
        world.players().learn(0, NAVIGATION);
        assertThat(TradeRules.luxuries(world, overseas)).isEqualTo(1);
        // Без гавани на своём берегу сеть на воду не выходит.
        world.removeBuilding(home, HARBOR);
        assertThat(TradeRules.luxuries(world, overseas)).isZero();
    }

    @Test
    void revolutionGoesThroughAnarchyToChosenGovernment() {
        World world = world();
        assertThat(GovernmentRules.of(world, 0).id()).isEqualTo("despotism");
        // Других форм игрок не знает.
        assertThat(GovernmentRules.canRevolt(world, 0)).isEqualTo(GovernmentRules.Revolt.NOTHING_TO_ADOPT);
        assertThat(GovernmentRules.adopt(world, 0, REPUBLIC)).isFalse();

        world.players().learn(0, REPUBLIC_TECH);
        // Без революции форму не сменить.
        assertThat(GovernmentRules.adopt(world, 0, REPUBLIC)).isFalse();
        assertThat(GovernmentRules.revolt(world, 0)).isEqualTo(GovernmentRules.Revolt.OK);
        assertThat(GovernmentRules.inAnarchy(world, 0)).isTrue();
        assertThat(GovernmentRules.canRevolt(world, 0)).isEqualTo(GovernmentRules.Revolt.ALREADY);
        assertThat(world.players().playerAnarchy(0)).isEqualTo(3);
        assertThat(GovernmentRules.adopt(world, 0, REPUBLIC)).isFalse();
        for (int turn = 0; turn < 3; turn++) {
            assertThat(GovernmentRules.awaitsChoice(world, 0)).isFalse();
            GovernmentRules.endTurn(world, 0);
        }
        assertThat(GovernmentRules.awaitsChoice(world, 0)).isTrue();
        assertThat(MapSnapshot.of(world).players().playerGovernment(0)).isEqualTo(ANARCHY);
        // Анархию не выбирают; выбранная форма принята сразу.
        assertThat(GovernmentRules.adopt(world, 0, ANARCHY)).isFalse();
        assertThat(GovernmentRules.adopt(world, 0, REPUBLIC)).isTrue();
        assertThat(GovernmentRules.of(world, 0).id()).isEqualTo("republic");
        assertThat(world.players().playerGovernment(1)).isEqualTo(DESPOTISM);
    }

    @Test
    void religiousCivGetsOverAnarchyInTwoTurns() {
        CivDef pious = new CivDef("pious", "Pious", "Pious", "Nobody", Set.of(CivDef.RELIGIOUS), List.of(), List.of());
        World world = world(pious, null);
        world.players().learn(0, REPUBLIC_TECH);

        GovernmentRules.revolt(world, 0);

        assertThat(world.players().playerAnarchy(0)).isEqualTo(2);
    }

    @Test
    void governmentDecidesHowProductionIsHurriedAndHowManyPolice() {
        World world = world();
        world.players().setPlayerGovernor(0, 0);
        world.players().learn(0, REPUBLIC_TECH);
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        world.cities().setPopulation(city, 6);
        CityWorkers.assignWorkers(world, city);
        world.addBuilding(city, CIRCUS);
        CityProduction.setProduction(world, city, CATAPULT);
        for (int i = 0; i < 3; i++) {
            world.addUnit(WARRIOR, 0, world.cities().tile(city));
        }
        // Деспотия: двое полицейских, платят жителями.
        assertThat(MoodRules.policeFaces(world, city)).isEqualTo(2);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.OK);
        assertThat(CityHurry.hurryCitizens(world, city)).isEqualTo(2);

        // Анархия: ни ускорения, ни полиции.
        GovernmentRules.revolt(world, 0);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.UNAVAILABLE);
        assertThat(MoodRules.policeFaces(world, city)).isZero();
        world.players().setPlayerAnarchy(0, 0);
        GovernmentRules.adopt(world, 0, REPUBLIC);

        // Республика: платят золотом — два за щит, с пустым ящиком вдвое больше.
        assertThat(MoodRules.policeFaces(world, city)).isZero();
        assertThat(CityHurry.hurryGold(world, city)).isEqualTo(160);
        world.cities().setShieldStock(city, 10);
        assertThat(CityHurry.hurryGold(world, city)).isEqualTo(60);
        world.players().setPlayerGold(0, 59);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.NO_GOLD);
        assertThat(CityHurry.hurry(world, city)).isEqualTo(CityHurry.Hurry.NO_GOLD);
        world.players().setPlayerGold(0, 100);
        assertThat(CityHurry.hurry(world, city)).isEqualTo(CityHurry.Hurry.OK);
        assertThat(world.players().playerGold(0)).isEqualTo(40);
        assertThat(world.cities().shieldStock(city)).isEqualTo(40);
        // Жителей это не стоило, и обижаться некому.
        assertThat(world.cities().population(city)).isEqualTo(6);
        assertThat(MoodRules.resentful(world, city)).isZero();
    }

    @Test
    void aiSendsNoWorkerToColonyWhileCitiesAreFew() {
        resources[at(20, 26)] = 1;
        // Один город из восьми оптимальных — меньше четверти: колонию не ставим; из двух — уже можно.
        for (int optimal : new int[] {8, 2}) {
            World world = new World(world().map(), RULES.withOptimalCities(optimal), UNITS, TECHS,
                    Arrays.asList(new CivDef[2]), BUILDINGS);
            int city = CityFounding.found(world, 0, at(20, 20), "Town");
            int worker = world.addUnit(WORKER, 0, world.cities().tile(city));
            world.units().setMoves(worker, world.moveScale());

            WorkerPlanner.Task task = new WorkerPlanner(world, 0, pathfinder, scratch).choose(worker, reach);

            assertThat(task != null && task.job() == Job.COLONY).isEqualTo(optimal == 2);
        }
    }

    @Test
    void aiWorkerRoadsLuxuryInBordersAndColonizesOneOutside() {
        resources[at(21, 21)] = 0;
        resources[at(20, 26)] = 1;
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        int worker = world.addUnit(WORKER, 0, world.cities().tile(city));
        world.units().setMoves(worker, world.moveScale());

        // Колония на мехах вне границ ценнее дороги к вину, но обе работы в списке.
        WorkerPlanner planner = new WorkerPlanner(world, 0, pathfinder, scratch);
        assertThat(planner.value(at(21, 21), Job.ROAD)).isPositive();
        WorkerPlanner.Task colony = planner.choose(worker, reach);
        assertThat(colony.tile()).isEqualTo(at(20, 26));
        assertThat(colony.job()).isEqualTo(Job.COLONY);

        // Колония стоит — теперь нужна дорога от неё к городу и дорога к вину.
        world.colonies().add(at(20, 26), 0);
        world.setTileImprovements(at(20, 26), Job.COLONY.code());
        planner = new WorkerPlanner(world, 0, pathfinder, scratch);
        WorkerPlanner.Task task = planner.choose(worker, reach);
        assertThat(task.job()).isEqualTo(Job.ROAD);
        assertThat(planner.value(at(20, 24), Job.ROAD)).isPositive();
        assertThat(planner.value(at(20, 26), Job.COLONY)).isPositive();
        // Меха дошли — второй колонии на мехах ИИ не ставит.
        road(world, at(20, 22));
        road(world, at(20, 24));
        road(world, at(21, 21));
        assertThat(TradeRules.luxuries(world, city)).isEqualTo(2);
        resources[at(20, 14)] = 1;
        World again = world();
        CityFounding.found(again, 0, at(20, 20), "Town");
        again.colonies().add(at(20, 26), 0);
        again.setTileImprovements(at(20, 26), Job.COLONY.code());
        road(again, at(20, 22));
        road(again, at(20, 24));
        int idle = again.addUnit(WORKER, 0, at(20, 20));
        again.units().setMoves(idle, again.moveScale());
        WorkerPlanner.Task next = new WorkerPlanner(again, 0, pathfinder, scratch).choose(idle, reach);
        assertThat(next == null || next.job() != Job.COLONY).isTrue();
    }

    @Test
    void aiHurriesGuardForUndefendedCity() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        world.cities().setPopulation(city, 4);
        CityWorkers.assignWorkers(world, city);
        assertThat(world.cities().build(city)).isEqualTo(WARRIOR);

        AiPlayer.playTurn(world, 0, pathfinder, scratch, reach);

        assertThat(world.cities().build(city)).isEqualTo(WARRIOR);
        assertThat(world.cities().shieldStock(city)).isEqualTo(10);
        assertThat(world.cities().population(city)).isEqualTo(3);
        // Со стражем в городе ИИ жителями больше не платит.
        CityProduction.endTurn(world, city);
        int before = world.cities().population(city);
        AiPlayer.playTurn(world, 0, pathfinder, scratch, reach);
        assertThat(world.cities().population(city)).isEqualTo(before);
    }
}
