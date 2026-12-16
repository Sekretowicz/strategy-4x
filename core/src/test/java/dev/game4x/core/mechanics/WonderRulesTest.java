package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.BuildingDef.Kind;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.BuildingRules.Construct;
import dev.game4x.core.mechanics.VictoryRules.Win;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Космическая гонка и эффекты чудес: что чудо даёт владельцу, пока не устарело. */
class WonderRulesTest {

    /** Равнина даёт 2 еды, щит и ни одной торговли; вода — еду и две торговли. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final int WARRIOR = 0;
    private static final int GALLEY = 1;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("galley", 30, 1, 1, 3, 3, Set.of(UnitRules.TAG_SEA), List.of(), List.of()));
    private static final int WRITING = 0;
    private static final int EDUCATION = 1;
    private static final List<TechDef> TECHS = List.of(new TechDef("writing", "Writing", 1, 0, List.of(), false),
            new TechDef("education", "Education", 1, 0, List.of(), false),
            new TechDef("masonry", "Masonry", 1, 0, List.of(), false));
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50, List.of(), 2, 1, 20, 10, 6);
    private static final GameRules SPACE_RULES = RULES.withVictory(new VictoryParams(
            VictoryParams.modes(VictoryParams.Mode.SPACE_RACE), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false));

    private static final Set<String> PLAIN = Set.of(BuildingDef.TAG_BUILDABLE);
    private static final int APOLLO = 0;
    private static final int ENGINE = 1;
    private static final int CASING = 2;
    private static final int GRANARY = 3;
    private static final int PYRAMIDS = 4;
    private static final int LIGHTHOUSE = 5;
    private static final int GREAT_WALL = 6;
    private static final int LONGEVITY = 7;
    private static final int EVOLUTION = 8;
    private static final int LIBRARY = 9;
    private static final int MARKET = 10;
    private static final int SMITH = 11;
    private static final int COLOSSUS = 12;
    private static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("apollo", "Apollo Program", Kind.SMALL_WONDER, 50, 0, 2, null, null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SPACE_PROGRAM), List.of()),
            // Двигатель нужен один, обшивка — в двух городах.
            new BuildingDef("engine", 16, 0, 0, PLAIN, List.of(new Modifier(Stat.SPACESHIP, null, 0, 1))),
            new BuildingDef("casing", 16, 0, 0, PLAIN, List.of(new Modifier(Stat.SPACESHIP, null, 0, 2))),
            new BuildingDef("granary", 6, 1, 0, PLAIN, List.of(new Modifier(Stat.FOOD_KEPT, null, 50))),
            new BuildingDef("pyramids", "The Pyramids", Kind.WONDER, 40, 0, 4, null, "education", null, 0, null, PLAIN,
                    List.of(new Modifier(Stat.GRANTS_CONTINENT, TagQuery.any("granary"), 0, 0))),
            new BuildingDef("lighthouse", "Great Lighthouse", Kind.WONDER, 30, 0, 2, null, null, null, 0, null, PLAIN,
                    List.of(new Modifier(Stat.SHIP_MOVES, null, 0, 1))),
            new BuildingDef("great_wall", "Great Wall", Kind.WONDER, 30, 0, 2, null, null, null, 0, null, PLAIN,
                    List.of(new Modifier(Stat.VS_BARBARIANS, null, 100))),
            new BuildingDef("longevity", "Longevity", Kind.WONDER, 100, 0, 3, null, null, null, 0, null, PLAIN,
                    List.of(new Modifier(Stat.GROWTH_CITIZENS, null, 0, 1))),
            new BuildingDef("evolution", "Theory of Evolution", Kind.WONDER, 60, 0, 3, null, null, null, 0, null,
                    PLAIN, List.of(new Modifier(Stat.FREE_TECHS, null, 0, 2))),
            new BuildingDef("great_library", "Great Library", Kind.WONDER, 40, 0, 6, null, null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SHARED_KNOWLEDGE), List.of()),
            new BuildingDef("marketplace", 10, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_COMMERCIAL),
                    List.of(new Modifier(Stat.TAXES, null, 50))),
            new BuildingDef("smith", "Smith's Trading Company", Kind.WONDER, 60, 0, 3, null, null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_PAYS_COMMERCIAL_UPKEEP), List.of()),
            new BuildingDef("colossus", "Colossus", Kind.WONDER, 20, 0, 3, null, null, null, 0, null, PLAIN,
                    List.of(new Modifier(Stat.TRADE_TILE_COMMERCE, null, 0, 1))));

    /** Полоса воды по {@code x} от 18 до 22 делит карту на два материка. */
    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(GameRules rules) {
        byte[] ground = new byte[grid.tileCount()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ground[tile] = (byte) (grid.x(tile) >= 18 && grid.x(tile) <= 22 ? 1 : 0);
        }
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()], Rivers.none(grid));
        return new World(map, rules, UNITS, TECHS, Arrays.asList(new CivDef[3]), BUILDINGS);
    }

    /**
     * Части корабля: без режима гонки их не строят, без своей космической программы — тоже; вида, которого уже
     * хватает (с тем, что строится), город не начинает; собранный корабль — победа в конце хода.
     */
    @Test
    void spaceshipNeedsProgramAndWinsWhenAllPartsBuilt() {
        World plain = world(RULES);
        int lone = CityFounding.found(plain, 0, at(10, 10), "Lone");
        plain.addBuilding(lone, APOLLO);
        assertThat(BuildingRules.canConstruct(plain, lone, ENGINE)).isEqualTo(Construct.NO_SPACE_RACE);

        World world = world(SPACE_RULES);
        int capital = CityFounding.found(world, 0, at(6, 6), "Capital");
        int second = CityFounding.found(world, 0, at(12, 12), "Second");
        int rival = CityFounding.found(world, 1, at(30, 30), "Rival");
        assertThat(BuildingRules.canConstruct(world, capital, ENGINE)).isEqualTo(Construct.NEEDS_SPACE_PROGRAM);
        BuildingRules.complete(world, capital, APOLLO);
        assertThat(BuildingRules.canConstruct(world, second, ENGINE)).isEqualTo(Construct.OK);
        // Программа — малое чудо: сопернику частей она не открывает.
        assertThat(BuildingRules.canConstruct(world, rival, ENGINE)).isEqualTo(Construct.NEEDS_SPACE_PROGRAM);

        assertThat(BuildingRules.setConstruction(world, capital, ENGINE)).isTrue();
        assertThat(BuildingRules.canConstruct(world, second, ENGINE)).isEqualTo(Construct.PART_DONE);
        // Обшивки нужно две: второй город берётся за неё, пока первый строит свою.
        assertThat(BuildingRules.setConstruction(world, second, CASING)).isTrue();
        assertThat(BuildingRules.canConstruct(world, capital, CASING)).isEqualTo(Construct.OK);

        BuildingRules.complete(world, capital, ENGINE);
        BuildingRules.complete(world, second, CASING);
        assertThat(BuildingRules.spaceshipNeeded(world)).isEqualTo(3);
        assertThat(BuildingRules.spaceshipBuilt(world, 0)).isEqualTo(2);
        assertThat(VictoryRules.endTurn(world)).isEqualTo(Win.NONE);

        BuildingRules.complete(world, capital, CASING);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.outcome().playerSpaceship(0)).isEqualTo(3);
        assertThat(snapshot.outcome().spaceshipNeeded()).isEqualTo(3);
        assertThat(VictoryRules.endTurn(world)).isEqualTo(Win.SPACE);
        assertThat(VictoryRules.winner(world)).isZero();
    }

    /** Взятый город теряет часть корабля вместе с малыми чудесами. */
    @Test
    void capturedCityLosesSpaceshipPart() {
        World world = world(SPACE_RULES);
        int city = CityFounding.found(world, 0, at(6, 6), "Capital");
        world.addBuilding(city, ENGINE);
        BuildingRules.captured(world, city);
        assertThat(world.cities().hasBuilding(city, ENGINE)).isFalse();
    }

    /**
     * Взят город с космической программой: гибнет весь корабль прежнего владельца, во всех его городах, и это
     * записано в журнал мира. Малое чудо он может построить заново в другом городе.
     */
    @Test
    void losingProgramCityDestroysWholeSpaceshipAndProgramCanBeRebuilt() {
        World world = world(SPACE_RULES);
        int capital = CityFounding.found(world, 0, at(6, 6), "Capital");
        int second = CityFounding.found(world, 0, at(12, 12), "Second");
        CityFounding.found(world, 1, at(30, 30), "Rival");
        BuildingRules.complete(world, capital, APOLLO);
        BuildingRules.complete(world, capital, ENGINE);
        BuildingRules.complete(world, second, CASING);
        assertThat(BuildingRules.canConstruct(world, second, APOLLO)).isEqualTo(Construct.WONDER_BUILT);

        CityTransfer.capture(world, capital, 1);

        assertThat(BuildingRules.spaceshipBuilt(world, 0)).isZero();
        assertThat(world.cities().hasBuilding(second, CASING)).isFalse();
        assertThat(world.spaceshipLossCount()).isEqualTo(1);
        assertThat(world.spaceshipLossVictim(0)).isZero();
        assertThat(world.spaceshipLossBy(0)).isEqualTo(1);
        assertThat(BuildingRules.canConstruct(world, second, APOLLO)).isEqualTo(Construct.OK);
        assertThat(BuildingRules.canConstruct(world, second, ENGINE)).isEqualTo(Construct.NEEDS_SPACE_PROGRAM);
    }

    /**
     * Пирамиды действуют как амбар во всех городах владельца на своём материке, но не за морем и не у соперника; с
     * технологией, после которой чудо устарело, действие пропадает, а культура остаётся.
     */
    @Test
    void wonderGrantsBuildingOnItsContinentUntilObsolete() {
        World world = world(RULES);
        int home = CityFounding.found(world, 0, at(6, 6), "Home");
        int near = CityFounding.found(world, 0, at(12, 12), "Near");
        int overseas = CityFounding.found(world, 0, at(30, 30), "Overseas");
        int rival = CityFounding.found(world, 1, at(6, 20), "Rival");
        BuildingRules.complete(world, home, PYRAMIDS);

        assertThat(BuildingRules.acts(world, near, GRANARY)).isTrue();
        assertThat(BuildingRules.percent(world, near, Stat.FOOD_KEPT)).isEqualTo(50);
        assertThat(BuildingRules.acts(world, overseas, GRANARY)).isFalse();
        assertThat(BuildingRules.acts(world, rival, GRANARY)).isFalse();
        // Данный чудом амбар не содержат.
        assertThat(BuildingRules.maintenance(world, near)).isZero();

        world.players().learn(0, EDUCATION);
        assertThat(BuildingRules.acts(world, near, GRANARY)).isFalse();
        assertThat(BuildingRules.cultureGain(world, home)).isEqualTo(4);
    }

    /** Маяк прибавляет очко движения кораблям владельца, но не пешим; Великая стена удваивает силу против варваров. */
    @Test
    void lighthouseSpeedsShipsAndGreatWallBeatsBarbarians() {
        World world = world(RULES);
        int city = CityFounding.found(world, 0, at(16, 16), "Port");
        int ship = world.addUnit(GALLEY, 0, at(18, 16));
        int warrior = world.addUnit(WARRIOR, 0, at(10, 10));
        int barbarian = world.addUnit(WARRIOR, world.barbarianPlayer(), at(11, 11));
        double before = CombatRules.winChance(world, warrior, at(11, 11));

        BuildingRules.complete(world, city, LIGHTHOUSE);
        BuildingRules.complete(world, city, GREAT_WALL);
        UnitRules.endTurn(world);

        assertThat(world.units().moves(ship)).isEqualTo(4 * world.moveScale());
        assertThat(world.units().moves(warrior)).isEqualTo(world.moveScale());
        assertThat(world.units().exists(barbarian)).isTrue();
        assertThat(CombatRules.winChance(world, warrior, at(11, 11))).isGreaterThan(before);
    }

    /** Долголетие: рост прибавляет городу двух жителей вместо одного. */
    @Test
    void longevityGrowsTwoCitizens() {
        World world = world(RULES);
        int city = CityFounding.found(world, 0, at(6, 6), "Home");
        BuildingRules.complete(world, city, LONGEVITY);
        world.cities().setFoodStock(city, CityWorkers.growthFood(world, city));
        CityProduction.endTurn(world, city);
        assertThat(world.cities().population(city)).isEqualTo(3);
    }

    /** Теория эволюции сразу даёт две технологии: изучаемую и следующую. */
    @Test
    void evolutionGrantsTwoTechs() {
        World world = world(RULES);
        int city = CityFounding.found(world, 0, at(6, 6), "Home");
        ResearchRules.setResearch(world, 0, WRITING);
        BuildingRules.complete(world, city, EVOLUTION);
        int known = 0;
        for (int tech = 0; tech < TECHS.size(); tech++) {
            known += world.players().knows(0, tech) ? 1 : 0;
        }
        assertThat(world.players().knows(0, WRITING)).isTrue();
        assertThat(known).isEqualTo(2);
    }

    /** Великая библиотека: технологию, известную двум знакомым державам, владелец получает в конце хода. */
    @Test
    void greatLibraryGivesTechKnownByTwoContacts() {
        World world = world(RULES);
        int city = CityFounding.found(world, 0, at(6, 6), "Home");
        CityFounding.found(world, 1, at(30, 6), "First");
        CityFounding.found(world, 2, at(30, 30), "Second");
        BuildingRules.complete(world, city, LIBRARY);
        world.players().learn(1, EDUCATION);
        world.players().learn(2, EDUCATION);
        world.diplomacy().setContact(0, 1);
        ResearchRules.endTurn(world, 0);
        assertThat(world.players().knows(0, EDUCATION)).isFalse();

        world.diplomacy().setContact(0, 2);
        ResearchRules.endTurn(world, 0);
        assertThat(world.players().knows(0, EDUCATION)).isTrue();
    }

    /** Смит платит за торговые постройки; Колосс прибавляет торговлю только клетке, которая её уже даёт. */
    @Test
    void smithPaysCommercialUpkeepAndColossusAddsTradeToTradeTiles() {
        World world = world(RULES);
        int city = CityFounding.found(world, 0, at(16, 16), "Port");
        world.addBuilding(city, MARKET);
        assertThat(BuildingRules.maintenance(world, city)).isEqualTo(1);
        BuildingRules.complete(world, city, SMITH);
        assertThat(BuildingRules.maintenance(world, city)).isZero();

        BuildingRules.complete(world, city, COLOSSUS);
        assertThat(BuildingRules.tileBonus(world, city, at(18, 16), 2)).isEqualTo(1);
        assertThat(BuildingRules.tileBonus(world, city, at(15, 15), 2)).isZero();
    }
}
