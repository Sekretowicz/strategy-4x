package dev.game4x.gui;

/** Значок раздела списка в переговорах: мелкий у свёрнутого, крупный у раскрытого. */
public final class Icon extends Widget {
    private final int section;
    private final boolean large;

    public Icon(int section, boolean large) {
        this.section = section;
        this.large = large;
    }

    /** Номер раздела (порядок значков в листе оригинала). */
    public int section() {
        return section;
    }

    public boolean large() {
        return large;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
