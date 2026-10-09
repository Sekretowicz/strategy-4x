package dev.game4x.core.rules;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.WorkRules.Work;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WorkRulesTest {

    private static final byte COAST = 1;
    private static final byte HILLS = 2;
    private static final byte FOREST = 3;
    /** Как в Civ3: луг орошается и копается, холмы только копаются (+2), лес — только дорога. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of(), 0, 2, 1),
            new TerrainDef("forest", TerrainAxis.COVER, "Forest", 2, false, 1, 2, 0, 25, Set.of(), 0, 0, 1));
    private static final Set<String> WORKER_TAGS = Set.of(WorkRules.TAG_ROAD, WorkRules.TAG_MINE,
            WorkRules.TAG_IRRIGATION);
    private static final int WORKER = 0;
    private static final int WARRIOR = 1;
    private static final int HORSEMAN = 2;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("worker", 10, 0, 0, 1, 3, WORKER_TAGS, List.of(), List.of()),
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("horseman", 30, 2, 1, 2, 3, Set.of(), List.of(), List.of()));
    private static final CivDef PLAIN = new CivDef("plain", "Plain", "Plain", "Nobody", Set.of(), List.of(), List.of());
    private static final CivDef BUSY = new CivDef("busy", "Busy", "Busy", "Somebody", Set.of(CivDef.INDUSTRIOUS),
            List.of(), List.of());
    /** Числа Civ3: дорога 6, орошение 8, шахта 12 базовых ходов; рабочий вкладывает 2; по дороге втрое быстрее. */
    private static final List<JobDef> JOBS = List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.MINE, 12, null),
            new JobDef(Job.IRRIGATION, 8, null));

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final byte[] relief = new byte[grid.tileCount()];
    private final byte[] cover = new byte[grid.tileCount()];

    WorkRulesTest() {
        Arrays.fill(relief, WorldMap.NONE);
        Arrays.fill(cover, WorldMap.NONE);
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(List<JobDef> jobs, Edge... rivers) {
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, cover, new byte[grid.tileCount()],
                Rivers.of(grid, List.of(rivers)));
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1,
                List.of(), 0, 240, 4, 50, 50, jobs, 2, 3, 20);
        return new World(map, rules, UNITS, List.<TechDef>of(), List.of(PLAIN, BUSY));
    }

    @Test
    void roadTakesThreeTurnsOnFlatLandAndSixOnHills() {
        relief[at(24, 20)] = HILLS;
        World world = world(JOBS);
        int flat = world.addUnit(WORKER, 0, at(20, 20));
        int hill = world.addUnit(WORKER, 0, at(24, 20));

        assertThat(WorkRules.start(world, flat, Job.ROAD)).isEqualTo(Work.OK);
        assertThat(WorkRules.start(world, hill, Job.ROAD)).isEqualTo(Work.OK);
        assertThat(world.unitMoves(flat)).isZero();
        assertThat(WorkRules.turnsLeft(world, at(20, 20))).isEqualTo(3);
        assertThat(WorkRules.turnsLeft(world, at(24, 20))).isEqualTo(6);

        UnitRules.endTurn(world);
        UnitRules.endTurn(world);
        assertThat(WorkRules.has(world, at(20, 20), Job.ROAD)).isFalse();
        // Занятого рабочего «следующий юнит» не предлагает.
        assertThat(UnitRules.nextUnitToMove(world, 0, World.NONE)).isEqualTo(World.NONE);
        UnitRules.endTurn(world);

        assertThat(WorkRules.has(world, at(20, 20), Job.ROAD)).isTrue();
        assertThat(world.unitJob(flat)).isZero();
        assertThat(world.tileJob(at(20, 20))).isZero();
        assertThat(WorkRules.has(world, at(24, 20), Job.ROAD)).isFalse();
        assertThat(world.unitJob(hill)).isNotZero();
        assertThat(UnitRules.nextUnitToMove(world, 0, World.NONE)).isEqualTo(flat);

        for (int turn = 0; turn < 3; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(WorkRules.has(world, at(24, 20), Job.ROAD)).isTrue();
    }

    @Test
    void twoWorkersAndIndustriousOnesAreFaster() {
        World world = world(JOBS);
        int first = world.addUnit(WORKER, 0, at(20, 20));
        int second = world.addUnit(WORKER, 0, at(20, 20));
        int industrious = world.addUnit(WORKER, 1, at(30, 30));

        WorkRules.start(world, first, Job.MINE);
        WorkRules.start(world, second, Job.MINE);
        WorkRules.start(world, industrious, Job.MINE);

        // Шахта на лугу — 12: двое по 2 кончат за три хода, трудолюбивый с нормой 3 — за четыре.
        assertThat(WorkRules.turnsLeft(world, at(20, 20))).isEqualTo(3);
        assertThat(WorkRules.turnsLeft(world, at(30, 30))).isEqualTo(4);
        for (int turn = 0; turn < 3; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(WorkRules.has(world, at(20, 20), Job.MINE)).isTrue();
        assertThat(world.unitJob(first)).isZero();
        assertThat(world.unitJob(second)).isZero();
        assertThat(WorkRules.has(world, at(30, 30), Job.MINE)).isFalse();
        UnitRules.endTurn(world);
        assertThat(WorkRules.has(world, at(30, 30), Job.MINE)).isTrue();
    }

    @Test
    void improvementsAddYield() {
        relief[at(24, 20)] = HILLS;
        World world = world(JOBS);
        assertThat(CityRules.food(world, at(20, 20))).isEqualTo(2);
        assertThat(CityRules.shields(world, at(24, 20))).isZero();

        world.setTileImprovements(at(20, 20), Job.IRRIGATION.code() | Job.ROAD.code());
        world.setTileImprovements(at(24, 20), Job.MINE.code());

        assertThat(CityRules.food(world, at(20, 20))).isEqualTo(3);
        assertThat(CityRules.commerce(world, at(20, 20))).isEqualTo(1);
        assertThat(CityRules.shields(world, at(24, 20))).isEqualTo(2);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.hasImprovement(at(20, 20), Job.ROAD)).isTrue();
        assertThat(snapshot.hasImprovement(at(20, 20), Job.MINE)).isFalse();
        assertThat(snapshot.tileFood(at(20, 20))).isEqualTo(3);
    }

    @Test
    void jobsNeedTheRightUnitTerrainAndWater() {
        ground[at(21, 21)] = COAST;
        relief[at(24, 20)] = HILLS;
        cover[at(26, 20)] = FOREST;
        World world = world(JOBS, new Edge(new TilePos(10, 10), new TilePos(11, 9)));
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int worker = world.addUnit(WORKER, 0, at(20, 20));
        int onHills = world.addUnit(WORKER, 0, at(24, 20));
        int inForest = world.addUnit(WORKER, 0, at(26, 20));
        int dry = world.addUnit(WORKER, 0, at(30, 30));
        int atRiver = world.addUnit(WORKER, 0, at(10, 10));
        int inCity = world.addUnit(WORKER, 0, at(14, 30));
        CityRules.found(world, 0, at(14, 30), "Town");

        assertThat(WorkRules.canWork(world, warrior, Job.ROAD)).isEqualTo(Work.CANNOT);
        assertThat(WorkRules.canWork(world, 99, Job.ROAD)).isEqualTo(Work.NO_UNIT);
        // Рядом озеро из одной клетки — пресная вода.
        assertThat(WorkRules.canWork(world, worker, Job.IRRIGATION)).isEqualTo(Work.OK);
        assertThat(WorkRules.canWork(world, onHills, Job.IRRIGATION)).isEqualTo(Work.TERRAIN);
        assertThat(WorkRules.canWork(world, onHills, Job.MINE)).isEqualTo(Work.OK);
        assertThat(WorkRules.canWork(world, inForest, Job.MINE)).isEqualTo(Work.TERRAIN);
        assertThat(WorkRules.canWork(world, inForest, Job.ROAD)).isEqualTo(Work.OK);
        assertThat(WorkRules.canWork(world, dry, Job.IRRIGATION)).isEqualTo(Work.NO_WATER);
        assertThat(WorkRules.canWork(world, atRiver, Job.IRRIGATION)).isEqualTo(Work.OK);
        assertThat(WorkRules.canWork(world, inCity, Job.ROAD)).isEqualTo(Work.TERRAIN);

        // Орошение тянется от орошённой клетки через сторону, но не через угол.
        world.setTileImprovements(at(31, 31), Job.IRRIGATION.code());
        assertThat(WorkRules.canWork(world, dry, Job.IRRIGATION)).isEqualTo(Work.OK);
        world.setTileImprovements(at(31, 31), 0);
        world.setTileImprovements(at(32, 30), Job.IRRIGATION.code());
        assertThat(WorkRules.canWork(world, dry, Job.IRRIGATION)).isEqualTo(Work.NO_WATER);

        world.setTileImprovements(at(30, 30), Job.ROAD.code());
        assertThat(WorkRules.canWork(world, dry, Job.ROAD)).isEqualTo(Work.DONE);
        world.setUnitMoves(onHills, 0);
        assertThat(WorkRules.canWork(world, onHills, Job.MINE)).isEqualTo(Work.NO_MOVES);
        assertThat(WorkRules.canWork(world(List.of()), 0, Job.ROAD)).isEqualTo(Work.NO_UNIT);
    }

    @Test
    void mineReplacesIrrigationAndWalkingAwayDropsTheJob() {
        World world = world(JOBS);
        int worker = world.addUnit(WORKER, 0, at(20, 20));
        world.setTileImprovements(at(20, 20), Job.IRRIGATION.code() | Job.ROAD.code());

        WorkRules.start(world, worker, Job.MINE);
        UnitRules.endTurn(world);
        assertThat(world.unitJob(worker)).isNotZero();
        UnitRules.move(world, worker, at(21, 21));
        assertThat(world.unitJob(worker)).isZero();
        UnitRules.endTurn(world);
        // Никто не работает — работа стоит, но вложенное не пропало.
        assertThat(world.tileJobProgress(at(20, 20))).isEqualTo(2);
        assertThat(WorkRules.turnsLeft(world, at(20, 20))).isZero();

        UnitRules.move(world, worker, at(20, 20));
        UnitRules.endTurn(world);
        WorkRules.start(world, worker, Job.MINE);
        for (int turn = 0; turn < 5; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(WorkRules.has(world, at(20, 20), Job.MINE)).isTrue();
        assertThat(WorkRules.has(world, at(20, 20), Job.IRRIGATION)).isFalse();
        assertThat(WorkRules.has(world, at(20, 20), Job.ROAD)).isTrue();
    }

    @Test
    void roadsMakeStepsCheap() {
        relief[at(22, 22)] = HILLS;
        World world = world(JOBS);
        for (int i = 20; i <= 24; i++) {
            world.setTileImprovements(at(i, i), Job.ROAD.code());
        }
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int offRoad = world.addUnit(WARRIOR, 0, at(20, 20));
        Pathfinder pathfinder = new Pathfinder(grid);

        // Очко движения — три мелких; шаг по дороге стоит одно, даже на холмы.
        assertThat(world.moveScale()).isEqualTo(3);
        assertThat(world.unitMoves(warrior)).isEqualTo(3);
        assertThat(UnitRules.moveToward(world, warrior, at(24, 24), pathfinder, pathfinder.newScratch())).isEqualTo(3);
        assertThat(world.unitTile(warrior)).isEqualTo(at(23, 23));
        assertThat(world.unitMoves(warrior)).isZero();

        // Сойти с дороги — обычная цена: всё очко.
        UnitRules.move(world, offRoad, at(21, 19));
        assertThat(world.unitMoves(offRoad)).isZero();

        UnitRules.endTurn(world);
        assertThat(world.unitMoves(warrior)).isEqualTo(3);
        assertThat(MapSnapshot.of(world).moveScale()).isEqualTo(3);
    }

    @Test
    void attackCostsAWholeMovePoint() {
        World world = world(JOBS);
        int horseman = world.addUnit(HORSEMAN, 0, at(20, 20));
        world.addUnit(WORKER, 1, at(21, 21));

        CombatRules.attack(world, horseman, at(21, 21), new java.util.SplittableRandom(1));

        assertThat(world.unitMoves(horseman)).isEqualTo(3);
    }
}
