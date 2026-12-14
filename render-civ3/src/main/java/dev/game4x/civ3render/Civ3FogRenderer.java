package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.view.MapSnapshot;

import java.util.Arrays;
import java.util.Optional;

/**
 * Туман войны листом оригинала {@code Art/Terrain/FogOfWar.pcx}. Как и базовый рельеф, лист хранит не клетки,
 * а вершины, где сходятся четыре клетки: 81 ромб 128×64 в девять столбцов — все сочетания трёх состояний
 * (не разведана, под туманом, видна) четырёх клеток; номер ромба — {@code север + 3·запад + 9·восток + 27·юг}.
 * Ромб — маска яркости: чёрное — неразведанное, серое — туман, белое и прозрачное — видно; переходы в нём
 * мягкие. Рисуется умножением поверх рельефа и городов.
 */
public final class Civ3FogRenderer implements Disposable {

    private static final int W = 128;
    private static final int H = 64;
    private static final int COLUMNS = 9;
    private static final int UNEXPLORED = 0;
    private static final int FOGGED = 1;
    private static final int VISIBLE = 2;
    /** Ромб, где все четыре клетки видны: пустой, его не рисуют. */
    private static final int ALL_VISIBLE = 80;

    private final Optional<Texture> sheet;
    private final IsoProjection iso;
    /** Ромбы тумана текущего снимка: левый нижний угол и номер в листе. */
    private float[] x = new float[0];
    private float[] y = new float[0];
    private byte[] cell = new byte[0];
    private int count;

    public Civ3FogRenderer(Optional<Civ3Install> civ3, IsoProjection iso) {
        this.iso = iso;
        this.sheet = civ3.flatMap(install -> install.art("Art/Terrain/FogOfWar.pcx"))
                .filter(image -> image.width() >= COLUMNS * W && image.height() >= COLUMNS * H)
                .map(Civ3FogRenderer::mask);
    }

    /** Лист как множитель яркости: прозрачные точки (пурпур листа) — белые, то есть ничего не затемняют. */
    private static Texture mask(RgbaImage image) {
        int[] pixels = image.argb().clone();
        for (int i = 0; i < pixels.length; i++) {
            int argb = pixels[i];
            boolean magenta = (argb >> 16 & 0xFF) > 180 && (argb >> 8 & 0xFF) < 40 && (argb & 0xFF) > 180;
            pixels[i] = argb >>> 24 == 0 || magenta ? 0xFFFFFFFF : argb | 0xFF000000;
        }
        return Civ3TerrainRenderer.toTexture(new RgbaImage(image.width(), image.height(), pixels));
    }

    /** Есть ли лист тумана и собран ли по нему туман: иначе его рисуют простыми ромбами. */
    public boolean available(MapSnapshot map) {
        return sheet.isPresent() && map.grid() instanceof DiamondGrid;
    }

    /**
     * Пересобирает туман по новому снимку мира.
     *
     * @param viewer игрок, чьими глазами смотреть, или {@link MapSnapshot#NONE} — тумана нет
     */
    public void update(MapSnapshot map, int viewer) {
        count = 0;
        if (viewer == MapSnapshot.NONE || !available(map)) {
            return;
        }
        DiamondGrid grid = (DiamondGrid) map.grid();
        // Вершины перебираются как у базового рельефа: без заворота — и те, что за краем карты.
        int firstX = grid.wrapsX() ? 0 : -1;
        int lastX = grid.wrapsX() ? grid.width() - 1 : grid.width();
        int lastY = grid.wrapsY() ? grid.height() - 1 : grid.height() + 1;
        for (int vy = 0; vy <= lastY; vy++) {
            for (int vx = firstX; vx <= lastX; vx++) {
                if (Math.floorMod(vx + vy, 2) != 0) {
                    continue;
                }
                // Вершина — верхний угол клетки (vx, vy); остальные три клетки лежат над ней на экране.
                int south = state(map, viewer, vx, vy);
                int north = state(map, viewer, vx, vy - 2);
                int west = state(map, viewer, vx - 1, vy - 1);
                int east = state(map, viewer, vx + 1, vy - 1);
                int fallback = south >= 0 ? south : west >= 0 ? west : east >= 0 ? east : north;
                if (fallback < 0) {
                    continue;
                }
                // Углы за краем карты повторяют соседний, как у рельефа.
                int index = (north >= 0 ? north : fallback) + 3 * (west >= 0 ? west : fallback)
                        + 9 * (east >= 0 ? east : fallback) + 27 * (south >= 0 ? south : fallback);
                if (index == ALL_VISIBLE) {
                    continue;
                }
                if (count == cell.length) {
                    int size = Math.max(256, count * 2);
                    x = Arrays.copyOf(x, size);
                    y = Arrays.copyOf(y, size);
                    cell = Arrays.copyOf(cell, size);
                }
                // Центр ромба — верхний угол клетки, то есть на полклетки выше её центра.
                x[count] = iso.worldX(vx, vy) - W / 2f;
                y[count] = iso.worldY(vx, vy) + iso.halfH() - H / 2f;
                cell[count++] = (byte) index;
            }
        }
    }

    /** Состояние клетки для листа или -1, если клетки нет на карте. */
    private static int state(MapSnapshot map, int viewer, int tileX, int tileY) {
        GridTopology grid = map.grid();
        TilePos pos = new TilePos(tileX, tileY);
        if (!grid.contains(pos)) {
            return -1;
        }
        int tile = grid.indexOf(pos);
        return map.sight().visible(viewer, tile) ? VISIBLE : map.sight().explored(viewer, tile) ? FOGGED : UNEXPLORED;
    }

    /**
     * Затемняет уже нарисованное; вызывать между {@code batch.begin()} и {@code end()} после рельефа и городов.
     *
     * @param dx сдвиг всей карты в мировых координатах: так рисуются её повторы на замкнутом мире
     */
    public void draw(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        if (count == 0 || sheet.isEmpty()) {
            return;
        }
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        float left = camera.position.x - halfViewW - W - dx;
        float right = camera.position.x + halfViewW - dx;
        float bottom = camera.position.y - halfViewH - H - dy;
        float top = camera.position.y + halfViewH - dy;
        // Умножение: цвет маски на цвет под ней. Ромбы не перекрываются, иначе швы вышли бы темнее.
        batch.setBlendFunction(GL20.GL_DST_COLOR, GL20.GL_ZERO);
        for (int i = 0; i < count; i++) {
            if (x[i] < left || x[i] > right || y[i] < bottom || y[i] > top) {
                continue;
            }
            int index = cell[i];
            batch.draw(sheet.get(), x[i] + dx, y[i] + dy, W, H, index % COLUMNS * W, index / COLUMNS * H, W, H,
                    false, false);
        }
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    @Override
    public void dispose() {
        sheet.ifPresent(Texture::dispose);
    }
}
