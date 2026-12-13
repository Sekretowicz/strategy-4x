package dev.game4x.core.world;

import java.util.Arrays;

/**
 * Колонии: клетка и владелец; номер колонии непостоянен. Колония меняет торговую сеть, поэтому при добавлении и удалении
 * сообщает {@link TradeState}, что сеть устарела. Выделено из {@link World}: мир держит состояние полем {@code colonies()}.
 */
public final class ColonyState {
    private int count;
    private int[] tile = new int[4];
    private byte[] owner = new byte[4];
    private final transient TradeState trade;

    ColonyState(TradeState trade) {
        this.trade = trade;
    }

    public int count() {
        return count;
    }

    /** Клетка колонии. Номер колонии непостоянен: после {@link #remove} его может занять другая. */
    public int tile(int colony) {
        return tile[colony];
    }

    public int owner(int colony) {
        return owner[colony];
    }

    /** Номер колонии на клетке или {@link World#NONE}. */
    public int at(int tile) {
        for (int colony = 0; colony < count; colony++) {
            if (this.tile[colony] == tile) {
                return colony;
            }
        }
        return World.NONE;
    }

    /** Заводит колонию без проверки правил. */
    public int add(int tile, int owner) {
        if (count == this.tile.length) {
            this.tile = Arrays.copyOf(this.tile, count * 2);
            this.owner = Arrays.copyOf(this.owner, count * 2);
        }
        this.tile[count] = tile;
        this.owner[count] = (byte) owner;
        trade.markStale();
        return count++;
    }

    /** Убирает колонию; её номер достаётся последней из оставшихся. */
    public void remove(int colony) {
        count--;
        tile[colony] = tile[count];
        owner[colony] = owner[count];
        trade.markStale();
    }

    // ---- Отпечаток мира

    long mix(long hash) {
        hash = World.mix(hash, count);
        for (int colony = 0; colony < count; colony++) {
            hash = World.mix(hash, (long) tile[colony] << 8 | owner[colony] & 0xFF);
        }
        return hash;
    }
}
