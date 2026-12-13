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
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.CityScreen;
import dev.game4x.gui.Label;
import dev.game4x.gui.Rect;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.Tone;
import dev.game4x.gui.Window;

import java.util.Optional;

/**
 * Экран города на листах оригинала ({@code Art/city screen}): рамка тремя полосами, крестик, стрелки к соседним городам и
 * подписи шапки. Раскладку и ввод ведёт общий слой {@code gui} ({@link CityScreen}); здесь листы, вырезки в них и чернила.
 */
final class Civ3CityPainter implements Disposable {
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);
    private static final int ARROW_STEP_X = 43;
    private static final int ARROW_STEP_Y = 48;

    private final Optional<Texture> background;
    private final Optional<Texture> close;
    private final Optional<Texture> arrows;
    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final BitmapFont smallFont;

    Civ3CityPainter(Optional<Civ3Install> civ3, SpriteBatch batch, ShapeRenderer shapes, BitmapFont font,
                    BitmapFont smallFont) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        this.smallFont = smallFont;
        background = load(civ3, "Art/city screen/background.pcx");
        close = load(civ3, "Art/city screen/XandView.pcx");
        arrows = load(civ3, "Art/city screen/cityMgmtButtons.pcx");
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли рамка экрана города; без неё город открывается прямо на карте, а экран рисуется запасным видом. */
    boolean hasSheets() {
        return background.isPresent();
    }

    private void project(int width, int height) {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** Рамка: верх у верха окна, низ у низа, между ними прозрачное окно на карту; по бокам — чёрные поля. */
    void window(Window window, int width, int height) {
        Rect bounds = window.bounds();
        float scale = bounds.width() / CityScreen.WIDTH;
        Gdx.gl.glDisable(GL20.GL_BLEND);
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(0, 0, bounds.x(), height);
        shapes.rect(bounds.right(), 0, width - bounds.right(), height);
        shapes.end();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        Texture frame = background.get();
        int anchor = CityScreen.ANCHOR_Y;
        int bottom = CityScreen.WINDOW_BOTTOM;
        float top = height - anchor * scale;
        float lowEdge = (CityScreen.HEIGHT - bottom) * scale;
        batch.draw(frame, bounds.x(), top, bounds.width(), anchor * scale, 0, 0, CityScreen.WIDTH, anchor, false, false);
        batch.draw(frame, bounds.x(), lowEdge, bounds.width(), top - lowEdge, 0, anchor, CityScreen.WIDTH, bottom - anchor,
                false, false);
        batch.draw(frame, bounds.x(), 0, bounds.width(), lowEdge, 0, bottom, CityScreen.WIDTH, CityScreen.HEIGHT - bottom,
                false, false);
        batch.end();
    }

    void button(Button button, int width, int height) {
        Rect bounds = button.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        if (button.kind() == ButtonKind.CITY_CLOSE) {
            int state = button.hovered() && button.pressed() ? 2 : button.hovered() ? 1 : 0;
            close.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                    bounds.height(), state * 37, 45, 37, 44, false, false));
        } else {
            int arrow = button.command() < 0 ? 0 : 1;
            int state = button.hovered() ? (button.pressed() ? 2 : 1) : 0;
            arrows.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                    bounds.height(), 1 + arrow * ARROW_STEP_X, 1 + state * ARROW_STEP_Y, 42, 47, false, false));
        }
        batch.end();
    }

    void label(Label label, int width, int height) {
        Rect bounds = label.bounds();
        boolean title = label.role() == TextRole.CITY_TITLE;
        BitmapFont used = title ? font : smallFont;
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        project(width, height);
        batch.begin();
        float scale = used.getData().scaleX;
        used.getData().setScale(title ? scale * 1.35f : scale);
        used.setColor(label.tone() == Tone.FAINT ? FAINT_INK : INK);
        used.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(), align, false);
        used.setColor(Color.WHITE);
        used.getData().setScale(scale);
        batch.end();
    }

    @Override
    public void dispose() {
        background.ifPresent(Texture::dispose);
        close.ifPresent(Texture::dispose);
        arrows.ifPresent(Texture::dispose);
    }
}
