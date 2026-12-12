package dev.game4x.gui;

/** Подпись: одна строка текста в прямоугольнике. */
public final class Label extends Widget {
    private final TextRole role;
    private final TextAlign align;
    private String text;

    public Label(TextRole role, TextAlign align, String text) {
        this.role = role;
        this.align = align;
        this.text = text;
    }

    public TextRole role() {
        return role;
    }

    public TextAlign align() {
        return align;
    }

    public String text() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
