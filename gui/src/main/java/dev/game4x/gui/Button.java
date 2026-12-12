package dev.game4x.gui;

/**
 * Кнопка: вид задаёт картинку, состояние — у {@link Widget}. Кнопка верхней панели ({@link ButtonKind#TOOLBAR}) несёт ещё
 * подпись, цвет, признак «включена» и мигание; у неё {@link #pressed()} — зажата ли мышь на этой кнопке, где бы ни был курсор
 * (утоплена она, только если курсор над ней: {@code hovered() && pressed()}).
 */
public final class Button extends Widget {
    private final ButtonKind kind;
    private String text = "";
    private float[] tint;
    private boolean highlighted;
    private boolean pulsing;
    private float pulse;
    private boolean labelShadow;
    private int command = Commands.NO_COMMAND;

    public Button(ButtonKind kind) {
        this.kind = kind;
    }

    public ButtonKind kind() {
        return kind;
    }

    public String text() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    /** Цвет кнопки (красный, зелёный, синий), если он свой, а не обычный; иначе {@code null}. */
    public float[] tint() {
        return tint;
    }

    /** Свой цвет кнопки; у такой кнопки текст с тенью, чтобы читаться на любом цвете. */
    public void setTint(float[] tint) {
        this.tint = tint;
        this.labelShadow = tint != null;
    }

    /** Включена ли кнопка (режим, который она задаёт, сейчас действует). */
    public boolean highlighted() {
        return highlighted;
    }

    public void setHighlighted(boolean highlighted) {
        this.highlighted = highlighted;
    }

    /** Мигает ли кнопка (зовёт сделать то, что она делает) и фаза мигания 0..1. */
    public boolean pulsing() {
        return pulsing;
    }

    public float pulse() {
        return pulse;
    }

    public void setPulse(boolean pulsing, float pulse) {
        this.pulsing = pulsing;
        this.pulse = pulse;
    }

    /** Команда ({@link Commands}) или номер кнопки меню, которую задаёт кнопка. */
    public int command() {
        return command;
    }

    public void setCommand(int command) {
        this.command = command;
    }

    public boolean labelShadow() {
        return labelShadow;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
