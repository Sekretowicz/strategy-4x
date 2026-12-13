package dev.game4x.gui;

/** Горизонтальная полоса прокрутки со стрелками по краям: ползунок {@code start}..{@code start + length} от дорожки (доли 0..1). */
public final class ScrollBar extends Widget {
    private final float start;
    private final float length;
    private final int endWidth;

    public ScrollBar(float start, float length, int endWidth) {
        this.start = start;
        this.length = length;
        this.endWidth = endWidth;
    }

    public float start() {
        return start;
    }

    public float length() {
        return length;
    }

    /** Ширина стрелки с каждого края в точках экрана. */
    public int endWidth() {
        return endWidth;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
