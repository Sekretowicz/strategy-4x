package dev.game4x.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContextMenuScreenTest {

    private static final int SCREEN_W = 1024;
    private static final int SCREEN_H = 768;

    /** Каждый символ — 6 точек: ширина меню предсказуема. */
    private static final Render METRICS = new Render() {
        @Override public void begin(int width, int height) { }
        @Override public void end() { }
        @Override public void paint(Window window) { }
        @Override public void paint(Label label) { }
        @Override public void paint(Button button) { }
        @Override public void paint(TilePreview preview) { }
        @Override public void paint(Menu menu) { }
        @Override public void paint(Notification note) { }
        @Override public float capHeight(TextRole role) { return 7; }
        @Override public float textWidth(TextRole role, String text) { return text.length() * 6; }
        @Override public float lineHeight(TextRole role) { return 10; }
        @Override public void sound(UiSound sound) { }
    };

    private static ContextMenuScreen sample() {
        ContextMenuScreen menu = new ContextMenuScreen();
        menu.separator();
        menu.add("Activate", 1, 10);
        menu.separator();
        menu.separator();
        menu.add("Tile Info", 2, 20);
        menu.separator();
        menu.open(100, 200, SCREEN_W, SCREEN_H, METRICS);
        return menu;
    }

    private static FrameInput click(int x, int y) {
        return new FrameInput(x, y, true, true, false, false, false, false);
    }

    @Test
    void widthFollowsTheLongestRowAndLeadingAndTrailingSeparatorsAreDropped() {
        ContextMenuScreen menu = sample();

        // "Tile Info" = 9 символов → 54 + поля 2·10 = 74; три ряда: строка, черта, строка + поля 2·4.
        assertThat(menu.isOpen()).isTrue();
        assertThat(menu.left()).isEqualTo(100);
        assertThat(menu.top()).isEqualTo(200);
        assertThat(menu.itemAt(100 + 5, 200 + 4 + 5)).isEqualTo(0);
        assertThat(menu.itemAt(100 + 5, 200 + 4 + 17 + 3)).as("the separator is not an item").isEqualTo(ContextMenuScreen.NONE);
        assertThat(menu.itemAt(100 + 5, 200 + 4 + 17 + 9 + 5)).isEqualTo(2);
        assertThat(menu.itemAt(100 + 74, 200 + 8)).as("past the right edge").isEqualTo(ContextMenuScreen.NONE);
        assertThat(menu.itemAt(99, 200 + 8)).isEqualTo(ContextMenuScreen.NONE);
    }

    @Test
    void emptyMenuDoesNotOpen() {
        ContextMenuScreen menu = new ContextMenuScreen();
        menu.separator();
        menu.open(10, 10, SCREEN_W, SCREEN_H, METRICS);

        assertThat(menu.isOpen()).isFalse();
    }

    @Test
    void menuStaysOnScreen() {
        ContextMenuScreen menu = new ContextMenuScreen();
        menu.add("Tile Info", 2, 20);
        menu.open(SCREEN_W, SCREEN_H, SCREEN_W, SCREEN_H, METRICS);

        assertThat(menu.left()).isEqualTo(SCREEN_W - (9 * 6 + 20));
        assertThat(menu.top()).isEqualTo(SCREEN_H - (17 + 8));
    }

    @Test
    void clickOnARowPicksItWithAClick() {
        ContextMenuScreen menu = sample();

        List<UiAction> actions = menu.update(click(105, 200 + 4 + 17 + 9 + 5), ContextMenuScreen.NONE);

        assertThat(menu.isOpen()).isFalse();
        assertThat(actions).containsExactly(new UiAction.PlaySound(UiSound.CLICK),
                new UiAction.MenuPicked(2, 20, 100, 200));
    }

    @Test
    void clickAnywhereElseClosesWithoutPicking() {
        ContextMenuScreen menu = sample();

        List<UiAction> actions = menu.update(click(5, 5), ContextMenuScreen.NONE);

        assertThat(menu.isOpen()).isFalse();
        assertThat(actions).containsExactly(new UiAction.Closed(false));
    }

    @Test
    void rightClickAndEscapeCloseAndSwallowTheRightClick() {
        for (boolean escape : new boolean[] {true, false}) {
            ContextMenuScreen menu = sample();

            List<UiAction> actions = menu.update(
                    new FrameInput(105, 210, false, false, false, !escape, escape, false), ContextMenuScreen.NONE);

            assertThat(menu.isOpen()).isFalse();
            assertThat(actions).containsExactly(new UiAction.Closed(true));
        }
    }

    @Test
    void hoverFollowsTheCursorAndCanBeForced() {
        ContextMenuScreen menu = sample();

        menu.update(new FrameInput(105, 210, false, false, false, false, false, false), ContextMenuScreen.NONE);
        assertThat(menu.hovered()).isEqualTo(0);
        menu.update(new FrameInput(5, 5, false, false, false, false, false, false), ContextMenuScreen.NONE);
        assertThat(menu.hovered()).isEqualTo(ContextMenuScreen.NONE);
        menu.update(new FrameInput(5, 5, false, false, false, false, false, false), 2);
        assertThat(menu.hovered()).isEqualTo(2);
    }

    @Test
    void closedMenuIgnoresInputAndPaintsNothing() {
        ContextMenuScreen menu = new ContextMenuScreen();

        assertThat(menu.update(click(1, 1), ContextMenuScreen.NONE)).isEmpty();
        int[] painted = {0};
        menu.paint(new Render() {
            @Override public void begin(int width, int height) { }
            @Override public void end() { }
            @Override public void paint(Window window) { }
            @Override public void paint(Label label) { }
            @Override public void paint(Button button) { }
            @Override public void paint(TilePreview preview) { }
            @Override public void paint(Menu m) { painted[0]++; }
            @Override public void paint(Notification note) { }
            @Override public float capHeight(TextRole role) { return 0; }
            @Override public float textWidth(TextRole role, String text) { return 0; }
            @Override public float lineHeight(TextRole role) { return 0; }
            @Override public void sound(UiSound sound) { }
        });
        assertThat(painted[0]).isZero();
    }
}
