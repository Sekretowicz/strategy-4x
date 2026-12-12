package dev.game4x.desktop;

import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.civ3.BiqFile;
import dev.game4x.civ3.Civ3Buildings;
import dev.game4x.civ3.Civ3Scenario;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.mapgen.MapGenerator;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Карты из генератора ядра для прототипа. Типы рельефа берутся из стандартных правил Civ3,
 * а без установленной игры — условные.
 */
final class GeneratedMap {

    private final List<TerrainDef> terrainTypes;
    private final List<ResourceDef> resourceTypes;
    private final Map<String, Integer> resourceIcons;
    private final GameRules rules;
    /** Правила Civ3, из которых взяты числа; {@code null} — Civ3 нет. */
    private final BiqFile biq;
    private final List<UnitDef> unitTypes;
    private final Map<String, Integer> unitIcons;
    private final Set<String> rangedUnits;
    private final List<TechDef> techs;
    /** Цивилизации правил; нулевая — варвары, игрокам она не достаётся. */
    private final List<CivDef> civs;
    private final Map<String, Integer> civColors;
    private final Map<String, int[]> techPositions;
    private final Map<String, String> techPediaKeys;
    private final Map<String, String> unitPediaKeys;
    private final List<String> eraPediaKeys;
    private final Map<String, List<String>> techBuildings;
    private final Map<String, Integer> civCultures;
    private final Map<String, String[]> civWords;
    private final List<List<String>> eraResearchers;
    private final Map<String, String> civPediaKeys;
    private final Map<String, Integer> civNumbers;
    private final List<BuildingDef> buildings;
    private final Map<String, String> buildingPediaKeys;

    GeneratedMap(Optional<Civ3Install> civ3) {
        Optional<BiqFile> rules = civ3.map(install -> install.root().resolve("Conquests").resolve("conquests.biq"))
                .filter(Files::isRegularFile)
                .map(BiqFile::read);
        this.biq = rules.orElse(null);
        this.terrainTypes = rules.map(Civ3Scenario::terrainTypes).orElseGet(GeneratedMap::stubTerrain);
        // Без Civ3 ресурсов нет: брать их описания пока больше неоткуда.
        this.resourceTypes = rules.map(Civ3Scenario::resourceTypes).orElse(List.of());
        this.resourceIcons = rules.map(Civ3Scenario::resourceIcons).orElse(Map.of());
        this.unitTypes = rules.map(Civ3Scenario::unitTypes).orElse(List.of(
                new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(UnitRules.TAG_FOUNDS_CITY, UnitRules.TAG_BUILDABLE),
                        List.of(), List.of(), 2),
                new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of())));
        this.unitIcons = rules.map(Civ3Scenario::unitIcons).orElse(Map.of());
        this.rangedUnits = rules.map(Civ3Scenario::rangedUnits).orElse(Set.of());
        this.techs = rules.map(Civ3Scenario::techs).orElse(List.of());
        this.civs = rules.map(Civ3Scenario::civs).orElse(List.of());
        this.civColors = rules.map(Civ3Scenario::civColors).orElse(Map.of());
        this.techPositions = rules.map(Civ3Scenario::techPositions).orElse(Map.of());
        this.techPediaKeys = rules.map(Civ3Scenario::techPediaKeys).orElse(Map.of());
        this.unitPediaKeys = rules.map(Civ3Scenario::unitPediaKeys).orElse(Map.of());
        this.eraPediaKeys = rules.map(Civ3Scenario::eraPediaKeys).orElse(List.of());
        this.techBuildings = rules.map(Civ3Scenario::techBuildings).orElse(Map.of());
        this.civCultures = rules.map(Civ3Scenario::civCultures).orElse(Map.of());
        this.civWords = rules.map(Civ3Scenario::civWords).orElse(Map.of());
        this.eraResearchers = rules.map(Civ3Scenario::eraResearchers).orElse(List.of());
        this.civPediaKeys = rules.map(Civ3Scenario::civPediaKeys).orElse(Map.of());
        this.civNumbers = rules.map(Civ3Scenario::civNumbers).orElse(Map.of());
        // Без Civ3 построек нет: брать их описания пока больше неоткуда.
        this.buildings = rules.map(Civ3Buildings::defs).orElse(List.of());
        this.buildingPediaKeys = rules.map(Civ3Buildings::pediaKeys).orElse(Map.of());
        // Без Civ3 — те же числа, что в её стандартных правилах.
        this.rules = rules.map(Civ3Scenario::gameRules).orElse(new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1,
                List.of(new ExperienceLevel("Conscript", 2, 34, 500), new ExperienceLevel("Regular", 3, 50, 250),
                        new ExperienceLevel("Veteran", 4, 58, 125), new ExperienceLevel("Elite", 5, 66, 0)), 1,
                240, 4, 50, 50, List.of(), 2, 3, 20, 10, 6).withMood(new dev.game4x.core.data.MoodParams(2, 2, 1, 6, 20, 20, 2)));
    }

    /** Типы юнитов партии: из правил Civ3, а без неё — поселенец и воин с условными числами. */
    List<UnitDef> unitTypes() {
        return unitTypes;
    }

    /** Место рамки технологии на экране научного советника по её id. */
    Map<String, int[]> techPositions() {
        return techPositions;
    }

    /** Ключ записи цивилопедии по id технологии: по нему находится её значок. */
    Map<String, String> techPediaKeys() {
        return techPediaKeys;
    }

    /** Ключ записи цивилопедии по id типа юнита. */
    Map<String, String> unitPediaKeys() {
        return unitPediaKeys;
    }

    /** Ключи записей цивилопедии эпох по порядку. */
    List<String> eraPediaKeys() {
        return eraPediaKeys;
    }

    /** Ключи цивилопедии построек, которые открывает технология, по её id. */
    Map<String, List<String>> techBuildings() {
        return techBuildings;
    }

    /** Культурная группа цивилизации по её id. */
    Map<String, String[]> civWords() {
        return civWords;
    }

    /** Как народ зовёт учёных в каждой эпохе. */
    List<List<String>> eraResearchers() {
        return eraResearchers;
    }

    /** Ключ записи цивилопедии по id цивилизации: по нему находятся портреты правителя. */
    Map<String, String> civPediaKeys() {
        return civPediaKeys;
    }

    /** Номер записи цивилизации в правилах по её id: блок её реплик на переговорах. */
    Map<String, Integer> civNumbers() {
        return civNumbers;
    }

    Map<String, Integer> civCultures() {
        return civCultures;
    }

    /** Ключ записи цивилопедии по id постройки: по нему находится её значок. */
    Map<String, String> buildingPediaKeys() {
        return buildingPediaKeys;
    }

    /** Номер цвета цивилизации по её id. */
    Map<String, Integer> civColors() {
        return civColors;
    }

    /**
     * Партия на карте: игроков столько, сколько стартовых позиций, каждому — своя цивилизация.
     * Какая кому достанется, решает seed; без Civ3 игроки безымянные.
     */
    World createWorld(WorldMap map, long seed) {
        int players = map.startCount();
        // Оптимальное число городов — по размеру этой карты: стандартный размер берёт число из правил Civ3,
        // любой другой (и карта без Civ3) — оценку по площади.
        int width = map.grid().width();
        int height = map.grid().height();
        GameRules rules = this.rules.withOptimalCities(biq != null
                ? Civ3Scenario.optimalCities(biq, width, height) : Civ3Scenario.estimateOptimalCities(width, height));
        if (civs.size() < 2) {
            return new World(map, rules, unitTypes, players);
        }
        List<CivDef> pool = new ArrayList<>(civs.subList(1, civs.size()));
        SplittableRandom random = new SplittableRandom(seed);
        for (int i = pool.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            CivDef swap = pool.get(i);
            pool.set(i, pool.get(j));
            pool.set(j, swap);
        }
        List<CivDef> chosen = new ArrayList<>();
        for (int player = 0; player < players; player++) {
            chosen.add(pool.get(player % pool.size()));
        }
        return new World(map, rules, unitTypes, techs, chosen, buildings);
    }

    /** Типы юнитов, которые нападают, не сходя с места. */
    Set<String> rangedUnits() {
        return rangedUnits;
    }

    /** Номер значка в листе юнитов Civ3 по id типа. */
    Map<String, Integer> unitIcons() {
        return unitIcons;
    }

    /** Числа правил, по которым на карте основываются города. */
    GameRules rules() {
        return rules;
    }

    /** Номер значка в листе ресурсов Civ3 по id ресурса. */
    Map<String, Integer> resourceIcons() {
        return resourceIcons;
    }

    /**
     * @param width  ширина в координатах сетки; нечётная округляется вниз до чётной
     * @param height при завороте по Y нечётная тоже округляется вниз до чётной
     * @throws IllegalArgumentException если параметры невыполнимы на карте такого размера
     */
    WorldMap create(int width, int height, boolean wrapX, boolean wrapY, MapGenParams params) {
        DiamondGrid grid = new DiamondGrid(width / 2 * 2, wrapY ? height / 2 * 2 : height, wrapX, wrapY);
        return MapGenerator.generate(grid, params, terrainTypes, resourceTypes, true);
    }

    private static List<TerrainDef> stubTerrain() {
        // Без Civ3 взять числа негде: рельеф условный, только чтобы карта собралась.
        List<TerrainDef> stub = new ArrayList<>();
        for (String id : List.of("desert", "plains", "grassland", "tundra", "flood_plain", "hills", "mountains",
                "forest", "jungle", "marsh")) {
            stub.add(new TerrainDef(id, TerrainAxis.ofStandardId(id), id, 1, false, 0, 0, 0, 0, Set.of()));
        }
        for (String id : List.of("coast", "sea", "ocean")) {
            // Метка глубины совпадает с id: "sea" и "ocean"; у побережья её нет.
            stub.add(new TerrainDef(id, TerrainAxis.ofStandardId(id), id, 1, false, 0, 0, 0, 0,
                    id.equals("coast") ? Set.of(TerrainDef.TAG_WATER) : Set.of(TerrainDef.TAG_WATER, id)));
        }
        return stub;
    }
}
