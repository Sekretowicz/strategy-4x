package dev.game4x.renderproc;

import dev.game4x.rendercommon.Projection;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import dev.game4x.assets.proc.ProcArt;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.TileFeature;

/**
 * Карта на собственной процедурной графике ({@link ProcArt}): грунт плитками, мелководье у берега, реки, затем
 * дороги и надстройки (холмы, горы, лес) сзади вперёд. Для каждой клетки при {@link #update} выбираются
 * картинки, дальше кадр только рисует видимые.
 */
public final class ProcTerrainRenderer {

    private static final String[] KNOWN_GROUNDS = {"grassland", "plains", "desert", "tundra", "flood_plain", "coast",
            "sea", "ocean"};
    private static final float RIVER_ANCHOR_X = 72;
    private static final float RIVER_ANCHOR_Y = 40;

    private final Projection iso;
    private final ProcSprites sprites;

    private MapSnapshot map;
    private GridTopology grid;
    private int viewer = MapSnapshot.NONE;
    private TextureRegion[] base;
    private TextureRegion[] marsh;
    private TextureRegion[] relief;
    private TextureRegion[] cover;
    private TextureRegion[] resource;
    private byte[] shore;
    private byte[] river;
    private byte[] roadKind;
    private byte[] extras;

    private static final int EXTRA_MINE = 1;
    private static final int EXTRA_IRRIGATION = 2;
    private static final int EXTRA_FORTRESS = 4;

    public ProcTerrainRenderer(Projection iso, ProcSprites sprites) {
        this.iso = iso;
        this.sprites = sprites;
    }

    /** Выбирает картинки для каждой клетки по снимку мира. */
    public void update(MapSnapshot snapshot, int viewer) {
        this.map = snapshot;
        this.grid = snapshot.grid();
        this.viewer = viewer;
        int tiles = grid.tileCount();
        int directions = grid.directions();
        int[] near = grid.neighborTable();
        base = new TextureRegion[tiles];
        marsh = new TextureRegion[tiles];
        relief = new TextureRegion[tiles];
        cover = new TextureRegion[tiles];
        resource = new TextureRegion[tiles];
        shore = new byte[tiles];
        river = new byte[tiles];
        roadKind = new byte[tiles];
        extras = new byte[tiles];
        for (int tile = 0; tile < tiles; tile++) {
            int variant = variant(tile);
            TerrainDef ground = map.groundAt(tile);
            String id = ground == null ? "unknown" : ground.id();
            if (!known(id)) {
                id = map.isWater(tile) ? "sea" : "unknown";
            }
            base[tile] = sprites.region("g:" + id + ":" + variant);
            TerrainDef hills = map.reliefAt(tile);
            if (hills != null) {
                String name = hills.id();
                if (name.contains("mount")) {
                    boolean snow = (map.features(tile) & TileFeature.maskOf(TileFeature.SNOW_CAPPED)) != 0;
                    relief[tile] = sprites.region((snow ? "o:snow:" : "o:mountains:") + variant);
                } else {
                    relief[tile] = sprites.region("o:hills:" + variant);
                }
            }
            TerrainDef over = map.coverAt(tile);
            if (over != null) {
                String name = over.id();
                if (name.contains("forest")) {
                    boolean pine = (map.features(tile) & TileFeature.maskOf(TileFeature.PINE_FOREST)) != 0;
                    cover[tile] = sprites.region((pine ? "o:pine:" : "o:forest:") + variant);
                } else if (name.contains("jungle")) {
                    cover[tile] = sprites.region("o:jungle:" + variant);
                } else if (name.contains("marsh") || name.contains("swamp")) {
                    marsh[tile] = sprites.region("o:marsh:" + variant);
                }
            }
            ResourceDef res = map.resourceAt(tile);
            if (res != null) {
                resource[tile] = sprites.resourceIcon(res.id(), res.name());
            }
            boolean water = map.isWater(tile);
            for (int side = 0; side < 4; side++) {
                int other = near[tile * directions + 2 * side + 1];
                if (water && other != GridTopology.NO_TILE && !map.isWater(other)) {
                    shore[tile] |= (byte) (1 << side);
                }
                if ((map.riverSides(tile) & 1 << side) != 0 && (other == GridTopology.NO_TILE || tile < other)) {
                    river[tile] |= (byte) (1 << side);
                }
            }
            if (map.hasImprovement(tile, Job.RAILROAD)) {
                roadKind[tile] = 2;
            } else if (map.hasImprovement(tile, Job.ROAD)) {
                roadKind[tile] = 1;
            }
            if (map.hasImprovement(tile, Job.MINE)) {
                extras[tile] |= EXTRA_MINE;
            }
            if (map.hasImprovement(tile, Job.IRRIGATION)) {
                extras[tile] |= EXTRA_IRRIGATION;
            }
            if (map.hasImprovement(tile, Job.FORTRESS)) {
                extras[tile] |= EXTRA_FORTRESS;
            }
        }
    }

    private static boolean known(String id) {
        for (String known : KNOWN_GROUNDS) {
            if (known.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Вариант картинки клетки: хеш позиции, чтобы одинаковые плитки не выстраивались рядами. */
    private int variant(int tile) {
        int h = grid.x(tile) * 73856093 ^ grid.y(tile) * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return Math.floorMod(h, ProcArt.VARIANTS);
    }

    private boolean onScreen(OrthographicCamera camera, float cx, float cy, float halfViewW, float halfViewH) {
        return Math.abs(cx - camera.position.x) <= halfViewW + 96 && Math.abs(cy - camera.position.y) <= halfViewH + 112;
    }

    /** Грунт, мелководье у берега, болота и реки. Вызывать между {@code batch.begin()} и {@code end()}. */
    public void drawGround(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        for (int tile = 0; tile < base.length; tile++) {
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if (!onScreen(camera, cx, cy, halfViewW, halfViewH) || base[tile] == null) {
                continue;
            }
            // Чуть крупнее клетки: при дробном масштабе между ромбами не должно просвечивать фоном.
            batch.draw(base[tile], cx - 64.6f, cy - 32.4f, ProcArt.TILE_W + 1.2f, ProcArt.TILE_H + 0.8f);
            for (int side = 0; shore[tile] != 0 && side < 4; side++) {
                if ((shore[tile] & 1 << side) != 0) {
                    batch.draw(sprites.region("shore:" + side), cx - 64, cy - 32);
                }
            }
            if (marsh[tile] != null) {
                batch.draw(marsh[tile], cx - ProcArt.SPRITE / 2f, cy - (ProcArt.SPRITE - ProcArt.ANCHOR_Y));
            }
        }
        for (int tile = 0; tile < river.length; tile++) {
            if (river[tile] == 0) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if (!onScreen(camera, cx, cy, halfViewW, halfViewH)) {
                continue;
            }
            for (int side = 0; side < 4; side++) {
                if ((river[tile] & 1 << side) != 0) {
                    batch.draw(sprites.region("river:" + side), cx - RIVER_ANCHOR_X, cy - RIVER_ANCHOR_Y);
                }
            }
        }
    }

    /**
     * Дороги и железные дороги линиями от центра клетки к центру соседней с дорогой. Вызывать между
     * {@code shapes.begin(Filled)} и {@code end()}.
     */
    public void drawRoads(ShapeRenderer shapes, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        int[] near = grid.neighborTable();
        int directions = grid.directions();
        for (int tile = 0; tile < roadKind.length; tile++) {
            if (roadKind[tile] == 0) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if (!onScreen(camera, cx, cy, halfViewW, halfViewH) || !visibleTile(tile)) {
                continue;
            }
            boolean city = map.cityAt(tile) != MapSnapshot.NONE;
            boolean linked = false;
            for (int d = 0; d < directions; d++) {
                int other = near[tile * directions + d];
                if (other == GridTopology.NO_TILE || other < tile || roadKind[other] == 0) {
                    continue;
                }
                linked = true;
                float ox = cx + (grid.x(other) - grid.x(tile) + wrapFix(grid.x(other) - grid.x(tile))) * iso.halfW();
                float oy = cy - (grid.y(other) - grid.y(tile) + wrapFixY(grid.y(other) - grid.y(tile))) * iso.halfH();
                segment(shapes, cx, cy - 2, ox, oy - 2, Math.min(roadKind[tile], roadKind[other]) == 2);
            }
            if (!linked && !city) {
                shapes.setColor(150, 112, 70, 1);
                shapes.rect(cx - 3, cy - 4, 6, 3);
            }
        }
    }

    /** На замкнутой карте соседа за швом нужно сдвинуть на период карты, иначе линия протянется через всю карту. */
    private float wrapFix(int delta) {
        int width = grid.width();
        if (grid.wrapsX() && Math.abs(delta) > width / 2) {
            return delta > 0 ? -width : width;
        }
        return 0;
    }

    private float wrapFixY(int delta) {
        int height = grid.height();
        if (grid.wrapsY() && Math.abs(delta) > height / 2) {
            return delta > 0 ? -height : height;
        }
        return 0;
    }

    private void segment(ShapeRenderer shapes, float x1, float y1, float x2, float y2, boolean rail) {
        if (rail) {
            shapes.setColor(0.18f, 0.18f, 0.2f, 1f);
            shapes.rectLine(x1, y1, x2, y2, 5f);
            shapes.setColor(0.75f, 0.75f, 0.78f, 1f);
            shapes.rectLine(x1, y1, x2, y2, 1.6f);
        } else {
            shapes.setColor(0.42f, 0.3f, 0.18f, 1f);
            shapes.rectLine(x1, y1, x2, y2, 5f);
            shapes.setColor(0.82f, 0.68f, 0.45f, 1f);
            shapes.rectLine(x1, y1, x2, y2, 3f);
        }
    }

    private boolean visibleTile(int tile) {
        return viewer == MapSnapshot.NONE || map.sight().explored(viewer, tile);
    }

    /**
     * Холмы, горы, лес, улучшения и ресурсы сзади вперёд: номера клеток идут по строкам сверху вниз, а надстройка
     * выше своей клетки, поэтому нижняя строка закрывает верхнюю. Вызывать между {@code batch.begin()} и {@code end()}.
     */
    public void drawObjects(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        float lift = ProcArt.SPRITE - ProcArt.ANCHOR_Y;
        for (int tile = 0; tile < relief.length; tile++) {
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if (!onScreen(camera, cx, cy, halfViewW, halfViewH) || !visibleTile(tile)) {
                continue;
            }
            if (relief[tile] != null) {
                batch.draw(relief[tile], cx - ProcArt.SPRITE / 2f, cy - lift);
            }
            if (cover[tile] != null) {
                batch.draw(cover[tile], cx - ProcArt.SPRITE / 2f, cy - lift);
            }
            if (extras[tile] != 0) {
                drawExtras(batch, extras[tile], cx, cy);
            }
            if (resource[tile] != null) {
                sprites.drawResource(batch, resource[tile], cx + 22, cy - 6);
            }
        }
    }

    private void drawExtras(SpriteBatch batch, int mask, float cx, float cy) {
        float x = cx - 30;
        if ((mask & EXTRA_MINE) != 0) {
            small(batch, "26cf", x, cy - 6);
            x -= 12;
        }
        if ((mask & EXTRA_IRRIGATION) != 0) {
            small(batch, "1f4a7", x, cy - 6);
            x -= 12;
        }
        if ((mask & EXTRA_FORTRESS) != 0) {
            small(batch, "1f3f0", x, cy - 6);
        }
    }

    private void small(SpriteBatch batch, String code, float x, float y) {
        TextureRegion icon = sprites.emoji(code);
        if (icon != null) {
            batch.setColor(Color.WHITE);
            batch.draw(icon, x - 8, y - 8, 16, 16);
        }
    }
}
