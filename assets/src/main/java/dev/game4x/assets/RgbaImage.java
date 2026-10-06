package dev.game4x.assets;

/**
 * Простое изображение в формате ARGB, не зависящее ни от AWT, ни от LibGDX.
 * Рендер сам конвертирует его в свою текстуру.
 */
public record RgbaImage(int width, int height, int[] argb) {

    public RgbaImage {
        if (argb.length != width * height) {
            throw new IllegalArgumentException("Pixel buffer size mismatch");
        }
    }
}
