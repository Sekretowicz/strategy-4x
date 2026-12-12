package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Контекстное меню клетки, как в оригинале: плашка у курсора, строка под курсором залита, группы строк разделены чертой.
 * Что строка значит, знает тот, кто меню собрал: у строки есть действие и число к нему ({@link #add}). Раскладку и ввод ведёт
 * общий слой; рисует {@link Render}.
 *
 * <p>Ввод ({@link #update}): щелчок по строке выбирает её ({@link UiAction.MenuPicked}), любой другой щелчок левой кнопкой,
 * правая кнопка и Esc закрывают меню.
 */
public final class ContextMenuScreen {

    public static final int NONE = -1;

    /** Строки сверху вниз; {@code null} — черта между группами. */
    private final List<String> labels = new ArrayList<>();
    private final List<Integer> actions = new ArrayList<>();
    private final List<Integer> values = new ArrayList<>();
    private final Menu menu = new Menu();
    private boolean open;
    private int left;
    private int top;
    private int width;
    private int hovered = NONE;

    /** Начинает новое меню: прежние строки забыты, меню закрыто, пока не вызван {@link #open}. */
    public void clear() {
        labels.clear();
        actions.clear();
        values.clear();
        open = false;
        hovered = NONE;
    }

    public void add(String label, int action, int value) {
        labels.add(label);
        actions.add(action);
        values.add(value);
    }

    /** Черта между группами строк; подряд и в начале меню не ставится. */
    public void separator() {
        if (!labels.isEmpty() && labels.get(labels.size() - 1) != null) {
            add(null, NONE, 0);
        }
    }

    private int height() {
        int height = 2 * Menu.PAD_Y;
        for (String label : labels) {
            height += Menu.rowHeight(label);
        }
        return height;
    }

    /**
     * Показывает собранное меню левым верхним углом у точки экрана, не давая ему уйти за край окна. Ширину задаёт самая
     * длинная строка, измеренная рендером. Пустое меню не открывается.
     */
    public void open(int x, int yDown, int screenWidth, int screenHeight, Render metrics) {
        while (!labels.isEmpty() && labels.get(labels.size() - 1) == null) {
            labels.remove(labels.size() - 1);
            actions.remove(actions.size() - 1);
            values.remove(values.size() - 1);
        }
        if (labels.isEmpty()) {
            return;
        }
        width = 0;
        for (String label : labels) {
            if (label != null) {
                width = Math.max(width, (int) metrics.textWidth(TextRole.BODY, label));
            }
        }
        width += 2 * Menu.PAD_X;
        left = Math.max(0, Math.min(x, screenWidth - width));
        top = Math.max(0, Math.min(yDown, screenHeight - height()));
        menu.setRows(labels);
        menu.setBounds(new Rect(left, top, width, height()));
        hovered = NONE;
        open = true;
    }

    public boolean isOpen() {
        return open;
    }

    /** Левый верхний угол последнего открытого меню, точки экрана (Y вниз): там встаёт окно, открытое из него. */
    public int left() {
        return left;
    }

    public int top() {
        return top;
    }

    public void close() {
        open = false;
    }

    /** Строка под точкой экрана ({@code yDown} — от верхнего края) или {@link #NONE}. */
    public int itemAt(int x, int yDown) {
        if (!open || x < left || x >= left + width) {
            return NONE;
        }
        int y = top + Menu.PAD_Y;
        for (int i = 0; i < labels.size(); i++) {
            int rowHeight = Menu.rowHeight(labels.get(i));
            if (yDown >= y && yDown < y + rowHeight) {
                return labels.get(i) == null ? NONE : i;
            }
            y += rowHeight;
        }
        return NONE;
    }

    public int action(int item) {
        return actions.get(item);
    }

    public int value(int item) {
        return values.get(item);
    }

    /** Строка под курсором по последнему кадру ввода. */
    public int hovered() {
        return hovered;
    }

    /**
     * Разбирает ввод кадра при открытом меню.
     *
     * @param forcedHover строка, которую считать под курсором вместо настоящей (проверка по кадру без мыши), или
     *                    {@link #NONE}
     * @return что просит меню у оболочки: выбор строки (со звуком) или закрытие
     */
    public List<UiAction> update(FrameInput input, int forcedHover) {
        List<UiAction> actionsOut = new ArrayList<>();
        if (!open) {
            return actionsOut;
        }
        hovered = forcedHover != NONE ? forcedHover : itemAt(input.mouseX(), input.mouseY());
        menu.setHoveredRow(hovered);
        if (input.escape() || input.rightJustDown()) {
            close();
            actionsOut.add(new UiAction.Closed(true));
            return actionsOut;
        }
        if (!input.leftJustDown()) {
            return actionsOut;
        }
        int item = hovered;
        close();
        if (item == NONE) {
            actionsOut.add(new UiAction.Closed(false));
            return actionsOut;
        }
        actionsOut.add(new UiAction.PlaySound(UiSound.CLICK));
        actionsOut.add(new UiAction.MenuPicked(action(item), value(item), left, top));
        return actionsOut;
    }

    /** Рисует меню рендером; закрытое не рисуется. */
    public void paint(Render render) {
        if (open) {
            menu.setHoveredRow(hovered);
            menu.paintTree(render);
        }
    }
}
