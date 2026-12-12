package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import dev.game4x.gui.Rect;

import java.util.function.Consumer;

/**
 * Превью клетки внутри окна GUI для рендеров на LibGDX: отдельная камера ставит середину клетки в заданную точку окна, а
 * вьюпорт обрезает рисунок прямоугольником превью (так горы и лес не вылезают за вставку). Общее для всех 2D-рендеров, чтобы не
 * повторять в каждом камеру и пересчёт точек GUI в пиксели.
 */
public final class PreviewViewport {
    private final OrthographicCamera camera = new OrthographicCamera();

    /**
     * Рисует {@code content} камерой, у которой клетка ({@code gridX}, {@code gridY}) стоит в точке
     * ({@code centerX}, {@code centerYDown}) экрана GUI, обрезая рисунок до {@code rect}. {@code content} зовётся между
     * {@code batch.begin()} и {@code batch.end()}.
     */
    public void draw(SpriteBatch batch, Projection iso, int gridX, int gridY, Rect rect, float centerX,
                     float centerYDown, int uiWidth, int uiHeight, Consumer<OrthographicCamera> content) {
        // Точки GUI: Y вниз; камера и вьюпорт LibGDX — Y вверх.
        float insetBottom = uiHeight - rect.y() - rect.height();
        float centerYUp = uiHeight - centerYDown;
        camera.setToOrtho(false, rect.width(), rect.height());
        camera.position.set(iso.worldX(gridX, gridY) + rect.x() + rect.width() / 2 - centerX,
                iso.worldY(gridX, gridY) + insetBottom + rect.height() / 2 - centerYUp, 0);
        camera.update();
        int backWidth = Gdx.graphics.getBackBufferWidth();
        int backHeight = Gdx.graphics.getBackBufferHeight();
        float scaleX = backWidth / (float) uiWidth;
        float scaleY = backHeight / (float) uiHeight;
        Gdx.gl.glViewport(Math.round(rect.x() * scaleX), Math.round(insetBottom * scaleY),
                Math.round(rect.width() * scaleX), Math.round(rect.height() * scaleY));
        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        content.accept(camera);
        batch.end();
        Gdx.gl.glViewport(0, 0, backWidth, backHeight);
    }
}
