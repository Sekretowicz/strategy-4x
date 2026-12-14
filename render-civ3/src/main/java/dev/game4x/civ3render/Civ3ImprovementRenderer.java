package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.data.Job;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.view.MapSnapshot;

import java.util.Arrays;
import java.util.Optional;

/**
 * Улучшения клеток спрайтами Civ3: орошение, дороги, шахты, крепости — и лагеря варваров, которые
 * в оригинале нарисованы в том же листе построек.
 *
 * <p>Дорога — лист {@code roads.pcx} 16×16 клеток: номер спрайта — маска восьми соседей, к которым
 * дорога тянется (с севера-востока по часовой стрелке). Город для дороги — тоже дорога. Орошение —
 * лист 4×4 под свой грунт; номер — маска четырёх соседей через сторону, которые тоже орошены.
 * Шахта — одна картинка из {@code TerrainBuildings.PCX}. Железная дорога — лист {@code railroads.pcx}
 * с той же раскладкой, что у дорог (семнадцатая строка листа не используется): маска — соседи с железной
 * дорогой, а к соседям, у которых дорога простая, под рельсами рисуется кусок простой дороги.
 * Точка победы — картинка {@code x_victory.pcx} (обелиск на углу клетки).
 */
public final class Civ3ImprovementRenderer implements Disposable {

    private static final int W = 128;
    private static final int H = 64;
    /** Шахта в листе построек: третий столбец, вторая строка. */
    private static final int MINE_X = 2 * W;
    private static final int MINE_Y = H;
    /** Крепость там же: первый столбец, первая строка. */
    private static final int FORTRESS_X = 0;
    private static final int FORTRESS_Y = 0;
    /** Колония там же: второй столбец, строка — эпоха владельца. */
    private static final int COLONY_X = W;
    /** Лагерь варваров там же: третий столбец, первая строка (лист Conquests — четыре столбца). */
    private static final int CAMP_X = 2 * W;
    private static final int CAMP_Y = 0;
    /** Биты маски дороги по сдвигу к соседу в координатах сетки: СВ, В, ЮВ, Ю, ЮЗ, З, СЗ, С. */
    private static final int[][] ROAD_STEPS = {{1, -1}, {2, 0}, {1, 1}, {0, 2}, {-1, 1}, {-2, 0}, {-1, -1}, {0, -2}};
    /** Биты маски орошения: СЗ, СВ, ЮЗ, ЮВ. */
    private static final int[][] IRRIGATION_STEPS = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};

    private final IsoProjection iso;
    private final Optional<Texture> roads;
    private final Optional<Texture> railroads;
    private final Optional<Texture> victory;
    private final Optional<Texture> buildings;
    /** Аэродромы: первая строка листа PTW — индустриальный и современный, клетки как у остальных. */
    private final Optional<Texture> airfields;
    /** Листы орошения: обычный (луг), пустыня, равнина, тундра. */
    private final Optional<Texture>[] irrigation;

    /** Спрайты текущей карты: левый нижний угол, лист и вырезка. */
    private float[] x = new float[0];
    private float[] y = new float[0];
    private Texture[] sheet = new Texture[0];
    private short[] sourceX = new short[0];
    private short[] sourceY = new short[0];
    private int count;

    @SuppressWarnings("unchecked")
    public Civ3ImprovementRenderer(Optional<Civ3Install> civ3, IsoProjection iso) {
        this.iso = iso;
        this.roads = load(civ3, "Art/Terrain/roads.pcx");
        this.railroads = load(civ3, "Art/Terrain/railroads.pcx");
        this.victory = load(civ3, "Art/Terrain/x_victory.pcx");
        this.buildings = load(civ3, "Art/Terrain/TerrainBuildings.PCX");
        this.airfields = load(civ3, "Art/Terrain/x_airfields and detect.PCX");
        this.irrigation = new Optional[] {
                 load(civ3, "Art/Terrain/irrigation.pcx"),
                 load(civ3, "Art/Terrain/irrigation DESETT.pcx"),
                 load(civ3, "Art/Terrain/irrigation PLAINS.pcx"),
                 load(civ3, "Art/Terrain/irrigation TUNDRA.pcx"),
        };
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    private void add(float left, float bottom, Texture texture, int fromX, int fromY) {
        if (count == x.length) {
            int size = Math.max(64, count * 2);
            x = Arrays.copyOf(x, size);
            y = Arrays.copyOf(y, size);
            sheet = Arrays.copyOf(sheet, size);
            sourceX = Arrays.copyOf(sourceX, size);
            sourceY = Arrays.copyOf(sourceY, size);
        }
        x[count] = left;
        y[count] = bottom;
        sheet[count] = texture;
        sourceX[count] = (short) fromX;
        sourceY[count++] = (short) fromY;
    }

    /**
     * Пересобирает спрайты по новому снимку мира; вызывать, когда мир изменился.
     *
     * @param viewer игрок, чьими глазами смотреть сквозь туман войны: улучшения — какими он их знает, лагеря
     *               варваров — только в обзоре; {@link MapSnapshot#NONE} — всё как есть
     */
    public void update(MapSnapshot map, int viewer) {
        count = 0;
        GridTopology grid = map.grid();
        // Орошение лежит под дорогой, шахта — поверх: три прохода дают нужный порядок.
        for (int pass = 0; pass < 3; pass++) {
            for (int tile = 0; tile < grid.tileCount(); tile++) {
                float left = iso.worldX(grid.x(tile), grid.y(tile)) - W / 2f;
                float bottom = iso.worldY(grid.x(tile), grid.y(tile)) - H / 2f;
                if (pass == 0 && map.sight().knowsImprovement(viewer, tile, Job.IRRIGATION)) {
                    Optional<Texture> texture = irrigation[switch (map.groundAt(tile).id()) {
                        case "desert" -> 1;
                        case "plains" -> 2;
                        case "tundra" -> 3;
                        default -> 0;
                    }];
                    int mask = mask(map, viewer, grid, tile, IRRIGATION_STEPS, Job.IRRIGATION, false);
                    texture.or(() -> irrigation[0]).ifPresent(t -> add(left, bottom, t, mask % 4 * W, mask / 4 * H));
                } else if (pass == 1 && map.sight().knowsImprovement(viewer, tile, Job.RAILROAD) && railroads.isPresent()) {
                    int rails = mask(map, viewer, grid, tile, ROAD_STEPS, Job.RAILROAD, true);
                    int plain = mask(map, viewer, grid, tile, ROAD_STEPS, Job.ROAD, true) & ~rails;
                    if (plain != 0) {
                        roads.ifPresent(t -> add(left, bottom, t, (plain & 0xF) * W, (plain >> 4) * H));
                    }
                    add(left, bottom, railroads.get(), (rails & 0xF) * W, (rails >> 4) * H);
                } else if (pass == 1 && map.sight().knowsImprovement(viewer, tile, Job.ROAD)) {
                    int mask = mask(map, viewer, grid, tile, ROAD_STEPS, Job.ROAD, true);
                    roads.ifPresent(t -> add(left, bottom, t, (mask & 0xF) * W, (mask >> 4) * H));
                } else if (pass == 2 && map.sight().knowsImprovement(viewer, tile, Job.AIRFIELD)) {
                    // Современная полоса — с четвёртой эпохи владельца земли; на ничьей клетке — индустриальная.
                    int owner = map.sight().knownOwner(viewer, tile);
                    int modern = owner != MapSnapshot.NONE && map.players().playerEra(owner) >= 3 ? W : 0;
                    airfields.ifPresent(t -> add(left, bottom, t, modern, 0));
                } else if (pass == 2 && map.sight().knowsImprovement(viewer, tile, Job.FORTRESS)) {
                    // Крепость заслоняет шахту: на одной клетке рисуется что-то одно.
                    buildings.ifPresent(t -> add(left, bottom, t, FORTRESS_X, FORTRESS_Y));
                } else if (pass == 2 && map.sight().knowsImprovement(viewer, tile, Job.MINE)) {
                    buildings.ifPresent(t -> add(left, bottom, t, MINE_X, MINE_Y));
                }
            }
        }
        for (int colony = 0; colony < map.players().colonyCount(); colony++) {
            int tile = map.players().colonyTile(colony);
            if (!map.sight().explored(viewer, tile)) {
                continue;
            }
            float left = iso.worldX(grid.x(tile), grid.y(tile)) - W / 2f;
            float bottom = iso.worldY(grid.x(tile), grid.y(tile)) - H / 2f;
            int era = Math.max(0, Math.min(3, map.players().playerEra(map.players().colonyOwner(colony))));
            buildings.ifPresent(t -> add(left, bottom, t, COLONY_X, era * H));
        }
        for (int location = 0; location < map.outcome().victoryLocationCount(); location++) {
            int tile = map.outcome().victoryLocationTile(location);
            if (!map.sight().explored(viewer, tile)) {
                continue;
            }
            float left = iso.worldX(grid.x(tile), grid.y(tile)) - W / 2f;
            float bottom = iso.worldY(grid.x(tile), grid.y(tile)) - H / 2f;
            victory.ifPresent(t -> add(left, bottom, t, 0, 0));
        }
        for (int camp = 0; camp < map.units().campCount(); camp++) {
            int tile = map.units().campTile(camp);
            if (!map.sight().visible(viewer, tile)) {
                continue;
            }
            float left = iso.worldX(grid.x(tile), grid.y(tile)) - W / 2f;
            float bottom = iso.worldY(grid.x(tile), grid.y(tile)) - H / 2f;
            buildings.filter(t -> t.getWidth() >= CAMP_X + W).ifPresent(t -> add(left, bottom, t, CAMP_X, CAMP_Y));
        }
    }

    /** Маска соседей клетки с таким же улучшением; {@code cities} — считать ли город за улучшение. */
    private static int mask(MapSnapshot map, int viewer, GridTopology grid, int tile, int[][] steps, Job job,
                            boolean cities) {
        int mask = 0;
        for (int bit = 0; bit < steps.length; bit++) {
            TilePos pos = new TilePos(grid.x(tile) + steps[bit][0], grid.y(tile) + steps[bit][1]);
            int next = grid.contains(pos) ? grid.indexOf(pos) : GridTopology.NO_TILE;
            if (next != GridTopology.NO_TILE
                    && (map.sight().knowsImprovement(viewer, next, job) || cities && (map.sight().visible(viewer, next)
                    ? map.cityAt(next) != MapSnapshot.NONE
                    : map.sight().rememberedCityAt(viewer, next) != MapSnapshot.NONE))) {
                mask |= 1 << bit;
            }
        }
        return mask;
    }

    /** Улучшения одной клетки (картинка в окне сведений о клетке): без соседей. */
    public void drawTile(SpriteBatch batch, int tileX, int tileY) {
        float left = iso.worldX(tileX, tileY) - W / 2f;
        float bottom = iso.worldY(tileX, tileY) - H / 2f;
        for (int i = 0; i < count; i++) {
            if (x[i] == left && y[i] == bottom) {
                batch.draw(sheet[i], x[i], y[i], W, H, sourceX[i], sourceY[i], W, H, false, false);
            }
        }
    }

    /** @param dx сдвиг всей карты в мировых координатах: так рисуются её повторы на замкнутом мире */
    public void draw(SpriteBatch batch, OrthographicCamera camera, float dx, float dy) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2;
        float halfViewH = camera.viewportHeight * camera.zoom / 2;
        float left = camera.position.x - halfViewW - W - dx;
        float right = camera.position.x + halfViewW - dx;
        float bottom = camera.position.y - halfViewH - H - dy;
        float top = camera.position.y + halfViewH - dy;
        for (int i = 0; i < count; i++) {
            if (x[i] < left || x[i] > right || y[i] < bottom || y[i] > top) {
                continue;
            }
            batch.draw(sheet[i], x[i] + dx, y[i] + dy, W, H, sourceX[i], sourceY[i], W, H, false, false);
        }
    }

    @Override
    public void dispose() {
        roads.ifPresent(Texture::dispose);
        railroads.ifPresent(Texture::dispose);
        victory.ifPresent(Texture::dispose);
        buildings.ifPresent(Texture::dispose);
        airfields.ifPresent(Texture::dispose);
        for (Optional<Texture> texture : irrigation) {
            texture.ifPresent(Texture::dispose);
        }
    }
}
