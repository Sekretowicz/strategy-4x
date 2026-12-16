package dev.game4x.core.mechanics;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.UnitMovement.Move;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class UnitRulesTest {

    private static final byte GRASS = 0;
    private static final byte COAST = 1;
    private static final byte HILLS = 2;
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of()));
    private static final int WARRIOR = 0;
    private static final int HORSEMAN = 1;
    private static final int SETTLER = 2;
    private static final int GALLEY = 3;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("horseman", 30, 2, 1, 2, 3, Set.of(), List.of(), List.of()),
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(UnitTags.TAG_FOUNDS_CITY), List.of(), List.of()),
            new UnitDef("galley", 30, 1, 1, 3, 3, Set.of(UnitTags.TAG_SEA), List.of(), List.of()));
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final byte[] relief = new byte[grid.tileCount()];
    private final Pathfinder pathfinder = new Pathfinder(grid);
    private final Pathfinder.Scratch scratch = pathfinder.newScratch();

    UnitRulesTest() {
        Arrays.fill(relief, WorldMap.NONE);
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, RULES, UNITS, 2);
    }

    @Test
    void unitStepsToNeighbourAndSpendsMovement() {
        relief[at(22, 22)] = HILLS;
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int horseman = world.addUnit(HORSEMAN, 0, at(20, 20));

        assertThat(UnitMovement.canMove(world, warrior, at(24, 20))).isEqualTo(Move.NOT_ADJACENT);
        assertThat(UnitMovement.move(world, warrior, at(21, 21))).isEqualTo(Move.OK);
        assertThat(world.units().tile(warrior)).isEqualTo(at(21, 21));
        assertThat(world.units().moves(warrior)).isZero();
        assertThat(UnitMovement.move(world, warrior, at(20, 20))).isEqualTo(Move.NO_MOVES);
        assertThat(world.units().tile(warrior)).isEqualTo(at(21, 21));

        // Всадник: два очка — шаг по лугу и ещё шаг; на холмы уходят оба, но шаг всё равно делается.
        assertThat(UnitMovement.move(world, horseman, at(21, 21))).isEqualTo(Move.OK);
        assertThat(world.units().moves(horseman)).isEqualTo(1);
        assertThat(UnitMovement.move(world, horseman, at(22, 22))).isEqualTo(Move.OK);
        assertThat(world.units().moves(horseman)).isZero();

        UnitTurn.endTurn(world);
        assertThat(world.turn()).isEqualTo(2);
        assertThat(world.units().moves(warrior)).isEqualTo(1);
        assertThat(world.units().moves(horseman)).isEqualTo(2);
    }

    @Test
    void worldReportsEveryStepToItsListener() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        List<int[]> steps = new java.util.ArrayList<>();
        world.setEvents(new dev.game4x.core.world.WorldEvents() {
            @Override
            public void unitMoved(int unit, int from, int to) {
                steps.add(new int[] {unit, from, to});
            }
        });

        // Появление юнита и отказанный шаг — не перемещения.
        world.addUnit(HORSEMAN, 0, at(20, 20));
        assertThat(UnitMovement.move(world, warrior, at(24, 20))).isEqualTo(Move.NOT_ADJACENT);
        assertThat(steps).isEmpty();

        assertThat(UnitMovement.move(world, warrior, at(21, 21))).isEqualTo(Move.OK);
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0)).containsExactly(warrior, at(20, 20), at(21, 21));

        // Слушателя сняли — мир молчит.
        world.setEvents(null);
        UnitTurn.endTurn(world);
        assertThat(UnitMovement.move(world, warrior, at(20, 20))).isEqualTo(Move.OK);
        assertThat(steps).hasSize(1);
    }

    @Test
    void landUnitsStayOnLandShipsOnWater() {
        ground[at(22, 20)] = COAST;
        ground[at(24, 20)] = COAST;
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(21, 21));
        int galley = world.addUnit(GALLEY, 0, at(22, 20));

        assertThat(UnitMovement.canMove(world, warrior, at(22, 20))).isEqualTo(Move.TERRAIN);
        assertThat(UnitMovement.canMove(world, galley, at(21, 21))).isEqualTo(Move.TERRAIN);
        assertThat(UnitMovement.canMove(world, galley, at(24, 20))).isEqualTo(Move.OK);
        // В свой город на берегу корабль зайти может, в чужой — нет.
        CityFounding.found(world, 0, at(23, 21), "Port");
        CityFounding.found(world, 1, at(21, 19), "Rival");
        assertThat(UnitMovement.canMove(world, galley, at(23, 21))).isEqualTo(Move.OK);
        assertThat(UnitMovement.canMove(world, galley, at(21, 19))).isEqualTo(Move.FOREIGN);
    }

    @Test
    void foreignUnitsAndCitiesBlockTheWay() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        world.addUnit(WARRIOR, 1, at(21, 21));
        world.addUnit(WARRIOR, 0, at(19, 19));

        assertThat(UnitMovement.canMove(world, warrior, at(21, 21))).isEqualTo(Move.FOREIGN);
        // Со своими юнитами на одной клетке стоять можно: они складываются в стопку.
        assertThat(UnitMovement.move(world, warrior, at(19, 19))).isEqualTo(Move.OK);
        assertThat(world.units().firstAt(at(19, 19))).isNotEqualTo(warrior);
        assertThat(world.units().next(world.units().firstAt(at(19, 19)))).isEqualTo(warrior);
        assertThat(world.units().firstAt(at(20, 20))).isEqualTo(World.NONE);
    }

    @Test
    void unitWalksAlongShortestPathAsFarAsMovementAllows() {
        for (int y = 10; y <= 28; y += 2) {
            ground[at(24, y)] = COAST;
        }
        World world = world();
        int horseman = world.addUnit(HORSEMAN, 0, at(20, 20));

        int[] path = UnitMovement.path(world, horseman, at(28, 20), pathfinder, scratch);
        assertThat(path).startsWith(at(20, 20)).endsWith(at(28, 20));
        for (int tile : path) {
            assertThat(world.map().isWater(tile)).isFalse();
        }
        assertThat(UnitMovement.moveToward(world, horseman, at(28, 20), pathfinder, scratch)).isEqualTo(2);
        assertThat(world.units().tile(horseman)).isEqualTo(path[2]);
        assertThat(UnitMovement.moveToward(world, horseman, at(28, 20), pathfinder, scratch)).isZero();

        int turns = 1;
        while (world.units().tile(horseman) != at(28, 20) && turns < 30) {
            UnitTurn.endTurn(world);
            UnitMovement.moveToward(world, horseman, at(28, 20), pathfinder, scratch);
            turns++;
        }
        assertThat(world.units().tile(horseman)).isEqualTo(at(28, 20));
        assertThat(turns).isEqualTo((path.length - 1 + 1) / 2);
        // На воду пути нет вовсе.
        assertThat(UnitMovement.path(world, horseman, at(24, 20), pathfinder, scratch)).isEmpty();
    }

    @Test
    void settlerFoundsCityAndDisappears() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int settler = world.addUnit(SETTLER, 0, at(20, 20));

        assertThat(UnitCommands.foundCity(world, warrior, "No")).isEqualTo(World.NONE);
        int city = UnitCommands.foundCity(world, settler, "Home");
        assertThat(city).isZero();
        assertThat(world.cities().name(city)).isEqualTo("Home");
        assertThat(world.units().exists(settler)).isFalse();
        assertThat(world.units().exists(warrior)).isTrue();
        assertThat(world.units().firstAt(at(20, 20))).isEqualTo(warrior);
        assertThat(world.units().next(warrior)).isEqualTo(World.NONE);

        // Освободившийся номер достаётся следующему юниту; рядом с городом второй не основать.
        int second = world.addUnit(SETTLER, 0, at(21, 21));
        assertThat(second).isEqualTo(settler);
        assertThat(UnitCommands.canFoundCity(world, second)).isEqualTo(CityFounding.FoundCity.TOO_CLOSE);
        assertThat(UnitCommands.foundCity(world, second, "Near")).isEqualTo(World.NONE);
        assertThat(world.units().exists(second)).isTrue();
    }

    @Test
    void unitCanSkipTurnOrBeDisbanded() {
        World world = world();
        int first = world.addUnit(WARRIOR, 0, at(20, 20));
        int second = world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(UnitOrders.skipTurn(world, first)).isTrue();
        assertThat(world.units().moves(first)).isZero();
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(second);
        UnitTurn.endTurn(world);
        assertThat(world.units().moves(first)).isEqualTo(1);

        assertThat(UnitCommands.disband(world, first)).isTrue();
        assertThat(world.units().exists(first)).isFalse();
        assertThat(world.units().firstAt(at(20, 20))).isEqualTo(second);
        assertThat(UnitCommands.disband(world, first)).isFalse();
        assertThat(UnitOrders.skipTurn(world, first)).isFalse();
    }

    @Test
    void nextUnitToMoveSkipsThoseWhoAreDone() {
        World world = world();
        int first = world.addUnit(WARRIOR, 0, at(20, 20));
        int foreign = world.addUnit(WARRIOR, 1, at(30, 30));
        int second = world.addUnit(WARRIOR, 0, at(10, 10));

        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(first);
        assertThat(UnitOrders.nextUnitToMove(world, 0, first)).isEqualTo(second);
        assertThat(UnitOrders.nextUnitToMove(world, 0, second)).isEqualTo(first);
        UnitMovement.move(world, first, at(21, 21));
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(second);
        UnitMovement.move(world, second, at(11, 11));
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(World.NONE);
        assertThat(UnitOrders.nextUnitToMove(world, 1, World.NONE)).isEqualTo(foreign);
    }

    @Test
    void cityGrowsWhenFoodBoxIsFullAndShrinksWhenStarving() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "City");
        // Центр 2 еды и луг 2 еды против 2 еды на жителя: излишек 2 за ход, запас 20 — десять ходов.
        assertThat(CityYield.cityFoodSurplus(world, city)).isEqualTo(2);
        assertThat(CityWorkers.growthFood(world, city)).isEqualTo(20);
        for (int turn = 0; turn < 9; turn++) {
            UnitTurn.endTurn(world);
        }
        assertThat(world.cities().population(city)).isEqualTo(1);
        assertThat(world.cities().foodStock(city)).isEqualTo(18);
        UnitTurn.endTurn(world);
        assertThat(world.cities().population(city)).isEqualTo(2);
        assertThat(world.cities().foodStock(city)).isZero();
        assertThat(CityWorkers.workingCitizens(world, city)).isEqualTo(2);

        // Игрок снял жителей с клеток: еды не хватает, запас пуст — город теряет жителя.
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (world.tileWorker(tile) == city) {
                assertThat(CityWorkers.toggleWorker(world, city, tile)).isTrue();
            }
        }
        assertThat(CityYield.cityFoodSurplus(world, city)).isEqualTo(-2);
        UnitTurn.endTurn(world);
        assertThat(world.cities().population(city)).isEqualTo(1);
        // Последнего жителя город не теряет никогда.
        world.setTileWorker(world.cities().tile(city), World.NONE);
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (world.tileWorker(tile) == city) {
                CityWorkers.toggleWorker(world, city, tile);
            }
        }
        UnitTurn.endTurn(world);
        assertThat(world.cities().population(city)).isEqualTo(1);
    }

    @Test
    void playerMovesCitizensBetweenTilesByHand() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "City");
        int worked = -1;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            worked = world.tileWorker(tile) == city ? tile : worked;
        }
        int other = worked == at(21, 21) ? at(19, 19) : at(21, 21);

        // Все жители заняты: вторую клетку взять некем.
        assertThat(CityWorkers.toggleWorker(world, city, other)).isFalse();
        assertThat(CityWorkers.toggleWorker(world, city, worked)).isTrue();
        assertThat(CityWorkers.workingCitizens(world, city)).isZero();
        assertThat(CityWorkers.toggleWorker(world, city, other)).isTrue();
        assertThat(world.tileWorker(other)).isEqualTo(city);
        // Клетку вне территории города и клетку под самим городом обрабатывать нельзя.
        assertThat(CityWorkers.toggleWorker(world, city, other)).isTrue();
        assertThat(CityWorkers.toggleWorker(world, city, at(22, 22))).isFalse();
        assertThat(CityWorkers.toggleWorker(world, city, at(20, 20))).isFalse();
    }
}
