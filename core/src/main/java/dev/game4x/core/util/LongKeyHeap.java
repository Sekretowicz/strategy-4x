package dev.game4x.core.util;

import java.util.Arrays;

/**
 * Очередь с приоритетом на двух массивах: ключ {@code long} и номер {@code int}. Первой выходит
 * запись с наименьшим ключом, при равных ключах — с меньшим номером. В ключ обычно упаковано
 * несколько полей сравнения.
 */
public final class LongKeyHeap {

    private long[] keys;
    private int[] values;
    private int size;

    public LongKeyHeap(int capacity) {
        keys = new long[Math.max(4, capacity)];
        values = new int[keys.length];
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public void clear() {
        size = 0;
    }

    public void add(long key, int value) {
        if (size == keys.length) {
            keys = Arrays.copyOf(keys, size * 2);
            values = Arrays.copyOf(values, size * 2);
        }
        int i = size++;
        while (i > 0) {
            int parent = (i - 1) >>> 1;
            if (!less(key, value, keys[parent], values[parent])) {
                break;
            }
            keys[i] = keys[parent];
            values[i] = values[parent];
            i = parent;
        }
        keys[i] = key;
        values[i] = value;
    }

    /** Ключ записи, которую вернёт {@link #poll}. */
    public long minKey() {
        return keys[0];
    }

    /** Убирает запись с наименьшим ключом и возвращает её номер. */
    public int poll() {
        int result = values[0];
        size--;
        long key = keys[size];
        int value = values[size];
        int i = 0;
        while (true) {
            int child = 2 * i + 1;
            if (child >= size) {
                break;
            }
            if (child + 1 < size && less(keys[child + 1], values[child + 1], keys[child], values[child])) {
                child++;
            }
            if (!less(keys[child], values[child], key, value)) {
                break;
            }
            keys[i] = keys[child];
            values[i] = values[child];
            i = child;
        }
        keys[i] = key;
        values[i] = value;
        return result;
    }

    private static boolean less(long keyA, int valueA, long keyB, int valueB) {
        return keyA < keyB || keyA == keyB && valueA < valueB;
    }
}
