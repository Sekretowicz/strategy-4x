package dev.game4x.gui;

/** Ползунок со значком-ручкой на дорожке, фон которой нарисован в листе; {@link #sign()} — на что наведён «−» или «+». */
public final class Slider extends Widget {
    private final boolean science;
    private final int percent;
    private final int sign;

    public Slider(boolean science, int percent, int sign) {
        this.science = science;
        this.percent = percent;
        this.sign = sign;
    }

    /** Колба (наука) или лицо (развлечения). */
    public boolean science() {
        return science;
    }

    public int percent() {
        return percent;
    }

    /** -1 — курсор над «−», 1 — над «+», 0 — ни над чем. */
    public int sign() {
        return sign;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
