package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.BuildingDef.Kind;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.UnitCommands.Upgrade;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Улучшение устаревших юнитов в своём городе за золото, как в Civ3. */
class UnitUpgradeTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final int BRONZE = 0;
    private static final int FEUDALISM = 1;
    private static final int OPTICS = 2;
    private static final List<TechDef> TECHS = List.of(new TechDef("bronze", "Bronze Working", 1, 0, List.of(), false),
            new TechDef("feudalism", "Feudalism", 1, 0, List.of(), false),
            new TechDef("optics", "Optics", 1, 0, List.of(), false));
    private static final Set<String> UPGRADES = Set.of(UnitTags.TAG_BUILDABLE, UnitTags.TAG_UPGRADES);
    private static final int WARRIOR = 0;
    private static final int SPEARMAN = 1;
    private static final int PIKEMAN = 2;
    private static final int GALLEY = 3;
    private static final int CARAVEL = 4;
    private static final int SETTLER = 5;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, UPGRADES, List.of("spearman"), List.of(), 0, null, Set.of()),
            new UnitDef("spearman", 20, 1, 2, 1, 4, UPGRADES, List.of("pikeman"), List.of(), 0, "bronze", Set.of()),
            new UnitDef("pikeman", 30, 1, 2, 1, 4, UPGRADES, List.of(), List.of(), 0, "feudalism", Set.of()),
            new UnitDef("galley", 30, 1, 1, 3, 3, Set.of(UnitTags.TAG_BUILDABLE, UnitTags.TAG_UPGRADES,
                    UnitTags.TAG_SEA), List.of("caravel"), List.of(), 0, null, Set.of()),
            new UnitDef("caravel", 40, 1, 2, 3, 3, Set.of(UnitTags.TAG_BUILDABLE, UnitTags.TAG_SEA), List.of(),
                    List.of(), 0, "optics", Set.of()),
            // Улучшаться не умеет, хотя цепочка есть.
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of("spearman"), List.of(),
                    0, null, Set.of()));
    private static final int BARRACKS = 0;
    private static final int HARBOR = 1;
    private static final int LEONARDO = 2;
    private static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("barracks", 30, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_VETERAN_LAND),
                    List.of()),
            new BuildingDef("harbor", 60, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_VETERAN_SEA),
                    List.of()),
            new BuildingDef("leonardo", "Leonardo's Workshop", Kind.WONDER, 400, 0, 3, null, null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_HALF_UPGRADE_COST), List.of()));
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50, List.of(), 2, 1, 20, 10, 6).withUpgradeCost(3);

    /** Вода — полоса по {@code x} от 18 до 22. */
    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] ground = new byte[grid.tileCount()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ground[tile] = (byte) (grid.x(tile) >= 18 && grid.x(tile) <= 22 ? 1 : 0);
        }
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()], Rivers.none(grid));
        return new World(map, RULES, UNITS, TECHS, Arrays.asList(new CivDef[2]), BUILDINGS);
    }

    @Test
    void warriorBecomesSpearmanForGoldInCityWithBarracks() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        int unit = world.addUnit(WARRIOR, 0, at(10, 10));
        world.players().learn(0, BRONZE);
        world.players().setPlayerGold(0, 100);
        UnitOrders.fortify(world, unit);

        assertThat(UnitCommands.canUpgrade(world, unit)).isEqualTo(Upgrade.NO_FACILITY);
        world.addBuilding(city, BARRACKS);
        assertThat(UnitCommands.upgradeTarget(world, unit)).isEqualTo(SPEARMAN);
        // Разница в цене — 10 щитов, по 3 золотых за щит.
        assertThat(UnitCommands.upgradeCost(world, unit, SPEARMAN)).isEqualTo(30);

        assertThat(UnitCommands.upgrade(world, unit)).isEqualTo(Upgrade.OK);

        assertThat(world.units().type(unit)).isEqualTo(SPEARMAN);
        assertThat(world.players().playerGold(0)).isEqualTo(70);
        assertThat(world.units().moves(unit)).isZero();
        assertThat(world.units().hitPoints(unit)).isEqualTo(4);
        assertThat(world.units().order(unit)).isEqualTo(UnitOrder.FORTIFY.ordinal());
        // Ход потрачен: второй раз — только на следующем ходу (и улучшаться пока не во что).
        assertThat(UnitCommands.canUpgrade(world, unit)).isEqualTo(Upgrade.NOT_OBSOLETE);
    }

    @Test
    void upgradeGoesThroughTheWholeChainToTheNewestAvailableType() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        world.addBuilding(city, BARRACKS);
        int unit = world.addUnit(WARRIOR, 0, at(10, 10));
        world.players().learn(0, BRONZE);
        world.players().learn(0, FEUDALISM);
        world.players().setPlayerGold(0, 100);

        assertThat(UnitCommands.upgradeTarget(world, unit)).isEqualTo(PIKEMAN);
        assertThat(UnitCommands.upgradeCost(world, unit, PIKEMAN)).isEqualTo(60);
        assertThat(UnitCommands.upgrade(world, unit)).isEqualTo(Upgrade.OK);
        assertThat(world.units().type(unit)).isEqualTo(PIKEMAN);
        assertThat(world.players().playerGold(0)).isEqualTo(40);
    }

    @Test
    void refusalChangesNothing() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        world.addBuilding(city, BARRACKS);
        int unit = world.addUnit(WARRIOR, 0, at(10, 10));
        int settler = world.addUnit(SETTLER, 0, at(10, 10));
        world.players().setPlayerGold(0, 29);

        assertThat(UnitCommands.upgrade(world, unit)).isEqualTo(Upgrade.NOT_OBSOLETE);
        world.players().learn(0, BRONZE);
        assertThat(UnitCommands.upgrade(world, unit)).isEqualTo(Upgrade.NO_GOLD);
        assertThat(UnitCommands.canUpgrade(world, settler)).isEqualTo(Upgrade.CANNOT);
        world.players().setPlayerGold(0, 30);
        world.units().setMoves(unit, 0);
        assertThat(UnitCommands.upgrade(world, unit)).isEqualTo(Upgrade.NO_MOVES);

        assertThat(world.units().type(unit)).isEqualTo(WARRIOR);
        assertThat(world.players().playerGold(0)).isEqualTo(30);
    }

    @Test
    void onlyInOwnCity() {
        World world = world();
        int city = CityFounding.found(world, 1, at(10, 10), "Foreign");
        world.addBuilding(city, BARRACKS);
        world.players().learn(0, BRONZE);
        world.players().setPlayerGold(0, 100);
        int field = world.addUnit(WARRIOR, 0, at(6, 10));

        assertThat(UnitCommands.canUpgrade(world, field)).isEqualTo(Upgrade.NO_CITY);
        assertThat(UnitCommands.upgradeTarget(world, field)).isEqualTo(World.NONE);
    }

    @Test
    void damageIsCarriedOverInHitPoints() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        world.addBuilding(city, BARRACKS);
        world.players().learn(0, BRONZE);
        world.players().setPlayerGold(0, 100);
        int unit = world.addUnit(WARRIOR, 0, at(10, 10));
        world.units().setHitPoints(unit, 1);

        UnitCommands.upgrade(world, unit);

        assertThat(world.units().hitPoints(unit)).isEqualTo(2);
    }

    @Test
    void leonardosWorkshopHalvesTheCost() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        world.addBuilding(city, BARRACKS);
        world.players().learn(0, BRONZE);
        int unit = world.addUnit(WARRIOR, 0, at(10, 10));
        int other = CityFounding.found(world, 0, at(4, 10), "Other");
        world.addBuilding(other, LEONARDO);

        assertThat(UnitCommands.upgradeCost(world, unit, SPEARMAN)).isEqualTo(15);
    }

    @Test
    void shipsNeedHarborNotBarracks() {
        World world = world();
        int port = CityFounding.found(world, 0, at(17, 11), "Port");
        world.addBuilding(port, BARRACKS);
        world.players().learn(0, OPTICS);
        world.players().setPlayerGold(0, 100);
        int galley = world.addUnit(GALLEY, 0, at(17, 11));

        assertThat(UnitCommands.canUpgrade(world, galley)).isEqualTo(Upgrade.NO_FACILITY);
        world.addBuilding(port, HARBOR);
        assertThat(UnitCommands.upgrade(world, galley)).isEqualTo(Upgrade.OK);
        assertThat(world.units().type(galley)).isEqualTo(CARAVEL);
        assertThat(world.players().playerGold(0)).isEqualTo(70);
    }
}
