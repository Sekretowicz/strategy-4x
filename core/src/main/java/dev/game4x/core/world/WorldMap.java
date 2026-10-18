package dev.game4x.core.world;

import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.util.Bits;

import java.util.Arrays;
import java.util.List;

/**
 * Карта: геометрия и рельеф каждой клетки. Данные лежат в параллельных массивах по номеру клетки
 * ({@link GridTopology#indexOf}), байт на свойство.
 *
 * <p>У клетки три независимые оси ({@link TerrainAxis}): грунт (есть всегда), высота и покров
 * (могут отсутствовать). В массивах — номер типа в общем списке типов карты; {@link #NONE} —
 * «нет». Типов на карту поэтому не больше 255.
 *
 * <p>Кроме рельефа у клетки есть набор признаков ({@link TileFeature}) и реки вдоль сторон
 * ({@link Rivers}).
 *
 * <p>Ещё у клетки бывает ресурс, а у карты — стартовые позиции игроков.
 *
 * <p>Неизменяема, кроме копии, которую держит партия ({@link #ownCopy}): с неё рабочие снимают покров.
 */
public final class WorldMap {

    /** Значение в массиве высоты или покрова: у клетки этого нет. */
    public static final byte NONE = (byte) 0xFF;
    /** То же для методов, возвращающих номер типа числом. */
    public static final int NO_TYPE = -1;
    private static final int MAX_TYPES = 255;

    private final GridTopology grid;
    private final List<TerrainDef> terrainTypes;
    private final byte[] ground;
    private final byte[] relief;
    private final byte[] cover;
    private final byte[] features;
    private final Rivers rivers;
    /** Бит на тип рельефа: вода ли это. */
    private final long[] waterTypes;
    /** Бит на тип рельефа: непроходим ли он и запрещает ли город. */
    private final long[] impassableTypes;
    private final long[] noCityTypes;
    /** Вода и непроходимость по клетке, бит на клетку: их спрашивают в каждом шаге поиска пути. */
    private final long[] waterTiles;
    private final long[] impassableTiles;
    /** Стоимость входа на клетку, посчитанная заранее; больше {@link Short#MAX_VALUE} не бывает. */
    private final short[] moveCosts;
    private final List<ResourceDef> resourceTypes;
    /** Номер ресурса клетки в {@link #resourceTypes} или {@link #NONE}. */
    private final byte[] resource;
    /** Клетки стартовых позиций игроков. */
    private final int[] starts;

    /** Карта в два слоя, как в Civ3, без признаков клеток и без рек. */
    public WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, short[] terrain, short[] baseTerrain) {
        this(grid, terrainTypes, terrain, baseTerrain, new byte[grid.tileCount()]);
    }

    /** Карта в два слоя, как в Civ3, без рек. */
    public WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, short[] terrain, short[] baseTerrain,
                    byte[] features) {
        this(grid, terrainTypes, terrain, baseTerrain, features, Rivers.none(grid));
    }

    /**
     * Карта в два слоя, как в Civ3: у клетки один тип рельефа и то, что лежит под ним. Раскладывается
     * по осям: грунт — он сам и есть (нижний слой тогда не важен), а под холмами, горами и лесом
     * грунтом становится нижний слой.
     *
     * @param terrain     номер типа для каждой клетки
     * @param baseTerrain номер нижнего слоя для каждой клетки
     */
    public WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, short[] terrain, short[] baseTerrain,
                    byte[] features, Rivers rivers) {
        this(grid, terrainTypes, axesOf(grid, terrainTypes, terrain, baseTerrain), features, rivers);
    }

    /**
     * @param terrainTypes типы рельефа; массивы ссылаются на них по номеру в этом списке
     * @param ground       грунт каждой клетки — тип с осью {@link TerrainAxis#GROUND}
     * @param relief       высота каждой клетки — тип с осью {@link TerrainAxis#RELIEF} или {@link #NONE}
     * @param cover        покров каждой клетки — тип с осью {@link TerrainAxis#COVER} или {@link #NONE}
     * @param features     признаки каждой клетки битовой маской, см. {@link TileFeature#maskOf}
     * @param rivers       реки по границам клеток
     */
    public WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, byte[] ground, byte[] relief, byte[] cover,
                    byte[] features, Rivers rivers) {
        this(grid, terrainTypes, new byte[][] {ground.clone(), relief.clone(), cover.clone()}, features, rivers);
    }

    private WorldMap(GridTopology grid, List<TerrainDef> terrainTypes, byte[][] axes, byte[] features,
                     Rivers rivers) {
        int tiles = grid.tileCount();
        if (axes[0].length != tiles || axes[1].length != tiles || axes[2].length != tiles
                || features.length != tiles) {
            throw new IllegalArgumentException("Tile arrays must have " + tiles + " entries");
        }
        if (terrainTypes.size() > MAX_TYPES) {
            throw new IllegalArgumentException("At most " + MAX_TYPES + " terrain types per map");
        }
        this.grid = grid;
        this.terrainTypes = List.copyOf(terrainTypes);
        this.ground = axes[0];
        this.relief = axes[1];
        this.cover = axes[2];
        this.features = features.clone();
        this.rivers = rivers;
        this.resourceTypes = List.of();
        this.resource = new byte[tiles];
        Arrays.fill(resource, NONE);
        this.starts = new int[0];
        this.waterTypes = Bits.create(this.terrainTypes.size());
        this.impassableTypes = Bits.create(this.terrainTypes.size());
        this.noCityTypes = Bits.create(this.terrainTypes.size());
        for (int type = 0; type < this.terrainTypes.size(); type++) {
            if (this.terrainTypes.get(type).isWater()) {
                Bits.set(waterTypes, type);
            }
            if (this.terrainTypes.get(type).impassable()) {
                Bits.set(impassableTypes, type);
            }
            if (!this.terrainTypes.get(type).allowsCities()) {
                Bits.set(noCityTypes, type);
            }
        }
        this.waterTiles = Bits.create(tiles);
        this.impassableTiles = Bits.create(tiles);
        this.moveCosts = new short[tiles];
        for (int tile = 0; tile < tiles; tile++) {
            if (ground[tile] == NONE) {
                throw new IllegalArgumentException("Tile " + grid.posAt(tile) + " has no ground");
            }
            checkType(ground[tile], TerrainAxis.GROUND, tile);
            checkType(relief[tile], TerrainAxis.RELIEF, tile);
            checkType(cover[tile], TerrainAxis.COVER, tile);
            if (Bits.get(waterTypes, ground[tile] & 0xFF)) {
                Bits.set(waterTiles, tile);
            }
            layersChanged(tile);
        }
    }

    /** Пересчитывает то, что о клетке посчитано заранее из её слоёв: непроходимость и цену входа. */
    private void layersChanged(int tile) {
        if (Bits.get(impassableTypes, ground[tile] & 0xFF)
                || relief[tile] != NONE && Bits.get(impassableTypes, relief[tile] & 0xFF)
                || cover[tile] != NONE && Bits.get(impassableTypes, cover[tile] & 0xFF)) {
            Bits.set(impassableTiles, tile);
        } else {
            Bits.clear(impassableTiles, tile);
        }
        int cost = terrainTypes.get(ground[tile] & 0xFF).moveCost();
        if (relief[tile] != NONE) {
            cost = Math.max(cost, terrainTypes.get(relief[tile] & 0xFF).moveCost());
        }
        if (cover[tile] != NONE) {
            cost = Math.max(cost, terrainTypes.get(cover[tile] & 0xFF).moveCost());
        }
        moveCosts[tile] = (short) Math.min(cost, Short.MAX_VALUE);
    }

    /**
     * Та же карта с другими ресурсами или стартами; массивы рельефа общие. С {@code ownCover} покров и то, что из
     * него посчитано, — свои копии: такую карту держит партия и снимает с неё покров ({@link #clearCover}).
     */
    private WorldMap(WorldMap base, List<ResourceDef> resourceTypes, byte[] resource, int[] starts, boolean ownCover) {
        this.grid = base.grid;
        this.terrainTypes = base.terrainTypes;
        this.ground = base.ground;
        this.relief = base.relief;
        this.cover = ownCover ? base.cover.clone() : base.cover;
        this.features = base.features;
        this.rivers = base.rivers;
        this.waterTypes = base.waterTypes;
        this.impassableTypes = base.impassableTypes;
        this.noCityTypes = base.noCityTypes;
        this.waterTiles = base.waterTiles;
        this.impassableTiles = ownCover ? base.impassableTiles.clone() : base.impassableTiles;
        this.moveCosts = ownCover ? base.moveCosts.clone() : base.moveCosts;
        this.resourceTypes = resourceTypes;
        this.resource = resource;
        this.starts = starts;
    }

    /**
     * Копия для партии: покров у неё свой, его снимают рабочие ({@link #clearCover}), а исходная карта остаётся
     * как была — по ней можно начать другую партию.
     */
    WorldMap ownCopy() {
        return new WorldMap(this, resourceTypes, resource, starts, true);
    }

    /** Снимает покров клетки (лес вырублен, болото осушено); зовёт только {@code World}, на своей копии карты. */
    void clearCover(int tile) {
        cover[tile] = NONE;
        layersChanged(tile);
    }

    /**
     * Та же карта с ресурсами.
     *
     * @param resource номер ресурса в {@code resourceTypes} для каждой клетки или {@link #NONE}
     */
    public WorldMap withResources(List<ResourceDef> resourceTypes, byte[] resource) {
        if (resource.length != grid.tileCount()) {
            throw new IllegalArgumentException("Tile arrays must have " + grid.tileCount() + " entries");
        }
        if (resourceTypes.size() > MAX_TYPES) {
            throw new IllegalArgumentException("At most " + MAX_TYPES + " resource types per map");
        }
        for (int tile = 0; tile < resource.length; tile++) {
            if (resource[tile] != NONE && (resource[tile] & 0xFF) >= resourceTypes.size()) {
                throw new IllegalArgumentException("Tile " + grid.posAt(tile) + " refers to unknown resource "
                        + (resource[tile] & 0xFF));
            }
        }
        return new WorldMap(this, List.copyOf(resourceTypes), resource.clone(), starts, false);
    }

    /** Та же карта со стартовыми позициями игроков: номера клеток, по одной на игрока. */
    public WorldMap withStarts(int[] startTiles) {
        for (int tile : startTiles) {
            if (tile < 0 || tile >= grid.tileCount()) {
                throw new IllegalArgumentException("Start position is outside the map: " + tile);
            }
        }
        return new WorldMap(this, resourceTypes, resource, startTiles.clone(), false);
    }

    private void checkType(byte stored, TerrainAxis axis, int tile) {
        if (stored == NONE) {
            return;
        }
        int type = stored & 0xFF;
        if (type >= terrainTypes.size()) {
            throw new IllegalArgumentException("Tile " + grid.posAt(tile) + " refers to unknown terrain " + type);
        }
        if (terrainTypes.get(type).axis() != axis) {
            throw new IllegalArgumentException("Tile " + grid.posAt(tile) + ": " + terrainTypes.get(type).id()
                    + " cannot be used as " + axis);
        }
    }

    private static byte[][] axesOf(GridTopology grid, List<TerrainDef> terrainTypes, short[] terrain,
                                   short[] baseTerrain) {
        int tiles = grid.tileCount();
        if (terrain.length != tiles || baseTerrain.length != tiles) {
            throw new IllegalArgumentException("Tile arrays must have " + tiles + " entries");
        }
        byte[][] axes = new byte[3][tiles];
        for (int tile = 0; tile < tiles; tile++) {
            int type = terrain[tile];
            int base = baseTerrain[tile];
            if (type < 0 || type >= terrainTypes.size() || base < 0 || base >= terrainTypes.size()) {
                throw new IllegalArgumentException("Tile " + grid.posAt(tile) + " refers to unknown terrain "
                        + (type < 0 || type >= terrainTypes.size() ? type : base));
            }
            TerrainAxis axis = terrainTypes.get(type).axis();
            axes[0][tile] = (byte) (axis == TerrainAxis.GROUND ? type : base);
            axes[1][tile] = axis == TerrainAxis.RELIEF ? (byte) type : NONE;
            axes[2][tile] = axis == TerrainAxis.COVER ? (byte) type : NONE;
        }
        return axes;
    }

    public GridTopology grid() {
        return grid;
    }

    public List<TerrainDef> terrainTypes() {
        return terrainTypes;
    }

    public Rivers rivers() {
        return rivers;
    }

    // ---- По номеру клетки: без объектов, для расчётов по всей карте.

    /** Номер типа грунта клетки в {@link #terrainTypes()}. */
    public int groundIndex(int tile) {
        return ground[tile] & 0xFF;
    }

    /** Номер типа высоты клетки или {@link #NO_TYPE}, если клетка ровная. */
    public int reliefIndex(int tile) {
        return relief[tile] == NONE ? NO_TYPE : relief[tile] & 0xFF;
    }

    /** Номер типа покрова клетки или {@link #NO_TYPE}, если клетка открытая. */
    public int coverIndex(int tile) {
        return cover[tile] == NONE ? NO_TYPE : cover[tile] & 0xFF;
    }

    /**
     * Самое заметное в клетке одним типом, как называл бы её игрок: покров, если есть; иначе
     * высота, если есть; иначе грунт. «Лес» — и лес на лугу, и лес на холмах.
     */
    public int terrainIndex(int tile) {
        return cover[tile] != NONE ? cover[tile] & 0xFF : relief[tile] != NONE ? relief[tile] & 0xFF
                : ground[tile] & 0xFF;
    }

    /** То же, что {@link #groundIndex}: нижний слой в терминах Civ3. */
    public int baseTerrainIndex(int tile) {
        return ground[tile] & 0xFF;
    }

    public TerrainDef groundAt(int tile) {
        return terrainTypes.get(ground[tile] & 0xFF);
    }

    /** Тип высоты клетки или {@code null}, если клетка ровная. */
    public TerrainDef reliefAt(int tile) {
        return relief[tile] == NONE ? null : terrainTypes.get(relief[tile] & 0xFF);
    }

    /** Тип покрова клетки или {@code null}, если клетка открытая. */
    public TerrainDef coverAt(int tile) {
        return cover[tile] == NONE ? null : terrainTypes.get(cover[tile] & 0xFF);
    }

    public TerrainDef terrainAt(int tile) {
        return terrainTypes.get(terrainIndex(tile));
    }

    public boolean isWater(int tile) {
        return Bits.get(waterTiles, tile);
    }

    /** Стоимость входа на клетку: самая большая из стоимостей её грунта, высоты и покрова. */
    public int moveCost(int tile) {
        return moveCosts[tile];
    }

    /** Непроходима ли клетка сама по себе: хватит, чтобы непроходимым был любой из её слоёв. */
    public boolean impassable(int tile) {
        return Bits.get(impassableTiles, tile);
    }

    /**
     * Бонус защиты клетки в процентах. Высота и покров складываются (холмы под лесом защищают
     * лучше голых); у ровной открытой клетки — бонус грунта. Для клеток, какие бывают в Civ3,
     * выходит то же число, что там.
     */
    public int defenseBonusPercent(int tile) {
        if (relief[tile] == NONE && cover[tile] == NONE) {
            return terrainTypes.get(ground[tile] & 0xFF).defenseBonusPercent();
        }
        return (relief[tile] == NONE ? 0 : terrainTypes.get(relief[tile] & 0xFF).defenseBonusPercent())
                + (cover[tile] == NONE ? 0 : terrainTypes.get(cover[tile] & 0xFF).defenseBonusPercent());
    }

    /** Можно ли основать город на клетке: это должны позволять и грунт, и высота, и покров. */
    public boolean allowsCity(int tile) {
        return !Bits.get(noCityTypes, ground[tile] & 0xFF)
                && (relief[tile] == NONE || !Bits.get(noCityTypes, relief[tile] & 0xFF))
                && (cover[tile] == NONE || !Bits.get(noCityTypes, cover[tile] & 0xFF));
    }

    /** Признаки клетки маской, см. {@link TileFeature#maskOf}. */
    public int features(int tile) {
        return features[tile];
    }

    public List<ResourceDef> resourceTypes() {
        return resourceTypes;
    }

    /** Номер ресурса клетки в {@link #resourceTypes()} или {@link #NO_TYPE}. */
    public int resourceIndex(int tile) {
        return resource[tile] == NONE ? NO_TYPE : resource[tile] & 0xFF;
    }

    /** Ресурс клетки или {@code null}. */
    public ResourceDef resourceAt(int tile) {
        return resource[tile] == NONE ? null : resourceTypes.get(resource[tile] & 0xFF);
    }

    public int startCount() {
        return starts.length;
    }

    /** Клетка стартовой позиции игрока с данным номером. */
    public int startTile(int player) {
        return starts[player];
    }

    // ---- По позиции: обёртки для клиента и тестов.

    /** См. {@link #terrainIndex}. */
    public TerrainDef terrainAt(TilePos pos) {
        return terrainAt(grid.indexOf(pos));
    }

    /** Грунт клетки: что лежит под лесом, холмами и горами. */
    public TerrainDef baseTerrainAt(TilePos pos) {
        return groundAt(grid.indexOf(pos));
    }

    public boolean hasFeature(TilePos pos, TileFeature feature) {
        return (features[grid.indexOf(pos)] & feature.mask()) != 0;
    }
}
