package dev.game4x.gui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class HudScreenTest {

    private static final int W = 1024;
    private static final int H = 768;
    /** Левый край кнопки: 1024 − 12 − (6 − i)·156 − (5 − i)·6. */
    private static final int[] LEFT = {46, 208, 370, 532, 694, 856};

    private static FrameInput mouse(int x, int y, boolean down, boolean justDown, boolean released) {
        return new FrameInput(x, y, down, justDown, released, false, false, false);
    }

    private static List<String> items(int count) {
        return IntStream.range(0, count).mapToObj(i -> "item " + i).toList();
    }

    @Test
    void buttonsSitInARowFromTheRightEdge() {
        HudScreen hud = new HudScreen();

        for (int button = 0; button < HudScreen.BUTTONS; button++) {
            assertThat(hud.buttonAt(LEFT[button] + 5, 12 + 5, W)).isEqualTo(button);
            assertThat(hud.buttonAt(LEFT[button] + 155, 12 + 27, W)).isEqualTo(button);
        }
        assertThat(hud.buttonAt(LEFT[0] + 158, 20, W)).as("gap between buttons").isEqualTo(HudScreen.NO_BUTTON);
        assertThat(hud.buttonAt(LEFT[2] + 5, 11, W)).as("above the row").isEqualTo(HudScreen.NO_BUTTON);
        assertThat(hud.buttonAt(LEFT[2] + 5, 12 + 28, W)).as("below the row").isEqualTo(HudScreen.NO_BUTTON);
        assertThat(hud.buttonAt(10, 20, W)).as("left of the first button").isEqualTo(HudScreen.NO_BUTTON);
    }

    @Test
    void buttonIsPressedWhenMouseGoesDownAndUpOnIt() {
        HudScreen hud = new HudScreen();
        int x = LEFT[5] + 10;

        assertThat(hud.update(mouse(x, 20, true, true, false), W, H, false)).isEmpty();
        assertThat(hud.hoveredButton()).isEqualTo(5);
        assertThat(hud.pressedButton()).isEqualTo(5);
        List<UiAction> actions = hud.update(mouse(x, 20, false, false, true), W, H, false);

        assertThat(actions).containsExactly(new UiAction.ButtonPressed(5));
        assertThat(hud.pressedButton()).isEqualTo(HudScreen.NO_BUTTON);
    }

    @Test
    void releasingOnAnotherButtonOrOutsideDoesNotPress() {
        HudScreen hud = new HudScreen();
        hud.update(mouse(LEFT[1] + 10, 20, true, true, false), W, H, false);

        assertThat(hud.update(mouse(LEFT[2] + 10, 20, false, false, true), W, H, false)).isEmpty();
        hud.update(mouse(LEFT[1] + 10, 20, true, true, false), W, H, false);
        assertThat(hud.update(mouse(500, 400, false, false, true), W, H, false)).isEmpty();
        assertThat(hud.pressedButton()).isEqualTo(HudScreen.NO_BUTTON);
    }

    @Test
    void blockedPointerSeesNoButtons() {
        HudScreen hud = new HudScreen();

        hud.update(mouse(LEFT[0] + 10, 20, true, true, false), W, H, true);

        assertThat(hud.hoveredButton()).isEqualTo(HudScreen.NO_BUTTON);
        assertThat(hud.pressedButton()).isEqualTo(HudScreen.NO_BUTTON);
    }

    @Test
    void listLaysOutInColumnsAndAlignsToItsButton() {
        HudScreen hud = new HudScreen();
        // 768 − 12 − 28 − 6 − 150 = 572 → 26 строк по 22; 100 строк → 4 столбца по 168.
        hud.openList(HudScreen.BUTTON_UNIT, items(100), null, 0, H);

        // Ширина 672; правый край по правому краю кнопки (370 + 156): левый край 526 − 672 < 12 → 12.
        int top = 12 + 28 + 6;
        assertThat(hud.listItemAt(12 + 5, top + 5, W, H)).isEqualTo(0);
        assertThat(hud.listItemAt(12 + 5, top + 22 * 2 + 5, W, H)).isEqualTo(2);
        assertThat(hud.listItemAt(12 + 168 + 5, top + 5, W, H)).as("second column starts at item 26").isEqualTo(26);
        assertThat(hud.listItemAt(12 + 3 * 168 + 5, top + 22 * 21 + 5, W, H)).isEqualTo(3 * 26 + 21);
        assertThat(hud.listItemAt(12 + 3 * 168 + 5, top + 22 * 22 + 5, W, H)).as("past the last item").isEqualTo(-1);
        assertThat(hud.listItemAt(12 - 1, top + 5, W, H)).isEqualTo(-1);
        assertThat(hud.listItemAt(12 + 5, top - 1, W, H)).isEqualTo(-1);
    }

    @Test
    void shortListRightAlignsToItsButton() {
        HudScreen hud = new HudScreen();
        hud.openList(HudScreen.BUTTON_END_TURN, items(5), null, 0, H);
        int top = 12 + 28 + 6;

        // Одна колонка 168: левый край = 856 + 156 − 168 = 844.
        assertThat(hud.listItemAt(844 + 5, top + 5, W, H)).isEqualTo(0);
        assertThat(hud.listItemAt(843, top + 5, W, H)).isEqualTo(-1);
    }

    @Test
    void clickOnAListItemChoosesItAndClosesTheList() {
        HudScreen hud = new HudScreen();
        hud.openList(HudScreen.BUTTON_PLAYER, items(5), null, 0, H);
        int x = 532 + 156 - 168 + 5;
        int y = 12 + 28 + 6 + 22 * 3 + 5;

        List<UiAction> actions = hud.update(mouse(x, y, true, true, false), W, H, false);

        assertThat(actions).containsExactly(new UiAction.ListItemChosen(HudScreen.BUTTON_PLAYER, 3));
        assertThat(hud.listButton()).isEqualTo(HudScreen.NO_BUTTON);
    }

    @Test
    void clickOutsideOrEscapeClosesTheListWithoutChoosing() {
        for (boolean escape : new boolean[] {false, true}) {
            HudScreen hud = new HudScreen();
            hud.openList(HudScreen.BUTTON_PLAYER, items(5), null, 0, H);

            List<UiAction> actions = hud.update(escape ? new FrameInput(0, 0, false, false, false, false, true, false)
                    : mouse(5, 700, true, true, false), W, H, false);

            assertThat(actions).isEmpty();
            assertThat(hud.listButton()).isEqualTo(HudScreen.NO_BUTTON);
        }
    }

    @Test
    void buttonsDoNotAnswerWhileAListIsOpen() {
        HudScreen hud = new HudScreen();
        hud.openList(HudScreen.BUTTON_PLAYER, items(5), null, 0, H);

        hud.update(mouse(LEFT[0] + 10, 20, false, false, false), W, H, false);

        assertThat(hud.hoveredButton()).isEqualTo(HudScreen.NO_BUTTON);
    }

    @Test
    void paintsButtonsThenPanelsThenTheListWithTheModel() {
        HudScreen hud = new HudScreen();
        hud.setModel(new HudScreen.Model(List.of("Play", "Found city", "Unit: x", "Rome", "Research", "End turn 1"),
                HudScreen.BUTTON_CITY, new float[] {1, 0, 0}, true, 0.5f, "tile line", List.of("City", "size 3")));
        hud.openList(HudScreen.BUTTON_RESEARCH, items(3), null, 1, H);
        hud.update(mouse(LEFT[3] + 10, 20, true, false, false), W, H, false);
        hud.openList(HudScreen.BUTTON_RESEARCH, items(3), null, 1, H);
        List<String> painted = new ArrayList<>();
        List<Button> buttons = new ArrayList<>();
        List<InfoPanel> panels = new ArrayList<>();

        hud.paint(new StubRender() {
            @Override public void paint(Button button) { painted.add("button:" + button.text()); buttons.add(button); }
            @Override public void paint(InfoPanel panel) { painted.add("panel:" + panel.style()); panels.add(panel); }
            @Override public void paint(DropdownList list) { painted.add("list:" + list.items().size()); }
        }, W, H);

        assertThat(painted).containsExactly("button:Play", "button:Found city", "button:Unit: x", "button:Rome",
                "button:Research", "button:End turn 1", "panel:TILE", "panel:DETAILS", "list:3");
        assertThat(buttons.get(1).highlighted()).isTrue();
        assertThat(buttons.get(0).highlighted()).isFalse();
        assertThat(buttons.get(3).tint()).containsExactly(1f, 0f, 0f);
        assertThat(buttons.get(3).labelShadow()).isTrue();
        assertThat(buttons.get(2).tint()).isNull();
        assertThat(buttons.get(5).pulsing()).isTrue();
        assertThat(buttons.get(4).pulsing()).isFalse();
        assertThat(buttons.get(0).bounds()).isEqualTo(new Rect(46, 12, 156, 28));
        // Плашка клетки: ширина текста 9·6 + 2·10, высота 20 + 10, внизу слева с полем 12.
        assertThat(panels.get(0).bounds()).isEqualTo(new Rect(12, H - 12 - 30, 74, 30));
        // Сведения: по центру, над строкой о клетке; высота 2·20 + 2·10 − 4 = 56; ширина "size 3" = 36 + 20.
        assertThat(panels.get(1).bounds()).isEqualTo(new Rect((W - 36) / 2 - 10, H - (12 + 20 + 10 + 6) - 56, 56, 56));
    }

    @Test
    void noPanelsWithoutTheirText() {
        HudScreen hud = new HudScreen();
        hud.setModel(new HudScreen.Model(List.of("a", "b", "c", "d", "e", "f"), HudScreen.NO_BUTTON,
                new float[] {0, 0, 0}, false, 0, null, List.of()));
        int[] panels = {0};

        hud.paint(new StubRender() {
            @Override public void paint(InfoPanel panel) { panels[0]++; }
        }, W, H);

        assertThat(panels[0]).isZero();
    }
}
