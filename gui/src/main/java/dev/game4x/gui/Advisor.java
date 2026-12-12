package dev.game4x.gui;

/**
 * Советник справа вверху окна переговоров: голова по эпохе игрока и окошко с его замечанием. Окошко и голова — отдельные
 * прямоугольники в раскладке Civ3; текст замечания — {@link #text()}.
 */
public final class Advisor extends Widget {
    private final int era;
    private final Rect speech;
    private final String text;

    /** @param speech окошко с репликой; прямоугольник самого виджета — голова */
    public Advisor(int era, Rect speech, String text) {
        this.era = era;
        this.speech = speech;
        this.text = text;
    }

    /** Эпоха игрока от 0 до 3: по ней выбирается голова. */
    public int era() {
        return era;
    }

    public Rect speech() {
        return speech;
    }

    public String text() {
        return text;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
