package dev.game4x.core.headless;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.BombardParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.OccupationParams;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.mapgen.MapGenerator;
import dev.game4x.core.rules.BombardRules;
import dev.game4x.core.rules.DiplomacyRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Партия для прогонов без окна и без файлов Civ3: карта из генератора и правила, в которых работает всё, что
 * умеет ядро, — война, варвары на суше и на море, настроение, захваченные города, формы правления, сделки,
 * технологии, железные дороги, обстрел, победа. Числа взяты из стандартных правил Civ3 и импортёра, а где их
 * нет — условные; это проверка механики, а не баланса.
 */
final class HeadlessFixture {

    static final List<TerrainDef> TERRAINS = List.of(
            land("desert", 1, 0, 1, 0, 10, 1, 1),
            land("plains", 1, 1, 1, 0, 10, 1, 0),
            land("grassland", 1, 2, 0, 0, 10, 1, 0),
            land("tundra", 1, 1, 0, 0, 10, 0, 0),
            land("flood_plain", 1, 3, 0, 0, 10, 1, 0),
            land("hills", 2, 1, 0, 0, 50, 1, 3),
            new TerrainDef("mountains", TerrainAxis.ofStandardId("mountains"), "Mountains", 3, false, 0, 1, 0, 100,
                    Set.of(TerrainDef.TAG_NO_CITIES), 0, 2, 1),
            land("forest", 2, 1, 2, 0, 25, 0, 0),
            land("jungle", 2, 1, 0, 0, 25, 0, 0),
            land("marsh", 2, 1, 0, 0, 20, 0, 0),
            water("coast", Set.of(TerrainDef.TAG_WATER)),
            water("sea", Set.of(TerrainDef.TAG_WATER, TerrainDef.TAG_SEA)),
            water("ocean", Set.of(TerrainDef.TAG_WATER, TerrainDef.TAG_OCEAN)));

    static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("wheat", "Wheat", ResourceDef.Kind.BONUS, 2, 0, 0, 0, Set.of("plains", "flood_plain")),
            new ResourceDef("game", "Game", ResourceDef.Kind.BONUS, 2, 0, 0, 0, Set.of("forest", "tundra")),
            new ResourceDef("fish", "Fish", ResourceDef.Kind.BONUS, 2, 0, 0, 0, Set.of("coast")),
            new ResourceDef("iron", "Iron", ResourceDef.Kind.STRATEGIC, 0, 1, 0, 160, Set.of("hills", "mountains")),
            new ResourceDef("horses", "Horses", ResourceDef.Kind.STRATEGIC, 0, 0, 1, 160,
                    Set.of("plains", "grassland")),
            new ResourceDef("wine", "Wine", ResourceDef.Kind.LUXURY, 0, 0, 2, 0, Set.of("hills", "grassland")),
            new ResourceDef("silk", "Silk", ResourceDef.Kind.LUXURY, 0, 0, 2, 0, Set.of("forest", "jungle")));

    static final List<TechDef> TECHS = List.of(
            new TechDef("bronze_working", "Bronze Working", 2, 0, List.of(), false),
            new TechDef("alphabet", "Alphabet", 2, 0, List.of(), false),
            new TechDef("horseback", "Horseback Riding", 2, 0, List.of(), false),
            new TechDef("writing", "Writing", 4, 0, List.of("alphabet"), false,
                    Set.of(TechDef.TAG_EMBASSY, TechDef.TAG_ALLIANCE)),
            new TechDef("map_making", "Map Making", 4, 0, List.of("alphabet"), false, Set.of(TechDef.TAG_PASSAGE)),
            new TechDef("mathematics", "Mathematics", 5, 0, List.of("alphabet", "bronze_working"), false),
            new TechDef("monarchy", "Monarchy", 6, 0, List.of("writing"), false),
            new TechDef("navigation", "Navigation", 8, 1, List.of("map_making"), false,
                    Set.of(TechDef.TAG_SEA_TRADE, TechDef.TAG_MAP_TRADE)),
            new TechDef("nationalism", "Nationalism", 10, 1, List.of("monarchy"), false,
                    Set.of(TechDef.TAG_PROTECTION, TechDef.TAG_EMBARGO)),
            new TechDef("steam", "Steam Engine", 12, 1, List.of("mathematics"), false));

    private static final String BUILDABLE = UnitRules.TAG_BUILDABLE;
    private static final Set<String> SHIP = Set.of(UnitRules.TAG_SEA, BUILDABLE);

    static final List<UnitDef> UNITS = List.of(
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_FOUNDS_CITY), List.of(),
                    List.of(), 2),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(BUILDABLE, WorkRules.TAG_ROAD, WorkRules.TAG_MINE,
                    WorkRules.TAG_IRRIGATION, WorkRules.TAG_FORTRESS, WorkRules.TAG_COLONY, WorkRules.TAG_RAILROAD,
                    UnitRules.TAG_JOINS_CITY), List.of(), List.of(), 1),
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_PILLAGE), List.of("spearman"),
                    List.of()),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_PILLAGE), List.of(), List.of(),
                    0, "bronze_working", null),
            new UnitDef("archer", 30, 3, 2, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_PILLAGE), List.of(), List.of()),
            new UnitDef("horseman", 20, 2, 1, 2, 3, Set.of(BUILDABLE, UnitRules.TAG_PILLAGE), List.of(), List.of(),
                    0, "horseback", null),
            new UnitDef("catapult", 30, 0, 1, 1, 3, Set.of(BUILDABLE), List.of(), List.of(), 0, "mathematics", null,
                    0, 0, 0, 6, 1, 1),
            new UnitDef("galley", 30, 1, 1, 3, 3, SHIP, List.of(), List.of(), 0, "map_making", null, 2),
            new UnitDef("trireme", 40, 2, 2, 3, 3, SHIP, List.of(), List.of(), 0, "map_making", null),
            new UnitDef("frigate", 60, 4, 2, 4, 3, SHIP, List.of(), List.of(), 0, "navigation", null, 2, 0, 0, 2, 1,
                    1),
            new UnitDef("marine", 40, 4, 2, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_AMPHIBIOUS), List.of(), List.of(),
                    0, "navigation", null),
            new UnitDef("cannon", 40, 8, 1, 1, 3, Set.of(BUILDABLE, BombardRules.TAG_LETHAL_LAND), List.of(),
                    List.of(), 0, "steam", null, 0, 0, 0, 8, 2, 1));

    static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("palace", 100, 0, 1, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_CAPITAL),
                    List.of()),
            new BuildingDef("temple", null, BuildingDef.Kind.IMPROVEMENT, 30, 1, 2, null, null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE), List.of(), 2),
            new BuildingDef("barracks", 30, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_VETERAN_LAND),
                    List.of()),
            new BuildingDef("granary", 40, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE),
                    List.of(new Modifier(Stat.FOOD_KEPT, null, 50))),
            new BuildingDef("library", null, BuildingDef.Kind.IMPROVEMENT, 60, 1, 3, "writing", null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE), List.of(new Modifier(Stat.SCIENCE, null, 50))),
            new BuildingDef("marketplace", null, BuildingDef.Kind.IMPROVEMENT, 60, 1, 0, "mathematics", null, null,
                    0, null, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_LUXURY_TRADE),
                    List.of(new Modifier(Stat.TAXES, null, 50), new Modifier(Stat.LUXURY, null, 50))),
            new BuildingDef("harbor", null, BuildingDef.Kind.IMPROVEMENT, 40, 1, 0, "map_making", null, null, 0,
                    null, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_COASTAL, BuildingDef.TAG_WATER_TRADE,
                    BuildingDef.TAG_VETERAN_SEA), List.of()),
            new BuildingDef("aqueduct", 60, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SIZE_CITY),
                    List.of()),
            new BuildingDef("pyramids", null, BuildingDef.Kind.WONDER, 120, 0, 3, "bronze_working", null, null, 0,
                    null, Set.of(BuildingDef.TAG_BUILDABLE), List.of(new Modifier(Stat.SHIELDS, null, 25))),
            new BuildingDef("great_wall", null, BuildingDef.Kind.SMALL_WONDER, 80, 0, 2, null, null, "barracks", 1,
                    null, Set.of(BuildingDef.TAG_BUILDABLE), List.of(new Modifier(Stat.CONTENT_EMPIRE, null, 0, 1))),
            new BuildingDef("wealth", 10, 0, 0, Set.of(BuildingDef.TAG_BUILDABLE),
                    List.of(new Modifier(Stat.WEALTH, null, 0, 8))));

    static final List<JobDef> JOBS = List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.MINE, 12, null),
            new JobDef(Job.IRRIGATION, 8, null), new JobDef(Job.FORTRESS, 12, null),
            new JobDef(Job.COLONY, 6, null), new JobDef(Job.RAILROAD, 12, "steam", List.of("iron")));

    static final List<ExperienceLevel> LEVELS = List.of(new ExperienceLevel("Conscript", 2, 34, 500),
            new ExperienceLevel("Regular", 3, 50, 250), new ExperienceLevel("Veteran", 4, 58, 125),
            new ExperienceLevel("Elite", 5, 66, 0));

    static final OccupationParams OCCUPATION = new OccupationParams(new int[] {300, 200, 100, 75, 50, 33},
            new int[] {40, 50, 60, 70, 80, 90}, new int[] {30, 40, 50, 60, 70, 80}, 1, true, 2000, 4);

    static final List<GovernmentDef> GOVERNMENTS = List.of(
            new GovernmentDef("anarchy", "Anarchy", null, GovernmentDef.Hurry.NONE, 0, false, true),
            new GovernmentDef("despotism", "Despotism", null, GovernmentDef.Hurry.LABOR, 2, true, false, 0,
                    new int[] {0, -5}),
            new GovernmentDef("monarchy", "Monarchy", "monarchy", GovernmentDef.Hurry.GOLD, 3, false, false, 30,
                    new int[0]));

    static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1,
            LEVELS, 1, 240, 4, 50, 50, JOBS, 2, 3, 20, 10, 6)
            .withFortification(25, 50)
            .withMood(new MoodParams(4, 2, 2, 6, 20, 20, 2).withOccupation(OCCUPATION))
            .withGovernments(GOVERNMENTS, 2)
            .withBarbarians(new BarbarianParams("warrior", "horseman", 150, 25, 6, 10, 8, 5, 3, 12, 35, 35, 6, 8,
                    10, "galley", 12, 100, 6, 50))
            .withDiplomacy(new DiplomacyParams(20, 50, 100, 20, 30, 150, 200, 100, 150, 50, 50, 60, 75, 40))
            .withRailroadBonus(1)
            .withVictory(new VictoryParams(VictoryParams.modes(VictoryParams.Mode.DOMINATION,
                    VictoryParams.Mode.CONQUEST, VictoryParams.Mode.VICTORY_POINTS), 0, 0, 0, 0, 0, 66, 66, 5, 1, 1,
                    2, 0, false))
            .withBombard(new BombardParams(16, 16));

    static final List<String> CIV_IDS = List.of("rome", "greece", "egypt", "persia", "china", "aztecs");

    /** Технологии древней партии: к общим добавлена обработка железа (мечники и легион). */
    static final List<TechDef> ANCIENT_TECHS = withTech(new TechDef("iron_working", "Iron Working", 4, 0,
            List.of("bronze_working"), false));

    /**
     * Юниты древней партии ({@link #ancientWorld}): к общим добавлены мечник и уникальные юниты четырёх цивилизаций
     * Civ3 первой эпохи — легион (Рим, вместо мечника), лучник-бомен (Вавилон, вместо лучника), бессмертный (Персия,
     * вместо мечника), гоплит (Греция, вместо копейщика). Числа и цены — из стандартных правил Civ3; заменённый тип
     * цивилизации с уникальным не положен (как в оригинале).
     */
    static final List<UnitDef> ANCIENT_UNITS = ancientUnits();

    /** Цивилизации древней партии и их умения по Civ3 (торговых и научных в ядре нет). */
    static final List<String> ANCIENT_CIVS = List.of("rome", "babylon", "persia", "greece");

    /** Варвары чуть злее обычных ({@link #RULES}), но слабее «высоких» отчёта: лагерей в полтора раза больше. */
    static final BarbarianParams RESTLESS_BARBARIANS = new BarbarianParams("warrior", "horseman", 225, 25, 5, 8, 5, 4,
            3, 13, 35, 50, 7, 7, 12, "galley", 10, 150, 10, 35);

    /** Правила древней партии: варвары злее обычных, победы нет — партия идёт, сколько её ведут. */
    static final GameRules ANCIENT_RULES = RULES.withBarbarians(RESTLESS_BARBARIANS).withVictory(VictoryParams.NONE);

    private HeadlessFixture() {
    }

    private static List<TechDef> withTech(TechDef tech) {
        List<TechDef> techs = new ArrayList<>(TECHS);
        techs.add(tech);
        return List.copyOf(techs);
    }

    private static List<UnitDef> ancientUnits() {
        Set<String> notRome = Set.of("babylon", "greece");
        List<UnitDef> units = new ArrayList<>();
        for (UnitDef def : UNITS) {
            units.add(switch (def.id()) {
                case "spearman" -> new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_PILLAGE),
                        List.of(), List.of(), 0, "bronze_working", Set.of("rome", "babylon", "persia"));
                case "archer" -> new UnitDef("archer", 30, 3, 2, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_PILLAGE),
                        List.of(), List.of(), 0, null, Set.of("rome", "persia", "greece"));
                default -> def;
            });
        }
        Set<String> land = Set.of(BUILDABLE, UnitRules.TAG_PILLAGE);
        units.add(new UnitDef("swordsman", 30, 3, 2, 1, 3, land, List.of(), List.of(), 0, "iron_working", notRome));
        units.add(new UnitDef("legion", 50, 4, 2, 1, 3, land, List.of(), List.of(), 0, "iron_working",
                Set.of("rome")));
        units.add(new UnitDef("bowman", 30, 2, 3, 1, 3, land, List.of(), List.of(), 0, null, Set.of("babylon")));
        units.add(new UnitDef("immortal", 30, 4, 2, 1, 3, land, List.of(), List.of(), 0, "bronze_working",
                Set.of("persia")));
        units.add(new UnitDef("hoplite", 20, 1, 3, 1, 3, land, List.of(), List.of(), 0, "bronze_working",
                Set.of("greece")));
        return List.copyOf(units);
    }

    /**
     * Древняя партия: Рим, Вавилон, Персия, Греция на одном материке карты {@code side}×{@code side}, варвары злее
     * обычных, между игроками мир навсегда ({@code DiplomacyRules.lock}) — воюют только с варварами.
     */
    static World ancientWorld(long seed, int side) {
        MapGenParams params = MapGenParams.builder(seed).continents(1).landPercent(40).islandsPercent(100)
                .waterBodiesPercent(125).hillsPercent(14).mountainsPercent(6).wetness(20).temperature(-20)
                .bonusResourcesPercent(100).players(ANCIENT_CIVS.size()).build();
        WorldMap map = MapGenerator.generate(new DiamondGrid(side, side, true, false), params, TERRAINS, RESOURCES,
                false);
        List<CivDef> civs = new ArrayList<>();
        List<Set<String>> traits = List.of(Set.of(CivDef.MILITARISTIC), Set.of(CivDef.RELIGIOUS),
                Set.of(CivDef.INDUSTRIOUS), Set.of());
        for (int player = 0; player < map.startCount(); player++) {
            String id = ANCIENT_CIVS.get(player);
            List<String> names = new ArrayList<>();
            for (int city = 1; city <= 40; city++) {
                names.add(id + " " + city);
            }
            civs.add(new CivDef(id, id, id, id, traits.get(player), names, List.of()));
        }
        World world = new World(map, ANCIENT_RULES, ANCIENT_UNITS, ANCIENT_TECHS, civs, BUILDINGS);
        for (int player = 0; player < map.startCount(); player++) {
            for (int type = 0; type < 3; type++) {
                world.addUnit(type, player, map.startTile(player));
            }
            for (int other = player + 1; other < map.startCount(); other++) {
                DiplomacyRules.lock(world, player, other, false);
            }
        }
        return world;
    }

    private static TerrainDef land(String id, int moveCost, int food, int shields, int commerce, int defense,
                                   int irrigation, int mine) {
        return new TerrainDef(id, TerrainAxis.ofStandardId(id), id, moveCost, false, food, shields, commerce, defense,
                Set.of(), irrigation, mine, 1);
    }

    private static TerrainDef water(String id, Set<String> tags) {
        return new TerrainDef(id, TerrainAxis.ofStandardId(id), id, 1, false, 1, 0, 2, 0, tags);
    }

    /** Цивилизации игроков: у первой — умение экспансиониста, у второй — милитариста. */
    static List<CivDef> civs(int players) {
        List<CivDef> civs = new ArrayList<>();
        for (int player = 0; player < players; player++) {
            String id = CIV_IDS.get(player % CIV_IDS.size()) + (player < CIV_IDS.size() ? "" : "_" + player);
            Set<String> traits = player == 0 ? Set.of(CivDef.EXPANSIONIST)
                    : player == 1 ? Set.of(CivDef.MILITARISTIC) : Set.of();
            List<String> names = new ArrayList<>();
            for (int city = 1; city <= 30; city++) {
                names.add(id + " " + city);
            }
            civs.add(new CivDef(id, id, id, id, traits, names, List.of()));
        }
        return civs;
    }

    /**
     * Новая партия: карта из генератора (ромбы, заворот по X) и у каждого игрока на стартовой клетке поселенец,
     * рабочий и воин.
     */
    static World world(long seed, int side, int players, int continents) {
        return world(seed, side, players, continents, RULES);
    }

    /** То же с другими правилами (например, с усиленными варварами). */
    static World world(long seed, int side, int players, int continents, GameRules rules) {
        MapGenParams params = MapGenParams.builder(seed).continents(continents).landPercent(40).islandsPercent(100)
                .waterBodiesPercent(125).hillsPercent(14).mountainsPercent(6).wetness(20).temperature(-20)
                .bonusResourcesPercent(100).players(players).build();
        WorldMap map = MapGenerator.generate(new DiamondGrid(side, side, true, false), params, TERRAINS, RESOURCES,
                false);
        World world = new World(map, rules, UNITS, TECHS, civs(map.startCount()), BUILDINGS);
        for (int player = 0; player < map.startCount(); player++) {
            for (int type = 0; type < 3; type++) {
                world.addUnit(type, player, map.startTile(player));
            }
        }
        return world;
    }
}
