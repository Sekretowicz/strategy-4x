package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.WorkRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerPlannerTest {

    private final AiFixture fixture = new AiFixture();
    private final Pathfinder pathfinder = new Pathfinder(fixture.grid);
    private final Reach reach = new Reach(fixture.grid);

    private WorkerPlanner planner(World world) {
        return new WorkerPlanner(world, 0, pathfinder, pathfinder.newScratch());
    }

    @Test
    void improvesTileThatCityWorks() {
        fixture.river(20, 20);
        World world = fixture.world();
        int city = CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        int worker = world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));

        WorkerPlanner.Task task = planner(world).choose(worker, reach);

        assertThat(task).isNotNull();
        assertThat(world.tileWorker(task.tile())).isEqualTo(city);
        assertThat(world.tileOwner(task.tile())).isZero();
    }

    @Test
    void irrigatesOnlyWhereWaterIs() {
        fixture.river(20, 20);
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        int worker = world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        WorkerPlanner planner = planner(world);

        WorkerPlanner.Task task = planner.choose(worker, reach);

        if (task.job() == Job.IRRIGATION) {
            assertThat(WorkRules.hasWaterSource(world, task.tile())).isTrue();
        }
        // Орошение луга растущему городу дороже шахты на нём же.
        int worked = task.tile();
        assertThat(planner.value(worked, Job.IRRIGATION)).isGreaterThan(planner.value(worked, Job.MINE));
    }

    @Test
    void doesNotReplaceIrrigationWithMine() {
        World world = fixture.world();
        int city = CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        int tile = fixture.at(21, 21);
        world.setTileImprovements(tile, Job.IRRIGATION.code());
        CityWorkers.assignWorkers(world, city);

        assertThat(planner(world).value(tile, Job.MINE)).isNegative();
    }

    @Test
    void cappedCityDoesNotMineItsIrrigation() {
        // Упёршемуся в предел роста городу щиты нужнее еды, но шахта вместо орошения — только если и по постоянным
        // весам выгодна: иначе, когда город снова начнёт расти, рабочие вернут орошение, и так без конца.
        World world = fixture.world();
        int city = CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        world.cities().setPopulation(city, BuildingRules.maxPopulation(world, city));
        int tile = fixture.at(21, 21);
        world.setTileImprovements(tile, Job.IRRIGATION.code());
        CityWorkers.assignWorkers(world, city);

        assertThat(YieldWeights.of(world, city)).isNotEqualTo(YieldWeights.BALANCED);
        assertThat(planner(world).value(tile, Job.MINE)).isNotPositive();
    }

    @Test
    void closerWorkerTakesTheTile() {
        // Один рабочий у луга, другой далеко: луг достаётся ближнему, кто бы из них ни спросил первым.
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        int far = world.addUnit(AiFixture.WORKER, 0, fixture.at(26, 20));
        int near = world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        WorkerPlanner planner = planner(world);

        WorkerPlanner.Task nearTask = planner.choose(near, reach);
        WorkerPlanner.Task farTask = planner.choose(far, reach);

        assertThat(nearTask.score()).isGreaterThan(farTask.score());
    }

    @Test
    void joblessSurplusWorkerJoinsCity() {
        // Вся округа возделана: работы нет, рабочих нужно ноль — оба возвращаются жителями в город.
        java.util.List<dev.game4x.core.data.UnitDef> units = new java.util.ArrayList<>(AiFixture.UNITS);
        units.set(AiFixture.WORKER, new dev.game4x.core.data.UnitDef("worker", 10, 0, 0, 1, 3,
                java.util.Set.of(dev.game4x.core.mechanics.UnitRules.TAG_JOINS_CITY, WorkRules.TAG_ROAD, WorkRules.TAG_MINE,
                        WorkRules.TAG_IRRIGATION), java.util.List.of(), java.util.List.of(), 1, null, java.util.Set.of()));
        fixture.units = units;
        World world = fixture.world();
        int city = CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        for (int i = 0; i < count; i++) {
            world.setTileImprovements(area[i], Job.IRRIGATION.addTo(Job.ROAD.addTo(0)));
        }
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WORKER, 0, fixture.at(22, 20));
        int population = world.cities().population(city);

        fixture.play(world, 2);

        assertThat(world.units().countOf(0)).isZero();
        assertThat(world.cities().population(city)).isGreaterThanOrEqualTo(population + 2);
    }

    @Test
    void usesRulesForYield() {
        // На холмах шахта даёт два щита, на лугу один: выгода считана правилами, а не своей таблицей.
        fixture.relief[fixture.at(21, 21)] = AiFixture.HILLS;
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        WorkerPlanner planner = planner(world);
        boolean hillWorked = world.tileWorker(fixture.at(21, 21)) != World.NONE;
        boolean flatWorked = world.tileWorker(fixture.at(19, 19)) != World.NONE;

        assertThat(hillWorked).isEqualTo(flatWorked);
        assertThat(planner.value(fixture.at(21, 21), Job.MINE))
                .isEqualTo(2 * planner.value(fixture.at(19, 19), Job.MINE));
    }

    @Test
    void connectsCitiesByRoad() {
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        CityFounding.found(world, 0, fixture.at(28, 20), "Second");
        WorkerPlanner planner = planner(world);

        // Клетка между городами — на пути, клетка в стороне — нет.
        assertThat(planner.value(fixture.at(24, 20), Job.ROAD)).isGreaterThan(planner.value(fixture.at(20, 26), Job.ROAD));
    }

    @Test
    void workersSpreadOverTiles() {
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        int first = world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        int second = world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        WorkerPlanner planner = planner(world);

        WorkerPlanner.Task one = planner.choose(first, reach);
        planner.reserve(one.tile());
        WorkerPlanner.Task two = planner.choose(second, reach);

        assertThat(two.tile()).isNotEqualTo(one.tile());
    }

    @Test
    void workersImproveLandOverTurns() {
        fixture.river(20, 20);
        fixture.relief[fixture.at(22, 20)] = AiFixture.HILLS;
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        CityFounding.found(world, 0, fixture.at(28, 20), "Second");
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WORKER, 0, fixture.at(28, 20));

        fixture.play(world, 60);

        int improved = 0;
        int roads = 0;
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            int improvements = world.tileImprovements(tile);
            improved += Job.Layer.FIELD.of(improvements) != 0 ? 1 : 0;
            roads += Job.ROAD.in(improvements) && world.cityAt(tile) == World.NONE ? 1 : 0;
        }
        assertThat(improved).isGreaterThanOrEqualTo(4);
        // Города соединены: по дороге на каждой клетке между ними.
        assertThat(roads).isGreaterThanOrEqualTo(3);
        for (int x = 22; x <= 26; x += 2) {
            assertThat(WorkRules.has(world, fixture.at(x, 20), Job.ROAD)).as("road at %d,20", x).isTrue();
        }
    }
}
