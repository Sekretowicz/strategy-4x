package dev.game4x.gui;

/**
 * Ввод одного кадра в точках экрана GUI. Оболочка (LibGDX, окно) переводит свои события в эту запись, а общий слой
 * дальше не знает ни о мыши, ни о клавиатуре конкретной библиотеки.
 *
 * @param mouseX        курсор по X
 * @param mouseY        курсор по Y, сверху вниз
 * @param leftDown      левая кнопка зажата сейчас
 * @param leftJustDown  левая кнопка нажата на этом кадре
 * @param leftReleased  левая кнопка отпущена на этом кадре
 * @param rightJustDown правая кнопка нажата на этом кадре
 * @param escape        Esc нажата на этом кадре
 * @param enter         Enter нажата на этом кадре
 */
public record FrameInput(int mouseX, int mouseY, boolean leftDown, boolean leftJustDown, boolean leftReleased,
                         boolean rightJustDown, boolean escape, boolean enter) {

    /** Ввода нет: курсор в углу, ничего не нажато. */
    public static final FrameInput NONE = new FrameInput(0, 0, false, false, false, false, false, false);
}
