package dev.game4x.gui;

/** Точки юнитов на мини-карте и перекрестье на клетке юнита под курсором; координаты — доли ширины и высоты карты. */
public final class MapOverlay extends Widget {
    private final float[] xs;
    private final float[] ys;
    private final int[] owners;
    private final float crossX;
    private final float crossY;

    /** @param crossX доля ширины или -1, если перекрестья нет */
    public MapOverlay(float[] xs, float[] ys, int[] owners, float crossX, float crossY) {
        this.xs = xs;
        this.ys = ys;
        this.owners = owners;
        this.crossX = crossX;
        this.crossY = crossY;
    }

    public int count() {
        return xs.length;
    }

    public float x(int i) {
        return xs[i];
    }

    public float y(int i) {
        return ys[i];
    }

    public int owner(int i) {
        return owners[i];
    }

    public float crossX() {
        return crossX;
    }

    public float crossY() {
        return crossY;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
