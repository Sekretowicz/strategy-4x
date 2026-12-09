package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Flic;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.GridTopology;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Курсор оригинала — белый овал с четырьмя стрелками, которые бегут по кругу: ролик
 * {@code Art/Animations/Cursor/Cursor.flc} (30 кадров, одно направление). Он лежит под выбранным
 * юнитом, а когда игрок прокладывает путь приказом «идти к клетке», — ещё и на клетке-цели, с числом
 * ходов внутри (число рисует код); от юнита к цели идёт тонкая красная линия через середины клеток.
 */
public final class PathOverlay implements Disposable {

    private static final String CURSOR_FLIC = "Art/Animations/Cursor/Cursor.flc";
    private static final Color LINE = new Color(0.95f, 0.08f, 0.05f, 1);

    /** Лист кадров курсора: кадры в ряд слева направо. */
    private Texture cursor;
    private int frameWidth;
    private int frameHeight;
    private int frames = 1;
    private float frameSeconds = 1;
    /** Сдвиг левого нижнего угла кадра от середины клетки, в мировых координатах (Y вверх). */
    private float left;
    private float bottom;
    private final IsoProjection iso;

    public PathOverlay(Optional<Civ3Install> civ3, IsoProjection iso) {
        this.iso = iso;
        Optional<Path> file = civ3.flatMap(install -> install.searchRoots().stream()
                .map(root -> root.resolve(CURSOR_FLIC)).filter(Files::isRegularFile).findFirst());
        if (file.isPresent()) {
            try {
                Civ3Flic flic = Civ3Flic.read(file.get());
                cursor = Civ3TerrainRenderer.toTexture(flic.baseSheet());
                frameWidth = flic.width();
                frameHeight = flic.height();
                frames = flic.framesPerDirection();
                frameSeconds = flic.frameMillis() / 1000f;
                left = flic.offsetLeft() - flic.canvasWidth() / 2f;
                bottom = flic.canvasHeight() / 2f - flic.offsetTop() - flic.height();
            } catch (RuntimeException e) {
                // Нечитаемый ролик — не повод падать: выбранного юнита отметит простой овал.
                Gdx.app.error("cursor", "Cannot load " + file.get() + ": " + e.getMessage());
            }
        }
    }

    /** Есть ли ролик курсора; без него выбранного юнита отмечает овал, который рисует код. */
    public boolean available() {
        return cursor != null;
    }

    /**
     * Курсор посередине клетки; вызывать между {@code batch.begin()} и {@code end()}.
     *
     * @param seconds время от запуска: по нему стрелки бегут по кругу
     */
    public void drawCursor(SpriteBatch batch, float x, float y, float seconds) {
        if (cursor != null) {
            int frame = Math.floorMod((int) (seconds / frameSeconds), frames);
            batch.draw(cursor, x + left, y + bottom, frameWidth, frameHeight, frame * frameWidth, 0, frameWidth,
                    frameHeight, false, false);
        }
    }

    /** Сдвиг между соседними клетками на экране: на замкнутом мире — короткой дорогой через край. */
    private static float wrapped(float delta, boolean wraps, float size) {
        if (wraps && Math.abs(delta) > size / 2) {
            return delta - Math.signum(delta) * size;
        }
        return delta;
    }

    /**
     * Линия пути; вызывать между {@code shapes.begin(Line)} и {@code end()}.
     *
     * @param path номера клеток, первая — где стоит юнит
     * @param end  куда записать середину последней клетки: {@code {x, y}} уже со сдвигом
     */
    public void drawLine(ShapeRenderer shapes, GridTopology grid, int[] path, float dx, float dy, float mapWidth,
                  float mapHeight, float[] end) {
        float x = iso.worldX(grid.x(path[0]), grid.y(path[0])) + dx;
        float y = iso.worldY(grid.x(path[0]), grid.y(path[0])) + dy;
        shapes.setColor(LINE);
        for (int i = 1; i < path.length; i++) {
            float nextX = x + wrapped(iso.worldX(grid.x(path[i]), grid.y(path[i]))
                    - iso.worldX(grid.x(path[i - 1]), grid.y(path[i - 1])), grid.wrapsX(), mapWidth);
            float nextY = y + wrapped(iso.worldY(grid.x(path[i]), grid.y(path[i]))
                    - iso.worldY(grid.x(path[i - 1]), grid.y(path[i - 1])), grid.wrapsY(), mapHeight);
            shapes.line(x, y, nextX, nextY);
            x = nextX;
            y = nextY;
        }
        end[0] = x;
        end[1] = y;
    }

    /** Курсор с числом ходов посередине клетки-цели; вызывать между {@code batch.begin()} и {@code end()}. */
    public void drawTurns(SpriteBatch batch, BitmapFont font, float x, float y, int turns, float seconds) {
        drawCursor(batch, x, y, seconds);
        String text = Integer.toString(turns);
        float width = 60;
        font.setColor(Color.BLACK);
        font.draw(batch, text, x - width / 2 + 1, y + font.getCapHeight() / 2 - 1, width, Align.center, false);
        font.setColor(Color.WHITE);
        font.draw(batch, text, x - width / 2, y + font.getCapHeight() / 2, width, Align.center, false);
    }

    @Override
    public void dispose() {
        if (cursor != null) {
            cursor.dispose();
        }
    }
}
