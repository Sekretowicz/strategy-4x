package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityWorkers;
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
    private TextureRegion[] fallback;
    /** Белый кружок с чёрным контуром под запасными значками. */
    private Texture badge;
    /** Кружок — доля половины высоты тайла (17 из 32 при тайле 128×64); отступ значка — доля кружка. */
    private static final float BADGE_PART = 0.53f;
    private static final float BADGE_INSET = 0.16f;
    private final IsoProjection iso;
    private final int[] shade = new int[(2 * SHADE_RADIUS + 1) * (2 * SHADE_RADIUS + 1)];
    private final int[] area = new int[CityWorkers.MAX_WORK_AREA];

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
        int count = map.cities().cityWorkArea(city, area);
        int around = grid.area(map.cities().cityTile(city), SHADE_RADIUS, shade);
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
        int count = map.cities().cityWorkArea(city, area);
        float hw = iso.halfW() * 0.9f;
        float hh = iso.halfH() * 0.9f;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile == map.cities().cityTile(city)) {
                continue;
            }
            boolean worked = map.tileWorker(tile) == city;
            boolean available = map.tileOwner(tile) == map.cities().cityOwner(city) && map.cityAt(tile) == MapSnapshot.NONE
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
        int count = map.cities().cityWorkArea(city, area);
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile != map.cities().cityTile(city) && map.tileWorker(tile) != city) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            // Под городом значки сдвинуты вверх, чтобы не закрывать табличку.
            float top = tile == map.cities().cityTile(city) ? cy + 34 : cy + 16;
            if (icons.isEmpty() && fallback == null) {
                font.setColor(Color.WHITE);
                font.draw(batch, map.cities().tileFood(tile) + "/" + map.cities().tileShields(tile) + "/" + map.cities().tileCommerce(tile),
                        cx - 16, cy + 6);
                continue;
            }
            float gap = icons.isPresent() ? ROW_GAP : badgeSize() + 1;
            int food = map.cities().tileFood(tile);
            int shields = map.cities().tileShields(tile);
            int commerce = map.cities().tileCommerce(tile);
            if (icons.isEmpty()) {
                // Кружки: непустые ряды идут подряд и стоят посередине клетки, целиком внутри тайла.
                int rows = (food > 0 ? 1 : 0) + (shields > 0 ? 1 : 0) + (commerce > 0 ? 1 : 0);
                top = cy + ((rows - 1) * gap + badgeSize()) / 2;
                if (food > 0) {
                    row(batch, FOOD_ICON, 0, food, cx, top);
                    top -= gap;
                }
                if (shields > 0) {
                    row(batch, SHIELD_ICON, 1, shields, cx, top);
                    top -= gap;
                }
                row(batch, COMMERCE_ICON, 2, commerce, cx, top);
                continue;
            }
            row(batch, FOOD_ICON, 0, food, cx, top);
            row(batch, SHIELD_ICON, 1, shields, cx, top - gap);
            row(batch, COMMERCE_ICON, 2, commerce, cx, top - 2 * gap);
        }
    }

    /**
     * Значки урожая без листа Civ3: еда, щиты, торговля (по порядку). Хозяин берёт их у своей графики; пока не
     * заданы и листа нет, урожай пишется числами.
     */
    public void setFallbackIcons(TextureRegion food, TextureRegion shields, TextureRegion commerce) {
        fallback = food == null || shields == null || commerce == null ? null
                : new TextureRegion[] {food, shields, commerce};
        if (fallback != null && badge == null) {
            // Белый кружок с чёрным контуром: значок читается на любом грунте, хоть на траве.
            Pixmap pixmap = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
            pixmap.setColor(0, 0, 0, 0);
            pixmap.fill();
            pixmap.setColor(0, 0, 0, 1);
            pixmap.fillCircle(32, 32, 31);
            pixmap.setColor(1, 1, 1, 1);
            pixmap.fillCircle(32, 32, 26);
            badge = new Texture(pixmap, true);
            badge.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
            pixmap.dispose();
        }
    }

    /** Ряд из {@code count} одинаковых значков с серединой в {@code cx} и верхом в {@code top}. */
    private void row(SpriteBatch batch, int[] icon, int kind, int count, float cx, float top) {
        if (count <= 0) {
            return;
        }
        boolean sheet = icons.isPresent();
        float size = badgeSize();
        float height = sheet ? ICON_HEIGHT : size;
        float width = sheet ? ICON_HEIGHT * icon[2] / icon[3] : size;
        float step = count == 1 ? 0 : Math.min(width + 1, (MAX_ROW_WIDTH - width) / (count - 1));
        float left = cx - (width + step * (count - 1)) / 2;
        for (int i = 0; i < count; i++) {
            if (sheet) {
                batch.draw(icons.get(), left + i * step, top - height, width, height,
                        icon[0], icon[1], icon[2], icon[3], false, false);
            } else {
                batch.setColor(Color.WHITE);
                batch.draw(badge, left + i * step, top - height, size, size);
                float inset = size * BADGE_INSET;
                batch.draw(fallback[kind], left + i * step + inset, top - height + inset,
                        size - 2 * inset, size - 2 * inset);
            }
        }
    }

    /** Кружок урожая: три ряда с зазором в 1 точку занимают чуть меньше высоты клетки. */
    private float badgeSize() {
        return Math.round(iso.halfH() * BADGE_PART);
    }

    @Override
    public void dispose() {
        icons.ifPresent(Texture::dispose);
        if (badge != null) {
            badge.dispose();
        }
    }
}
