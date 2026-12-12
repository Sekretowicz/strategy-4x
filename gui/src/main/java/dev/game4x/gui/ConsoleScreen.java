package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Нижняя часть главного экрана, как в Civ3: слева рамка с мини-картой, справа пергаментная панель со сведениями и кнопкой
 * конца хода, над ней кнопки перебора городов и юнитов, на её колонне квадратные кнопки D и E, посередине снизу два ряда круглых
 * кнопок команд выбранного юнита; вверху слева — кнопки меню. Раскладка Civ3 (числа сняты автором со снимков оригинала) —
 * эталон для всех рендеров: Civ3 рисует панель листами, другие — своим видом в тех же прямоугольниках.
 *
 * <p>Здесь раскладка, наведение, нажатие, подсказка и мини-карта (щелчок и протяжка); что команда делает, знает оболочка
 * ({@link UiAction.CommandPressed}). Рисует {@link Render}. Внутренние координаты формул — «от нижнего края», как в
 * оригинальном коде; наружу — точки экрана GUI, Y вниз.
 */
public final class ConsoleScreen {

    public static final int LEFT_W = 280;
    public static final int LEFT_H = 130;
    /** Окно мини-карты внутри левой рамки: отступы слева и снизу, размер. */
    public static final int MINI_X = 24;
    public static final int MINI_Y = 14;
    public static final int MINI_W = 232;
    public static final int MINI_H = 103;
    public static final int RIGHT_W = 294;
    public static final int RIGHT_H = 137;
    public static final int TURN_W = 47;
    public static final int TURN_H = 28;
    public static final int BUTTON = 32;
    public static final int BUTTON_GAP = 6;
    public static final int BUTTONS_BOTTOM = 12;
    public static final int CYCLE_H = 28;
    public static final int CONSOLE_SIZE = 15;
    public static final int MENU_SIZE = 35;
    public static final int MENU_STEP = 37;
    public static final int MENU_TOP = 12;
    /** Строки сведений: левый отступ и ширина в правой рамке, верх первой от верха рамки, шаг. */
    private static final int LINES_X = 54;
    private static final int LINES_W = RIGHT_W - 88;
    private static final int LINES_TOP = 26;
    private static final int LINES_STEP = 19;
    private static final int LINE_H = 19;

    /**
     * Кнопки над правой панелью ({@link Commands#COMMAND_CITY_PREV}..{@link Commands#COMMAND_UNIT_NEXT}): левый край от левого
     * края панели, на сколько точек верх кнопки выше верха панели, ширина (стрелки 15, остальные 29).
     */
    private static final int[][] CYCLE = {{60, 19, 15}, {75, 20, 29}, {104, 19, 15}, {128, 20, 29}, {157, 20, 29},
            {195, 19, 15}, {210, 20, 29}, {239, 19, 15}};
    /** Квадратные кнопки D и E: левый край и верх от левого верхнего угла правой панели. */
    private static final int[][] CONSOLE = {{265, 29}, {265, 46}};
    private static final String[] CONSOLE_LETTERS = {"D", "E"};
    private static final int MENU_BUTTONS = 3;

    /**
     * Ряды кнопок: бит возможности и её команда, слева направо. Внизу обычные приказы, над ними умения юнита.
     */
    private static final int[][][] ROWS = {
            {{Commands.CAN_SKIP, Commands.COMMAND_SKIP}, {Commands.CAN_WAIT, Commands.COMMAND_WAIT},
                    {Commands.CAN_FORTIFY, Commands.COMMAND_FORTIFY}, {Commands.CAN_SENTRY, Commands.COMMAND_SENTRY},
                    {Commands.CAN_GOTO, Commands.COMMAND_GOTO}, {Commands.CAN_DISBAND, Commands.COMMAND_DISBAND}},
            {{Commands.CAN_UPGRADE, Commands.COMMAND_UPGRADE}, {Commands.CAN_BOMBARD, Commands.COMMAND_BOMBARD},
                    {Commands.CAN_BOMBING, Commands.COMMAND_BOMBING}, {Commands.CAN_INTERCEPT, Commands.COMMAND_INTERCEPT},
                    {Commands.CAN_REBASE, Commands.COMMAND_REBASE},
                    {Commands.CAN_FOUND_CITY, Commands.COMMAND_FOUND_CITY}, {Commands.CAN_COLONY, Commands.COMMAND_COLONY},
                    {Commands.CAN_JOIN_CITY, Commands.COMMAND_JOIN_CITY}, {Commands.CAN_ROAD, Commands.COMMAND_ROAD},
                    {Commands.CAN_ROAD_TO, Commands.COMMAND_ROAD_TO}, {Commands.CAN_RAILROAD, Commands.COMMAND_RAILROAD},
                    {Commands.CAN_RAILROAD_TO, Commands.COMMAND_RAILROAD_TO}, {Commands.CAN_MINE, Commands.COMMAND_MINE},
                    {Commands.CAN_IRRIGATE, Commands.COMMAND_IRRIGATE},
                    {Commands.CAN_CLEAR_FOREST, Commands.COMMAND_CLEAR_FOREST},
                    {Commands.CAN_CLEAR_WETLANDS, Commands.COMMAND_CLEAR_WETLANDS},
                    {Commands.CAN_FORTRESS, Commands.COMMAND_FORTRESS}, {Commands.CAN_AIRFIELD, Commands.COMMAND_AIRFIELD},
                    {Commands.CAN_PILLAGE, Commands.COMMAND_PILLAGE}}};

    /**
     * Что от игры нужно для ввода: есть ли выбранный юнит, что он умеет сейчас ({@code abilities} — биты {@code Commands.CAN_*}),
     * какие квадратные кнопки видны (биты {@link Commands#CONSOLE_DIPLOMACY}, {@link Commands#CONSOLE_ESPIONAGE}).
     */
    public record CommandState(boolean unitSelected, int abilities, int consoleShown) {
    }

    /**
     * Что показывает панель в этом кадре.
     *
     * @param lines        строки сведений; первая — заголовок
     * @param turnReady    всем юнитам уже нечем ходить: кнопка конца хода мигает
     * @param blink        фаза мигания 0..1
     * @param consoleOpen  квадратная кнопка, чьё окно сейчас открыто (она нажата), или {@link Commands#NO_COMMAND}
     * @param hoverTurns   за сколько ходов будет сделана работа под курсором; 0 — не работа, число не пишется
     * @param viewFrame    какая часть мира видна камере: левая, правая, верхняя, нижняя границы в долях карты
     * @param menuLeft     левый край первой кнопки меню (вверху слева)
     * @param menuHover    кнопка меню под курсором или {@link Commands#MENU_NONE}
     * @param menuPressed  зажата ли мышь на ней
     */
    public record Model(List<String> lines, boolean turnReady, float blink, int consoleOpen, int hoverTurns,
                        float[] viewFrame, int menuLeft, int menuHover, boolean menuPressed, boolean russian) {
    }

    private Model model = new Model(List.of(), false, 0, Commands.NO_COMMAND, 0, new float[] {0, 1, 0, 1}, 21,
            Commands.MENU_NONE, false, false);
    private CommandState state = new CommandState(false, 0, 0);
    private int hoveredCommand = Commands.NO_COMMAND;
    private int pressedCommand = Commands.NO_COMMAND;
    private boolean pointerOver;

    public void setModel(Model model) {
        this.model = model;
    }

    /**
     * Что умеет выбранный юнит сейчас: по этому панель решает, какие кнопки показать. Оболочка задаёт его каждый кадр перед
     * рисованием, в том числе когда ввод до панели не доходит (открыто окно).
     */
    public void setCommandState(CommandState state) {
        this.state = state;
    }

    public int hoveredCommand() {
        return hoveredCommand;
    }

    public int pressedCommand() {
        return pressedCommand;
    }

    /** Курсор над панелью (кнопкой или рамкой): щелчок здесь не должен доставаться карте. */
    public boolean pointerOver() {
        return pointerOver;
    }

    /** Принудительное состояние кнопки для проверки по кадру без мыши. */
    public void forceState(int hovered, int pressed) {
        hoveredCommand = hovered;
        pressedCommand = pressed;
    }

    // ---- Формулы раскладки: координаты от левого нижнего угла экрана, как в оригинальном коде.

    private static float commandLeft(int slot, int count, int screenWidth) {
        float total = count * BUTTON + (count - 1) * BUTTON_GAP;
        return (screenWidth - total) / 2f + slot * (BUTTON + BUTTON_GAP);
    }

    private static float rowBottom(int row) {
        return BUTTONS_BOTTOM + row * (BUTTON + BUTTON_GAP);
    }

    private static float cycleLeft(int button, int screenWidth) {
        return screenWidth - RIGHT_W + CYCLE[button][0];
    }

    private static float cycleBottom(int button) {
        return RIGHT_H + CYCLE[button][1] - CYCLE_H;
    }

    private static float consoleLeft(int button, int screenWidth) {
        return screenWidth - RIGHT_W + CONSOLE[button][0];
    }

    private static float consoleBottom(int button) {
        return RIGHT_H - CONSOLE[button][1] - CONSOLE_SIZE;
    }

    /**
     * Команды, доступные сейчас: два ряда — внизу обычные приказы, над ними умения юнита. Того, что юнит сейчас сделать не
     * может, в ряду нет.
     *
     * @param row 0 — нижний ряд, 1 — верхний
     */
    private static int[] commands(boolean unitSelected, int abilities, int row) {
        if (!unitSelected) {
            return new int[0];
        }
        int[] shown = new int[ROWS[row].length];
        int count = 0;
        for (int[] command : ROWS[row]) {
            if ((abilities & command[0]) != 0) {
                shown[count++] = command[1];
            }
        }
        return java.util.Arrays.copyOf(shown, count);
    }

    /** Команда под точкой экрана ({@code yDown} — от верхнего края) или {@link Commands#NO_COMMAND}. */
    public static int commandAt(int x, int yDown, int screenWidth, int screenHeight, CommandState state) {
        int y = screenHeight - yDown;
        float turnLeft = screenWidth - RIGHT_W;
        if (x >= turnLeft && x < turnLeft + TURN_W && y >= RIGHT_H - TURN_H && y < RIGHT_H) {
            return Commands.COMMAND_END_TURN;
        }
        for (int button = 0; button < CONSOLE.length; button++) {
            float left = consoleLeft(button, screenWidth);
            float bottom = consoleBottom(button);
            if ((state.consoleShown() & 1 << button) != 0 && x >= left && x < left + CONSOLE_SIZE && y >= bottom
                    && y < bottom + CONSOLE_SIZE) {
                return Commands.COMMAND_DIPLOMACY + button;
            }
        }
        for (int button = 0; button < CYCLE.length; button++) {
            float left = cycleLeft(button, screenWidth);
            float bottom = cycleBottom(button);
            if (x >= left && x < left + CYCLE[button][2] && y >= bottom && y < bottom + CYCLE_H) {
                return Commands.COMMAND_CITY_PREV + button;
            }
        }
        for (int row = 0; row < 2; row++) {
            int[] shown = commands(state.unitSelected(), state.abilities(), row);
            for (int slot = 0; slot < shown.length; slot++) {
                float left = commandLeft(slot, shown.length, screenWidth);
                if (x >= left && x < left + BUTTON && y >= rowBottom(row) && y < rowBottom(row) + BUTTON) {
                    return shown[slot];
                }
            }
        }
        return Commands.NO_COMMAND;
    }

    /** Закрывает ли панель точку экрана: щелчок здесь не должен доставаться карте. */
    public static boolean covers(int x, int yDown, int screenWidth, int screenHeight) {
        int y = screenHeight - yDown;
        return x < LEFT_W && y < LEFT_H || x >= screenWidth - RIGHT_W && y < RIGHT_H
                || x >= cycleLeft(0, screenWidth)
                && x < cycleLeft(CYCLE.length - 1, screenWidth) + CYCLE[CYCLE.length - 1][2]
                && y < RIGHT_H + CYCLE[1][1];
    }

    /** Кнопка меню под точкой экрана или {@link Commands#MENU_NONE}; {@code left} — левый край первой кнопки. */
    public static int menuButtonAt(int x, int yDown, int left) {
        if (yDown < MENU_TOP || yDown >= MENU_TOP + MENU_SIZE) {
            return Commands.MENU_NONE;
        }
        int button = Math.floorDiv(x - left, MENU_STEP);
        return button >= 0 && button < MENU_BUTTONS && x - left - button * MENU_STEP < MENU_SIZE ? button
                : Commands.MENU_NONE;
    }

    /**
     * Разбирает ввод кадра: наведение и нажатие кнопок, мини-карта. Кнопка нажата, когда мышь нажата и отпущена на ней.
     *
     * @param blocked курсор над другим окном или кнопкой верхней панели: кнопки внизу его не видят
     */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight, boolean blocked, CommandState state) {
        this.state = state;
        List<UiAction> actions = new ArrayList<>();
        hoveredCommand = blocked ? Commands.NO_COMMAND
                : commandAt(input.mouseX(), input.mouseY(), screenWidth, screenHeight, state);
        pointerOver = !blocked && (hoveredCommand != Commands.NO_COMMAND
                || covers(input.mouseX(), input.mouseY(), screenWidth, screenHeight));
        if (input.leftJustDown()) {
            pressedCommand = hoveredCommand;
        }
        if (input.leftReleased()) {
            if (pressedCommand != Commands.NO_COMMAND && pressedCommand == hoveredCommand) {
                actions.add(new UiAction.CommandPressed(hoveredCommand));
            }
            pressedCommand = Commands.NO_COMMAND;
        }
        if (pointerOver && hoveredCommand == Commands.NO_COMMAND && input.leftDown()) {
            // По мини-карте можно и щёлкать, и вести мышью: камера идёт следом.
            int y = screenHeight - input.mouseY();
            int x = input.mouseX();
            if (x >= MINI_X && x < MINI_X + MINI_W && y >= MINI_Y && y < MINI_Y + MINI_H) {
                actions.add(new UiAction.MinimapPointed((x - MINI_X) / (float) MINI_W,
                        1 - (y - MINI_Y) / (float) MINI_H));
            }
        }
        return actions;
    }

    private static Rect rect(float x, float bottomUp, float width, float height, int screenHeight) {
        return new Rect(x, screenHeight - bottomUp - height, width, height);
    }

    private Button button(ButtonKind kind, int command, Rect bounds) {
        Button button = new Button(kind);
        button.setCommand(command);
        button.setBounds(bounds);
        button.setState(hoveredCommand == command, pressedCommand == command);
        return button;
    }

    /** Рисует кнопки меню вверху слева. */
    public void paintMenu(Render render, int screenWidth, int screenHeight) {
        for (int i = 0; i < MENU_BUTTONS; i++) {
            Button button = new Button(ButtonKind.MENU);
            button.setCommand(i);
            button.setBounds(new Rect(model.menuLeft() + i * MENU_STEP, MENU_TOP, MENU_SIZE, MENU_SIZE));
            button.setState(i == model.menuHover(), model.menuPressed());
            button.paintTree(render);
        }
    }

    /** Рисует нижнюю панель: рамки, мини-карту, кнопки, сведения, подсказку, рамку камеры. */
    public void paint(Render render, int screenWidth, int screenHeight) {
        float rightX = screenWidth - RIGHT_W;
        Panel left = new Panel(PanelKind.CONSOLE_LEFT);
        left.setBounds(rect(0, 0, LEFT_W, LEFT_H, screenHeight));
        left.paintTree(render);
        Minimap minimap = new Minimap();
        minimap.setBounds(rect(MINI_X, MINI_Y, MINI_W, MINI_H, screenHeight));
        minimap.paintTree(render);
        Panel right = new Panel(PanelKind.CONSOLE_RIGHT);
        right.setBounds(rect(rightX, 0, RIGHT_W, RIGHT_H, screenHeight));
        right.paintTree(render);
        Button endTurn = button(ButtonKind.END_TURN, Commands.COMMAND_END_TURN,
                rect(rightX, RIGHT_H - TURN_H, TURN_W, TURN_H, screenHeight));
        endTurn.setPulse(model.turnReady(), model.blink());
        endTurn.paintTree(render);
        for (int i = 0; i < CYCLE.length; i++) {
            button(ButtonKind.CYCLE, Commands.COMMAND_CITY_PREV + i,
                    rect(cycleLeft(i, screenWidth), cycleBottom(i), CYCLE[i][2], CYCLE_H, screenHeight)).paintTree(render);
        }
        for (int i = 0; i < CONSOLE.length; i++) {
            int command = Commands.COMMAND_DIPLOMACY + i;
            if ((state.consoleShown() & 1 << i) == 0) {
                continue;
            }
            Button console = button(ButtonKind.CONSOLE, command,
                    rect(consoleLeft(i, screenWidth), consoleBottom(i), CONSOLE_SIZE, CONSOLE_SIZE, screenHeight));
            console.setText(CONSOLE_LETTERS[i]);
            console.setHighlighted(model.consoleOpen() == command);
            console.paintTree(render);
        }
        for (int i = 0; i < model.lines().size(); i++) {
            Label line = new Label(TextRole.CONSOLE, TextAlign.LEFT, model.lines().get(i));
            line.setBounds(new Rect(rightX + LINES_X, screenHeight - RIGHT_H + LINES_TOP + i * LINES_STEP, LINES_W, LINE_H));
            line.paintTree(render);
        }
        for (int row = 0; row < 2; row++) {
            int[] shown = commands(state.unitSelected(), state.abilities(), row);
            for (int slot = 0; slot < shown.length; slot++) {
                button(ButtonKind.COMMAND, shown[slot], rect(commandLeft(slot, shown.length, screenWidth), rowBottom(row),
                        BUTTON, BUTTON, screenHeight)).paintTree(render);
            }
        }
        if (hoveredCommand != Commands.NO_COMMAND) {
            // Подсказка к кнопке под курсором: над рядами кнопок; у работы — за сколько ходов.
            int turns = model.hoverTurns();
            String name = CommandNames.name(hoveredCommand, model.russian())
                    + (turns <= 0 ? "" : turns == 1 ? " (1 turn)" : " (" + turns + " turns)");
            Label tip = new Label(TextRole.TOOLTIP, TextAlign.CENTER, name);
            tip.setBounds(new Rect(0, screenHeight - (rowBottom(1) + BUTTON + 24), screenWidth, LINE_H));
            tip.paintTree(render);
        }
        MinimapFrame frame = new MinimapFrame();
        frame.setBounds(rect(MINI_X, MINI_Y, MINI_W, MINI_H, screenHeight));
        float[] view = model.viewFrame();
        frame.set(view[0], view[1], view[2], view[3]);
        frame.paintTree(render);
    }
}
