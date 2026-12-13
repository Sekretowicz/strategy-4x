package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.Combo;
import dev.game4x.gui.Field;
import dev.game4x.gui.Label;
import dev.game4x.gui.Picture;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Row;
import dev.game4x.gui.RowKind;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.Toggle;
import dev.game4x.gui.Tone;
import dev.game4x.gui.TrackSlider;
import dev.game4x.gui.Window;

/**
 * Всплывающие окна кодом, без листов: пергамент с зелёной каймой, кружки и флажки, полосы списков, поля и ползунки, голова
 * советника квадратом. Раскладку даёт общий слой {@code gui} ({@code PopupScreen}). Им рисует собственный рендер, а рендер
 * Civ3 — когда нет листов окон (правило 9).
 */
public final class PlainPopupPainter {
    private static final Color PAPER = new Color(0.97f, 0.94f, 0.82f, 1);
    private static final Color FRAME = new Color(0.03f, 0.29f, 0.17f, 1);
    private static final Color ACTIVE = new Color(0.13f, 0.47f, 0.71f, 1);
    private static final Color HOVER = new Color(0.93f, 0.62f, 0.20f, 1);

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final GlyphLayout glyphs = new GlyphLayout();

    public PlainPopupPainter(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
    }

    private void begin2d(int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    private void fill(Rect b, Color color, int height) {
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(color);
        shapes.rect(b.x(), height - b.bottom(), b.width(), b.height());
        shapes.end();
    }

    private void framed(Rect b, Color inside, Color edge, int height) {
        fill(b, edge, height);
        fill(new Rect(b.x() + 2, b.y() + 2, b.width() - 4, b.height() - 4), inside, height);
    }

    /** Высота абзаца, перенесённого по ширине, как рисует {@link #label}. */
    public float paragraphHeight(String text, float width) {
        glyphs.setText(font, text, Color.WHITE, width, Align.left, true);
        return glyphs.height + font.getLineHeight() - font.getCapHeight();
    }

    public void window(Window window, int width, int height) {
        begin2d(width, height);
        framed(window.bounds(), PAPER, FRAME, height);
    }

    public void button(Button button, int width, int height) {
        begin2d(width, height);
        Rect b = button.bounds();
        framed(b, button.hovered() ? HOVER : PAPER, FRAME, height);
        batch.begin();
        font.setColor(Color.BLACK);
        font.draw(batch, button.kind() == ButtonKind.POPUP_OK ? "OK" : "X", b.x(), height - (b.y() + 2), b.width(), Align.center,
                false);
        font.setColor(Color.WHITE);
        batch.end();
    }

    public void toggle(Toggle toggle, int width, int height) {
        begin2d(width, height);
        Rect b = toggle.bounds();
        framed(b, toggle.hovered() ? HOVER : Color.WHITE, FRAME, height);
        if (toggle.on()) {
            fill(new Rect(b.x() + b.width() / 4, b.y() + b.height() / 4, b.width() / 2, b.height() / 2), ACTIVE, height);
        }
    }

    public void combo(Combo combo, int width, int height) {
        begin2d(width, height);
        Rect b = combo.bounds();
        framed(b, combo.hovered() || combo.open() ? HOVER : Color.WHITE, FRAME, height);
        batch.begin();
        font.setColor(Color.BLACK);
        font.draw(batch, "v", b.right() - 18, height - (b.y() + 4), 14, Align.center, false);
        font.setColor(Color.WHITE);
        batch.end();
    }

    public void field(Field field, int width, int height) {
        begin2d(width, height);
        framed(field.bounds(), Color.WHITE, field.focused() ? ACTIVE : field.hovered() ? HOVER : FRAME, height);
    }

    public void slider(TrackSlider slider, int width, int height) {
        begin2d(width, height);
        Rect b = slider.bounds();
        float s = b.width() / 200f;
        float middle = b.y() + b.height() / 2;
        fill(new Rect(b.x() + 6 * s, middle - s, 150 * s, 2 * s), FRAME, height);
        float knob = b.x() + 6 * s + 150 * s * slider.fraction();
        framed(new Rect(knob - 4.5f * s, middle - 9 * s, 9 * s, 18 * s), slider.dragged() ? ACTIVE : PAPER, FRAME, height);
    }

    public void row(Row row, int width, int height) {
        begin2d(width, height);
        if (row.kind() == RowKind.OPTION_BOX) {
            framed(row.bounds(), Color.WHITE, Color.BLACK, height);
        } else if (row.hovered()) {
            fill(row.bounds(), HOVER, height);
        }
    }

    public void portrait(Picture picture, int width, int height) {
        begin2d(width, height);
        Rect b = picture.bounds();
        framed(b, new Color(0.80f, 0.74f, 0.55f, 1), FRAME, height);
        String[] moods = {":)", ">:(", ":(", ":O"};
        batch.begin();
        font.setColor(Color.BLACK);
        font.draw(batch, moods[Math.max(0, Math.min(3, picture.mood()))], b.x(), height - (b.y() + b.height() / 2 - 8), b.width(),
                Align.center, false);
        font.setColor(Color.WHITE);
        batch.end();
    }

    public void label(Label label, int width, int height) {
        begin2d(width, height);
        Rect b = label.bounds();
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right : Align.left;
        batch.begin();
        font.setColor(label.tone() == Tone.LINK ? ACTIVE : Color.BLACK);
        font.draw(batch, label.text(), b.x(), height - b.y(), b.width(), align, label.wrap());
        font.setColor(Color.WHITE);
        batch.end();
    }
}
