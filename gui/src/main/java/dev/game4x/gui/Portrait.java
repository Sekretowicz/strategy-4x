package dev.game4x.gui;

/** Портрет правителя в рамке окна переговоров; без картинки рендер рисует цвет державы и её название. */
public final class Portrait extends Widget {
    private final int player;
    private final String name;
    private final float[] tint;

    public Portrait(int player, String name, float[] tint) {
        this.player = player;
        this.name = name;
        this.tint = tint;
    }

    /** Чей портрет (номер игрока). */
    public int player() {
        return player;
    }

    public String name() {
        return name;
    }

    /** Цвет державы (красный, зелёный, синий): заглушка портрета. */
    public float[] tint() {
        return tint;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
