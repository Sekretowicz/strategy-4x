package dev.game4x.gui;

/** Переключатель всплывающего окна: кружок пункта выбора ({@code radio}) или флажок; {@link #on()} — выбран. */
public final class Toggle extends Widget {
    private final boolean radio;
    private final boolean on;

    public Toggle(boolean radio, boolean on) {
        this.radio = radio;
        this.on = on;
    }

    public boolean radio() {
        return radio;
    }

    public boolean on() {
        return on;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
