package dev.game4x.core.view;

import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.WorldMap;

import java.util.List;

/**
 * Граница ядра: то, что видит клиент (рендер, консоль, ИИ). Клиент читает карту только отсюда,
 * а не из {@code core.world}.
 *
 * <p>Пока снимок показывает всю карту целиком: игроков, тумана войны и изменяемого состояния
 * ещё нет. Когда появятся — снимок станет копией видимого конкретному игроку.
 */
public final class MapSnapshot {

    private final WorldMap map;

    private MapSnapshot(WorldMap map) {
        this.map = map;
    }

    public static MapSnapshot of(WorldMap map) {
        // WorldMap неизменяема, копировать нечего.
        return new MapSnapshot(map);
    }

    public GridTopology grid() {
        return map.grid();
    }

    /** Рельеф клетки с точки зрения правил. */
    public TerrainDef terrainAt(TilePos pos) {
        return map.terrainAt(pos);
    }

    /** Нижний слой рельефа: что лежит под лесом, холмами и другими надстройками. */
    public TerrainDef baseTerrainAt(TilePos pos) {
        return map.baseTerrainAt(pos);
    }

    public boolean hasFeature(TilePos pos, TileFeature feature) {
        return map.hasFeature(pos, feature);
    }

    /** Есть ли река на границе между двумя клетками. */
    public boolean hasRiver(TilePos first, TilePos second) {
        return map.rivers().between(first, second);
    }

    // ---- То же самое по номеру клетки ({@code grid().indexOf}): без объектов, для обхода всей карты.

    /** Номер типа рельефа клетки в {@link #terrainTypes()}. */
    public int terrainIndex(int tile) {
        return map.terrainIndex(tile);
    }

    /** Номер типа нижнего слоя клетки в {@link #terrainTypes()}. */
    public int baseTerrainIndex(int tile) {
        return map.baseTerrainIndex(tile);
    }

    /** Типы рельефа карты; клетки ссылаются на них номером. */
    public List<TerrainDef> terrainTypes() {
        return map.terrainTypes();
    }

    public TerrainDef terrainAt(int tile) {
        return map.terrainAt(tile);
    }

    public boolean isWater(int tile) {
        return map.isWater(tile);
    }

    /** Признаки клетки маской, см. {@link TileFeature#maskOf}. */
    public int features(int tile) {
        return map.features(tile);
    }

    /** Маска сторон клетки, вдоль которых течёт река; нумерация сторон — {@code CornerTopology}. */
    public int riverSides(int tile) {
        return map.rivers().sides(tile);
    }
}
