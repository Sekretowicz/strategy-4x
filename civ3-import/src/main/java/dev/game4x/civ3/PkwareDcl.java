package dev.game4x.civ3;

import java.io.ByteArrayOutputStream;

/**
 * Распаковка PKWare Data Compression Library («implode»): так сжаты .biq и .sav Civ3.
 *
 * <p>Алгоритм — по {@code blast.c} Марка Адлера (zlib/contrib/blast), см. THIRD_PARTY_NOTICES.md.
 * Поддержан только режим с некодированными литералами: другого в файлах Civ3 не встречается.
 */
final class PkwareDcl {

    private static final int MAX_BITS = 13;
    private static final int END_OF_STREAM = 519;
    private static final int[] LENGTH_BASE = {3, 2, 4, 5, 6, 7, 8, 9, 10, 12, 16, 24, 40, 72, 136, 264};
    private static final int[] LENGTH_EXTRA = {0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8};

    private static final Huffman LENGTH_CODE = new Huffman(16, new int[] {2, 35, 36, 53, 38, 23});
    private static final Huffman DISTANCE_CODE = new Huffman(64, new int[] {2, 20, 53, 230, 247, 151, 248});

    private final byte[] in;
    private int pos;
    private int bitBuffer;
    private int bitCount;

    private PkwareDcl(byte[] in) {
        this.in = in;
    }

    /** Файлы Civ3 начинаются с байта 0 (литералы не кодированы) и размера словаря 4–6. */
    static boolean looksCompressed(byte[] data) {
        return data.length > 2 && data[0] == 0 && data[1] >= 4 && data[1] <= 6;
    }

    static byte[] decompress(byte[] compressed) {
        return new PkwareDcl(compressed).run();
    }

    private byte[] run() {
        int codedLiterals = bits(8);
        int dictionaryBits = bits(8);
        if (codedLiterals != 0) {
            throw new IllegalArgumentException("PKWare stream with coded literals is not supported");
        }
        if (dictionaryBits < 4 || dictionaryBits > 6) {
            throw new IllegalArgumentException("Bad PKWare dictionary size: " + dictionaryBits);
        }

        Output out = new Output(in.length * 4);
        while (true) {
            if (bits(1) == 0) {
                out.write(bits(8));
                continue;
            }
            int symbol = decode(LENGTH_CODE);
            int length = LENGTH_BASE[symbol] + bits(LENGTH_EXTRA[symbol]);
            if (length == END_OF_STREAM) {
                return out.toByteArray();
            }
            int lowBits = length == 2 ? 2 : dictionaryBits;
            int distance = (decode(DISTANCE_CODE) << lowBits) + bits(lowBits) + 1;
            out.copyFromBack(distance, length);
        }
    }

    private int bits(int need) {
        int value = bitBuffer;
        while (bitCount < need) {
            if (pos >= in.length) {
                throw new IllegalArgumentException("PKWare stream is truncated");
            }
            value |= (in[pos++] & 0xFF) << bitCount;
            bitCount += 8;
        }
        bitBuffer = value >>> need;
        bitCount -= need;
        return value & ((1 << need) - 1);
    }

    /** Коды в потоке записаны инвертированными и старшим битом вперёд. */
    private int decode(Huffman code) {
        int value = 0;
        int first = 0;
        int index = 0;
        for (int length = 1; length <= MAX_BITS; length++) {
            value |= bits(1) ^ 1;
            int count = code.count[length];
            if (value < first + count) {
                return code.symbol[index + (value - first)];
            }
            index += count;
            first = (first + count) << 1;
            value <<= 1;
        }
        throw new IllegalArgumentException("Bad PKWare code");
    }

    /** Канонический код Хаффмана, заданный сжатым списком длин: байт = (повторов − 1) << 4 | длина. */
    private static final class Huffman {
        final int[] count = new int[MAX_BITS + 1];
        final int[] symbol;

        Huffman(int symbols, int[] packedLengths) {
            int[] lengths = new int[symbols];
            int n = 0;
            for (int packed : packedLengths) {
                for (int repeat = (packed >> 4) + 1; repeat > 0; repeat--) {
                    lengths[n++] = packed & 0xF;
                }
            }
            for (int i = 0; i < n; i++) {
                count[lengths[i]]++;
            }
            int[] offset = new int[MAX_BITS + 2];
            for (int length = 1; length <= MAX_BITS; length++) {
                offset[length + 1] = offset[length] + count[length];
            }
            symbol = new int[symbols];
            for (int i = 0; i < n; i++) {
                if (lengths[i] != 0) {
                    symbol[offset[lengths[i]]++] = i;
                }
            }
        }
    }

    private static final class Output extends ByteArrayOutputStream {
        Output(int size) {
            super(size);
        }

        void copyFromBack(int distance, int length) {
            if (distance > count) {
                throw new IllegalArgumentException("PKWare back-reference before start of data");
            }
            // Побайтно: источник и приёмник могут перекрываться.
            for (int i = 0; i < length; i++) {
                write(buf[count - distance]);
            }
        }
    }
}
