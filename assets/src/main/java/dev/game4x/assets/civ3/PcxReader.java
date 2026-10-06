package dev.game4x.assets.civ3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Читатель PCX в том виде, в каком их использует Civ3: 8 бит на пиксель, одна плоскость,
 * палитра на 256 цветов в конце файла. Универсальным читателем PCX не является.
 *
 * <p>Порт {@code ConvertCiv3Media/ReadPcx.cs} из OpenCiv3 (MIT), см. THIRD_PARTY_NOTICES.md.
 */
public final class PcxReader {

    private static final int HEADER_SIZE = 0x80;
    private static final int PALETTE_SIZE = 768;

    private PcxReader() {
    }

    public static PcxImage read(Path file) {
        try {
            return decode(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    public static PcxImage decode(byte[] data) {
        if (data.length < HEADER_SIZE + PALETTE_SIZE || data[0] != 0x0A) {
            throw new IllegalArgumentException("Not a PCX file");
        }
        if (data[3] != 8 || data[0x41] != 1) {
            throw new IllegalArgumentException("Only 8-bit single-plane PCX is supported");
        }
        int width = u16(data, 8) - u16(data, 4) + 1;
        int height = u16(data, 10) - u16(data, 6) + 1;
        // Всегда чётное: при нечётной ширине в конце каждой строки лежит лишний байт.
        int bytesPerLine = u16(data, 0x42);

        byte[] indices = new byte[width * height];
        int in = HEADER_SIZE;
        int end = data.length - PALETTE_SIZE;
        int out = 0;
        int column = 0;
        while (out < indices.length) {
            if (in >= end) {
                throw new IllegalArgumentException("PCX data is truncated");
            }
            int run = 1;
            int value = data[in++] & 0xFF;
            if ((value & 0xC0) == 0xC0) {
                run = value & 0x3F;
                value = data[in++] & 0xFF;
            }
            // Серия может переходить через границу строки.
            for (int i = 0; i < run && out < indices.length; i++) {
                if (column < width) {
                    indices[out++] = (byte) value;
                }
                column = (column + 1) % bytesPerLine;
            }
        }

        int[] palette = new int[256];
        for (int i = 0; i < 256; i++) {
            int p = end + i * 3;
            palette[i] = (data[p] & 0xFF) << 16 | (data[p + 1] & 0xFF) << 8 | (data[p + 2] & 0xFF);
        }
        return new PcxImage(width, height, indices, palette);
    }

    private static int u16(byte[] data, int offset) {
        return (data[offset] & 0xFF) | (data[offset + 1] & 0xFF) << 8;
    }
}
