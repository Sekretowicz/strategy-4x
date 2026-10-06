package dev.game4x.core.util;

/**
 * Набор флагов по номеру (клетки, угла) в массиве {@code long}: бит на флаг вместо байта
 * у {@code boolean[]}.
 *
 * <p>Запись не атомарна: соседние флаги лежат в одном слове, поэтому писать из нескольких потоков
 * нельзя. Читать параллельно можно.
 */
public final class Bits {

    private Bits() {
    }

    public static long[] create(int size) {
        return new long[(size + 63) >>> 6];
    }

    public static boolean get(long[] bits, int index) {
        return (bits[index >>> 6] & (1L << index)) != 0;
    }

    public static void set(long[] bits, int index) {
        bits[index >>> 6] |= 1L << index;
    }

    public static void clear(long[] bits, int index) {
        bits[index >>> 6] &= ~(1L << index);
    }

    public static int count(long[] bits) {
        int count = 0;
        for (long word : bits) {
            count += Long.bitCount(word);
        }
        return count;
    }
}
