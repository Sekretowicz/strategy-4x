package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.Checkbox;
import dev.game4x.gui.Label;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Row;
import dev.game4x.gui.RowKind;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.Window;

/**
 * Экран шпионажа кодом, без листов: тёмное окно, полосы строк, флажки квадратами, согласие и крестик. Раскладку даёт общий слой
 * {@code gui} (Civ3). Им рисует собственный рендер, а рендер Civ3 — когда в установке нет листов шпионажа (правило 9).
 */
public final class PlainEspionagePainter {
    private static final Color BACK = new Color(0.07f, 0.09f, 0.13f, 0.98f);
    private static final Color BAR = new Color(0.16f, 0.21f, 0.29f, 1f);
    private static final Color BAR_HOVER = new Color(0.30f, 0.38f, 0.50f, 1f);
    private static final Color BAR_SELECTED = new Color(0.20f, 0.42f, 0.60f, 1f);
    private static final Color BAR_EMPTY = new Color(0.10f, 0.13f, 0.18f, 1f);
    private static final Color EDGE = new Color(0.45f, 0.55f, 0.7f, 1f);
    private static final Color GOLD = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color MUTED = new Color(0.78f, 0.82f, 0.9f, 1f);
    private static final Color FAINT = new Color(0.42f, 0.47f, 0.55f, 1f);
    private static final Color ORANGE = new Color(1f, 0.6f, 0.2f, 1f);
    private static final Color BLUE = new Color(0.45f, 0.75f, 1f, 1f);

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    /** Цвет значка державы: номер игрока → цвет; без подсказки — серый. */
    private java.util.function.IntFunction<Color> civColor = player -> Color.GRAY;

    public PlainEspionagePainter(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
    }

    public void setCivColor(java.util.function.IntFunction<Color> civColor) {
        this.civColor = civColor;
    }

    private void begin2d(int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    public void window(Window window, int width, int height) {
        Rect bounds = window.bounds();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.55f);
        shapes.rect(0, 0, width, height);
        shapes.setColor(BACK);
        shapes.rect(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height());
        shapes.end();
    }

    public void row(Row row, int width, int height) {
        Rect bounds = row.bounds();
        float bottom = height - bounds.bottom();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(row.empty() ? BAR_EMPTY : row.selected() ? BAR_SELECTED : row.hovered() ? BAR_HOVER : BAR);
        shapes.rect(bounds.x(), bottom, bounds.width(), bounds.height());
        if (row.kind() == RowKind.CIV) {
            float side = bounds.height() * 2 / 3;
            float scale = bounds.height() / 48f;
            shapes.setColor(civColor.apply(row.player()));
            shapes.rect(bounds.x() + 6 * scale, bottom + (bounds.height() - side) / 2, side, side);
            shapes.setColor(row.embassy() ? GOLD : FAINT);
            shapes.rect(bounds.x() + 254 * scale, bottom + 14 * scale, 10 * scale, 10 * scale);
            shapes.setColor(row.spy() ? ORANGE : FAINT);
            shapes.rect(bounds.x() + 226 * scale, bottom + 14 * scale, 10 * scale, 10 * scale);
        }
        shapes.end();
    }

    public void checkbox(Checkbox box, int width, int height) {
        Rect bounds = box.bounds();
        float side = Math.min(bounds.width(), bounds.height()) - 4;
        float x = bounds.x() + 2;
        float y = height - bounds.bottom() + 2;
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(!box.open() ? FAINT : box.hovered() ? BLUE : EDGE);
        shapes.rect(x, y, side, side);
        shapes.end();
        if (box.checked()) {
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(ORANGE);
            shapes.rect(x + 4, y + 4, side - 8, side - 8);
            shapes.end();
        }
    }

    /** Согласие (зелёная галочка) и крестик; под курсором ярче. */
    public void exit(Button button, int width, int height) {
        Rect bounds = button.bounds();
        float x = bounds.x();
        float y = height - bounds.bottom();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(button.hovered() ? Color.WHITE : MUTED);
        shapes.rect(x, y, bounds.width(), bounds.height());
        if (button.kind() == ButtonKind.EXIT_OK) {
            shapes.line(x + 4, y + bounds.height() / 2, x + bounds.width() / 3, y + 4);
            shapes.line(x + bounds.width() / 3, y + 4, x + bounds.width() - 4, y + bounds.height() - 4);
        } else {
            shapes.line(x + 4, y + 4, x + bounds.width() - 4, y + bounds.height() - 4);
            shapes.line(x + 4, y + bounds.height() - 4, x + bounds.width() - 4, y + 4);
        }
        shapes.end();
    }

    public void label(Label label, int width, int height) {
        Rect bounds = label.bounds();
        Color color = switch (label.role()) {
            case SCREEN_TITLE -> GOLD;
            case SCREEN_HEADING -> GOLD;
            case SCREEN_NAME -> Color.WHITE;
            case SCREEN_ROW -> label.hovered() ? Color.WHITE : MUTED;
            case SCREEN_STATUS -> BLUE;
            default -> label.dimmed() ? FAINT : MUTED;
        };
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        begin2d(width, height);
        batch.begin();
        font.setColor(color);
        font.draw(batch, label.text(), bounds.x(), height - bounds.y(), 0, label.text().length(), bounds.width(), align,
                false, "...");
        font.setColor(Color.WHITE);
        batch.end();
    }
}
