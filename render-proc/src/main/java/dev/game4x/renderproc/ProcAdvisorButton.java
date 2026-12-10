package dev.game4x.renderproc;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;

/**
 * Кнопка «Advisors» в правом верхнем углу для режима с собственной графикой: открывает экран советников
 * ({@link ProcAdvisorScreen}). Рисует и говорит, попал ли курсор; открывает экран хозяин.
 */
public final class ProcAdvisorButton {

    private static final int MARGIN = 12;
    /** Отступ сверху: под полосой кнопок режимов, которая занимает верх окна. */
    private static final int TOP = 76;
    private static final int W = 128;
    private static final int H = 34;
    private static final Color BUTTON = new Color(0.22f, 0.30f, 0.40f, 1f);
    private static final Color KEY = new Color(1f, 0.85f, 0.4f, 1f);

    private static float left(int screenWidth) {
        return screenWidth - MARGIN - W;
    }

    private static float bottom(int screenHeight) {
        return screenHeight - TOP - H;
    }

    /** Курсор над кнопкой ({@code mouseY} от верхнего края окна). */
    public boolean contains(int mouseX, int mouseY, int screenWidth, int screenHeight) {
        float y = screenHeight - mouseY;
        return mouseX >= left(screenWidth) && mouseX < left(screenWidth) + W
                && y >= bottom(screenHeight) && y < bottom(screenHeight) + H;
    }

    public void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, int screenWidth, int screenHeight,
                     boolean hover, boolean pressed) {
        float x = left(screenWidth);
        float y = bottom(screenHeight);
        float light = pressed ? 0.7f : hover ? 1.3f : 1f;
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.5f);
        shapes.rect(x + 2, y - 2, W, H);
        shapes.setColor(Math.min(1, BUTTON.r * light), Math.min(1, BUTTON.g * light), Math.min(1, BUTTON.b * light), 1f);
        shapes.rect(x, y, W, H);
        shapes.end();
        batch.begin();
        font.setColor(Color.WHITE);
        font.draw(batch, "Advisors", x + 8, y + H / 2f + 7, W - 44, Align.left, false);
        font.setColor(KEY);
        font.draw(batch, "F1", x + W - 36, y + H / 2f + 7, 28, Align.right, false);
        batch.end();
    }
}
