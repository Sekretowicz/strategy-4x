package dev.game4x.civ3;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Сценарий Civ3, переведённый в модель {@code core}. Всё, что знает о формате оригинала,
 * остаётся в этом модуле; наружу выходят только типы ядра.
 *
 * <p>Пока импортируются типы рельефа, ресурсы, числа правил, карта (рельеф, признаки клеток,
 * реки, ресурсы, стартовые позиции) и города с их владельцами. Улучшения, постройки и юниты
 * в файле есть, но в {@code core} их ещё некуда положить — они пропускаются.
 *
 * @param title         название сценария; пустое, если автор его не задал
 * @param world         карта и расставленные автором города
 * @param resourceIcons номер картинки в листе {@code resources.pcx} для id каждого ресурса:
 *                      знание о графике, которому в {@code core} не место
 */
public record Civ3Scenario(String title, World world, Map<String, Integer> resourceIcons) {

    /**
     * Числа правил, которые в Civ3 зашиты в саму игру, а не записаны в файл: города не вплотную,
     * клетка под городом даёт 2 еды, 1 щит и 1 торговлю (под столицей — 4), река прибавляет
     * торговлю, новый город владеет клетками на шаг вокруг и обрабатывает «толстый крест».
     */
    private static final int MIN_CITY_DISTANCE = 2;
    private static final int CITY_CENTER_FOOD = 2;
    private static final int CITY_CENTER_SHIELDS = 1;
    private static final int CITY_CENTER_COMMERCE = 1;
    private static final int CAPITAL_COMMERCE = 4;
    private static final int RIVER_COMMERCE = 1;
    private static final int BORDER_RADIUS = 1;
    private static final int WORK_RADIUS = 2;
    /** Значения стандартных правил на случай файла без секции RULE. */
    private static final int DEFAULT_FOOD_PER_CITIZEN = 2;
    private static final int DEFAULT_TOWN_MAX_SIZE = 6;
    private static final int DEFAULT_CITY_MAX_SIZE = 12;

    public WorldMap map() {
        return world.map();
    }

    /**
     * Типы рельефа Civ3 по номерам. Номера зашиты в игру, а имена в сценарии можно менять,
     * поэтому id даём сами.
     */
    private static final String[] TERRAIN_IDS = {
            "desert", "plains", "grassland", "tundra", "flood_plain", "hills", "mountains",
            "forest", "jungle", "marsh", "volcano", "coast", "sea", "ocean"
    };
    private static final int FIRST_WATER_TERRAIN = 11;
    /** Сдвиги к соседям через сторону клетки в порядке битов рек: СВ, ЮВ, ЮЗ, СЗ. */
    public static Civ3Scenario load(Path biqFile) {
        return from(BiqFile.read(biqFile));
    }

    public static Civ3Scenario from(BiqFile biq) {
        if (!biq.hasSection("TILE") || !biq.hasSection("WMAP")) {
            throw new IllegalArgumentException("BIQ file has rules only, no map");
        }
        List<TerrainDef> terrains = terrainTypes(biq);
        WorldMap map = map(biq, terrains, resourceTypes(biq));
        return new Civ3Scenario(biq.title(), world(biq, map, gameRules(biq)), resourceIcons(biq));
    }

    /** Числа правил: что записано в файле — оттуда, остальное — как зашито в Civ3. */
    public static GameRules gameRules(BiqFile biq) {
        int foodPerCitizen = DEFAULT_FOOD_PER_CITIZEN;
        int townMaxSize = DEFAULT_TOWN_MAX_SIZE;
        int cityMaxSize = DEFAULT_CITY_MAX_SIZE;
        List<BiqFile.Record> rules = biq.section("RULE");
        if (!rules.isEmpty()) {
            BiqFile.Record rule = rules.get(0);
            // После трёх названий размеров города — число частей космического корабля и по числу на каждую.
            int numbers = 100 + 4 * rule.int32(96);
            foodPerCitizen = rule.int32(numbers + 96);
            townMaxSize = rule.int32(numbers + 144);
            cityMaxSize = rule.int32(numbers + 148);
        }
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, MIN_CITY_DISTANCE, CITY_CENTER_FOOD,
                CITY_CENTER_SHIELDS, CITY_CENTER_COMMERCE, CAPITAL_COMMERCE, RIVER_COMMERCE, BORDER_RADIUS,
                WORK_RADIUS);
    }

    /**
     * Мир сценария: города стоят там, где их поставил автор, без проверки правил основания.
     * Игроков в {@code core} ещё нет, поэтому владельцы городов просто нумеруются в порядке
     * первого упоминания; игроков не меньше, чем стартовых позиций.
     */
    private static World world(BiqFile biq, WorldMap map, GameRules rules) {
        List<BiqFile.Record> cities = biq.section("CITY");
        int[] tile = new int[cities.size()];
        int[] owner = new int[cities.size()];
        List<Long> owners = new ArrayList<>();
        for (int i = 0; i < cities.size(); i++) {
            BiqFile.Record city = cities.get(i);
            // После списка построек переменной длины: культура, владелец, размер, координаты.
            int tail = 34 + 4 * city.int32(30);
            tile[i] = map.grid().indexOf(city.int32(tail + 12), city.int32(tail + 16));
            // Владелец — номер цивилизации или игрока, смотря по типу владельца.
            long key = (long) city.int32(26) << 32 | city.int32(tail + 4) & 0xFFFFFFFFL;
            if (!owners.contains(key)) {
                owners.add(key);
            }
            owner[i] = owners.indexOf(key);
        }
        World world = new World(map, rules, Math.max(owners.size(), map.startCount()));
        for (int i = 0; i < cities.size(); i++) {
            BiqFile.Record city = cities.get(i);
            if (tile[i] == GridTopology.NO_TILE || world.cityAt(tile[i]) != World.NONE) {
                continue;
            }
            int tail = 34 + 4 * city.int32(30);
            CityRules.place(world, owner[i], tile[i], Math.max(1, city.int32(tail + 8)),
                    city.string(2, 24), city.u8(1) != 0);
        }
        return world;
    }

    /**
     * Ресурсы из правил файла. Где ресурс встречается, в Civ3 записано у типов рельефа, а не
     * у самого ресурса: собираем по ним.
     */
    public static List<ResourceDef> resourceTypes(BiqFile biq) {
        List<BiqFile.Record> goods = biq.section("GOOD");
        List<BiqFile.Record> terrains = biq.section("TERR");
        String[] ids = resourceIds(goods);
        List<ResourceDef> result = new ArrayList<>(goods.size());
        for (int r = 0; r < goods.size(); r++) {
            BiqFile.Record good = goods.get(r);
            Set<String> where = new TreeSet<>();
            for (int t = 0; t < terrains.size() && t < TERRAIN_IDS.length; t++) {
                // После числа ресурсов — битовая маска «какой ресурс бывает на этом рельефе».
                if (r < terrains.get(t).int32(0) && (terrains.get(t).u8(4 + r / 8) >> (r % 8) & 1) != 0) {
                    where.add(TERRAIN_IDS[t]);
                }
            }
            ResourceDef.Kind kind = switch (good.int32(56)) {
                case 1 -> ResourceDef.Kind.LUXURY;
                case 2 -> ResourceDef.Kind.STRATEGIC;
                default -> ResourceDef.Kind.BONUS;
            };
            result.add(new ResourceDef(ids[r], good.string(0, 24), kind,
                    good.int32(76), good.int32(80), good.int32(84), Math.max(0, good.int32(60)), where));
        }
        return result;
    }

    /** Номер картинки ресурса в листе {@code resources.pcx} по id ресурса. */
    public static Map<String, Integer> resourceIcons(BiqFile biq) {
        List<BiqFile.Record> goods = biq.section("GOOD");
        String[] ids = resourceIds(goods);
        Map<String, Integer> icons = new TreeMap<>();
        for (int r = 0; r < goods.size(); r++) {
            icons.put(ids[r], goods.get(r).int32(68));
        }
        return icons;
    }

    /** id ресурсов — из их имён: в файле своих id нет. Одинаковые имена различаются номером. */
    private static String[] resourceIds(List<BiqFile.Record> goods) {
        String[] ids = new String[goods.size()];
        Set<String> used = new TreeSet<>();
        for (int r = 0; r < ids.length; r++) {
            String id = goods.get(r).string(0, 24).trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
            if (id.isEmpty() || id.equals("_") || !used.add(id)) {
                id = "resource_" + r;
                used.add(id);
            }
            ids[r] = id;
        }
        return ids;
    }

    /** Типы рельефа из правил файла; работает и для файлов без карты. */
    public static List<TerrainDef> terrainTypes(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("TERR");
        if (records.isEmpty()) {
            throw new IllegalArgumentException("BIQ file has no terrain types (TERR)");
        }
        List<TerrainDef> result = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            BiqFile.Record r = records.get(i);
            // После числа ресурсов идёт битовая маска «какой ресурс бывает на этом рельефе».
            int resources = r.int32(0);
            int text = 4 + (resources + 7) / 8;
            int numbers = text + 64;
            String id = i < TERRAIN_IDS.length ? TERRAIN_IDS[i] : "terrain_" + i;
            result.add(new TerrainDef(
                    id,
                    TerrainAxis.ofStandardId(id),
                    r.string(text, 32),
                    r.int32(numbers + 16),
                    r.u8(numbers + 42) != 0,
                    r.int32(numbers + 20),
                    r.int32(numbers + 24),
                    r.int32(numbers + 28),
                    r.int32(numbers + 12),
                    // Флаг «можно ли строить города» у воды не нужен: на воде их нет и так.
                    i >= FIRST_WATER_TERRAIN && i < TERRAIN_IDS.length ? Set.of(TerrainDef.TAG_WATER)
                            : r.u8(numbers + 40) == 0 ? Set.of(TerrainDef.TAG_NO_CITIES) : Set.of()));
        }
        return result;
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
