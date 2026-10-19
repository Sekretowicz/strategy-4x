package dev.game4x.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;

import java.util.Arrays;

/**
 * Контекстное меню клетки, как в оригинале: светлая плашка у курсора, строка под курсором залита
 * оранжевым, группы строк разделены чертой. Что строка значит, знает тот, кто меню собрал: у строки
 * есть действие и число к нему.
 */
final class ContextMenu {

    static final int NONE = -1;
    private static final int ROW = 17;
    private static final int GAP = 9;
    private static final int PAD_X = 10;
    private static final int PAD_Y = 4;
    private static final Color PAPER = new Color(0.98f, 0.95f, 0.84f, 1);
    private static final Color EDGE = new Color(0.45f, 0.40f, 0.30f, 1);
    private static final Color PICKED = new Color(0.96f, 0.66f, 0.26f, 1);
    private static final Color INK = new Color(0.08f, 0.08f, 0.08f, 1);

    private final BitmapFont font;
    private final GlyphLayout layout = new GlyphLayout();
    /** Строки сверху вниз; {@code null} — черта между группами. */
    private String[] labels = new String[16];
    private int[] actions = new int[16];
    private int[] values = new int[16];
    private int count;
    private boolean open;
    private int left;
    private int top;
    private int width;

    ContextMenu(BitmapFont font) {
        this.font = font;
    }

    /** Начинает новое меню: прежние строки забыты, меню закрыто, пока не вызван {@link #open}. */
    void clear() {
        count = 0;
        open = false;
    }

    void add(String label, int action, int value) {
        if (count == labels.length) {
            labels = Arrays.copyOf(labels, count * 2);
            actions = Arrays.copyOf(actions, count * 2);
            values = Arrays.copyOf(values, count * 2);
        }
        labels[count] = label;
        actions[count] = action;
        values[count++] = value;
    }

    /** Черта между группами строк; подряд и в начале меню не ставится. */
    void separator() {
        if (count > 0 && labels[count - 1] != null) {
            add(null, NONE, 0);
        }
    }

    private int height() {
        int height = 2 * PAD_Y;
        for (int i = 0; i < count; i++) {
            height += labels[i] == null ? GAP : ROW;
        }
        return height;
    }

    /** Показывает собранное меню левым верхним углом у точки экрана, не давая ему уйти за край окна. */
    void open(int x, int yDown, int screenWidth, int screenHeight) {
        while (count > 0 && labels[count - 1] == null) {
            count--;
        }
        if (count == 0) {
            return;
        }
        width = 0;
        for (int i = 0; i < count; i++) {
            if (labels[i] != null) {
                layout.setText(font, labels[i]);
                width = Math.max(width, (int) layout.width);
            }
        }
        width += 2 * PAD_X;
        left = Math.max(0, Math.min(x, screenWidth - width));
        top = Math.max(0, Math.min(yDown, screenHeight - height()));
        open = true;
    }

    boolean isOpen() {
        return open;
    }

    /** Левый верхний угол последнего открытого меню, точки экрана (Y вниз): там встаёт окно, открытое из него. */
    int left() {
        return left;
    }

    int top() {
        return top;
    }

    void close() {
        open = false;
    }

    /** Строка под точкой экрана ({@code yDown} — от верхнего края) или {@link #NONE}. */
    int itemAt(int x, int yDown) {
        if (!open || x < left || x >= left + width) {
            return NONE;
        }
        int y = top + PAD_Y;
        for (int i = 0; i < count; i++) {
            int rowHeight = labels[i] == null ? GAP : ROW;
            if (yDown >= y && yDown < y + rowHeight) {
                return labels[i] == null ? NONE : i;
            }
            y += rowHeight;
        }
        return NONE;
    }

    int action(int item) {
        return actions[item];
    }

    int value(int item) {
        return values[item];
    }

    /** @param hover строка под курсором или {@link #NONE} */
    void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, int hover) {
        if (!open) {
            return;
        }
        int height = height();
        float bottom = screenHeight - top - height;
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(EDGE);
        shapes.rect(left - 1, bottom - 1, width + 2, height + 2);
        shapes.setColor(PAPER);
        shapes.rect(left, bottom, width, height);
        float y = screenHeight - top - PAD_Y;
        for (int i = 0; i < count; i++) {
            int rowHeight = labels[i] == null ? GAP : ROW;
            if (labels[i] == null) {
                shapes.setColor(EDGE);
                shapes.rect(left + PAD_X, y - rowHeight / 2f, width - 2 * PAD_X, 1);
            } else if (i == hover) {
                shapes.setColor(PICKED);
                shapes.rect(left + 1, y - rowHeight, width - 2, rowHeight);
            }
            y -= rowHeight;
        }
        shapes.end();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.begin();
        font.setColor(INK);
        y = screenHeight - top - PAD_Y;
        for (int i = 0; i < count; i++) {
            if (labels[i] != null) {
                font.draw(batch, labels[i], left + PAD_X, y - (ROW - font.getCapHeight()) / 2);
            }
            y -= labels[i] == null ? GAP : ROW;
        }
        font.setColor(Color.WHITE);
        batch.end();
    }
}
