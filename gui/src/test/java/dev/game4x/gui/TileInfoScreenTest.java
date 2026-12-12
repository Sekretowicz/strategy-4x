package dev.game4x.gui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TileInfoScreenTest {

    private static final int SCREEN_W = 1024;
    private static final int SCREEN_H = 768;

    private static TileInfoScreen openAt(float x, float y) {
        TileInfoScreen screen = new TileInfoScreen();
        screen.open(7, new String[] {"Grassland", "Wheat"}, new String[] {"Food: 3   Gold: 0", "Shields: 0"});
        screen.place(x, y, SCREEN_W, SCREEN_H);
        return screen;
    }

    private static FrameInput at(int x, int y) {
        return new FrameInput(x, y, false, false, false, false, false, false);
    }

    @Test
    void diamondLandsOnTheClickedTile() {
        TileInfoScreen screen = openAt(500, 400);

        assertThat(screen.bounds()).isEqualTo(new Rect(500 - 128, 400 - 54, 256, 173));
        assertThat(screen.isOpen()).isTrue();
        assertThat(screen.tile()).isEqualTo(7);
    }

    @Test
    void windowStaysOnScreenNearEdges() {
        assertThat(openAt(5, 5).bounds()).isEqualTo(new Rect(0, 0, 256, 173));
        assertThat(openAt(SCREEN_W, SCREEN_H).bounds())
                .isEqualTo(new Rect(SCREEN_W - 256, SCREEN_H - 173, 256, 173));
    }

    @Test
    void previewAndTextFollowTheWindow() {
        TileInfoScreen screen = openAt(500, 400);
        RecordingRender render = new RecordingRender();

        screen.paint(render);

        assertThat(render.painted).containsExactly("window:TILE_INFO", "preview:7@500.0,400.0",
                "label:Grassland", "label:Food: 3   Gold: 0", "label:Wheat", "label:Shields: 0", "button:CLOSE");
    }

    @Test
    void nothingIsPaintedBeforePlacementOrAfterClosing() {
        TileInfoScreen screen = new TileInfoScreen();
        screen.open(3, new String[] {"Hills"}, new String[0]);
        RecordingRender render = new RecordingRender();
        screen.paint(render);
        assertThat(render.painted).isEmpty();

        screen.place(300, 300, SCREEN_W, SCREEN_H);
        screen.close();
        screen.paint(render);
        assertThat(render.painted).isEmpty();
    }

    @Test
    void escapeAndEnterCloseTheWindow() {
        for (boolean escape : new boolean[] {true, false}) {
            TileInfoScreen screen = openAt(500, 400);

            List<UiAction> actions = screen.update(new FrameInput(0, 0, false, false, false, false, escape, !escape));

            assertThat(screen.isOpen()).isFalse();
            assertThat(actions).containsExactly(new UiAction.Closed(true));
        }
    }

    @Test
    void closeButtonClosesOnReleaseWithAClick() {
        TileInfoScreen screen = openAt(500, 400);
        int x = 500 - 128 + 232 + 5;
        int y = 400 - 54 + 10 + 5;

        screen.update(new FrameInput(x, y, true, true, false, false, false, false));
        assertThat(screen.isOpen()).as("pressing alone does not close").isTrue();
        List<UiAction> actions = screen.update(new FrameInput(x, y, false, false, true, false, false, false));

        assertThat(screen.isOpen()).isFalse();
        assertThat(actions).containsExactly(new UiAction.PlaySound(UiSound.CLICK), new UiAction.Closed(true));
    }

    @Test
    void closeButtonShowsHoverAndPressedStates() {
        TileInfoScreen screen = openAt(500, 400);
        int x = 500 - 128 + 232 + 5;
        int y = 400 - 54 + 10 + 5;
        RecordingRender render = new RecordingRender();

        screen.update(new FrameInput(x, y, true, false, false, false, false, false));
        screen.paint(render);

        assertThat(render.closeState).isEqualTo("hovered+pressed");
        render.closeState = null;
        screen.update(at(10, 10));
        screen.paint(render);
        assertThat(render.closeState).isEqualTo("idle");
    }

    @Test
    void clickOutsideClosesButClickInsideDoesNot() {
        TileInfoScreen screen = openAt(500, 400);

        screen.update(new FrameInput(500, 400, true, true, false, false, false, false));
        assertThat(screen.isOpen()).isTrue();
        screen.update(new FrameInput(500, 400, false, false, false, true, false, false));
        assertThat(screen.isOpen()).isTrue();

        List<UiAction> actions = screen.update(new FrameInput(5, 5, true, true, false, false, false, false));
        assertThat(screen.isOpen()).isFalse();
        assertThat(actions).containsExactly(new UiAction.Closed(true));
    }

    @Test
    void rightClickOutsideAlsoCloses() {
        TileInfoScreen screen = openAt(500, 400);

        screen.update(new FrameInput(5, 5, false, false, false, true, false, false));

        assertThat(screen.isOpen()).isFalse();
    }

    @Test
    void pointerDoesNothingBeforePlacementButKeysStillClose() {
        TileInfoScreen screen = new TileInfoScreen();
        screen.open(3, new String[] {"Hills"}, new String[0]);

        assertThat(screen.update(new FrameInput(5, 5, true, true, false, true, false, false))).isEmpty();
        assertThat(screen.isOpen()).isTrue();
        screen.update(new FrameInput(5, 5, false, false, false, false, true, false));
        assertThat(screen.isOpen()).isFalse();
    }

    @Test
    void closedWindowIgnoresInput() {
        TileInfoScreen screen = new TileInfoScreen();

        assertThat(screen.update(new FrameInput(5, 5, true, true, true, true, true, true))).isEmpty();
    }

    /** Рендер-свидетель: записывает, что и в каком порядке ему дали нарисовать. */
    private static final class RecordingRender implements Render {
        final List<String> painted = new ArrayList<>();
        String closeState;

        @Override
        public void begin(int width, int height) {
        }

        @Override
        public void end() {
        }

        @Override
        public void paint(Window window) {
            painted.add("window:" + window.kind());
        }

        @Override
        public void paint(Label label) {
            painted.add("label:" + label.text());
        }

        @Override
        public void paint(Button button) {
            painted.add("button:" + button.kind());
            closeState = button.hovered() ? (button.pressed() ? "hovered+pressed" : "hovered") : "idle";
        }

        @Override
        public void paint(TilePreview preview) {
            painted.add("preview:" + preview.tile() + "@" + preview.centerX() + "," + preview.centerY());
        }

        @Override
        public void paint(Menu menu) {
            painted.add("menu");
        }

        @Override
        public void paint(Notification note) {
            painted.add("note");
        }

        @Override
        public float capHeight(TextRole role) {
            return 1;
        }

        @Override
        public float textWidth(TextRole role, String text) {
            return text.length();
        }

        @Override
        public float lineHeight(TextRole role) {
            return 1;
        }

        @Override
        public void sound(UiSound sound) {
        }
    }
}
