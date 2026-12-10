package dev.game4x.desktop;

import dev.game4x.rendercommon.IsoProjection;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import dev.game4x.core.grid.GridTopology;

/**
 * Уведомления, привязанные к клетке карты, как в оригинале: тёмная полупрозрачная плашка с белой
 * строкой мелким шрифтом над клеткой — «юнит уже ходил», беспорядки в городе, праздник и всё
 * остальное, что случается в определённом месте. Уведомление висит {@link #SECONDS} и гаснет; на
 * клетке оно одно — новое заменяет прежнее.
 *
 * <p>Размер плашки на экране постоянный при любом масштабе карты.
 */
final class TileNotes {

    private static final float SECONDS = 3f;
    private static final float FADE = 0.5f;
    /** Низ плашки над серединой клетки, поля вокруг текста — в пикселях экрана и мира (Y вверх). */
    private static final float RISE = 36;
    private static final float PAD_X = 3;
    private static final float PAD_Y = 2;
    private static final Color PLATE = new Color(40 / 255f, 48 / 255f, 44 / 255f, 0.7f);

    private final BitmapFont font;
    /** Масштаб шрифта, каким его выдали (у запечённого крупнее — меньше 1): к нему возвращаемся, а не к 1. */
    private final float base;
    /** Во сколько раз крупнее экранного размера рисуются плашки: масштаб интерфейса. */
    private float uiScale = 1f;

    void setUiScale(float scale) {
        this.uiScale = scale;
    }
    private final GlyphLayout layout = new GlyphLayout();
    private int count;
    private int[] tiles = new int[4];
    private String[] texts = new String[4];
    private float[] widths = new float[4];
    /** Сколько секунд уведомлению осталось. */
    private float[] left = new float[4];

    TileNotes(BitmapFont font) {
        this.base = font.getData().scaleX;
        this.font = font;
    }

    /** Показывает уведомление над клеткой; прежнее уведомление этой клетки заменяется. */
    void show(int tile, String text) {
        int at = 0;
        while (at < count && tiles[at] != tile) {
            at++;
        }
        if (at == tiles.length) {
            tiles = java.util.Arrays.copyOf(tiles, at * 2);
            texts = java.util.Arrays.copyOf(texts, at * 2);
            widths = java.util.Arrays.copyOf(widths, at * 2);
            left = java.util.Arrays.copyOf(left, at * 2);
        }
        font.getData().setScale(base);
        layout.setText(font, text);
        tiles[at] = tile;
        texts[at] = text;
        widths[at] = layout.width;
        left[at] = SECONDS;
        count = Math.max(count, at + 1);
    }

    /** Снимает уведомление клетки, если оно есть. */
    void hide(int tile) {
        for (int at = 0; at < count; at++) {
            if (tiles[at] == tile) {
                left[at] = 0;
            }
        }
    }

    void clear() {
        count = 0;
    }

    /** Время идёт: погасшие уведомления уходят. */
    void update(float seconds) {
        int kept = 0;
        for (int at = 0; at < count; at++) {
            left[at] -= seconds;
            if (left[at] > 0) {
                tiles[kept] = tiles[at];
                texts[kept] = texts[at];
                widths[kept] = widths[at];
                left[kept++] = left[at];
            }
        }
        count = kept;
    }

    private static float snap(float value, float zoom) {
        return MathUtils.round(value / zoom) * zoom;
    }

    /** Плашки без текста; вызывать между {@code shapes.begin(Filled)} и {@code end()} при включённом смешивании. */
    void drawBoxes(ShapeRenderer shapes, OrthographicCamera camera, IsoProjection iso, GridTopology grid, float dx,
                   float dy) {
        float u = camera.zoom;
        float z = u * uiScale;
        float height = font.getCapHeight() + 2 * PAD_Y + 3;
        for (int at = 0; at < count; at++) {
            float cx = iso.worldX(grid.x(tiles[at]), grid.y(tiles[at])) + dx;
            float cy = iso.worldY(grid.x(tiles[at]), grid.y(tiles[at])) + dy;
            shapes.setColor(PLATE.r, PLATE.g, PLATE.b, PLATE.a * Math.min(1f, left[at] / FADE));
            shapes.rect(snap(cx - (widths[at] / 2 + PAD_X) * z, u), snap(cy + RISE, u), (widths[at] + 2 * PAD_X) * z,
                    height * z);
        }
    }

    /** Текст поверх плашек; вызывать между {@code batch.begin()} и {@code end()}. */
    void drawText(SpriteBatch batch, OrthographicCamera camera, IsoProjection iso, GridTopology grid, float dx,
                  float dy) {
        float u = camera.zoom;
        float z = u * uiScale;
        font.getData().setScale(z * base);
        for (int at = 0; at < count; at++) {
            float cx = iso.worldX(grid.x(tiles[at]), grid.y(tiles[at])) + dx;
            float cy = iso.worldY(grid.x(tiles[at]), grid.y(tiles[at])) + dy;
            font.setColor(1, 1, 1, Math.min(1f, left[at] / FADE));
            font.draw(batch, texts[at], snap(cx - widths[at] / 2 * z, u),
                    snap(cy + RISE, u) + (PAD_Y + 2 + font.getCapHeight() / z) * z);
        }
        font.setColor(Color.WHITE);
        font.getData().setScale(base);
    }
}
