package dev.game4x.gui;

/** Подпись: одна строка текста в прямоугольнике. */
public final class Label extends Widget {
    private final TextRole role;
    private final TextAlign align;
    private String text;
    private boolean wrap;
    private boolean dimmed;
    private boolean highlighted;
    private Tone tone = Tone.NORMAL;
    private int player = -1;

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

    /** Переносится ли текст по словам в ширине подписи. */
    public boolean wrap() {
        return wrap;
    }

    public void setWrap(boolean wrap) {
        this.wrap = wrap;
    }

    /** Блёклая строка: недоступна или уже на столе. */
    public boolean dimmed() {
        return dimmed;
    }

    public void setDimmed(boolean dimmed) {
        this.dimmed = dimmed;
    }

    /** Включённая ссылка или выбранная строка. */
    public boolean highlighted() {
        return highlighted;
    }

    public void setHighlighted(boolean highlighted) {
        this.highlighted = highlighted;
    }

    /** Цвет чернил на экране советника. */
    public Tone tone() {
        return tone;
    }

    /** Чей цвет у чернил {@link Tone#PLAYER}. */
    public int player() {
        return player;
    }

    public void setPlayer(int player) {
        this.player = player;
    }

    public void setTone(Tone tone) {
        this.tone = tone;
    }

    public void setText(String text) {
        this.text = text;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
