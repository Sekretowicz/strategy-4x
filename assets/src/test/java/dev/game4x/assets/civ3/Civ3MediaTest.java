package dev.game4x.assets.civ3;

import dev.game4x.assets.RgbaImage;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class Civ3MediaTest {

    private static void le16(ByteArrayOutputStream out, int value) {
        out.write(value);
        out.write(value >> 8);
    }

    private static void le32(ByteArrayOutputStream out, int value) {
        le16(out, value);
        le16(out, value >> 16);
    }

    private static byte[] chunk(int type, byte[] body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        le32(out, body.length + 6);
        le16(out, type);
        out.writeBytes(body);
        return out.toByteArray();
    }

    private static byte[] frame(byte[]... chunks) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] chunk : chunks) {
            body.writeBytes(chunk);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        le32(out, body.size() + 16);
        le16(out, 0xF1FA);
        le16(out, chunks.length);
        out.writeBytes(new byte[8]);
        out.writeBytes(body.toByteArray());
        return out.toByteArray();
    }

    /** FLC 4×2 в два направления по два кадра: полный кадр, затем разница в одну пару точек. */
    private static byte[] flc() {
        ByteArrayOutputStream palette = new ByteArrayOutputStream();
        le16(palette, 1);
        palette.write(0);
        palette.write(0);
        for (int i = 0; i < 256; i++) {
            palette.write(i);
            palette.write(0);
            palette.write(255 - i);
        }
        // Строка 1: повтор цвета 100 четыре раза; строка 2: четыре разных цвета подряд.
        byte[] full = {1, 4, 100, 1, -4, 2, 70, (byte) 230, (byte) 250};
        // Разница: пропустить одну строку, затем во второй со сдвигом 2 записать пару (9, 71).
        ByteArrayOutputStream delta = new ByteArrayOutputStream();
        le16(delta, 1);
        le16(delta, -1);
        le16(delta, 1);
        delta.write(2);
        delta.write(1);
        delta.write(9);
        delta.write(71);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[128]);
        for (int direction = 0; direction < 2; direction++) {
            out.writeBytes(direction == 0 ? frame(chunk(4, palette.toByteArray()), chunk(15, full))
                    : frame(chunk(15, full)));
            out.writeBytes(frame(chunk(7, delta.toByteArray())));
            out.writeBytes(frame()); // кольцевой кадр
        }
        byte[] data = out.toByteArray();
        put16(data, 4, 0xAF12);
        put16(data, 6, 6);
        put16(data, 8, 4);
        put16(data, 10, 2);
        put16(data, 16, 66);
        put16(data, 80, 128);
        put16(data, 0x60, 2);
        put16(data, 0x62, 2);
        put16(data, 100, 118);
        put16(data, 102, 110);
        put16(data, 104, 240);
        put16(data, 106, 240);
        return data;
    }

    private static void put16(byte[] data, int at, int value) {
        data[at] = (byte) value;
        data[at + 1] = (byte) (value >> 8);
    }

    @Test
    void decodesDirectionsFullFramesAndDeltas() {
        Civ3Flic flic = Civ3Flic.decode(flc());

        assertThat(flic.width()).isEqualTo(4);
        assertThat(flic.height()).isEqualTo(2);
        assertThat(flic.directions()).isEqualTo(2);
        assertThat(flic.framesPerDirection()).isEqualTo(2);
        assertThat(flic.frameMillis()).isEqualTo(66);
        assertThat(flic.offsetLeft()).isEqualTo(118);
        assertThat(flic.canvasWidth()).isEqualTo(240);
        for (int direction = 0; direction < 2; direction++) {
            assertThat(flic.indexAt(direction, 0, 3, 0)).isEqualTo(100);
            assertThat(flic.indexAt(direction, 0, 0, 1)).isEqualTo(2);
            assertThat(flic.indexAt(direction, 0, 3, 1)).isEqualTo(250);
            // Второй кадр: первая строка и начало второй — как в первом, конец второй заменён.
            assertThat(flic.indexAt(direction, 1, 0, 0)).isEqualTo(100);
            assertThat(flic.indexAt(direction, 1, 1, 1)).isEqualTo(70);
            assertThat(flic.indexAt(direction, 1, 2, 1)).isEqualTo(9);
            assertThat(flic.indexAt(direction, 1, 3, 1)).isEqualTo(71);
        }
    }

    @Test
    void sheetsSplitCivColourFromTheRest() {
        Civ3Flic flic = Civ3Flic.decode(flc());
        int[] white = new int[256];
        Arrays.fill(white, 0xABABAB);

        RgbaImage base = flic.baseSheet();
        RgbaImage tint = flic.tintSheet(white);

        // Лист: два кадра в ряд, два направления друг под другом.
        assertThat(base.width()).isEqualTo(8);
        assertThat(base.height()).isEqualTo(4);
        // Обычный цвет 100 — из палитры файла, непрозрачный; в листе одежды его нет.
        assertThat(base.argb()[0]).isEqualTo(0xFF000000 | 100 << 16 | 155);
        assertThat(tint.argb()[0]).isZero();
        // Цвет 2 — одежда: только в листе одежды, серым из «белой» палитры.
        assertThat(base.argb()[8]).isZero();
        assertThat(tint.argb()[8]).isEqualTo(0xFFABABAB);
        // 230 — дымка (белая полупрозрачная), 250 — тень (чёрная полупрозрачная).
        assertThat(base.argb()[8 + 2] & 0xFFFFFF).isEqualTo(0xFFFFFF);
        assertThat(base.argb()[8 + 2] >>> 24).isBetween(1, 254);
        assertThat(base.argb()[8 + 3]).isEqualTo(80 << 24);
        // Второй кадр первого направления лежит правее первого.
        assertThat(tint.argb()[8 + 4 + 2]).isEqualTo(0xFFABABAB);
    }

    @Test
    void rejectsNonFlc() {
        assertThatThrownBy(() -> Civ3Flic.decode(new byte[200])).isInstanceOf(IllegalArgumentException.class);
    }

    private static void track(ByteArrayOutputStream out, int... bytes) {
        out.writeBytes("MTrk".getBytes(StandardCharsets.ISO_8859_1));
        out.write(0);
        out.write(0);
        out.write(0);
        out.write(bytes.length);
        for (int b : bytes) {
            out.write(b);
        }
    }

    @Test
    void ambGivesWavsWithDelaysFromMidiNotes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String wav : List.of("StepLeft.wav", "StepRight.WAV")) {
            out.writeBytes("kmap".getBytes(StandardCharsets.ISO_8859_1));
            out.writeBytes(new byte[] {40, 0, 0, 0, 2, 0, 0, 0, 1, 0, 0, 0});
            out.writeBytes(wav.getBytes(StandardCharsets.ISO_8859_1));
            out.write(0);
        }
        out.writeBytes("MThd".getBytes(StandardCharsets.ISO_8859_1));
        out.writeBytes(new byte[] {0, 0, 0, 6, 0, 1, 0, 3, 1, (byte) 0xE0}); // 480 тиков на четверть
        // Темп: 1 000 000 мкс на четверть, то есть 480 тиков в секунду.
        track(out, 0, 0xFF, 0x51, 3, 0x0F, 0x42, 0x40, 0, 0xFF, 0x2F, 0);
        // Дорожка первого звука: нота через 0x82 0x02 = 258 тиков; второго — через 111.
        track(out, 0, 0xB1, 0x20, 0, 0, 0xC1, 2, 0x82, 0x02, 0x91, 0x3E, 0x40, 0x2A, 0x81, 0x3E, 0x40, 0, 0xFF, 0x2F, 0);
        track(out, 0, 0xB0, 0x20, 0, 0, 0xC0, 1, 0x6F, 0x90, 0x3C, 0x40, 0x81, 0x3D, 0x80, 0x3C, 0x40, 0, 0xFF, 0x2F, 0);

        List<Civ3Amb.Entry> entries = Civ3Amb.decode(out.toByteArray());

        assertThat(entries).extracting(Civ3Amb.Entry::wavName).containsExactly("StepRight.WAV", "StepLeft.wav");
        assertThat(entries.get(0).delaySeconds()).isCloseTo(111 / 480f, within(1e-4f));
        assertThat(entries.get(1).delaySeconds()).isCloseTo(258 / 480f, within(1e-4f));
    }
}
