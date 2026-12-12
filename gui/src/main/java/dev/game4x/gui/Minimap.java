package dev.game4x.gui;

/**
 * Окно мини-карты внутри левой рамки. Картинку (точка на клетку, цвета рельефа и владельца) рендер берёт у оболочки, у общего слоя
 * её нет; здесь только место.
 */
public final class Minimap extends Widget {
    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
