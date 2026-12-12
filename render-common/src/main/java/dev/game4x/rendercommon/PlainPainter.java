package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import dev.game4x.gui.Menu;
import dev.game4x.gui.Notification;
import dev.game4x.gui.Rect;

import java.util.List;

/**
 * Простой вид виджетов, общий для 2D-рендеров на LibGDX: тем, что в оригинале и так нарисовано кодом (контекстное меню), листов
 * Civ3 не нужно, и оба рендера рисуют их одинаково. Общее место, чтобы не повторять один и тот же код в каждом рендере; рендеру,
 * которому нужен свой вид, достаточно не вызывать его.
 */
public final class PlainPainter {
    private static final Color PAPER = new Color(0.98f, 0.95f, 0.84f, 1);
    private static final Color EDGE = new Color(0.45f, 0.40f, 0.30f, 1);
    private static final Color PICKED = new Color(0.96f, 0.66f, 0.26f, 1);
    private static final Color INK = new Color(0.08f, 0.08f, 0.08f, 1);
    private static final Color PLATE = new Color(40 / 255f, 48 / 255f, 44 / 255f, 0.7f);

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final BitmapFont smallFont;

    /**
     * @param font      шрифт обычного текста окон ({@code TextRole.BODY})
     * @param smallFont мелкий шрифт ({@code TextRole.NOTE})
     */
    public PlainPainter(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font, BitmapFont smallFont) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        this.smallFont = smallFont;
    }

    /** Контекстное меню: светлая плашка с рамкой, строка под курсором оранжевая, черта между группами. */
    public void menu(Menu menu, int screenWidth, int screenHeight) {
        Rect bounds = menu.bounds();
        List<String> rows = menu.rows();
        float left = bounds.x();
        float width = bounds.width();
        float height = bounds.height();
        float top = bounds.y();
        float bottom = screenHeight - top - height;
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(EDGE);
        shapes.rect(left - 1, bottom - 1, width + 2, height + 2);
        shapes.setColor(PAPER);
        shapes.rect(left, bottom, width, height);
        float y = screenHeight - top - Menu.PAD_Y;
        for (int i = 0; i < rows.size(); i++) {
            int rowHeight = Menu.rowHeight(rows.get(i));
            if (rows.get(i) == null) {
                shapes.setColor(EDGE);
                shapes.rect(left + Menu.PAD_X, y - rowHeight / 2f, width - 2 * Menu.PAD_X, 1);
            } else if (i == menu.hoveredRow()) {
                shapes.setColor(PICKED);
                shapes.rect(left + 1, y - rowHeight, width - 2, rowHeight);
            }
            y -= rowHeight;
        }
        shapes.end();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.begin();
        font.setColor(INK);
        y = screenHeight - top - Menu.PAD_Y;
        for (String row : rows) {
            if (row != null) {
                font.draw(batch, row, left + Menu.PAD_X, y - (Menu.ROW - font.getCapHeight()) / 2);
            }
            y -= Menu.rowHeight(row);
        }
        font.setColor(Color.WHITE);
        batch.end();
    }

    /** Уведомление над клеткой: тёмная полупрозрачная плашка и белая строка мелким шрифтом; гаснет вместе с плашкой. */
    public void note(Notification note, int screenWidth, int screenHeight) {
        Rect bounds = note.bounds();
        float bottom = screenHeight - bounds.bottom();
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(PLATE.r, PLATE.g, PLATE.b, PLATE.a * note.alpha());
        shapes.rect(bounds.x(), bottom, bounds.width(), bounds.height());
        shapes.end();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.begin();
        smallFont.setColor(1, 1, 1, note.alpha());
        smallFont.draw(batch, note.text(), bounds.x() + Notification.PAD_X,
                bottom + Notification.PAD_Y + Notification.TEXT_LIFT + smallFont.getCapHeight());
        smallFont.setColor(Color.WHITE);
        batch.end();
    }
}
