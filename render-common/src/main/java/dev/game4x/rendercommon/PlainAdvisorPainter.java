package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.gui.AdvisorFace;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.Label;
import dev.game4x.gui.Picture;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Row;
import dev.game4x.gui.Slider;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.Tone;
import dev.game4x.gui.Window;

import java.util.function.IntFunction;

/**
 * Экраны советников кодом, без листов: тёмное окно, головы-закладки квадратами с номером, голова советника квадратом с
 * репликой, значки буквами, ползунки линиями. Раскладку даёт общий слой {@code gui} (Civ3). Им рисует собственный рендер, а
 * рендер Civ3 — когда в установке нет листов советников (правило 9).
 */
public final class PlainAdvisorPainter {
    private static final Color BACK = new Color(0.06f, 0.08f, 0.12f, 1f);
    private static final Color PANEL = new Color(0.12f, 0.16f, 0.22f, 1f);
    private static final Color EDGE = new Color(0.45f, 0.55f, 0.7f, 1f);
    private static final Color HOVER = new Color(0.30f, 0.38f, 0.50f, 0.6f);
    private static final Color TAB_ON = new Color(0.20f, 0.42f, 0.60f, 1f);
    private static final String[] LETTERS = {"D", "T", "M", "F", "C", "S"};
    private static final String[] CITY_LETTERS = {"S", ":)", "$", "#", "F", "-#", "-$", "-F", "U", "$$"};

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private IntFunction<Color> playerColor = player -> Color.GRAY;
    private final PlainIcons icons = new PlainIcons();

    public PlainIcons icons() {
        return icons;
    }

    /** Рисует картинку в квадрат {@code at}, если она есть. */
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

    public PlainAdvisorPainter(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font, BitmapFont smallFont) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        this.smallFont = smallFont;
    }

    public void setPlayerColor(IntFunction<Color> playerColor) {
        this.playerColor = playerColor;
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

    public void window(Window window, int width, int height) {
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(0, 0, width, height);
        shapes.end();
        fill(window.bounds(), BACK, height, false);
    }

    private void text(BitmapFont used, String value, Rect bounds, int align, Color color, int height) {
        batch.begin();
        used.setColor(color);
        used.draw(batch, value, bounds.x(), height - bounds.y(), 0, value.length(), bounds.width(), align, false, "...");
        used.setColor(Color.WHITE);
        batch.end();
    }

    public void button(Button button, int width, int height) {
        begin2d(width, height);
        Rect bounds = button.bounds();
        if (button.kind() == ButtonKind.ERA_STEP) {
            fill(bounds, button.hovered() ? HOVER : PANEL, height, true);
            text(smallFont, (button.command() == 0 ? "< " : "") + button.text() + (button.command() == 0 ? "" : " >"),
                    new Rect(bounds.x(), bounds.y() + 9, bounds.width(), 16), Align.center, Color.WHITE, height);
            return;
        }
        if (button.kind() == ButtonKind.ADVISOR_TAB) {
            fill(bounds, button.highlighted() ? TAB_ON : button.hovered() ? HOVER : PANEL, height, true);
            Rect glyph = new Rect(bounds.x() + bounds.width() * 0.2f, bounds.y() + bounds.height() * 0.2f, bounds.width() * 0.6f,
                    bounds.height() * 0.6f);
            if (!region(icons.advisor(button.command()), glyph, height, false)) {
                text(font, LETTERS[Math.max(0, Math.min(5, button.command()))], new Rect(bounds.x(),
                        bounds.y() + bounds.height() / 2 - 8, bounds.width(), 20), Align.center, Color.WHITE, height);
            }
        } else {
            fill(bounds, button.hovered() ? HOVER : PANEL, height, true);
            text(font, "X", new Rect(bounds.x(), bounds.y() + 6, bounds.width(), 20), Align.center, Color.WHITE, height);
        }
    }

    public void face(AdvisorFace face, int width, int height) {
        begin2d(width, height);
        Rect head = face.bounds();
        fill(head, PANEL, height, true);
        String[] moods = {":)", ":|", ":(", ":O"};
        text(font, moods[Math.max(0, Math.min(3, face.mood()))], new Rect(head.x(), head.y() + head.height() / 2 - 10,
                head.width(), 24), Align.center, Color.WHITE, height);
        fill(face.speech(), PANEL, height, true);
        Rect box = face.speech();
        batch.begin();
        smallFont.setColor(Color.WHITE);
        smallFont.draw(batch, face.remark(), box.x() + 10, height - (box.y() + 10), box.width() - 20, Align.left, true);
        smallFont.setColor(Color.WHITE);
        batch.end();
    }

    private static Color ink(Tone tone) {
        return switch (tone) {
            case BLACK -> Color.WHITE;
            case GOOD -> new Color(0.5f, 0.9f, 0.5f, 1);
            case BAD -> new Color(1f, 0.55f, 0.4f, 1);
            case RED -> new Color(0.93f, 0.42f, 0.38f, 1);
            case BLUE -> new Color(0.6f, 0.55f, 1f, 1);
            case TEAL -> new Color(0.25f, 0.8f, 0.75f, 1);
            case GREEN -> new Color(0.4f, 0.85f, 0.4f, 1);
            case GREY -> new Color(0.7f, 0.7f, 0.66f, 1);
            case YELLOW -> new Color(0.85f, 0.8f, 0.4f, 1);
            case PLAYER -> new Color(0.82f, 0.86f, 0.92f, 1);
            case FAINT -> new Color(0.5f, 0.55f, 0.62f, 1);
            case LINK -> new Color(0.55f, 0.75f, 1f, 1);
            case PURPLE -> new Color(0.85f, 0.6f, 0.95f, 1);
            case GOLD -> new Color(1f, 0.85f, 0.4f, 1);
            case ALERT -> new Color(1f, 0.35f, 0.3f, 1);
            case TECH -> new Color(0.6f, 0.7f, 1f, 1);
            case QUEUE -> new Color(0.3f, 0.9f, 1f, 1);
            case ORANGE -> new Color(1f, 0.6f, 0.2f, 1);
            default -> new Color(0.82f, 0.86f, 0.92f, 1);
        };
    }

    public void label(Label label, int width, int height) {
        begin2d(width, height);
        boolean title = label.role() == TextRole.SCREEN_TITLE;
        BitmapFont used = label.role() == TextRole.ADVISOR ? smallFont : font;
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        text(used, label.text(), label.bounds(), align, title ? new Color(1f, 0.85f, 0.4f, 1) : ink(label.tone()), height);
    }

    public void row(Row row, int width, int height) {
        begin2d(width, height);
        Rect bounds = row.bounds();
        fill(bounds, row.hovered() ? HOVER : new Color(0.09f, 0.12f, 0.17f, 1f), height, false);
    }

    public void picture(Picture picture, int width, int height) {
        begin2d(width, height);
        Rect bounds = picture.bounds();
        Color color = switch (picture.kind()) {
            case TECH, PEDIA, OPTIONAL_SIGN -> picture.kind() == dev.game4x.gui.PictureKind.OPTIONAL_SIGN
                    ? new Color(0.9f, 0.7f, 0.2f, 1f) : new Color(0.5f, 0.6f, 0.8f, 1f);
            case RESOURCE -> new Color(0.55f, 0.45f, 0.25f, 1f);
            case UNIT_ICON -> playerColor.apply(picture.owner());
            case CITIZEN -> new Color(0.85f, 0.7f, 0.55f, 1f);
            default -> EDGE;
        };
        if (picture.kind() == dev.game4x.gui.PictureKind.SELECT_RING) {
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(new Color(playerColor.apply(picture.owner())).mul(0.6f, 0.6f, 0.6f, 1));
            shapes.circle(bounds.x() + bounds.width() / 2, height - bounds.bottom() + bounds.height() / 2, bounds.width() / 2, 64);
            shapes.end();
            return;
        }
        if (picture.kind() == dev.game4x.gui.PictureKind.LEADER_HEAD) {
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(playerColor.apply(picture.owner()));
            shapes.circle(bounds.x() + bounds.width() / 2, height - bounds.bottom() + bounds.height() / 2, bounds.width() / 2 - 4, 48);
            shapes.end();
            text(font, picture.key().isEmpty() ? "?" : picture.key().substring(0, 1),
                    new Rect(bounds.x(), bounds.y() + bounds.height() / 2 - 14, bounds.width(), 28), Align.center, Color.WHITE, height);
            return;
        }
        if (picture.kind() == dev.game4x.gui.PictureKind.FOREIGN_PANEL) {
            fill(bounds, PANEL, height, true);
            return;
        }
        if (picture.kind() == dev.game4x.gui.PictureKind.METER) {
            fill(bounds, new Color(0.04f, 0.06f, 0.09f, 1f), height, true);
            return;
        }
        if (picture.kind() == dev.game4x.gui.PictureKind.ARROW_DOT) {
            fill(new Rect(bounds.x(), bounds.y() + 5, bounds.width(), 3), EDGE, height, false);
            return;
        }
        float side = Math.min(bounds.width(), bounds.height()) * (picture.kind() == dev.game4x.gui.PictureKind.CITY_ICON ? 1f : 0.7f);
        Rect at = new Rect(bounds.x(), bounds.y() + bounds.height() - side, side, side);
        fill(at, picture.kind() == dev.game4x.gui.PictureKind.CITY_ICON ? PANEL : color, height, false);
        com.badlogic.gdx.graphics.g2d.TextureRegion art = switch (picture.kind()) {
            case CITY_ICON -> icons.city(dev.game4x.gui.CityIcon.values()[Math.max(0, Math.min(
                    dev.game4x.gui.CityIcon.values().length - 1, picture.id()))]);
            case UNIT_ICON -> icons.unit(picture.key());
            case PEDIA -> picture.fallback().isEmpty() ? icons.emoji(PlainIcons.BUILDING) : icons.unit(picture.fallback());
            case TECH -> icons.emoji(PlainIcons.TECH);
            case RESOURCE, LUXURY_ICON -> icons.emoji(PlainIcons.RESOURCE);
            case BUILDING_ICON, BUILDING_LARGE -> icons.emoji(PlainIcons.BUILDING);
            default -> null;
        };
        if (art != null) {
            boolean unit = picture.kind() == dev.game4x.gui.PictureKind.UNIT_ICON
                    || picture.kind() == dev.game4x.gui.PictureKind.PEDIA && !picture.fallback().isEmpty();
            if (unit) {
                // Под значком юнита — цвет владельца, как у маркера на карте.
                fill(at, playerColor.apply(picture.owner()), height, false);
            }
            if (region(art, at, height, false)) {
                return;
            }
        }
        String letters = switch (picture.kind()) {
            case CITY_ICON -> CITY_LETTERS[Math.max(0, Math.min(CITY_LETTERS.length - 1, picture.id()))];
            case UNIT_ICON -> picture.key().isEmpty() ? "" : picture.key().substring(0, 1).toUpperCase();
            case TECH -> picture.key().isEmpty() ? "" : picture.key().substring(0, 1).toUpperCase();
            case PEDIA -> picture.fallback().isEmpty() ? "" : picture.fallback().substring(0, 1).toUpperCase();
            default -> "";
        };
        if (!letters.isEmpty()) {
            text(smallFont, letters, new Rect(at.x(), at.y() + side / 2 - 8, side, 16), Align.center, Color.WHITE, height);
        }
    }

    public void tooltip(dev.game4x.gui.Tooltip tip, int width, int height) {
        begin2d(width, height);
        Rect bounds = tip.bounds();
        fill(bounds, Color.WHITE, height, true);
        text(smallFont, tip.text(), new Rect(bounds.x() + 4, bounds.y() - 1, bounds.width(), bounds.height()), Align.left,
                Color.BLACK, height);
    }

    private static final Color[] BOX_STATE = {new Color(0.20f, 0.30f, 0.22f, 1f), new Color(0.12f, 0.35f, 0.40f, 1f),
            new Color(0.20f, 0.26f, 0.38f, 1f), new Color(0.12f, 0.15f, 0.20f, 1f)};

    /** Рамка технологии: цвет по состоянию (известна, изучается, можно изучать, закрыта). */
    public void techBox(dev.game4x.gui.TechBox box, int width, int height) {
        begin2d(width, height);
        fill(box.bounds(), BOX_STATE[Math.max(0, Math.min(3, box.state()))], height, true);
    }

    private static final Color CROSSHAIR = new Color(0.25f, 0.90f, 0.85f, 1f);
    private static final Color BAR_TRACK = new Color(0.62f, 0.64f, 0.52f, 1f);
    private static final Color BAR_THUMB = new Color(0.16f, 0.36f, 0.24f, 1f);

    /** Точки юнитов на мини-карте (цвет владельца) и перекрестье на клетке юнита под курсором. */
    public void overlay(dev.game4x.gui.MapOverlay overlay, int width, int height) {
        begin2d(width, height);
        Rect bounds = overlay.bounds();
        float top = height - bounds.bottom();
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (int i = 0; i < overlay.count(); i++) {
            shapes.setColor(playerColor.apply(overlay.owner(i)));
            shapes.rect(bounds.x() + overlay.x(i) * bounds.width() - 1.5f, top + (1 - overlay.y(i)) * bounds.height() - 1.5f, 3, 3);
        }
        if (overlay.crossX() >= 0) {
            float x = bounds.x() + overlay.crossX() * bounds.width();
            float y = top + (1 - overlay.crossY()) * bounds.height();
            shapes.setColor(CROSSHAIR);
            shapes.rect(bounds.x(), y - 0.5f, bounds.width(), 1);
            shapes.rect(x - 0.5f, top, 1, bounds.height());
        }
        shapes.end();
    }

    /** Полоса прокрутки строки: дорожка, ползунок и стрелки по краям. */
    public void scrollBar(dev.game4x.gui.ScrollBar bar, int width, int height) {
        begin2d(width, height);
        Rect bounds = bar.bounds();
        float top = height - bounds.bottom();
        float end = bar.endWidth() * bounds.width() / 300f;
        float track = bounds.width() - 2 * end;
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(BAR_TRACK);
        shapes.rect(bounds.x(), top, bounds.width(), bounds.height());
        shapes.setColor(BAR_THUMB);
        shapes.rect(bounds.x() + end + bar.start() * bounds.width(), top + 1, bar.length() * bounds.width(), bounds.height() - 2);
        float mid = top + bounds.height() / 2;
        shapes.triangle(bounds.x() + 2, mid, bounds.x() + end - 3, top + bounds.height() - 1, bounds.x() + end - 3, top + 1);
        shapes.triangle(bounds.x() + bounds.width() - 2, mid, bounds.x() + bounds.width() - end + 3, top + 1,
                bounds.x() + bounds.width() - end + 3, top + bounds.height() - 1);
        shapes.end();
    }

    private static final Color ORANGE_LINE = new Color(0.93f, 0.50f, 0.25f, 1);
    private static final Color[][] LINE_COLORS = {{new Color(0.93f, 0.42f, 0.38f, 1), new Color(0.47f, 0.42f, 0.85f, 1),
            new Color(0.25f, 0.62f, 0.58f, 1), new Color(0.25f, 0.65f, 0.25f, 1), ORANGE_LINE,
            new Color(0.62f, 0.62f, 0.58f, 1)}, {new Color(0.47f, 0.42f, 0.85f, 1), new Color(0.72f, 0.68f, 0.36f, 1),
            ORANGE_LINE}};

    /** Линия соглашения или образец линии; пунктир — штрихами по восемь точек через четыре. */
    public void segment(dev.game4x.gui.Segment segment, int width, int height) {
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(LINE_COLORS[Math.max(0, Math.min(1, segment.tab()))][Math.max(0,
                Math.min(LINE_COLORS[Math.max(0, Math.min(1, segment.tab()))].length - 1, segment.row()))]);
        float x1 = segment.x1();
        float y1 = height - segment.y1();
        float x2 = segment.x2();
        float y2 = height - segment.y2();
        if (!segment.dashed()) {
            shapes.rectLine(x1, y1, x2, y2, 2.5f);
        } else {
            float length = (float) Math.hypot(x2 - x1, y2 - y1);
            for (float at = 0; at < length; at += 12) {
                float from = at / length;
                float to = Math.min(length, at + 8) / length;
                shapes.rectLine(x1 + (x2 - x1) * from, y1 + (y2 - y1) * from, x1 + (x2 - x1) * to, y1 + (y2 - y1) * to, 2.5f);
            }
        }
        shapes.end();
    }

    /** Флажок панели внешнего советника: квадрат, отмеченный — залит. */
    public void checkbox(dev.game4x.gui.Checkbox box, int width, int height) {
        begin2d(width, height);
        Rect bounds = box.bounds();
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(box.hovered() ? Color.WHITE : EDGE);
        shapes.rect(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height());
        shapes.end();
        if (box.checked()) {
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(ORANGE_LINE);
            shapes.rect(bounds.x() + 3, height - bounds.bottom() + 3, bounds.width() - 6, bounds.height() - 6);
            shapes.end();
        }
    }

    public void slider(Slider slider, int width, int height) {
        begin2d(width, height);
        Rect bounds = slider.bounds();
        float y = height - (bounds.y() + 17);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(EDGE);
        shapes.rect(bounds.x(), y - 1, bounds.width(), 2);
        shapes.setColor(slider.science() ? new Color(0.5f, 0.9f, 1f, 1f) : new Color(1f, 0.85f, 0.4f, 1f));
        float knob = bounds.x() + bounds.width() * slider.percent() / 100f;
        shapes.rect(knob - 5, y - 8, 10, 16);
        shapes.end();
        text(smallFont, "-", new Rect(bounds.x() - 10, bounds.y() + 24, 10, 16), Align.center,
                slider.sign() < 0 ? Color.WHITE : ink(Tone.FAINT), height);
        text(smallFont, "+", new Rect(bounds.x() + bounds.width() + 2, bounds.y() + 22, 12, 16), Align.center,
                slider.sign() > 0 ? Color.WHITE : ink(Tone.FAINT), height);
    }
}
