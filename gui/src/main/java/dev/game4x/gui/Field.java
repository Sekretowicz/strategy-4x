package dev.game4x.gui;

/** Поле ввода всплывающего окна: рамка и текст; {@link #focused()} — в него идёт набор. */
public final class Field extends Widget {
    private final boolean focused;

    public Field(boolean focused) {
        this.focused = focused;
    }

    public boolean focused() {
        return focused;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
