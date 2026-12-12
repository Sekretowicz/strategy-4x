package dev.game4x.renderproc;

import dev.game4x.rendercommon.UnitNames;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.core.data.Job;
import dev.game4x.core.view.MapSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Карточка «Tile Info» собственного рендера: сведения об одной клетке у места щелчка. Только текст из снимка —
 * грунт, ресурс, урожай, реки и улучшения, чьи границы и какой город работает клетку, юниты (если клетка в обзоре).
 * Ввод — у хозяина: карточка закрывается любым щелчком, Esc или Enter.
 */
public final class ProcTileInfo {
    private static final int W = 260;
    private static final int LINE = 18;
    private static final int PAD = 10;
    private static final Color BACK = new Color(0.07f, 0.09f, 0.13f, 0.97f);
    private static final Color EDGE = new Color(0.45f, 0.55f, 0.7f, 1f);
    private static final Color GOLD = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color MUTED = new Color(0.65f, 0.7f, 0.78f, 1f);

    private boolean open;
    private String title = "";
    private final List<String> lines = new ArrayList<>();
    private float x;
    private float yDown;

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
    }

    /** Открывает карточку для клетки {@code tile} у точки экрана (мышь, начало — левый верхний угол). */
    public void open(MapSnapshot map, int viewer, int tile, int tileX, int tileY, float mouseX, float mouseYDown) {
        lines.clear();
        String name = map.terrainAt(tile).name();
        if (map.reliefAt(tile) != null && map.coverAt(tile) != null) {
            name = map.coverAt(tile).name() + " (" + map.reliefAt(tile).name() + ")";
        }
        title = name;
        lines.add("Tile " + tileX + "," + tileY + (map.visible(viewer, tile) ? "" : "   (not in sight)"));
        if (map.resourceAt(tile) != null) {
            lines.add("Resource: " + map.resourceAt(tile).name());
        }
        lines.add("Food " + map.tileFood(tile) + "   Shields " + map.tileShields(tile) + "   Trade "
                + map.tileCommerce(tile));
        if (map.impassable(tile)) {
            lines.add("Impassable");
        }
        if (map.riverSides(tile) != 0) {
            lines.add("River");
        }
        List<String> improvements = new ArrayList<>();
        for (Job job : Job.values()) {
            if (map.hasImprovement(tile, job)) {
                String id = job.name().toLowerCase(java.util.Locale.ROOT);
                improvements.add(Character.toUpperCase(id.charAt(0)) + id.substring(1));
            }
        }
        if (!improvements.isEmpty()) {
            lines.add("Improvements: " + String.join(", ", improvements));
        }
        int owner = map.tileOwner(tile);
        if (owner != MapSnapshot.NONE) {
            lines.add("Territory: " + map.playerName(owner));
        }
        if (map.cityAt(tile) != MapSnapshot.NONE) {
            lines.add("City: " + map.cityName(map.cityAt(tile)));
        } else if (map.tileWorker(tile) != MapSnapshot.NONE) {
            lines.add("Worked by " + map.cityName(map.tileWorker(tile)));
        }
        if (map.visible(viewer, tile)) {
            int shown = 0;
            int total = 0;
            for (int unit = map.firstUnitAt(tile); unit != MapSnapshot.NONE; unit = map.nextUnit(unit)) {
                total++;
                if (shown < 4) {
                    lines.add(UnitNames.display(map.unitDef(unit).id()) + " (" + map.playerName(map.unitOwner(unit)) + ")");
                    shown++;
                }
            }
            if (total > shown) {
                lines.add("... and " + (total - shown) + " more");
            }
        }
        x = mouseX;
        yDown = mouseYDown;
        open = true;
    }

    private float height() {
        return PAD * 2 + 26 + lines.size() * LINE;
    }

    private float left(int width) {
        return Math.max(4, Math.min(width - W - 4, x));
    }

    private float top(int screenHeight) {
        // Координата вниз → вверх; карточка не вылезает за экран.
        float h = height();
        return Math.max(h + 4, Math.min(screenHeight - 4, screenHeight - yDown));
    }

    /** Лежит ли точка (мышь, начало — левый верхний угол) на карточке. */
    public boolean contains(int mouseX, int mouseYDown, int width, int height) {
        float y = height - mouseYDown;
        return mouseX >= left(width) && mouseX <= left(width) + W && y <= top(height) && y >= top(height) - height();
    }

    public void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, BitmapFont small, int width,
                     int height) {
        if (!open) {
            return;
        }
        float l = left(width);
        float t = top(height);
        float h = height();
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(EDGE);
        shapes.rect(l - 2, t - h - 2, W + 4, h + 4);
        shapes.setColor(BACK);
        shapes.rect(l, t - h, W, h);
        shapes.end();
        batch.begin();
        font.setColor(GOLD);
        font.draw(batch, title, l + PAD, t - PAD, W - 2 * PAD, Align.left, false);
        for (int i = 0; i < lines.size(); i++) {
            small.setColor(i == 0 ? MUTED : Color.WHITE);
            small.draw(batch, lines.get(i), l + PAD, t - PAD - 26 - i * LINE, W - 2 * PAD, Align.left, false);
        }
        batch.end();
    }
}
