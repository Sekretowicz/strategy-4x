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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Реки спрайтами Civ3. Река идёт по границам клеток, а спрайты лежат в точках, где сходятся
 * четыре клетки: каждый показывает, по каким из четырёх сторон, сходящихся в точке, течёт река.
 * Рисуется поверх базового рельефа, но под лесом и горами. Здесь же — зелень пойм под рекой.
 */
public final class Civ3RiverRenderer implements Disposable {

    private record RiverSprite(TextureRegion region, float x, float y) {
    }

    private final Map<String, Optional<Texture>> textures = new HashMap<>();
    private final List<RiverSprite> sprites = new ArrayList<>();

    public Civ3RiverRenderer(Civ3Install civ3, IsoProjection iso, MapSnapshot map) {
        GridTopology grid = map.grid();
        // Точки схода — позиции с нечётной суммой координат; без заворота они есть и на самом краю.
        int firstX = grid.wrapsX() ? 0 : -1;
        int lastX = grid.wrapsX() ? grid.width() - 1 : grid.width();
        int firstY = grid.wrapsY() ? 0 : -1;
        int lastY = grid.wrapsY() ? grid.height() - 1 : grid.height();
        for (int y = firstY; y <= lastY; y++) {
            for (int x = firstX; x <= lastX; x++) {
                if (Math.floorMod(x + y, 2) == 0) {
                    continue;
                }
                TilePos north = new TilePos(x, y - 1);
                TilePos south = new TilePos(x, y + 1);
                TilePos west = new TilePos(x - 1, y);
                TilePos east = new TilePos(x + 1, y);
                TilePos corner = new TilePos(x, y);
                boolean upLeft = river(map, north, west);
                boolean upRight = river(map, north, east);
                boolean downLeft = river(map, west, south);
                boolean downRight = river(map, south, east);
                // Сначала зелень поймы, поверх неё сама река.
                Civ3TerrainOverlay.floodPlain(
                        upLeft && (flooded(map, north) || flooded(map, west)),
                        upRight && (flooded(map, north) || flooded(map, east)),
                        downLeft && (flooded(map, west) || flooded(map, south)),
                        downRight && (flooded(map, south) || flooded(map, east)))
                        .ifPresent(sprite -> add(civ3, iso, sprite, corner));
                Civ3TerrainOverlay.river(upLeft, upRight, downLeft, downRight,
                                 water(map, north) || water(map, south) || water(map, west) || water(map, east))
                        .ifPresent(sprite -> add(civ3, iso, sprite, corner));
            }
        }
    }

    private void add(Civ3Install civ3, IsoProjection iso, Civ3TerrainOverlay sprite, TilePos corner) {
        Optional<Texture> texture = textures.computeIfAbsent(sprite.file(),
                file -> civ3.art(file).map(Civ3TerrainRenderer::toTexture));
        if (texture.isEmpty()) {
            return;
        }
        sprites.add(new RiverSprite(
                 new TextureRegion(texture.get(), sprite.x(), sprite.y(), sprite.width(), sprite.height()),
                iso.worldX(corner.x(), corner.y()) - sprite.width() / 2f,
                iso.worldY(corner.x(), corner.y()) - sprite.height() / 2f));
    }

    private static boolean flooded(MapSnapshot map, TilePos pos) {
        return map.grid().contains(pos) && map.terrainAt(pos).id().equals("flood_plain");
    }

    private static boolean river(MapSnapshot map, TilePos first, TilePos second) {
        return map.grid().contains(first) && map.grid().contains(second) && map.hasRiver(first, second);
    }

    private static boolean water(MapSnapshot map, TilePos pos) {
        return map.grid().contains(pos) && map.terrainAt(pos).isWater();
    }

    public boolean isEmpty() {
        return sprites.isEmpty();
    }

    /** @param dx сдвиг всей карты в мировых координатах: так рисуются её повторы на замкнутом мире */
    public void draw(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        float left = camera.position.x - halfViewW - 128 - dx;
        float right = camera.position.x + halfViewW - dx;
        float bottom = camera.position.y - halfViewH - 64 - dy;
        float top = camera.position.y + halfViewH - dy;
        for (RiverSprite sprite : sprites) {
            if (sprite.x() < left || sprite.x() > right || sprite.y() < bottom || sprite.y() > top) {
                continue;
            }
            batch.draw(sprite.region(), sprite.x() + dx, sprite.y() + dy);
        }
    }

    @Override
    public void dispose() {
        textures.values().forEach(texture -> texture.ifPresent(Texture::dispose));
    }
}
