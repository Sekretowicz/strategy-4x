package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

import java.util.Map;
import java.util.Optional;

/**
 * Ресурсы значками Civ3: лист {@code resources.pcx}, значки 50×50 по шесть в строке. Значок
 * рисуется по центру клетки поверх всего рельефа.
 */
public final class Civ3ResourceRenderer implements Disposable {

    private static final int ICON = 50;
    private static final int COLUMNS = 6;

    private final Optional<Texture> texture;
    /** Спрайты массивами: левый нижний угол и вырезка из листа для каждой клетки с ресурсом. */
    private final float[] x;
    private final float[] y;
    private final TextureRegion[] regions;
    private final int count;

    /** @param icons номер значка в листе по id ресурса; ресурс без значка не рисуется */
    public Civ3ResourceRenderer(Civ3Install civ3, IsoProjection iso, MapSnapshot map, Map<String, Integer> icons) {
        GridTopology grid = map.grid();
        texture = civ3.art("Art/resources.pcx").map(Civ3TerrainRenderer::toTexture);
        int tiles = grid.tileCount();
        float[] xs = new float[tiles];
        float[] ys = new float[tiles];
        TextureRegion[] found = new TextureRegion[tiles];
        // Вырезка для каждого типа ресурса карты — одна на все его клетки.
        TextureRegion[] byType = new TextureRegion[map.resourceTypes().size()];
        int n = 0;
        for (int tile = 0; tile < tiles && texture.isPresent(); tile++) {
            int type = map.resourceIndex(tile);
            if (type == MapSnapshot.NO_TYPE) {
                continue;
            }
            if (byType[type] == null) {
                Integer icon = icons.get(map.resourceTypes().get(type).id());
                if (icon == null || icon < 0 || (icon / COLUMNS + 1) * ICON > texture.get().getHeight()) {
                    continue;
                }
                byType[type] = new TextureRegion(texture.get(), icon % COLUMNS * ICON, icon / COLUMNS * ICON, ICON, ICON);
            }
            xs[n] = iso.worldX(grid.x(tile), grid.y(tile)) - ICON / 2f;
            ys[n] = iso.worldY(grid.x(tile), grid.y(tile)) - ICON / 2f;
            found[n++] = byType[type];
        }
        x = xs;
        y = ys;
        regions = found;
        count = n;
    }

    /** Значок ресурса одной клетки (картинка в окне сведений о клетке). */
    public void drawTile(SpriteBatch batch, float worldX, float worldY) {
        for (int i = 0; i < count; i++) {
            if (x[i] == worldX - ICON / 2f && y[i] == worldY - ICON / 2f) {
                batch.draw(regions[i], x[i], y[i]);
            }
        }
    }

    /** @param dx сдвиг всей карты в мировых координатах: так рисуются её повторы на замкнутом мире */
    public void draw(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        float left = camera.position.x - halfViewW - ICON - dx;
        float right = camera.position.x + halfViewW - dx;
        float bottom = camera.position.y - halfViewH - ICON - dy;
        float top = camera.position.y + halfViewH - dy;
        for (int i = 0; i < count; i++) {
            if (x[i] < left || x[i] > right || y[i] < bottom || y[i] > top) {
                continue;
            }
            batch.draw(regions[i], x[i] + dx, y[i] + dy);
        }
    }

    @Override
    public void dispose() {
        texture.ifPresent(Texture::dispose);
    }
}
