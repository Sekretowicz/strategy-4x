package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.Checkbox;
import dev.game4x.gui.EspionageScreen;
import dev.game4x.gui.Label;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Row;
import dev.game4x.gui.RowKind;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.Window;

import java.util.Optional;
import java.util.function.IntFunction;

/**
 * Экран шпионажа по снимку оригинала (Play the World, {@code civ3PTW/Art/Espionage}): фон, строки держав в трёх состояниях,
 * значки посольства и шпиона, полосы, флажки и кнопки выхода. Раскладку даёт общий слой {@code gui}
 * ({@link EspionageScreen}); здесь листы, вырезки в них и цвета чернил, сняты со снимка оригинала.
 */
final class Civ3EspionagePainter implements Disposable {
    private static final int[] CIV_CELL_Y = {0, 56, 336};
    private static final int ICON_W = 24;
    private static final int ICON_H = 23;
    private static final int EMBASSY_CELL_Y = 121;
    private static final int SPY_CELL_Y = 158;
    private static final int BAR_NORMAL_Y = 195;
    private static final int BAR_SELECTED_Y = 230;
    private static final int BAR_FAINT_Y = 300;
    private static final int BOX_X = 291;
    private static final int BOX_OPEN_Y = 249;
    private static final int BOX_FAINT_Y = 283;
    private static final int BOX_HOVER_Y = 0;
    private static final int BOX_CHECKED_Y = 25;
    private static final Color INK = Color.BLACK;
    private static final Color LIGHT_INK = new Color(1f, 0.98f, 0.89f, 1);
    private static final Color FAINT_INK = new Color(0.72f, 0.70f, 0.66f, 1);
    private static final Color NAME_INK = new Color(1f, 0.96f, 0.81f, 1);

    private final Optional<Texture> background;
    private final Optional<Texture> parts;
    private final Optional<Texture> checked;
    private final Optional<Texture> exit;
    private final SpriteBatch batch;
    private final BitmapFont font;
    private LeaderArt leaders;
    private IntFunction<Color> civColor = player -> Color.GRAY;

    Civ3EspionagePainter(Optional<Civ3Install> civ3, SpriteBatch batch, BitmapFont font) {
        this.background = load(civ3, "Art/Espionage/X_ESPIONAGEbkg.pcx");
        this.parts = load(civ3, "Art/Espionage/X_ESPIONAGE PARTS.PCX");
        this.checked = load(civ3, "Art/Espionage/X_ESPIONAGE PARTS2.PCX");
        this.exit = load(civ3, "Art/X-o_ALLstates-sprite.pcx");
        this.batch = batch;
        this.font = font;
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    void bindLeaders(LeaderArt leaders) {
        this.leaders = leaders;
    }

    void setCivColor(IntFunction<Color> civColor) {
        this.civColor = civColor;
    }

    /** Есть ли листы экрана; без них он рисуется запасным видом кодом. */
    boolean hasSheets() {
        return background.isPresent() && parts.isPresent();
    }

    private void project(int width, int height) {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    void window(Window window, int width, int height) {
        Rect bounds = window.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        background.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                bounds.height()));
        batch.end();
    }

    /** Кусок листа в {@code bounds} (с верхнего края экрана; {@code height} — высота экрана). */
    private void part(Texture sheet, Rect at, int height, int cellX, int cellY, int cellW, int cellH) {
        batch.draw(sheet, at.x(), height - at.bottom(), at.width(), at.height(), cellX, cellY, cellW, cellH, false, false);
    }

    void row(Row row, int width, int height) {
        Rect bounds = row.bounds();
        float s = bounds.width() / (row.kind() == RowKind.CIV ? EspionageScreen.CIV_W : EspionageScreen.BAR_W);
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        Texture sheet = parts.get();
        if (row.kind() == RowKind.CIV) {
            int state = row.selected() ? 1 : row.hovered() ? 2 : 0;
            part(sheet, bounds, height, 2, CIV_CELL_Y[state], EspionageScreen.CIV_W, EspionageScreen.CIV_H);
            float flagSize = EspionageScreen.FLAG_H * s;
            float flagX = bounds.x() + EspionageScreen.FLAG_X * s;
            float flagTop = bounds.y() + EspionageScreen.FLAG_Y * s;
            if (leaders == null || !leaders.drawIcon(batch, row.player(), flagX, height - (flagTop + flagSize), flagSize)) {
                batch.setColor(civColor.apply(row.player()));
                batch.draw(sheet, flagX + 3 * s, height - (flagTop + flagSize), flagSize, flagSize, 10,
                        BAR_NORMAL_Y + 8, 8, 8, false, false);
                batch.setColor(Color.WHITE);
            }
            if (row.embassy()) {
                part(sheet, new Rect(bounds.x() + EspionageScreen.EMBASSY_X * s, bounds.y() + EspionageScreen.ICON_Y * s,
                        ICON_W * s, ICON_H * s), height, 1, EMBASSY_CELL_Y, ICON_W, ICON_H);
            }
            if (row.spy()) {
                part(sheet, new Rect(bounds.x() + EspionageScreen.SPY_X * s, bounds.y() + EspionageScreen.ICON_Y * s,
                        ICON_W * s, ICON_H * s), height, 1, SPY_CELL_Y, ICON_W, ICON_H);
            }
        } else {
            int cell = row.kind() == RowKind.BAR ? BAR_NORMAL_Y : row.empty() ? BAR_FAINT_Y
                    : row.selected() ? BAR_SELECTED_Y : BAR_NORMAL_Y;
            part(sheet, bounds, height, 1, cell, EspionageScreen.BAR_W, EspionageScreen.BAR_H);
        }
        batch.end();
    }

    /** Флажок: бледный — закрыт, отмеченный — оранжевый, под курсором — голубой. */
    void checkbox(Checkbox box, int width, int height) {
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        boolean hot = box.open() && (box.checked() || box.hovered());
        if (hot && checked.isPresent()) {
            part(checked.get(), box.bounds(), height, 0, box.checked() ? BOX_CHECKED_Y : BOX_HOVER_Y,
                    EspionageScreen.BOX_W, EspionageScreen.BOX_H);
        } else {
            part(parts.get(), box.bounds(), height, BOX_X, box.open() ? BOX_OPEN_Y : BOX_FAINT_Y, EspionageScreen.BOX_W,
                    EspionageScreen.BOX_H);
        }
        batch.end();
    }

    /** Согласие и крестик из {@code X-o_ALLstates-sprite.pcx}, под курсором — второе состояние. */
    void exit(Button button, int width, int height) {
        boolean ok = button.kind() == ButtonKind.EXIT_OK;
        int hover = button.hovered() ? 1 : 0;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        exit.ifPresent(texture -> part(texture, button.bounds(), height, (ok ? 1 : 21) + hover * 36, 1, ok ? 19 : 15, 19));
        batch.end();
    }

    void label(Label label, int width, int height) {
        Rect bounds = label.bounds();
        Color color = switch (label.role()) {
            case SCREEN_NAME -> NAME_INK;
            case SCREEN_TEXT -> label.dimmed() ? FAINT_INK : LIGHT_INK;
            case SCREEN_ROW -> label.hovered() ? LIGHT_INK : INK;
            default -> INK;
        };
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        project(width, height);
        batch.begin();
        float scale = font.getData().scaleX;
        font.getData().setScale(label.role() == dev.game4x.gui.TextRole.SCREEN_TITLE ? scale * 1.5f : scale);
        font.setColor(color);
        font.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(), align, false);
        font.setColor(Color.WHITE);
        font.getData().setScale(scale);
        batch.end();
    }

    @Override
    public void dispose() {
        for (Optional<Texture> texture : java.util.Arrays.asList(background, parts, checked, exit)) {
            texture.ifPresent(Texture::dispose);
        }
    }
}
