package dev.game4x.core.view;

import dev.game4x.core.data.Job;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Туман войны в снимке: что каждый игрок разведал и видит сейчас, что помнит о скрытых клетках и последние
 * увиденные им города. Снимок показывает всю карту; прятать скрытое — дело клиента. Копия на момент снимка
 * ({@link MapSnapshot#sight()}).
 */
public final class SightView {
    private final WorldMap map;
    private final int playerCount;
    /** Настоящие улучшения и владельцы клеток снимка: ответ там, где тумана нет. */
    private final short[] tileImprovements;
    private final byte[] tileOwner;
    /** Обзор: есть ли туман; бит на пару (игрок, клетка) — разведана, видна сейчас. */
    private final boolean fog;
    private final long[] explored;
    private final long[] visible;
    /** Что игрок знает о клетке: улучшения и владелец (видимой — настоящие, скрытой — запомненные). */
    private final short[] knownImprovements;
    private final byte[] knownOwner;
    /** Запомненные города по возрастанию ключа {@code player * tiles + tile}. */
    private final int[] memoryKey;
    private final byte[] memoryOwner;
    private final short[] memorySize;
    private final byte[] memorySizeLevel;
    private final String[] memoryName;


    private SightView(WorldMap map, World world, short[] tileImprovements, byte[] tileOwner) {
        this.map = map;
        this.tileImprovements = tileImprovements;
        this.tileOwner = tileOwner;
        this.playerCount = world == null ? 0 : world.playerCount();
        int tileCount = map.grid().tileCount();
        this.fog = world != null && world.vision().fog();
        int players = fog ? world.playerCount() : 0;
        this.explored = Bits.create(players * tileCount);
        this.visible = Bits.create(players * tileCount);
        this.knownImprovements = new short[players * tileCount];
        this.knownOwner = new byte[players * tileCount];
        for (int player = 0; player < players; player++) {
            for (int tile = 0, at = player * tileCount; tile < tileCount; tile++, at++) {
                if (world.vision().explored(player, tile)) {
                    Bits.set(explored, at);
                }
                if (world.vision().visible(player, tile)) {
                    Bits.set(visible, at);
                }
                knownImprovements[at] = (short) world.vision().knownImprovements(player, tile);
                knownOwner[at] = (byte) world.vision().knownOwner(player, tile);
            }
        }
        int memories = fog ? world.vision().cityMemoryCount() : 0;
        long[] order = new long[memories];
        for (int memory = 0; memory < memories; memory++) {
            order[memory] = (long) (world.vision().cityMemoryPlayer(memory) * tileCount + world.vision().cityMemoryTile(memory)) << 32
                    | memory;
        }
        java.util.Arrays.sort(order);
        this.memoryKey = new int[memories];
        this.memoryOwner = new byte[memories];
        this.memorySize = new short[memories];
        this.memorySizeLevel = new byte[memories];
        this.memoryName = new String[memories];
        for (int n = 0; n < memories; n++) {
            int memory = (int) order[n];
            memoryKey[n] = (int) (order[n] >>> 32);
            memoryOwner[n] = (byte) world.vision().cityMemoryOwner(memory);
            memorySize[n] = (short) world.vision().cityMemorySize(memory);
            memorySizeLevel[n] = (byte) (memorySize[n] <= world.rules().townMaxSize() ? 0
                    : memorySize[n] <= world.rules().cityMaxSize() ? 1 : 2);
            memoryName[n] = world.vision().cityMemoryName(memory);
        }
    }

    static SightView of(WorldMap map, World world, short[] tileImprovements, byte[] tileOwner) {
        return new SightView(map, world, tileImprovements, tileOwner);
    }

    /** Есть ли в партии туман войны. Без него {@link #explored} и {@link #visible} — всегда да. */
    public boolean fog() {
        return fog;
    }

    private boolean tracked(int player) {
        return fog && player >= 0 && player < playerCount;
    }

    /** Разведал ли игрок клетку. Без тумана, для варваров и «никого» — да. */
    public boolean explored(int player, int tile) {
        return !tracked(player) || Bits.get(explored, player * map.grid().tileCount() + tile);
    }

    /** Видит ли игрок клетку сейчас. Без тумана, для варваров и «никого» — да. */
    public boolean visible(int player, int tile) {
        return !tracked(player) || Bits.get(visible, player * map.grid().tileCount() + tile);
    }

    /**
     * Улучшения клетки (запись {@code Job}), какими их знает игрок: на видимой — настоящие, на скрытой —
     * какими он их видел последний раз, на неразведанной — никаких.
     */
    public int knownImprovements(int player, int tile) {
        if (!tracked(player)) {
            return tileImprovements.length == 0 ? 0 : tileImprovements[tile] & 0xFFFF;
        }
        return knownImprovements[player * map.grid().tileCount() + tile] & 0xFFFF;
    }

    /** Знает ли игрок об улучшении на клетке (см. {@link #knownImprovements}). */
    public boolean knowsImprovement(int player, int tile, Job job) {
        return job.in(knownImprovements(player, tile));
    }

    /** Чья клетка, насколько знает игрок: на скрытой — чьей была, когда он её видел; не знает — {@link World#NONE}. */
    public int knownOwner(int player, int tile) {
        return tracked(player) ? knownOwner[player * map.grid().tileCount() + tile] : tileOwner[tile];
    }

    /**
     * Город, который игрок помнит на скрытой клетке: номер записи для {@code rememberedCity*} или {@link World#NONE}.
     * На видимой клетке памяти нет — там настоящий город ({@code cityAt}); на скрытой настоящий город
     * игроку не виден: он мог вырасти, перейти к другому или исчезнуть.
     */
    public int rememberedCityAt(int player, int tile) {
        if (!tracked(player)) {
            return World.NONE;
        }
        int at = java.util.Arrays.binarySearch(memoryKey, player * map.grid().tileCount() + tile);
        return at < 0 ? World.NONE : at;
    }

    /** Сколько записей о запомненных городах у всех игроков; записи упорядочены по игроку и клетке. */
    public int rememberedCityCount() {
        return memoryKey.length;
    }

    /** Чья это память. */
    public int rememberedCityPlayer(int memory) {
        return memoryKey[memory] / map.grid().tileCount();
    }

    public int rememberedCityTile(int memory) {
        return memoryKey[memory] % map.grid().tileCount();
    }

    /** Чьим город был, когда игрок видел его последний раз. */
    public int rememberedCityOwner(int memory) {
        return memoryOwner[memory];
    }

    /** Размер города, когда игрок видел его последний раз. */
    public int rememberedCitySize(int memory) {
        return memorySize[memory];
    }

    /** Ступень размера запомненного города, как {@code MapSnapshot.citySizeLevel}: посёлок, город, мегаполис. */
    public int rememberedCitySizeLevel(int memory) {
        return memorySizeLevel[memory];
    }

    public String rememberedCityName(int memory) {
        return memoryName[memory];
    }
}
