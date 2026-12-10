package dev.game4x.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.core.mapgen.MapGenParams;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Панель параметров генератора карты: строки «название, меньше, значение, больше» и кнопки.
 * Простейший интерфейс без библиотеки виджетов — как и весь рендер прототипа, временный.
 */
final class GeneratorPanel implements Disposable {

    /** Что произошло по щелчку мыши. */
    enum Action { NONE, CONSUMED, REGENERATE, FIT_CAMERA }

    /** Один параметр: число с шагом либо переключатель с именованными положениями (значение — номер положения). */
    static final class Setting {
        /** Имя настройки в файле сохранённых настроек. */
        final String key;
        final String russian;
        final String english;
        final int min;
        final int max;
        final int step;
        final String[] russianLevels;
        final String[] englishLevels;
        int value;

        Setting(String key, String russian, String english, int value, int min, int max, int step,
                String[] russianLevels, String[] englishLevels) {
            this.key = key;
            this.russian = russian;
            this.english = english;
            this.min = min;
            this.max = max;
            this.step = step;
            this.value = Math.max(min, Math.min(max, value));
            this.russianLevels = russianLevels;
            this.englishLevels = englishLevels;
        }

        String text(boolean inRussian) {
            if (russianLevels.length == 0) {
                return Integer.toString(value);
            }
            return (inRussian ? russianLevels : englishLevels)[value];
        }
    }

    static final String CYRILLIC =
            "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя—·«»№";
    static final String[] FONT_FILES = {
            "C:/Windows/Fonts/segoeui.ttf",
            "C:/Windows/Fonts/arial.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/System/Library/Fonts/Supplemental/Arial.ttf",
    };

    private static final int X = 12;
    private static final int TOP = 12;
    private static final int WIDTH = 384;
    private static final int PAD = 10;
    private static final int TITLE = 30;
    private static final int ROW = 26;
    private static final int BUTTON = 22;
    private static final int MINUS_X = X + 230;
    private static final int PLUS_X = X + WIDTH - PAD - BUTTON;
    private static final int BUTTONS_GAP = 8;
    private static final int STATUS = 132;

    private static final String[] NO_YES = {"нет", "да"};
    private static final String[] NO_YES_ENGLISH = {"no", "yes"};

    // Одна строка — одно свойство мира, числом. Производные величины (размер внутреннего моря,
    // наибольший остров, ширина проливов) здесь не настраиваются: их подбирает генератор.
    private final List<Setting> settings = new ArrayList<>();
    /** Настройки прошлого запуска; параметры командной строки ({@code -Ds4x.*}) их перекрывают. */
    private final Properties saved = loadSaved();
    final Setting seed = number("seed", "Seed", "Seed",
            Long.getLong("s4x.seed") == null ? null : (int) Math.floorMod(Long.getLong("s4x.seed"), 1_000_000L),
            1, 0, 999_999, 1);
    final Setting width = number("width", "Ширина", "Width", sizeProperty(0), 140, 40, 360, 10);
    final Setting height = number("height", "Высота", "Height", sizeProperty(1), 100, 30, 360, 10);
    final Setting wrapX = toggle("wrapX", "Замкнут по горизонтали", "Wraps horizontally", "s4x.wrapX", true);
    final Setting wrapY = toggle("wrapY", "Замкнут по вертикали", "Wraps vertically", "s4x.wrapY", false);
    final Setting continents = number("continents", "Континенты", "Continents", Integer.getInteger("s4x.continents"), 3, 1, 16, 1);
    final Setting land = number("land", "Суша, %", "Land, %", Integer.getInteger("s4x.land"), 30, 10, 70, 5);
    final Setting islands = number("islands", "Острова, % от обычного", "Islands, % of usual", Integer.getInteger("s4x.islands"), 100, 0, 500, 25);
    final Setting waters = number("waters", "Водоёмы, % от обычного", "Lakes and rivers, % of usual", Integer.getInteger("s4x.waters"), 100, 0, 300, 25);
    final Setting hills = number("hills", "Холмы, % суши", "Hills, % of land", Integer.getInteger("s4x.hills"), 14, 0, 40, 2);
    final Setting mountains = number("mountains", "Горы, % суши", "Mountains, % of land", Integer.getInteger("s4x.mountains"), 6, 0, 30, 2);
    final Setting wetness = number("wet", "Влажность", "Wetness", Integer.getInteger("s4x.wet"), 0, -100, 100, 10);
    final Setting temperature = number("temp", "Температура", "Temperature", Integer.getInteger("s4x.temp"), 0, -100, 100, 10);
    final Setting bonusResources = number("bonus", "Бонусные ресурсы, %", "Bonus resources, %", Integer.getInteger("s4x.bonus"), 100, 0, 300, 25);
    final Setting players = number("players", "Игроки", "Players", Integer.getInteger("s4x.players"), 6, 0, 16, 1);

    private final BitmapFont font;
    /** Тот же шрифт мельче: для подписей в рамках Civ3. */
    private final BitmapFont smallFont;
    private final boolean russian;
    private final GlyphLayout layout = new GlyphLayout();
    private String status = "";
    private boolean statusIsError;

    GeneratorPanel() {
        this(1);
    }

    /**
     * {@code oversample} — во сколько раз шрифт запекается крупнее, чем рисуется (с уменьшением {@code 1/oversample}):
     * запас чёткости для масштаба интерфейса; при 1 шрифт как был.
     */
    GeneratorPanel(int oversample) {
        BitmapFont loaded = null;
        BitmapFont small = null;
        for (String file : FONT_FILES) {
            if (Files.isRegularFile(Path.of(file))) {
                FreeTypeFontGenerator generator = new FreeTypeFontGenerator(Gdx.files.absolute(file));
                FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
                parameter.size = 15 * oversample;
                parameter.characters = FreeTypeFontGenerator.DEFAULT_CHARS + CYRILLIC;
                if (oversample > 1) {
                    parameter.genMipMaps = true;
                    parameter.minFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.MipMapLinearLinear;
                    parameter.magFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.Linear;
                }
                loaded = generator.generateFont(parameter);
                parameter.size = 12 * oversample;
                small = generator.generateFont(parameter);
                if (oversample > 1) {
                    loaded.getData().setScale(1f / oversample);
                    small.getData().setScale(1f / oversample);
                }
                generator.dispose();
                break;
            }
        }
        // Игра на английском (решение пользователя); русские подписи остались в коде выключенными.
        russian = false;
        font = loaded != null ? loaded : new BitmapFont();
        smallFont = small != null ? small : new BitmapFont();
    }

    /**
     * @param fromCommandLine значение из {@code -Ds4x.*} или {@code null}; оно важнее сохранённого
     * @param fallback        значение, если настройку не задавали и не сохраняли
     */
    private Setting number(String key, String russianLabel, String englishLabel, Integer fromCommandLine,
                           int fallback, int min, int max, int step) {
        Setting setting = new Setting(key, russianLabel, englishLabel, initial(key, fromCommandLine, fallback),
                min, max, step, new String[0], new String[0]);
        settings.add(setting);
        return setting;
    }

    private Setting toggle(String key, String russianLabel, String englishLabel, String property, boolean value) {
        String given = System.getProperty(property);
        int on = initial(key, given == null ? null : Boolean.parseBoolean(given) ? 1 : 0, value ? 1 : 0);
        Setting setting = new Setting(key, russianLabel, englishLabel, on, 0, 1, 1, NO_YES, NO_YES_ENGLISH);
        settings.add(setting);
        return setting;
    }

    private int initial(String key, Integer fromCommandLine, int fallback) {
        if (fromCommandLine != null) {
            return fromCommandLine;
        }
        try {
            return Integer.parseInt(saved.getProperty(key, "").trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Integer sizeProperty(int part) {
        String size = System.getProperty("s4x.size");
        return size == null ? null : Integer.valueOf(size.toLowerCase().split("x")[part].trim());
    }

    /** Запуск бывает и из корня проекта, и из каталога модуля; файл всегда лежит в корне. */
    private static Path savedFile() {
        Path root = Files.isDirectory(Path.of("core")) ? Path.of("") : Path.of("..");
        return root.resolve("config").resolve("local.generator.properties");
    }

    private static Properties loadSaved() {
        Properties properties = new Properties();
        Path file = savedFile();
        if (Files.isRegularFile(file)) {
            try (Reader in = Files.newBufferedReader(file)) {
                properties.load(in);
            } catch (IOException e) {
                // Нечитаемый файл настроек — не повод не запуститься: начнём с умолчаний.
            }
        }
        return properties;
    }

    /** Запоминает текущие значения, чтобы следующий запуск начался с них. */
    void save() {
        Properties properties = new Properties();
        for (Setting setting : settings) {
            properties.setProperty(setting.key, Integer.toString(setting.value));
        }
        Path file = savedFile();
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (Writer out = Files.newBufferedWriter(file)) {
                properties.store(out, "strategy-4x: map generator panel settings");
            }
        } catch (IOException e) {
            // Не удалось сохранить — работаем дальше, просто следующий запуск начнётся с прежних значений.
        }
    }

    MapGenParams params() {
        return MapGenParams.builder(seed.value)
                .continents(continents.value)
                .landPercent(land.value)
                .islandsPercent(islands.value)
                .waterBodiesPercent(waters.value)
                .hillsPercent(hills.value)
                .mountainsPercent(mountains.value)
                .wetness(wetness.value)
                .temperature(temperature.value)
                .bonusResourcesPercent(bonusResources.value)
                .players(players.value)
                .build();
    }

    /** @param composition из чего состоит получившаяся карта, уже готовой строкой */
    void showGenerated(int tiles, long millis, String composition) {
        status = (russian ? tiles + " клеток, " + millis + " мс" : tiles + " tiles, " + millis + " ms")
                + "\n" + composition;
        statusIsError = false;
    }

    boolean isRussian() {
        return russian;
    }

    /** Причина, по которой карту с такими параметрами построить нельзя. */
    /** Короткое сообщение в строке состояния вместо состава карты. */
    void showNote(String text) {
        status = text;
        statusIsError = false;
    }

    /** Шрифт панели: им же подписываются города на карте. */
    BitmapFont font() {
        return font;
    }

    BitmapFont smallFont() {
        return smallFont;
    }

    void showError(String reason) {
        status = reason;
        statusIsError = true;
    }

    private int height() {
        return TITLE + settings.size() * ROW + PAD + ROW + STATUS;
    }

    private int buttonsTop() {
        return TOP + TITLE + settings.size() * ROW + PAD;
    }

    boolean contains(int x, int yDown) {
        return x >= X && x < X + WIDTH && yDown >= TOP && yDown < TOP + height();
    }

    /** @param yDown координата мыши, отсчитанная от верхнего края окна */
    Action click(int x, int yDown) {
        if (!contains(x, yDown)) {
            return Action.NONE;
        }
        int row = Math.floorDiv(yDown - TOP - TITLE, ROW);
        if (yDown >= TOP + TITLE && row < settings.size()) {
            Setting setting = settings.get(row);
            int direction = x >= MINUS_X && x < MINUS_X + BUTTON ? -1 : x >= PLUS_X && x < PLUS_X + BUTTON ? 1 : 0;
            int changed = Math.max(setting.min, Math.min(setting.max, setting.value + direction * setting.step));
            if (changed != setting.value) {
                setting.value = changed;
                return Action.REGENERATE;
            }
            return Action.CONSUMED;
        }
        if (yDown >= buttonsTop() && yDown < buttonsTop() + ROW) {
            if (x < X + WIDTH / 2) {
                seed.value = ThreadLocalRandom.current().nextInt(seed.max + 1);
                return Action.REGENERATE;
            }
            return Action.FIT_CAMERA;
        }
        return Action.CONSUMED;
    }

    void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        int halfButton = (WIDTH - 2 * PAD - BUTTONS_GAP) / 2;

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0.06f, 0.08f, 0.11f, 0.88f);
        rect(shapes, screenHeight, X, TOP, WIDTH, height());
        shapes.setColor(0.22f, 0.30f, 0.40f, 1f);
        for (int i = 0; i < settings.size(); i++) {
            int top = TOP + TITLE + i * ROW + (ROW - BUTTON) / 2;
            rect(shapes, screenHeight, MINUS_X, top, BUTTON, BUTTON);
            rect(shapes, screenHeight, PLUS_X, top, BUTTON, BUTTON);
        }
        rect(shapes, screenHeight, X + PAD, buttonsTop(), halfButton, ROW);
        rect(shapes, screenHeight, X + PAD + halfButton + BUTTONS_GAP, buttonsTop(), halfButton, ROW);
        shapes.end();

        batch.begin();
        font.setColor(Color.WHITE);
        text(batch, screenHeight, russian ? "Генератор карты" : "Map generator", X + PAD, TOP + 7, WIDTH, Align.left);
        for (int i = 0; i < settings.size(); i++) {
            Setting setting = settings.get(i);
            int top = TOP + TITLE + i * ROW + 5;
            text(batch, screenHeight, russian ? setting.russian : setting.english, X + PAD, top, WIDTH, Align.left);
            text(batch, screenHeight, "-", MINUS_X, top, BUTTON, Align.center);
            text(batch, screenHeight, setting.text(russian), MINUS_X + BUTTON, top, PLUS_X - MINUS_X - BUTTON, Align.center);
            text(batch, screenHeight, "+", PLUS_X, top, BUTTON, Align.center);
        }
        text(batch, screenHeight, russian ? "Случайный seed" : "Random seed",
                X + PAD, buttonsTop() + 5, halfButton, Align.center);
        text(batch, screenHeight, russian ? "Вся карта" : "Fit map",
                X + PAD + halfButton + BUTTONS_GAP, buttonsTop() + 5, halfButton, Align.center);

        int statusTop = buttonsTop() + ROW + 8;
        font.setColor(statusIsError ? new Color(1f, 0.45f, 0.4f, 1f) : new Color(0.7f, 0.85f, 0.7f, 1f));
        layout.setText(font, status, font.getColor(), WIDTH - 2 * PAD, Align.left, true);
        font.draw(batch, layout, X + PAD, screenHeight - statusTop);
        font.setColor(0.6f, 0.65f, 0.7f, 1f);
        text(batch, screenHeight, russian ? "Tab — панель · колесо — масштаб · ПКМ — двигать"
                : "Tab: panel · wheel: zoom · RMB: pan", X + PAD, TOP + height() - 22, WIDTH, Align.left);
        batch.end();
    }

    /** Одна только строка сообщений — когда самой панели на экране нет; {@code top} — от верхнего края окна. */
    void drawStatus(SpriteBatch batch, int screenWidth, int screenHeight, int x, int top) {
        if (status.isEmpty()) {
            return;
        }
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.begin();
        font.setColor(statusIsError ? new Color(1f, 0.45f, 0.4f, 1f) : new Color(0.7f, 0.85f, 0.7f, 1f));
        layout.setText(font, status, font.getColor(), WIDTH - 2 * PAD, Align.left, true);
        font.draw(batch, layout, x, screenHeight - top);
        batch.end();
    }

    /** Прямоугольник в координатах «от верхнего края окна». */
    private static void rect(ShapeRenderer shapes, int screenHeight, int x, int top, int width, int height) {
        shapes.rect(x, screenHeight - top - height, width, height);
    }

    private void text(SpriteBatch batch, int screenHeight, String value, int x, int top, int width, int align) {
        font.draw(batch, value, x, screenHeight - top, width, align, false);
    }

    @Override
    public void dispose() {
        font.dispose();
        smallFont.dispose();
    }
}
