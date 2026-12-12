package dev.game4x.gui;

/** Флажок: закрытый (бледный), открытый, отмеченный; под курсором подсвечен (это состояние виджета). Подпись — отдельная {@link Label}. */
public final class Checkbox extends Widget {
    private final boolean open;
    private final boolean checked;

    public Checkbox(boolean open, boolean checked) {
        this.open = open;
        this.checked = checked;
    }

    public boolean open() {
        return open;
    }

    public boolean checked() {
        return checked;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
