package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.MoodParams;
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

/** Содержание юнитов по форме правления: бесплатные по размеру городов, золото сверх них, роспуск за неуплату. */
class UnitSupportTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of(), 0, 0, 1));
    private static final int WARRIOR = 0;
    private static final int SPEARMAN = 1;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()));
    private static final int ANARCHY = 0;
    private static final int DESPOTISM = 1;
    private static final int MONARCHY = 2;
    /** Числа — как в записях GOVT стандартных правил Conquests. */
    private static final List<GovernmentDef> GOVERNMENTS = List.of(
            new GovernmentDef("anarchy", "Anarchy", null, GovernmentDef.Hurry.NONE, 0, false, true, 0, new int[0],
                    new GovernmentDef.UnitSupport(-1, 0, 0, 0, 1), false),
            new GovernmentDef("despotism", "Despotism", null, GovernmentDef.Hurry.LABOR, 2, true, false, 0,
                    new int[0], new GovernmentDef.UnitSupport(0, 4, 4, 4, 1)),
            new GovernmentDef("monarchy", "Monarchy", null, GovernmentDef.Hurry.GOLD, 3, false, false, 0, new int[0],
                    new GovernmentDef.UnitSupport(0, 2, 4, 8, 1)));
    /** Посёлок до 6 жителей, город до 12, дальше мегаполис. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50,
            List.of(new JobDef(Job.ROAD, 6, null)), 2, 1, 20, 10, 6)
            .withMood(new MoodParams(2, 2, 1, 6, 20, 20, 2)).withGovernments(GOVERNMENTS, 3);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none,
                new byte[grid.tileCount()], Rivers.none(grid));
        World world = new World(map, RULES, UNITS, List.of(), Arrays.asList(new CivDef[2]), List.of());
        for (int player = 0; player < 2; player++) {
            ResearchRules.setScienceRate(world, player, 0);
        }
        return world;
    }

    private static void units(World world, int type, int count, int tile) {
        for (int i = 0; i < count; i++) {
            world.addUnit(type, 0, tile);
        }
    }

    @Test
    void freeUnitsDependOnGovernmentAndCitySizes() {
        World world = world();
        world.players().setPlayerGovernment(0, DESPOTISM);
        CityFounding.place(world, 0, at(10, 10), 3, "Town", true);
        CityFounding.place(world, 0, at(20, 10), 9, "City", false);
        CityFounding.place(world, 0, at(30, 10), 14, "Metropolis", false);

        // Деспотия: по четыре на любой город.
        assertThat(GovernmentRules.freeUnits(world, 0)).isEqualTo(12);
        world.players().setPlayerGovernment(0, MONARCHY);
        // Монархия: посёлок 2, город 4, мегаполис 8.
        assertThat(GovernmentRules.freeUnits(world, 0)).isEqualTo(14);
        // Анархия: бесплатны все.
        world.players().setPlayerGovernment(0, ANARCHY);
        assertThat(GovernmentRules.freeUnits(world, 0)).isEqualTo(Integer.MAX_VALUE);
        units(world, WARRIOR, 30, at(10, 10));
        assertThat(GovernmentRules.unitSupport(world, 0)).isZero();
    }

    @Test
    void unitsOverTheLimitCostGoldEveryTurn() {
        World world = world();
        world.players().setPlayerGovernment(0, DESPOTISM);
        int city = CityFounding.place(world, 0, at(10, 10), 3, "Town", true);
        units(world, WARRIOR, 4, at(10, 10));
        int taxes = ResearchRules.income(world, 0);

        assertThat(GovernmentRules.unitSupport(world, 0)).isZero();
        assertThat(GovernmentRules.nextUnitSupport(world, 0)).isEqualTo(1);
        units(world, WARRIOR, 3, at(10, 10));
        assertThat(GovernmentRules.unitSupport(world, 0)).isEqualTo(3);
        assertThat(ResearchRules.income(world, 0)).isEqualTo(taxes - 3);

        world.players().setPlayerGold(0, 100);
        ResearchRules.endTurn(world, 0);
        assertThat(world.players().playerGold(0)).isEqualTo(100 + taxes - 3);
        assertThat(world.units().countOf(0)).isEqualTo(7);
        assertThat(world.cities().owner(city)).isZero();
    }

    @Test
    void emptyTreasuryDisbandsTheCheapestUnitsUntilTheRestArePaid() {
        World world = world();
        world.players().setPlayerGovernment(0, DESPOTISM);
        CityFounding.place(world, 0, at(10, 10), 1, "Town", true);
        units(world, SPEARMAN, 4, at(10, 10));
        units(world, WARRIOR, 4, at(10, 10));
        int taxes = ResearchRules.income(world, 0) + GovernmentRules.unitSupport(world, 0);
        world.players().setPlayerGold(0, 0);

        ResearchRules.endTurn(world, 0);

        // Налоги платят за столько юнитов сверх четырёх бесплатных, остальные распущены — воины, они дешевле.
        assertThat(world.units().countOf(0)).isEqualTo(4 + Math.min(4, taxes));
        int spearmen = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            spearmen += world.units().exists(unit) && world.units().type(unit) == SPEARMAN ? 1 : 0;
        }
        assertThat(spearmen).isEqualTo(4);
        assertThat(world.players().playerGold(0)).isGreaterThanOrEqualTo(0);
    }

    /** До первого города содержания нет: поселенец, ещё не основавший столицу, не распускается. */
    @Test
    void powerWithoutCitiesPaysForNobody() {
        World world = world();
        world.players().setPlayerGovernment(0, DESPOTISM);
        units(world, WARRIOR, 6, at(10, 10));

        assertThat(GovernmentRules.unitSupport(world, 0)).isZero();
        ResearchRules.endTurn(world, 0);
        assertThat(world.units().countOf(0)).isEqualTo(6);
    }

    /** При анархии постройки не содержатся (флаг записи GOVT), а юниты бесплатны. */
    @Test
    void anarchyPaysNoUpkeepForBuildings() {
        // Храм: 30 щитов, 2 золотых содержания, 1 культуры.
        BuildingDef temple = new BuildingDef("temple", 30, 2, 1, Set.of(BuildingDef.TAG_BUILDABLE), List.of());
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none,
                new byte[grid.tileCount()], Rivers.none(grid));
        World world = new World(map, RULES, UNITS, List.of(), Arrays.asList(new CivDef[2]), List.of(temple));
        world.players().setPlayerGovernment(0, DESPOTISM);
        int city = CityFounding.place(world, 0, at(10, 10), 3, "Town", true);
        world.addBuilding(city, 0);

        assertThat(BuildingRules.maintenance(world, city)).isEqualTo(2);
        world.players().setPlayerGovernment(0, ANARCHY);
        assertThat(BuildingRules.maintenance(world, city)).isZero();
        assertThat(ResearchRules.maintenance(world, 0)).isZero();
    }

    @Test
    void rulesWithoutUnitSupportLeaveUnitsFree() {
        GovernmentDef old = new GovernmentDef("despotism", "Despotism", null, GovernmentDef.Hurry.LABOR, 2, true,
                false);
        assertThat(old.support().allFree()).isTrue();
    }
}
