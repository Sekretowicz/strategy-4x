package dev.game4x.rendercommon;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.gui.Button;
import dev.game4x.gui.Commands;
import dev.game4x.gui.Label;
import dev.game4x.gui.MinimapFrame;
import dev.game4x.gui.Panel;
import dev.game4x.gui.PanelKind;
import dev.game4x.gui.Rect;

import java.util.function.IntFunction;

/**
 * Нижняя панель кодом, без листов: рамки, кнопки с тенью и подсветкой, значки команд, стрелки, рамка камеры на мини-карте.
 * Раскладку даёт общий слой {@code gui} (Civ3), здесь только вид. Им рисует собственный рендер, а рендер Civ3 — то, чего нет
 * в листах установки (правило 9: нет картинки — не ошибка).
 */
public final class PlainConsolePainter {
    private static final Color DARK = new Color(0.06f, 0.08f, 0.11f, 0.94f);
    private static final Color EDGE = new Color(0.45f, 0.55f, 0.7f, 1f);
    private static final Color PAPER = new Color(0.86f, 0.87f, 0.9f, 1f);
    private static final Color INK = new Color(0.08f, 0.09f, 0.12f, 1f);
    private static final Color MINI_BACK = new Color(0.04f, 0.05f, 0.08f, 1f);
    private static final Color BUTTON = new Color(0.22f, 0.30f, 0.40f, 1f);
    private static final Color BUTTON_ON = new Color(0.36f, 0.52f, 0.30f, 1f);
    private static final Color ICON = new Color(0.95f, 0.97f, 1f, 1f);

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private final IntFunction<TextureRegion> icons;

    /**
     * @param icons значок команды по её номеру или {@code null}, если значка нет (тогда кнопка без значка)
     */
    public PlainConsolePainter(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font, BitmapFont smallFont,
                               IntFunction<TextureRegion> icons) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        this.smallFont = smallFont;
        this.icons = icons;
    }

    private void begin2d(int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** Рамка панели: левая тёмная (под мини-карту), правая светлая, как пергамент под текст. */
    public void panel(Panel panel, int width, int height) {
        Rect bounds = panel.bounds();
        float bottom = height - bounds.bottom();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(EDGE);
        shapes.rect(bounds.x() - 2, bottom - 2, bounds.width() + 4, bounds.height() + 4);
        shapes.setColor(panel.kind() == PanelKind.CONSOLE_LEFT ? DARK : PAPER);
        shapes.rect(bounds.x(), bottom, bounds.width(), bounds.height());
        shapes.end();
    }

    /** Мини-карта: тёмная подложка и картинка; без картинки (карты ещё нет) — только подложка. */
    public void minimap(Rect bounds, Texture image, int width, int height) {
        float bottom = height - bounds.bottom();
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(MINI_BACK);
        shapes.rect(bounds.x(), bottom, bounds.width(), bounds.height());
        shapes.end();
        if (image != null) {
            batch.begin();
            batch.setColor(Color.WHITE);
            batch.draw(image, bounds.x(), bottom, bounds.width(), bounds.height());
            batch.end();
        }
    }

    /** Строка сведений на правой рамке: тёмные чернила на светлом. */
    public void infoLine(Label label, int width, int height) {
        Rect bounds = label.bounds();
        begin2d(width, height);
        batch.begin();
        font.setColor(INK);
        font.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(), Align.left, false);
        font.setColor(Color.WHITE);
        batch.end();
    }

    /** Рамка камеры на мини-карте: белая; границы — доли карты, внутри окна мини-карты. */
    public void minimapFrame(MinimapFrame frame, int width, int height) {
        Rect bounds = frame.bounds();
        float bx = bounds.x();
        float by = height - bounds.bottom();
        float x0 = bx + bounds.width() * clamp(frame.left());
        float x1 = bx + bounds.width() * clamp(frame.right());
        float y0 = by + bounds.height() * (1 - clamp(frame.bottom()));
        float y1 = by + bounds.height() * (1 - clamp(frame.top()));
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(Color.WHITE);
        shapes.rect(x0, y0, x1 - x0, y1 - y0);
        shapes.end();
    }

    private static float clamp(float fraction) {
        return Math.max(0, Math.min(1, fraction));
    }

    /**
     * Любая кнопка нижней панели: тень, цветная плашка (светлее под курсором, темнее и утоплена, когда нажата), значок или
     * знак по виду кнопки и команде.
     */
    public void button(Button button, int width, int height) {
        Rect bounds = button.bounds();
        boolean down = button.pressed() && button.hovered();
        Color base = button.highlighted() ? BUTTON_ON : BUTTON;
        switch (button.kind()) {
            case END_TURN -> {
                base = BUTTON_ON;
                if (button.pulsing()) {
                    float blink = button.pulse();
                    base = new Color(0.25f + 0.2f * blink, 0.55f + 0.2f * blink, 0.25f + 0.1f * blink, 1f);
                }
            }
            default -> {
            }
        }
        float light = down ? 0.7f : button.hovered() ? 1.3f : 1f;
        float bottom = height - bounds.bottom();
        float shift = down ? 2 : 0;
        begin2d(width, height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.5f);
        shapes.rect(bounds.x() + 2, bottom - 2, bounds.width(), bounds.height());
        shapes.setColor(Math.min(1, base.r * light), Math.min(1, base.g * light), Math.min(1, base.b * light), 1);
        shapes.rect(bounds.x() + shift, bottom - shift, bounds.width(), bounds.height());
        shapes.setColor(ICON);
        arrow(button.command(), bounds.x() + shift, bottom - shift, bounds.width(), bounds.height());
        shapes.end();
        batch.begin();
        // Номера кнопок меню (0..2) совпадают с номерами команд: значки только у команд и кнопок циклов.
        boolean hasIcon = button.kind() == dev.game4x.gui.ButtonKind.COMMAND || button.kind() == dev.game4x.gui.ButtonKind.CYCLE;
        TextureRegion icon = icons == null || !hasIcon ? null : icons.apply(button.command());
        if (icon != null) {
            float size = Math.min(bounds.width(), bounds.height()) - 8;
            batch.setColor(Color.WHITE);
            batch.draw(icon, bounds.x() + shift + (bounds.width() - size) / 2f, bottom - shift + (bounds.height() - size) / 2f,
                    size, size);
        } else {
            String text = glyph(button);
            if (!text.isEmpty()) {
                smallFont.setColor(Color.WHITE);
                smallFont.draw(batch, text, bounds.x() + shift, bottom - shift + bounds.height() / 2f + smallFont.getCapHeight() / 2f,
                        bounds.width(), Align.center, false);
            }
        }
        batch.end();
    }

    /** Стрелки перебора городов и юнитов рисуются треугольниками: в шрифте нужных знаков нет. */
    private void arrow(int command, float x, float y, float w, float h) {
        boolean left = command == Commands.COMMAND_CITY_PREV || command == Commands.COMMAND_UNIT_PREV;
        boolean right = command == Commands.COMMAND_CITY_NEXT || command == Commands.COMMAND_UNIT_NEXT;
        if (!left && !right) {
            return;
        }
        float cx = x + w / 2;
        float cy = y + h / 2;
        float half = 5;
        if (left) {
            shapes.triangle(cx + half / 2, cy + half, cx + half / 2, cy - half, cx - half, cy);
        } else {
            shapes.triangle(cx - half / 2, cy + half, cx - half / 2, cy - half, cx + half, cy);
        }
    }

    /** Знак на кнопке без значка: буква для квадратных кнопок, короткое слово для остальных. */
    private static String glyph(Button button) {
        return switch (button.kind()) {
            case CONSOLE -> button.text();
            case END_TURN -> "End";
            case MENU -> switch (button.command()) {
                case Commands.MENU_MENU -> "Menu";
                case Commands.MENU_PEDIA -> "Pedia";
                default -> "Adv";
            };
            case CYCLE -> switch (button.command()) {
                case Commands.COMMAND_STACK_ALL -> "All";
                case Commands.COMMAND_STACK_TYPE -> "Type";
                case Commands.COMMAND_CITY -> "City";
                case Commands.COMMAND_UNIT -> "Unit";
                default -> "";
            };
            default -> "";
        };
    }
}
