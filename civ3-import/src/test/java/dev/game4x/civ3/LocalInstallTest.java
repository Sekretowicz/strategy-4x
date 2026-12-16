package dev.game4x.civ3;

import dev.game4x.core.data.BombardParams;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BombardRules;
import dev.game4x.core.data.BuildFocus;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.mechanics.CityBorders;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Проверки на настоящих файлах игры. Без local.properties пропускаются. */
class LocalInstallTest {

    @Test
    void everyBundledScenarioSplitsIntoSections() throws IOException {
        Path conquests = conquests();
        List<Path> files;
        try (Stream<Path> scenarios = Files.list(conquests.resolve("Scenarios"))) {
            files = Stream.concat(Stream.of(conquests.resolve("conquests.biq")),
                            scenarios.filter(p -> p.toString().toLowerCase().endsWith(".biq")).sorted())
                    .toList();
        }
        assertThat(files).hasSizeGreaterThan(1);
        for (Path file : files) {
            BiqFile biq = BiqFile.read(file);
            assertThat(biq.sectionNames()).as(file.toString()).isNotEmpty();
        }
    }

    @Test
    void importsScenarioMap() {
        Civ3Scenario scenario = Civ3Scenario.load(conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq"));
        WorldMap map = scenario.map();
        GridTopology grid = map.grid();

        assertThat(scenario.title()).isEqualTo("WWII in the Pacific");
        assertThat(map.terrainTypes()).extracting(TerrainDef::id)
                .startsWith("desert", "plains", "grassland").endsWith("coast", "sea", "ocean");

        Map<String, Integer> histogram = new TreeMap<>();
        for (int i = 0; i < grid.tileCount(); i++) {
            TilePos pos = grid.posAt(i);
            histogram.merge(map.terrainAt(pos).id(), 1, Integer::sum);
            // Под водой — вода, под сушей — суша.
            assertThat(map.baseTerrainAt(pos).isWater()).isEqualTo(map.terrainAt(pos).isWater());
        }
        assertThat(histogram).containsKeys("ocean", "coast", "jungle", "grassland");
        // В сценарии есть реки. У автора карты река может идти и вдоль берега, но не по открытой воде.
        assertThat(map.rivers().edges()).hasSizeGreaterThan(100)
                .allMatch(edge -> !map.terrainAt(edge.a()).isWater() || !map.terrainAt(edge.b()).isWater());
        assertThat(histogram.get("ocean")).isGreaterThan(grid.tileCount() / 3);
    }

    @Test
    void readsStandardResources() {
        BiqFile rules = BiqFile.read(conquests().resolve("conquests.biq"));
        List<ResourceDef> resources = Civ3Rules.resourceTypes(rules);

        assertThat(resources).extracting(ResourceDef::id).contains("horses", "iron", "wheat", "fish");
        ResourceDef horses = resources.stream().filter(r -> r.id().equals("horses")).findFirst().orElseThrow();
        assertThat(horses.kind()).isEqualTo(ResourceDef.Kind.STRATEGIC);
        // В стандартных правилах частота задана только стратегическим ресурсам.
        assertThat(horses.appearancePercent()).isEqualTo(160);
        assertThat(horses.terrains()).contains("grassland", "plains").doesNotContain("ocean", "mountains");
        ResourceDef wheat = resources.stream().filter(r -> r.id().equals("wheat")).findFirst().orElseThrow();
        assertThat(wheat.kind()).isEqualTo(ResourceDef.Kind.BONUS);
        assertThat(wheat.appearancePercent()).isZero();
        assertThat(wheat.food()).isPositive();
        assertThat(Civ3Meta.resourceIcons(rules)).containsKeys("horses", "wheat");
    }

    @Test
    void importsResourcesAndStartsOfScenario() {
        Civ3Scenario scenario = Civ3Scenario.load(conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq"));
        WorldMap map = scenario.map();

        int withResource = 0;
        for (int tile = 0; tile < map.grid().tileCount(); tile++) {
            withResource += map.resourceAt(tile) != null ? 1 : 0;
        }
        assertThat(withResource).isGreaterThan(20);
        assertThat(map.startCount()).isPositive();
        for (int player = 0; player < map.startCount(); player++) {
            assertThat(map.isWater(map.startTile(player))).isFalse();
        }
    }

    @Test
    void readsStandardGameRules() {
        GameRules rules = Civ3Rules.gameRules(BiqFile.read(conquests().resolve("conquests.biq")));

        assertThat(rules.foodPerCitizen()).isEqualTo(2);
        assertThat(rules.townMaxSize()).isEqualTo(6);
        assertThat(rules.cityMaxSize()).isEqualTo(12);
        assertThat(rules.minCityDistance()).isEqualTo(2);
        assertThat(rules.fortifyDefensePercent()).isEqualTo(25);
        assertThat(rules.fortressDefensePercent()).isEqualTo(50);
        assertThat(rules.job(dev.game4x.core.data.Job.FORTRESS).turns()).isEqualTo(16);
    }

    @Test
    void importsCitiesOfScenario() {
        Civ3Scenario scenario = Civ3Scenario.load(conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq"));
        World world = scenario.world();

        assertThat(world.cities().count()).isGreaterThan(20);
        assertThat(world.playerCount()).isGreaterThan(1);
        List<String> names = new ArrayList<>();
        for (int city = 0; city < world.cities().count(); city++) {
            names.add(world.cities().name(city));
            int tile = world.cities().tile(city);
            assertThat(world.map().isWater(tile)).as(world.cities().name(city)).isFalse();
            assertThat(world.cityAt(tile)).isEqualTo(city);
            assertThat(world.tileOwner(tile)).isEqualTo(world.cities().owner(city));
            assertThat(world.cities().population(city)).isPositive();
            assertThat(CityYield.cityFood(world, city)).isGreaterThanOrEqualTo(2);
        }
        assertThat(names).contains("Tokyo", "Manila");
    }

    @Test
    void scenarioCitiesKeepTheirCultureAndBorders() {
        Civ3Scenario scenario = Civ3Scenario.load(conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq"));
        World world = scenario.world();

        assertThat(world.rules().borderFactor()).isEqualTo(10);
        int[] owned = new int[world.cities().count()];
        for (int tile = 0; tile < world.map().grid().tileCount(); tile++) {
            if (world.tileBorderCity(tile) != World.NONE) {
                owned[world.tileBorderCity(tile)]++;
            }
        }
        int widened = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            int level = CityBorders.borderLevel(world.rules(), world.cities().culture(city));
            // В сценарии у городов от десятков до сотни с лишним культуры: одно-два расширения.
            assertThat(level).as(world.cities().name(city)).isBetween(0, 2);
            widened += level > 0 ? 1 : 0;
            // Больше клеток, чем в его границах, городу не достаётся.
            int[] area = new int[49];
            assertThat(owned[city]).as(world.cities().name(city))
                    .isBetween(1, CityBorders.borderArea(world, world.cities().tile(city), level + 1, area));
        }
        assertThat(widened).isGreaterThan(world.cities().count() / 2);
        // Чунцин — сотня культуры, но соседи тесно: границы шире начальных, хотя и не все 37 клеток.
        int widest = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            widest = Math.max(widest, owned[city]);
            if (world.cities().name(city).equals("Chunking")) {
                assertThat(world.cities().culture(city)).isEqualTo(100);
                assertThat(owned[city]).isGreaterThan(9);
            }
        }
        // У кого соседей нет, тот получил больше рабочей округи.
        assertThat(widest).isGreaterThan(21);
    }

    @Test
    void readsStandardUnitTypes() {
        BiqFile rules = BiqFile.read(conquests().resolve("conquests.biq"));
        List<UnitDef> units = Civ3Rules.unitTypes(rules);

        UnitDef settler = units.stream().filter(u -> u.id().equals("settler")).findFirst().orElseThrow();
        assertThat(settler.tags()).contains(UnitTags.TAG_FOUNDS_CITY);
        assertThat(settler.cost()).isEqualTo(30);
        assertThat(settler.moves()).isEqualTo(1);
        UnitDef warrior = units.stream().filter(u -> u.id().equals("warrior")).findFirst().orElseThrow();
        assertThat(warrior.attack()).isEqualTo(1);
        assertThat(warrior.defense()).isEqualTo(1);
        assertThat(warrior.cost()).isEqualTo(10);
        assertThat(warrior.tags()).doesNotContain(UnitTags.TAG_FOUNDS_CITY, UnitTags.TAG_SEA);
        UnitDef horseman = units.stream().filter(u -> u.id().equals("horseman")).findFirst().orElseThrow();
        assertThat(horseman.moves()).isEqualTo(2);
        UnitDef galley = units.stream().filter(u -> u.id().equals("galley")).findFirst().orElseThrow();
        assertThat(galley.tags()).contains(UnitTags.TAG_SEA);
        // Перевозка: галера берёт сухопутных, морская пехота нападает с борта, воин — нет.
        assertThat(galley.capacity()).isPositive();
        assertThat(warrior.capacity()).isZero();
        assertThat(warrior.tags()).doesNotContain(UnitTags.TAG_AMPHIBIOUS);
        UnitDef marine = units.stream().filter(u -> u.id().equals("marine")).findFirst().orElseThrow();
        assertThat(marine.tags()).contains(UnitTags.TAG_AMPHIBIOUS);
        assertThat(Civ3Meta.unitIcons(rules)).containsKeys("settler", "warrior");
        // Лучник стреляет с места, воин подбегает.
        assertThat(Civ3Meta.rangedUnits(rules)).contains("archer").doesNotContain("warrior", "swordsman");
        // С начала игры строят тех, кому не нужна технология: поселенец стоит двух жителей.
        assertThat(settler.populationCost()).isEqualTo(2);
        // Четыре уровня опыта со здоровьем 2, 3, 4, 5; юнит появляется обычным.
        var gameRules = Civ3Rules.gameRules(rules);
        assertThat(gameRules.experience()).extracting(level -> level.hitPoints()).containsExactly(2, 3, 4, 5);
        assertThat(gameRules.experience().get(gameRules.startExperience()).name()).isEqualTo("Regular");
        assertThat(gameRules.experience().get(1).retreatPercent()).isBetween(1, 99);
        assertThat(units.stream().filter(u -> u.tags().contains(UnitTags.TAG_BUILDABLE)).map(UnitDef::id))
                .contains("settler", "worker", "warrior", "horseman", "tank").doesNotContain("leader", "army");
        assertThat(warrior.requiresTech()).isNull();
        assertThat(horseman.requiresTech()).isEqualTo("horseback_riding");
        // Легионер — только римский; мечник, которого он заменяет, римлянам не положен.
        UnitDef legionary = units.stream().filter(u -> u.id().equals("legionary")).findFirst().orElseThrow();
        assertThat(legionary.civs()).containsExactly("rome");
        UnitDef swordsman = units.stream().filter(u -> u.id().equals("swordsman")).findFirst().orElseThrow();
        assertThat(swordsman.civs()).contains("egypt").doesNotContain("rome");
        assertThat(warrior.civs()).contains("rome");
        assertThat(settler.civs()).isEmpty();
        // Копий типа ради второй роли ИИ в списке нет: у пехотинца обе роли на одном типе.
        assertThat(units.stream().map(UnitDef::id)).doesNotHaveDuplicates().noneMatch(id -> id.startsWith("unit_"));
        var rifleman = units.stream().filter(t -> t.id().equals("rifleman")).findFirst().orElseThrow();
        assertThat(rifleman.tags()).contains("ai_offense", "ai_defense", "buildable");
        assertThat(warrior.tags()).contains("ai_offense").doesNotContain("ai_defense");
        assertThat(settler.tags()).contains("ai_settle");
    }

    @Test
    void readsCivilizationsAndTechs() {
        BiqFile rules = BiqFile.read(conquests().resolve("conquests.biq"));
        var techs = Civ3Rules.techs(rules);
        var civs = Civ3Rules.civs(rules);

        var bronze = techs.stream().filter(t -> t.id().equals("bronze_working")).findFirst().orElseThrow();
        assertThat(bronze.era()).isZero();
        assertThat(bronze.requires()).isEmpty();
        var iron = techs.stream().filter(t -> t.id().equals("iron_working")).findFirst().orElseThrow();
        assertThat(iron.requires()).containsExactly("bronze_working");
        assertThat(techs.stream().filter(t -> t.id().equals("feudalism")).findFirst().orElseThrow().era()).isEqualTo(1);

        // Торговлю через море и океан открывают флаги технологий.
        assertThat(techs.stream().filter(t -> t.tags().contains(TechDef.TAG_SEA_TRADE)).map(TechDef::id))
                .containsExactly("astronomy");
        assertThat(techs.stream().filter(t -> t.tags().contains(TechDef.TAG_OCEAN_TRADE)).map(TechDef::id))
                .containsExactlyInAnyOrder("navigation", "magnetism");
        // Дипломатию открывают другие биты тех же флагов (номера сняты дампом conquests.biq).
        assertThat(techsWith(techs, TechDef.TAG_EMBASSY)).contains("writing");
        assertThat(techsWith(techs, TechDef.TAG_ALLIANCE)).contains("writing");
        assertThat(techsWith(techs, TechDef.TAG_PROTECTION)).contains("nationalism");
        assertThat(techsWith(techs, TechDef.TAG_EMBARGO)).contains("nationalism");
        assertThat(techsWith(techs, TechDef.TAG_PASSAGE)).contains("map_making");
        assertThat(techsWith(techs, TechDef.TAG_MAP_TRADE)).contains("navigation");
        assertThat(techsWith(techs, TechDef.TAG_CONTACT_TRADE)).contains("printing_press");

        var rome = civs.stream().filter(c -> c.id().equals("rome")).findFirst().orElseThrow();
        assertThat(rome.name()).isEqualTo("Rome");
        assertThat(rome.adjective()).isEqualTo("Roman");
        assertThat(rome.leader()).isEqualTo("Caesar");
        assertThat(rome.cityNames().get(0)).isEqualTo("Rome");
        assertThat(rome.traits()).containsExactlyInAnyOrder("militaristic", "commercial");
        assertThat(rome.startTechs()).containsExactlyInAnyOrder("warrior_code", "alphabet");
        assertThat(Civ3Meta.civColors(rules)).containsKey("rome");
        // Пристрастия ИИ в производстве: «build often»; «build never» в стандартных правилах пуст.
        assertThat(rome.buildOften()).containsExactlyInAnyOrder(BuildFocus.OFFENSE, BuildFocus.DEFENSE,
                BuildFocus.GROWTH, BuildFocus.PRODUCTION);
        assertThat(rome.buildNever()).isEmpty();
        assertThat(civs.stream().filter(c -> c.id().equals("england")).findFirst().orElseThrow().buildOften())
                .containsExactlyInAnyOrder(BuildFocus.NAVAL, BuildFocus.WEALTH, BuildFocus.TRADE, BuildFocus.CULTURE);
        // Рим — средиземноморская группа, Китай — азиатская, Англия — европейская.
        assertThat(Civ3Meta.civCultures(rules)).containsEntry("rome", 2).containsEntry("china", 4)
                .containsEntry("england", 1);
        int[] bronzeBox = Civ3Meta.techPositions(rules).get("bronze_working");
        assertThat(bronzeBox[0]).isBetween(1, 1023);
        assertThat(bronzeBox[1]).isBetween(1, 767);
        assertThat(Civ3Meta.techPediaKeys(rules)).containsEntry("bronze_working", "TECH_Bronze_Working");
        assertThat(Civ3Meta.techBuildings(rules).get("industrialization")).contains("BLDG_Factory", "BLDG_Coal_Plant");
        assertThat(Civ3Meta.unitPediaKeys(rules)).containsEntry("warrior", "PRTO_Warrior");
        assertThat(Civ3Meta.techBuildings(rules).get("pottery")).containsExactly("BLDG_Granary");

        var gameRules = Civ3Rules.gameRules(rules);
        assertThat(gameRules.techRate()).isEqualTo(240);
        assertThat(gameRules.minResearchTurns()).isEqualTo(4);
        assertThat(gameRules.maxResearchTurns()).isEqualTo(50);
        // Работы рабочих: дорога 6, орошение 8, шахта 12 базовых ходов; по дороге втрое быстрее.
        assertThat(gameRules.job(dev.game4x.core.data.Job.ROAD).turns()).isEqualTo(6);
        assertThat(gameRules.job(dev.game4x.core.data.Job.IRRIGATION).turns()).isEqualTo(8);
        assertThat(gameRules.job(dev.game4x.core.data.Job.MINE).turns()).isEqualTo(12);
        assertThat(gameRules.roadMoveDivisor()).isEqualTo(3);
        var worker = Civ3Rules.unitTypes(rules).stream().filter(u -> u.id().equals("worker")).findFirst().orElseThrow();
        assertThat(worker.tags()).contains("work_road", "work_mine", "work_irrigation", "work_fortress",
                UnitTags.TAG_JOINS_CITY).doesNotContain(UnitTags.TAG_PILLAGE);
        var warrior = Civ3Rules.unitTypes(rules).stream().filter(u -> u.id().equals("warrior")).findFirst().orElseThrow();
        assertThat(warrior.tags()).contains(UnitTags.TAG_PILLAGE).doesNotContain(UnitTags.TAG_JOINS_CITY);
        var terrain = Civ3Rules.terrainTypes(rules);
        var hills = terrain.stream().filter(t -> t.id().equals("hills")).findFirst().orElseThrow();
        assertThat(hills.mineShields()).isEqualTo(2);
        assertThat(hills.irrigationFood()).isZero();
        assertThat(terrain.stream().filter(t -> t.id().equals("forest")).findFirst().orElseThrow().mineShields()).isZero();
    }

    @Test
    void scenarioPlayersAreCivilizationsWithTheirStartingKnowledge() {
        World world = Civ3Scenario.load(conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq")).world();

        List<String> names = new java.util.ArrayList<>();
        int knownByFirst = 0;
        for (int player = 0; player < world.playerCount(); player++) {
            if (world.players().playerCiv(player) != null) {
                names.add(world.players().playerCiv(player).name());
            }
        }
        for (int tech = 0; tech < world.techs().size(); tech++) {
            knownByFirst += world.players().knows(0, tech) ? 1 : 0;
        }
        assertThat(names).contains("Japan", "China", "United States");
        // Война идёт в новейшее время: прежние эпохи игрокам известны целиком.
        assertThat(knownByFirst).isGreaterThan(20);
    }

    @Test
    void lockedAlliancesOfScenarioFixWarAndPeace() {
        Path file = conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq");
        World world = Civ3Scenario.load(file).world();

        assertThat(Civ3WorldBuilder.allianceNames(BiqFile.read(file))).contains("Allies", "Japanese Empire");
        int japan = -1;
        for (int player = 0; player < world.playerCount(); player++) {
            if (world.players().playerCiv(player) != null && world.players().playerCiv(player).name().equals("Japan")) {
                japan = player;
            }
        }
        assertThat(japan).isNotNegative();
        // Япония воюет со всеми, союзники между собой в мире; ни то ни другое не изменить.
        for (int player = 0; player < world.playerCount(); player++) {
            for (int other = 0; other < world.playerCount(); other++) {
                if (player == other) {
                    continue;
                }
                assertThat(world.diplomacy().relationLocked(player, other)).isTrue();
                assertThat(world.diplomacy().atWar(player, other)).isEqualTo(player == japan || other == japan);
            }
        }
        assertThat(DiplomacyRules.canMakePeace(world, japan, japan == 0 ? 1 : 0))
                .isEqualTo(DiplomacyRules.Peace.LOCKED);

        // В наполеоновском сценарии коалиций две, а большинство держав свободны.
        World europe = Civ3Scenario.load(conquests().resolve("Conquests/8 Napoleonic Europe.biq")).world();
        int france = -1;
        int britain = -1;
        int russia = -1;
        int denmark = -1;
        for (int player = 0; player < europe.playerCount(); player++) {
            String name = europe.players().playerCiv(player) == null ? "" : europe.players().playerCiv(player).name();
            france = name.equals("France") ? player : france;
            britain = name.equals("Britain") ? player : britain;
            russia = name.equals("Russia") ? player : russia;
            denmark = name.equals("Denmark") ? player : denmark;
        }
        assertThat(europe.diplomacy().atWar(france, britain)).isTrue();
        assertThat(DiplomacyRules.canMakePeace(europe, france, britain)).isEqualTo(DiplomacyRules.Peace.LOCKED);
        assertThat(DiplomacyRules.canDeclareWar(europe, france, denmark)).isEqualTo(DiplomacyRules.War.LOCKED);
        assertThat(europe.diplomacy().atWar(france, russia)).isFalse();
        assertThat(DiplomacyRules.canDeclareWar(europe, france, russia)).isEqualTo(DiplomacyRules.War.OK);

        // Флаг «Starts with Embassies» стоит у всех держав сценария: посольства и знакомство с начала.
        assertThat(europe.diplomacy().hasEmbassy(france, russia)).isTrue();
        assertThat(europe.diplomacy().hasEmbassy(russia, denmark)).isTrue();
        assertThat(europe.diplomacy().hasContact(russia, denmark)).isTrue();
        World mesopotamia = Civ3Scenario.load(conquests().resolve("Conquests/1 Mesopotamia.biq")).world();
        assertThat(mesopotamia.diplomacy().hasEmbassy(0, 1)).isFalse();
    }

    @Test
    void importsUnitsOfScenario() {
        World world = Civ3Scenario.load(conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq")).world();

        int units = 0;
        int aboard = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit)) {
                continue;
            }
            units++;
            // Корабли стоят на воде или в портах, самолёты — на базах и авианосцах, остальные — на суше; так же
            // считают наши правила.
            if (world.units().air(unit) && world.map().isWater(world.units().tile(unit))) {
                aboard++;
                assertThat(world.units().def(world.units().carrier(unit)).tags()).contains(TransportRules.TAG_CARRIES_AIR);
            }
            assertThat(UnitMovement.canStand(world, unit, world.units().tile(unit)))
                    .as("%s at %s", world.units().def(unit).id(), world.map().grid().posAt(world.units().tile(unit)))
                    .isEqualTo(UnitMovement.Move.OK);
        }
        assertThat(units).isGreaterThan(50);
        // Самолёты в море сценарий держит на авианосцах, и аэродромы на карте у него есть.
        assertThat(aboard).isGreaterThan(10);
        int airfields = 0;
        for (int tile = 0; tile < world.map().grid().tileCount(); tile++) {
            airfields += Job.AIRFIELD.in(world.tileImprovements(tile)) ? 1 : 0;
        }
        assertThat(airfields).isEqualTo(2);
    }

    @Test
    void readsBombardmentAndMissilesOfStandardRules() {
        BiqFile biq = BiqFile.read(conquests().resolve("conquests.biq"));
        Map<String, UnitDef> units = new TreeMap<>();
        for (UnitDef def : Civ3Rules.unitTypes(biq)) {
            units.put(def.id(), def);
        }

        UnitDef cruise = units.get("cruise_missile");
        assertThat(cruise.bombard()).isEqualTo(16);
        assertThat(cruise.bombardRange()).isEqualTo(4);
        assertThat(cruise.rateOfFire()).isEqualTo(3);
        assertThat(cruise.tags()).contains(BombardRules.TAG_ONE_SHOT, BombardRules.TAG_LETHAL_LAND,
                BombardRules.TAG_LETHAL_SEA);
        // Артиллерия не убивает и не расходуется; фрегат стреляет на клетку.
        assertThat(units.get("artillery").bombard()).isEqualTo(12);
        assertThat(units.get("artillery").tags()).doesNotContain(BombardRules.TAG_ONE_SHOT,
                BombardRules.TAG_LETHAL_LAND);
        assertThat(units.get("frigate").bombardRange()).isEqualTo(1);
        // Тактическую ракету возит только атомная подлодка; эсминец с тем же «видит невидимых» — нет.
        assertThat(units.get("tactical_nuke").tags()).contains(TransportRules.TAG_TACTICAL);
        assertThat(units.get("nuclear_submarine").tags()).contains(TransportRules.TAG_CARRIES_MISSILES);
        assertThat(units.get("nuclear_submarine").capacity()).isEqualTo(1);
        assertThat(units.get("destroyer").tags()).doesNotContain(TransportRules.TAG_CARRIES_MISSILES);
        assertThat(units.get("carrier").tags()).contains(TransportRules.TAG_CARRIES_AIR);
        assertThat(Civ3Rules.gameRules(biq).bombard()).isEqualTo(new BombardParams(16, 16, 50, 5, 10, 4));
    }

    @Test
    void readsAirMissionsAndAirDefenseOfStandardRules() {
        BiqFile biq = BiqFile.read(conquests().resolve("conquests.biq"));
        Map<String, UnitDef> units = new TreeMap<>();
        for (UnitDef def : Civ3Rules.unitTypes(biq)) {
            units.put(def.id(), def);
        }

        // Истребитель бомбит и перехватывает, бомбардировщик только бомбит, вертолёт — ни то ни другое.
        assertThat(units.get("fighter").tags()).contains(AirRules.TAG_BOMBS, AirRules.TAG_INTERCEPTS);
        assertThat(units.get("bomber").tags()).contains(AirRules.TAG_BOMBS, BombardRules.TAG_LETHAL_LAND,
                BombardRules.TAG_LETHAL_SEA).doesNotContain(AirRules.TAG_INTERCEPTS);
        assertThat(units.get("bomber").bombard()).isEqualTo(12);
        assertThat(units.get("bomber").range()).isEqualTo(10);
        assertThat(units.get("helicopter").tags()).doesNotContain(AirRules.TAG_BOMBS, AirRules.TAG_INTERCEPTS);
        assertThat(units.get("stealth_bomber").tags()).contains(AirRules.TAG_STEALTH);
        assertThat(units.get("bomber").tags()).doesNotContain(AirRules.TAG_STEALTH);
        // ПВО — последнее число записи; у невидимок перед ним список целей, и место другое.
        assertThat(units.get("flak").airDefense()).isEqualTo(2);
        assertThat(units.get("mobile_sam").airDefense()).isEqualTo(4);
        assertThat(units.get("destroyer").airDefense()).isEqualTo(1);
        assertThat(units.get("aegis_cruiser").airDefense()).isEqualTo(3);
        assertThat(units.get("stealth_bomber").airDefense()).isZero();
        assertThat(units.get("infantry").airDefense()).isZero();
        for (BuildingDef def : Civ3Buildings.defs(biq)) {
            int power = 0;
            for (Modifier modifier : def.modifiers()) {
                power += modifier.stat() == Stat.AIR_DEFENSE ? modifier.flat() : 0;
            }
            assertThat(power).as(def.name()).isEqualTo(def.name().equals("SAM Missile Battery") ? 8 : 0);
        }
    }

    @Test
    void readsStandardTerrainRules() {
        List<TerrainDef> terrains = Civ3Rules.terrainTypes(BiqFile.read(conquests().resolve("conquests.biq")));

        assertThat(terrains).hasSize(14);
        TerrainDef hills = terrains.get(5);
        assertThat(hills.id()).isEqualTo("hills");
        assertThat(hills.name()).isEqualTo("Hills");
        assertThat(hills.moveCost()).isEqualTo(2);
        assertThat(hills.defenseBonusPercent()).isEqualTo(50);
        assertThat(terrains.get(2).food()).isEqualTo(2);
        assertThat(terrains.get(13).isWater()).isTrue();
        // Города нельзя основать в горах и на вулкане; на холмах и в лесу — можно.
        assertThat(terrains.get(6).allowsCities()).isFalse();
        assertThat(terrains.get(10).allowsCities()).isFalse();
        assertThat(hills.allowsCities()).isTrue();
        assertThat(terrains.get(7).allowsCities()).isTrue();
    }

    @Test
    void rulesOnlyFileHasNoMap() {
        // Путь — до лямбды: иначе assertThatThrownBy ловит отказ assumeTrue, и без Civ3 тест падает, а не пропускается.
        Path biq = conquests().resolve("conquests.biq");
        assertThatThrownBy(() -> Civ3Scenario.load(biq))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no map");
    }

    private static Path conquests() {
        var root = LocalCiv3.root();
        assumeTrue(root.isPresent(), "Civ3 is not installed locally");
        return root.get().resolve("Conquests");
    }

    private static List<String> techsWith(List<TechDef> techs, String tag) {
        return techs.stream().filter(t -> t.tags().contains(tag)).map(TechDef::id).toList();
    }
}
