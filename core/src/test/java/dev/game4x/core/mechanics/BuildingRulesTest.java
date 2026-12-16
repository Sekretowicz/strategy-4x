package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.BuildingDef.Kind;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.BuildingRules.Construct;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BuildingRulesTest {

    private static final byte COAST = 1;
    /** Равнина даёт 2 еды и щит: город из одного жителя собирает два щита за ход — центр и клетка. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()));
    private static final List<TechDef> TECHS = List.of(new TechDef("writing", "Writing", 1, 0, List.of(), false),
            new TechDef("education", "Education", 1, 0, List.of(), false));
    private static final List<ExperienceLevel> LEVELS = List.of(new ExperienceLevel("Regular", 3, 0, 0),
            new ExperienceLevel("Veteran", 4, 0, 0));
    /** Границы растут на 10 и 100 культуры; юнит строится «обычным». */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, LEVELS, 0, 240, 4, 50, 50, List.of(), 2, 1, 20, 10, 6);

    private static final Set<String> PLAIN = Set.of(BuildingDef.TAG_BUILDABLE);
    private static final int PALACE = 0;
    private static final int TEMPLE = 1;
    private static final int LIBRARY = 2;
    private static final int UNIVERSITY = 3;
    private static final int HARBOR = 4;
    private static final int FACTORY = 5;
    private static final int MARKET = 6;
    private static final int GRANARY = 7;
    private static final int AQUEDUCT = 8;
    private static final int BARRACKS = 9;
    private static final int WALLS = 10;
    private static final int PYRAMIDS = 11;
    private static final int EPIC = 12;
    private static final int SHIP_PART = 13;
    private static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("palace", 4, 0, 1, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_CAPITAL), List.of()),
            new BuildingDef("temple", 6, 1, 2, PLAIN, List.of()),
            new BuildingDef("library", "Library", Kind.IMPROVEMENT, 8, 1, 3, "writing", null, null, 0, null, PLAIN,
                    List.of(new Modifier(Stat.SCIENCE, null, 50))),
            new BuildingDef("university", "University", Kind.IMPROVEMENT, 20, 2, 4, null, null, "library", 1, null,
                    PLAIN, List.of(new Modifier(Stat.SCIENCE, null, 50))),
            new BuildingDef("harbor", 6, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_COASTAL,
                    BuildingDef.TAG_VETERAN_SEA),
                    List.of(new Modifier(Stat.TILE_FOOD, TagQuery.any(TerrainDef.TAG_WATER), 0, 1))),
            new BuildingDef("factory", 24, 3, 0, PLAIN, List.of(new Modifier(Stat.SHIELDS, null, 50))),
            new BuildingDef("marketplace", 10, 1, 0, PLAIN, List.of(new Modifier(Stat.TAXES, null, 50))),
            new BuildingDef("granary", 6, 1, 0, PLAIN, List.of(new Modifier(Stat.FOOD_KEPT, null, 50))),
            new BuildingDef("aqueduct", 10, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SIZE_CITY),
                    List.of()),
            new BuildingDef("barracks", 4, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_VETERAN_LAND),
                    List.of()),
            new BuildingDef("walls", 2, 0, 0, PLAIN, List.of(new Modifier(Stat.DEFENSE, null, 50))),
            new BuildingDef("pyramids", "The Pyramids", Kind.WONDER, 40, 0, 4, null, "education", null, 0, null,
                    PLAIN, List.of()),
            new BuildingDef("epic", "Heroic Epic", Kind.SMALL_WONDER, 20, 0, 4, null, null, null, 0, null, PLAIN,
                    List.of()),
            new BuildingDef("ship_part", 16, 0, 0, Set.of(), List.of()),
            // «Богатство»: золотой за каждые 8 щитов; цены, как в .biq, нет.
            new BuildingDef("wealth", 0, 0, 0, PLAIN, List.of(new Modifier(Stat.WEALTH, null, 0, 8))),
            new BuildingDef("forbidden_palace", "Forbidden Palace", Kind.SMALL_WONDER, 30, 0, 2, null, null, null, 0,
                    null, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SECOND_PALACE), List.of()),
            new BuildingDef("secret_police", "Secret Police HQ", Kind.SMALL_WONDER, 30, 0, 0, null, null, null, 0,
                    null, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SECOND_PALACE), List.of()));
    private static final int WEALTH = 14;
    private static final int FORBIDDEN = 15;
    private static final int SECRET_POLICE = 16;

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final CivDef[] civs = new CivDef[2];

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        return world(RULES);
    }

    private World world(GameRules rules) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, rules, UNITS, TECHS, Arrays.asList(civs), BUILDINGS);
    }

    /** Цена постройки и пороги культуры — свои у цивилизации с модификаторами; сосед платит и ждёт как обычно. */
    @Test
    void civilizationModifiersCheapenItsBuildingsAndBorders() {
        civs[0] = new CivDef("traders", "Traders", "Trader", "Somebody", Set.of(), List.of(), List.of(), null, null,
                List.of(new Modifier(Stat.BUILDING_COST, TagQuery.any("marketplace", "pyramids"), -50),
                        new Modifier(Stat.BORDER_CULTURE, null, -20)));
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Town");
        int foreign = CityFounding.found(world, 1, at(30, 30), "Foreign");

        assertThat(BuildingRules.cost(world, city, MARKET)).isEqualTo(5);
        // Великому чуду скидки нет, даже когда условие модификатора к нему подходит.
        assertThat(BuildingRules.cost(world, city, PYRAMIDS)).isEqualTo(40);
        assertThat(BuildingRules.cost(world, city, TEMPLE)).isEqualTo(6);
        assertThat(BuildingRules.cost(world, foreign, MARKET)).isEqualTo(10);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.cities().cityBuildingCost(city, MARKET)).isEqualTo(5);
        assertThat(snapshot.cities().cityBuildingCost(foreign, MARKET)).isEqualTo(10);

        // Город даёт два щита за ход: рынок за пять готов на третий ход, а не на пятый.
        assertThat(BuildingRules.setConstruction(world, city, MARKET)).isTrue();
        assertThat(CityProduction.buildCost(world, city)).isEqualTo(5);
        assertThat(CityProduction.turnsToBuild(world, city)).isEqualTo(3);
        CityProduction.endTurn(world, city);
        CityProduction.endTurn(world, city);
        assertThat(world.cities().hasBuilding(city, MARKET)).isFalse();
        CityProduction.endTurn(world, city);
        assertThat(world.cities().hasBuilding(city, MARKET)).isTrue();
        assertThat(world.cities().shieldStock(city)).isEqualTo(1);

        // Пороги 8 и 80 вместо 10 и 100.
        assertThat(CityBorders.nextBorderCulture(world, city)).isEqualTo(8);
        assertThat(CityBorders.nextBorderCulture(world, foreign)).isEqualTo(10);
        int radius = CityBorders.borderRadius(world, city);
        CityBorders.setCulture(world, city, 7);
        CityBorders.setCulture(world, foreign, 8);
        assertThat(CityBorders.borderLevel(world, city)).isZero();
        CityBorders.setCulture(world, city, 8);
        assertThat(CityBorders.borderLevel(world, city)).isEqualTo(1);
        assertThat(CityBorders.borderRadius(world, city)).isEqualTo(radius + 1);
        assertThat(CityBorders.borderLevel(world, foreign)).isZero();
        assertThat(CityBorders.nextBorderCulture(world, city)).isEqualTo(80);
        CityBorders.setCulture(world, city, 80);
        assertThat(CityBorders.borderLevel(world, city)).isEqualTo(2);
        assertThat(CityBorders.borderLevel(RULES, 80, 799)).isEqualTo(2);
        assertThat(CityBorders.borderLevel(RULES, 80, 800)).isEqualTo(3);
    }

    @Test
    void cityCanConstructOnlyWhatItsTechsBuildingsAndPlaceAllow() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");

        assertThat(BuildingRules.canConstruct(world, city, TEMPLE)).isEqualTo(Construct.OK);
        assertThat(BuildingRules.canConstruct(world, city, PALACE)).isEqualTo(Construct.ALREADY_BUILT);
        assertThat(BuildingRules.canConstruct(world, city, SHIP_PART)).isEqualTo(Construct.NOT_BUILDABLE);
        assertThat(BuildingRules.canConstruct(world, city, HARBOR)).isEqualTo(Construct.NEEDS_COAST);
        assertThat(BuildingRules.canConstruct(world, city, LIBRARY)).isEqualTo(Construct.NO_TECH);
        assertThat(BuildingRules.canConstruct(world, city, UNIVERSITY)).isEqualTo(Construct.NEEDS_BUILDING);
        assertThat(BuildingRules.canConstruct(world, city, BUILDINGS.size())).isEqualTo(Construct.UNKNOWN_BUILDING);
        assertThat(BuildingRules.setConstruction(world, city, LIBRARY)).isFalse();
        assertThat(world.cities().construction(city)).isEqualTo(World.NONE);

        world.players().learn(0, 0);
        world.addBuilding(city, LIBRARY);
        assertThat(BuildingRules.canConstruct(world, city, LIBRARY)).isEqualTo(Construct.ALREADY_BUILT);
        assertThat(BuildingRules.canConstruct(world, city, UNIVERSITY)).isEqualTo(Construct.OK);

        world.players().learn(0, 1);
        assertThat(BuildingRules.canConstruct(world, city, PYRAMIDS)).isEqualTo(Construct.OBSOLETE);
    }

    @Test
    void greatWonderIsOnePerWorldAndSmallWonderOnePerPlayer() {
        World world = world();
        int first = CityFounding.found(world, 0, at(10, 10), "First");
        int second = CityFounding.found(world, 0, at(20, 20), "Second");
        int foreign = CityFounding.found(world, 1, at(30, 30), "Foreign");
        world.addBuilding(first, PYRAMIDS);
        world.addBuilding(first, EPIC);

        assertThat(BuildingRules.canConstruct(world, second, PYRAMIDS)).isEqualTo(Construct.WONDER_BUILT);
        assertThat(BuildingRules.canConstruct(world, foreign, PYRAMIDS)).isEqualTo(Construct.WONDER_BUILT);
        assertThat(BuildingRules.canConstruct(world, second, EPIC)).isEqualTo(Construct.WONDER_BUILT);
        assertThat(BuildingRules.canConstruct(world, foreign, EPIC)).isEqualTo(Construct.OK);
    }

    /**
     * Второй дворец отключён, пока нет коррупции: ни Forbidden Palace, ни Secret Police HQ не строятся нигде — ни в
     * столице, ни в другом городе большой державы. Иначе единственный город строил его без пользы десятки ходов.
     */
    @Test
    void secondPalaceIsDisabledUntilCorruption() {
        World world = world(RULES.withOptimalCities(2));
        int capital = CityFounding.found(world, 0, at(10, 10), "Capital");
        world.addBuilding(capital, PALACE);
        BuildingRules.makeCapital(world, capital);
        int second = CityFounding.found(world, 0, at(20, 10), "Second");
        CityFounding.found(world, 0, at(30, 10), "Third");

        for (int city : new int[] {capital, second}) {
            assertThat(BuildingRules.canConstruct(world, city, FORBIDDEN)).isEqualTo(Construct.DISABLED);
            assertThat(BuildingRules.canConstruct(world, city, SECRET_POLICE)).isEqualTo(Construct.DISABLED);
        }
    }

    @Test
    void wonderIsBuiltInOneCityOfAPlayerAtATime() {
        World world = world();
        int first = CityFounding.found(world, 0, at(10, 10), "First");
        int second = CityFounding.found(world, 0, at(20, 20), "Second");
        int foreign = CityFounding.found(world, 1, at(30, 30), "Foreign");
        assertThat(BuildingRules.setConstruction(world, first, PYRAMIDS)).isTrue();
        assertThat(BuildingRules.setConstruction(world, second, EPIC)).isTrue();

        assertThat(BuildingRules.canConstruct(world, first, PYRAMIDS)).isEqualTo(Construct.OK);
        assertThat(BuildingRules.canConstruct(world, second, PYRAMIDS)).isEqualTo(Construct.WONDER_IN_PROGRESS);
        assertThat(BuildingRules.setConstruction(world, second, PYRAMIDS)).isFalse();
        assertThat(BuildingRules.canConstruct(world, first, EPIC)).isEqualTo(Construct.WONDER_IN_PROGRESS);
        // Другая держава строит то же великое чудо наперегонки, как в Civ3.
        assertThat(BuildingRules.canConstruct(world, foreign, PYRAMIDS)).isEqualTo(Construct.OK);
        // Город взялся за другое — чудо свободно для второго.
        assertThat(BuildingRules.setConstruction(world, first, TEMPLE)).isTrue();
        assertThat(BuildingRules.canConstruct(world, second, PYRAMIDS)).isEqualTo(Construct.OK);
    }

    @Test
    void cityBuildsABuildingThenReturnsToUnitsAndGainsCulture() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        assertThat(BuildingRules.setConstruction(world, city, TEMPLE)).isTrue();

        assertThat(world.cities().build(city)).isEqualTo(World.NONE);
        assertThat(CityProduction.buildCost(world, city)).isEqualTo(6);
        assertThat(CityProduction.turnsToBuild(world, city)).isEqualTo(3);
        assertThat(MapSnapshot.of(world).cities().cityConstruction(city)).isEqualTo(TEMPLE);

        UnitRules.endTurn(world);
        UnitRules.endTurn(world);
        assertThat(world.cities().hasBuilding(city, TEMPLE)).isFalse();
        UnitRules.endTurn(world);

        assertThat(world.cities().hasBuilding(city, TEMPLE)).isTrue();
        assertThat(world.cities().construction(city)).isEqualTo(World.NONE);
        assertThat(world.cities().build(city)).isEqualTo(0);
        assertThat(world.cities().shieldStock(city)).isZero();
        // Дворец даёт культуру с первого хода, храм — с хода, когда достроен: 3 × 1 + 2.
        assertThat(world.cities().culture(city)).isEqualTo(5);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.cities().cityHasBuilding(city, TEMPLE)).isTrue();
        assertThat(snapshot.cities().cityCanConstruct(city, TEMPLE)).isFalse();
        assertThat(snapshot.cities().cityCultureGain(city)).isEqualTo(3);

        // Ещё два хода — культура 11, границы раздвигаются на шаг.
        assertThat(world.tileOwner(at(22, 22))).isEqualTo(World.NONE);
        UnitRules.endTurn(world);
        UnitRules.endTurn(world);
        assertThat(world.cities().culture(city)).isEqualTo(11);
        assertThat(world.tileOwner(at(22, 22))).isEqualTo(0);
    }

    @Test
    void buildingsCostUpkeepAndBoostWhatTheCityMakes() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        // Столица: 4 торговли, пополам в науку и в казну; щитов 2.
        assertThat(CityYield.cityScience(world, city)).isEqualTo(2);
        assertThat(ResearchRules.income(world, 0)).isEqualTo(2);
        assertThat(CityYield.cityShields(world, city)).isEqualTo(2);

        world.addBuilding(city, LIBRARY);
        world.addBuilding(city, MARKET);
        world.addBuilding(city, FACTORY);

        assertThat(CityYield.cityScience(world, city)).isEqualTo(3);
        assertThat(CityYield.cityTaxes(world, city)).isEqualTo(3);
        assertThat(CityYield.cityShields(world, city)).isEqualTo(3);
        assertThat(ResearchRules.maintenance(world, 0)).isEqualTo(5);
        assertThat(ResearchRules.income(world, 0)).isEqualTo(-2);
        assertThat(MapSnapshot.of(world).players().playerMaintenance(0)).isEqualTo(5);

        // Два процента по 50 складываются: 2 колбы × 200%.
        world.addBuilding(city, UNIVERSITY);
        assertThat(CityYield.cityScience(world, city)).isEqualTo(4);

        // Казна в долг не уходит.
        world.players().setPlayerGold(0, 1);
        ResearchRules.endTurn(world, 0);
        assertThat(world.players().playerGold(0)).isZero();
    }

    @Test
    void townNeedsAnAqueductToGrowAndGranaryKeepsHalfTheFood() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Town");
        world.addBuilding(city, GRANARY);
        world.cities().setFoodStock(city, 19);
        CityProduction.endTurn(world, city);
        assertThat(world.cities().population(city)).isEqualTo(2);
        assertThat(world.cities().foodStock(city)).isEqualTo(10);

        world.removeBuilding(city, GRANARY);
        world.cities().setPopulation(city, 6);
        CityWorkers.assignWorkers(world, city);
        world.cities().setFoodStock(city, 19);
        assertThat(BuildingRules.maxPopulation(world, city)).isEqualTo(6);
        CityProduction.endTurn(world, city);
        assertThat(world.cities().population(city)).isEqualTo(6);
        assertThat(world.cities().foodStock(city)).isEqualTo(20);

        world.addBuilding(city, AQUEDUCT);
        assertThat(BuildingRules.maxPopulation(world, city)).isEqualTo(12);
        CityProduction.endTurn(world, city);
        assertThat(world.cities().population(city)).isEqualTo(7);
        assertThat(world.cities().foodStock(city)).isZero();
    }

    @Test
    void harborFeedsFromWaterTilesTheCityWorks() {
        ground[at(21, 21)] = COAST;
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Port");
        assertThat(BuildingRules.canConstruct(world, city, HARBOR)).isEqualTo(Construct.OK);
        // Жителя — с равнины на воду.
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (world.tileWorker(tile) == city) {
                CityWorkers.toggleWorker(world, city, tile);
            }
        }
        assertThat(CityWorkers.toggleWorker(world, city, at(21, 21))).isTrue();
        assertThat(CityYield.cityFood(world, city)).isEqualTo(3);

        world.addBuilding(city, HARBOR);

        assertThat(CityYield.cityFood(world, city)).isEqualTo(4);
        assertThat(CityYield.cityShields(world, city)).isEqualTo(1);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.cities().tileFood(at(21, 21))).isEqualTo(2);
        assertThat(snapshot.cities().tileFood(at(19, 19))).isEqualTo(2);
    }

    @Test
    void barracksTurnOutVeteransAndWallsHelpDefenders() {
        World world = world();
        int city = CityFounding.found(world, 0, at(20, 20), "Fort");
        world.cities().setShieldStock(city, 10);
        CityProduction.endTurn(world, city);
        int regular = world.units().firstAt(at(20, 20));
        assertThat(world.units().level(regular)).isZero();
        assertThat(CombatRules.defenseBonusPercent(world, at(21, 21), at(20, 20), regular)).isEqualTo(10);

        world.addBuilding(city, BARRACKS);
        world.addBuilding(city, WALLS);
        world.cities().setShieldStock(city, 10);
        CityProduction.endTurn(world, city);

        int veteran = world.units().next(regular);
        assertThat(world.units().level(veteran)).isEqualTo(1);
        assertThat(world.units().hitPoints(veteran)).isEqualTo(4);
        assertThat(CombatRules.defenseBonusPercent(world, at(21, 21), at(20, 20), regular)).isEqualTo(60);
    }

    @Test
    void cityRemembersWhoFoundedItAndWhen() {
        World world = world();
        world.advanceTurn();
        world.advanceTurn();
        int turn = world.turn();
        int city = CityFounding.found(world, 0, at(10, 10), "Old");
        world.advanceTurn();

        CityTransfer.capture(world, city, 1);

        assertThat(world.cities().owner(city)).isEqualTo(1);
        assertThat(world.cities().founder(city)).isEqualTo(0);
        assertThat(world.cities().foundedTurn(city)).isEqualTo(turn);
    }

    @Test
    void palaceMovesTheCapitalAndCaptureDestroysCultureBuildings() {
        World world = world();
        int old = CityFounding.found(world, 0, at(10, 10), "Old");
        int fresh = CityFounding.found(world, 0, at(20, 20), "Fresh");
        assertThat(world.cities().hasBuilding(old, PALACE)).isTrue();
        assertThat(world.cities().hasBuilding(fresh, PALACE)).isFalse();

        assertThat(BuildingRules.setConstruction(world, fresh, PALACE)).isTrue();
        world.cities().setShieldStock(fresh, 4);
        CityProduction.endTurn(world, fresh);

        assertThat(world.cities().isCapital(fresh)).isTrue();
        assertThat(world.cities().isCapital(old)).isFalse();
        assertThat(world.cities().hasBuilding(fresh, PALACE)).isTrue();
        assertThat(world.cities().hasBuilding(old, PALACE)).isFalse();

        world.addBuilding(fresh, TEMPLE);
        world.addBuilding(fresh, WALLS);
        world.addBuilding(fresh, PYRAMIDS);
        world.addBuilding(fresh, EPIC);
        CityTransfer.capture(world, fresh, 1);

        assertThat(world.cities().hasBuilding(fresh, PALACE)).isFalse();
        assertThat(world.cities().hasBuilding(fresh, TEMPLE)).isFalse();
        assertThat(world.cities().hasBuilding(fresh, EPIC)).isFalse();
        assertThat(world.cities().hasBuilding(fresh, WALLS)).isTrue();
        assertThat(world.cities().hasBuilding(fresh, PYRAMIDS)).isTrue();
        // Столица прежнего владельца возвращается в оставшийся город вместе с дворцом.
        assertThat(world.cities().isCapital(old)).isTrue();
        assertThat(world.cities().hasBuilding(old, PALACE)).isTrue();
    }

    @Test
    void wealthTurnsShieldsIntoGoldAndNeverCompletes() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Mint");
        assertThat(BuildingRules.shieldsPerGold(world, WEALTH)).isEqualTo(8);
        assertThat(BuildingRules.shieldsPerGold(world, TEMPLE)).isZero();
        assertThat(BuildingRules.setConstruction(world, city, WEALTH)).isTrue();
        world.cities().setShieldStock(city, 15);
        int gold = world.players().playerGold(0);
        int shields = CityYield.cityShields(world, city);

        CityProduction.endTurn(world, city);

        // 15 + щиты хода: по золотому за каждые восемь, остаток ждёт.
        assertThat(world.players().playerGold(0)).isEqualTo(gold + (15 + shields) / 8);
        assertThat(world.cities().shieldStock(city)).isEqualTo((15 + shields) % 8);
        assertThat(world.cities().hasBuilding(city, WEALTH)).isFalse();
        assertThat(world.cities().construction(city)).isEqualTo(WEALTH);
    }

    @Test
    void cultureBelongsToTheOwnerAndReturnsOnRecapture() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Old");
        CityFounding.found(world, 0, at(30, 30), "Spare");
        CityBorders.setCulture(world, city, 40);

        CityTransfer.capture(world, city, 1);
        assertThat(world.cities().culture(city)).isZero();
        assertThat(world.cities().pastCulture(city, 0)).isEqualTo(40);
        CityBorders.setCulture(world, city, 7);

        // Отвоевал прежний владелец — его культура вернулась, завоеватель свою унёс в память.
        CityTransfer.capture(world, city, 0);
        assertThat(world.cities().culture(city)).isEqualTo(40);
        assertThat(world.cities().pastCulture(city, 1)).isEqualTo(7);
        // И снова потерял — завоеватель продолжает со своих семи.
        CityTransfer.capture(world, city, 1);
        assertThat(world.cities().culture(city)).isEqualTo(7);
        assertThat(MapSnapshot.of(world).cities().cityCulture(city)).isEqualTo(7);
    }

    @Test
    void capturedWonderGivesCultureOnlyToItsBuilder() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), "Old");
        CityFounding.found(world, 0, at(30, 30), "Spare");
        // Дворец тоже даёт культуру; при захвате он уходит в другой город.
        int palace = BuildingRules.cultureGain(world, city);
        world.addBuilding(city, PYRAMIDS);
        world.addBuilding(city, TEMPLE);
        int wonder = BUILDINGS.get(PYRAMIDS).culture();
        assertThat(world.wonderBuilder(PYRAMIDS)).isZero();
        assertThat(BuildingRules.cultureGain(world, city))
                .isEqualTo(palace + wonder + BUILDINGS.get(TEMPLE).culture());

        CityTransfer.capture(world, city, 1);
        // Храм разрушен, чудо стоит, но завоевателю культуры не даёт.
        assertThat(world.cities().hasBuilding(city, PYRAMIDS)).isTrue();
        assertThat(BuildingRules.cultureGain(world, city)).isZero();
        int before = world.cities().culture(city);
        CityProduction.endTurn(world, city);
        assertThat(world.cities().culture(city)).isEqualTo(before);

        CityTransfer.capture(world, city, 0);
        assertThat(world.wonderBuilder(PYRAMIDS)).isZero();
        assertThat(BuildingRules.cultureGain(world, city)).isEqualTo(wonder);
    }
}
