package dev.game4x.gui;

/** Ползунок всплывающего окна: дорожка и движок на доле {@link #fraction()}; {@link #dragged()} — движок тянут. */
public final class TrackSlider extends Widget {
    private final float fraction;
    private final boolean dragged;

    public TrackSlider(float fraction, boolean dragged) {
        this.fraction = Math.max(0, Math.min(1, fraction));
        this.dragged = dragged;
    }

    public float fraction() {
        return fraction;
    }

    public boolean dragged() {
        return dragged;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
