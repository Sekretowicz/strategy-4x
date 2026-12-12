package dev.game4x.gui;

/**
 * Рамка на мини-карте: какая часть мира сейчас видна камере. Границы — доли карты от 0 до 1 (левая, правая, верхняя, нижняя);
 * прямоугольник виджета — окно мини-карты.
 */
public final class MinimapFrame extends Widget {
    private float left;
    private float right;
    private float top;
    private float bottom;

    public void set(float left, float right, float top, float bottom) {
        this.left = left;
        this.right = right;
        this.top = top;
        this.bottom = bottom;
    }

    public float left() {
        return left;
    }

    public float right() {
        return right;
    }

    public float top() {
        return top;
    }

    public float bottom() {
        return bottom;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
