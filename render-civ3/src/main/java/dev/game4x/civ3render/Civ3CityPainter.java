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
import dev.game4x.gui.Picture;
import dev.game4x.gui.Row;
import dev.game4x.gui.RowKind;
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
    /** Вырезки значков в листе {@code CityIcons.pcx} по {@code CityIcon}: x, y, ширина, высота. */
    private static final int[][] CITY_ICONS = {{39, 3, 16, 28}, {382, 9, 13, 15}, {66, 4, 25, 24}, {132, 9, 16, 18},
            {192, 8, 20, 19}, {163, 9, 16, 18}, {97, 4, 25, 24}, {221, 10, 22, 16}, {536, 10, 15, 15}, {746, 3, 29, 27},
            {567, 8, 14, 16}, {256, 10, 15, 16}, {285, 9, 19, 17}, {599, 9, 13, 15}};
    private static final Color BUILD_INK = new Color(0.10f, 0.20f, 0.60f, 1);
    private static final Color CARD = new Color(1f, 0.98f, 0.90f, 0.45f);
    private static final Color CARD_EDGE = new Color(0.55f, 0.45f, 0.30f, 0.8f);
    private static final Color PAPER = new Color(0.93f, 0.87f, 0.72f, 1);
    private static final Color SEAM_DARK = new Color(0.42f, 0.33f, 0.20f, 1);
    private static final Color SEAM_LIGHT = new Color(0.98f, 0.94f, 0.82f, 1);
    private static final Color ROW_HOVER = new Color(0.80f, 0.66f, 0.38f, 0.8f);
    private static final Color ROW_CURRENT = new Color(0.80f, 0.70f, 0.45f, 0.45f);
    private static final Color CELL = new Color(0.62f, 0.52f, 0.36f, 0.55f);
    private static final int ARROW_STEP_X = 43;
    private static final int ARROW_STEP_Y = 48;

    private final Optional<Texture> background;
    private final Optional<Texture> close;
    private final Optional<Texture> arrows;
    private final Optional<Texture> icons;
    private final Optional<Texture> paper;
    private final Optional<Texture> queueBox;
    private final Optional<Texture> productButton;
    private final Optional<Texture> governButton;
    private final Optional<Texture> hurryButton;
    private final Optional<Texture> luxuryIcons;
    private CitizenHeads heads;
    private BuildingIcons buildingIcons;
    private Civ3UnitRenderer units;
    private java.util.function.IntFunction<Color> playerColor = player -> Color.GRAY;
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
        icons = load(civ3, "Art/city screen/CityIcons.pcx");
        paper = load(civ3, "Art/PopUpandMenuBackground.pcx");
        queueBox = load(civ3, "Art/city screen/ProductionQueueBox.pcx");
        productButton = load(civ3, "Art/city screen/ProdButton.pcx");
        governButton = load(civ3, "Art/city screen/govern.pcx");
        hurryButton = load(civ3, "Art/city screen/HurryButton.pcx");
        luxuryIcons = load(civ3, "Art/city screen/luxuryicons_small.pcx");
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

    void bind(CitizenHeads heads, BuildingIcons buildingIcons, Civ3UnitRenderer units,
              java.util.function.IntFunction<Color> playerColor) {
        this.heads = heads;
        this.buildingIcons = buildingIcons;
        this.units = units;
        this.playerColor = playerColor;
    }

    private void fill(float x, float y, float w, float h, Color color, int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(color);
        shapes.rect(x, y, w, h);
        shapes.end();
    }

    /** Плашка городов: пергамент листа всплывающих окон повторами (без листа — ровная заливка) и швы у рамки. */
    void plaque(Picture picture, int width, int height) {
        Rect bounds = picture.bounds();
        float scale = bounds.width() > 0 && bounds.height() > 0 ? 1 : 1;
        if (paper.isPresent()) {
            project(width, height);
            batch.begin();
            batch.setColor(Color.WHITE);
            Texture texture = paper.get();
            for (float y = 0; y < bounds.height(); y += texture.getHeight()) {
                int partH = (int) Math.min(texture.getHeight(), bounds.height() - y);
                for (float x = 0; x < bounds.width(); x += texture.getWidth()) {
                    int partW = (int) Math.min(texture.getWidth(), bounds.width() - x);
                    batch.draw(texture, bounds.x() + x, height - (bounds.y() + y + partH), partW, partH, 0, 0, partW, partH,
                            false, false);
                }
            }
            batch.end();
        } else {
            fill(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height(), PAPER, width, height);
        }
        float seam = Math.max(1, bounds.width() > 0 ? 1 : 1);
        fill(bounds.x(), height - (CityScreen.WINDOW_TOP - 2), bounds.width(), seam, SEAM_DARK, width, height);
        fill(bounds.x(), height - (CityScreen.WINDOW_TOP - 1), bounds.width(), seam, SEAM_LIGHT, width, height);
        fill(bounds.right() - 2, 0, seam, height, SEAM_DARK, width, height);
        fill(bounds.right() - 1, 0, seam, height, SEAM_LIGHT, width, height);
    }

    /** Карточка города: кайма и подложка, у открытого и под курсором темнее; под курсором над производством — оно одно. */
    /** Строка списка «что строить»: под курсором и текущая подсвечены. */
    void chooserRow(Row row, int width, int height) {
        if (!row.hovered() && !row.selected()) {
            return;
        }
        Rect b = row.bounds();
        fill(b.x(), height - b.bottom(), b.width(), b.height(), row.hovered() ? ROW_HOVER : ROW_CURRENT, width, height);
    }

    void card(Row row, int width, int height) {
        Rect b = row.bounds();
        float y = height - b.bottom();
        float inset = b.width() > 0 ? 1 : 1;
        fill(b.x(), y, b.width(), b.height(), CARD_EDGE, width, height);
        fill(b.x() + inset, y + inset, b.width() - 2 * inset, b.height() - 2 * inset, PAPER, width, height);
        boolean whole = row.hovered() && !row.emphasis();
        fill(b.x() + inset, y + inset, b.width() - 2 * inset, b.height() - 2 * inset,
                whole ? ROW_HOVER : row.selected() ? ROW_CURRENT : CARD, width, height);
        float buildW = 132f / 216f * b.width();
        if (row.emphasis()) {
            fill(b.right() - buildW - 12, y + inset, buildW + 11, b.height() * 37 / 60f, ROW_HOVER, width, height);
        }
        fill(b.right() - buildW - 13, y + 5, 1, b.height() * 37 / 60f, CELL, width, height);
    }

    private void drawIcon(int[] source, float x, float yTop, float h, int height) {
        float w = h * source[2] / source[3];
        icons.ifPresent(texture -> batch.draw(texture, x, height - (yTop + h), w, h, source[0], source[1], source[2], source[3],
                false, false));
    }

    /** Ряд значков: слева направо или от правого края; не помещаются — внахлёст. */
    void iconRow(dev.game4x.gui.IconRow row, int width, int height) {
        Rect b = row.bounds();
        int[] source = CITY_ICONS[row.icon().ordinal()];
        float h = b.height();
        float w = h * source[2] / source[3];
        int count = row.count();
        if (count <= 0) {
            return;
        }
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        float fit = count <= 1 ? row.step() : Math.min(row.step(), (b.width() - w) / (count - 1));
        for (int i = 0; i < count; i++) {
            float x = row.fromRight() ? b.right() - w - (count - 1 - i) * fit : b.x() + i * fit;
            drawIcon(source, x, b.y(), h, height);
        }
        batch.end();
    }

    /** Ящик: десять рядов, столбцов сколько нужно; занятые места — значок, остальные — бледный двойник. */
    void iconBox(dev.game4x.gui.IconBox box, int width, int height) {
        Rect b = box.bounds();
        int count = box.count();
        if (count <= 0) {
            return;
        }
        int columns = (count + 9) / 10;
        int rows = (count + columns - 1) / columns;
        float stepX = b.width() / columns;
        float stepY = b.height() / rows;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        for (int i = 0; i < count; i++) {
            int[] source = CITY_ICONS[(i < box.stock() ? box.full() : box.empty()).ordinal()];
            drawIcon(source, b.x() + i % columns * stepX + (stepX - source[2]) / 2,
                    b.y() + i / columns * stepY + (stepY - source[3]) / 2, source[3], height);
        }
        batch.end();
    }

    /** Заливка шкалы культуры: доля накопленного от порога следующего расширения границ. */
    void progress(dev.game4x.gui.ProgressBar bar, int width, int height) {
        Rect b = bar.bounds();
        fill(b.x(), height - b.bottom(), b.width() * bar.fraction(), b.height(), new Color(222 / 255f, 198 / 255f, 82 / 255f, 1),
                width, height);
    }

    void picture(Picture picture, int width, int height) {
        Rect bounds = picture.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        switch (picture.kind()) {
            case CITY_ICON -> {
                int[] source = CITY_ICONS[picture.id()];
                float h = bounds.height();
                icons.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), h * source[2] / source[3],
                        h, source[0], source[1], source[2], source[3], false, false));
            }
            case UNIT_ICON -> {
                if (units != null) {
                    units.drawIcon(batch, font, picture.key(), bounds.x(), height - bounds.bottom(), bounds.height(),
                            playerColor.apply(picture.owner()));
                }
            }
            case BUILDING_ICON -> {
                if (buildingIcons != null && heads != null) {
                    buildingIcons.draw(batch, picture.key(), picture.era(), heads.culture(picture.owner()), bounds.x(),
                            height - bounds.bottom(), bounds.height());
                }
            }
            case CHOOSER_PANEL -> {
                if (queueBox.isPresent()) {
                    batch.draw(queueBox.get(), bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height());
                } else {
                    batch.end();
                    fill(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height(), PAPER, width, height);
                    batch.begin();
                }
            }
            case LUXURY_ICON -> luxuryIcons.ifPresent(texture -> {
                int cell = picture.id();
                if ((cell + 1) * 22 <= texture.getWidth()) {
                    batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height(), cell * 22 + 1, 1,
                            20, 20, false, false);
                }
            });
            case STANDING_UNIT -> {
                if (units != null && !units.drawStanding(batch, picture.key(), picture.owner(),
                        bounds.x() + bounds.width() / 2, height - (bounds.y() + 24), playerColor.apply(picture.owner()))) {
                    units.drawIcon(batch, font, picture.key(), bounds.x(), height - bounds.bottom(), bounds.height(),
                            playerColor.apply(picture.owner()));
                }
            }
            case BUILDING_LARGE -> {
                if (buildingIcons != null && heads != null && !buildingIcons.drawLarge(batch, picture.key(), picture.era(),
                        heads.culture(picture.owner()), bounds.x(), height - bounds.bottom(), bounds.width() / 50f)) {
                    buildingIcons.draw(batch, picture.key(), picture.era(), heads.culture(picture.owner()), bounds.x() + 9,
                            height - (bounds.y() + 36), 32);
                }
            }
            case LED -> {
                if (units != null) {
                    units.drawLedState(batch, picture.id(), bounds.x(), height - bounds.bottom(), bounds.width() / 2);
                }
            }
            case HEALTH_BAR -> {
                batch.end();
                float step = Math.min(5, 20f / Math.max(1, picture.index()));
                float h = picture.index() * step + 1;
                float bottom = height - bounds.bottom();
                fill(bounds.x(), bottom, 4, h, new Color(0, 0, 0, 0.8f), width, height);
                Color c = picture.id() * 3 > picture.index() * 2 ? new Color(0.2f, 0.85f, 0.2f, 1)
                        : picture.id() * 3 > picture.index() ? new Color(0.95f, 0.85f, 0.15f, 1) : new Color(0.9f, 0.2f, 0.15f, 1);
                for (int point = 0; point < picture.id(); point++) {
                    fill(bounds.x() + 1, bottom + 1 + point * step, 2, step - 1, c, width, height);
                }
                batch.begin();
            }
            default -> {
            }
        }
        batch.end();
    }

    void button(Button button, int width, int height) {
        Rect bounds = button.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        if (button.kind() == ButtonKind.CITY_PRODUCTION) {
            int state = button.highlighted() ? 2 : button.hovered() ? 1 : 0;
            productButton.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                    bounds.height(), state * 116, 0, 116, 95, false, false));
        } else if (button.kind() == ButtonKind.CITY_ACTION) {
            Optional<Texture> sheet = button.command() == 0 ? governButton : hurryButton;
            int state = button.hovered() ? 1 : 0;
            sheet.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                    bounds.height(), 1 + state * 29, 0, 28, 28, false, false));
        } else if (button.kind() == ButtonKind.CITY_CLOSE) {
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
        used.setColor(label.tone() == Tone.FAINT ? FAINT_INK : label.tone() == Tone.LINK ? BUILD_INK
                : label.tone() == Tone.BLACK ? Color.BLACK : label.tone() == Tone.ALERT ? Color.RED : INK);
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
        icons.ifPresent(Texture::dispose);
        paper.ifPresent(Texture::dispose);
        productButton.ifPresent(Texture::dispose);
        queueBox.ifPresent(Texture::dispose);
        governButton.ifPresent(Texture::dispose);
        hurryButton.ifPresent(Texture::dispose);
        luxuryIcons.ifPresent(Texture::dispose);
    }
}
