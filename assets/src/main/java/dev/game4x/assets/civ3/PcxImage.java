package dev.game4x.assets.civ3;

/**
 * Раскодированный PCX Civ3: индексы палитры, а не цвета. Смысл индексов (прозрачность, тени,
 * цвет цивилизации) зависит от того, что это за картинка, поэтому в цвета переводит {@link Civ3Palette}.
 *
 * @param indices    по байту на пиксель, построчно сверху вниз
 * @param paletteRgb 256 цветов в виде 0xRRGGBB
 */
public record PcxImage(int width, int height, byte[] indices, int[] paletteRgb) {

    public PcxImage {
        if (indices.length != width * height) {
            throw new IllegalArgumentException("Pixel buffer size mismatch");
        }
        if (paletteRgb.length != 256) {
            throw new IllegalArgumentException("Palette must have 256 colors");
        }
    }

    public int indexAt(int x, int y) {
        return indices[y * width + x] & 0xFF;
    }
}
