package dev.game4x.assets.civ3;

import dev.game4x.assets.RgbaImage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Анимация юнита Civ3: файл FLC, в котором подряд лежат несколько анимаций — по одной на
 * направление взгляда, — а в заголовке дописаны поля игры: число направлений, кадров в каждом
 * и место кадра на общем холсте 240×240, середина которого приходится на середину клетки.
 *
 * <p>Кадры хранятся номерами цветов палитры. Часть номеров особая: 0..15 и чётные до 63 — одежда
 * цвета цивилизации, 224..239 — дымка, 240..255 — тень. Поэтому наружу отдаются два листа:
 * {@link #baseSheet} — всё, кроме одежды, и {@link #tintSheet} — одежда в оттенках серого, которую
 * рисуют поверх, умножая на цвет игрока.
 *
 * <p>Это не читатель FLC вообще: понимает ровно те блоки, что встречаются в файлах игры.
 */
public final class Civ3Flic {

    /** Порядок направлений в файле: с какой стороны света юнит смотрит в ряду листа. */
    public static final int SOUTH_WEST = 0;
    public static final int SOUTH = 1;
    public static final int SOUTH_EAST = 2;
    public static final int EAST = 3;
    public static final int NORTH_EAST = 4;
    public static final int NORTH = 5;
    public static final int NORTH_WEST = 6;
    public static final int WEST = 7;

    private static final int MAGIC = 0xAF12;
    private static final int CHUNK_PALETTE = 4;
    private static final int CHUNK_DELTA = 7;
    private static final int CHUNK_RLE = 15;
    private static final int HAZE_START = 224;
    private static final int SHADOW_START = 240;

    private final int width;
    private final int height;
    private final int directions;
    private final int framesPerDirection;
    private final int frameMillis;
    private final int offsetLeft;
    private final int offsetTop;
    private final int canvasWidth;
    private final int canvasHeight;
    private final int[] paletteRgb = new int[256];
    /** Кадры номерами цветов: {@code [направление * framesPerDirection + кадр][y * width + x]}. */
    private final byte[][] frames;

    private Civ3Flic(byte[] data) {
        if (data.length < 128 || u16(data, 4) != MAGIC) {
            throw new IllegalArgumentException("Not a FLC file");
        }
        int totalFrames = u16(data, 6);
        width = u16(data, 8);
        height = u16(data, 10);
        frameMillis = Math.max(1, i32(data, 16));
        offsetLeft = u16(data, 100);
        offsetTop = u16(data, 102);
        canvasWidth = u16(data, 104);
        canvasHeight = u16(data, 106);
        // У обычного FLC (не юнита) полей игры нет: одна анимация из всех кадров.
        boolean unit = u16(data, 0x60) != 0;
        directions = unit ? u16(data, 0x60) : 1;
        framesPerDirection = unit ? u16(data, 0x62) : totalFrames;
        frames = new byte[directions * framesPerDirection][width * height];

        int offset = i32(data, 80);
        for (int direction = 0; direction < directions; direction++) {
            for (int frame = 0; frame < framesPerDirection; frame++) {
                int index = direction * framesPerDirection + frame;
                int length = i32(data, offset);
                int chunks = u16(data, offset + 6);
                int chunk = offset + 16;
                for (int i = 0; i < chunks; i++) {
                    switch (u16(data, chunk + 4)) {
                        case CHUNK_PALETTE -> readPalette(data, chunk);
                        case CHUNK_RLE -> readFull(data, chunk + 6, frames[index]);
                        case CHUNK_DELTA -> {
                            // Разница с предыдущим кадром; первый кадр направления всегда полный.
                            if (frame > 0) {
                                System.arraycopy(frames[index - 1], 0, frames[index], 0, width * height);
                                readDelta(data, chunk + 6, frames[index]);
                            }
                        }
                        default -> {
                        }
                    }
                    chunk += i32(data, chunk);
                }
                offset += length;
            }
            // После кадров направления — «кольцевой» кадр, возвращающий к первому: он не нужен.
            if (offset + 4 <= data.length) {
                offset += i32(data, offset);
            }
        }
    }

    public static Civ3Flic read(Path file) {
        try {
            return new Civ3Flic(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Cannot decode " + file + ": " + e.getMessage(), e);
        }
    }

    public static Civ3Flic decode(byte[] data) {
        return new Civ3Flic(data);
    }

    private void readPalette(byte[] data, int chunk) {
        if (u16(data, chunk + 6) != 1 || data[chunk + 8] != 0 || data[chunk + 9] != 0) {
            throw new IllegalArgumentException("Unsupported palette chunk");
        }
        for (int i = 0; i < 256; i++) {
            int at = chunk + 10 + i * 3;
            paletteRgb[i] = (data[at] & 0xFF) << 16 | (data[at + 1] & 0xFF) << 8 | (data[at + 2] & 0xFF);
        }
    }

    /** Полный кадр: строки, сжатые повторами. */
    private void readFull(byte[] data, int head, byte[] out) {
        for (int y = 0; y < height; y++) {
            head++; // число пакетов строки, давно не используется
            for (int x = 0; x < width; ) {
                int count = data[head++];
                if (count == 0) {
                    throw new IllegalArgumentException("Empty packet in a full frame");
                }
                if (count > 0) {
                    for (int i = 0; i < count; i++) {
                        out[y * width + x++] = data[head];
                    }
                    head++;
                } else {
                    for (int i = 0; i < -count; i++) {
                        out[y * width + x++] = data[head++];
                    }
                }
            }
        }
    }

    /** Кадр-разница: по строкам — сколько пропустить и какие пары точек заменить. */
    private void readDelta(byte[] data, int head, byte[] out) {
        int lines = u16(data, head);
        head += 2;
        for (int line = 0, y = 0; line < lines; line++) {
            int packets = (short) u16(data, head);
            head += 2;
            // Слово с двумя старшими битами — пропуск строк, с одним старшим — последняя точка строки.
            while ((packets & 0xC000) != 0) {
                if ((packets & 0xC000) == 0xC000) {
                    y += -packets;
                } else {
                    out[width * (y + 1) - 1] = (byte) packets;
                }
                packets = (short) u16(data, head);
                head += 2;
            }
            for (int packet = 0, x = 0; packet < packets; packet++) {
                x += data[head++] & 0xFF;
                int count = data[head++];
                if (count > 0) {
                    for (int i = 0; i < count; i++) {
                        out[width * y + x++] = data[head++];
                        out[width * y + x++] = data[head++];
                    }
                } else {
                    for (int i = 0; i < -count; i++) {
                        out[width * y + x++] = data[head];
                        out[width * y + x++] = data[head + 1];
                    }
                    head += 2;
                }
            }
            y++;
        }
    }

    private static int u16(byte[] data, int at) {
        return (data[at] & 0xFF) | (data[at + 1] & 0xFF) << 8;
    }

    private static int i32(byte[] data, int at) {
        return u16(data, at) | u16(data, at + 2) << 16;
    }

    /** Ширина кадра. */
    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /** Сколько направлений взгляда в файле: у юнитов восемь, см. константы класса. */
    public int directions() {
        return directions;
    }

    public int framesPerDirection() {
        return framesPerDirection;
    }

    /** Сколько миллисекунд показывается один кадр. */
    public int frameMillis() {
        return frameMillis;
    }

    /** Левый край кадра на холсте {@link #canvasWidth} × {@link #canvasHeight}. */
    public int offsetLeft() {
        return offsetLeft;
    }

    /** Верхний край кадра на холсте. */
    public int offsetTop() {
        return offsetTop;
    }

    /** Ширина холста, середина которого совпадает с серединой клетки; у юнитов 240. */
    public int canvasWidth() {
        return canvasWidth;
    }

    public int canvasHeight() {
        return canvasHeight;
    }

    /** Номер цвета точки кадра. */
    public int indexAt(int direction, int frame, int x, int y) {
        return frames[direction * framesPerDirection + frame][y * width + x] & 0xFF;
    }

    private static boolean tinted(int index) {
        return Civ3Palette.playerColored(index);
    }

    /**
     * Лист всех кадров без одежды цвета цивилизации: ряд — направление, столбец — кадр.
     * Тень — чёрная полупрозрачная, дымка — белая полупрозрачная.
     */
    public RgbaImage baseSheet() {
        return sheet(null);
    }

    /**
     * Лист одежды цвета цивилизации в оттенках серого, той же раскладки, что {@link #baseSheet}.
     *
     * @param whitePaletteRgb палитра «белой» цивилизации ({@code Art/Units/Palettes/ntp00.pcx}), 256 цветов
     */
    public RgbaImage tintSheet(int[] whitePaletteRgb) {
        return sheet(whitePaletteRgb);
    }

    /**
     * Лист всех кадров ролика, который не юнит (дым беспорядков, фейерверк): цветов цивилизации в нём
     * нет, все номера палитры — обычные цвета; тень — как в {@link #baseSheet}. У дымки в ролике своего
     * цвета нет, только плотность: цвет задаёт вызывающий.
     *
     * @param hazeRgb цвет дымки: тёмный для дыма, светлый для вспышек
     */
    public RgbaImage plainSheet(int hazeRgb) {
        return sheet(null, false, hazeRgb & 0xFFFFFF);
    }

    private RgbaImage sheet(int[] tintPalette) {
        return sheet(tintPalette, true, 0xFFFFFF);
    }

    private RgbaImage sheet(int[] tintPalette, boolean playerColors, int hazeRgb) {
        int sheetWidth = width * framesPerDirection;
        int[] argb = new int[sheetWidth * height * directions];
        for (int direction = 0; direction < directions; direction++) {
            for (int frame = 0; frame < framesPerDirection; frame++) {
                byte[] source = frames[direction * framesPerDirection + frame];
                for (int y = 0; y < height; y++) {
                    int row = (direction * height + y) * sheetWidth + frame * width;
                    for (int x = 0; x < width; x++) {
                        int index = source[y * width + x] & 0xFF;
                        int color;
                        if (tintPalette != null) {
                            color = tinted(index) ? 0xFF000000 | tintPalette[index] : 0;
                        } else if (playerColors && tinted(index)) {
                            color = 0;
                        } else if (index >= SHADOW_START) {
                            color = (255 - index) * 16 << 24;
                        } else if (index >= HAZE_START) {
                            color = (index - HAZE_START) * 255 / (SHADOW_START - 1 - HAZE_START) << 24 | hazeRgb;
                        } else {
                            color = 0xFF000000 | paletteRgb[index];
                        }
                        argb[row + x] = color;
                    }
                }
            }
        }
        return new RgbaImage(sheetWidth, height * directions, argb);
    }
}
