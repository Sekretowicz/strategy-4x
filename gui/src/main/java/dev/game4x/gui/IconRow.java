package dev.game4x.gui;

/**
 * Ряд из {@code count} значков листа города в области {@link #bounds()}: слева направо или прижатый к правому краю; когда не
 * помещаются, идут внахлёст. Высота значка — высота области, {@code step} — шаг, когда места хватает.
 */
public final class IconRow extends Widget {
    private final CityIcon icon;
    private final int count;
    private final boolean fromRight;
    private final float step;

    public IconRow(CityIcon icon, int count, boolean fromRight, float step) {
        this.icon = icon;
        this.count = count;
        this.fromRight = fromRight;
        this.step = step;
    }

    public CityIcon icon() {
        return icon;
    }

    public int count() {
        return count;
    }

    public boolean fromRight() {
        return fromRight;
    }

    /** Шаг между значками в точках экрана при достатке места. */
    public float step() {
        return step;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
