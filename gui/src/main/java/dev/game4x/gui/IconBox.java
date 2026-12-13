package dev.game4x.gui;

/**
 * Ящик из {@code count} мест, растянутый на всю область: рядов десять, столбцов сколько нужно; первые {@code stock} мест
 * заняты значком {@link #full()}, остальные — бледным {@link #empty()}.
 */
public final class IconBox extends Widget {
    private final CityIcon full;
    private final CityIcon empty;
    private final int stock;
    private final int count;

    public IconBox(CityIcon full, CityIcon empty, int stock, int count) {
        this.full = full;
        this.empty = empty;
        this.stock = stock;
        this.count = count;
    }

    public CityIcon full() {
        return full;
    }

    public CityIcon empty() {
        return empty;
    }

    public int stock() {
        return stock;
    }

    public int count() {
        return count;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
