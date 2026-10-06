package dev.game4x.assets.civ3;

import dev.game4x.assets.RgbaImage;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PcxReaderTest {

    @Test
    void decodesRunsLiteralsAndPalette() {
        // 4×2: строка «7 7 7 7» одной серией; строка «1 2 254 0xC5». Значения от 0xC0 литералом
        // записать нельзя (старшие биты 11 — признак серии), поэтому они идут сериями длины 1.
        byte[] pcx = pcx(4, 2, 4, new int[] {0xC4, 7, 1, 2, 0xC1, 254, 0xC1, 0xC5});

        PcxImage image = PcxReader.decode(pcx);

        assertThat(image.width()).isEqualTo(4);
        assertThat(image.height()).isEqualTo(2);
        assertThat(image.indices()).containsExactly(7, 7, 7, 7, 1, 2, (byte) 254, (byte) 0xC5);
        assertThat(image.paletteRgb()[7]).isEqualTo(0x070809);
    }

    @Test
    void skipsPaddingByteOfOddWidth() {
        // Ширина 3, но в строке 4 байта: четвёртый — мусор.
        byte[] pcx = pcx(3, 2, 4, new int[] {1, 2, 3, 99, 4, 5, 6, 99});

        assertThat(PcxReader.decode(pcx).indices()).containsExactly(1, 2, 3, 4, 5, 6);
    }

    @Test
    void lastTwoPaletteIndicesAreTransparent() {
        byte[] pcx = pcx(4, 1, 4, new int[] {7, 0xC1, 253, 0xC1, 254, 0xC1, 255});

        RgbaImage rgba = Civ3Palette.toRgba(PcxReader.decode(pcx));

        assertThat(rgba.argb()).containsExactly(0xFF070809, 0xFFFDFEFF, 0, 0);
    }

    @Test
    void rejectsNonPcx() {
        assertThatThrownBy(() -> PcxReader.decode(new byte[2000]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Собирает PCX: палитра — цвет i равен (i, i+1, i+2). */
    private static byte[] pcx(int width, int height, int bytesPerLine, int[] body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] header = new byte[0x80];
        header[0] = 0x0A;
        header[1] = 5;
        header[2] = 1;
        header[3] = 8;
        header[8] = (byte) (width - 1);
        header[10] = (byte) (height - 1);
        header[0x41] = 1;
        header[0x42] = (byte) bytesPerLine;
        out.writeBytes(header);
        for (int b : body) {
            out.write(b);
        }
        for (int i = 0; i < 256; i++) {
            out.write(i);
            out.write(i + 1);
            out.write(i + 2);
        }
        return out.toByteArray();
    }
}
