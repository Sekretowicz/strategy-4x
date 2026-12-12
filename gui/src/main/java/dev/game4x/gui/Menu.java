package dev.game4x.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Список строк у курсора (контекстное меню): светлая плашка, строка под курсором залита, группы строк разделены чертой.
 * Размеры строк задаёт раскладка общего слоя ({@link #ROW}, {@link #GAP}, поля), вид — рендер.
 */
public final class Menu extends Widget {
    public static final int ROW = 17;
    public static final int GAP = 9;
    public static final int PAD_X = 10;
    public static final int PAD_Y = 4;

    private List<String> rows = new ArrayList<>();
    private int hoveredRow = -1;

    /** Строки сверху вниз; {@code null} — черта между группами. */
    public List<String> rows() {
        return Collections.unmodifiableList(rows);
    }

    public void setRows(List<String> rows) {
        this.rows = new ArrayList<>(rows);
    }

    /** Строка под курсором или -1. */
    public int hoveredRow() {
        return hoveredRow;
    }

    public void setHoveredRow(int row) {
        this.hoveredRow = row;
    }

    /** Высота строки или черты. */
    public static int rowHeight(String label) {
        return label == null ? GAP : ROW;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
