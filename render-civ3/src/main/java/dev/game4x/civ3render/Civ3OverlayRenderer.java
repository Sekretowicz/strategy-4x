package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3TerrainOverlay;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.TileFeature;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Надстройки рельефа спрайтами Civ3: холмы, горы (в том числе в снегу), лес, джунгли, болота, морской лёд. Спрайты выше клетки
 * и перекрывают соседей сверху, поэтому рисуются строго сзади вперёд.
 */
public final class Civ3OverlayRenderer implements Disposable {

    /** Спрайт клетки и левый нижний угол, куда его рисовать. */
    private record OverlaySprite(TextureRegion region, float x, float y, int tile) {
    }

    /** Пусто для файла, которого нет в установке: такие надстройки просто не рисуются. */
    private final Map<String, Optional<Texture>> textures = new HashMap<>();
    private final List<OverlaySprite> sprites = new ArrayList<>();

    public Civ3OverlayRenderer(Civ3Install civ3, IsoProjection iso, MapSnapshot map) {
        GridTopology grid = map.grid();
        addIceBeyondEdge(civ3, iso, map, -1, 0);
        // Номера клеток идут построчно сверху вниз — это и есть порядок «сзади вперёд».
        for (int i = 0; i < grid.tileCount(); i++) {
            TilePos pos = grid.posAt(i);
            Optional<Civ3TerrainOverlay> overlay = map.hasFeature(pos, TileFeature.SEA_ICE)
                    ? Optional.of(Civ3TerrainOverlay.seaIce(
                             hasIce(map, pos.x() - 1, pos.y() - 1) || hasIce(map, pos.x() + 1, pos.y() - 1),
                             hasIce(map, pos.x() - 1, pos.y() + 1) || hasIce(map, pos.x() + 1, pos.y() + 1),
                            pos.x(), pos.y()))
                    : Civ3TerrainOverlay.select(
                    // У клетки с высотой рисуются холмы или горы; растёт ли на них лес — отдельно.
                    map.reliefAt(i) != null ? map.reliefAt(i).id() : map.terrainAt(i).id(),
                    map.reliefAt(i) != null && map.coverAt(i) != null ? map.coverAt(i).id() : null,
                    map.baseTerrainAt(pos).id(),
                    map.hasFeature(pos, TileFeature.SNOW_CAPPED),
                    map.hasFeature(pos, TileFeature.PINE_FOREST),
                     terrainId(map, pos.x() - 1, pos.y() - 1),
                     terrainId(map, pos.x() + 1, pos.y() - 1),
                     terrainId(map, pos.x() - 1, pos.y() + 1),
                     terrainId(map, pos.x() + 1, pos.y() + 1),
                    pos.x(), pos.y());
            int tile = i;
            overlay.ifPresent(sprite -> add(civ3, iso, sprite, pos.x(), pos.y(), tile));
        }
        addIceBeyondEdge(civ3, iso, map, grid.height(), grid.height() - 1);
    }

    /**
     * Базовый рельеф закрашивает и полклетки за верхним и нижним краем карты. Если у края лежит лёд,
     * эта полоса тоже покрывается льдом, иначе над шапкой осталась бы кайма открытой воды.
     *
     * @param y       строка за краем карты
     * @param edgeRow крайняя строка самой карты, по которой видно, есть ли там лёд
     */
    private void addIceBeyondEdge(Civ3Install civ3, IsoProjection iso, MapSnapshot map, int y, int edgeRow) {
        GridTopology grid = map.grid();
        if (grid.wrapsY()) {
            return;
        }
        for (int x = -1; x <= grid.width(); x++) {
            if (Math.floorMod(x + y, 2) != 0) {
                continue;
            }
            TilePos left = new TilePos(x - 1, edgeRow);
            TilePos right = new TilePos(x + 1, edgeRow);
            boolean ice = grid.contains(left) && map.hasFeature(left, TileFeature.SEA_ICE)
                    || grid.contains(right) && map.hasFeature(right, TileFeature.SEA_ICE);
            if (ice) {
                add(civ3, iso, Civ3TerrainOverlay.seaIce(true, true, x, y), x, y, -1);
            }
        }
    }

    private void add(Civ3Install civ3, IsoProjection iso, Civ3TerrainOverlay sprite, int tileX, int tileY, int tile) {
        Optional<Texture> texture = textures.computeIfAbsent(sprite.file(),
                file -> civ3.art(file).map(Civ3TerrainRenderer::toTexture));
        if (texture.isEmpty()) {
            return;
        }
        TextureRegion region = new TextureRegion(texture.get(), sprite.x(), sprite.y(), sprite.width(), sprite.height());
        // Низ спрайта совпадает с нижним углом клетки, лишняя высота уходит вверх.
        sprites.add(new OverlaySprite(region,
                iso.worldX(tileX, tileY) - sprite.width() / 2f,
                iso.worldY(tileX, tileY) - iso.halfH(), tile));
    }

    /** За краем карты лёд продолжается: у самого полюса кромки нет. */
    private static boolean hasIce(MapSnapshot map, int x, int y) {
        TilePos pos = new TilePos(x, y);
        return !map.grid().contains(pos) || map.hasFeature(pos, TileFeature.SEA_ICE);
    }

    /** Сосед для стыковки спрайтов: возвышенность важнее того, что на ней растёт. */
    private static String terrainId(MapSnapshot map, int x, int y) {
        int tile = map.grid().indexOf(x, y);
        if (tile == GridTopology.NO_TILE) {
            return null;
        }
        return map.reliefAt(tile) != null ? map.reliefAt(tile).id() : map.terrainAt(tile).id();
    }

    /** Надстройка одной клетки (картинка в окне сведений о клетке): без соседей. */
    public void drawTile(SpriteBatch batch, int tile) {
        for (OverlaySprite sprite : sprites) {
            if (sprite.tile() == tile) {
                batch.draw(sprite.region(), sprite.x(), sprite.y());
            }
        }
    }

    /** @param dx сдвиг всей карты в мировых координатах: так рисуются её повторы на замкнутом мире */
    public void draw(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        float left = camera.position.x - halfViewW - dx;
        float right = camera.position.x + halfViewW - dx;
        float bottom = camera.position.y - halfViewH - dy;
        float top = camera.position.y + halfViewH - dy;
        for (OverlaySprite sprite : sprites) {
            TextureRegion region = sprite.region();
            if (sprite.x() + region.getRegionWidth() < left || sprite.x() > right
                    || sprite.y() + region.getRegionHeight() < bottom || sprite.y() > top) {
                continue;
            }
            batch.draw(region, sprite.x() + dx, sprite.y() + dy);
        }
    }

    @Override
    public void dispose() {
        textures.values().forEach(texture -> texture.ifPresent(Texture::dispose));
    }
}
