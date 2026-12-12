package dev.game4x.gui;

import java.util.List;

/** Плашка с несколькими строками внизу экрана: сведения о клетке под курсором, об открытом городе или выбранном юните. */
public final class InfoPanel extends Widget {
    public static final int LINE = 20;
    public static final int PAD = 10;

    /** Какими цветами рисуются строки. */
    public enum Style {
        /** Одна строка о клетке, весь текст одним цветом. */
        TILE,
        /** Сведения: первая строка белая, остальные приглушённые. */
        DETAILS
    }

    private final Style style;
    private List<String> lines = List.of();

    public InfoPanel(Style style) {
        this.style = style;
    }

    public Style style() {
        return style;
    }

    public List<String> lines() {
        return lines;
    }

    public void setLines(List<String> lines) {
        this.lines = List.copyOf(lines);
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
