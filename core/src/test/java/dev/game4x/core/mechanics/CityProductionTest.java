package dev.game4x.core.mechanics;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.CityProduction.Build;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CityProductionTest {

    private static final byte COAST = 1;
    /** Равнина даёт щит: город из одного жителя собирает два щита за ход — центр и клетка. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final Set<String> BUILDABLE = Set.of(UnitRules.TAG_BUILDABLE);
    private static final int WORKER = 0;
    private static final int WARRIOR = 1;
    private static final int SETTLER = 2;
    private static final int GALLEY = 3;
    private static final int LEADER = 4;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("worker", 10, 0, 0, 1, 3, BUILDABLE, List.of(), List.of()),
            new UnitDef("warrior", 10, 1, 1, 1, 3, BUILDABLE, List.of(), List.of()),
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(UnitRules.TAG_BUILDABLE, UnitRules.TAG_FOUNDS_CITY),
                    List.of(), List.of(), 2),
            new UnitDef("galley", 30, 1, 1, 3, 3, Set.of(UnitRules.TAG_BUILDABLE, UnitRules.TAG_SEA),
                    List.of(), List.of()),
            new UnitDef("leader", 0, 0, 0, 1, 3, Set.of(), List.of(), List.of()));
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, RULES, UNITS, 2);
    }

    @Test
    void newCityBuildsCheapestDefenderAndThenTheNextOne() {
        World world = world();
        int city = CityFounding.found(world, 1, at(20, 20), "Town");

        assertThat(world.cities().build(city)).isEqualTo(WARRIOR);
        assertThat(CityYield.cityShields(world, city)).isEqualTo(2);
        assertThat(CityProduction.turnsToBuild(world, city)).isEqualTo(5);

        for (int turn = 0; turn < 4; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(world.cities().shieldStock(city)).isEqualTo(8);
        assertThat(world.units().firstAt(at(20, 20))).isEqualTo(World.NONE);
        assertThat(CityProduction.turnsToBuild(world, city)).isEqualTo(1);

        UnitRules.endTurn(world);
        int unit = world.units().firstAt(at(20, 20));
        assertThat(unit).isNotEqualTo(World.NONE);
        assertThat(world.units().type(unit)).isEqualTo(WARRIOR);
        assertThat(world.units().owner(unit)).isEqualTo(1);
        assertThat(world.units().moves(unit)).isEqualTo(1);
        assertThat(world.cities().shieldStock(city)).isZero();
        assertThat(world.cities().build(city)).isEqualTo(WARRIOR);
    }

    @Test
    void spareShieldsCarryOverToTheNextUnit() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        world.cities().setShieldStock(city, 9);

        UnitRules.endTurn(world);

        assertThat(world.units().firstAt(at(20, 20))).isNotEqualTo(World.NONE);
        assertThat(world.cities().shieldStock(city)).isEqualTo(1);
    }

    @Test
    void changingProductionKeepsShields() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        world.cities().setShieldStock(city, 6);

        assertThat(CityProduction.setProduction(world, city, WORKER)).isTrue();

        assertThat(world.cities().build(city)).isEqualTo(WORKER);
        assertThat(world.cities().shieldStock(city)).isEqualTo(6);
    }

    @Test
    void settlerWaitsUntilCityCanSpareCitizens() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        CityProduction.setProduction(world, city, SETTLER);
        world.cities().setShieldStock(city, 29);

        // Щитов хватает, но в городе один житель: поселенец ждёт, щиты сверх цены не копятся.
        UnitRules.endTurn(world);
        UnitRules.endTurn(world);
        assertThat(world.units().firstAt(at(20, 20))).isEqualTo(World.NONE);
        assertThat(world.cities().shieldStock(city)).isEqualTo(30);

        world.cities().setPopulation(city, 3);
        CityWorkers.assignWorkers(world, city);
        world.cities().setFoodStock(city, 0);
        UnitRules.endTurn(world);

        int unit = world.units().firstAt(at(20, 20));
        assertThat(world.units().type(unit)).isEqualTo(SETTLER);
        assertThat(world.cities().population(city)).isEqualTo(1);
        assertThat(CityWorkers.workingCitizens(world, city)).isEqualTo(1);
    }

    @Test
    void shipsNeedWaterAndUnmarkedTypesAreNotBuilt() {
        ground[at(24, 20)] = COAST;
        World world = world();
        int inland = CityFounding.found(world, 0, at(16, 20), "Inland");
        int port = CityFounding.found(world, 0, at(23, 21), "Port");

        assertThat(CityProduction.canBuild(world, inland, GALLEY)).isEqualTo(Build.NEEDS_COAST);
        assertThat(CityProduction.canBuild(world, port, GALLEY)).isEqualTo(Build.OK);
        assertThat(CityProduction.canBuild(world, port, LEADER)).isEqualTo(Build.NOT_BUILDABLE);
        assertThat(CityProduction.canBuild(world, port, 99)).isEqualTo(Build.UNKNOWN_TYPE);
        assertThat(CityProduction.canBuild(world, 7, WARRIOR)).isEqualTo(Build.NO_CITY);

        assertThat(CityProduction.setProduction(world, inland, GALLEY)).isFalse();
        assertThat(world.cities().build(inland)).isEqualTo(WARRIOR);
    }

    @Test
    void obsoleteUnitGivesWayToItsUpgrade() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        // Воин улучшается в мечника, мечник — в мушкетёра, которого строить пока нельзя (нет метки).
        List<UnitDef> chain = List.of(
                new UnitDef("warrior", 10, 1, 1, 1, 3, BUILDABLE, List.of("swordsman"), List.of()),
                new UnitDef("swordsman", 30, 3, 2, 1, 3, BUILDABLE, List.of("musketman"), List.of()),
                new UnitDef("musketman", 60, 2, 4, 1, 3, Set.of(), List.of(), List.of()),
                new UnitDef("worker", 10, 0, 0, 1, 3, BUILDABLE, List.of(), List.of()));
        World world = new World(map, RULES, chain, 1);
        int city = CityFounding.found(world, 0, at(20, 20), "Town");

        assertThat(CityProduction.canBuild(world, city, 0)).isEqualTo(Build.OBSOLETE);
        assertThat(CityProduction.canBuild(world, city, 1)).isEqualTo(Build.OK);
        assertThat(CityProduction.canBuild(world, city, 2)).isEqualTo(Build.NOT_BUILDABLE);
        // Город сам берётся за лучшего защитника из доступных.
        assertThat(world.cities().build(city)).isEqualTo(1);
        assertThat(CityProduction.setProduction(world, city, 0)).isFalse();
    }

    @Test
    void cityWithNothingToBuildStaysIdle() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        World world = new World(map, RULES, List.of(UNITS.get(LEADER)), 1);
        int city = CityFounding.found(world, 0, at(20, 20), "Town");

        UnitRules.endTurn(world);

        assertThat(world.cities().build(city)).isEqualTo(World.NONE);
        assertThat(world.cities().shieldStock(city)).isZero();
        assertThat(CityProduction.turnsToBuild(world, city)).isEqualTo(-1);
    }

    @Test
    void snapshotShowsProduction() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        world.cities().setShieldStock(city, 4);

        MapSnapshot snapshot = MapSnapshot.of(world);

        assertThat(snapshot.cities().cityBuild(city)).isEqualTo(WARRIOR);
        assertThat(snapshot.cities().cityShieldStock(city)).isEqualTo(4);
        assertThat(snapshot.cities().cityBuildTurns(city)).isEqualTo(3);
        assertThat(snapshot.cities().cityCanBuild(city, SETTLER)).isTrue();
        assertThat(snapshot.cities().cityCanBuild(city, GALLEY)).isFalse();
        assertThat(snapshot.cities().cityCanBuild(city, LEADER)).isFalse();
    }

    /**
     * Юнит с нужным ресурсом строится, только когда ресурс дошёл до города; без ресурса прежний тип не устаревает —
     * город строит воина, пока нет железа для легионера.
     */
    @Test
    void unitNeedsItsResourceInTheCity() {
        List<UnitDef> units = List.of(
                new UnitDef("warrior", 10, 1, 1, 1, 3, BUILDABLE, List.of("legionary"), List.of()),
                new UnitDef("legionary", 30, 3, 2, 1, 3, BUILDABLE, List.of(), List.of(), 0, null, null, 0, 0, 0, 0,
                        0, 0, 0, List.of("iron")));
        List<ResourceDef> resources = List.of(
                new ResourceDef("iron", "Iron", ResourceDef.Kind.STRATEGIC, 0, 0, 0, 0, Set.of()));
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        byte[] placed = none.clone();
        WorldMap bare = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()], Rivers.none(grid));
        World without = new World(bare.withResources(resources, placed), RULES, units, 2);
        int city = CityFounding.found(without, 1, at(20, 20), "Town");

        assertThat(CityProduction.canBuild(without, city, 1)).isEqualTo(Build.NEEDS_RESOURCE);
        assertThat(CityProduction.canBuild(without, city, 0)).isEqualTo(Build.OK);
        assertThat(CityProduction.setProduction(without, city, 1)).isFalse();

        // Железо под самим городом: город — сам себе дорога, ресурс в его сети.
        placed[at(20, 20)] = 0;
        World with = new World(bare.withResources(resources, placed), RULES, units, 2);
        int other = CityFounding.found(with, 1, at(20, 20), "Town");

        assertThat(CityProduction.canBuild(with, other, 1)).isEqualTo(Build.OK);
        assertThat(CityProduction.canBuild(with, other, 0)).isEqualTo(Build.OBSOLETE);
    }
}
