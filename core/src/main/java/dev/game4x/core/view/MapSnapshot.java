package dev.game4x.core.view;

import dev.game4x.core.data.ResourceDef;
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

    /** Номер типа, которого у клетки нет: ровная клетка без высоты, открытая без покрова. */
    public static final int NO_TYPE = WorldMap.NO_TYPE;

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

    /** Типы рельефа карты; клетки ссылаются на них номером. */
    public List<TerrainDef> terrainTypes() {
        return map.terrainTypes();
    }

    // ---- По номеру клетки ({@code grid().indexOf}): без объектов, для обхода всей карты.

    /** Номер типа грунта клетки в {@link #terrainTypes()}. */
    public int groundIndex(int tile) {
        return map.groundIndex(tile);
    }

    /** Номер типа высоты клетки (холмы, горы) или {@link #NO_TYPE}. */
    public int reliefIndex(int tile) {
        return map.reliefIndex(tile);
    }

    /** Номер типа покрова клетки (лес, джунгли, болото) или {@link #NO_TYPE}. */
    public int coverIndex(int tile) {
        return map.coverIndex(tile);
    }

    /** Самое заметное в клетке: покров, иначе высота, иначе грунт. */
    public int terrainIndex(int tile) {
        return map.terrainIndex(tile);
    }

    public TerrainDef groundAt(int tile) {
        return map.groundAt(tile);
    }

    /** Тип высоты клетки или {@code null}. */
    public TerrainDef reliefAt(int tile) {
        return map.reliefAt(tile);
    }

    /** Тип покрова клетки или {@code null}. */
    public TerrainDef coverAt(int tile) {
        return map.coverAt(tile);
    }

    public TerrainDef terrainAt(int tile) {
        return map.terrainAt(tile);
    }

    public boolean isWater(int tile) {
        return map.isWater(tile);
    }

    /** Стоимость входа на клетку с учётом грунта, высоты и покрова. */
    public int moveCost(int tile) {
        return map.moveCost(tile);
    }

    public boolean impassable(int tile) {
        return map.impassable(tile);
    }

    /** Можно ли основать город на клетке. */
    public boolean allowsCity(int tile) {
        return map.allowsCity(tile);
    }

    /** Признаки клетки маской, см. {@link TileFeature#maskOf}. */
    public int features(int tile) {
        return map.features(tile);
    }

    /** Маска сторон клетки, вдоль которых течёт река; нумерация сторон — {@code CornerTopology}. */
    public int riverSides(int tile) {
        return map.rivers().sides(tile);
    }

    /** Ресурсы карты; клетки ссылаются на них номером. */
    public List<ResourceDef> resourceTypes() {
        return map.resourceTypes();
    }

    /** Номер ресурса клетки в {@link #resourceTypes()} или {@link #NO_TYPE}. */
    public int resourceIndex(int tile) {
        return map.resourceIndex(tile);
    }

    /** Ресурс клетки или {@code null}. */
    public ResourceDef resourceAt(int tile) {
        return map.resourceAt(tile);
    }

    public int startCount() {
        return map.startCount();
    }

    /** Клетка стартовой позиции игрока с данным номером. */
    public int startTile(int player) {
        return map.startTile(player);
    }

    // ---- По позиции.

    /** Самое заметное в клетке: покров, иначе высота, иначе грунт. */
    public TerrainDef terrainAt(TilePos pos) {
        return map.terrainAt(pos);
    }

    /** Грунт клетки: что лежит под лесом, холмами и горами. */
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
}
