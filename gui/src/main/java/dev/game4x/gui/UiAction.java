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

    /**
     * Выбрана строка меню: {@code action} и {@code value} — то, что при сборке меню положил в строку тот, кто его собрал;
     * {@code left}, {@code top} — левый верхний угол меню (там встаёт окно, открытое из него). Меню уже закрыто.
     */
    record MenuPicked(int action, int value, int left, int top) implements UiAction {
    }

    /** Нажата кнопка верхней панели ({@code button} — её номер): мышь нажата и отпущена на ней. */
    record ButtonPressed(int button) implements UiAction {
    }

    /** Выбрана строка выпадающего списка кнопки {@code button}; список уже закрыт. */
    record ListItemChosen(int button, int item) implements UiAction {
    }

    /** Нажата кнопка нижней панели: мышь нажата и отпущена на ней ({@code command} — номер из {@link Commands}). */
    record CommandPressed(int command) implements UiAction {
    }

    /**
     * Курсор над мини-картой при зажатой мыши: точка, на которую указывает курсор, в долях карты ({@code fx} слева направо,
     * {@code fy} сверху вниз, от 0 до 1). Камера идёт следом.
     */
    record MinimapPointed(float fx, float fy) implements UiAction {
    }
}
