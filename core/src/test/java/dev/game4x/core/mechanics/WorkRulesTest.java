package dev.game4x.core.mechanics;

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
import dev.game4x.core.mechanics.WorkRules.Work;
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
    private static final byte MARSH = 4;
    /** Как в Civ3: луг орошается и копается, холмы только копаются (+2), лес и болото — только дорога и расчистка. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of(), 0, 2, 1),
            new TerrainDef("forest", TerrainAxis.COVER, "Forest", 2, false, 1, 2, 0, 25, Set.of(), 0, 0, 1,
                    Job.CLEAR_FOREST),
            new TerrainDef("marsh", TerrainAxis.COVER, "Marsh", 2, false, 1, 0, 0, 20, Set.of(), 0, 0, 1,
                    Job.CLEAR_WETLANDS));
    private static final Set<String> WORKER_TAGS = Set.of(WorkRules.TAG_ROAD, WorkRules.TAG_MINE,
            WorkRules.TAG_IRRIGATION, WorkRules.TAG_CLEAR_FOREST, WorkRules.TAG_CLEAR_WETLANDS);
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
        return world(map(rivers), jobs);
    }

    private WorldMap map(Edge... rivers) {
        return new WorldMap(grid, TERRAINS, ground, relief, cover, new byte[grid.tileCount()],
                Rivers.of(grid, List.of(rivers)));
    }

    private World world(WorldMap map, List<JobDef> jobs) {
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
        assertThat(world.units().moves(flat)).isZero();
        assertThat(WorkRules.turnsLeft(world, at(20, 20), Job.ROAD)).isEqualTo(3);
        assertThat(WorkRules.turnsLeft(world, at(24, 20), Job.ROAD)).isEqualTo(6);

        UnitTurn.endTurn(world);
        UnitTurn.endTurn(world);
        assertThat(WorkRules.has(world, at(20, 20), Job.ROAD)).isFalse();
        // Занятого рабочего «следующий юнит» не предлагает.
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(World.NONE);
        UnitTurn.endTurn(world);

        assertThat(WorkRules.has(world, at(20, 20), Job.ROAD)).isTrue();
        assertThat(world.units().job(flat)).isZero();
        assertThat(world.tileJob(at(20, 20), Job.ROAD.slot())).isZero();
        assertThat(WorkRules.has(world, at(24, 20), Job.ROAD)).isFalse();
        assertThat(world.units().job(hill)).isNotZero();
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(flat);

        for (int turn = 0; turn < 3; turn++) {
            UnitTurn.endTurn(world);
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
        assertThat(WorkRules.turnsLeft(world, at(20, 20), Job.MINE)).isEqualTo(3);
        assertThat(WorkRules.turnsLeft(world, at(30, 30), Job.MINE)).isEqualTo(4);
        for (int turn = 0; turn < 3; turn++) {
            UnitTurn.endTurn(world);
        }
        assertThat(WorkRules.has(world, at(20, 20), Job.MINE)).isTrue();
        assertThat(world.units().job(first)).isZero();
        assertThat(world.units().job(second)).isZero();
        assertThat(WorkRules.has(world, at(30, 30), Job.MINE)).isFalse();
        UnitTurn.endTurn(world);
        assertThat(WorkRules.has(world, at(30, 30), Job.MINE)).isTrue();
    }

    @Test
    void improvementsAddYield() {
        relief[at(24, 20)] = HILLS;
        World world = world(JOBS);
        assertThat(CityYield.food(world, at(20, 20))).isEqualTo(2);
        assertThat(CityYield.shields(world, at(24, 20))).isZero();

        world.setTileImprovements(at(20, 20), Job.IRRIGATION.code() | Job.ROAD.code());
        world.setTileImprovements(at(24, 20), Job.MINE.code());

        assertThat(CityYield.food(world, at(20, 20))).isEqualTo(3);
        assertThat(CityYield.commerce(world, at(20, 20))).isEqualTo(1);
        assertThat(CityYield.shields(world, at(24, 20))).isEqualTo(2);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.hasImprovement(at(20, 20), Job.ROAD)).isTrue();
        assertThat(snapshot.hasImprovement(at(20, 20), Job.MINE)).isFalse();
        assertThat(snapshot.cities().tileFood(at(20, 20))).isEqualTo(3);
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
        CityFounding.found(world, 0, at(14, 30), "Town");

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
        world.units().setMoves(onHills, 0);
        assertThat(WorkRules.canWork(world, onHills, Job.MINE)).isEqualTo(Work.NO_MOVES);
        assertThat(WorkRules.canWork(world(List.of()), 0, Job.ROAD)).isEqualTo(Work.NO_UNIT);
    }

    @Test
    void mineReplacesIrrigationAndWalkingAwayDropsTheJob() {
        World world = world(JOBS);
        int worker = world.addUnit(WORKER, 0, at(20, 20));
        world.setTileImprovements(at(20, 20), Job.IRRIGATION.code() | Job.ROAD.code());

        WorkRules.start(world, worker, Job.MINE);
        UnitTurn.endTurn(world);
        assertThat(world.units().job(worker)).isNotZero();
        UnitMovement.move(world, worker, at(21, 21));
        assertThat(world.units().job(worker)).isZero();
        UnitTurn.endTurn(world);
        // Никто не работает — работа стоит, но вложенное не пропало.
        assertThat(WorkRules.progress(world, at(20, 20), Job.MINE)).isEqualTo(2);
        assertThat(WorkRules.turnsLeft(world, at(20, 20), Job.MINE)).isZero();

        UnitMovement.move(world, worker, at(20, 20));
        UnitTurn.endTurn(world);
        WorkRules.start(world, worker, Job.MINE);
        for (int turn = 0; turn < 5; turn++) {
            UnitTurn.endTurn(world);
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
        assertThat(world.units().moves(warrior)).isEqualTo(3);
        assertThat(UnitMovement.moveToward(world, warrior, at(24, 24), pathfinder, pathfinder.newScratch())).isEqualTo(3);
        assertThat(world.units().tile(warrior)).isEqualTo(at(23, 23));
        assertThat(world.units().moves(warrior)).isZero();

        // Сойти с дороги — обычная цена: всё очко.
        UnitMovement.move(world, offRoad, at(21, 19));
        assertThat(world.units().moves(offRoad)).isZero();

        UnitTurn.endTurn(world);
        assertThat(world.units().moves(warrior)).isEqualTo(3);
        assertThat(MapSnapshot.of(world).units().moveScale()).isEqualTo(3);
    }

    @Test
    void attackCostsAWholeMovePoint() {
        World world = world(JOBS);
        int horseman = world.addUnit(HORSEMAN, 0, at(20, 20));
        world.addUnit(WORKER, 1, at(21, 21));

        CombatRules.attack(world, horseman, at(21, 21), new java.util.SplittableRandom(1));

        assertThat(world.units().moves(horseman)).isEqualTo(3);
    }

    /** Числа Civ3: вырубка леса 4 базовых хода и 10 щитов, расчистка джунглей и болот 16. */
    private static final List<JobDef> CLEARING = List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.MINE, 12, null),
            new JobDef(Job.IRRIGATION, 8, null), new JobDef(Job.CLEAR_FOREST, 4, null, List.of(), 10),
            new JobDef(Job.CLEAR_WETLANDS, 16, null));

    @Test
    void differentWorkersBuildRoadAndMineOnOneTileAtOnce() {
        World world = world(JOBS);
        int tile = at(20, 20);
        int roadWorker = world.addUnit(WORKER, 0, tile);
        int mineWorker = world.addUnit(WORKER, 0, tile);

        assertThat(WorkRules.start(world, roadWorker, Job.ROAD)).isEqualTo(Work.OK);
        assertThat(WorkRules.start(world, mineWorker, Job.MINE)).isEqualTo(Work.OK);
        for (int turn = 0; turn < 3; turn++) {
            WorkRules.endTurn(world);
        }
        assertThat(WorkRules.has(world, tile, Job.ROAD)).isTrue();
        assertThat(world.units().job(roadWorker)).isZero();
        assertThat(world.units().job(mineWorker)).isEqualTo(Job.MINE.stored());
        for (int turn = 0; turn < 3; turn++) {
            WorkRules.endTurn(world);
        }
        assertThat(WorkRules.has(world, tile, Job.MINE)).isTrue();
        assertThat(WorkRules.has(world, tile, Job.ROAD)).isTrue();
    }

    @Test
    void turnsWithCountsThoseAlreadyAtTheSameJob() {
        World world = world(JOBS);
        int tile = at(20, 20);
        int first = world.addUnit(WORKER, 0, tile);
        int second = world.addUnit(WORKER, 0, tile);

        // Шахта на лугу — 12, норма 2: одному шесть ходов.
        assertThat(WorkRules.turnsWith(world, second, Job.MINE)).isEqualTo(6);
        WorkRules.start(world, first, Job.MINE);
        assertThat(WorkRules.turnsWith(world, second, Job.MINE)).isEqualTo(3);
        // Дорога идёт на своём месте: чужая шахта её не ускоряет.
        assertThat(WorkRules.turnsWith(world, second, Job.ROAD)).isEqualTo(3);
        WorkRules.endTurn(world);
        // Вложенное засчитано, а сам рабочий не считается дважды.
        assertThat(WorkRules.turnsWith(world, first, Job.MINE)).isEqualTo(5);
        assertThat(WorkRules.turnsWith(world, second, Job.MINE)).isEqualTo(3);
        // Орошение вытеснило бы шахту: вложенное в неё не в счёт.
        assertThat(WorkRules.turnsWith(world, second, Job.IRRIGATION)).isEqualTo(4);
    }

    @Test
    void clearingForestRemovesItAndSendsShieldsToTheNearestOwnCity() {
        int tile = at(20, 20);
        cover[tile] = FOREST;
        WorldMap map = map();
        World world = world(map, CLEARING);
        int far = world.addCity(at(26, 20), 0, 1, "Far", true);
        int near = world.addCity(at(23, 21), 0, 1, "Near", false);
        int foreign = world.addCity(at(21, 21), 1, 1, "Foreign", true);
        int worker = world.addUnit(WORKER, 0, tile);
        int[] seen = new int[4];
        world.setEvents(new dev.game4x.core.world.WorldEvents() {
            @Override
            public void coverCleared(int at, int player, int city, int shields) {
                seen[0] = at;
                seen[1] = player;
                seen[2] = city;
                seen[3] = shields;
            }
        });

        // Под лесом мину не выкопать и не оросить; болото так не снять.
        assertThat(WorkRules.canWork(world, worker, Job.MINE)).isEqualTo(Work.TERRAIN);
        assertThat(WorkRules.canWork(world, worker, Job.CLEAR_WETLANDS)).isEqualTo(Work.TERRAIN);
        assertThat(WorkRules.start(world, worker, Job.CLEAR_FOREST)).isEqualTo(Work.OK);
        // Объём 4 на цену входа в лес 2: норма 2 — четыре хода.
        assertThat(WorkRules.turnsLeft(world, tile, Job.CLEAR_FOREST)).isEqualTo(4);
        for (int turn = 0; turn < 3; turn++) {
            WorkRules.endTurn(world);
        }
        assertThat(world.map().coverAt(tile)).isNotNull();
        WorkRules.endTurn(world);

        assertThat(world.map().coverAt(tile)).isNull();
        assertThat(world.map().moveCost(tile)).isEqualTo(1);
        assertThat(world.units().job(worker)).isZero();
        assertThat(world.cities().shieldStock(near)).isEqualTo(10);
        assertThat(world.cities().shieldStock(far)).isZero();
        assertThat(world.cities().shieldStock(foreign)).isZero();
        assertThat(seen).containsExactly(tile, 0, near, 10);
        // Исходная карта не тронута: по ней можно начать другую партию.
        assertThat(map.coverAt(tile)).isNotNull();
        // Теперь луг: можно копать.
        assertThat(WorkRules.canWork(world, worker, Job.MINE)).isEqualTo(Work.NO_MOVES);
    }

    @Test
    void marshIsClearedWithoutShieldsWhileARoadIsBuiltAlongside() {
        int tile = at(20, 20);
        cover[tile] = MARSH;
        World world = world(CLEARING);
        int city = world.addCity(at(22, 20), 0, 1, "Home", true);
        int clearer = world.addUnit(WORKER, 0, tile);
        int builder = world.addUnit(WORKER, 0, tile);

        assertThat(WorkRules.canWork(world, clearer, Job.CLEAR_FOREST)).isEqualTo(Work.TERRAIN);
        assertThat(WorkRules.start(world, clearer, Job.CLEAR_WETLANDS)).isEqualTo(Work.OK);
        assertThat(WorkRules.start(world, builder, Job.ROAD)).isEqualTo(Work.OK);
        // Дорога в болоте — 6 на 2: шесть ходов; расчистка — 16 на 2: шестнадцать.
        for (int turn = 0; turn < 6; turn++) {
            WorkRules.endTurn(world);
        }
        assertThat(WorkRules.has(world, tile, Job.ROAD)).isTrue();
        assertThat(world.units().job(clearer)).isEqualTo(Job.CLEAR_WETLANDS.stored());
        for (int turn = 0; turn < 10; turn++) {
            WorkRules.endTurn(world);
        }
        assertThat(world.map().coverAt(tile)).isNull();
        assertThat(world.cities().shieldStock(city)).isZero();
        assertThat(WorkRules.has(world, tile, Job.ROAD)).isTrue();
    }
}
