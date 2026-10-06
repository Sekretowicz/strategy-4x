package dev.game4x.core.world;

import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.util.Bits;

import java.util.List;

/**
 * Карта: геометрия и рельеф каждой клетки. Данные лежат в параллельных массивах по номеру клетки
 * ({@link GridTopology#indexOf}).
 *
 * <p>У клетки два слоя. {@code terrain} — то, чем клетка является для правил (лес, холмы, луг).
 * {@code baseTerrain} — что лежит под надстройкой (лес растёт на лугу); у клетки без надстройки
 * слои совпадают.
 *
 * <p>Кроме рельефа у клетки есть набор признаков ({@link TileFeature}).
 *
 * <p>Реки идут по границам клеток и хранятся отдельно ({@link Rivers}).
 *
 * <p>Пока неизменяема: улучшений и ресурсов ещё нет.
 */
public final class WorldMap {

    private final GridTopology grid;
    private final List<TerrainDef> terrainTypes;
    private final short[] terrain;
    private final short[] baseTerrain;
    private final byte[] features;
    private final Rivers rivers;
    /** Бит на тип рельефа: вода ли это. */
    private final long[] waterTypes;

    /** Карта без признаков клеток и без рек. */
    public WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, short[] terrain, short[] baseTerrain) {
        this(grid, terrainTypes, terrain, baseTerrain, new byte[grid.tileCount()]);
    }

    /** Карта без рек. */
    public WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, short[] terrain, short[] baseTerrain,
                    byte[] features) {
        this(grid, terrainTypes, terrain, baseTerrain, features, Rivers.none(grid));
    }

    /**
     * @param terrainTypes типы рельефа; массивы ссылаются на них по номеру в этом списке
     * @param terrain      номер типа для каждой клетки
     * @param baseTerrain  номер нижнего слоя для каждой клетки
     * @param features     признаки каждой клетки битовой маской, см. {@link TileFeature#maskOf}
     * @param rivers       реки по границам клеток
     */
    public WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, short[] terrain, short[] baseTerrain,
                    byte[] features, Rivers rivers) {
        if (terrain.length != grid.tileCount() || baseTerrain.length != grid.tileCount()
                || features.length != grid.tileCount()) {
            throw new IllegalArgumentException("Tile arrays must have " + grid.tileCount() + " entries");
        }
        this.grid = grid;
        this.terrainTypes = List.copyOf(terrainTypes);
        this.terrain = terrain.clone();
        this.baseTerrain = baseTerrain.clone();
        this.features = features.clone();
        this.rivers = rivers;
        this.waterTypes = Bits.create(this.terrainTypes.size());
        for (int type = 0; type < this.terrainTypes.size(); type++) {
            if (this.terrainTypes.get(type).isWater()) {
                Bits.set(waterTypes, type);
            }
        }
        for (int i = 0; i < terrain.length; i++) {
            checkType(this.terrain[i], i);
            checkType(this.baseTerrain[i], i);
        }
    }

    private void checkType(int type, int tile) {
        if (type < 0 || type >= terrainTypes.size()) {
            throw new IllegalArgumentException("Tile " + grid.posAt(tile) + " refers to unknown terrain " + type);
        }
    }

    public GridTopology grid() {
        return grid;
    }

    public List<TerrainDef> terrainTypes() {
        return terrainTypes;
    }

    public TerrainDef terrainAt(TilePos pos) {
        return terrainTypes.get(terrain[grid.indexOf(pos)]);
    }

    public TerrainDef baseTerrainAt(TilePos pos) {
        return terrainTypes.get(baseTerrain[grid.indexOf(pos)]);
    }

    public boolean hasFeature(TilePos pos, TileFeature feature) {
        return (features[grid.indexOf(pos)] & feature.mask()) != 0;
    }

    public Rivers rivers() {
        return rivers;
    }

    // ---- То же самое по номеру клетки: без объектов, для расчётов по всей карте.

    /** Номер типа рельефа клетки в {@link #terrainTypes()}. */
    public int terrainIndex(int tile) {
        return terrain[tile];
    }

    /** Номер типа нижнего слоя клетки в {@link #terrainTypes()}. */
    public int baseTerrainIndex(int tile) {
        return baseTerrain[tile];
    }

    public TerrainDef terrainAt(int tile) {
        return terrainTypes.get(terrain[tile]);
    }

    public boolean isWater(int tile) {
        return Bits.get(waterTypes, terrain[tile]);
    }

    /** Признаки клетки маской, см. {@link TileFeature#maskOf}. */
    public int features(int tile) {
        return features[tile];
    }
}
