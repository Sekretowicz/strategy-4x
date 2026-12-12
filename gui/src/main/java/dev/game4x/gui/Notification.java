package dev.game4x.gui;

/**
 * Уведомление над клеткой, как в оригинале: тёмная полупрозрачная плашка с белой строкой мелким шрифтом. Прямоугольник —
 * сама плашка; текст рендер ставит внутри неё ({@link #PAD_X}, {@link #PAD_Y}).
 */
public final class Notification extends Widget {
    public static final float PAD_X = 3;
    public static final float PAD_Y = 2;
    /** Лишние точки над строкой в высоте плашки и между низом плашки и низом строки. */
    public static final float EXTRA_HEIGHT = 3;
    public static final float TEXT_LIFT = 2;

    private final String text;
    private final float alpha;

    public Notification(String text, float alpha) {
        this.text = text;
        this.alpha = alpha;
    }

    public String text() {
        return text;
    }

    /** Прозрачность: 1 — полная, к концу жизни гаснет до 0. */
    public float alpha() {
        return alpha;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
