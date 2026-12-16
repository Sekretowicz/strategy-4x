package dev.game4x.core.mechanics;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CombatRules.Attack;
import dev.game4x.core.mechanics.TransportRules.Board;
import dev.game4x.core.mechanics.UnitMovement.Move;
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

/** Перевозка по морю: посадка, плавание с грузом, высадка, гибель груза, нападение с борта. */
class TransportRulesTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final int WARRIOR = 0;
    private static final int MARINE = 1;
    private static final int GALLEY = 2;
    private static final int FRIGATE = 3;
    private static final int SPEARMAN = 4;
    private static final Set<String> SEA = Set.of(UnitTags.TAG_SEA);
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("marine", 60, 30, 5, 1, 3, Set.of(UnitTags.TAG_AMPHIBIOUS), List.of(), List.of()),
            new UnitDef("galley", 30, 1, 1, 3, 3, SEA, List.of(), List.of(), 0, null, null, 2),
            new UnitDef("frigate", 60, 30, 2, 4, 3, SEA, List.of(), List.of()),
            new UnitDef("spearman", 20, 1, 9, 1, 3, Set.of(), List.of(), List.of()));
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1);

    /** Западный материк — левее этого столбца, восточный — с {@link #EAST}; между ними море. */
    private static final int WEST = 16;
    private static final int EAST = 24;

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] ground = new byte[grid.tileCount()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ground[tile] = (byte) (grid.x(tile) >= WEST && grid.x(tile) < EAST ? 1 : 0);
        }
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none.clone(), new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, RULES, UNITS, 2);
    }

    @Test
    void landUnitBoardsOwnShipWithRoomByStepping() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(15, 21));
        int stranger = world.addUnit(WARRIOR, 1, at(15, 19));
        assertThat(UnitMovement.canMove(world, warrior, at(16, 20))).isEqualTo(Move.TERRAIN);

        int galley = world.addUnit(GALLEY, 0, at(16, 20));
        assertThat(UnitMovement.canMove(world, warrior, at(16, 20))).isEqualTo(Move.OK);
        // На чужой корабль не садятся.
        assertThat(UnitMovement.canMove(world, stranger, at(16, 20))).isNotEqualTo(Move.OK);

        assertThat(UnitMovement.move(world, warrior, at(16, 20))).isEqualTo(Move.OK);
        assertThat(world.units().tile(warrior)).isEqualTo(at(16, 20));
        assertThat(world.units().carrier(warrior)).isEqualTo(galley);
        assertThat(world.units().cargoCount(galley)).isEqualTo(1);
        assertThat(TransportRules.freeSpace(world, galley)).isEqualTo(1);
        // Посадка стоит одно очко, севший без приказа ждёт — его везут.
        assertThat(world.units().moves(warrior)).isZero();
        assertThat(world.units().order(warrior)).isEqualTo(UnitOrder.SENTRY.ordinal());
        assertThat(UnitOrders.nextUnitToMove(world, 0, World.NONE)).isEqualTo(galley);
        assertThat(MapSnapshot.of(world).units().unitCarrier(warrior)).isEqualTo(galley);
    }

    @Test
    void fullShipTakesNobodyElse() {
        World world = world();
        int galley = world.addUnit(GALLEY, 0, at(16, 20));
        int first = world.addUnit(WARRIOR, 0, at(15, 21));
        int second = world.addUnit(WARRIOR, 0, at(15, 21));
        int third = world.addUnit(WARRIOR, 0, at(15, 21));
        assertThat(UnitMovement.move(world, first, at(16, 20))).isEqualTo(Move.OK);
        assertThat(UnitMovement.move(world, second, at(16, 20))).isEqualTo(Move.OK);

        assertThat(TransportRules.freeSpace(world, galley)).isZero();
        assertThat(UnitMovement.canMove(world, third, at(16, 20))).isEqualTo(Move.TERRAIN);
        // Второй корабль на той же клетке берёт следующего.
        int second2 = world.addUnit(GALLEY, 0, at(16, 20));
        assertThat(UnitMovement.move(world, third, at(16, 20))).isEqualTo(Move.OK);
        assertThat(world.units().carrier(third)).isEqualTo(second2);
    }

    @Test
    void cargoSailsWithShipAndLandsOnTheOtherShore() {
        World world = world();
        int galley = world.addUnit(GALLEY, 0, at(16, 20));
        int warrior = world.addUnit(WARRIOR, 0, at(15, 21));
        UnitMovement.move(world, warrior, at(16, 20));
        UnitTurn.endTurn(world);
        int cargoMoves = world.units().moves(warrior);

        Pathfinder pathfinder = new Pathfinder(grid);
        assertThat(UnitMovement.moveToward(world, galley, at(22, 20), pathfinder, pathfinder.newScratch())).isEqualTo(3);
        assertThat(world.units().tile(galley)).isEqualTo(at(22, 20));
        assertThat(world.units().tile(warrior)).isEqualTo(at(22, 20));
        assertThat(world.units().carrier(warrior)).isEqualTo(galley);
        assertThat(world.units().moves(warrior)).isEqualTo(cargoMoves);

        // Высадка — обычный шаг на сушу; с корабля юнит сходит.
        assertThat(UnitMovement.move(world, warrior, at(24, 20))).isEqualTo(Move.OK);
        assertThat(world.units().tile(warrior)).isEqualTo(at(24, 20));
        assertThat(world.units().carrier(warrior)).isEqualTo(World.NONE);
        assertThat(world.units().cargoCount(galley)).isZero();
        assertThat(world.units().tile(galley)).isEqualTo(at(22, 20));
    }

    @Test
    void cargoDoesNotDefendAndSinksWithTheShip() {
        World world = world();
        int galley = world.addUnit(GALLEY, 0, at(18, 20));
        int spearman = world.addUnit(SPEARMAN, 0, at(18, 20));
        world.units().setCarrier(spearman, galley);
        int frigate = world.addUnit(FRIGATE, 1, at(20, 20));

        // Копейщик сильнее галеры, но в море отвечает корабль.
        assertThat(CombatRules.defender(world, frigate, at(18, 20))).isEqualTo(galley);
        assertThat(CombatRules.defensePower(world, at(18, 20)))
                .isEqualTo(world.units().hitPoints(galley) * UNITS.get(GALLEY).defense());

        assertThat(CombatRules.attack(world, frigate, at(18, 20), new SplittableRandom(1))).isEqualTo(Attack.OK);
        assertThat(world.units().exists(galley)).isFalse();
        assertThat(world.units().exists(spearman)).isFalse();
        assertThat(world.units().firstAt(at(18, 20))).isEqualTo(frigate);
    }

    @Test
    void onlyAmphibiousUnitsAttackFromShip() {
        World world = world();
        int galley = world.addUnit(GALLEY, 0, at(22, 20));
        int warrior = world.addUnit(WARRIOR, 0, at(22, 20));
        int marine = world.addUnit(MARINE, 0, at(22, 20));
        world.units().setCarrier(warrior, galley);
        world.units().setCarrier(marine, galley);
        int enemy = world.addUnit(WARRIOR, 1, at(24, 20));

        assertThat(CombatRules.canAttack(world, warrior, at(24, 20))).isEqualTo(Attack.FROM_SHIP);
        assertThat(CombatRules.attack(world, warrior, at(24, 20), new SplittableRandom(1)))
                .isEqualTo(Attack.FROM_SHIP);
        assertThat(world.units().exists(enemy)).isTrue();
        assertThat(CombatRules.canAttack(world, marine, at(24, 20))).isEqualTo(Attack.OK);

        assertThat(CombatRules.attack(world, marine, at(24, 20), new SplittableRandom(1))).isEqualTo(Attack.OK);
        assertThat(world.units().exists(enemy)).isFalse();
        // Победитель сходит на опустевший берег.
        assertThat(world.units().tile(marine)).isEqualTo(at(24, 20));
        assertThat(world.units().carrier(marine)).isEqualTo(World.NONE);
        assertThat(world.units().carrier(warrior)).isEqualTo(galley);
    }

    @Test
    void landedUnitAttacksAsUsual() {
        World world = world();
        int galley = world.addUnit(GALLEY, 0, at(22, 20));
        int warrior = world.addUnit(WARRIOR, 0, at(22, 20));
        world.units().setCarrier(warrior, galley);
        world.addUnit(WARRIOR, 1, at(26, 20));
        UnitMovement.move(world, warrior, at(24, 20));
        UnitTurn.endTurn(world);

        assertThat(CombatRules.canAttack(world, warrior, at(26, 20))).isEqualTo(Attack.OK);
    }

    @Test
    void boardingAndUnloadingInPort() {
        World world = world();
        int city = CityFounding.place(world, 0, at(15, 21), 1, "Port", true);
        int galley = world.addUnit(GALLEY, 0, at(15, 21));
        int warrior = world.addUnit(WARRIOR, 0, at(15, 21));
        int frigate = world.addUnit(FRIGATE, 0, at(15, 21));
        int stranger = world.addUnit(WARRIOR, 1, at(10, 20));

        assertThat(TransportRules.canBoard(world, warrior, frigate)).isEqualTo(Board.CANNOT);
        assertThat(TransportRules.canBoard(world, stranger, galley)).isEqualTo(Board.FOREIGN);
        assertThat(TransportRules.canUnload(world, warrior)).isEqualTo(Board.ALREADY);
        assertThat(TransportRules.board(world, warrior, galley)).isEqualTo(Board.OK);
        assertThat(TransportRules.canBoard(world, warrior, galley)).isEqualTo(Board.ALREADY);
        // Посадка в порту ничего не стоит.
        assertThat(world.units().moves(warrior)).isEqualTo(world.moveScale());

        // В порту груз — часть гарнизона: корабль погибнет — груз останется в городе.
        assertThat(world.cityAt(world.units().tile(warrior))).isEqualTo(city);
        assertThat(TransportRules.unload(world, warrior)).isEqualTo(Board.OK);
        assertThat(world.units().carrier(warrior)).isEqualTo(World.NONE);
        TransportRules.board(world, warrior, galley);
        UnitCommands.disband(world, galley);
        assertThat(world.units().exists(warrior)).isTrue();
        assertThat(world.units().carrier(warrior)).isEqualTo(World.NONE);

        // Корабль уходит из порта с грузом; в море сойти можно только шагом на сушу.
        int second = world.addUnit(GALLEY, 0, at(15, 21));
        TransportRules.board(world, warrior, second);
        assertThat(UnitMovement.move(world, second, at(16, 20))).isEqualTo(Move.OK);
        assertThat(world.units().tile(warrior)).isEqualTo(at(16, 20));
        assertThat(TransportRules.unload(world, warrior)).isEqualTo(Board.NOT_IN_PORT);
        assertThat(TransportRules.board(world, warrior, frigate)).isEqualTo(Board.CANNOT);
    }

    @Test
    void portBoardingNeedsCityAndRoom() {
        World world = world();
        int galley = world.addUnit(GALLEY, 0, at(16, 20));
        int warrior = world.addUnit(WARRIOR, 0, at(15, 21));
        assertThat(TransportRules.canBoard(world, warrior, galley)).isEqualTo(Board.NOT_HERE);

        CityFounding.place(world, 0, at(15, 21), 1, "Port", true);
        UnitMovement.move(world, galley, at(15, 21));
        world.addUnit(WARRIOR, 0, at(15, 21));
        for (int unit = world.units().firstAt(at(15, 21)); unit != World.NONE; unit = world.units().next(unit)) {
            if (unit != galley && unit != warrior) {
                TransportRules.board(world, unit, galley);
            }
        }
        int third = world.addUnit(WARRIOR, 0, at(15, 21));
        TransportRules.board(world, third, galley);
        assertThat(TransportRules.canBoard(world, warrior, galley)).isEqualTo(Board.FULL);
    }

    @Test
    void barbariansDoNotBoardYet() {
        World world = world();
        int barbarians = world.barbarianPlayer();
        world.addUnit(GALLEY, barbarians, at(16, 20));
        int raider = world.addUnit(WARRIOR, barbarians, at(15, 21));
        assertThat(UnitMovement.canMove(world, raider, at(16, 20))).isEqualTo(Move.TERRAIN);
    }

    @Test
    void goToOrderSurvivesBoarding() {
        World world = world();
        world.addUnit(GALLEY, 0, at(16, 20));
        int warrior = world.addUnit(WARRIOR, 0, at(15, 21));
        world.units().setOrder(warrior, UnitOrder.GO_TO.ordinal(), at(30, 20), 0);
        UnitMovement.move(world, warrior, at(16, 20));
        assertThat(world.units().order(warrior)).isEqualTo(UnitOrder.GO_TO.ordinal());
    }
}
