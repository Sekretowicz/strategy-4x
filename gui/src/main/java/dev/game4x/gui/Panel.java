package dev.game4x.gui;

/** Рамка нижней панели: только фон; содержимое — отдельные виджеты поверх. */
public final class Panel extends Widget {
    private final PanelKind kind;

    public Panel(PanelKind kind) {
        this.kind = kind;
    }

    public PanelKind kind() {
        return kind;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
