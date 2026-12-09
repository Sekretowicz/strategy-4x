package dev.game4x.renderproc;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;

/**
 * Мини-карта в правом нижнем углу для режима с собственной графикой: картинку (по точке на клетку, цвета рельефа
 * и владельца) собирает {@code Civ3Hud.setMap} в desktop при каждом снимке мира, здесь она только выводится с рамкой окна
 * камеры, а щелчок и протяжка по ней двигают камеру.
 */
public final class ProcMinimap {

    private static final int MARGIN = 12;
    private static final int MAX_W = 320;
    private static final int MAX_H = 170;
    /** Уже такого окна мини-карта на экран не лезет: она закрыла бы панели внизу. */
    private static final int MIN_SCREEN_W = 1100;

    private static float boxWidth(float mapW, float mapH) {
        return Math.min(MAX_W, MAX_H * mapW / mapH);
    }

    private static float boxHeight(float mapW, float mapH) {
        return boxWidth(mapW, mapH) * mapH / mapW;
    }

    private static boolean fits(int screenWidth) {
        return screenWidth >= MIN_SCREEN_W;
    }

    /** Мировая точка, на которую указывает курсор, или {@code null}, если он не над мини-картой. */
    public float[] target(int mouseX, int mouseY, int screenWidth, int screenHeight, float mapW, float mapH) {
        if (!fits(screenWidth)) {
            return null;
        }
        float w = boxWidth(mapW, mapH);
        float h = boxHeight(mapW, mapH);
        float x0 = screenWidth - MARGIN - w;
        float y = screenHeight - mouseY;
        if (mouseX < x0 || mouseX >= x0 + w || y < MARGIN || y >= MARGIN + h) {
            return null;
        }
        float fx = (mouseX - x0) / w;
        float fy = 1 - (y - MARGIN) / h;
        return new float[] {fx * mapW, -fy * mapH};
    }

    public void draw(ShapeRenderer shapes, SpriteBatch batch, Texture minimap, OrthographicCamera camera, int screenWidth,
              int screenHeight, float mapW, float mapH) {
        if (minimap == null || !fits(screenWidth)) {
            return;
        }
        float w = boxWidth(mapW, mapH);
        float h = boxHeight(mapW, mapH);
        float x0 = screenWidth - MARGIN - w;
        float y0 = MARGIN;
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0.04f, 0.05f, 0.08f, 0.92f);
        shapes.rect(x0 - 4, y0 - 4, w + 8, h + 8);
        shapes.end();
        batch.begin();
        batch.setColor(Color.WHITE);
        batch.draw(minimap, x0, y0, w, h);
        batch.end();
        // Окно камеры: белая рамка; на замкнутой карте она может выходить за край, тогда рисуется как есть.
        float viewW = camera.viewportWidth * camera.zoom / mapW * w;
        float viewH = camera.viewportHeight * camera.zoom / mapH * h;
        float cx = x0 + camera.position.x / mapW * w;
        float cy = y0 + h * (1 + camera.position.y / mapH);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(Color.WHITE);
        shapes.rect(Math.max(x0, cx - viewW / 2), Math.max(y0, cy - viewH / 2),
                Math.min(viewW, x0 + w - Math.max(x0, cx - viewW / 2)),
                Math.min(viewH, y0 + h - Math.max(y0, cy - viewH / 2)));
        shapes.setColor(0.5f, 0.55f, 0.65f, 1f);
        shapes.rect(x0 - 4, y0 - 4, w + 8, h + 8);
        shapes.end();
    }
}
