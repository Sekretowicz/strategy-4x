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
