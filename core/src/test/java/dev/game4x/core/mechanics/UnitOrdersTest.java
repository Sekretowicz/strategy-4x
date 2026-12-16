package dev.game4x.core.mechanics;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.UnitCommands.Join;
import dev.game4x.core.mechanics.UnitMovement.Move;
import dev.game4x.core.mechanics.UnitCommands.Pillage;
import dev.game4x.core.mechanics.WorkRules.Work;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Команды юнитов и их постоянные приказы: укрепиться, часовой, идти к клетке, тянуть дорогу, разорить, влиться. */
class UnitOrdersTest {

    private static final byte COAST = 1;
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final int WARRIOR = 0;
    private static final int WORKER = 1;
    private static final int HORSEMAN = 2;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitTags.TAG_PILLAGE), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(WorkRules.TAG_ROAD, WorkRules.TAG_MINE,
                    WorkRules.TAG_FORTRESS, UnitTags.TAG_JOINS_CITY), List.of(), List.of(), 1),
            new UnitDef("horseman", 30, 2, 1, 2, 3, Set.of(), List.of(), List.of()));
    private static final CivDef PLAIN = new CivDef("plain", "Plain", "Plain", "Nobody", Set.of(), List.of(), List.of());
    /** Числа Civ3: дорога 6 и крепость 16 базовых ходов, рабочий вкладывает 2; укрепление +25%, крепость +50%. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1,
            List.of(), 0, 240, 4, 50, 50,
            List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.MINE, 12, null), new JobDef(Job.FORTRESS, 16, null)),
            2, 3, 20).withFortification(25, 50);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final Pathfinder pathfinder = new Pathfinder(grid);
    private final Pathfinder.Scratch scratch = pathfinder.newScratch();

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none.clone(), new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, RULES, UNITS, List.<TechDef>of(), List.of(PLAIN, PLAIN));
    }

    @Test
    void fortifiedUnitDefendsBetterAndWaitsUntilItMoves() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(21, 21));
        int other = world.addUnit(WARRIOR, 0, at(10, 10));

        assertThat(CombatRules.defenseBonusPercent(world, at(20, 20), at(21, 21), warrior)).isEqualTo(10);
        assertThat(UnitOrders.fortify(world, warrior)).isTrue();
        assertThat(world.units().order(warrior)).isEqualTo(UnitOrder.FORTIFY.ordinal());
        assertThat(CombatRules.defenseBonusPercent(world, at(20, 20), at(21, 21), warrior)).isEqualTo(10 + 25);
        assertThat(MapSnapshot.of(world).units().unitOrder(warrior)).isEqualTo(UnitOrder.FORTIFY);
        // Укрепившегося «следующий юнит» не предлагает, и приказ переживает конец хода.
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(other);
        UnitTurn.endTurn(world, pathfinder, scratch);
        assertThat(world.units().order(warrior)).isEqualTo(UnitOrder.FORTIFY.ordinal());

        assertThat(UnitMovement.move(world, warrior, at(22, 22))).isEqualTo(Move.OK);
        assertThat(world.units().order(warrior)).isZero();
        assertThat(CombatRules.defenseBonusPercent(world, at(21, 21), at(22, 22), warrior)).isEqualTo(10);
        assertThat(UnitOrders.fortify(world, 99)).isFalse();
    }

    @Test
    void attackTakesTheUnitOutOfFortification() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        world.addUnit(WORKER, 1, at(21, 21));
        world.addUnit(WARRIOR, 1, at(21, 21));
        UnitOrders.fortify(world, warrior);

        CombatRules.attack(world, warrior, at(21, 21), new SplittableRandom(1));

        assertThat(world.units().exists(warrior) ? world.units().order(warrior) : 0).isZero();
    }

    @Test
    void sentryWakesWhenAStrangerComesNear() {
        World world = world();
        int sentry = world.addUnit(WARRIOR, 0, at(20, 20));
        int stranger = world.addUnit(WARRIOR, 1, at(26, 26));

        assertThat(UnitOrders.sentry(world, sentry)).isTrue();
        assertThat(CombatRules.defenseBonusPercent(world, at(21, 21), at(20, 20), sentry)).isEqualTo(10);
        UnitTurn.endTurn(world, pathfinder, scratch);
        assertThat(world.units().order(sentry)).isEqualTo(UnitOrder.SENTRY.ordinal());
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(World.NONE);

        world.setUnitTile(stranger, at(21, 21));
        UnitTurn.endTurn(world, pathfinder, scratch);
        assertThat(world.units().order(sentry)).isZero();
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(sentry);
    }

    @Test
    void goToCarriesOnTurnAfterTurnUntilTheUnitArrives() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int goal = at(32, 20);

        int[] path = UnitMovement.path(world, warrior, goal, pathfinder, scratch);
        assertThat(path).hasSize(7);
        assertThat(UnitMovement.turnsToReach(world, warrior, path)).isEqualTo(6);
        assertThat(UnitMovement.turnsToReach(world, world.addUnit(HORSEMAN, 1, at(20, 20)), path)).isEqualTo(3);
        assertThat(UnitMovement.turnsToReach(world, warrior, new int[] {at(20, 20)})).isEqualTo(1);

        assertThat(UnitOrders.goTo(world, warrior, goal, pathfinder, scratch)).isEqualTo(1);
        assertThat(world.units().tile(warrior)).isEqualTo(at(22, 20));
        assertThat(world.units().order(warrior)).isEqualTo(UnitOrder.GO_TO.ordinal());
        assertThat(MapSnapshot.of(world).units().unitGoal(warrior)).isEqualTo(goal);
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(World.NONE);

        UnitTurn.endTurn(world, pathfinder, scratch);
        assertThat(world.units().tile(warrior)).isEqualTo(at(24, 20));
        assertThat(world.units().moves(warrior)).isZero();
        for (int turn = 0; turn < 4; turn++) {
            assertThat(world.units().order(warrior)).isEqualTo(UnitOrder.GO_TO.ordinal());
            UnitTurn.endTurn(world);
        }
        assertThat(world.units().tile(warrior)).isEqualTo(goal);
        assertThat(world.units().order(warrior)).isZero();
        assertThat(world.units().goal(warrior)).isEqualTo(World.NONE);
    }

    /**
     * Юнит с приказом идти держится пути, проложенного при отдаче приказа, и не ищет его каждый ход; перекрытый
     * шаг — повод проложить путь заново, и юнит обходит преграду.
     */
    @Test
    void goToFollowsItsPathAndReroutesWhenBlocked() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(10, 20));
        int goal = at(20, 20);

        UnitOrders.goTo(world, warrior, goal, pathfinder, scratch);
        int[] path = world.units().path(warrior);
        assertThat(path).isNotNull();
        assertThat(path[0]).isEqualTo(at(10, 20));
        assertThat(path[path.length - 1]).isEqualTo(goal);
        assertThat(path[world.units().pathAt(warrior)]).isEqualTo(world.units().tile(warrior));
        // Следующий ход — по тому же пути, без нового поиска: массив тот же.
        UnitTurn.endTurn(world, pathfinder, scratch);
        assertThat(world.units().path(warrior)).isSameAs(path);
        assertThat(path[world.units().pathAt(warrior)]).isEqualTo(world.units().tile(warrior));

        // Чужой встал на следующую клетку пути: путь прокладывается заново, в обход.
        int blocked = path[world.units().pathAt(warrior) + 1];
        world.addUnit(WARRIOR, 1, blocked);
        UnitTurn.endTurn(world, pathfinder, scratch);
        assertThat(world.units().path(warrior)).isNotSameAs(path);
        assertThat(world.units().tile(warrior)).isNotEqualTo(blocked);
        for (int turn = 0; turn < 12 && world.units().order(warrior) == UnitOrder.GO_TO.ordinal(); turn++) {
            UnitTurn.endTurn(world, pathfinder, scratch);
        }
        assertThat(world.units().tile(warrior)).isEqualTo(goal);
        // Дошёл — приказа нет, и путь забыт.
        assertThat(world.units().order(warrior)).isZero();
        assertThat(world.units().path(warrior)).isNull();
    }

    @Test
    void goToWithNoWayIsDroppedAtOnce() {
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ground[tile] = grid.x(tile) >= 24 && grid.x(tile) <= 27 ? COAST : 0;
        }
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(UnitOrders.goTo(world, warrior, at(30, 20), pathfinder, scratch)).isZero();
        assertThat(world.units().order(warrior)).isZero();
        assertThat(world.units().tile(warrior)).isEqualTo(at(20, 20));
        // Приказ идти туда, где юнит уже стоит, выполнен сразу.
        assertThat(UnitOrders.goTo(world, warrior, at(20, 20), pathfinder, scratch)).isZero();
        assertThat(world.units().order(warrior)).isZero();
    }

    @Test
    void pillageTakesImprovementsOneByOneRoadLast() {
        World world = world();
        int tile = at(20, 20);
        world.setTileImprovements(tile, Job.ROAD.code() | Job.MINE.code());
        int warrior = world.addUnit(WARRIOR, 0, tile);
        int worker = world.addUnit(WORKER, 0, tile);

        assertThat(UnitCommands.pillage(world, worker)).isEqualTo(Pillage.CANNOT);
        assertThat(UnitCommands.pillage(world, warrior)).isEqualTo(Pillage.OK);
        assertThat(world.tileImprovements(tile)).isEqualTo(Job.ROAD.code());
        assertThat(world.units().moves(warrior)).isZero();
        assertThat(UnitCommands.pillage(world, warrior)).isEqualTo(Pillage.NO_MOVES);

        UnitTurn.endTurn(world);
        assertThat(UnitCommands.pillage(world, warrior)).isEqualTo(Pillage.OK);
        assertThat(world.tileImprovements(tile)).isZero();
        UnitTurn.endTurn(world);
        assertThat(UnitCommands.pillage(world, warrior)).isEqualTo(Pillage.NOTHING);
    }

    @Test
    void workerJoinsItsOwnCity() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Home");
        int outside = world.addUnit(WORKER, 0, at(24, 24));
        int foreign = world.addUnit(WORKER, 1, at(26, 26));
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int worker = world.addUnit(WORKER, 0, at(20, 20));
        int before = world.cities().population(city);

        assertThat(UnitCommands.canJoinCity(world, outside)).isEqualTo(Join.NO_CITY);
        assertThat(UnitCommands.canJoinCity(world, foreign)).isEqualTo(Join.NO_CITY);
        assertThat(UnitCommands.joinCity(world, warrior)).isEqualTo(Join.CANNOT);
        assertThat(UnitCommands.joinCity(world, worker)).isEqualTo(Join.OK);

        assertThat(world.units().exists(worker)).isFalse();
        assertThat(world.cities().population(city)).isEqualTo(before + 1);
        assertThat(CityWorkers.workingCitizens(world, city)).isEqualTo(before + 1);
    }

    @Test
    void cityStandsOnARoadThatPillageCannotTouch() {
        World world = world();
        CityFounding.found(world, 0, at(20, 20), "Home");
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(WorkRules.has(world, at(20, 20), Job.ROAD)).isTrue();
        assertThat(world.tileImprovements(at(20, 20))).isEqualTo(Job.ROAD.code());
        assertThat(MapSnapshot.of(world).hasImprovement(at(20, 20), Job.ROAD)).isTrue();
        assertThat(UnitCommands.pillage(world, warrior)).isEqualTo(Pillage.NOTHING);
        // Дорога города и дорога соседней клетки — один путь: шаг стоит мелкое очко.
        world.setTileImprovements(at(22, 20), Job.ROAD.code());
        assertThat(UnitMovement.stepCost(world, warrior, at(22, 20))).isEqualTo(1);
        assertThat(UnitMovement.stepCost(world, warrior, at(21, 21))).isEqualTo(world.moveScale());
    }

    @Test
    void roadToBuildsARoadOnEveryTileOfTheWay() {
        World world = world();
        // Посреди пути дорога уже есть: её рабочий проходит, не задерживаясь.
        world.setTileImprovements(at(24, 20), Job.ROAD.code());
        int worker = world.addUnit(WORKER, 0, at(20, 20));
        int goal = at(26, 20);

        assertThat(UnitOrders.route(world, world.addUnit(WARRIOR, 0, at(10, 10)), goal, Job.ROAD, pathfinder, scratch))
                .isEqualTo(Work.CANNOT);
        assertThat(UnitOrders.route(world, worker, goal, Job.ROAD, pathfinder, scratch)).isEqualTo(Work.OK);
        assertThat(world.units().order(worker)).isEqualTo(UnitOrder.ROUTE.ordinal());
        assertThat(world.units().job(worker)).isEqualTo(Job.ROAD.stored());
        assertThat(world.units().tile(worker)).isEqualTo(at(20, 20));

        int turns = 0;
        while (world.units().order(worker) != 0 && turns < 40) {
            UnitTurn.endTurn(world, pathfinder, scratch);
            turns++;
        }
        assertThat(world.units().tile(worker)).isEqualTo(goal);
        assertThat(world.units().job(worker)).isZero();
        for (int i = 20; i <= 26; i += 2) {
            assertThat(WorkRules.has(world, at(i, 20), Job.ROAD)).as("road at " + i).isTrue();
        }
        // Три клетки по три хода работы и ход на переход с готовой дороги на голую клетку.
        assertThat(turns).isBetween(9, 12);
    }

    @Test
    void playerTakesTheWorkerOffItsRoute() {
        World world = world();
        int worker = world.addUnit(WORKER, 0, at(20, 20));
        UnitOrders.route(world, worker, at(23, 23), Job.ROAD, pathfinder, scratch);

        UnitOrders.wake(world, worker);
        for (int turn = 0; turn < 4; turn++) {
            UnitTurn.endTurn(world, pathfinder, scratch);
        }
        // Начатую дорогу он достроил, но дальше не пошёл.
        assertThat(WorkRules.has(world, at(20, 20), Job.ROAD)).isTrue();
        assertThat(world.units().tile(worker)).isEqualTo(at(20, 20));
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(worker);
    }

    @Test
    void fortressShieldsThoseInsideAndLivesNextToAMine() {
        World world = world();
        int tile = at(20, 20);
        world.setTileImprovements(tile, Job.MINE.code());
        int worker = world.addUnit(WORKER, 0, tile);
        int warrior = world.addUnit(WARRIOR, 0, tile);

        assertThat(WorkRules.bonus(world, tile, Job.FORTRESS)).isZero();
        assertThat(WorkRules.start(world, worker, Job.FORTRESS)).isEqualTo(Work.OK);
        assertThat(WorkRules.turnsLeft(world, tile, Job.FORTRESS)).isEqualTo(8);
        for (int turn = 0; turn < 8; turn++) {
            UnitTurn.endTurn(world);
        }
        assertThat(world.tileImprovements(tile)).isEqualTo(Job.MINE.code() | Job.FORTRESS.code());
        assertThat(WorkRules.canWork(world, worker, Job.FORTRESS)).isEqualTo(Work.DONE);

        assertThat(CombatRules.defenseBonusPercent(world, at(21, 21), tile, warrior)).isEqualTo(10 + 50);
        UnitOrders.fortify(world, warrior);
        assertThat(CombatRules.defenseBonusPercent(world, at(21, 21), tile, warrior)).isEqualTo(10 + 50 + 25);
    }

    @Test
    void stackOrderTakesOwnUnitsThatCanStillMoveAndSameTypeNarrowsIt() {
        World world = world();
        int tile = at(20, 20);
        int warrior = world.addUnit(WARRIOR, 0, tile);
        int horseman = world.addUnit(HORSEMAN, 0, tile);
        int worker = world.addUnit(WORKER, 0, tile);
        int spent = world.addUnit(WARRIOR, 0, tile);
        int second = world.addUnit(WARRIOR, 0, tile);
        world.addUnit(WARRIOR, 1, at(30, 30));
        world.units().setMoves(spent, 0);
        UnitOrders.fortify(world, second);

        // Сам — первым; сходивший не идёт, укрепившийся идёт.
        assertThat(UnitOrders.stack(world, warrior, false)).containsExactly(warrior, horseman, worker, second);
        assertThat(UnitOrders.stack(world, warrior, true)).containsExactly(warrior, second);
        assertThat(UnitOrders.stack(world, spent, false)).isEmpty();
        // Перебор назад — те же юниты в обратном порядке: укрепившийся и сходивший пропущены.
        assertThat(UnitOrders.previousUnitToMove(world, 0, worker)).isEqualTo(horseman);
        assertThat(UnitOrders.previousUnitToMove(world, 0, warrior)).isEqualTo(worker);

        for (int unit : UnitOrders.stack(world, horseman, true)) {
            UnitOrders.goTo(world, unit, at(24, 20), pathfinder, scratch);
        }
        assertThat(world.units().tile(horseman)).isNotEqualTo(tile);
        assertThat(world.units().tile(warrior)).isEqualTo(tile);
    }
}
