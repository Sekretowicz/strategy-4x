package dev.game4x.gui;

/** Заливка шкалы на {@code fraction} её ширины (рамка уже нарисована в листе), слева направо. */
public final class ProgressBar extends Widget {
    private final float fraction;

    public ProgressBar(float fraction) {
        this.fraction = Math.max(0, Math.min(1, fraction));
    }

    public float fraction() {
        return fraction;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
