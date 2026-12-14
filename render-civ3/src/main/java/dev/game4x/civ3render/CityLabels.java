package dev.game4x.civ3render;

import dev.game4x.rendercommon.UnitNames;
import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Таблички городов, как в Civ3: слева квадрат цвета владельца с размером города, посередине
 * тёмная плашка в две строки — имя города и что он строит (с числом ходов), у столицы справа
 * квадрат со звездой. В оригинале табличку тоже рисует код, а не картинка; шрифт берётся из
 * установки игры ({@code LSANS.TTF}), если в нём есть нужные буквы.
 *
 * <p>Размер таблички на экране постоянный при любом масштабе карты.
 */
public final class CityLabels implements Disposable {

    private static final Color DISORDER = new Color(1f, 0.35f, 0.3f, 1);

    private static final int HEIGHT = 32;
    private static final int SIDE_BOX = 32;
    private static final int MIN_NAME_WIDTH = 80;
    private static final int NAME_PADDING = 8;
    private static final int NAME_FONT_SIZE = 16;
    private static final int POPULATION_FONT_SIZE = 24;
    /** Дальше этого масштаба таблички закрыли бы всю карту. */
    private static final float MAX_ZOOM = 5f;
    private static final float ALPHA = 0.75f;
    private static final Color NAME_ROW = new Color(32 / 255f, 32 / 255f, 32 / 255f, ALPHA);
    private static final Color YIELD_ROW = new Color(48 / 255f, 48 / 255f, 48 / 255f, ALPHA);
    private static final Color FRAME = new Color(80 / 255f, 80 / 255f, 80 / 255f, ALPHA);

    /** Масштаб шрифта «как запечён»: 1 / oversample. */
    private final float base;
    private final int oversample;
    /** Во сколько раз крупнее экранного размера рисуются таблички: масштаб интерфейса. */
    private float uiScale = 1f;
    private final BitmapFont nameFont;
    private final BitmapFont populationFont;
    private final GlyphLayout layout = new GlyphLayout();
    private final Color boxColor = new Color();

    /** @param sample текст, все буквы которого шрифт обязан уметь: по нему отбраковывается шрифт без кириллицы */
    public CityLabels(Optional<Civ3Install> civ3, String[] fallbackFonts, String extraCharacters, String sample) {
        this(civ3, fallbackFonts, extraCharacters, sample, 1);
    }

    /**
     * @param oversample во сколько раз шрифты запекаются крупнее, чем рисуются (запас чёткости под
     *                   {@link #setUiScale}); при 1 — как были
     */
    public CityLabels(Optional<Civ3Install> civ3, String[] fallbackFonts, String extraCharacters, String sample,
                      int oversample) {
        this.base = 1f / oversample;
        this.oversample = oversample;
        List<Path> candidates = new ArrayList<>();
        civ3.ifPresent(install -> candidates.add(install.root().resolve("LSANS.TTF")));
        for (String file : fallbackFonts) {
            candidates.add(Path.of(file));
        }
        BitmapFont name = null;
        BitmapFont population = null;
        for (Path file : candidates) {
            if (!Files.isRegularFile(file)) {
                continue;
            }
            FreeTypeFontGenerator generator = new FreeTypeFontGenerator(Gdx.files.absolute(file.toString()));
            BitmapFont small = generate(generator, NAME_FONT_SIZE, extraCharacters);
            boolean complete = true;
            for (int i = 0; i < sample.length(); i++) {
                complete &= sample.charAt(i) == ' ' || small.getData().getGlyph(sample.charAt(i)) != null;
            }
            if (complete) {
                name = small;
                population = generate(generator, POPULATION_FONT_SIZE, "");
                generator.dispose();
                break;
            }
            small.dispose();
            generator.dispose();
        }
        // Совсем без шрифтов — встроенный в LibGDX: латиница есть, остальное пропадёт.
        nameFont = name != null ? name : new BitmapFont();
        populationFont = population != null ? population : new BitmapFont();
    }

    private BitmapFont generate(FreeTypeFontGenerator generator, int size, String extraCharacters) {
        FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
        parameter.size = size * oversample;
        parameter.characters = FreeTypeFontGenerator.DEFAULT_CHARS + extraCharacters;
        if (oversample > 1) {
            parameter.genMipMaps = true;
            parameter.minFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.MipMapLinearLinear;
            parameter.magFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.Linear;
        }
        BitmapFont font = generator.generateFont(parameter);
        font.getData().setScale(base);
        return font;
    }

    /** Размер табличек относительно обычного (масштаб интерфейса); положение на карте он не меняет. */
    public void setUiScale(float scale) {
        this.uiScale = scale;
    }

    /** Ширина плашки с именем в экранных пикселях. */
    private float nameWidth(String title, String yields) {
        // Мерить в исходном размере шрифта: при рисовании текста он уже растянут под масштаб карты.
        float scale = nameFont.getData().scaleX;
        nameFont.getData().setScale(base);
        layout.setText(nameFont, title);
        float name = layout.width;
        layout.setText(nameFont, yields);
        float width = Math.max(MIN_NAME_WIDTH, Math.max(name, layout.width) + 2 * NAME_PADDING);
        nameFont.getData().setScale(scale);
        return width;
    }

    /** Первая строка таблички, как в Civ3: имя города и через сколько ходов он вырастет; без роста — прочерк. */
    private static String title(MapSnapshot map, int city) {
        int surplus = map.cities().cityFoodSurplus(city);
        String turns = surplus > 0
                ? Integer.toString((map.cities().cityGrowthFood(city) - map.cities().cityFoodStock(city) + surplus - 1) / surplus) : "-";
        return map.cities().cityName(city) + " : " + turns;
    }

    /** Вторая строка таблички, как в Civ3: что город строит и через сколько ходов; без стройки — урожай. */
    private static String yields(MapSnapshot map, int city) {
        int build = map.cities().cityBuild(city);
        int construction = map.cities().cityConstruction(city);
        if (build == MapSnapshot.NONE && construction == MapSnapshot.NONE) {
            return map.cities().cityFood(city) + " / " + map.cities().cityShields(city) + " / " + map.cities().cityCommerce(city);
        }
        int turns = map.cities().cityBuildTurns(city);
        String name = construction != MapSnapshot.NONE ? map.cities().buildings().get(construction).name()
                : UnitNames.display(map.units().unitTypes().get(build).id());
        return name + " : " + (turns < 0 ? "-" : turns);
    }

    private static boolean visible(OrthographicCamera camera, float x, float y) {
        float halfW = camera.viewportWidth * camera.zoom / 2 + 200 * camera.zoom;
        float halfH = camera.viewportHeight * camera.zoom / 2 + 100 * camera.zoom;
        return Math.abs(x - camera.position.x) < halfW && Math.abs(y - camera.position.y) < halfH;
    }

    /** Левый край таблички в мире, выровненный по пикселю экрана, чтобы текст не размывался. */
    private static float snap(float value, float zoom) {
        return MathUtils.round(value / zoom) * zoom;
    }

    /**
     * Плашки без текста; вызывать между {@code shapes.begin(Filled)} и {@code end()} при включённом смешивании.
     *
     * @param viewer чьими глазами смотреть сквозь туман войны ({@link MapSnapshot#NONE} — без тумана): у города
     *               под туманом табличка по памяти — размер и имя, какими игрок видел их последний раз
     */
    public void drawBoxes(ShapeRenderer shapes, OrthographicCamera camera, IsoProjection iso, MapSnapshot map,
                   Color[] playerColors, int viewer, float dx, float dy) {
        if (camera.zoom > MAX_ZOOM) {
            return;
        }
        for (int city = 0; city < map.cities().cityCount(); city++) {
            if (map.sight().visible(viewer, map.cities().cityTile(city))) {
                 box(shapes, camera, iso, map.grid(), map.cities().cityTile(city),
                        playerColors[map.cities().cityOwner(city) % playerColors.length], title(map, city), yields(map, city),
                        map.cities().isCapital(city), dx, dy);
            }
        }
        for (int memory = 0; memory < map.sight().rememberedCityCount(); memory++) {
            if (map.sight().rememberedCityPlayer(memory) == viewer) {
                 box(shapes, camera, iso, map.grid(), map.sight().rememberedCityTile(memory),
                        playerColors[map.sight().rememberedCityOwner(memory) % playerColors.length],
                        map.sight().rememberedCityName(memory), "", false, dx, dy);
            }
        }
    }

    private void box(ShapeRenderer shapes, OrthographicCamera camera, IsoProjection iso, GridTopology grid, int tile,
                     Color owner, String title, String yields, boolean capital, float dx, float dy) {
        float u = camera.zoom;
        float z = u * uiScale;
        float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
        float top = iso.worldY(grid.x(tile), grid.y(tile)) - iso.halfH() * 0.7f + dy;
        if (!visible(camera, cx, top)) {
            return;
        }
        float nameW = nameWidth(title, yields);
        float total = SIDE_BOX + nameW + (capital ? SIDE_BOX : 0);
        float left = snap(cx - total / 2 * z, u);
        float bottom = snap(top - HEIGHT * z, u);
        boxColor.set(owner.r, owner.g, owner.b, ALPHA);

        shapes.setColor(FRAME);
        shapes.rect(left - z, bottom - z, (total + 2) * z, (HEIGHT + 2) * z);
        shapes.setColor(boxColor);
        shapes.rect(left, bottom, SIDE_BOX * z, HEIGHT * z);
        float nameLeft = left + SIDE_BOX * z;
        shapes.setColor(NAME_ROW);
        shapes.rect(nameLeft, bottom + HEIGHT / 2f * z, nameW * z, HEIGHT / 2f * z);
        shapes.setColor(YIELD_ROW);
        shapes.rect(nameLeft, bottom, nameW * z, HEIGHT / 2f * z);
        if (capital) {
            float boxLeft = nameLeft + nameW * z;
            shapes.setColor(boxColor);
            shapes.rect(boxLeft, bottom, SIDE_BOX * z, HEIGHT * z);
            shapes.setColor(Color.WHITE);
            star(shapes, boxLeft + SIDE_BOX / 2f * z, bottom + HEIGHT / 2f * z, 8 * z);
        }
    }

    /** Пятиконечная звезда: пять лучей-треугольников вокруг середины. */
    private static void star(ShapeRenderer shapes, float cx, float cy, float radius) {
        float inner = radius * 0.4f;
        for (int point = 0; point < 5; point++) {
            float tip = 90 + point * 72;
            shapes.triangle(cx + radius * MathUtils.cosDeg(tip), cy + radius * MathUtils.sinDeg(tip),
                    cx + inner * MathUtils.cosDeg(tip - 36), cy + inner * MathUtils.sinDeg(tip - 36),
                    cx + inner * MathUtils.cosDeg(tip + 36), cy + inner * MathUtils.sinDeg(tip + 36));
            shapes.triangle(cx, cy,
                    cx + inner * MathUtils.cosDeg(tip - 36), cy + inner * MathUtils.sinDeg(tip - 36),
                    cx + inner * MathUtils.cosDeg(tip + 36), cy + inner * MathUtils.sinDeg(tip + 36));
        }
    }

    /** Текст табличек поверх плашек; вызывать между {@code batch.begin()} и {@code end()}. */
    public void drawText(SpriteBatch batch, OrthographicCamera camera, IsoProjection iso, MapSnapshot map,
                  int viewer, float dx, float dy) {
        float u = camera.zoom;
        float z = u * uiScale;
        if (u > MAX_ZOOM) {
            return;
        }
        nameFont.getData().setScale(z * base);
        populationFont.getData().setScale(z * base);
        nameFont.setColor(Color.WHITE);
        populationFont.setColor(Color.WHITE);
        for (int city = 0; city < map.cities().cityCount(); city++) {
            if (map.sight().visible(viewer, map.cities().cityTile(city))) {
                 text(batch, camera, iso, map.grid(), map.cities().cityTile(city), map.cities().cityPopulation(city), title(map, city),
                        yields(map, city), map.cities().isCapital(city), map.cities().cityDisorder(city), dx, dy);
            }
        }
        for (int memory = 0; memory < map.sight().rememberedCityCount(); memory++) {
            if (map.sight().rememberedCityPlayer(memory) == viewer) {
                 text(batch, camera, iso, map.grid(), map.sight().rememberedCityTile(memory), map.sight().rememberedCitySize(memory),
                        map.sight().rememberedCityName(memory), "", false, false, dx, dy);
            }
        }
        nameFont.getData().setScale(base);
        populationFont.getData().setScale(base);
    }

    private void text(SpriteBatch batch, OrthographicCamera camera, IsoProjection iso, GridTopology grid, int tile,
                      int size, String name, String yields, boolean capital, boolean disorder, float dx, float dy) {
        float u = camera.zoom;
        float z = u * uiScale;
        float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
        float top = iso.worldY(grid.x(tile), grid.y(tile)) - iso.halfH() * 0.7f + dy;
        if (!visible(camera, cx, top)) {
            return;
        }
        float nameW = nameWidth(name, yields);
        float total = SIDE_BOX + nameW + (capital ? SIDE_BOX : 0);
        float left = snap(cx - total / 2 * z, u);
        float bottom = snap(top - HEIGHT * z, u);

        String population = Integer.toString(size);
        layout.setText(populationFont, population);
        populationFont.draw(batch, population, snap(left + (SIDE_BOX * z - layout.width) / 2, u),
                snap(bottom + (HEIGHT * z + layout.height) / 2, u));

        float nameLeft = left + SIDE_BOX * z;
        // Имя города в беспорядках — красным: иначе на карте их не видно.
        nameFont.setColor(disorder ? DISORDER : Color.WHITE);
        layout.setText(nameFont, name);
        nameFont.draw(batch, name, snap(nameLeft + (nameW * z - layout.width) / 2, u),
                snap(bottom + HEIGHT * 0.75f * z + layout.height / 2, u));
        nameFont.setColor(Color.WHITE);
        layout.setText(nameFont, yields);
        nameFont.draw(batch, yields, snap(nameLeft + (nameW * z - layout.width) / 2, u),
                snap(bottom + HEIGHT * 0.25f * z + layout.height / 2, u));
    }

    @Override
    public void dispose() {
        nameFont.dispose();
        populationFont.dispose();
    }
}
