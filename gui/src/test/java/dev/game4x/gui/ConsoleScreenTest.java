package dev.game4x.gui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Раскладка нижней панели — те же числа, что были в {@code Civ3Hud}: ожидаемые значения здесь выписаны вручную по его формулам
 * (экран 1024×768; «от низа» — как в оригинальном коде, потом переводится в точки с Y вниз).
 */
class ConsoleScreenTest {

    private static final int W = 1024;
    private static final int H = 768;

    private static ConsoleScreen.CommandState state(boolean unit, int abilities, int console) {
        return new ConsoleScreen.CommandState(unit, abilities, console);
    }

    private static int at(int x, int yUp, ConsoleScreen.CommandState state) {
        return ConsoleScreen.commandAt(x, H - yUp, W, H, state);
    }

    @Test
    void endTurnSitsInTheCornerOfTheRightPanel() {
        ConsoleScreen.CommandState none = state(false, 0, 0);

        assertThat(at(1024 - 294 + 5, 137 - 5, none)).isEqualTo(Commands.COMMAND_END_TURN);
        assertThat(at(1024 - 294 + 46, 137 - 27, none)).isEqualTo(Commands.COMMAND_END_TURN);
        assertThat(at(1024 - 294 + 47, 137 - 5, none)).as("past the 47 wide button").isEqualTo(Commands.NO_COMMAND);
        assertThat(at(1024 - 294 + 5, 137, none)).as("above the panel top").isNotEqualTo(Commands.COMMAND_END_TURN);
    }

    @Test
    void cycleButtonsSitAbovePanelWithTheirOwnWidths() {
        ConsoleScreen.CommandState none = state(false, 0, 0);

        // Кнопка 0: левый край 730 + 60, низ 137 + 19 − 28 = 128, ширина 15, высота 28.
        assertThat(at(790, 128, none)).isEqualTo(Commands.COMMAND_CITY_PREV);
        assertThat(at(804, 155, none)).isEqualTo(Commands.COMMAND_CITY_PREV);
        assertThat(at(805, 140, none)).as("arrow is 15 wide: the next button starts at 805").isEqualTo(Commands.COMMAND_CITY);
        // Кнопка 1 (город, 29 шириной): левый край 730 + 75, низ 137 + 20 − 28 = 129.
        assertThat(at(805, 129, none)).isEqualTo(Commands.COMMAND_CITY);
        assertThat(at(833, 156, none)).isEqualTo(Commands.COMMAND_CITY);
        // Последняя, стрелка вправо у юнитов: левый край 730 + 239.
        assertThat(at(730 + 239, 140, none)).isEqualTo(Commands.COMMAND_UNIT_NEXT);
        assertThat(at(730 + 239 + 14, 140, none)).isEqualTo(Commands.COMMAND_UNIT_NEXT);
    }

    @Test
    void squareButtonsAnswerOnlyWhenShown() {
        // D: левый край 730 + 265, низ 137 − 29 − 15 = 93; E: низ 137 − 46 − 15 = 76.
        assertThat(at(995 + 3, 93 + 3, state(false, 0, Commands.CONSOLE_DIPLOMACY))).isEqualTo(Commands.COMMAND_DIPLOMACY);
        assertThat(at(995 + 3, 93 + 3, state(false, 0, 0))).isEqualTo(Commands.NO_COMMAND);
        assertThat(at(995 + 3, 76 + 3, state(false, 0, Commands.CONSOLE_ESPIONAGE))).isEqualTo(Commands.COMMAND_ESPIONAGE);
        assertThat(at(995 + 3, 76 + 3, state(false, 0, Commands.CONSOLE_DIPLOMACY))).isEqualTo(Commands.NO_COMMAND);
        assertThat(at(995 + 15, 93 + 3, state(false, 0, 3))).as("15 square").isEqualTo(Commands.NO_COMMAND);
    }

    @Test
    void commandRowsAreCenteredAndOnlyShowWhatTheUnitCanDo() {
        int abilities = Commands.CAN_SKIP | Commands.CAN_FORTIFY | Commands.CAN_DISBAND | Commands.CAN_ROAD;
        ConsoleScreen.CommandState unit = state(true, abilities, 0);

        // Нижний ряд — три кнопки: ширина 3·32 + 2·6 = 108, левый край (1024 − 108)/2 = 458, шаг 38, низ 12.
        assertThat(at(458 + 5, 12 + 5, unit)).isEqualTo(Commands.COMMAND_SKIP);
        assertThat(at(458 + 38 + 5, 12 + 5, unit)).isEqualTo(Commands.COMMAND_FORTIFY);
        assertThat(at(458 + 76 + 5, 12 + 5, unit)).isEqualTo(Commands.COMMAND_DISBAND);
        assertThat(at(458 + 32 + 2, 12 + 5, unit)).as("gap between buttons").isEqualTo(Commands.NO_COMMAND);
        // Верхний ряд (умения) — одна кнопка по центру, низ 12 + 38 = 50.
        assertThat(at(496 + 5, 50 + 5, unit)).isEqualTo(Commands.COMMAND_ROAD);
        // Без выбранного юнита рядов нет.
        assertThat(at(458 + 5, 12 + 5, state(false, abilities, 0))).isEqualTo(Commands.NO_COMMAND);
    }

    @Test
    void panelCoversItsBoxesAndTheCycleStrip() {
        assertThat(ConsoleScreen.covers(10, H - 10, W, H)).as("left box").isTrue();
        assertThat(ConsoleScreen.covers(279, H - 129, W, H)).isTrue();
        assertThat(ConsoleScreen.covers(280, H - 129, W, H)).as("right of the left box").isFalse();
        assertThat(ConsoleScreen.covers(1000, H - 50, W, H)).as("right box").isTrue();
        assertThat(ConsoleScreen.covers(700, H - 50, W, H)).isFalse();
        // Полоса кнопок над правой панелью: от 790 до 969 + 15, выше верха панели до 137 + 20.
        assertThat(ConsoleScreen.covers(800, H - 156, W, H)).isTrue();
        assertThat(ConsoleScreen.covers(800, H - 157, W, H)).isFalse();
    }

    @Test
    void menuButtonsStepBy37AndAre35Wide() {
        assertThat(ConsoleScreen.menuButtonAt(21 + 5, 20, 21)).isEqualTo(Commands.MENU_MENU);
        assertThat(ConsoleScreen.menuButtonAt(21 + 37 + 5, 20, 21)).isEqualTo(Commands.MENU_PEDIA);
        assertThat(ConsoleScreen.menuButtonAt(21 + 74 + 34, 20, 21)).isEqualTo(Commands.MENU_ADVISORS);
        assertThat(ConsoleScreen.menuButtonAt(21 + 36, 20, 21)).as("gap").isEqualTo(Commands.MENU_NONE);
        assertThat(ConsoleScreen.menuButtonAt(21 + 111, 20, 21)).as("no fourth button").isEqualTo(Commands.MENU_NONE);
        assertThat(ConsoleScreen.menuButtonAt(26, 11, 21)).isEqualTo(Commands.MENU_NONE);
        assertThat(ConsoleScreen.menuButtonAt(26, 47, 21)).isEqualTo(Commands.MENU_NONE);
        assertThat(ConsoleScreen.menuButtonAt(412 + 5, 20, 412)).as("panel open: menu starts at 412").isEqualTo(0);
    }

    private static FrameInput mouse(int x, int yUp, boolean down, boolean justDown, boolean released) {
        return new FrameInput(x, H - yUp, down, justDown, released, false, false, false);
    }

    @Test
    void commandIsPressedWhenMouseGoesDownAndUpOnIt() {
        ConsoleScreen screen = new ConsoleScreen();
        ConsoleScreen.CommandState unit = state(true, Commands.CAN_SKIP, 0);

        assertThat(screen.update(mouse(500, 20, true, true, false), W, H, false, unit)).isEmpty();
        assertThat(screen.hoveredCommand()).isEqualTo(Commands.COMMAND_SKIP);
        assertThat(screen.pressedCommand()).isEqualTo(Commands.COMMAND_SKIP);
        List<UiAction> actions = screen.update(mouse(500, 20, false, false, true), W, H, false, unit);

        assertThat(actions).containsExactly(new UiAction.CommandPressed(Commands.COMMAND_SKIP));
        assertThat(screen.pressedCommand()).isEqualTo(Commands.NO_COMMAND);
    }

    @Test
    void releaseElsewhereDoesNotPressAndBlockedPointerSeesNothing() {
        ConsoleScreen screen = new ConsoleScreen();
        ConsoleScreen.CommandState unit = state(true, Commands.CAN_SKIP | Commands.CAN_WAIT, 0);
        screen.update(mouse(500, 20, true, true, false), W, H, false, unit);

        assertThat(screen.update(mouse(300, 400, false, false, true), W, H, false, unit)).isEmpty();
        screen.update(mouse(500, 20, true, true, false), W, H, true, unit);
        assertThat(screen.hoveredCommand()).isEqualTo(Commands.NO_COMMAND);
        assertThat(screen.pointerOver()).isFalse();
    }

    @Test
    void pointerIsOverThePanelOnBoxesAndButtons() {
        ConsoleScreen screen = new ConsoleScreen();

        screen.update(mouse(100, 50, false, false, false), W, H, false, state(false, 0, 0));
        assertThat(screen.pointerOver()).isTrue();
        screen.update(mouse(500, 400, false, false, false), W, H, false, state(false, 0, 0));
        assertThat(screen.pointerOver()).isFalse();
    }

    @Test
    void draggingOverTheMinimapPointsTheCamera() {
        ConsoleScreen screen = new ConsoleScreen();
        // Центр окна мини-карты: x = 24 + 116, снизу 14 + 51.5 → (0.5, 0.5).
        List<UiAction> centre = screen.update(mouse(140, 14 + 51, true, false, false), W, H, false, state(false, 0, 0));
        assertThat(centre).hasSize(1);
        UiAction.MinimapPointed pointed = (UiAction.MinimapPointed) centre.get(0);
        assertThat(pointed.fx()).isEqualTo(0.5f);
        assertThat(pointed.fy()).isEqualTo(1 - 51f / 103);
        // Левый верхний угол окна: (0, ~1)? верх по картинке — fy 0 у верхнего края.
        List<UiAction> corner = screen.update(mouse(24, 14 + 102, true, false, false), W, H, false, state(false, 0, 0));
        UiAction.MinimapPointed top = (UiAction.MinimapPointed) corner.get(0);
        assertThat(top.fx()).isEqualTo(0f);
        assertThat(top.fy()).isEqualTo(1 - 102f / 103);
        assertThat(screen.update(mouse(300, 14 + 50, true, false, false), W, H, false, state(false, 0, 0)))
                .as("beside the minimap, inside the left box? x 300 is outside").isEmpty();
        assertThat(screen.update(mouse(140, 14 + 51, false, false, false), W, H, false, state(false, 0, 0)))
                .as("no dragging without the mouse held").isEmpty();
    }

    @Test
    void paintOrderIsBoxesMinimapButtonsTextCommandsTooltipFrame() {
        ConsoleScreen screen = new ConsoleScreen();
        ConsoleScreen.CommandState unit = state(true, Commands.CAN_SKIP | Commands.CAN_ROAD, Commands.CONSOLE_DIPLOMACY);
        screen.setModel(new ConsoleScreen.Model(List.of("Warrior", "Moves 1/1"), true, 0.75f, Commands.NO_COMMAND, 3,
                new float[] {0.1f, 0.4f, 0.2f, 0.6f}, 21, Commands.MENU_NONE, false, false));
        // Одна кнопка в каждом ряду стоит по центру (левый край 496): курсор над нижней — «Hold».
        screen.update(mouse(500, 20, false, false, false), W, H, false, unit);
        List<String> painted = new ArrayList<>();
        Render recorder = new StubRender() {
            @Override public void paint(Panel panel) { painted.add("panel:" + panel.kind()); }
            @Override public void paint(Minimap minimap) { painted.add("minimap"); }
            @Override public void paint(MinimapFrame frame) {
                painted.add("frame:" + frame.left() + "," + frame.right() + "," + frame.top() + "," + frame.bottom());
            }
            @Override public void paint(Button button) { painted.add("button:" + button.kind() + ":" + button.command()); }
            @Override public void paint(Label label) { painted.add("label:" + label.role() + ":" + label.text()); }
        };

        screen.paint(recorder, W, H);

        assertThat(painted).containsExactly("panel:CONSOLE_LEFT", "minimap", "panel:CONSOLE_RIGHT",
                "button:END_TURN:4",
                "button:CYCLE:25", "button:CYCLE:26", "button:CYCLE:27", "button:CYCLE:28", "button:CYCLE:29",
                "button:CYCLE:30", "button:CYCLE:31", "button:CYCLE:32",
                "button:CONSOLE:33",
                "label:CONSOLE:Warrior", "label:CONSOLE:Moves 1/1",
                "button:COMMAND:0", "button:COMMAND:5",
                "label:TOOLTIP:Hold: skip the turn (Space) (3 turns)",
                "frame:0.1,0.4,0.2,0.6");
    }

    @Test
    void tooltipWordsTheTurnsAndStaysSilentWithoutAHoveredCommand() {
        ConsoleScreen screen = new ConsoleScreen();
        screen.setModel(new ConsoleScreen.Model(List.of(), false, 0, Commands.NO_COMMAND, 1, new float[] {0, 1, 0, 1}, 21,
                Commands.MENU_NONE, false, false));
        List<String> labels = new ArrayList<>();
        Render recorder = new StubRender() {
            @Override public void paint(Label label) { labels.add(label.text()); }
        };

        screen.paint(recorder, W, H);
        assertThat(labels).isEmpty();
        screen.forceState(Commands.COMMAND_ROAD, Commands.NO_COMMAND);
        screen.paint(recorder, W, H);
        assertThat(labels).containsExactly("Build road (R) (1 turn)");
    }

    @Test
    void menuButtonsCarryTheirStateAndSitFromTheGivenLeftEdge() {
        ConsoleScreen screen = new ConsoleScreen();
        screen.setModel(new ConsoleScreen.Model(List.of(), false, 0, Commands.NO_COMMAND, 0, new float[] {0, 1, 0, 1}, 412,
                Commands.MENU_PEDIA, true, false));
        List<Button> buttons = new ArrayList<>();

        screen.paintMenu(new StubRender() {
            @Override public void paint(Button button) { buttons.add(button); }
        }, W, H);

        assertThat(buttons).hasSize(3);
        assertThat(buttons.get(0).bounds()).isEqualTo(new Rect(412, 12, 35, 35));
        assertThat(buttons.get(2).bounds()).isEqualTo(new Rect(412 + 74, 12, 35, 35));
        assertThat(buttons.get(1).hovered()).isTrue();
        assertThat(buttons.get(0).hovered()).isFalse();
        assertThat(buttons.get(1).pressed()).isTrue();
        assertThat(buttons.get(1).command()).isEqualTo(Commands.MENU_PEDIA);
    }
}
