package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.Combo;
import dev.game4x.gui.Field;
import dev.game4x.gui.Label;
import dev.game4x.gui.Picture;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Row;
import dev.game4x.gui.RowKind;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.Toggle;
import dev.game4x.gui.TrackSlider;
import dev.game4x.gui.Tone;
import dev.game4x.gui.Window;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Всплывающие окна оригинала на листах: пергамент и кайма ({@code PopUpandMenuBackground}, {@code popupborders}), кнопки
 * согласия и отказа, кружки пунктов и флажки, полосы выпадающих списков, головы советников. Раскладку и ввод ведёт общий слой
 * {@code gui} ({@code PopupScreen}); здесь листы, вырезки в них и чернила.
 */
final class Civ3PopupPainter implements Disposable {
    private static final int[] FRAME_X = {251, 313, 375};
    private static final int[] FRAME_Y = {1, 46, 91};
    private static final int FRAME_W = 61;
    private static final int FRAME_H = 44;
    private static final int BORDER = 4;
    private static final int PORTRAIT_CELL = 150;
    private static final int PORTRAIT_TOP = 42;
    private static final int PORTRAIT_SHOWN = 108;
    private static final int COMBO_W = 200;
    private static final int COMBO_H = 24;
    private static final int COMBO_PIECE = 84;
    private static final int COMBO_BUTTON_W = 19;
    private static final int COMBO_BUTTON_H = 20;
    private static final String[] PORTRAITS = {"DOMESTIC", "TRADE", "MILITARY", "FOREIGN", "CULTURE", "SCIENCE"};
    private static final Color INK = Color.BLACK;
    private static final Color ACTIVE = new Color(0.13f, 0.47f, 0.71f, 1);
    private static final Color PAPER = new Color(0.97f, 0.94f, 0.82f, 1);
    private static final Color FRAME = new Color(0.03f, 0.29f, 0.17f, 1);
    private static final Color OPTION_HOVER = new Color(0.93f, 0.62f, 0.20f, 1);

    private final Optional<Civ3Install> civ3;
    private final Optional<Texture> borders;
    private final Optional<Texture> paper;
    private final Optional<Texture> buttons;
    private final Optional<Texture> radios;
    private final Optional<Texture> checks;
    private final Optional<Texture> comboBar;
    private final Optional<Texture> comboButton;
    @SuppressWarnings("unchecked")
    private final Optional<Texture>[] portraits = new Optional[PORTRAITS.length];
    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final BitmapFont titleFont;
    private final boolean ownsTitleFont;

    Civ3PopupPainter(Optional<Civ3Install> civ3, SpriteBatch batch, ShapeRenderer shapes, BitmapFont font) {
        this.civ3 = civ3;
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        borders = load("Art/popupborders.pcx");
        paper = load("Art/PopUpandMenuBackground.pcx");
        buttons = load("Art/X-o_ALLstates-sprite.pcx");
        radios = load("Art/buttonsFINAL.pcx");
        checks = load("Art/3checkboxes-USE.pcx");
        comboBar = load("Art/interface/comboTopBar.pcx");
        comboButton = load("Art/interface/comboButtons.pcx");
        BitmapFont title = null;
        for (String file : dev.game4x.rendercommon.Fonts.FILES) {
            if (Files.isRegularFile(Path.of(file))) {
                FreeTypeFontGenerator generator = new FreeTypeFontGenerator(Gdx.files.absolute(file));
                FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
                parameter.size = 23;
                title = generator.generateFont(parameter);
                generator.dispose();
                break;
            }
        }
        ownsTitleFont = title != null;
        titleFont = ownsTitleFont ? title : font;
    }

    private Optional<Texture> load(String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли листы окон; без них окно рисуется запасным видом кодом. */
    boolean hasSheets() {
        return borders.isPresent();
    }

    private void project(int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** Пергамент на всё окно и кайма по краю: углы как есть, стороны повторами. */
    void window(Window window, int width, int height) {
        Rect b = window.bounds();
        float s = b.width() / Math.max(1, window.variant());
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        tile(borders.get(), paper.isPresent() ? paper.get() : null, b, s, height);
        batch.end();
    }

    private void tile(Texture frame, Texture parchment, Rect b, float s, int height) {
        float w = b.width() / s;
        float h = b.height() / s;
        if (parchment != null) {
            part(parchment, 0, 0, parchment.getWidth(), parchment.getHeight(), 0, 0, w, h, b, s, height);
        } else {
            part(frame, FRAME_X[1], FRAME_Y[1], FRAME_W, FRAME_H, 0, 0, w, h, b, s, height);
        }
        int right = FRAME_X[2] + FRAME_W - BORDER;
        int bottom = FRAME_Y[2] + FRAME_H - BORDER;
        part(frame, FRAME_X[1], FRAME_Y[0], FRAME_W, BORDER, 0, 0, w, BORDER, b, s, height);
        part(frame, FRAME_X[1], bottom, FRAME_W, BORDER, 0, h - BORDER, w, BORDER, b, s, height);
        part(frame, FRAME_X[0], FRAME_Y[1], BORDER, FRAME_H, 0, 0, BORDER, h, b, s, height);
        part(frame, right, FRAME_Y[1], BORDER, FRAME_H, w - BORDER, 0, BORDER, h, b, s, height);
        part(frame, FRAME_X[0], FRAME_Y[0], BORDER, BORDER, 0, 0, BORDER, BORDER, b, s, height);
        part(frame, right, FRAME_Y[0], BORDER, BORDER, w - BORDER, 0, BORDER, BORDER, b, s, height);
        part(frame, FRAME_X[0], bottom, BORDER, BORDER, 0, h - BORDER, BORDER, BORDER, b, s, height);
        part(frame, right, bottom, BORDER, BORDER, w - BORDER, h - BORDER, BORDER, BORDER, b, s, height);
    }

    /** Заполняет область окна (в точках листа от его угла) повторами вырезки, обрезая последние. */
    private void part(Texture texture, int sourceX, int sourceY, int sourceW, int sourceH, float x, float y, float width,
                      float height, Rect b, float s, int screenHeight) {
        for (float dy = 0; dy < height; dy += sourceH) {
            int partH = (int) Math.min(sourceH, height - dy);
            for (float dx = 0; dx < width; dx += sourceW) {
                int partW = (int) Math.min(sourceW, width - dx);
                batch.draw(texture, b.x() + (x + dx) * s, screenHeight - (b.y() + (y + dy + partH) * s), partW * s, partH * s,
                        sourceX, sourceY, partW, partH, false, false);
            }
        }
    }

    void button(Button button, int width, int height) {
        Rect b = button.bounds();
        boolean ok = button.kind() == ButtonKind.POPUP_OK;
        int state = button.hovered() ? (button.pressed() ? 2 : 1) : 0;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        buttons.ifPresent(texture -> batch.draw(texture, b.x(), height - b.bottom(), b.width(), b.height(),
                (ok ? 1 : 21) + state * 36, 1, ok ? 19 : 15, 19, false, false));
        batch.end();
    }

    void toggle(Toggle toggle, int width, int height) {
        Rect b = toggle.bounds();
        int state = toggle.on() ? 2 : toggle.hovered() ? 1 : 0;
        Optional<Texture> sheet = toggle.radio() ? radios : checks;
        int size = toggle.radio() ? 20 : 15;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        sheet.ifPresent(texture -> batch.draw(texture, b.x(), height - b.bottom(), b.width(), b.height(),
                1 + state * (size + 1), 1, size, size, false, false));
        batch.end();
    }

    void combo(Combo combo, int width, int height) {
        Rect b = combo.bounds();
        float s = b.width() / COMBO_W;
        int state = combo.open() ? 2 : combo.hovered() ? 1 : 0;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        comboBar.ifPresent(texture -> {
            float middle = COMBO_W - 2 * COMBO_PIECE;
            for (float dx = 0; dx < middle; dx += COMBO_PIECE) {
                int part = (int) Math.min(COMBO_PIECE, middle - dx);
                batch.draw(texture, b.x() + (COMBO_PIECE + dx) * s, height - b.bottom(), part * s, COMBO_H * s, 86, 0, part,
                        COMBO_H, false, false);
            }
            batch.draw(texture, b.x(), height - b.bottom(), COMBO_PIECE * s, COMBO_H * s, 1, 0, COMBO_PIECE, COMBO_H,
                    false, false);
            batch.draw(texture, b.x() + (COMBO_W - COMBO_PIECE) * s, height - b.bottom(), COMBO_PIECE * s, COMBO_H * s, 171,
                    0, COMBO_PIECE, COMBO_H, false, false);
        });
        comboButton.ifPresent(texture -> batch.draw(texture, b.x() + (COMBO_W - COMBO_BUTTON_W - 2) * s,
                height - (b.y() + (2 + COMBO_BUTTON_H) * s), COMBO_BUTTON_W * s, COMBO_BUTTON_H * s,
                1 + state * (COMBO_BUTTON_W + 1), 1, COMBO_BUTTON_W, COMBO_BUTTON_H, false, false));
        batch.end();
    }

    void field(Field field, int width, int height) {
        Rect b = field.bounds();
        project(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(field.focused() ? ACTIVE : field.hovered() ? OPTION_HOVER : FRAME);
        shapes.rect(b.x(), height - b.bottom() - 1, b.width(), b.height() + 1);
        shapes.setColor(Color.WHITE);
        shapes.rect(b.x() + 1, height - b.bottom(), b.width() - 2, b.height() - 2);
        shapes.end();
    }

    void slider(TrackSlider slider, int width, int height) {
        Rect b = slider.bounds();
        float s = b.width() / COMBO_W;
        float middle = height - (b.y() + b.height() / 2);
        float left = b.x();
        float track = (156 - 6) * s;
        float knob = left + 6 * s + track * slider.fraction();
        project(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(FRAME);
        shapes.rect(left + 6 * s, middle - 1 * s, track, 2 * s);
        shapes.rect(knob - 4.5f * s, middle - 9 * s, 9 * s, 18 * s);
        shapes.setColor(slider.dragged() ? ACTIVE : slider.hovered() ? OPTION_HOVER : PAPER);
        shapes.rect(knob - 3.5f * s, middle - 8 * s, 7 * s, 16 * s);
        shapes.end();
    }

    void row(Row row, int width, int height) {
        Rect b = row.bounds();
        project(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        if (row.kind() == RowKind.OPTION_BOX) {
            shapes.setColor(Color.BLACK);
            shapes.rect(b.x(), height - b.bottom(), b.width(), b.height());
            shapes.setColor(Color.WHITE);
            shapes.rect(b.x() + 1, height - b.bottom() + 1, b.width() - 2, b.height() - 2);
        } else if (row.hovered()) {
            shapes.setColor(OPTION_HOVER);
            shapes.rect(b.x() + 1, height - b.bottom(), b.width() - 2, b.height());
        }
        shapes.end();
    }

    void portrait(Picture picture, int width, int height) {
        Rect b = picture.bounds();
        int advisor = Math.max(0, Math.min(PORTRAITS.length - 1, picture.id()));
        if (portraits[advisor] == null) {
            portraits[advisor] = load("Art/SmallHeads/popup" + PORTRAITS[advisor] + ".pcx");
        }
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        portraits[advisor].ifPresent(texture -> {
            int row = Math.max(0, Math.min(picture.era(), (texture.getHeight() - PORTRAIT_TOP - PORTRAIT_SHOWN) / PORTRAIT_CELL));
            batch.draw(texture, b.x(), height - b.bottom(), b.width(), b.height(), picture.mood() * PORTRAIT_CELL,
                    PORTRAIT_TOP + row * PORTRAIT_CELL, PORTRAIT_CELL, PORTRAIT_SHOWN, false, false);
        });
        batch.end();
    }

    void label(Label label, int width, int height) {
        Rect b = label.bounds();
        boolean title = label.role() == TextRole.POPUP_TITLE;
        BitmapFont used = title ? titleFont : font;
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right : Align.left;
        project(width, height);
        batch.begin();
        used.setColor(label.tone() == Tone.LINK ? ACTIVE : INK);
        used.draw(batch, label.text(), b.x(), height - b.y(), b.width(), align, label.wrap());
        used.setColor(Color.WHITE);
        batch.end();
    }

    /** Подпись высоты абзаца для раскладки: перенос по ширине, как рисует {@link #label}. */
    float paragraphHeight(String text, float width) {
        com.badlogic.gdx.graphics.g2d.GlyphLayout glyphs = new com.badlogic.gdx.graphics.g2d.GlyphLayout();
        glyphs.setText(font, text, Color.WHITE, width, Align.left, true);
        return glyphs.height + font.getLineHeight() - font.getCapHeight();
    }

    @Override
    public void dispose() {
        for (Optional<Texture> texture : java.util.Arrays.asList(borders, paper, buttons, radios, checks, comboBar, comboButton)) {
            texture.ifPresent(Texture::dispose);
        }
        for (Optional<Texture> portrait : portraits) {
            if (portrait != null) {
                portrait.ifPresent(Texture::dispose);
            }
        }
        if (ownsTitleFont) {
            titleFont.dispose();
        }
    }
}
