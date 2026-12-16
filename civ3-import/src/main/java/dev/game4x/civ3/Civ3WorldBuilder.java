package dev.game4x.civ3;

import dev.game4x.core.ai.UnitRole;
import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.BarbarianScale;
import dev.game4x.core.data.BombardParams;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.DiseaseParams;
import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.BargainParams;
import dev.game4x.core.data.EspionageParams;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.data.BuildFocus;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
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
import dev.game4x.core.data.VisionParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.mechanics.CityBorders;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.EspionageRules;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BombardRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.mechanics.WorkRules;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Сборка мира партии из сценария `.biq`: карта, города, юниты, улучшения, союзы и стартовые условия игроков.
 */
final class Civ3WorldBuilder {

    private Civ3WorldBuilder() {
    }

    /** Тип владельца города или юнита в файле: цивилизация (а не игрок сценария). */
    private static final long OWNER_CIVILIZATION = 2;

    private static final long OWNER_PLAYER = 3;

    /** Сдвиги к соседям через сторону клетки в порядке битов рек: СВ, ЮВ, ЮЗ, СЗ. */
    public static Civ3Scenario load(Path biqFile) {
        return from(BiqFile.read(biqFile));
    }

    public static Civ3Scenario from(BiqFile biq) {
        if (!biq.hasSection("TILE") || !biq.hasSection("WMAP")) {
            throw new IllegalArgumentException("BIQ file has rules only, no map");
        }
        List<TerrainDef> terrains = Civ3Rules.terrainTypes(biq);
        WorldMap map = map(biq, terrains, Civ3Rules.resourceTypes(biq));
        // Оптимальное число городов — по размеру карты сценария, а не «обычного» мира.
        GameRules rules = Civ3Rules.gameRules(biq);
        rules = rules.withOptimalCities(Civ3Rules.optimalCities(biq, map.grid().width(), map.grid().height()));
        return new Civ3Scenario(biq.title(), world(biq, map, rules, Civ3Rules.unitTypes(biq), Civ3Rules.techs(biq), Civ3Rules.civs(biq)),
                Civ3Meta.resourceIcons(biq), Civ3Meta.unitIcons(biq), Civ3Meta.rangedUnits(biq), Civ3Meta.civColors(biq), Civ3Meta.civCultures(biq),
                Civ3Meta.techPositions(biq), Civ3Meta.techPediaKeys(biq), Civ3Meta.unitPediaKeys(biq), Civ3Meta.techBuildings(biq),
                Civ3Buildings.pediaKeys(biq), Civ3Meta.eraPediaKeys(biq), Civ3Meta.civWords(biq), Civ3Meta.civPediaKeys(biq),
                Civ3Meta.civNumbers(biq), Civ3Meta.eraResearchers(biq));
    }

    /**
     * Мир сценария: города и юниты стоят там, где их поставил автор, без проверки правил.
     * Игроков в {@code core} ещё нет, поэтому владельцы просто нумеруются в порядке первого
     * упоминания; игроков не меньше, чем стартовых позиций.
     */
    static World world(BiqFile biq, WorldMap map, GameRules rules, List<UnitDef> unitTypes,
                               List<TechDef> techs, List<CivDef> civs) {
        List<BiqFile.Record> cities = biq.section("CITY");
        List<BiqFile.Record> units = biq.section("UNIT");
        List<Long> owners = new ArrayList<>();
        int[] cityOwner = new int[cities.size()];
        for (int i = 0; i < cities.size(); i++) {
            BiqFile.Record city = cities.get(i);
            // После списка построек переменной длины: культура, владелец, размер, координаты.
            int tail = 34 + 4 * city.int32(30);
            cityOwner[i] = ownerIndex(owners, city.int32(26), city.int32(tail + 4));
        }
        int[] unitOwner = new int[units.size()];
        for (int i = 0; i < units.size(); i++) {
            unitOwner[i] = ownerIndex(owners, units.get(i).int32(32), units.get(i).int32(40));
        }
        // Владелец «цивилизация» (тип 2) называет её номером, владелец «игрок» (тип 3) — запись LEAD,
        // где записаны его цивилизация, начальные технологии и казна. У прочих цивилизация неизвестна.
        List<BiqFile.Record> leads = biq.section("LEAD");
        List<CivDef> players = new ArrayList<>();
        int count = Math.max(owners.size(), map.startCount());
        int[] lead = new int[count];
        int[] playerCiv = new int[count];
        for (int player = 0; player < count; player++) {
            long key = player < owners.size() ? owners.get(player) : 0;
            int number = (int) key;
            lead[player] = key >>> 32 == OWNER_PLAYER && number >= 0 && number < leads.size() ? number : -1;
            int civ = key >>> 32 == OWNER_CIVILIZATION ? number
                    : lead[player] >= 0 ? leads.get(number).int32(leadNumbers(leads.get(number)) + 16) : -1;
            players.add(civ >= 0 && civ < civs.size() ? civs.get(civ) : null);
            playerCiv[player] = civ;
            // Владельцу-цивилизации запись игрока находится по номеру цивилизации в ней.
            for (int other = 0; lead[player] < 0 && civ >= 0 && other < leads.size(); other++) {
                if (leads.get(other).int32(leadNumbers(leads.get(other)) + 16) == civ) {
                    lead[player] = other;
                }
            }
        }
        World world = new World(map, rules, unitTypes, techs, players, Civ3Buildings.defs(biq));
        for (int player = 0; player < count; player++) {
            if (lead[player] < 0) {
                continue;
            }
            BiqFile.Record record = leads.get(lead[player]);
            int techList = 52 + 8 * record.int32(48) + 4;
            for (int i = 0; i < record.int32(techList); i++) {
                int tech = record.int32(techList + 4 + 4 * i);
                if (tech >= 0 && tech < techs.size()) {
                    world.players().learn(player, tech);
                }
            }
            // Игрок, начинающий не с первой эпохи, знает все технологии прежних эпох.
            int startEra = record.int32(leadNumbers(record) + 4);
            for (int tech = 0; tech < techs.size(); tech++) {
                if (techs.get(tech).era() < startEra) {
                    world.players().learn(player, tech);
                }
            }
            world.players().setPlayerGold(player, Math.max(0, record.int32(leadNumbers(record) + 8)));
            // «Starts with Embassies»: посольства у всех держав сценария, а с ними и знакомство.
            if (startsWithEmbassies(record)) {
                for (int other = 0; other < count; other++) {
                    if (other != player) {
                        world.diplomacy().setContact(player, other);
                        world.diplomacy().setEmbassy(player, other);
                    }
                }
            }
        }
        lockAlliances(biq, world, playerCiv);
        improveTiles(biq, world);
        for (int i = 0; i < cities.size(); i++) {
            BiqFile.Record city = cities.get(i);
            int tail = 34 + 4 * city.int32(30);
            int tile = map.grid().indexOf(city.int32(tail + 12), city.int32(tail + 16));
            if (tile == GridTopology.NO_TILE || world.cityAt(tile) != World.NONE) {
                continue;
            }
            int placed = CityFounding.place(world, cityOwner[i], tile, Math.max(1, city.int32(tail + 8)),
                    city.string(2, 24), city.u8(1) != 0);
            world.cities().setCulture(placed, Math.max(0, city.int32(tail)));
            Civ3Buildings.place(world, placed, city, 30);
        }
        // Границы по культуре раздвигаются у всех городов разом, кольцо за кольцом: иначе город,
        // записанный в файле раньше, забрал бы клетки под боком у соседа.
        for (int radius = rules.borderRadius() + 1, widest = radius; radius <= widest; radius++) {
            for (int city = 0; city < world.cities().count(); city++) {
                int reach = CityBorders.borderRadius(world, city);
                widest = Math.max(widest, reach);
                if (reach >= radius) {
                    CityBorders.claimBorders(world, city, radius);
                }
            }
        }
        int[] typeIndex = Civ3Rules.unitTypeIndex(biq);
        for (int i = 0; i < units.size(); i++) {
            BiqFile.Record unit = units.get(i);
            int type = unit.int32(44);
            int tile = map.grid().indexOf(unit.int32(52), unit.int32(56));
            if (tile != GridTopology.NO_TILE && type >= 0 && type < typeIndex.length) {
                world.addUnit(typeIndex[type], unitOwner[i], tile);
            }
        }
        // Самолёты сценария в море стоят на авианосцах: кто на чьей палубе, в файле не записано — садятся
        // по порядку на свои авианосцы той же клетки.
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().air(unit)
                    && !AirRules.base(world, world.units().owner(unit), world.units().tile(unit))) {
                int deck = TransportRules.carrierFor(world, unit, world.units().tile(unit));
                if (deck != World.NONE) {
                    world.units().setCarrier(unit, deck);
                }
            }
        }
        return world;
    }

    /**
     * Улучшения клеток и точки победы сценария. Улучшения — биты числа с 29-го байта записи клетки:
     * 1 — дорога, 2 — железная дорога, 4 — шахта, 8 — орошение, 16 — крепость; хижины, загрязнение,
     * 1 << 29 — аэродром; хижины, загрязнение, лагеря, баррикады и радары не читаются — в {@code core} их нет. Точка победы — ноль
     * в коротком числе с 23-го байта (у остальных клеток там -1).
     */
    private static void improveTiles(BiqFile biq, World world) {
        List<BiqFile.Record> tiles = biq.section("TILE");
        for (int tile = 0; tile < tiles.size(); tile++) {
            BiqFile.Record record = tiles.get(tile);
            if (world.map().isWater(tile)) {
                continue;
            }
            int overlays = record.int32(29);
            int improvements = 0;
            for (int bit = 0; bit < TILE_OVERLAYS.length; bit++) {
                if ((overlays >>> bit & 1) != 0) {
                    improvements = TILE_OVERLAYS[bit].addTo(improvements);
                }
            }
            // Аэродром — бит 29 (в «WWII in the Pacific» таких клеток две); рядом биты баррикады (28), радара
            // (30) и заставы (31) — их в core нет.
            if ((overlays >>> 29 & 1) != 0) {
                improvements = Job.AIRFIELD.addTo(improvements);
            }
            if (improvements != 0) {
                world.setTileImprovements(tile, improvements);
            }
            if (record.u8(23) == 0 && record.u8(24) == 0) {
                world.victory().addLocation(tile);
            }
        }
    }

    /** Улучшения клетки по номеру бита; дорога раньше железной, чтобы та её перекрыла. */
    private static final Job[] TILE_OVERLAYS = {Job.ROAD, Job.RAILROAD, Job.MINE, Job.IRRIGATION, Job.FORTRESS};

    /** Союзов в сценарии пять, нулевой — «ни в каком». */
    static final int ALLIANCES = 5;

    /**
     * Где в записи GAME список «в каком союзе цивилизация»: после списка играбельных цивилизаций,
     * флагов победы, десяти чисел о времени и расстановке, двух таблиц шкалы времени по семь чисел,
     * каталогов поиска (5200 байт) и ещё одного числа.
     */
    static int gameAlliances(BiqFile.Record game) {
        return 12 + 4 * game.int32(8) + 4 * 11 + 4 * 14 + 5200 + 4;
    }

    /**
     * Номер союза каждой цивилизации по номеру записи RACE; 0 — ни в каком. В GAME союзы записаны
     * по порядку списка играбельных цивилизаций.
     */
    static int[] civAlliances(BiqFile biq) {
        int[] result = new int[biq.section("RACE").size()];
        if (biq.section("GAME").isEmpty()) {
            return result;
        }
        BiqFile.Record game = biq.section("GAME").get(0);
        int list = gameAlliances(game);
        for (int i = 0; i < game.int32(8); i++) {
            int civ = game.int32(12 + 4 * i);
            int alliance = game.int32(list + 4 * i);
            if (civ >= 0 && civ < result.length && alliance > 0 && alliance < ALLIANCES) {
                result[civ] = alliance;
            }
        }
        return result;
    }

    /** Названия союзов сценария по номеру; у нулевого («ни в каком») названия нет. */
    public static List<String> allianceNames(BiqFile biq) {
        List<String> names = new ArrayList<>();
        if (!biq.section("GAME").isEmpty()) {
            BiqFile.Record game = biq.section("GAME").get(0);
            int text = gameAlliances(game) + 4 * game.int32(8) + 53;
            for (int i = 0; i < ALLIANCES; i++) {
                names.add(game.string(text + 256 * i, 256).trim());
            }
        }
        return names;
    }

    /** Воюют ли два союза сценария: таблица пять на пять сразу за названиями союзов. */
    static boolean alliancesAtWar(BiqFile biq, int alliance, int other) {
        BiqFile.Record game = biq.section("GAME").get(0);
        int table = gameAlliances(game) + 4 * game.int32(8) + 53 + 256 * ALLIANCES;
        return game.int32(table + 4 * (alliance * ALLIANCES + other)) != 0;
    }

    /**
     * Фиксированные союзы сценария: члены одного союза навсегда в мире, члены воюющих союзов навсегда
     * воюют — и те и другие знакомы с начала партии. Остальные пары свободны.
     */
    private static void lockAlliances(BiqFile biq, World world, int[] playerCiv) {
        int[] alliances = civAlliances(biq);
        for (int player = 0; player < playerCiv.length; player++) {
            int mine = playerCiv[player] >= 0 && playerCiv[player] < alliances.length ? alliances[playerCiv[player]] : 0;
            for (int other = player + 1; mine > 0 && other < playerCiv.length; other++) {
                int theirs = playerCiv[other] >= 0 && playerCiv[other] < alliances.length
                        ? alliances[playerCiv[other]] : 0;
                boolean war = theirs > 0 && theirs != mine && alliancesAtWar(biq, mine, theirs);
                if (theirs == mine || war) {
                    if (war) {
                        DiplomacyRules.lock(world, player, other, true);
                    } else {
                        DiplomacyRules.allyForever(world, player, other);
                    }
                    world.diplomacy().setContact(player, other);
                }
            }
        }
    }

    /**
     * Где в записи игрока сценария (LEAD) начинаются числа после двух списков переменной длины —
     * стартовых юнитов и начальных технологий: сложность, эпоха, казна, строй, цивилизация, цвет.
     */
    private static int leadNumbers(BiqFile.Record lead) {
        int techList = 52 + 8 * lead.int32(48) + 4;
        return techList + 4 + 4 * lead.int32(techList);
    }

    /**
     * Флаг «Starts with Embassies» записи LEAD — байт после цвета, «пропустить первый ход» и ещё одного
     * числа (сверено по сценариям Conquests: в «Napoleonic Europe» и «WWII in the Pacific» стоит у всех).
     */
    static boolean startsWithEmbassies(BiqFile.Record lead) {
        int flag = leadNumbers(lead) + 32;
        return flag < lead.length() && lead.u8(flag) != 0;
    }

    /** Номер игрока для владельца из файла: тип владельца (цивилизация или игрок) и его номер там. */
    private static int ownerIndex(List<Long> owners, int ownerType, int owner) {
        long key = (long) ownerType << 32 | owner & 0xFFFFFFFFL;
        if (!owners.contains(key)) {
            owners.add(key);
        }
        return owners.indexOf(key);
    }

    /** Работа, которой у нас соответствует запись TFRM: узнаём по её приказу; {@code null} — такой работы нет. */
    static Job job(BiqFile.Record work) {
        return switch (work.string(80, 32).trim()) {
            case "Build Road" -> Job.ROAD;
            case "Build Railroad" -> Job.RAILROAD;
            case "Build Mine" -> Job.MINE;
            case "Irrigate" -> Job.IRRIGATION;
            case "Build Fortress" -> Job.FORTRESS;
            case "Build Airfield" -> Job.AIRFIELD;
            case "Clear Forest" -> Job.CLEAR_FOREST;
            case "Clear Wetlands" -> Job.CLEAR_WETLANDS;
            default -> null;
        };
    }

    private static WorldMap map(BiqFile biq, List<TerrainDef> terrains, List<ResourceDef> resources) {
        BiqFile.Record wmap = biq.section("WMAP").get(0);
        // Поля после списка ресурсов карты переменной длины.
        int fixed = 4 + 4 * wmap.int32(0);
        int height = wmap.int32(fixed + 4);
        int width = wmap.int32(fixed + 24);
        int flags = wmap.u8(fixed + 160);
        boolean wrapX = (flags & 1) != 0;
        // Заворот по Y возможен только при чётной высоте; иначе флаг игнорируется.
        boolean wrapY = (flags & 2) != 0 && height % 2 == 0;
        DiamondGrid grid = new DiamondGrid(width, height, wrapX, wrapY);

        // Тайлы лежат построчно, по width / 2 в строке — в том же порядке, что нумерует DiamondGrid.
        List<BiqFile.Record> tiles = biq.section("TILE");
        if (tiles.size() != grid.tileCount()) {
            throw new IllegalArgumentException(
                    "Map is " + width + "x" + height + " but has " + tiles.size() + " tiles");
        }
        short[] terrain = new short[tiles.size()];
        short[] baseTerrain = new short[tiles.size()];
        byte[] features = new byte[tiles.size()];
        byte[] riverSides = new byte[tiles.size()];
        byte[] resource = new byte[tiles.size()];
        int[] flaggedStarts = new int[tiles.size()];
        int flaggedStartCount = 0;
        for (int i = 0; i < terrain.length; i++) {
            BiqFile.Record tile = tiles.get(i);
            // Первый байт тайла — реки: биты 1, 3, 5, 7 — на сторонах к северо-востоку, юго-востоку,
            // юго-западу и северо-западу, в том же порядке, что стороны клетки в core. Остальные биты
            // (река касается угла) выводятся из этих.
            int rivers = tile.u8(0);
            for (int side = 0; side < CornerTopology.SIDES; side++) {
                riverSides[i] |= (byte) ((rivers >> (2 * side + 1) & 1) << side);
            }
            // Старшая половина байта — рельеф клетки, младшая — что лежит под ним.
            int packed = tile.u8(34);
            terrain[i] = (short) (packed >> 4);
            baseTerrain[i] = (short) (packed & 0x0F);
            // Номер ресурса; -1 — нет. Номера за пределами списка ресурсов пропускаем.
            int good = tile.int32(2);
            resource[i] = good >= 0 && good < resources.size() ? (byte) good : WorldMap.NONE;
            int bonuses = tile.u8(39);
            if ((bonuses & 0x08) != 0) {
                flaggedStarts[flaggedStartCount++] = i;
            }
            if ((bonuses & 0x10) != 0) {
                features[i] |= TileFeature.maskOf(TileFeature.SNOW_CAPPED);
            }
            if ((bonuses & 0x20) != 0) {
                features[i] |= TileFeature.maskOf(TileFeature.PINE_FOREST);
            }
        }
        if ((flags & 4) != 0) {
            // Полярные шапки в Civ3 — свойство карты: лёд лежит на воде в двух крайних строках.
            for (int i = 0; i < terrain.length; i++) {
                int y = grid.y(i);
                if ((y < 2 || y >= height - 2) && terrains.get(terrain[i]).isWater()) {
                    features[i] |= TileFeature.maskOf(TileFeature.SEA_ICE);
                }
            }
        }
        // Стартовые позиции записаны отдельной секцией; в старых файлах — только флагом клетки.
        List<BiqFile.Record> locations = biq.section("SLOC");
        int[] starts = new int[locations.size()];
        int startCount = 0;
        for (BiqFile.Record location : locations) {
            int tile = grid.indexOf(location.int32(8), location.int32(12));
            if (tile != GridTopology.NO_TILE) {
                starts[startCount++] = tile;
            }
        }
        starts = startCount > 0 ? Arrays.copyOf(starts, startCount) : Arrays.copyOf(flaggedStarts, flaggedStartCount);
        return new WorldMap(grid, terrains, terrain, baseTerrain, features, Rivers.ofSides(grid, riverSides))
                .withResources(resources, resource)
                .withStarts(starts);
    }

}
