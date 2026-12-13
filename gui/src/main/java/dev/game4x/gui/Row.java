package dev.game4x.gui;

/** Строка-полоса списка в экране шпионажа: выбранная, под курсором, пустая; у державы — значок и значки посольства и шпиона. */
public final class Row extends Widget {
    private final RowKind kind;
    private boolean selected;
    private boolean empty;
    private boolean emphasis;
    private int player = -1;
    private boolean embassy;
    private boolean spy;

    public Row(RowKind kind) {
        this.kind = kind;
    }

    public RowKind kind() {
        return kind;
    }

    public boolean selected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    /** Подсвечена отдельная часть строки (у карточки города — столбец производства). */
    public boolean emphasis() {
        return emphasis;
    }

    public void setEmphasis(boolean emphasis) {
        this.emphasis = emphasis;
    }

    /** Пустая полоса: города в списке закончились. */
    public boolean empty() {
        return empty;
    }

    public void setEmpty(boolean empty) {
        this.empty = empty;
    }

    /** Чьё значок рисовать (номер игрока) или -1. */
    public int player() {
        return player;
    }

    public boolean embassy() {
        return embassy;
    }

    public boolean spy() {
        return spy;
    }

    public void setCiv(int player, boolean embassy, boolean spy) {
        this.player = player;
        this.embassy = embassy;
        this.spy = spy;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
