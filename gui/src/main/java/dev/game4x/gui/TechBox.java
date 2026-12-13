package dev.game4x.gui;

/** Рамка технологии из листа {@code techboxes}: эпоха, размер (малая, средняя, высокая, широкая) и состояние. */
public final class TechBox extends Widget {
    private final int era;
    private final int size;
    private final int state;

    /** @param state 0 известна, 1 изучается или в очереди, 2 можно изучать, 3 пока закрыта */
    public TechBox(int era, int size, int state) {
        this.era = era;
        this.size = size;
        this.state = state;
    }

    public int era() {
        return era;
    }

    public int size() {
        return size;
    }

    public int state() {
        return state;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
