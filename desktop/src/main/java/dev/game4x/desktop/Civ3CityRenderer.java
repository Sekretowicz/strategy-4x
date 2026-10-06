package dev.game4x.desktop;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

import java.util.Optional;

/**
 * Города и границы территорий. Город — спрайт Civ3 из листа {@code Art/Cities/rEURO.pcx}
 * (три столбца — посёлок, город, мегаполис; берётся первая эпоха) и подпись с именем и размером.
 * Граница — пунктир Civ3 из листа {@code Art/Terrain/Territory.pcx}, перекрашенный в цвет игрока,
 * по сторонам клеток, за которыми территория уже не его; без Civ3 — простая линия.
 *
 * <p>Пересобирается целиком на каждый новый снимок мира: городов немного.
 */
final class Civ3CityRenderer implements Disposable {

    private static final int CELL_W = 167;
    private static final int CELL_H = 95;
    /** Дальше этого масштаба подписи не читаются и только мешают. */
    private static final float MAX_LABEL_ZOOM = 5f;

    /** Лист границ: два столбца (ровная местность, возвышенности), четыре строки — стороны клетки. */
    private static final int BORDER_W = 128;
    private static final int BORDER_H = 72;
    /** Строка листа для стороны клетки в порядке ядра: СВ, ЮВ, ЮЗ, СЗ. */
    private static final int[] BORDER_ROW = {1, 3, 2, 0};

    private final Optional<Texture> texture;
    private final Optional<RgbaImage> borderSheet;
    /** Лист границ, перекрашенный под каждого игрока; заводится, когда игрок впервые нужен. */
    private final Texture[] borderTextures;
    /** Для каждого отрезка границы: клетка, сторона и рисовать ли вариант для возвышенностей. */
    private int[] borderTile = new int[0];
    private byte[] borderSide = new byte[0];
    private final IsoProjection iso;
    private final GridTopology grid;
    private final Color[] playerColors;
    private final GlyphLayout layout = new GlyphLayout();

    private MapSnapshot map;
    /** Отрезки границ: по четыре числа на отрезок (x1, y1, x2, y2) и владелец отрезка. */
    private float[] borders = new float[0];
    private byte[] borderOwner = new byte[0];
    private int borderCount;

    Civ3CityRenderer(Optional<Civ3Install> civ3, IsoProjection iso, MapSnapshot map, Color[] playerColors) {
        this.texture = civ3.flatMap(install -> install.art("Art/Cities/rEURO.pcx")).map(Civ3TerrainRenderer::toTexture);
        this.borderSheet = civ3.flatMap(install -> install.art("Art/Terrain/Territory.pcx"));
        this.borderTextures = new Texture[playerColors.length];
        this.iso = iso;
        this.grid = map.grid();
        this.playerColors = playerColors;
        update(map);
    }

    /** Берёт новый снимок мира: города и границы пересчитываются. */
    void update(MapSnapshot snapshot) {
        map = snapshot;
        borderCount = 0;
        if (!(grid instanceof CornerTopology corners)) {
            return;
        }
        float hw = iso.halfW();
        float hh = iso.halfH();
        // Углы клетки по кругу: верхний, правый, нижний, левый; сторона k идёт от угла k к углу k + 1.
        float[] cornerX = {0, hw, 0, -hw};
        float[] cornerY = {hh, 0, -hh, 0};
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int owner = map.tileOwner(tile);
            if (owner == MapSnapshot.NONE) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile));
            float cy = iso.worldY(grid.x(tile), grid.y(tile));
            for (int side = 0; side < CornerTopology.SIDES; side++) {
                int other = corners.sideNeighbor(tile, side);
                if (other != GridTopology.NO_TILE && map.tileOwner(other) == owner) {
                    continue;
                }
                if (borderCount == borderOwner.length) {
                    int size = Math.max(64, borderCount * 2);
                    borders = java.util.Arrays.copyOf(borders, size * 4);
                    borderOwner = java.util.Arrays.copyOf(borderOwner, size);
                    borderTile = java.util.Arrays.copyOf(borderTile, size);
                    borderSide = java.util.Arrays.copyOf(borderSide, size);
                }
                // По гребню между двумя возвышенностями граница идёт дугой — своим спрайтом.
                boolean hilly = map.reliefIndex(tile) != MapSnapshot.NO_TYPE && other != GridTopology.NO_TILE
                        && map.reliefIndex(other) != MapSnapshot.NO_TYPE;
                borderTile[borderCount] = tile;
                borderSide[borderCount] = (byte) (side + (hilly ? CornerTopology.SIDES : 0));
                int next = (side + 1) % CornerTopology.SIDES;
                // Чуть внутрь клетки, чтобы границы соседей не сливались в одну линию.
                borders[borderCount * 4] = cx + cornerX[side] * 0.94f;
                borders[borderCount * 4 + 1] = cy + cornerY[side] * 0.94f;
                borders[borderCount * 4 + 2] = cx + cornerX[next] * 0.94f;
                borders[borderCount * 4 + 3] = cy + cornerY[next] * 0.94f;
                borderOwner[borderCount++] = (byte) owner;
            }
        }
    }

    /** Есть ли лист границ Civ3; иначе границы рисуются линиями через {@link #drawBorderLines}. */
    boolean hasBorderSprites() {
        return borderSheet.isPresent();
    }

    /** Границы пунктиром Civ3; вызывать между {@code batch.begin()} и {@code end()}, до городов. */
    void drawBorders(SpriteBatch batch, float dx, float dy) {
        if (borderSheet.isEmpty()) {
            return;
        }
        for (int i = 0; i < borderCount; i++) {
            int player = borderOwner[i] % playerColors.length;
            if (borderTextures[player] == null) {
                borderTextures[player] = tinted(borderSheet.get(), playerColors[player]);
            }
            int tile = borderTile[i];
            int side = borderSide[i] % CornerTopology.SIDES;
            int column = borderSide[i] / CornerTopology.SIDES;
            // Как все спрайты клеток выше самой клетки: низ спрайта — в нижнем углу клетки.
            batch.draw(borderTextures[player],
                    iso.worldX(grid.x(tile), grid.y(tile)) - BORDER_W / 2f + dx,
                    iso.worldY(grid.x(tile), grid.y(tile)) - iso.halfH() + dy,
                    BORDER_W, BORDER_H,
                    column * BORDER_W, BORDER_ROW[side] * BORDER_H, BORDER_W, BORDER_H, false, false);
        }
    }

    /**
     * Лист границ в цвете игрока. В листе пунктир нарисован жёлтым и красным — они заменяются
     * цветом игрока и его затемнённым вариантом; серый ромб-подложка становится прозрачным.
     */
    private static Texture tinted(RgbaImage sheet, Color color) {
        int[] source = sheet.argb();
        int[] pixels = new int[source.length];
        // Середина первого ромба листа заведомо залита подложкой.
        int backdrop = source[(BORDER_H - 32) * sheet.width() + BORDER_W / 2] & 0xFFFFFF;
        int main = Color.rgb888(color);
        int shade = Color.rgb888(color.r * 0.8f, color.g * 0.8f, color.b * 0.8f);
        for (int i = 0; i < source.length; i++) {
            int argb = source[i];
            int r = argb >> 16 & 0xFF;
            int g = argb >> 8 & 0xFF;
            int b = argb & 0xFF;
            if ((argb & 0xFFFFFF) == backdrop) {
                pixels[i] = 0;
            } else if (r > 200 && g > 200 && b < 90) {
                pixels[i] = argb & 0xFF000000 | main;
            } else if (r > 200 && g < 90 && b < 90) {
                pixels[i] = argb & 0xFF000000 | shade;
            } else {
                pixels[i] = argb;
            }
        }
        return Civ3TerrainRenderer.toTexture(new RgbaImage(sheet.width(), sheet.height(), pixels));
    }

    /** Границы простыми линиями — когда листа Civ3 нет; вызывать между {@code shapes.begin(Line)} и {@code end()}. */
    void drawBorderLines(ShapeRenderer shapes, float dx, float dy) {
        for (int i = 0; i < borderCount; i++) {
            shapes.setColor(playerColors[borderOwner[i] % playerColors.length]);
            shapes.line(borders[i * 4] + dx, borders[i * 4 + 1] + dy, borders[i * 4 + 2] + dx, borders[i * 4 + 3] + dy);
        }
    }

    /** Спрайты городов; без установленной Civ3 ничего не рисует — тогда города видны по подписям. */
    void drawCities(SpriteBatch batch, float dx, float dy) {
        if (texture.isEmpty()) {
            return;
        }
        for (int city = 0; city < map.cityCount(); city++) {
            int tile = map.cityTile(city);
            TextureRegion region = new TextureRegion(texture.get(), map.citySizeLevel(city) * CELL_W, 0, CELL_W, CELL_H);
            batch.draw(region, iso.worldX(grid.x(tile), grid.y(tile)) - CELL_W / 2f + dx,
                    iso.worldY(grid.x(tile), grid.y(tile)) - CELL_H / 2f + dy);
        }
    }

    /** Подписи: имя и размер города цветом владельца, под городом; размер текста на экране постоянный. */
    void drawLabels(SpriteBatch batch, BitmapFont font, OrthographicCamera camera, float dx, float dy) {
        if (camera.zoom > MAX_LABEL_ZOOM) {
            return;
        }
        float oldScaleX = font.getData().scaleX;
        float oldScaleY = font.getData().scaleY;
        font.getData().setScale(oldScaleX * camera.zoom, oldScaleY * camera.zoom);
        for (int city = 0; city < map.cityCount(); city++) {
            int tile = map.cityTile(city);
            String text = (map.isCapital(city) ? "* " : "") + map.cityName(city) + "  " + map.cityPopulation(city);
            layout.setText(font, text);
            float x = iso.worldX(grid.x(tile), grid.y(tile)) - layout.width / 2 + dx;
            float y = iso.worldY(grid.x(tile), grid.y(tile)) - iso.halfH() * 0.9f + dy;
            font.setColor(Color.BLACK);
            font.draw(batch, text, x + camera.zoom, y - camera.zoom);
            font.setColor(playerColors[map.cityOwner(city) % playerColors.length]);
            font.draw(batch, text, x, y);
        }
        font.getData().setScale(oldScaleX, oldScaleY);
        font.setColor(Color.WHITE);
    }

    @Override
    public void dispose() {
        for (Texture tinted : borderTextures) {
            if (tinted != null) {
                tinted.dispose();
            }
        }
        texture.ifPresent(Texture::dispose);
    }
}
