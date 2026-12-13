package dev.game4x.gui;

/** Полоса выпадающего списка со стрелкой справа; {@link #open()} — список раскрыт, под курсором — {@link #hovered()}. */
public final class Combo extends Widget {
    private final boolean open;

    public Combo(boolean open) {
        this.open = open;
    }

    public boolean open() {
        return open;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
