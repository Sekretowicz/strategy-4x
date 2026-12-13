package dev.game4x.gui;

/** Белая табличка с подписью места под курсором (экран советника). */
public final class Tooltip extends Widget {
    private final String text;

    public Tooltip(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
