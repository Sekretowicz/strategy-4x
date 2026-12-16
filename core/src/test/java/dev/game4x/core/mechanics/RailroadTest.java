package dev.game4x.core.mechanics;

import dev.game4x.core.data.Job;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.WorkRules.Work;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static dev.game4x.core.mechanics.VictoryFixture.COAL;
import static dev.game4x.core.mechanics.VictoryFixture.IRON;
import static dev.game4x.core.mechanics.VictoryFixture.STEAM;
import static dev.game4x.core.mechanics.VictoryFixture.WARRIOR;
import static dev.game4x.core.mechanics.VictoryFixture.WORKER;
import static dev.game4x.core.mechanics.VictoryFixture.improve;
import static org.assertj.core.api.Assertions.assertThat;

/** Железная дорога: что нужно, чтобы её положить, и что она даёт. */
class RailroadTest {

    private final VictoryFixture fixture = new VictoryFixture();

    private int at(int x, int y) {
        return fixture.at(x, y);
    }

    /** Мир с городом игрока 0 в (20, 20), до которого дошли железо и уголь с соседних клеток. */
    private World supplied() {
        fixture.resources[at(21, 21)] = IRON;
        fixture.resources[at(19, 21)] = COAL;
        World world = fixture.world();
        CityFounding.place(world, 0, at(20, 20), 3, "Rome", true);
        improve(world, at(21, 21), Job.ROAD);
        improve(world, at(19, 21), Job.ROAD);
        return world;
    }

    @Test
    void railroadNeedsTechResourcesAndARoadUnderIt() {
        World world = supplied();
        int worker = world.addUnit(WORKER, 0, at(22, 20));
        assertThat(WorkRules.canWork(world, worker, Job.RAILROAD)).isEqualTo(Work.NO_TECH);

        world.players().learn(0, STEAM);
        assertThat(WorkRules.canWork(world, worker, Job.RAILROAD)).isEqualTo(Work.NO_ROAD);
        improve(world, at(22, 20), Job.ROAD);
        assertThat(WorkRules.canWork(world, worker, Job.RAILROAD)).isEqualTo(Work.OK);

        // Игроку без железа и угля железную дорогу не положить.
        int stranger = world.addUnit(WORKER, 1, at(30, 30));
        world.players().learn(1, STEAM);
        improve(world, at(30, 30), Job.ROAD);
        assertThat(WorkRules.canWork(world, stranger, Job.RAILROAD)).isEqualTo(Work.NO_RESOURCE);
    }

    @Test
    void railroadTakesSixTurnsAndKeepsTheRoad() {
        World world = supplied();
        world.players().learn(0, STEAM);
        int tile = at(22, 20);
        improve(world, tile, Job.ROAD);
        int worker = world.addUnit(WORKER, 0, tile);

        assertThat(WorkRules.start(world, worker, Job.RAILROAD)).isEqualTo(Work.OK);
        assertThat(WorkRules.turnsLeft(world, tile, Job.RAILROAD)).isEqualTo(6);
        for (int turn = 0; turn < 6; turn++) {
            assertThat(WorkRules.has(world, tile, Job.RAILROAD)).isFalse();
            UnitTurn.endTurn(world);
        }
        assertThat(WorkRules.has(world, tile, Job.RAILROAD)).isTrue();
        assertThat(WorkRules.has(world, tile, Job.ROAD)).isTrue();
        assertThat(WorkRules.canWork(world, worker, Job.ROAD)).isEqualTo(Work.DONE);
        assertThat(world.hasRailroads()).isTrue();
    }

    @Test
    void stepAlongRailroadIsFree() {
        World world = fixture.world();
        for (int x = 10; x <= 30; x += 2) {
            improve(world, at(x, 20), Job.RAILROAD);
        }
        int warrior = world.addUnit(WARRIOR, 0, at(10, 20));
        int full = world.units().moves(warrior);
        Pathfinder pathfinder = new Pathfinder(fixture.grid);

        int steps = UnitOrders.goTo(world, warrior, at(30, 20), pathfinder, pathfinder.newScratch());

        assertThat(steps).isEqualTo(10);
        assertThat(world.units().tile(warrior)).isEqualTo(at(30, 20));
        assertThat(world.units().moves(warrior)).isEqualTo(full);
        // Сойти с рельсов стоит как обычно.
        assertThat(UnitMovement.stepCost(world, warrior, at(32, 20))).isEqualTo(world.moveScale());
    }

    @Test
    void pathPrefersTheLongWayByRail() {
        World world = fixture.world();
        // Рельсы идут в обход: вниз, вдоль и вверх.
        int[][] rails = {{10, 20}, {11, 21}, {12, 22}, {14, 22}, {16, 22}, {18, 22}, {19, 21}, {20, 20}};
        for (int[] rail : rails) {
            improve(world, at(rail[0], rail[1]), Job.RAILROAD);
        }
        int warrior = world.addUnit(WARRIOR, 0, at(10, 20));
        Pathfinder pathfinder = new Pathfinder(fixture.grid);

        int[] path = UnitMovement.path(world, warrior, at(20, 20), pathfinder, pathfinder.newScratch());

        assertThat(path).hasSize(rails.length);
        assertThat(UnitMovement.turnsToReach(world, warrior, path)).isEqualTo(1);
    }

    @Test
    void railroadAddsToMineAndIrrigationOnly() {
        World world = fixture.world();
        int tile = at(20, 20);
        int plain = CityYield.shields(world, tile);
        improve(world, tile, Job.RAILROAD);
        assertThat(CityYield.shields(world, tile)).isEqualTo(plain);
        assertThat(CityYield.commerce(world, tile)).isEqualTo(CityYield.commerce(world, tile, Job.ROAD.code()));

        improve(world, tile, Job.MINE);
        assertThat(CityYield.shields(world, tile)).isEqualTo(plain + 2);
        int food = CityYield.food(world, tile);
        improve(world, tile, Job.IRRIGATION);
        assertThat(CityYield.food(world, tile)).isEqualTo(food + 2);
        assertThat(CityYield.shields(world, tile)).isEqualTo(plain);
    }

    @Test
    void cityGetsRailroadByItselfOnceItsOwnerCanBuildOne() {
        World world = supplied();
        UnitTurn.endTurn(world);
        assertThat(WorkRules.has(world, at(20, 20), Job.RAILROAD)).isFalse();

        world.players().learn(0, STEAM);
        UnitTurn.endTurn(world);
        assertThat(WorkRules.has(world, at(20, 20), Job.RAILROAD)).isTrue();
    }

    @Test
    void railroadToLaysTheRoadFirst() {
        World world = supplied();
        world.players().learn(0, STEAM);
        int tile = at(22, 20);
        int worker = world.addUnit(WORKER, 0, tile);
        Pathfinder pathfinder = new Pathfinder(fixture.grid);

        assertThat(UnitOrders.route(world, worker, tile, Job.RAILROAD, pathfinder, pathfinder.newScratch()))
                .isEqualTo(Work.OK);
        assertThat(world.units().job(worker)).isEqualTo(Job.ROAD.stored());
        // Дорога — три хода, железная дорога — ещё шесть.
        for (int turn = 0; turn < 9; turn++) {
            UnitTurn.endTurn(world, pathfinder, pathfinder.newScratch());
        }
        assertThat(WorkRules.has(world, tile, Job.RAILROAD)).isTrue();
        assertThat(world.units().order(worker)).isZero();
    }

    @Test
    void pillagedRailroadLeavesTheRoad() {
        int tile = Job.RAILROAD.addTo(0) | Job.MINE.code();
        tile = Job.pillaged(tile);
        assertThat(Job.RAILROAD.in(tile)).isTrue();
        tile = Job.pillaged(tile);
        assertThat(Job.RAILROAD.in(tile)).isFalse();
        assertThat(Job.ROAD.in(tile)).isTrue();
        assertThat(Job.pillaged(tile)).isZero();
    }
}
