package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Cursor;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.civ3.Civ3Install;

import java.nio.ByteBuffer;
import java.util.Optional;

/**
 * Указание цели обстрела и бомбёжки, как в оригинале: клетки, до которых стрелок достаёт, обведены тонкой
 * красной рамкой (её рисует код), клетка под курсором — тонким ромбом из листа {@code cursor.pcx} (первый в
 * ряду ромбов, слева от толстого; выбор пользователя), а сам указатель мыши — бомба над клеткой с целью и знак запрета над клеткой без цели.
 *
 * <p>Места в листе сняты с файла: ромбы в клетках 128×64 сетки с линиями через 129 точек (тонкий — 126×60 с 2,222, толстый — с 132,222,
 * красный — с 261,222); указатели — верхний ряд клеток 32×32 через 33 точки (знак запрета — шестая, прицел — седьмая, бомба —
 * восьмая).
 */
public final class StrikeOverlay implements Disposable {

    private static final String SHEET = "cursor.pcx";
    private static final int TILE_WIDTH = 128;
    private static final int TILE_HEIGHT = 64;
    /**
     * Сам ромб в клетке листа чуть меньше клетки карты (126×60 против 128×64) и рисуется как есть, посередине
     * клетки: на снимке оригинала рамка под курсором того же размера и с тем же рисунком линии (две тёмные
     * полоски со светлой между ними) — замер по снимку пользователя.
     */
    private static final int DIAMOND_Y = 222;
    private static final int DIAMOND_WIDTH = 126;
    private static final int DIAMOND_HEIGHT = 60;
    private static final int HOVER_X = 2;
    /** Цвет линии сетки — со снимка оригинала. */
    private static final Color REACH = new Color(196 / 255f, 24 / 255f, 16 / 255f, 1);
    private static final int POINTER = 32;
    private static final int POINTER_Y = 1;
    private static final int FORBIDDEN_X = 166;
    private static final int BOMB_X = 232;
    /** Прицел — седьмая клетка ряда: им указывают базу для перелёта. */
    private static final int CROSSHAIR_X = 199;

    /** Указатели мыши: обычный, бомба (есть цель удара), запрет (клетка не годится), прицел (годная база). */
    public static final int ARROW = 0;
    public static final int BOMB = 1;
    public static final int FORBIDDEN = 2;
    public static final int CROSSHAIR = 3;
    /** Стрелка с книгой: под курсором то, о чём есть статья цивилопедии (самой цивилопедии пока нет). */
    public static final int PEDIA = 4;
    private static final int PEDIA_X = 430;

    /** Какой указатель мыши сейчас стоит: 0 — обычный, 1 — бомба, 2 — запрет. */
    private int shown;
    private Texture sheet;
    private Cursor bomb;
    private Cursor forbidden;
    private Cursor crosshair;
    private Cursor pedia;

    public StrikeOverlay(Optional<Civ3Install> civ3) {
        Optional<RgbaImage> image = civ3.flatMap(install -> install.art(SHEET));
        if (image.isPresent() && image.get().width() >= HOVER_X + DIAMOND_WIDTH
                && image.get().height() >= DIAMOND_Y + DIAMOND_HEIGHT) {
            sheet = Civ3TerrainRenderer.toTexture(image.get());
            bomb = pointer(image.get(), BOMB_X, POINTER / 2);
            forbidden = pointer(image.get(), FORBIDDEN_X, POINTER / 2);
            crosshair = pointer(image.get(), CROSSHAIR_X, POINTER / 2);
            // У стрелки острие в левом верхнем углу ячейки.
            pedia = pointer(image.get(), PEDIA_X, 1);
        }
    }

    /** @param hot точка указателя от левого верхнего угла ячейки, по обеим осям */
    private static Cursor pointer(RgbaImage image, int left, int hot) {
        Pixmap pixmap = new Pixmap(POINTER, POINTER, Pixmap.Format.RGBA8888);
        ByteBuffer pixels = pixmap.getPixels();
        for (int y = 0; y < POINTER; y++) {
            for (int x = 0; x < POINTER; x++) {
                int argb = image.argb()[(POINTER_Y + y) * image.width() + left + x];
                pixels.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
            }
        }
        pixels.flip();
        try {
            return Gdx.graphics.newCursor(pixmap, hot, hot);
        } catch (RuntimeException e) {
            // Без своего указателя останется системный: рамки клеток всё равно видны.
            return null;
        } finally {
            pixmap.dispose();
        }
    }

    public boolean available() {
        return sheet != null;
    }

    /**
     * Красная рамка клетки, до которой стрелок достаёт; {@code x}, {@code y} — середина клетки. Вызывать между
     * {@code shapes.begin(Line)} и {@code end()}. Рамку рисует код линией в одну точку: красный ромб листа
     * толщиной в четыре точки, а на снимке оригинала линия сетки — в одну (замер по снимку пользователя), так
     * что оригинал для сетки этот спрайт как есть не рисует.
     */
    public void drawReach(ShapeRenderer shapes, float x, float y) {
        shapes.setColor(REACH);
        float w = TILE_WIDTH / 2f;
        float h = TILE_HEIGHT / 2f;
        shapes.line(x - w, y, x, y + h);
        shapes.line(x, y + h, x + w, y);
        shapes.line(x + w, y, x, y - h);
        shapes.line(x, y - h, x - w, y);
    }

    /** Тонкий ромб клетки под курсором. */
    public void drawHover(SpriteBatch batch, float x, float y) {
        diamond(batch, x, y, HOVER_X);
    }

    private void diamond(SpriteBatch batch, float x, float y, int left) {
        if (sheet != null) {
            batch.draw(sheet, x - DIAMOND_WIDTH / 2f, y - DIAMOND_HEIGHT / 2f, DIAMOND_WIDTH, DIAMOND_HEIGHT, left,
                    DIAMOND_Y, DIAMOND_WIDTH, DIAMOND_HEIGHT, false, false);
        }
    }

    /**
     * Указатель мыши картинкой посреди клетки — для проверки по кадру: настоящий указатель в снимок не попадает.
     *
     * @param pointer {@link #BOMB}, {@link #FORBIDDEN} или {@link #CROSSHAIR}
     */
    public void drawPointer(SpriteBatch batch, float x, float y, int pointer) {
        if (sheet != null && pointer != ARROW) {
            batch.draw(sheet, x - POINTER / 2f, y - POINTER / 2f, POINTER, POINTER,
                    pointer == BOMB ? BOMB_X : pointer == CROSSHAIR ? CROSSHAIR_X : FORBIDDEN_X,
                    POINTER_Y, POINTER, POINTER, false, false);
        }
    }

    /**
     * Ставит указатель мыши: {@link #BOMB} над целью удара, {@link #CROSSHAIR} над годной базой,
     * {@link #FORBIDDEN} над клеткой, которая не годится; {@link #ARROW} возвращает обычный.
     */
    public void point(int wanted) {
        if (wanted == shown) {
            return;
        }
        shown = wanted;
        Cursor cursor = wanted == BOMB ? bomb : wanted == FORBIDDEN ? forbidden : wanted == CROSSHAIR ? crosshair
                : wanted == PEDIA ? pedia : null;
        if (cursor != null) {
            Gdx.graphics.setCursor(cursor);
        } else {
            Gdx.graphics.setSystemCursor(Cursor.SystemCursor.Arrow);
        }
    }

    @Override
    public void dispose() {
        if (sheet != null) {
            sheet.dispose();
        }
        if (bomb != null) {
            bomb.dispose();
        }
        if (crosshair != null) {
            crosshair.dispose();
        }
        if (forbidden != null) {
            forbidden.dispose();
        }
    }
}
