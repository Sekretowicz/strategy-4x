package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.CityScreen;
import dev.game4x.gui.Label;
import dev.game4x.gui.Picture;
import dev.game4x.gui.PictureKind;
import dev.game4x.gui.Row;
import dev.game4x.gui.Rect;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.Tone;
import dev.game4x.gui.Window;

/**
 * Экран города кодом, без листов: тёмные полосы рамки вокруг прозрачного окна, крестик и стрелки квадратами, светлые подписи.
 * Раскладку даёт общий слой {@code gui} (Civ3). Им рисует собственный рендер, а рендер Civ3 — когда нет листов (правило 9).
 */
public final class PlainCityPainter {
    private static final Color BACK = new Color(0.06f, 0.08f, 0.12f, 0.96f);
    private static final Color PANEL = new Color(0.12f, 0.16f, 0.22f, 1f);
    private static final Color EDGE = new Color(0.45f, 0.55f, 0.7f, 1f);
    private static final Color HOVER = new Color(0.30f, 0.38f, 0.50f, 1f);

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final BitmapFont smallFont;

    public PlainCityPainter(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font, BitmapFont smallFont) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        this.smallFont = smallFont;
    }

    private void begin2d(int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    private void fill(Rect bounds, Color color, int height, boolean edge) {
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        if (edge) {
            shapes.setColor(EDGE);
            shapes.rect(bounds.x() - 1, height - bounds.bottom() - 1, bounds.width() + 2, bounds.height() + 2);
        }
        shapes.setColor(color);
        shapes.rect(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height());
        shapes.end();
    }

    /** Рамка: чёрные поля по бокам, верхняя и нижняя полосы тёмные, окно на карту между ними прозрачно. */
    public void window(Window window, int width, int height) {
        Rect bounds = window.bounds();
        float scale = bounds.width() / CityScreen.WIDTH;
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(0, 0, bounds.x(), height);
        shapes.rect(bounds.right(), 0, width - bounds.right(), height);
        shapes.setColor(BACK);
        shapes.rect(bounds.x(), height - CityScreen.WINDOW_TOP * scale, bounds.width(), CityScreen.WINDOW_TOP * scale);
        float lowest = (CityScreen.HEIGHT - CityScreen.WINDOW_BOTTOM) * scale;
        shapes.rect(bounds.x(), 0, bounds.width(), lowest);
        shapes.end();
    }

    public void button(Button button, int width, int height) {
        begin2d(width, height);
        Rect bounds = button.bounds();
        fill(bounds, button.hovered() ? HOVER : PANEL, height, true);
        String mark = button.kind() == ButtonKind.CITY_CLOSE ? "X" : button.command() < 0 ? "<" : ">";
        batch.begin();
        font.setColor(Color.WHITE);
        font.draw(batch, mark, bounds.x(), height - (bounds.y() + bounds.height() / 2 - 8), bounds.width(), Align.center, false);
        batch.end();
    }

    private java.util.function.IntFunction<Color> playerColor = player -> Color.GRAY;
    private final PlainIcons icons = new PlainIcons();

    public PlainIcons icons() {
        return icons;
    }

    private boolean region(com.badlogic.gdx.graphics.g2d.TextureRegion region, Rect at, int height, boolean faded) {
        if (region == null) {
            return false;
        }
        batch.begin();
        batch.setColor(1, 1, 1, faded ? 0.35f : 1f);
        batch.draw(region, at.x(), height - at.bottom(), at.width(), at.height());
        batch.setColor(Color.WHITE);
        batch.end();
        return true;
    }
    private static final String[] ICON_LETTERS = {"S", ":)", "$", "#", "F", "-#", "-$", "-F", "U", "$$", "♪"};

    public void setPlayerColor(java.util.function.IntFunction<Color> playerColor) {
        this.playerColor = playerColor;
    }

    /** Плашка городов: тёмная панель во всю высоту. */
    public void plaque(Picture picture, int width, int height) {
        begin2d(width, height);
        fill(picture.bounds(), PANEL, height, false);
    }

    /** Карточка города: плашка, у открытого и под курсором светлее. */
    public void card(Row row, int width, int height) {
        begin2d(width, height);
        Color color = row.hovered() && !row.emphasis() ? HOVER : row.selected() ? new Color(0.20f, 0.42f, 0.60f, 1f) : BACK;
        fill(row.bounds(), color, height, true);
    }

    public void chooserRow(Row row, int width, int height) {
        if (!row.hovered() && !row.selected()) {
            return;
        }
        begin2d(width, height);
        fill(row.bounds(), row.hovered() ? HOVER : new Color(0.20f, 0.42f, 0.60f, 1f), height, false);
    }

    public void picture(Picture picture, int width, int height) {
        begin2d(width, height);
        Rect bounds = picture.bounds();
        if (picture.kind() == PictureKind.CHOOSER_PANEL) {
            fill(bounds, BACK, height, true);
            return;
        }
        if (picture.kind() == PictureKind.CITY_PLAQUE) {
            plaque(picture, width, height);
            return;
        }
        float side = Math.min(bounds.width(), bounds.height());
        Rect at = new Rect(bounds.x(), bounds.y(), side, side);
        com.badlogic.gdx.graphics.g2d.TextureRegion art = switch (picture.kind()) {
            case CITY_ICON -> icons.city(dev.game4x.gui.CityIcon.values()[Math.max(0, Math.min(
                    dev.game4x.gui.CityIcon.values().length - 1, picture.id()))]);
            case UNIT_ICON, STANDING_UNIT -> icons.unit(picture.key());
            case BUILDING_ICON, BUILDING_LARGE -> icons.emoji(PlainIcons.BUILDING);
            case RESOURCE, LUXURY_ICON -> icons.emoji(PlainIcons.RESOURCE);
            default -> null;
        };
        if (art != null) {
            if (picture.kind() == PictureKind.UNIT_ICON || picture.kind() == PictureKind.STANDING_UNIT) {
                fill(at, playerColor.apply(picture.owner()), height, false);
            }
            if (region(art, at, height, picture.kind() == PictureKind.CITY_ICON
                    && icons.faded(dev.game4x.gui.CityIcon.values()[Math.max(0, Math.min(
                            dev.game4x.gui.CityIcon.values().length - 1, picture.id()))]))) {
                return;
            }
        }
        String letters;
        Color color;
        if (picture.kind() == PictureKind.CITY_ICON) {
            color = PANEL;
            letters = ICON_LETTERS[Math.max(0, Math.min(ICON_LETTERS.length - 1, picture.id()))];
        } else if (picture.kind() == PictureKind.UNIT_ICON) {
            color = playerColor.apply(picture.owner());
            letters = picture.key().isEmpty() ? "" : picture.key().substring(0, 1).toUpperCase();
        } else {
            color = EDGE;
            letters = picture.key().isEmpty() ? "" : picture.key().substring(0, 1).toUpperCase();
        }
        fill(at, color, height, false);
        batch.begin();
        smallFont.setColor(Color.WHITE);
        smallFont.draw(batch, letters, at.x(), height - (at.y() + side / 2 - 8), side, Align.center, false);
        smallFont.setColor(Color.WHITE);
        batch.end();
    }

    /** Ряд значков буквами-квадратами; не помещаются — внахлёст. */
    public void iconRow(dev.game4x.gui.IconRow row, int width, int height) {
        begin2d(width, height);
        Rect b = row.bounds();
        int count = row.count();
        float side = Math.min(b.height(), 20);
        float fit = count <= 1 ? row.step() : Math.min(row.step(), (b.width() - side) / (count - 1));
        for (int i = 0; i < count; i++) {
            float x = row.fromRight() ? b.right() - side - (count - 1 - i) * fit : b.x() + i * fit;
            if (!region(icons.city(row.icon()), new Rect(x, b.y(), side, side), height, false)) {
                fill(new Rect(x, b.y(), side, side), EDGE, height, false);
            }
        }
    }

    /** Ящик квадратами: занятые светлые, пустые тёмные. */
    public void iconBox(dev.game4x.gui.IconBox box, int width, int height) {
        begin2d(width, height);
        Rect b = box.bounds();
        int count = box.count();
        if (count <= 0) {
            return;
        }
        int columns = (count + 9) / 10;
        int rows = (count + columns - 1) / columns;
        float stepX = b.width() / columns;
        float stepY = b.height() / rows;
        for (int i = 0; i < count; i++) {
            Rect cell = new Rect(b.x() + i % columns * stepX + 1, b.y() + i / columns * stepY + 1, stepX - 2, stepY - 2);
            float side = Math.min(stepX, stepY) - 2;
            Rect icon = new Rect(cell.x() + (cell.width() - side) / 2, cell.y() + (cell.height() - side) / 2, side, side);
            if (!region(icons.city(i < box.stock() ? box.full() : box.empty()), icon, height, i >= box.stock())) {
                fill(cell, i < box.stock() ? EDGE : PANEL, height, false);
            }
        }
    }

    public void progress(dev.game4x.gui.ProgressBar bar, int width, int height) {
        begin2d(width, height);
        Rect b = bar.bounds();
        fill(b, PANEL, height, true);
        fill(new Rect(b.x(), b.y(), b.width() * bar.fraction(), b.height()), new Color(0.87f, 0.78f, 0.32f, 1f), height, false);
    }

    public void label(Label label, int width, int height) {
        begin2d(width, height);
        Rect bounds = label.bounds();
        boolean title = label.role() == TextRole.CITY_TITLE;
        BitmapFont used = title ? font : smallFont;
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        batch.begin();
        used.setColor(label.tone() == Tone.FAINT ? new Color(0.55f, 0.6f, 0.68f, 1) : title ? new Color(1f, 0.85f, 0.4f, 1)
                : new Color(0.82f, 0.86f, 0.92f, 1));
        used.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(), align, false);
        used.setColor(Color.WHITE);
        batch.end();
    }
}
