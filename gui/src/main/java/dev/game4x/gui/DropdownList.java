package dev.game4x.gui;

import java.util.List;

/**
 * Выпадающий список под кнопкой верхней панели. Строки идут столбцами сверху вниз, чтобы сотня типов юнитов поместилась без
 * прокрутки; у строки может быть цветная метка. Раскладка — у {@link HudScreen}, вид — у рендера.
 */
public final class DropdownList extends Widget {
    public static final int ITEM_H = 22;
    public static final int ITEM_W = 168;

    private List<String> items = List.of();
    private float[][] swatches;
    private int rows = 1;
    private int current = -1;
    private int hoveredItem = -1;

    public List<String> items() {
        return items;
    }

    /** Цвет-метка перед каждой строкой (красный, зелёный, синий) или {@code null}, если меток нет. */
    public float[][] swatches() {
        return swatches;
    }

    public int rows() {
        return rows;
    }

    /** Строка, выбранная сейчас: она выделена. */
    public int current() {
        return current;
    }

    public int hoveredItem() {
        return hoveredItem;
    }

    public void set(List<String> items, float[][] swatches, int rows, int current) {
        this.items = List.copyOf(items);
        this.swatches = swatches;
        this.rows = rows;
        this.current = current;
    }

    public void setHoveredItem(int item) {
        this.hoveredItem = item;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
