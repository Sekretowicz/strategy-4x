package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;

import java.util.Optional;

/**
 * Сведения о клетке по правому щелчку, как в оригинале: всё окно — лист {@code Art/TileInfo.pcx} (256×173: рамка,
 * тёмная вставка с прозрачным ромбом клетки, белая панель текста), крестик — из {@code X-o_ALLstates-sprite.pcx}.
 * Клетку рисует вызывающий: базовый рельеф — до листа, сквозь его ромб ({@link #drawSheet} закрывает соседей), а
 * надстройку, улучшения и ресурс — после, в пределах вставки ({@link #inset}): горы и лес выше ромба не обрезаны.
 *
 * <p>Окно встаёт так, что ромб на нём ложится на ту клетку карты, по которой щёлкнули (так на снимке оригинала).
 * Места текста и крестика сняты со снимка оригинала 1024×768.
 */
public final class TileInfoWindow implements Disposable {

    public static final int W = 256;
    public static final int H = 173;
    /** Середина ромба клетки на листе, от левого верхнего угла. */
    private static final int DIAMOND_X = 128;
    private static final int DIAMOND_Y = 54;
    /** Тёмная вставка вокруг ромба на листе: левый край, верх, ширина, высота. */
    private static final int[] INSET = {64, 19, 128, 70};
    /** Белая панель текста: две строки, левый столбец — у края, правый — посередине своей половины. */
    private static final int TEXT_LEFT = 30;
    private static final int TEXT_RIGHT_CENTER = 145;
    private static final int[] ROW_TOP = {109, 136};
    /** Крестик: вырезка в листе кнопок (как у {@link PopupWindow}) и место на окне. */
    private static final int CLOSE_X = 232;
    private static final int CLOSE_Y = 10;
    private static final int CLOSE_W = 15;
    private static final int CLOSE_H = 19;
    private static final Color INK = new Color(0.08f, 0.07f, 0.05f, 1);

    private final Optional<Texture> sheet;
    private final Optional<Texture> buttons;
    private final BitmapFont font;
    private int tile = -1;
    /** Левый край и верх окна в точках экрана (Y вниз, как у мыши). */
    private float left;
    private float top;
    private String[] leftLines = new String[0];
    private String[] rightLines = new String[0];
    private boolean placed;

    public TileInfoWindow(Optional<Civ3Install> civ3, BitmapFont font) {
        this.sheet = civ3.flatMap(install -> install.art("Art/TileInfo.pcx")).map(Civ3TerrainRenderer::toTexture);
        this.buttons = civ3.flatMap(install -> install.art("Art/X-o_ALLstates-sprite.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
        this.font = font;
    }

    /**
     * Открывает окно о клетке; место ему даёт {@link #place}.
     *
     * @param leftLines  название рельефа и ресурс — левым столбцом
     * @param rightLines урожай — правым столбцом, по середине
     */
    public void open(int tile, String[] leftLines, String[] rightLines) {
        this.tile = tile;
        this.leftLines = leftLines.clone();
        this.rightLines = rightLines.clone();
        placed = false;
    }

    /**
     * Ставит окно на место: ромб окна — на клетку, окно — целиком на экране. Зовётся на первом кадре после
     * {@link #open}, когда камера уже на месте.
     *
     * @param tileX     середина клетки на экране, точки окна
     * @param tileYDown то же по вертикали, сверху вниз
     */
    public void place(float tileX, float tileYDown, int screenWidth, int screenHeight) {
        placed = true;
        left = Math.max(0, Math.min(Math.round(tileX - DIAMOND_X), screenWidth - W));
        top = Math.max(0, Math.min(Math.round(tileYDown - DIAMOND_Y), screenHeight - H));
    }

    public void close() {
        tile = -1;
    }

    public boolean isOpen() {
        return tile >= 0;
    }

    /** Поставлено ли окно на место после открытия. */
    public boolean placed() {
        return placed;
    }

    /** Клетка, о которой окно; -1 — окно закрыто. */
    public int tile() {
        return tile;
    }

    /** Есть ли лист окна в установке; без него окна нет. */
    public boolean available() {
        return sheet.isPresent();
    }

    public boolean contains(int x, int yDown) {
        return x >= left && x < left + W && yDown >= top && yDown < top + H;
    }

    /** Попал ли щелчок в крестик. */
    public boolean closeHit(int x, int yDown) {
        return x >= left + CLOSE_X && x < left + CLOSE_X + CLOSE_W && yDown >= top + CLOSE_Y
                && yDown < top + CLOSE_Y + CLOSE_H;
    }

    /** Тёмная вставка с ромбом в точках экрана, Y вверх: левый край, низ, ширина, высота. */
    public float[] inset(int screenHeight) {
        return new float[] {left + INSET[0], screenHeight - top - INSET[1] - INSET[3], INSET[2], INSET[3]};
    }

    /** Середина ромба клетки в точках экрана, Y вверх. */
    public float[] diamondCenter(int screenHeight) {
        return new float[] {left + DIAMOND_X, screenHeight - top - DIAMOND_Y};
    }

    /** Лист окна поверх уже нарисованного базового рельефа: вокруг ромба он закрывает соседние клетки. */
    public void drawSheet(SpriteBatch batch, int screenWidth, int screenHeight) {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.setProjectionMatrix(batch.getProjectionMatrix());
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.begin();
        batch.setColor(Color.WHITE);
        batch.draw(sheet.get(), left, screenHeight - top - H);
        batch.end();
    }

    /** Строки и крестик; {@code hover} и {@code pressed} — курсор над крестиком и зажата ли на нём кнопка мыши. */
    public void drawText(SpriteBatch batch, int screenWidth, int screenHeight, boolean hover, boolean pressed) {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.setProjectionMatrix(batch.getProjectionMatrix());
        batch.begin();
        if (buttons.isPresent()) {
            // На снимке оригинала крестик оранжевый — это второе состояние листа; нажатый — третье.
            int state = hover && pressed ? 2 : 1;
            batch.draw(buttons.get(), left + CLOSE_X, screenHeight - top - CLOSE_Y - CLOSE_H, CLOSE_W, CLOSE_H,
                    21 + state * 36, 1, CLOSE_W, CLOSE_H, false, false);
        }
        font.getData().setScale(1);
        font.setColor(INK);
        for (int i = 0; i < leftLines.length && i < ROW_TOP.length; i++) {
            font.draw(batch, leftLines[i], left + TEXT_LEFT, screenHeight - top - ROW_TOP[i], 100, Align.left, false);
        }
        for (int i = 0; i < rightLines.length && i < ROW_TOP.length; i++) {
            font.draw(batch, rightLines[i], left + TEXT_RIGHT_CENTER - 60, screenHeight - top - ROW_TOP[i], 120,
                    Align.center, false);
        }
        font.setColor(Color.WHITE);
        batch.end();
    }

    @Override
    public void dispose() {
        sheet.ifPresent(Texture::dispose);
        buttons.ifPresent(Texture::dispose);
    }
}
