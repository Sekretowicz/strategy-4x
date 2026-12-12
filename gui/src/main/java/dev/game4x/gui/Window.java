package dev.game4x.gui;

/** Окно: фон и рамка. Содержимое — дети. */
public final class Window extends Widget {
    private final WindowKind kind;

    public Window(WindowKind kind) {
        this.kind = kind;
    }

    public WindowKind kind() {
        return kind;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
