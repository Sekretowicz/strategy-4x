package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Верхняя панель и нижние плашки поверх карты: строка из шести кнопок справа вверху (режим, держава, исследование, конец хода),
 * выпадающий список под кнопкой, плашка со сведениями о клетке под курсором и плашка со сведениями об открытом городе или
 * выбранном юните. Раскладка, наведение, нажатие и выбор в списке — здесь; что кнопка делает, знает оболочка
 * ({@link UiAction.ButtonPressed}, {@link UiAction.ListItemChosen}); рисует {@link Render}.
 *
 * <p>Модель кадра ({@link Model}) оболочка отдаёт каждый кадр: подписи, цвет державы, ход, строки плашек.
 */
public final class HudScreen {

    public static final int NO_BUTTON = -1;
    public static final int BUTTON_PLAY = 0;
    public static final int BUTTON_CITY = 1;
    public static final int BUTTON_UNIT = 2;
    public static final int BUTTON_PLAYER = 3;
    public static final int BUTTON_RESEARCH = 4;
    public static final int BUTTON_END_TURN = 5;
    public static final int BUTTONS = 6;

    private static final int MARGIN = 12;
    private static final int BUTTON_W = 156;
    private static final int BUTTON_H = 28;
    private static final int GAP = 6;
    /** Под списком остаётся место для нижних панелей. */
    private static final int LIST_BOTTOM_MARGIN = 150;

    /**
     * Что показывает панель в этом кадре.
     *
     * @param labels       подписи шести кнопок
     * @param activeButton кнопка включённого режима ({@link #BUTTON_PLAY}…{@link #BUTTON_UNIT}) или {@link #NO_BUTTON}
     * @param playerTint   цвет активного игрока (красный, зелёный, синий): им закрашена его кнопка
     * @param turnReady    все юниты сходили: кнопка конца хода мигает
     * @param blink        фаза мигания 0..1
     * @param tileInfo     строка о клетке под курсором или {@code null}
     * @param details      строки об открытом городе или выбранном юните; пусто — плашки нет
     */
    public record Model(List<String> labels, int activeButton, float[] playerTint, boolean turnReady, float blink,
                        String tileInfo, List<String> details) {
    }

    private final Button[] buttons = new Button[BUTTONS];
    private final InfoPanel tilePanel = new InfoPanel(InfoPanel.Style.TILE);
    private final InfoPanel detailsPanel = new InfoPanel(InfoPanel.Style.DETAILS);
    private final DropdownList dropdown = new DropdownList();
    private Model model = new Model(List.of("", "", "", "", "", ""), NO_BUTTON, new float[] {0.5f, 0.5f, 0.5f}, false, 0,
            null, List.of());
    private int hoveredButton = NO_BUTTON;
    private int pressedButton = NO_BUTTON;
    private int listButton = NO_BUTTON;
    private int listItems;
    private int listCurrent;

    public HudScreen() {
        for (int i = 0; i < BUTTONS; i++) {
            buttons[i] = new Button(ButtonKind.TOOLBAR);
        }
    }

    public void setModel(Model model) {
        this.model = model;
    }

    /**
     * Открывает выпадающий список под кнопкой.
     *
     * @param swatches цвет-метка перед каждой строкой или {@code null}, если метки не нужны
     * @param current  строка, выбранная сейчас: она выделена
     */
    public void openList(int button, List<String> items, float[][] swatches, int current, int screenHeight) {
        listButton = button;
        listItems = items.size();
        listCurrent = current;
        dropdown.set(items, swatches, listRows(screenHeight), current);
        dropdown.setHoveredItem(-1);
    }

    public void closeList() {
        listButton = NO_BUTTON;
        dropdown.setHoveredItem(-1);
    }

    /** Кнопка, чей список сейчас открыт, или {@link #NO_BUTTON}. */
    public int listButton() {
        return listButton;
    }

    public int hoveredButton() {
        return hoveredButton;
    }

    public int pressedButton() {
        return pressedButton;
    }

    /** Принудительное состояние кнопок для проверки по кадру без мыши. */
    public void forceState(int hovered, int pressed) {
        hoveredButton = hovered;
        pressedButton = pressed;
    }

    private static int buttonLeft(int button, int screenWidth) {
        return screenWidth - MARGIN - (BUTTONS - button) * BUTTON_W - (BUTTONS - 1 - button) * GAP;
    }

    private int listRows(int screenHeight) {
        int fit = Math.max(1, (screenHeight - MARGIN - BUTTON_H - GAP - LIST_BOTTOM_MARGIN) / DropdownList.ITEM_H);
        return Math.min(fit, Math.max(1, listItems));
    }

    private int listColumns(int screenHeight) {
        int rows = listRows(screenHeight);
        return (listItems + rows - 1) / rows;
    }

    /** Левый край списка: правым краем он равняется на свою кнопку, но за левый край окна не уходит. */
    private int listLeft(int screenWidth, int screenHeight) {
        int width = listColumns(screenHeight) * DropdownList.ITEM_W;
        return Math.max(MARGIN, buttonLeft(listButton, screenWidth) + BUTTON_W - width);
    }

    /** Строка открытого списка под точкой экрана ({@code yDown} — от верхнего края) или -1. */
    public int listItemAt(int x, int yDown, int screenWidth, int screenHeight) {
        if (listButton == NO_BUTTON) {
            return -1;
        }
        int rows = listRows(screenHeight);
        int column = Math.floorDiv(x - listLeft(screenWidth, screenHeight), DropdownList.ITEM_W);
        int row = Math.floorDiv(yDown - (MARGIN + BUTTON_H + GAP), DropdownList.ITEM_H);
        int item = column * rows + row;
        return column >= 0 && row >= 0 && row < rows && item < listItems ? item : -1;
    }

    /** Кнопка под точкой экрана ({@code yDown} — от верхнего края) или {@link #NO_BUTTON}. */
    public int buttonAt(int x, int yDown, int screenWidth) {
        if (yDown < MARGIN || yDown >= MARGIN + BUTTON_H) {
            return NO_BUTTON;
        }
        for (int button = 0; button < BUTTONS; button++) {
            int left = buttonLeft(button, screenWidth);
            if (x >= left && x < left + BUTTON_W) {
                return button;
            }
        }
        return NO_BUTTON;
    }

    /**
     * Разбирает ввод кадра. Пока открыт список, щелчок либо выбирает строку, либо закрывает его (Esc тоже закрывает), а кнопки
     * не отвечают; иначе наведение и нажатие кнопок: кнопка нажата, когда мышь нажата и отпущена на ней.
     *
     * @param blocked курсор над другим окном (панелью генератора): кнопки его не видят
     */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight, boolean blocked) {
        List<UiAction> actions = new ArrayList<>();
        int button = blocked ? NO_BUTTON : buttonAt(input.mouseX(), input.mouseY(), screenWidth);
        if (listButton != NO_BUTTON) {
            int item = listItemAt(input.mouseX(), input.mouseY(), screenWidth, screenHeight);
            dropdown.setHoveredItem(item);
            hoveredButton = NO_BUTTON;
            if (input.leftJustDown() || input.escape()) {
                if (input.leftJustDown() && item >= 0) {
                    actions.add(new UiAction.ListItemChosen(listButton, item));
                }
                closeList();
                pressedButton = NO_BUTTON;
            }
            return actions;
        }
        hoveredButton = button;
        if (input.leftJustDown()) {
            pressedButton = button;
        }
        if (input.leftReleased()) {
            if (pressedButton != NO_BUTTON && pressedButton == button) {
                actions.add(new UiAction.ButtonPressed(button));
            }
            pressedButton = NO_BUTTON;
        }
        return actions;
    }

    /**
     * Рисует панель рендером. Раскладка зависит от размера экрана и ширины строк, которые измеряет {@code render}.
     */
    public void paint(Render render, int screenWidth, int screenHeight) {
        for (int i = 0; i < BUTTONS; i++) {
            Button button = buttons[i];
            button.setBounds(new Rect(buttonLeft(i, screenWidth), MARGIN, BUTTON_W, BUTTON_H));
            button.setText(i < model.labels().size() ? model.labels().get(i) : "");
            button.setState(i == hoveredButton, i == pressedButton);
            button.setHighlighted(i == model.activeButton());
            button.setTint(i == BUTTON_PLAYER ? model.playerTint() : null);
            button.setPulse(i == BUTTON_END_TURN && model.turnReady(), model.blink());
        }
        for (Button button : buttons) {
            button.paintTree(render);
        }
        if (model.tileInfo() != null) {
            int width = (int) render.textWidth(TextRole.BODY, model.tileInfo()) + 2 * InfoPanel.PAD;
            int height = InfoPanel.LINE + InfoPanel.PAD;
            tilePanel.setLines(List.of(model.tileInfo()));
            tilePanel.setBounds(new Rect(MARGIN, screenHeight - MARGIN - height, width, height));
            tilePanel.paintTree(render);
        }
        if (!model.details().isEmpty()) {
            int textWidth = 0;
            for (String line : model.details()) {
                textWidth = Math.max(textWidth, (int) render.textWidth(TextRole.BODY, line));
            }
            int height = model.details().size() * InfoPanel.LINE + 2 * InfoPanel.PAD - 4;
            // Сведения — над строкой о клетке, чтобы длинные строки её не перекрывали.
            int bottomUp = MARGIN + InfoPanel.LINE + InfoPanel.PAD + GAP;
            detailsPanel.setLines(model.details());
            detailsPanel.setBounds(new Rect((screenWidth - textWidth) / 2 - InfoPanel.PAD,
                    screenHeight - bottomUp - height, textWidth + 2 * InfoPanel.PAD, height));
            detailsPanel.paintTree(render);
        }
        if (listButton != NO_BUTTON) {
            int rows = listRows(screenHeight);
            dropdown.set(dropdown.items(), dropdown.swatches(), rows, listCurrent);
            dropdown.setBounds(new Rect(listLeft(screenWidth, screenHeight), MARGIN + BUTTON_H + GAP,
                    listColumns(screenHeight) * DropdownList.ITEM_W, rows * DropdownList.ITEM_H));
            dropdown.paintTree(render);
        }
    }
}
