package dev.game4x.rendercommon;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

/**
 * Картинка мини-карты: точка на клетку, цвет по рельефу, территория подкрашена цветом владельца, города белые. Одна на оба
 * рендера и экраны советников: собирается при каждом снимке мира и отдаётся тем, кто её рисует.
 */
public final class MinimapImage implements Disposable {
    private Texture minimap;

    /**
     * Перерисовывает мини-карту по новому снимку мира.
     *
     * @param viewer игрок, чьими глазами смотреть сквозь туман войны: неразведанное — чёрное, владельцы и
     *               города — какими он их знает; {@link MapSnapshot#NONE} — всё как есть
     */
    public void update(MapSnapshot map, Color[] playerColors, int viewer) {
        GridTopology grid = map.grid();
        Pixmap pixmap = new Pixmap(grid.width(), grid.height(), Pixmap.Format.RGBA8888);
        pixmap.setColor(0, 0, 0, 1);
        pixmap.fill();
        // На сетке ромбов клетка занимает две точки в строке; на квадратной — одну.
        int span = Math.max(1, grid.width() * grid.height() / Math.max(1, grid.tileCount()));
        Color color = new Color();
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (!map.sight().explored(viewer, tile)) {
                continue;
            }
            terrainColor(map, tile, color);
            int owner = map.sight().knownOwner(viewer, tile);
            if (owner != MapSnapshot.NONE) {
                color.lerp(playerColors[owner % playerColors.length], 0.55f);
            }
            if (map.sight().visible(viewer, tile) ? map.cityAt(tile) != MapSnapshot.NONE
                    : map.sight().rememberedCityAt(viewer, tile) != MapSnapshot.NONE) {
                color.set(Color.WHITE);
            }
            pixmap.setColor(color);
            for (int i = 0; i < span; i++) {
                pixmap.drawPixel(Math.floorMod(grid.x(tile) + i, grid.width()), grid.y(tile));
            }
        }
        if (minimap != null) {
            minimap.dispose();
        }
        minimap = new Texture(pixmap);
        minimap.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pixmap.dispose();
    }

    /** Мини-карта последнего снимка мира или {@code null}: её же показывает военный советник. */
    public Texture texture() {
        return minimap;
    }

    private static void terrainColor(MapSnapshot map, int tile, Color out) {
        String relief = map.reliefAt(tile) == null ? "" : map.reliefAt(tile).id();
        String cover = map.coverAt(tile) == null ? "" : map.coverAt(tile).id();
        switch (map.groundAt(tile).id()) {
            case "ocean" -> out.set(0.05f, 0.25f, 0.42f, 1);
            case "sea" -> out.set(0.10f, 0.38f, 0.52f, 1);
            case "coast" -> out.set(0.22f, 0.55f, 0.62f, 1);
            case "desert", "flood_plain" -> out.set(0.82f, 0.74f, 0.48f, 1);
            case "plains" -> out.set(0.68f, 0.64f, 0.34f, 1);
            case "tundra" -> out.set(0.80f, 0.82f, 0.78f, 1);
            default -> out.set(map.isWater(tile) ? 0.15f : 0.38f, map.isWater(tile) ? 0.45f : 0.56f,
                    map.isWater(tile) ? 0.58f : 0.24f, 1);
        }
        if (relief.equals("mountains") || relief.equals("volcano")) {
            out.set(0.48f, 0.42f, 0.38f, 1);
        } else if (relief.equals("hills")) {
            out.lerp(0.45f, 0.36f, 0.22f, 1, 0.5f);
        }
        if (cover.equals("forest") || cover.equals("jungle")) {
            out.lerp(0.12f, 0.34f, 0.12f, 1, 0.6f);
        }
    }

    @Override
    public void dispose() {
        if (minimap != null) {
            minimap.dispose();
            minimap = null;
        }
    }
}
