package dev.game4x.core.mechanics;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Аэродром и авиация: рабочий строит базу, самолёт стоит только на базах и перелетает между ними. */
class AirRulesTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final int WORKER = 0;
    private static final int FIGHTER = 1;
    private static final int WARRIOR = 2;
    private static final int CARRIER = 3;
    private static final int GALLEY = 4;
    /** Полоса моря между этими столбцами. */
    private static final int SEA_FROM = 28;
    private static final int SEA_TO = 36;
    /** Истребитель с радиусом 4 перелетает на 12 клеток. */
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(UnitTags.TAG_BUILDABLE, WorkRules.TAG_AIRFIELD,
                    WorkRules.TAG_ROAD), List.of(), List.of()),
            new UnitDef("fighter", 80, 4, 2, 1, 3, Set.of(UnitTags.TAG_BUILDABLE, UnitTags.TAG_AIR), List.of(),
                    List.of(), 0, null, null, 0, 4, 12),
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of(), List.of()),
            // Авианосец на один самолёт и галера на двух сухопутных.
            new UnitDef("carrier", 180, 1, 8, 4, 3, Set.of(UnitTags.TAG_SEA, TransportRules.TAG_CARRIES_AIR),
                    List.of(), List.of(), 0, null, null, 1),
            new UnitDef("galley", 30, 1, 1, 3, 3, Set.of(UnitTags.TAG_SEA), List.of(), List.of(), 0, null, null, 2));
    /** Аэродром строится за один ход рабочего, как в правилах Conquests. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50,
            List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.AIRFIELD, 1, null)), 2, 1, 20, 10, 6);

    private final DiamondGrid grid = new DiamondGrid(60, 60, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        byte[] ground = new byte[grid.tileCount()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ground[tile] = (byte) (grid.x(tile) >= SEA_FROM && grid.x(tile) < SEA_TO ? 1 : 0);
        }
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none,
                new byte[grid.tileCount()], Rivers.none(grid));
        World world = new World(map, RULES, UNITS, List.of(), Arrays.asList(new CivDef[2]), List.of());
        CityFounding.place(world, 0, at(10, 10), 3, "Home", true);
        CityFounding.place(world, 1, at(50, 50), 3, "Rival", true);
        return world;
    }

    @Test
    void workerBuildsAnAirfieldAndStaysInIt() {
        World world = world();
        int worker = world.addUnit(WORKER, 0, at(20, 10));

        assertThat(WorkRules.canWork(world, worker, Job.AIRFIELD)).isEqualTo(WorkRules.Work.OK);
        WorkRules.start(world, worker, Job.AIRFIELD);
        UnitTurn.endTurn(world);

        assertThat(WorkRules.has(world, at(20, 10), Job.AIRFIELD)).isTrue();
        assertThat(world.units().exists(worker)).isFalse();
        assertThat(AirRules.base(world, 0, at(20, 10))).isTrue();
        assertThat(AirRules.base(world, 1, at(20, 10))).isTrue();
    }

    @Test
    void airfieldIsNotBuiltOnForeignLandOrInACity() {
        World world = world();
        int abroad = world.addUnit(WORKER, 0, at(50, 48));
        int home = world.addUnit(WORKER, 0, at(10, 10));

        assertThat(world.tileOwner(at(50, 48))).isEqualTo(1);
        assertThat(WorkRules.canWork(world, abroad, Job.AIRFIELD)).isEqualTo(WorkRules.Work.FOREIGN);
        assertThat(WorkRules.canWork(world, home, Job.AIRFIELD)).isEqualTo(WorkRules.Work.TERRAIN);
    }

    @Test
    void planeStandsOnlyOnBasesAndDoesNotWalk() {
        World world = world();
        int fighter = world.addUnit(FIGHTER, 0, at(10, 10));

        // Соседняя клетка — не база: шагнуть туда самолёт не может.
        assertThat(UnitMovement.canMove(world, fighter, at(11, 11))).isEqualTo(UnitMovement.Move.TERRAIN);
        assertThat(AirRules.base(world, 0, at(10, 10))).isTrue();
        assertThat(AirRules.base(world, 0, at(50, 50))).isFalse();
        assertThat(AirRules.base(world, 0, at(20, 10))).isFalse();
    }

    @Test
    void planeRebasesToAnAirfieldWithinThreeRanges() {
        World world = world();
        int fighter = world.addUnit(FIGHTER, 0, at(10, 10));
        world.setTileImprovements(at(20, 10), Job.AIRFIELD.code());
        world.setTileImprovements(at(40, 10), Job.AIRFIELD.code());

        assertThat(AirRules.canRebase(world, fighter, at(10, 10))).isEqualTo(AirRules.Rebase.HERE);
        assertThat(AirRules.canRebase(world, fighter, at(22, 10))).isEqualTo(AirRules.Rebase.NO_BASE);
        assertThat(AirRules.canRebase(world, fighter, at(40, 10))).isEqualTo(AirRules.Rebase.TOO_FAR);
        assertThat(AirRules.rebase(world, fighter, at(20, 10))).isEqualTo(AirRules.Rebase.OK);

        assertThat(world.units().tile(fighter)).isEqualTo(at(20, 10));
        assertThat(world.units().firstAt(at(20, 10))).isEqualTo(fighter);
        // За ход — один перелёт.
        assertThat(AirRules.canRebase(world, fighter, at(10, 10))).isEqualTo(AirRules.Rebase.NO_MOVES);
        assertThat(AirRules.canRebase(world, world.addUnit(WARRIOR, 0, at(10, 10)), at(20, 10)))
                .isEqualTo(AirRules.Rebase.NOT_AIR);
    }

    @Test
    void airfieldInForeignBordersOrUnderForeignUnitsIsNoBase() {
        World world = world();
        world.setTileImprovements(at(50, 48), Job.AIRFIELD.code());
        world.setTileImprovements(at(20, 10), Job.AIRFIELD.code());
        world.addUnit(WARRIOR, 1, at(20, 10));

        // В чужих границах базой владеет хозяин земли; на ничьей клетке — тот, чьи юниты её заняли.
        assertThat(AirRules.base(world, 0, at(50, 48))).isFalse();
        assertThat(AirRules.base(world, 1, at(50, 48))).isTrue();
        assertThat(AirRules.base(world, 0, at(20, 10))).isFalse();
        assertThat(AirRules.base(world, 1, at(20, 10))).isTrue();
    }

    @Test
    void planeLandsOnOwnCarrierWithRoomAndSailsWithIt() {
        World world = world();
        int fighter = world.addUnit(FIGHTER, 0, at(10, 10));
        int second = world.addUnit(FIGHTER, 0, at(10, 10));
        int carrier = world.addUnit(CARRIER, 0, at(30, 10));
        world.addUnit(CARRIER, 1, at(30, 14));

        // На чужой авианосец и на пустую воду не сесть.
        assertThat(AirRules.canRebase(world, fighter, at(30, 14))).isEqualTo(AirRules.Rebase.NO_BASE);
        assertThat(AirRules.canRebase(world, fighter, at(30, 12))).isEqualTo(AirRules.Rebase.NO_BASE);
        assertThat(AirRules.rebase(world, fighter, at(30, 10))).isEqualTo(AirRules.Rebase.OK);
        assertThat(world.units().carrier(fighter)).isEqualTo(carrier);
        assertThat(UnitMovement.canStand(world, fighter, at(30, 10))).isEqualTo(UnitMovement.Move.OK);
        // Палуба на один самолёт занята.
        assertThat(AirRules.canRebase(world, second, at(30, 10))).isEqualTo(AirRules.Rebase.NO_BASE);

        assertThat(UnitMovement.move(world, carrier, at(31, 11))).isEqualTo(UnitMovement.Move.OK);
        assertThat(world.units().tile(fighter)).isEqualTo(at(31, 11));

        // Со следующего хода самолёт улетает с палубы на базу и освобождает место.
        UnitTurn.endTurn(world);
        assertThat(AirRules.rebase(world, fighter, at(10, 10))).isEqualTo(AirRules.Rebase.OK);
        assertThat(world.units().carrier(fighter)).isEqualTo(World.NONE);
        assertThat(TransportRules.hangarSpace(world, carrier)).isEqualTo(1);
    }

    @Test
    void carrierTakesNoTroopsAndTransportTakesNoPlanes() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(27, 11));
        int fighter = world.addUnit(FIGHTER, 0, at(10, 10));
        world.addUnit(CARRIER, 0, at(28, 10));
        world.addUnit(GALLEY, 0, at(30, 10));

        assertThat(UnitMovement.canMove(world, warrior, at(28, 10))).isEqualTo(UnitMovement.Move.TERRAIN);
        assertThat(AirRules.canRebase(world, fighter, at(30, 10))).isEqualTo(AirRules.Rebase.NO_BASE);
    }

    @Test
    void planesGoDownWithTheirCarrier() {
        World world = world();
        int fighter = world.addUnit(FIGHTER, 0, at(10, 10));
        int carrier = world.addUnit(CARRIER, 0, at(30, 10));
        AirRules.rebase(world, fighter, at(30, 10));

        world.removeUnit(carrier);

        assertThat(world.units().exists(fighter)).isFalse();
    }
}
