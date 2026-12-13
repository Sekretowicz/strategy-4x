package dev.game4x.rendercommon;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.game4x.gui.CityIcon;

import java.util.function.Function;

/**
 * Значки своей графики на экранах советников и города: какой запечённый эмодзи ({@code ProcEmoji}) стоит у значка листа города,
 * у закладки советника и у картинок без листа. Сами картинки даёт рендер через {@link #emoji}; нет картинки — рисуется буква.
 */
public final class PlainIcons {
    /** Эмодзи по {@link CityIcon}: колба, лицо, торговля, щит, еда, потери, коррупция, съедено, содержание, казна, нота, пустые. */
    private static final String[] CITY = {"1f52c", "2b50", "1fa99", "1f528", "1f33e", "1f4a5", "1f4a7", "1f34e", "1f9f1",
            "1f4b0", "1f3a8", "1f528", "1f33e", "2b50"};
    /** Закладки советников: внутренний, торговый, военный, внешний, культурный, научный. */
    private static final String[] ADVISOR = {"1f3db", "1f4b0", "2694", "1f451", "1f3a8", "1f52c"};
    public static final String TECH = "1f52c";
    public static final String BUILDING = "1f3db";
    public static final String RESOURCE = "1f48e";
    public static final String LUXURY = "1f48e";

    private Function<String, TextureRegion> emoji = code -> null;
    private Function<String, TextureRegion> unit = id -> null;

    public void setSources(Function<String, TextureRegion> emoji, Function<String, TextureRegion> unit) {
        this.emoji = emoji;
        this.unit = unit;
    }

    public TextureRegion emoji(String code) {
        return emoji.apply(code);
    }

    public TextureRegion unit(String id) {
        return unit.apply(id);
    }

    public TextureRegion city(CityIcon icon) {
        return emoji.apply(CITY[Math.max(0, Math.min(CITY.length - 1, icon.ordinal()))]);
    }

    /** Эмодзи значка листа города по номеру {@link CityIcon#ordinal()}; пустые щит и хлеб — те же, но бледнее. */
    public boolean faded(CityIcon icon) {
        return icon == CityIcon.EMPTY_SHIELD || icon == CityIcon.EMPTY_FOOD;
    }

    public TextureRegion advisor(int index) {
        return emoji.apply(ADVISOR[Math.max(0, Math.min(ADVISOR.length - 1, index))]);
    }
}
