package dev.game4x.civ3;

import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Сценарий Civ3, переведённый в модель {@code core}. Всё, что знает о формате оригинала,
 * остаётся в этом модуле; наружу выходят только типы ядра.
 *
 * <p>Пока импортируются типы рельефа и карта с признаками клеток (снег на горах, хвойный лес)
 * и реками. Ресурсы, улучшения, города, юниты и игроки
 * в файле есть, но в {@code core} их ещё некуда положить — они пропускаются.
 *
 * @param title название сценария; пустое, если автор его не задал
 */
public record Civ3Scenario(String title, WorldMap map) {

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
        return new Civ3Scenario(biq.title(), map(biq, terrains));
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
                    i >= FIRST_WATER_TERRAIN && i < TERRAIN_IDS.length ? Set.of(TerrainDef.TAG_WATER) : Set.of()));
        }
        return result;
    }

    private static WorldMap map(BiqFile biq, List<TerrainDef> terrains) {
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
            int bonuses = tile.u8(39);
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
        return new WorldMap(grid, terrains, terrain, baseTerrain, features, Rivers.ofSides(grid, riverSides));
    }
}
