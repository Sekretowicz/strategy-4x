package dev.game4x.assets.civ3;

import dev.game4x.assets.RgbaImage;

/**
 * Правила палитры Civ3: какие индексы что означают.
 * Тени (224–238) и цвет цивилизации (с 239) пока не обрабатываются — рельефу они не нужны.
 */
public final class Civ3Palette {

    /** Индексы 254 и 255 прозрачны почти во всех картинках игры. */
    private static final int FIRST_TRANSPARENT_INDEX = 254;

    private Civ3Palette() {
    }

    /**
     * Нарисован ли номер палитры цветом цивилизации: в картинках юнитов (ролики, значки
     * {@code units_32.pcx}) это номера 0..15 и чётные до 63.
     */
    public static boolean playerColored(int index) {
        return index < 16 || index < 64 && index % 2 == 0;
    }

    /** Картинка юнитов без точек цвета цивилизации: они прозрачны, как и индексы 254 и 255. */
    public static RgbaImage withoutPlayerColor(PcxImage pcx) {
        int[] argb = toRgba(pcx).argb().clone();
        byte[] indices = pcx.indices();
        for (int i = 0; i < argb.length; i++) {
            if (playerColored(indices[i] & 0xFF)) {
                argb[i] = 0;
            }
        }
        return new RgbaImage(pcx.width(), pcx.height(), argb);
    }

    /**
     * Только точки цвета цивилизации, в оттенках серого: этот слой рисуют поверх
     * {@link #withoutPlayerColor}, умножая на цвет игрока.
     *
     * @param whitePaletteRgb палитра «белой» цивилизации ({@code Art/Units/Palettes/ntp00.pcx}), 256 цветов
     */
    public static RgbaImage playerColorLayer(PcxImage pcx, int[] whitePaletteRgb) {
        int[] argb = new int[pcx.width() * pcx.height()];
        byte[] indices = pcx.indices();
        for (int i = 0; i < argb.length; i++) {
            int index = indices[i] & 0xFF;
            argb[i] = playerColored(index) ? 0xFF000000 | whitePaletteRgb[index] : 0;
        }
        return new RgbaImage(pcx.width(), pcx.height(), argb);
    }

    /** Вся картинка в ARGB; индексы 254 и 255 становятся прозрачными. */
    public static RgbaImage toRgba(PcxImage pcx) {
        int[] argb = new int[pcx.width() * pcx.height()];
        byte[] indices = pcx.indices();
        int[] palette = pcx.paletteRgb();
        for (int i = 0; i < argb.length; i++) {
            int index = indices[i] & 0xFF;
            argb[i] = index >= FIRST_TRANSPARENT_INDEX ? 0 : 0xFF000000 | palette[index];
        }
        return new RgbaImage(pcx.width(), pcx.height(), argb);
    }
}
