package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import dev.game4x.rendercommon.FallbackPainter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.civ3.Civ3Flic;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Города и границы территорий. Город — спрайт Civ3 из листа {@code Art/Cities/r*.pcx} культурной
 * группы владельца (три столбца — посёлок, город, мегаполис; строка — эпоха владельца); таблички
 * рисует {@link CityLabels}.
 * Граница — пунктир Civ3 из листа {@code Art/Terrain/Territory.pcx}, перекрашенный в цвет игрока,
 * по сторонам клеток, за которыми территория уже не его; без Civ3 — простая линия.
 *
 * <p>Пересобирается целиком на каждый новый снимок мира: городов немного.
 */
public final class Civ3CityRenderer implements Disposable {

    private static final int CELL_W = 167;
    private static final int CELL_H = 95;

    /** Лист границ: два столбца (ровная местность, возвышенности), четыре строки — стороны клетки. */
    private static final int BORDER_W = 128;
    private static final int BORDER_H = 72;
    /** Строка листа для стороны клетки в порядке ядра: СВ, ЮВ, ЮЗ, СЗ. */
    private static final int[] BORDER_ROW = {1, 3, 2, 0};

    /** Листы городов по культурной группе: американская, европейская, средиземноморская, ближневосточная, азиатская. */
    private static final String[] SHEETS = {"rAMER", "rEURO", "rROMAN", "rMIDEAST", "rASIAN"};
    private static final int ERAS = 4;
    private final Optional<Texture>[] textures;
    private final CitizenHeads cultures;
    private final Optional<RgbaImage> borderSheet;
    /** Лист границ, перекрашенный под каждого игрока; заводится, когда игрок впервые нужен. */
    private final Texture[] borderTextures;
    /** Для каждого отрезка границы: клетка, сторона и рисовать ли вариант для возвышенностей. */
    private int[] borderTile = new int[0];
    private byte[] borderSide = new byte[0];
    private final IsoProjection iso;
    private final GridTopology grid;
    private final Color[] playerColors;

    /** Собственная графика проекта: рисует города, когда листов Civ3 нет. */
    private FallbackPainter proc;
    /** Стиль застройки для собственной графики по игроку; его выбирает клиент, здесь это просто число. */
    private int[] procStyles = new int[0];
    private MapSnapshot map;
    /** Чьими глазами рисуется карта: под туманом — запомненные города и границы; {@link MapSnapshot#NONE} — всё как есть. */
    private int viewer = MapSnapshot.NONE;
    /** Отрезки границ: по четыре числа на отрезок (x1, y1, x2, y2) и владелец отрезка. */
    private float[] borders = new float[0];
    private byte[] borderOwner = new byte[0];
    private int borderCount;

    /** @param cultures знает культурную группу каждого игрока */
    @SuppressWarnings("unchecked")
    /** Ролики оригинала: дым и огонь над городом в беспорядках, фейерверк над празднующим. */
    private static final String DISORDER_FLIC = "Art/Animations/Disorder/CivilDisorder.flc";
    private static final String FIREWORKS_FLIC = "Art/Animations/Fireworks/Fireworks.flc";
    /**
     * Цвет дыма: плотная сердцевина клубов в ролике серая (около 0x60–0x80), а у полупрозрачных
     * краёв своего цвета в файле нет — берём тот же серый, иначе дым выходит белым паром.
     */
    private static final int SMOKE_RGB = 0x5C5C5C;
    private final Effect disorder;
    private final Effect fireworks;
    /**
     * Ромбы-значки у города, как в оригинале: меч — казармы, якорь — гавань, самолёт — аэропорт.
     * Листы {@code airAndHarb.pcx} (самолёт, якорь) и {@code barracks.pcx} из Conquests (меч): клетки
     * {@link #BADGE_W}×{@link #BADGE_H} через линию сетки. Места сняты со снимка оригинала: якорь слева
     * от города, самолёт справа, меч над самолётом; сдвиги середины значка от середины клетки (Y вверх).
     */
    private static final int BADGE_W = 25;
    private static final int BADGE_H = 17;
    private static final int BADGE_BARRACKS = 1;
    private static final int BADGE_HARBOR = 2;
    private static final int BADGE_AIRPORT = 4;
    private static final float BADGE_DX = 52;
    private static final float BADGE_LOW_DY = -13;
    private static final float BADGE_HIGH_DY = 6;
    private final Optional<Texture> airAndHarbor;
    private final Optional<Texture> barracks;
    /** Какие значки положены городу: биты {@code BADGE_*}. */
    private byte[] cityBadges = new byte[0];

    public Civ3CityRenderer(Optional<Civ3Install> civ3, IsoProjection iso, MapSnapshot map, Color[] playerColors,
                     CitizenHeads cultures) {
        this.cultures = cultures;
        this.textures = new Optional[SHEETS.length];
        for (int i = 0; i < SHEETS.length; i++) {
            String sheet = "Art/Cities/" + SHEETS[i] + ".pcx";
            textures[i] = civ3.flatMap(install -> install.art(sheet)).map(Civ3TerrainRenderer::toTexture);
        }
        this.borderSheet = civ3.flatMap(install -> install.art("Art/Terrain/Territory.pcx"));
        this.disorder = effect(civ3, DISORDER_FLIC, SMOKE_RGB);
        this.fireworks = effect(civ3, FIREWORKS_FLIC, 0xFFFFFF);
        this.airAndHarbor = civ3.flatMap(install -> install.art("Art/Cities/airAndHarb.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
        this.barracks = civ3.flatMap(install -> install.art("Art/Cities/barracks.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
        this.borderTextures = new Texture[playerColors.length];
        this.iso = iso;
        this.grid = map.grid();
        this.playerColors = playerColors;
        update(map, MapSnapshot.NONE);
    }

    /**
     * Берёт новый снимок мира: города и границы пересчитываются.
     *
     * @param viewer игрок, чьими глазами смотреть сквозь туман войны, или {@link MapSnapshot#NONE} — без тумана
     */
    public void update(MapSnapshot snapshot, int viewer) {
        map = snapshot;
        this.viewer = viewer;
        borderCount = 0;
        // Значок положен за постройку, которая делает то же, что казармы, гавань и аэропорт оригинала.
        int[] badgeOf = new int[map.buildings().size()];
        for (int building = 0; building < badgeOf.length; building++) {
            var tags = map.buildings().get(building).tags();
            badgeOf[building] = (tags.contains(BuildingDef.TAG_VETERAN_LAND) ? BADGE_BARRACKS : 0)
                    | (tags.contains(BuildingDef.TAG_VETERAN_SEA) || tags.contains(BuildingDef.TAG_WATER_TRADE)
                    ? BADGE_HARBOR : 0)
                    | (tags.contains(BuildingDef.TAG_VETERAN_AIR) || tags.contains(BuildingDef.TAG_AIR_TRADE)
                    ? BADGE_AIRPORT : 0);
        }
        cityBadges = new byte[map.cityCount()];
        for (int city = 0; city < cityBadges.length; city++) {
            for (int building = 0; building < badgeOf.length; building++) {
                cityBadges[city] |= (byte) (map.cityHasBuilding(city, building) ? badgeOf[building] : 0);
            }
        }
        if (!(grid instanceof CornerTopology corners)) {
            return;
        }
        float hw = iso.halfW();
        float hh = iso.halfH();
        // Углы клетки по кругу: верхний, правый, нижний, левый; сторона k идёт от угла k к углу k + 1.
        float[] cornerX = {0, hw, 0, -hw};
        float[] cornerY = {hh, 0, -hh, 0};
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int owner = map.knownOwner(viewer, tile);
            if (owner == MapSnapshot.NONE) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile));
            float cy = iso.worldY(grid.x(tile), grid.y(tile));
            for (int side = 0; side < CornerTopology.SIDES; side++) {
                int other = corners.sideNeighbor(tile, side);
                if (other != GridTopology.NO_TILE && map.knownOwner(viewer, other) == owner) {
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
    public boolean hasBorderSprites() {
        return borderSheet.isPresent();
    }

    /** Границы пунктиром Civ3; вызывать между {@code batch.begin()} и {@code end()}, до городов. */
    public void drawBorders(SpriteBatch batch, float dx, float dy) {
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
            if ((argb & 0xFFFFFF) == backdrop || r > 200 && b > 200 && g < 230) {
                // Подложка и розовые точки пунктира (255,163,255 и 255,218,255) — прозрачны.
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
    public void drawBorderLines(ShapeRenderer shapes, float dx, float dy) {
        for (int i = 0; i < borderCount; i++) {
            shapes.setColor(playerColors[borderOwner[i] % playerColors.length]);
            shapes.line(borders[i * 4] + dx, borders[i * 4 + 1] + dy, borders[i * 4 + 2] + dx, borders[i * 4 + 3] + dy);
        }
    }

    /** Спрайты городов; без установленной Civ3 ничего не рисует — тогда города видны по подписям. */
    public void setProc(FallbackPainter proc) {
        this.proc = proc;
    }

    /** Стиль застройки каждого игрока для {@link FallbackPainter#drawCity}; у игрока вне списка — нулевой. */
    public void setProcStyles(int[] styles) {
        procStyles = styles;
    }

    public void drawCities(SpriteBatch batch, float dx, float dy) {
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.visible(viewer, map.cityTile(city))) {
                drawCity(batch, map.cityTile(city), map.cityOwner(city), map.citySizeLevel(city), dx, dy);
            }
        }
        // Под туманом — города, какими игрок видел их последний раз.
        for (int memory = 0; memory < map.rememberedCityCount(); memory++) {
            if (map.rememberedCityPlayer(memory) == viewer) {
                 drawCity(batch, map.rememberedCityTile(memory), map.rememberedCityOwner(memory),
                        map.rememberedCitySizeLevel(memory), dx, dy);
            }
        }
    }

    private void drawCity(SpriteBatch batch, int tile, int owner, int sizeLevel, float dx, float dy) {
        Optional<Texture> texture = textures[cultures.culture(owner)].or(() -> textures[1]);
        if (texture.isEmpty()) {
            if (proc != null) {
                proc.drawCity(batch, sizeLevel, Math.max(0, Math.min(ERAS - 1, map.playerEra(owner))),
                        owner >= 0 && owner < procStyles.length ? procStyles[owner] : 0, playerColors[owner % playerColors.length],
                        iso.worldX(grid.x(tile), grid.y(tile)) + dx, iso.worldY(grid.x(tile), grid.y(tile)) + dy);
            }
            return;
        }
        int era = Math.max(0, Math.min(ERAS - 1, map.playerEra(owner)));
        batch.draw(texture.get(), iso.worldX(grid.x(tile), grid.y(tile)) - CELL_W / 2f + dx,
                iso.worldY(grid.x(tile), grid.y(tile)) - CELL_H / 2f + dy, CELL_W, CELL_H,
                sizeLevel * CELL_W, era * CELL_H, CELL_W, CELL_H, false, false);
    }

    /** Значки казарм, гавани и аэропорта у городов; вызывать после {@link #drawCities}. */
    public void drawBadges(SpriteBatch batch, float dx, float dy) {
        for (int city = 0; city < cityBadges.length; city++) {
            int badges = cityBadges[city];
            if (badges == 0 || !map.visible(viewer, map.cityTile(city))) {
                continue;
            }
            int tile = map.cityTile(city);
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if ((badges & BADGE_HARBOR) != 0) {
                badge(batch, airAndHarbor, 1, cx - BADGE_DX, cy + BADGE_LOW_DY);
            }
            if ((badges & BADGE_AIRPORT) != 0) {
                badge(batch, airAndHarbor, 0, cx + BADGE_DX, cy + BADGE_LOW_DY);
            }
            if ((badges & BADGE_BARRACKS) != 0) {
                // Без самолёта меч встаёт на его место.
                 badge(batch, barracks, 0, cx + BADGE_DX,
                        cy + ((badges & BADGE_AIRPORT) != 0 ? BADGE_HIGH_DY : BADGE_LOW_DY));
            }
        }
    }

    /** Значок из клетки листа; {@code x}, {@code y} — его середина. */
    private static void badge(SpriteBatch batch, Optional<Texture> sheet, int cell, float x, float y) {
        sheet.ifPresent(texture -> batch.draw(texture, x - BADGE_W / 2f, y - BADGE_H / 2f, BADGE_W, BADGE_H,
                1 + cell * (BADGE_W + 1), 1, BADGE_W, BADGE_H, false, false));
    }

    /**
     * Ролики оригинала поверх спрайтов городов: дым и огонь над городом в беспорядках, фейерверк над
     * празднующим.
     *
     * @param seconds время от запуска: по нему идут кадры
     */
    public void drawEffects(SpriteBatch batch, float dx, float dy, float seconds) {
        for (int city = 0; city < map.cityCount(); city++) {
            Effect effect = map.cityDisorder(city) ? disorder : map.cityCelebrating(city) ? fireworks : null;
            if (effect == null || !map.visible(viewer, map.cityTile(city))) {
                continue;
            }
            int tile = map.cityTile(city);
            // Города празднуют и бунтуют вразнобой: у каждого ролик сдвинут по времени.
            int frame = Math.floorMod((int) (seconds / effect.frameSeconds) + city * 7, effect.frames);
            batch.draw(effect.texture, iso.worldX(grid.x(tile), grid.y(tile)) + effect.left + dx,
                    iso.worldY(grid.x(tile), grid.y(tile)) + effect.bottom + dy, effect.width, effect.height,
                    frame * effect.width, 0, effect.width, effect.height, false, false);
        }
    }

    /** Ролик из одного направления, разложенный в ряд кадров. */
    private static final class Effect {
         Texture texture;
         int width;
         int height;
         int frames;
         float frameSeconds;
        /** Сдвиг левого нижнего угла кадра от середины клетки, в мировых координатах (Y вверх). */
         float left;
         float bottom;
    }

    /**
     * Читает ролик из установки игры.
     *
     * @param hazeRgb цвет полупрозрачной дымки ролика: своего цвета у неё в файле нет
     * @return ролик или {@code null}, если файла нет или он не читается
     */
    private static Effect effect(Optional<Civ3Install> civ3, String path, int hazeRgb) {
        Optional<Path> file = civ3.flatMap(install -> install.searchRoots().stream()
                .map(root -> root.resolve(path)).filter(Files::isRegularFile).findFirst());
        if (file.isEmpty()) {
            return null;
        }
        try {
            Civ3Flic flic = Civ3Flic.read(file.get());
            Effect effect = new Effect();
            effect.texture = Civ3TerrainRenderer.toTexture(flic.plainSheet(hazeRgb));
            effect.width = flic.width();
            effect.height = flic.height();
            effect.frames = Math.max(1, flic.framesPerDirection());
            effect.frameSeconds = Math.max(0.01f, flic.frameMillis() / 1000f);
            effect.left = flic.offsetLeft() - flic.canvasWidth() / 2f;
            effect.bottom = flic.canvasHeight() / 2f - flic.offsetTop() - flic.height();
            return effect;
        } catch (RuntimeException e) {
            // Нечитаемый ролик — не повод падать: о беспорядках скажет красное имя города.
            Gdx.app.error("city effect", "Cannot load " + file.get() + ": " + e.getMessage());
            return null;
        }
    }

    @Override
    public void dispose() {
        airAndHarbor.ifPresent(Texture::dispose);
        barracks.ifPresent(Texture::dispose);
        if (disorder != null) {
            disorder.texture.dispose();
        }
        if (fireworks != null) {
            fireworks.texture.dispose();
        }
        for (Texture tinted : borderTextures) {
            if (tinted != null) {
                tinted.dispose();
            }
        }
        for (Optional<Texture> sheet : textures) {
            sheet.ifPresent(Texture::dispose);
        }
    }
}
