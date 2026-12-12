package dev.game4x.gui;

/**
 * Превью одной клетки карты в окне: рендер рисует её своим слоем карты так, чтобы середина клетки легла на
 * {@link #centerX()}, {@link #centerY()}, а рисунок не вышел за прямоугольник виджета.
 */
public final class TilePreview extends Widget {
    private int tile = -1;
    private float centerX;
    private float centerY;

    /** Номер клетки (по сетке карты) или -1. */
    public int tile() {
        return tile;
    }

    /** Середина клетки на экране, точки GUI. */
    public float centerX() {
        return centerX;
    }

    public float centerY() {
        return centerY;
    }

    public void set(int tile, float centerX, float centerY) {
        this.tile = tile;
        this.centerX = centerX;
        this.centerY = centerY;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
