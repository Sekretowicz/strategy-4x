package dev.game4x.rendercommon;

/** Где искать шрифт с кириллицей и общими знаками: файлы, которые могут быть на машине игрока. */
public final class Fonts {
    private Fonts() {
    }

    public static final String[] FILES = {
            "C:/Windows/Fonts/segoeui.ttf",
            "C:/Windows/Fonts/arial.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/System/Library/Fonts/Supplemental/Arial.ttf",
    };
}
