package dev.game4x.gui;

/** Отрезок в точках экрана: линия соглашения между правителями или образец линии в панели; цвет — по закладке и строке. */
public final class Segment extends Widget {
    private final float x1;
    private final float y1;
    private final float x2;
    private final float y2;
    private final boolean dashed;
    private final int tab;
    private final int row;

    public Segment(float x1, float y1, float x2, float y2, boolean dashed, int tab, int row) {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.dashed = dashed;
        this.tab = tab;
        this.row = row;
    }

    public float x1() {
        return x1;
    }

    public float y1() {
        return y1;
    }

    public float x2() {
        return x2;
    }

    public float y2() {
        return y2;
    }

    public boolean dashed() {
        return dashed;
    }

    public int tab() {
        return tab;
    }

    public int row() {
        return row;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
