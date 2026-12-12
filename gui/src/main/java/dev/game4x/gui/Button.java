package dev.game4x.gui;

/** Кнопка: вид задаёт картинку, состояние (наведена, нажата) — у {@link Widget}. */
public final class Button extends Widget {
    private final ButtonKind kind;

    public Button(ButtonKind kind) {
        this.kind = kind;
    }

    public ButtonKind kind() {
        return kind;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
