package dev.game4x.gui;

/**
 * Что экран просит у оболочки после кадра ввода. Ввод разбирает общий слой, поэтому рендеры его не видят:
 * оболочка исполняет действия сама.
 */
public sealed interface UiAction {

    /** Проиграть сигнал интерфейса. */
    record PlaySound(UiSound sound) implements UiAction {
    }

    /**
     * Экран закрылся по этому кадру ввода. Нажатие, закрывшее экран, ни карте, ни меню не достаётся
     * ({@code consumedRightClick}: правый щелчок оболочка должна забыть).
     */
    record Closed(boolean consumedRightClick) implements UiAction {
    }
}
