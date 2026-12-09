package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.civ3.Civ3BaseTerrain;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3TerrainBlend;
import dev.game4x.assets.civ3.Civ3TerrainSheet;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.view.MapSnapshot;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Базовый рельеф спрайтами Civ3. Рисуются не клетки, а вершины: в каждой точке, где сходятся
 * четыре клетки, лежит спрайт 128×64 с переходом между их типами рельефа.
 */
public final class Civ3TerrainRenderer implements Disposable {

    private static final float SPRITE_W = Civ3TerrainSheet.SPRITE_WIDTH;
    private static final float SPRITE_H = Civ3TerrainSheet.SPRITE_HEIGHT;
    private static final float SEAM_OVERLAP = 1f;

    /** Спрайт вершины и левый нижний угол, куда его рисовать. */
    private record VertexSprite(Civ3TerrainSheet sheet, TextureRegion region, float x, float y) {
    }

    private final Map<Civ3TerrainSheet, Texture> textures;
    private final List<VertexSprite> sprites = new ArrayList<>();

    private Civ3TerrainRenderer(Map<Civ3TerrainSheet, Texture> textures, IsoProjection iso,
                                MapSnapshot map, DiamondGrid grid) {
        this.textures = textures;
        // Без заворота нужны ещё вершины за краем: они закрывают внешние половины крайних клеток.
        int firstX = grid.wrapsX() ? 0 : -1;
        int lastX = grid.wrapsX() ? grid.width() - 1 : grid.width();
        int lastY = grid.wrapsY() ? grid.height() - 1 : grid.height() + 1;
        for (int y = 0; y <= lastY; y++) {
            for (int x = firstX; x <= lastX; x++) {
                if (Math.floorMod(x + y, 2) != 0) {
                    continue;
                }
                // Вершина — верхний угол клетки (x, y); остальные три клетки лежат над ней на экране.
                Civ3BaseTerrain south = terrainAt(map, x, y);
                Civ3BaseTerrain north = terrainAt(map, x, y - 2);
                Civ3BaseTerrain west = terrainAt(map, x - 1, y - 1);
                Civ3BaseTerrain east = terrainAt(map, x + 1, y - 1);
                Civ3BaseTerrain fallback = south != null ? south : west != null ? west : east != null ? east : north;
                if (fallback == null) {
                    continue;
                }
                // Углы за краем карты повторяют соседний, чтобы край не выглядел берегом.
                Civ3TerrainBlend blend = Civ3TerrainBlend.select(
                        north != null ? north : fallback,
                        west != null ? west : fallback,
                        east != null ? east : fallback,
                        south != null ? south : fallback,
                        x * 31 + y * 17);
                TextureRegion region = new TextureRegion(
                        textures.get(blend.sheet()),
                        blend.column() * Civ3TerrainSheet.SPRITE_WIDTH,
                        blend.row() * Civ3TerrainSheet.SPRITE_HEIGHT,
                        Civ3TerrainSheet.SPRITE_WIDTH,
                        Civ3TerrainSheet.SPRITE_HEIGHT);
                // Центр спрайта — верхний угол клетки, то есть на полклетки выше её центра.
                float centerX = iso.worldX(x, y);
                float centerY = iso.worldY(x, y) + iso.halfH();
                sprites.add(new VertexSprite(blend.sheet(), region, centerX - SPRITE_W / 2, centerY - SPRITE_H / 2));
            }
        }
        // Спрайты базового слоя не перекрываются, порядок не важен: группируем по текстуре.
        sprites.sort(Comparator.comparing(VertexSprite::sheet));
    }

    /** null, если клетки нет на карте. */
    private static Civ3BaseTerrain terrainAt(MapSnapshot map, int x, int y) {
        TilePos pos = new TilePos(x, y);
        if (!map.grid().contains(pos)) {
            return null;
        }
        TerrainDef terrain = map.baseTerrainAt(pos);
        if (terrain.id().equals("flood_plain")) {
            // Пойма — песок пустыни; зелень вдоль реки дорисовывает слой рек.
            return Civ3BaseTerrain.DESERT;
        }
        return Civ3BaseTerrain.fromId(terrain.id())
                .orElse(terrain.isWater() ? Civ3BaseTerrain.COAST : Civ3BaseTerrain.GRASSLAND);
    }

    /**
     * Пусто, если рисовать спрайтами нельзя: карта не на {@link DiamondGrid} или в установке
     * не хватает листа. Тогда вызывающий рисует заглушки.
     */
    public static Optional<Civ3TerrainRenderer> create(Civ3Install civ3, IsoProjection iso, MapSnapshot map) {
        if (!(map.grid() instanceof DiamondGrid grid)) {
            return Optional.empty();
        }
        Map<Civ3TerrainSheet, RgbaImage> images = new EnumMap<>(Civ3TerrainSheet.class);
        for (Civ3TerrainSheet sheet : Civ3TerrainSheet.values()) {
            Optional<RgbaImage> image = civ3.terrainSheet(sheet);
            if (image.isEmpty()) {
                return Optional.empty();
            }
            images.put(sheet, image.get());
        }
        Map<Civ3TerrainSheet, Texture> textures = new EnumMap<>(Civ3TerrainSheet.class);
        images.forEach((sheet, image) -> textures.put(sheet, toTexture(image)));
        return Optional.of(new Civ3TerrainRenderer(textures, iso, map, grid));
    }

    /** @param dx сдвиг всей карты в мировых координатах: так рисуются её повторы на замкнутом мире */
    public void draw(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        float left = camera.position.x - halfViewW - SPRITE_W - dx;
        float right = camera.position.x + halfViewW - dx;
        float bottom = camera.position.y - halfViewH - SPRITE_H - dy;
        float top = camera.position.y + halfViewH - dy;
        for (VertexSprite sprite : sprites) {
            if (sprite.x() < left || sprite.x() > right || sprite.y() < bottom || sprite.y() > top) {
                continue;
            }
            // Чуть крупнее размера спрайта: иначе при дробном масштабе между ромбами видны точки фона.
            batch.draw(sprite.region(), sprite.x() + dx - SEAM_OVERLAP, sprite.y() + dy - SEAM_OVERLAP / 2,
                    SPRITE_W + 2 * SEAM_OVERLAP, SPRITE_H + SEAM_OVERLAP);
        }
    }

    public static Texture toTexture(RgbaImage image) {
        Pixmap pixmap = new Pixmap(image.width(), image.height(), Pixmap.Format.RGBA8888);
        ByteBuffer pixels = pixmap.getPixels();
        for (int argb : image.argb()) {
            pixels.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
        }
        pixels.flip();
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        return texture;
    }

    @Override
    public void dispose() {
        textures.values().forEach(Texture::dispose);
    }
}
