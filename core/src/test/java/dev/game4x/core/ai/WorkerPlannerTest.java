package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.WorkRules;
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
        int city = CityRules.found(world, 0, fixture.at(20, 20), "Capital");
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
        CityRules.found(world, 0, fixture.at(20, 20), "Capital");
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
        int city = CityRules.found(world, 0, fixture.at(20, 20), "Capital");
        int tile = fixture.at(21, 21);
        world.setTileImprovements(tile, Job.IRRIGATION.code());
        CityRules.assignWorkers(world, city);

        assertThat(planner(world).value(tile, Job.MINE)).isNegative();
    }

    @Test
    void usesRulesForYield() {
        // На холмах шахта даёт два щита, на лугу один: выгода считана правилами, а не своей таблицей.
        fixture.relief[fixture.at(21, 21)] = AiFixture.HILLS;
        World world = fixture.world();
        CityRules.found(world, 0, fixture.at(20, 20), "Capital");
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
        CityRules.found(world, 0, fixture.at(20, 20), "Capital");
        CityRules.found(world, 0, fixture.at(28, 20), "Second");
        WorkerPlanner planner = planner(world);

        // Клетка между городами — на пути, клетка в стороне — нет.
        assertThat(planner.value(fixture.at(24, 20), Job.ROAD)).isGreaterThan(planner.value(fixture.at(20, 26), Job.ROAD));
    }

    @Test
    void workersSpreadOverTiles() {
        World world = fixture.world();
        CityRules.found(world, 0, fixture.at(20, 20), "Capital");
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
        CityRules.found(world, 0, fixture.at(20, 20), "Capital");
        CityRules.found(world, 0, fixture.at(28, 20), "Second");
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
