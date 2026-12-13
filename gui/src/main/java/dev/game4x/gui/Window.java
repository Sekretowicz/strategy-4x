package dev.game4x.gui;

/** Окно: фон и рамка. Содержимое — дети. */
public final class Window extends Widget {
    private final WindowKind kind;
    private int variant;

    public Window(WindowKind kind) {
        this.kind = kind;
    }

    /** Вариант фона: у экрана советника — какой советник (0..5), у научного — ещё эпоха в {@link #variant2()}. */
    public int variant() {
        return variant;
    }

    public int variant2() {
        return variant2;
    }

    public void setVariant(int variant, int variant2) {
        this.variant = variant;
        this.variant2 = variant2;
    }

    private int variant2;

    public WindowKind kind() {
        return kind;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
