package dev.game4x.gui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TileNotesTest {

    /** Каждый символ — 5 точек, заглавные — 8. */
    private static final Render METRICS = new Render() {
        @Override public void begin(int width, int height) { }
        @Override public void end() { }
        @Override public void paint(Window window) { }
        @Override public void paint(Label label) { }
        @Override public void paint(Button button) { }
        @Override public void paint(TilePreview preview) { }
        @Override public void paint(Menu menu) { }
        @Override public void paint(Notification note) { }
        @Override public float textWidth(TextRole role, String text) { return text.length() * 5; }
        @Override public float lineHeight(TextRole role) { return 12; }
        @Override public float capHeight(TextRole role) { return 8; }
        @Override public void sound(UiSound sound) { }
    };

    @Test
    void newNoteReplacesThePreviousOneOnTheSameTile() {
        TileNotes notes = new TileNotes();
        notes.show(5, "first");
        notes.show(9, "other");
        notes.update(1);
        notes.show(5, "second");

        assertThat(notes.active()).extracting(TileNotes.Active::text).containsExactly("second", "other");
        assertThat(notes.active().get(0).alpha()).as("replaced note starts over").isEqualTo(1f);
    }

    @Test
    void noteLivesThreeSecondsAndFadesInTheLastHalfSecond() {
        TileNotes notes = new TileNotes();
        notes.show(5, "hello");

        notes.update(2.0f);
        assertThat(notes.active().get(0).alpha()).isEqualTo(1f);
        notes.update(0.75f);
        assertThat(notes.active().get(0).alpha()).isCloseTo(0.5f, within(0.001f));
        notes.update(0.24f);
        assertThat(notes.active()).hasSize(1);
        notes.update(0.02f);
        assertThat(notes.active()).isEmpty();
    }

    @Test
    void hideAndClearRemoveNotes() {
        TileNotes notes = new TileNotes();
        notes.show(1, "a");
        notes.show(2, "b");

        notes.hide(1);
        notes.update(0.001f);
        assertThat(notes.active()).extracting(TileNotes.Active::tile).containsExactly(2);
        notes.clear();
        assertThat(notes.active()).isEmpty();
    }

    @Test
    void plateIsCenteredOverTheAnchorAndSizedByTheText() {
        TileNotes notes = new TileNotes();
        notes.show(3, "hello");
        List<Rect> plates = new ArrayList<>();
        Render recorder = new Render() {
            @Override public void begin(int width, int height) { }
            @Override public void end() { }
            @Override public void paint(Window window) { }
            @Override public void paint(Label label) { }
            @Override public void paint(Button button) { }
            @Override public void paint(TilePreview preview) { }
            @Override public void paint(Menu menu) { }
            @Override public void paint(Notification note) { plates.add(note.bounds()); }
            @Override public float textWidth(TextRole role, String text) { return METRICS.textWidth(role, text); }
            @Override public float lineHeight(TextRole role) { return 12; }
            @Override public float capHeight(TextRole role) { return 8; }
            @Override public void sound(UiSound sound) { }
        };

        notes.beginFrame();
        notes.place(notes.active().get(0), 200, 100, METRICS);
        notes.place(notes.active().get(0), 700, 100, METRICS);
        notes.paint(recorder);

        // ширина 5·5 + 2·3 = 31; высота 8 + 2·2 + 3 = 15; низ плашки — на якоре.
        assertThat(plates).containsExactly(new Rect(200 - 15.5f, 100 - 15, 31, 15), new Rect(700 - 15.5f, 100 - 15, 31, 15));
        notes.beginFrame();
        plates.clear();
        notes.paint(recorder);
        assertThat(plates).as("places are forgotten each frame").isEmpty();
    }
}
