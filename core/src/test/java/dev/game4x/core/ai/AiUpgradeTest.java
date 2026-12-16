package dev.game4x.core.ai;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.BuildingDef.Kind;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.UnitCommands;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.mechanics.UnitTurn;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** ИИ улучшает устаревшие юниты, если стройку при его форме правления не ускоряют золотом. */
class AiUpgradeTest {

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
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50, List.of(), 2, 1, 20, 10, 6).withUpgradeCost(3)
            .withGovernments(List.of(new GovernmentDef("despotism", "Despotism", null, GovernmentDef.Hurry.LABOR, 2, true,
                    false), new GovernmentDef("monarchy", "Monarchy", null, GovernmentDef.Hurry.GOLD, 3, false, false)), 2);
    private static final int MONARCHY = 1;

    /** Вода — полоса по {@code x} от 18 до 22. */
    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private final Pathfinder pathfinder = new Pathfinder(grid);
    private final Pathfinder.Scratch scratch = pathfinder.newScratch();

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
    void upgradesEveryUnitItCanAffordUnderLaborHurry() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        world.addBuilding(city, BARRACKS);
        world.players().learn(0, BRONZE);
        int first = world.addUnit(WARRIOR, 0, at(10, 10));
        int second = world.addUnit(WARRIOR, 0, at(10, 10));
        int third = world.addUnit(WARRIOR, 0, at(10, 10));
        int field = world.addUnit(WARRIOR, 0, at(4, 10));
        world.players().setPlayerGold(0, 65);

        AiPlayer.upgrade(world, 0);

        // По 30 золотых: на двоих хватило, на третьего — уже нет, казна в минус не уходит.
        assertThat(world.units().type(first)).isEqualTo(SPEARMAN);
        assertThat(world.units().type(second)).isEqualTo(SPEARMAN);
        assertThat(world.units().type(third)).isEqualTo(WARRIOR);
        assertThat(world.units().type(field)).isEqualTo(WARRIOR);
        assertThat(world.players().playerGold(0)).isEqualTo(5);
    }

    @Test
    void keepsGoldForHurryingUnderGoldHurry() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        world.addBuilding(city, BARRACKS);
        world.players().learn(0, BRONZE);
        world.players().setPlayerGovernment(0, MONARCHY);
        int unit = world.addUnit(WARRIOR, 0, at(10, 10));
        world.players().setPlayerGold(0, 1000);

        AiPlayer.upgrade(world, 0);

        assertThat(world.units().type(unit)).isEqualTo(WARRIOR);
        assertThat(world.players().playerGold(0)).isEqualTo(1000);
        assertThat(UnitCommands.canUpgrade(world, unit)).isEqualTo(UnitCommands.Upgrade.OK);
    }

    @Test
    void sparesWalkToTheNearestCityWithBarracksAndUpgradeThere() {
        World world = world();
        int home = CityFounding.found(world, 0, at(4, 10), "Home");
        int fort = CityFounding.found(world, 0, at(8, 10), "Fort");
        world.addBuilding(fort, BARRACKS);
        int far = CityFounding.found(world, 0, at(14, 10), "Far");
        world.addBuilding(far, BARRACKS);
        world.players().learn(0, BRONZE);
        world.players().setPlayerGold(0, 30);
        int spare = world.addUnit(WARRIOR, 0, world.cities().tile(home));
        int guard = world.addUnit(WARRIOR, 0, world.cities().tile(home));
        UnitOrders.fortify(world, spare);
        UnitOrders.fortify(world, guard);
        int lone = world.addUnit(WARRIOR, 0, world.cities().tile(far));
        int other = CityFounding.found(world, 0, at(4, 16), "Lonely");
        int last = world.addUnit(WARRIOR, 0, world.cities().tile(other));

        AiPlayer.toBarracks(world, 0, pathfinder, scratch);

        // Денег — на одно улучшение: идёт первый по номеру, в ближайший город с казармами; второй остаётся
        // гарнизоном, единственный защитник города не уходит.
        assertThat(world.units().order(spare)).isEqualTo(UnitOrder.GO_TO.ordinal());
        assertThat(world.units().goal(spare)).isEqualTo(world.cities().tile(fort));
        assertThat(world.units().order(guard)).isEqualTo(UnitOrder.FORTIFY.ordinal());
        assertThat(world.units().order(last)).isEqualTo(UnitOrder.NONE.ordinal());
        assertThat(world.units().tile(lone)).isEqualTo(world.cities().tile(far));

        for (int turn = 0; turn < 4 && world.units().tile(spare) != world.cities().tile(fort); turn++) {
            UnitTurn.endTurn(world, pathfinder, scratch);
        }
        UnitTurn.endTurn(world, pathfinder, scratch);
        AiPlayer.upgrade(world, 0);
        assertThat(world.units().tile(spare)).isEqualTo(world.cities().tile(fort));
        assertThat(world.units().type(spare)).isEqualTo(SPEARMAN);
    }
}
