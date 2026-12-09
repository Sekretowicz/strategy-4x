package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.view.MapSnapshot;

import java.util.Optional;

/**
 * Экран города прямо на карте, как карта округи в Civ3: всё вне рабочей округи города затемнено,
 * на клетке под городом и на клетках, которые обрабатывают жители, нарисован их урожай значками
 * еды, щитов и торговли из листа {@code Art/city screen/CityIcons.pcx}; клетки, которые город мог бы
 * обрабатывать, обведены.
 */
public final class CityView implements Disposable {

    /** На столько шагов вокруг города затемняется карта: с запасом на широкое окно экрана города. */
    private static final int SHADE_RADIUS = 36;
    /** Вырезки значков в листе: x, y, ширина, высота. */
    private static final int[] FOOD_ICON = {192, 8, 20, 19};
    private static final int[] SHIELD_ICON = {132, 9, 16, 18};
    private static final int[] COMMERCE_ICON = {66, 4, 25, 24};
    private static final float ICON_HEIGHT = 15;
    private static final float ROW_GAP = 15;
    /** Значки в строке идут внахлёст, если их много: строка не шире этого. */
    private static final float MAX_ROW_WIDTH = 76;

    private final Optional<Texture> icons;
    private final IsoProjection iso;
    private final int[] shade = new int[(2 * SHADE_RADIUS + 1) * (2 * SHADE_RADIUS + 1)];
    private final int[] area = new int[CityRules.MAX_WORK_AREA];

    public CityView(Optional<Civ3Install> civ3, IsoProjection iso) {
        this.icons = civ3.flatMap(install -> install.art("Art/city screen/CityIcons.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
        this.iso = iso;
    }

    private boolean inArea(int tile, int count) {
        for (int i = 0; i < count; i++) {
            if (area[i] == tile) {
                return true;
            }
        }
        return false;
    }

    /** Затемнение всего вокруг рабочей округи; вызывать между {@code shapes.begin(Filled)} и {@code end()}. */
    public void drawShade(ShapeRenderer shapes, MapSnapshot map, int city, float dx, float dy) {
        GridTopology grid = map.grid();
        int count = map.cityWorkArea(city, area);
        int around = grid.area(map.cityTile(city), SHADE_RADIUS, shade);
        // Ровно по размеру клетки: внахлёст на стыках получались бы тёмные линии сетки.
        float hw = iso.halfW();
        float hh = iso.halfH();
        shapes.setColor(0, 0, 0, 0.6f);
        for (int i = 0; i < around; i++) {
            int tile = shade[i];
            if (inArea(tile, count)) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            shapes.triangle(cx - hw, cy, cx, cy + hh, cx + hw, cy);
            shapes.triangle(cx - hw, cy, cx, cy - hh, cx + hw, cy);
        }
    }

    /**
     * Рамки клеток округи: белая — клетку обрабатывает этот город, серая — мог бы, красная — занята
     * другим городом или лежит вне территории. Вызывать между {@code shapes.begin(Line)} и {@code end()}.
     */
    public void drawFrames(ShapeRenderer shapes, MapSnapshot map, int city, float dx, float dy) {
        GridTopology grid = map.grid();
        int count = map.cityWorkArea(city, area);
        float hw = iso.halfW() * 0.9f;
        float hh = iso.halfH() * 0.9f;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile == map.cityTile(city)) {
                continue;
            }
            boolean worked = map.tileWorker(tile) == city;
            boolean available = map.tileOwner(tile) == map.cityOwner(city) && map.cityAt(tile) == MapSnapshot.NONE
                    && map.tileWorker(tile) == MapSnapshot.NONE;
            shapes.setColor(worked ? Color.WHITE : available ? Color.LIGHT_GRAY : new Color(0.8f, 0.25f, 0.2f, 1));
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            shapes.line(cx - hw, cy, cx, cy + hh);
            shapes.line(cx, cy + hh, cx + hw, cy);
            shapes.line(cx + hw, cy, cx, cy - hh);
            shapes.line(cx, cy - hh, cx - hw, cy);
        }
    }

    /**
     * Урожай клетки под городом и клеток, которые обрабатывают его жители; вызывать между
     * {@code batch.begin()} и {@code end()}. Без листа значков урожай пишется числами.
     */
    public void drawYields(SpriteBatch batch, BitmapFont font, MapSnapshot map, int city, float dx, float dy) {
        GridTopology grid = map.grid();
        int count = map.cityWorkArea(city, area);
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile != map.cityTile(city) && map.tileWorker(tile) != city) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            // Под городом значки сдвинуты вверх, чтобы не закрывать табличку.
            float top = tile == map.cityTile(city) ? cy + 34 : cy + 16;
            if (icons.isEmpty()) {
                font.setColor(Color.WHITE);
                font.draw(batch, map.tileFood(tile) + "/" + map.tileShields(tile) + "/" + map.tileCommerce(tile),
                        cx - 16, cy + 6);
                continue;
            }
            row(batch, FOOD_ICON, map.tileFood(tile), cx, top);
            row(batch, SHIELD_ICON, map.tileShields(tile), cx, top - ROW_GAP);
            row(batch, COMMERCE_ICON, map.tileCommerce(tile), cx, top - 2 * ROW_GAP);
        }
    }

    /** Ряд из {@code count} одинаковых значков с серединой в {@code cx} и верхом в {@code top}. */
    private void row(SpriteBatch batch, int[] icon, int count, float cx, float top) {
        if (count <= 0) {
            return;
        }
        float width = ICON_HEIGHT * icon[2] / icon[3];
        float step = count == 1 ? 0 : Math.min(width + 1, (MAX_ROW_WIDTH - width) / (count - 1));
        float left = cx - (width + step * (count - 1)) / 2;
        for (int i = 0; i < count; i++) {
            batch.draw(icons.get(), left + i * step, top - ICON_HEIGHT, width, ICON_HEIGHT,
                    icon[0], icon[1], icon[2], icon[3], false, false);
        }
    }

    @Override
    public void dispose() {
        icons.ifPresent(Texture::dispose);
    }
}
