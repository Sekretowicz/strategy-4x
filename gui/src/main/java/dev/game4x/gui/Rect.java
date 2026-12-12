package dev.game4x.gui;

/**
 * Прямоугольник в точках экрана GUI: начало — левый верхний угол, Y растёт вниз (как у мыши). Точки — «виртуальный» экран
 * интерфейса; во сколько физических пикселей они превращаются, решает оболочка и рендер.
 */
public record Rect(float x, float y, float width, float height) {

    public static final Rect EMPTY = new Rect(0, 0, 0, 0);

    public float right() {
        return x + width;
    }

    public float bottom() {
        return y + height;
    }

    public boolean contains(float px, float py) {
        return px >= x && px < x + width && py >= y && py < y + height;
    }

    public Rect translated(float dx, float dy) {
        return new Rect(x + dx, y + dy, width, height);
    }
}
