package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.gui.Button;
import dev.game4x.gui.DropdownList;
import dev.game4x.gui.InfoPanel;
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
    private static final Color HUD_BACK = new Color(0.06f, 0.08f, 0.11f, 0.88f);
    private static final Color BUTTON = new Color(0.22f, 0.30f, 0.40f, 1f);
    private static final Color BUTTON_ON = new Color(0.36f, 0.52f, 0.30f, 1f);
    private static final Color ITEM_HOVER = new Color(0.30f, 0.42f, 0.56f, 1f);
    private static final Color ITEM_CURRENT = new Color(0.30f, 0.44f, 0.26f, 1f);
    private static final Color TILE_TEXT = new Color(0.85f, 0.9f, 0.85f, 1);
    private static final Color DETAILS_TEXT = new Color(0.8f, 0.86f, 0.8f, 1);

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

    private void begin2d(int screenWidth, int screenHeight) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    /**
     * Кнопка верхней панели: тень, цветная плашка (светлее под курсором, темнее и утоплена, когда нажата), подпись по центру;
     * у кнопки со своим цветом подпись с чёрной тенью.
     */
    public void toolbarButton(Button button, int screenWidth, int screenHeight) {
        Rect bounds = button.bounds();
        boolean down = button.pressed() && button.hovered();
        float[] tint = button.tint();
        Color base = tint != null ? new Color(tint[0], tint[1], tint[2], 1f) : button.highlighted() ? BUTTON_ON : BUTTON;
        if (button.pulsing()) {
            float blink = button.pulse();
            base = new Color(0.25f + 0.2f * blink, 0.55f + 0.2f * blink, 0.25f + 0.1f * blink, 1f);
        }
        float light = down ? 0.7f : button.hovered() ? 1.3f : 1f;
        float bottom = screenHeight - bounds.bottom();
        begin2d(screenWidth, screenHeight);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        // Тень под кнопкой; нажатая кнопка съезжает на неё.
        shapes.setColor(0, 0, 0, 0.5f);
        shapes.rect(bounds.x() + 2, bottom - 2, bounds.width(), bounds.height());
        shapes.setColor(Math.min(1, base.r * light), Math.min(1, base.g * light), Math.min(1, base.b * light), 1);
        shapes.rect(bounds.x() + (down ? 2 : 0), bottom - (down ? 2 : 0), bounds.width(), bounds.height());
        shapes.end();
        batch.begin();
        float left = bounds.x() + (down ? 2 : 0);
        float y = screenHeight - bounds.y() - 7 - (down ? 2 : 0);
        if (button.labelShadow()) {
            font.setColor(Color.BLACK);
            font.draw(batch, button.text(), left + 1, y - 1, bounds.width(), Align.center, false);
        }
        font.setColor(Color.WHITE);
        font.draw(batch, button.text(), left, y, bounds.width(), Align.center, false);
        batch.end();
    }

    /** Плашка со строками внизу экрана: полупрозрачная подложка и текст. */
    public void infoPanel(InfoPanel panel, int screenWidth, int screenHeight) {
        Rect bounds = panel.bounds();
        float bottom = screenHeight - bounds.bottom();
        begin2d(screenWidth, screenHeight);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(HUD_BACK);
        shapes.rect(bounds.x(), bottom, bounds.width(), bounds.height());
        shapes.end();
        batch.begin();
        List<String> lines = panel.lines();
        for (int i = 0; i < lines.size(); i++) {
            if (panel.style() == InfoPanel.Style.TILE) {
                font.setColor(TILE_TEXT);
            } else {
                font.setColor(i == 0 ? Color.WHITE : DETAILS_TEXT);
            }
            font.draw(batch, lines.get(i), bounds.x() + InfoPanel.PAD,
                    bottom + bounds.height() - InfoPanel.PAD - i * InfoPanel.LINE + 2);
        }
        font.setColor(Color.WHITE);
        batch.end();
    }

    /** Выпадающий список: тень, подложка, выделенные строки (под курсором и выбранная), цветные метки и текст по столбцам. */
    public void dropdown(DropdownList list, int screenWidth, int screenHeight) {
        Rect bounds = list.bounds();
        int rows = list.rows();
        int columns = (int) (bounds.width() / DropdownList.ITEM_W);
        float left = bounds.x();
        float top = screenHeight - bounds.y();
        List<String> items = list.items();
        begin2d(screenWidth, screenHeight);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.5f);
        shapes.rect(left + 3, top - rows * DropdownList.ITEM_H - 3, columns * DropdownList.ITEM_W,
                rows * DropdownList.ITEM_H);
        shapes.setColor(HUD_BACK.r, HUD_BACK.g, HUD_BACK.b, 0.96f);
        shapes.rect(left, top - rows * DropdownList.ITEM_H, columns * DropdownList.ITEM_W, rows * DropdownList.ITEM_H);
        float[][] swatches = list.swatches();
        for (int item = 0; item < items.size(); item++) {
            float x = left + item / rows * DropdownList.ITEM_W;
            float y = top - (item % rows + 1) * DropdownList.ITEM_H;
            if (item == list.hoveredItem() || item == list.current()) {
                shapes.setColor(item == list.hoveredItem() ? ITEM_HOVER : ITEM_CURRENT);
                shapes.rect(x + 1, y, DropdownList.ITEM_W - 2, DropdownList.ITEM_H);
            }
            if (swatches != null) {
                shapes.setColor(swatches[item][0], swatches[item][1], swatches[item][2], 1);
                shapes.rect(x + 8, y + 5, 12, 12);
            }
        }
        shapes.end();
        batch.begin();
        font.setColor(Color.WHITE);
        float textLeft = swatches != null ? 28 : 10;
        for (int item = 0; item < items.size(); item++) {
            font.draw(batch, items.get(item), left + item / rows * DropdownList.ITEM_W + textLeft,
                    top - item % rows * DropdownList.ITEM_H - 5, DropdownList.ITEM_W - textLeft - 4, Align.left, false);
        }
        batch.end();
    }
}
