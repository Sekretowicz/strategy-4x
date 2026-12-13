package dev.game4x.gui;

import java.util.List;

/** Страница экрана советника: собирает свои виджеты и разбирает щелчки; данные получает от контроллера. */
public abstract class AdvisorPage {
    /** Какой вариант фона листа (у научного — эпоха). */
    public int backgroundVariant() {
        return 0;
    }

    /** Добавляет в окно виджеты страницы; {@code x}, {@code y} — курсор в точках фона. */
    public abstract void build(Window window, AdvisorScreen.Frame frame, float x, float y);

    /** Разбирает ввод кадра; щелчок — {@code input.leftJustDown()}, курсор — в точках фона. */
    public abstract void update(FrameInput input, AdvisorScreen.Frame frame, float x, float y, List<UiAction> actions);

    /** Колесо мыши; {@code x} — курсор по горизонтали в точках фона. */
    public void scroll(int amount, float x) {
    }

    // ---- Помощники для страниц

    protected static Label text(Window window, AdvisorScreen.Frame frame, TextRole role, TextAlign align, String text,
                                float x, float y, float width, Tone tone) {
        Label label = new Label(role, align, text);
        label.setBounds(frame.r(x, y, width, 18));
        label.setTone(tone);
        return window.add(label);
    }

    protected static Label small(Window window, AdvisorScreen.Frame frame, String text, float x, float y, float width,
                                 TextAlign align, Tone tone) {
        return text(window, frame, TextRole.ADVISOR, align, text, x, y, width, tone);
    }
}
