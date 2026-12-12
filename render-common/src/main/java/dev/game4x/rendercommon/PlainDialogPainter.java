package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.gui.Advisor;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.Icon;
import dev.game4x.gui.Label;
import dev.game4x.gui.Panel;
import dev.game4x.gui.Portrait;
import dev.game4x.gui.Rect;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.Window;

/**
 * Переговоры кодом, без листов: тёмное окно, рамки, заглушка портрета, окошко советника, значки разделов квадратами, стрелки
 * треугольниками и строки светлым по тёмному. Раскладку даёт общий слой {@code gui} (Civ3). Им рисует собственный рендер, а
 * рендер Civ3 — когда в установке нет листов переговоров (правило 9).
 */
public final class PlainDialogPainter {
    private static final Color BACK = new Color(0.05f, 0.07f, 0.10f, 0.98f);
    private static final Color PANEL = new Color(0.12f, 0.16f, 0.22f, 1f);
    private static final Color EDGE = new Color(0.45f, 0.55f, 0.7f, 1f);
    private static final Color GOLD = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color MUTED = new Color(0.65f, 0.7f, 0.78f, 1f);
    private static final Color FAINT = new Color(0.42f, 0.47f, 0.55f, 1f);
    private static final Color HOVER = new Color(0.55f, 0.75f, 1f, 1f);
    private static final Color NOTE = new Color(1f, 0.45f, 0.4f, 1f);
    private static final Color ARROW = new Color(0.9f, 0.93f, 1f, 1f);

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;

    public PlainDialogPainter(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font) {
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

    /** Окно переговоров: карта вокруг затемнена, само окно — тёмный фон. */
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

    /** Рамка внутри окна (разговор, стол, списки). */
    public void box(Panel panel, int width, int height) {
        Rect bounds = panel.bounds();
        float bottom = height - bounds.bottom();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(EDGE);
        shapes.rect(bounds.x() - 1, bottom - 1, bounds.width() + 2, bounds.height() + 2);
        shapes.setColor(PANEL);
        shapes.rect(bounds.x(), bottom, bounds.width(), bounds.height());
        shapes.end();
    }

    /** Заглушка портрета: цвет державы и её название крупно. */
    public void portrait(Portrait portrait, int width, int height) {
        Rect bounds = portrait.bounds();
        float[] tint = portrait.tint();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(tint[0], tint[1], tint[2], 1f);
        shapes.rect(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height());
        shapes.end();
        batch.begin();
        float scale = font.getData().scaleX;
        font.getData().setScale(scale * 2);
        font.setColor(Color.WHITE);
        font.draw(batch, portrait.name(), bounds.x(), height - (bounds.y() + 100 * bounds.width() / 200f), bounds.width(),
                Align.center, false);
        font.getData().setScale(scale);
        batch.end();
    }

    /** Окошко советника с замечанием (головы без листов нет). */
    public void advisor(Advisor advisor, int width, int height) {
        Rect speech = advisor.speech();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(EDGE);
        shapes.rect(speech.x() - 1, height - speech.bottom() - 1, speech.width() + 2, speech.height() + 2);
        shapes.setColor(PANEL);
        shapes.rect(speech.x(), height - speech.bottom(), speech.width(), speech.height());
        shapes.end();
        float margin = 12 * speech.width() / 207f;
        batch.begin();
        font.setColor(MUTED);
        font.draw(batch, advisor.text(), speech.x() + margin, height - (speech.y() + margin), speech.width() - 2 * margin,
                Align.left, true);
        font.setColor(Color.WHITE);
        batch.end();
    }

    /** Значок раздела: квадрат своего цвета (по номеру раздела). */
    public void icon(Icon icon, int width, int height) {
        Rect bounds = icon.bounds();
        float hue = icon.section() / 11f;
        Color color = new Color().fromHsv(hue * 360f, 0.45f, 0.85f);
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(color.r, color.g, color.b, 1f);
        float size = bounds.width() * (icon.large() ? 0.5f : 0.7f);
        shapes.rect(bounds.x() + (bounds.width() - size) / 2f, height - bounds.bottom() + (bounds.height() - size) / 2f, size,
                size);
        shapes.end();
    }

    /** Стрелка прокрутки списка: треугольник вверх или вниз. */
    public void arrow(Button button, int width, int height) {
        Rect bounds = button.bounds();
        float cx = bounds.x() + bounds.width() / 2;
        float cy = height - bounds.bottom() + bounds.height() / 2;
        float half = Math.min(bounds.width(), bounds.height()) / 3;
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(ARROW);
        if (button.kind() == ButtonKind.ARROW_UP) {
            shapes.triangle(cx - half, cy - half / 2, cx + half, cy - half / 2, cx, cy + half);
        } else {
            shapes.triangle(cx - half, cy + half / 2, cx + half, cy + half / 2, cx, cy - half);
        }
        shapes.end();
    }

    /** Строка переговоров: цвет — по роли и состоянию (под курсором, включена, блёклая). */
    public void label(Label label, int width, int height) {
        Rect bounds = label.bounds();
        Color color = switch (label.role()) {
            case DIALOG_SPEECH -> GOLD;
            case DIALOG_CHOICE -> label.hovered() ? HOVER : Color.WHITE;
            case DIALOG_LINK -> label.highlighted() ? GOLD : label.hovered() ? Color.WHITE : MUTED;
            case DIALOG_HEADING -> GOLD;
            case DIALOG_NOTE -> NOTE;
            case DIALOG_ROW -> label.dimmed() ? FAINT : label.hovered() ? HOVER : Color.WHITE;
            default -> Color.WHITE;
        };
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        begin2d(width, height);
        batch.begin();
        font.setColor(color);
        if (label.wrap()) {
            font.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(), align, true);
        } else {
            font.draw(batch, label.text(), bounds.x(), height - bounds.y(), 0, label.text().length(), bounds.width(), align,
                    false, "...");
        }
        font.setColor(Color.WHITE);
        batch.end();
    }
}
