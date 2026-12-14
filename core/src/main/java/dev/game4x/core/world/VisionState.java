package dev.game4x.core.world;

import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VisionParams;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;

import java.util.Arrays;
import java.util.List;

/**
 * Туман войны: кто что видит, что разведано и что игрок помнит о скрывшихся клетках и городах. Выделено из
 * {@link World}: мир держит состояние полем {@code vision()} и дёргает {@code look}/{@code unitSight}, когда
 * меняются юниты, города и границы. Без тумана ({@code VisionParams.NONE}) массивы пустые и не ведутся.
 */
public final class VisionState {
    private static final int NONE = World.NONE;
    private final transient World world;
    private final transient VisionParams params;
    private final int playerCount;
    private final int tiles;

    /** Высота клетки для обзора: наибольшая из высот её грунта, высоты и покрова. */
    private final byte[] tileHeight;
    /**
     * Сколько смотрящих игрока (юнитов, городов, клеток территории) видят клетку: {@code [player * tiles + tile]}.
     * Счётчик, а не бит: со снятием одного смотрящего клетка видна, пока её видит другой.
     */
    private final short[] sight;
    /** Разведанные клетки: бит на пару (игрок, клетка); раз разведанная, клетка остаётся разведанной. */
    private final long[] explored;
    /** Что игрок помнит о клетке, которую сейчас не видит: улучшения и чья она. Записывается, когда клетка скрылась. */
    private final short[] seenImprovements;
    private final byte[] seenOwner;
    /** Есть ли у игрока память о городе на клетке: бит на пару (игрок, клетка). */
    private final long[] cityMemoryBits;
    /** Помнимые города — параллельные массивы; номер непостоянен (удалённую запись заменяет последняя). */
    private int cityMemoryCount;
    private byte[] cityMemoryPlayer = new byte[4];
    private int[] cityMemoryTile = new int[4];
    private byte[] cityMemoryOwner = new byte[4];
    private short[] cityMemorySize = new short[4];
    private String[] cityMemoryName = new String[4];
    private final transient long[] unitTypeRadar;
    /** Рабочая память обзора: клетки области вокруг смотрящего. */
    private final transient int[] sightArea;

    VisionState(World world, VisionParams params, int playerCount, int tiles, List<UnitDef> unitTypes) {
        this.world = world;
        this.params = params;
        this.playerCount = playerCount;
        this.tiles = tiles;
        boolean fog = params.fog();
        this.tileHeight = new byte[fog ? tiles : 0];
        for (int tile = 0; fog && tile < tiles; tile++) {
            tileHeight[tile] = (byte) heightAt(tile);
        }
        int known = fog ? playerCount * tiles : 0;
        this.sight = new short[known];
        this.explored = Bits.create(known);
        this.seenImprovements = new short[known];
        this.seenOwner = new byte[known];
        Arrays.fill(seenOwner, (byte) NONE);
        this.cityMemoryBits = Bits.create(known);
        int reach = fog ? params.maxReach() : 0;
        this.sightArea = new int[(2 * reach + 1) * (2 * reach + 1)];
        this.unitTypeRadar = Bits.create(Math.max(1, unitTypes.size()));
        for (int type = 0; type < unitTypes.size(); type++) {
            if (unitTypes.get(type).tags().contains(UnitDef.TAG_RADAR)) {
                Bits.set(unitTypeRadar, type);
            }
        }
    }

    private int height(TerrainDef type) {
        return type == null ? 0 : params.heights().getOrDefault(type.id(), 0);
    }

    private int heightAt(int tile) {
        var map = world.map();
        return Math.max(height(map.groundAt(tile)), Math.max(height(map.reliefAt(tile)), height(map.coverAt(tile))));
    }

    /** Покров клетки снят: если высота для обзора изменилась, обзор пересчитывается. */
    void coverCleared(int tile) {
        if (tileHeight.length > 0) {
            var map = world.map();
            int height = Math.max(height(map.groundAt(tile)), height(map.reliefAt(tile)));
            if (height != tileHeight[tile]) {
                tileHeight[tile] = (byte) height;
                rebuildVision();
            }
        }
    }

    /** Есть ли в партии туман войны ({@code GameRules.vision}); без него каждый видит всю карту. */
    public boolean fog() {
        return sight.length > 0;
    }

    /** Видит ли игрок клетку сейчас. Без тумана и для варваров — всегда. */
    public boolean visible(int player, int tile) {
        return !tracked(player) || sight[player * tileCount() + tile] > 0;
    }

    /** Разведал ли игрок клетку: хоть раз видел её или получил её на карте. Без тумана и для варваров — всегда. */
    public boolean explored(int player, int tile) {
        return !tracked(player) || Bits.get(explored, player * tileCount() + tile);
    }

    /** Сколько смотрящих игрока видят клетку сейчас; без тумана — ноль. Для проверок и отладки. */
    public int sightCount(int player, int tile) {
        return tracked(player) ? sight[player * tileCount() + tile] : 0;
    }

    /**
     * Улучшения клетки, какими игрок их знает: видимой — настоящие, разведанной и скрытой — запомненные, когда
     * она скрылась; неразведанной — ноль.
     */
    public int knownImprovements(int player, int tile) {
        if (visible(player, tile)) {
            return world.tileImprovements(tile);
        }
        return explored(player, tile) ? seenImprovements[player * tileCount() + tile] : 0;
    }

    /** Чья клетка, насколько это знает игрок (как {@link #knownImprovements}); не знает — {@link #NONE}. */
    public int knownOwner(int player, int tile) {
        if (visible(player, tile)) {
            return world.tileOwner(tile);
        }
        return explored(player, tile) ? seenOwner[player * tileCount() + tile] : NONE;
    }

    /** Сколько записей о запомненных городах у всех игроков; номер записи непостоянен. */
    public int cityMemoryCount() {
        return cityMemoryCount;
    }

    /** Чья это память о городе. */
    public int cityMemoryPlayer(int memory) {
        return cityMemoryPlayer[memory];
    }

    public int cityMemoryTile(int memory) {
        return cityMemoryTile[memory];
    }

    /** Чьим был город, когда игрок видел его последний раз. */
    public int cityMemoryOwner(int memory) {
        return cityMemoryOwner[memory];
    }

    public int cityMemorySize(int memory) {
        return cityMemorySize[memory];
    }

    public String cityMemoryName(int memory) {
        return cityMemoryName[memory];
    }

    /**
     * Запись о городе, который игрок помнит на клетке, или {@link #NONE}. Память есть только о скрытых клетках:
     * город на видимой клетке игрок видит сам.
     */
    public int cityMemoryAt(int player, int tile) {
        if (!tracked(player) || !Bits.get(cityMemoryBits, player * tileCount() + tile)) {
            return NONE;
        }
        for (int memory = 0; memory < cityMemoryCount; memory++) {
            if (cityMemoryPlayer[memory] == player && cityMemoryTile[memory] == tile) {
                return memory;
            }
        }
        return NONE;
    }

    /**
     * Игрок узнаёт клетку от другого (обмен картами): она становится разведанной, а память о ней — тем, что
     * знает {@code source}: видит он её — настоящим, нет — его памятью. Клетку, которую игрок видит сам, не трогает.
     */
    public void learnTile(int player, int tile, int source) {
        if (!tracked(player) || visible(player, tile) || !explored(source, tile)) {
            return;
        }
        int at = player * tileCount() + tile;
        Bits.set(explored, at);
        forgetCity(player, tile);
        if (visible(source, tile) || !tracked(source)) {
            remember(player, tile);
            return;
        }
        int from = source * tileCount() + tile;
        seenImprovements[at] = seenImprovements[from];
        seenOwner[at] = seenOwner[from];
        int memory = cityMemoryAt(source, tile);
        if (memory != NONE) {
            addCityMemory(player, tile, cityMemoryOwner[memory], cityMemorySize[memory], cityMemoryName[memory]);
        }
    }

    /**
     * Пересчитывает, кто что видит, с нуля по юнитам, городам и территории. Обзор ведётся по ходу дела
     * (шаг юнита, город, граница), поэтому нужен только для проверки: итог должен совпасть с тем, что был.
     * Клетки, которые скрылись или показались при пересчёте, разведываются и запоминаются как обычно.
     */
    public void rebuildVision() {
        if (!fog()) {
            return;
        }
        short[] before = sight.clone();
        Arrays.fill(sight, (short) 0);
        // Пересчёт без побочных действий: разведку и память правим ниже по разнице.
        rebuilding = true;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit)) {
                unitSight(unit, world.units().owner(unit), world.units().tile(unit), 1);
            }
        }
        for (int city = 0; city < world.cities().count(); city++) {
            look(world.cities().owner(city), world.cities().tile(city), params.cityRadius(), false, 1);
        }
        for (int tile = 0; tile < tiles; tile++) {
            look(world.tileOwner(tile), tile, params.radius(), false, 1);
        }
        rebuilding = false;
        int tiles = tileCount();
        for (int at = 0; at < sight.length; at++) {
            if (before[at] > 0 && sight[at] == 0) {
                remember(at / tiles, at % tiles);
            } else if (before[at] == 0 && sight[at] > 0) {
                Bits.set(explored, at);
                forgetCity(at / tiles, at % tiles);
            }
        }
    }

    private transient boolean rebuilding;

    private int tileCount() {
        return tiles;
    }

    /** Ведётся ли обзор игрока: есть туман и это игрок, а не варвары и не «никто». */
    private boolean tracked(int player) {
        return sight.length > 0 && player >= 0 && player < playerCount;
    }

    /** Обзор юнита на клетке: прибавить ({@code delta} = 1) или снять (-1). */
    void unitSight(int unit, int owner, int tile, int delta) {
        look(owner, tile, params.radius(), Bits.get(unitTypeRadar, world.units().type(unit)), delta);
    }

    /**
     * Смотрящий игрока на клетке {@code at} видит клетки в {@code radius} шагов; с возвышенности — ещё кольцо,
     * если между ними есть клетка ниже; с радаром — на {@code radarRadius}, сквозь рельеф. Снятие ({@code delta}
     * = -1) обходит ровно те же клетки, что прибавление: карта неизменна.
     */
    void look(int player, int at, int radius, boolean radar, int delta) {
        if (!tracked(player)) {
            return;
        }
        GridTopology grid = world.map().grid();
        int height = tileHeight[at];
        int radarRadius = radar ? params.radarRadius() : 0;
        int reach = Math.max(height > 0 ? radius + 1 : radius, radarRadius);
        int count = grid.area(at, reach, sightArea);
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int row = player * tileCount();
        for (int i = 0; i < count; i++) {
            int tile = sightArea[i];
            int distance = grid.distance(at, tile);
            boolean seen = distance <= radius || distance <= radarRadius;
            for (int d = 0; !seen && height > 0 && distance == radius + 1 && d < directions; d++) {
                int between = neighbors[tile * directions + d];
                seen = between == at || between != GridTopology.NO_TILE && tileHeight[between] < height
                        && grid.distance(at, between) == radius;
            }
            if (seen) {
                touch(row + tile, player, tile, delta);
            }
        }
    }

    private void touch(int index, int player, int tile, int delta) {
        if (delta > 0) {
            if (sight[index]++ == 0 && !rebuilding) {
                Bits.set(explored, index);
                forgetCity(player, tile);
            }
        } else if (--sight[index] == 0 && !rebuilding) {
            remember(player, tile);
        }
    }

    /** Клетка скрылась от игрока: он запоминает её такой, какой видел последней. */
    private void remember(int player, int tile) {
        int at = player * tileCount() + tile;
        seenImprovements[at] = (short) world.tileImprovements(tile);
        seenOwner[at] = (byte) world.tileOwner(tile);
        forgetCity(player, tile);
        int city = world.cityAt(tile);
        if (city != NONE) {
            addCityMemory(player, tile, world.cities().owner(city), world.cities().population(city), world.cities().name(city));
        }
    }

    private void addCityMemory(int player, int tile, int owner, int size, String name) {
        if (cityMemoryCount == cityMemoryTile.length) {
            int length = cityMemoryCount * 2;
            cityMemoryPlayer = Arrays.copyOf(cityMemoryPlayer, length);
            cityMemoryTile = Arrays.copyOf(cityMemoryTile, length);
            cityMemoryOwner = Arrays.copyOf(cityMemoryOwner, length);
            cityMemorySize = Arrays.copyOf(cityMemorySize, length);
            cityMemoryName = Arrays.copyOf(cityMemoryName, length);
        }
        int memory = cityMemoryCount++;
        cityMemoryPlayer[memory] = (byte) player;
        cityMemoryTile[memory] = tile;
        cityMemoryOwner[memory] = (byte) owner;
        cityMemorySize[memory] = (short) size;
        cityMemoryName[memory] = name;
        Bits.set(cityMemoryBits, player * tileCount() + tile);
    }

    private void forgetCity(int player, int tile) {
        int memory = cityMemoryAt(player, tile);
        if (memory == NONE) {
            return;
        }
        Bits.clear(cityMemoryBits, player * tileCount() + tile);
        int last = --cityMemoryCount;
        cityMemoryPlayer[memory] = cityMemoryPlayer[last];
        cityMemoryTile[memory] = cityMemoryTile[last];
        cityMemoryOwner[memory] = cityMemoryOwner[last];
        cityMemorySize[memory] = cityMemorySize[last];
        cityMemoryName[memory] = cityMemoryName[last];
        cityMemoryName[last] = null;
    }
}
