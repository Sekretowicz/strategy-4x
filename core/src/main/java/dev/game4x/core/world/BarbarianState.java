package dev.game4x.core.world;

import dev.game4x.core.util.Bits;

import java.util.Arrays;

/**
 * Варвары: лагеря (клетка, накопленные ходы, восстание) и типы, которыми они воевали на прошлом ходу. Типы, с которых начинаются
 * линии юнитов варваров, выводятся из правил и не сохраняются. Выделено из {@link World}: мир держит состояние полем
 * {@code barbarians()}.
 */
public final class BarbarianState {
    /** Тип, с которого начинается пешая линия варваров, и вторая линия: номера в списке типов или {@link World#NONE}. */
    private final transient short basicType;
    private final transient short advancedType;
    /** Лагеря варваров: клетка по номеру лагеря. Номера идут подряд; место убранного занимает последний. */
    private int campCount;
    private int[] campTile = new int[8];
    /** Сколько ходов лагерь уже копит на следующего юнита. */
    private short[] campStock = new short[8];
    /** Восстание лагеря: ходов до него, ноль — не ждёт, {@link World#CAMP_RISEN} — поднялся и ещё не выступил. */
    private byte[] campUprising = new byte[8];
    /** Какими типами варвары воевали на прошлом ходу, по линиям; {@link World#NOT_SEEN} — ещё не сверяли. */
    private final short[] seenType = {World.NOT_SEEN, World.NOT_SEEN};
    /** Стоит ли на клетке лагерь: бит на клетку. */
    private final long[] campTiles;

    BarbarianState(int tiles, int basicType, int advancedType) {
        this.campTiles = Bits.create(tiles);
        this.basicType = (short) basicType;
        this.advancedType = (short) advancedType;
    }

    /** Тип, с которого начинается пешая линия варваров: номер в списке типов юнитов или {@link World#NONE}. */
    public int basicType() {
        return basicType;
    }

    /** Тип, с которого начинается вторая линия варваров, или {@link World#NONE}. */
    public int advancedType() {
        return advancedType;
    }

    public int campCount() {
        return campCount;
    }

    /** Клетка лагеря. Номер лагеря непостоянен: после {@link #removeCamp} его может занять другой. */
    public int campTile(int camp) {
        return campTile[camp];
    }

    /** Номер лагеря на клетке или {@link World#NONE}. */
    public int campAt(int tile) {
        if (!Bits.get(campTiles, tile)) {
            return World.NONE;
        }
        int camp = 0;
        while (campTile[camp] != tile) {
            camp++;
        }
        return camp;
    }

    /**
     * Заводит лагерь без проверки правил и без юнитов.
     *
     * @return номер нового лагеря
     */
    public int addCamp(int tile) {
        if (Bits.get(campTiles, tile)) {
            throw new IllegalStateException("Tile " + tile + " already has a camp");
        }
        if (campCount == campTile.length) {
            campTile = Arrays.copyOf(campTile, campCount * 2);
            campStock = Arrays.copyOf(campStock, campCount * 2);
            campUprising = Arrays.copyOf(campUprising, campCount * 2);
        }
        Bits.set(campTiles, tile);
        campTile[campCount] = tile;
        campStock[campCount] = 0;
        campUprising[campCount] = 0;
        return campCount++;
    }

    /** Убирает лагерь; его номер достаётся последнему из оставшихся. */
    public void removeCamp(int camp) {
        Bits.clear(campTiles, campTile[camp]);
        campCount--;
        campTile[camp] = campTile[campCount];
        campStock[camp] = campStock[campCount];
        campUprising[camp] = campUprising[campCount];
    }

    /** Сколько ходов лагерь уже копит на следующего юнита. */
    public int campStock(int camp) {
        return campStock[camp];
    }

    public void setCampStock(int camp, int turns) {
        campStock[camp] = (short) turns;
    }

    /** Восстание лагеря: ходов до него; ноль — не ждёт; {@link World#CAMP_RISEN} — поднялся и ещё не выступил. */
    public int campUprising(int camp) {
        return campUprising[camp];
    }

    public void setCampUprising(int camp, int turns) {
        campUprising[camp] = (byte) turns;
    }

    /**
     * Каким типом варвары воевали на прошлом ходу: по смене типа видно, что у них появилась новая линия.
     *
     * @param line 0 — пешая линия, 1 — вторая
     * @return номер типа, {@link World#NONE} — линии пока нет, {@link World#NOT_SEEN} — ещё не сверяли
     */
    public int seenType(int line) {
        return seenType[line];
    }

    public void setSeenType(int line, int type) {
        seenType[line] = (short) type;
    }

    // ---- Отпечаток мира

    long mix(long hash) {
        hash = World.mix(hash, campCount);
        for (int camp = 0; camp < campCount; camp++) {
            hash = World.mix(hash, (long) campTile[camp] << 32 | (campStock[camp] & 0xFFFF) << 8 | campUprising[camp] & 0xFF);
        }
        return World.mix(hash, (long) seenType[0] << 16 | seenType[1] & 0xFFFF);
    }
}
