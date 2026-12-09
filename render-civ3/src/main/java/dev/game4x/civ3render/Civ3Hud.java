package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

import java.util.Optional;

/**
 * Нижняя часть главного экрана Civ3 из её же графики ({@code Art/interface}): слева мини-карта
 * в рамке, справа пергаментная панель со сведениями и кнопкой конца хода, посередине круглые
 * золотые кнопки команд выбранного юнита.
 */
public final class Civ3Hud implements Disposable {

    public static final int NO_COMMAND = -1;
    /** Пропустить ход юнита. */
    public static final int COMMAND_SKIP = 0;
    /** Подождать: перейти к следующему юниту, не тратя ход этого. */
    public static final int COMMAND_WAIT = 1;
    public static final int COMMAND_DISBAND = 2;
    public static final int COMMAND_FOUND_CITY = 3;
    public static final int COMMAND_END_TURN = 4;
    public static final int COMMAND_ROAD = 5;
    public static final int COMMAND_MINE = 6;
    public static final int COMMAND_IRRIGATE = 7;
    public static final int COMMAND_FORTIFY = 8;
    public static final int COMMAND_SENTRY = 9;
    /** Идти к клетке: после команды игрок указывает цель на карте. */
    public static final int COMMAND_GOTO = 10;
    public static final int COMMAND_PILLAGE = 11;
    public static final int COMMAND_JOIN_CITY = 12;
    public static final int COMMAND_FORTRESS = 13;
    /** Тянуть дорогу до клетки, которую игрок укажет на карте. */
    public static final int COMMAND_ROAD_TO = 14;
    /** Поставить колонию на ресурсе вне границ. */
    public static final int COMMAND_COLONY = 15;
    public static final int COMMAND_RAILROAD = 16;
    /** Тянуть железную дорогу до клетки, которую игрок укажет на карте. */
    public static final int COMMAND_RAILROAD_TO = 17;
    /** Аэродром: кнопка с овалом полосы (место в листе — по рисунку, со снимком оригинала не сверено). */
    public static final int COMMAND_AIRFIELD = 18;
    /** Обстрел: кнопка с мишенью (место в листе — по рисунку, со снимком оригинала не сверено). */
    public static final int COMMAND_BOMBARD = 19;
    /** Задания авиации: бомбёжка (кнопка с одной бомбой, как в оригинале) и дежурство (с винтом — по рисунку). */
    public static final int COMMAND_BOMBING = 20;
    public static final int COMMAND_INTERCEPT = 21;
    /** Перелёт самолёта на другую базу: кнопка с самолётом, как на снимке оригинала. */
    public static final int COMMAND_REBASE = 22;
    /** Вырубить лес (кнопка с топором) и расчистить джунгли или болото (с мачете), как в оригинале. */
    public static final int COMMAND_CLEAR_FOREST = 23;
    public static final int COMMAND_CLEAR_WETLANDS = 24;
    /**
     * Кнопки над правой панелью, как в Play the World: перебор городов (стрелки и город посередине), приказ всей
     * стопке и юнитам одного типа в ней, перебор юнитов (стрелки и юнит посередине).
     */
    public static final int COMMAND_CITY_PREV = 25;
    public static final int COMMAND_CITY = 26;
    public static final int COMMAND_CITY_NEXT = 27;
    public static final int COMMAND_STACK_ALL = 28;
    public static final int COMMAND_STACK_TYPE = 29;
    public static final int COMMAND_UNIT_PREV = 30;
    public static final int COMMAND_UNIT = 31;
    public static final int COMMAND_UNIT_NEXT = 32;
    /**
     * Квадратные кнопки на правой колонне панели, как в оригинале: D — переговоры (окно выбора державы),
     * E — экран шпионажа. Видны, только когда открыты (биты {@link #CONSOLE_DIPLOMACY}, {@link #CONSOLE_ESPIONAGE}).
     */
    public static final int COMMAND_DIPLOMACY = 33;
    public static final int COMMAND_ESPIONAGE = 34;
    /** Улучшить устаревший юнит в своём городе за золото: кнопка с молнией, как в оригинале (U). */
    public static final int COMMAND_UPGRADE = 35;
    public static final int CONSOLE_DIPLOMACY = 1;
    public static final int CONSOLE_ESPIONAGE = 2;
    /** Что выбранный юнит может сделать прямо сейчас: биты для {@code abilities}; кнопки остального не видны. */
    public static final int CAN_FOUND_CITY = 1;
    public static final int CAN_ROAD = 2;
    public static final int CAN_MINE = 4;
    public static final int CAN_IRRIGATE = 8;
    public static final int CAN_FORTRESS = 16;
    public static final int CAN_PILLAGE = 32;
    public static final int CAN_JOIN_CITY = 64;
    public static final int CAN_ROAD_TO = 128;
    public static final int CAN_SKIP = 256;
    public static final int CAN_WAIT = 512;
    public static final int CAN_FORTIFY = 1024;
    public static final int CAN_SENTRY = 2048;
    public static final int CAN_GOTO = 4096;
    public static final int CAN_DISBAND = 8192;
    public static final int CAN_COLONY = 16384;
    public static final int CAN_RAILROAD = 32768;
    public static final int CAN_RAILROAD_TO = 65536;
    public static final int CAN_AIRFIELD = 131072;
    public static final int CAN_BOMBARD = 262144;
    public static final int CAN_BOMBING = 524288;
    public static final int CAN_INTERCEPT = 1048576;
    public static final int CAN_REBASE = 2097152;
    public static final int CAN_CLEAR_FOREST = 4194304;
    public static final int CAN_CLEAR_WETLANDS = 8388608;
    public static final int CAN_UPGRADE = 16777216;
    /**
     * Где кнопка команды лежит в листе кнопок: столбец и строка; у конца хода своя картинка.
     * Раскладка — листа из Conquests (он перекрывает лист базовой игры, а устроен иначе).
     */
    private static final int[][] COMMAND_CELL = {{0, 0}, {1, 0}, {3, 0}, {5, 2}, {0, 0}, {6, 2}, {1, 3}, {2, 3},
            {2, 0}, {6, 0}, {4, 0}, {2, 1}, {0, 4}, {0, 3}, {5, 5}, {4, 2}, {7, 2}, {6, 5}, {6, 4}, {5, 0}, {5, 4}, {7, 4}, {0, 5},
            {3, 3}, {4, 3},
            // 25..34 — кнопки над панелью и на её колонне, у них свои листы.
            null, null, null, null, null, null, null, null, null, null,
            {7, 1}};
    /**
     * Ряды кнопок: бит возможности и её команда, слева направо. Внизу обычные приказы, над ними
     * умения юнита.
     */
    private static final int[][][] ROWS = {
            {{CAN_SKIP, COMMAND_SKIP}, {CAN_WAIT, COMMAND_WAIT}, {CAN_FORTIFY, COMMAND_FORTIFY},
                    {CAN_SENTRY, COMMAND_SENTRY}, {CAN_GOTO, COMMAND_GOTO}, {CAN_DISBAND, COMMAND_DISBAND}},
            {{CAN_UPGRADE, COMMAND_UPGRADE}, {CAN_BOMBARD, COMMAND_BOMBARD}, {CAN_BOMBING, COMMAND_BOMBING}, {CAN_INTERCEPT, COMMAND_INTERCEPT},
                    {CAN_REBASE, COMMAND_REBASE},
                    {CAN_FOUND_CITY, COMMAND_FOUND_CITY}, {CAN_COLONY, COMMAND_COLONY}, {CAN_JOIN_CITY, COMMAND_JOIN_CITY},
                    {CAN_ROAD, COMMAND_ROAD},
                    {CAN_ROAD_TO, COMMAND_ROAD_TO}, {CAN_RAILROAD, COMMAND_RAILROAD},
                    {CAN_RAILROAD_TO, COMMAND_RAILROAD_TO}, {CAN_MINE, COMMAND_MINE}, {CAN_IRRIGATE, COMMAND_IRRIGATE},
                    {CAN_CLEAR_FOREST, COMMAND_CLEAR_FOREST}, {CAN_CLEAR_WETLANDS, COMMAND_CLEAR_WETLANDS},
                    {CAN_FORTRESS, COMMAND_FORTRESS}, {CAN_AIRFIELD, COMMAND_AIRFIELD},
                    {CAN_PILLAGE, COMMAND_PILLAGE}}};

    /**
     * Кнопки над правой панелью ({@link #COMMAND_CITY_PREV}..{@link #COMMAND_UNIT_NEXT}) по разметке, нарисованной в
     * самом листе {@code x_cycle button normal.PCX}: левый край от левого края панели, верх — на сколько точек выше её
     * верха, вырезка в листе (кнопки 29×28 — столбцы 0 и 29, ряды 0, 28 и 56; стрелки 15×28 — столбец 58: вправо в
     * первом ряду, влево во втором).
     */
    private static final int[][] CYCLE_BUTTONS = {
            {60, 19, 58, 28, 15}, {75, 20, 0, 28, 29}, {104, 19, 58, 0, 15},
            {128, 20, 0, 0, 29}, {157, 20, 29, 0, 29},
            {195, 19, 58, 28, 15}, {210, 20, 0, 56, 29}, {239, 19, 58, 0, 15}};
    private static final int CYCLE_H = 28;
    /**
     * Квадратные кнопки ({@link #COMMAND_DIPLOMACY}, {@link #COMMAND_ESPIONAGE}): левый край и верх от левого верхнего
     * угла правой панели (по снимку оригинала), буква на кнопке ({@code INTERFACE_LABELS} в {@code labels.txt}).
     * Лист {@code consoleButtons.pcx}: три квадрата 15×15 с шагом 16 от точки (1, 1) — обычный, под курсором, нажатый.
     */
    private static final int[][] CONSOLE_BUTTONS = {{265, 29}, {265, 46}};
    private static final String[] CONSOLE_LETTERS = {"D", "E"};
    private static final int CONSOLE_SIZE = 15;

    /** Кнопки меню вверху слева, как в оригинале: меню, цивилопедия, советники. */
    public static final int MENU_NONE = -1;
    public static final int MENU_MENU = 0;
    public static final int MENU_PEDIA = 1;
    public static final int MENU_ADVISORS = 2;
    /** Вырезки кнопок в листе {@code menuButtons.pcx}: столбцы и строки состояний (обычная, под курсором, нажатая). */
    private static final int[] MENU_CELL_X = {1, 37, 74};
    private static final int[] MENU_CELL_Y = {1, 61, 120};
    private static final int MENU_SIZE = 35;
    private static final int MENU_STEP = 37;
    private static final int MENU_TOP = 12;

    private static final int LEFT_W = 280;
    private static final int LEFT_H = 130;
    /** Окно мини-карты внутри левой рамки: отступы слева и снизу, размер. */
    private static final int MINI_X = 24;
    private static final int MINI_Y = 14;
    private static final int MINI_W = 232;
    private static final int MINI_H = 103;
    private static final int RIGHT_W = 294;
    private static final int RIGHT_H = 137;
    private static final int TURN_W = 47;
    private static final int TURN_H = 28;
    private static final int BUTTON = 32;
    private static final int BUTTON_GAP = 6;
    private static final int BUTTONS_BOTTOM = 12;
    private static final Color INK = new Color(0.22f, 0.15f, 0.07f, 1);

    private final Optional<Texture> leftBox;
    private final Optional<Texture> rightBox;
    private final Optional<Texture> buttons;
    private final Optional<Texture> buttonsHover;
    private final Optional<Texture> menuButtons;
    private final Optional<Texture> buttonsPressed;
    private final Optional<Texture> nextTurn;
    private final Optional<Texture> console;
    /** Лист кнопок над правой панелью в трёх состояниях: обычном, под курсором, нажатом. */
    private final Optional<Texture>[] cycle;
    private final BitmapFont font;
    private final boolean russian;
    private Texture minimap;
    private float mapPixelWidth = 1;
    private float mapPixelHeight = 1;

    public Civ3Hud(Optional<Civ3Install> civ3, BitmapFont font, boolean russian) {
        this.leftBox = masked(civ3, "Art/interface/box left color.pcx", "Art/interface/box left alpha.pcx");
        this.rightBox = masked(civ3, "Art/interface/box right color.pcx", "Art/interface/box right alpha.pcx");
        this.menuButtons = masked(civ3, "Art/interface/menuButtons.pcx", "Art/interface/menuButtonsAlpha.pcx");
        this.buttons = masked(civ3, "Art/interface/NormButtons.PCX", null);
        this.buttonsHover = masked(civ3, "Art/interface/rolloverbuttons.PCX", null);
        this.buttonsPressed = masked(civ3, "Art/interface/highlightedbuttons.PCX", null);
        this.nextTurn = masked(civ3, "Art/interface/nextturn states color.pcx",
                "Art/interface/nextturn states alpha.pcx");
        this.console = masked(civ3, "Art/interface/consoleButtons.pcx", null);
        @SuppressWarnings("unchecked")
        Optional<Texture>[] sheets = new Optional[] {
                 cycleSheet(civ3, "Art/interface/x_cycle button normal.PCX"),
                 cycleSheet(civ3, "Art/interface/x_cycle button rollover.PCX"),
                cycleSheet(civ3, "Art/interface/x_cycle button select.PCX")};
        this.cycle = sheets;
        this.font = font;
        this.russian = russian;
    }

    /**
     * Картинка с прозрачностью из отдельного листа-маски: чем светлее точка маски, тем плотнее точка
     * картинки. Без маски прозрачны только «прозрачные» цвета палитры.
     */
    private static Optional<Texture> masked(Optional<Civ3Install> civ3, String colorPath, String alphaPath) {
        Optional<RgbaImage> color = civ3.flatMap(install -> install.art(colorPath));
        if (color.isEmpty()) {
            return Optional.empty();
        }
        Optional<RgbaImage> alpha = alphaPath == null ? Optional.empty() : civ3.flatMap(install -> install.art(alphaPath));
        RgbaImage image = color.get();
        if (alpha.isEmpty() || alpha.get().width() != image.width() || alpha.get().height() != image.height()) {
            return Optional.of(Civ3TerrainRenderer.toTexture(image));
        }
        int[] pixels = image.argb().clone();
        int[] mask = alpha.get().argb();
        for (int i = 0; i < pixels.length; i++) {
            int opacity = mask[i] >>> 24 == 0 ? 0 : mask[i] >> 8 & 0xFF;
            pixels[i] = opacity << 24 | pixels[i] & 0xFFFFFF;
        }
        return Optional.of(Civ3TerrainRenderer.toTexture(new RgbaImage(image.width(), image.height(), pixels)));
    }

    /**
     * Лист кнопок над правой панелью: прозрачность — из общей маски {@code x_cycle button alpha.PCX} (она 128×128, а
     * обычный лист больше: на нём ещё нарисована разметка — за маской всё прозрачно).
     */
    private static Optional<Texture> cycleSheet(Optional<Civ3Install> civ3, String colorPath) {
        Optional<RgbaImage> color = civ3.flatMap(install -> install.art(colorPath));
        Optional<RgbaImage> alpha = civ3.flatMap(install -> install.art("Art/interface/x_cycle button alpha.PCX"));
        if (color.isEmpty() || alpha.isEmpty()) {
            return Optional.empty();
        }
        RgbaImage image = color.get();
        RgbaImage mask = alpha.get();
        int width = Math.min(image.width(), mask.width());
        int height = Math.min(image.height(), mask.height());
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int bright = mask.argb()[y * mask.width() + x] >> 8 & 0xFF;
                pixels[y * width + x] = bright << 24 | image.argb()[y * image.width() + x] & 0xFFFFFF;
            }
        }
        return Optional.of(Civ3TerrainRenderer.toTexture(new RgbaImage(width, height, pixels)));
    }

    /** Левый край и низ кнопки над правой панелью (точки окна, низ — от нижнего края). */
    private static float cycleLeft(int button, int screenWidth) {
        return screenWidth - RIGHT_W + CYCLE_BUTTONS[button][0];
    }

    private static float cycleBottom(int button) {
        return RIGHT_H + CYCLE_BUTTONS[button][1] - CYCLE_H;
    }

    /** Левый край и низ квадратной кнопки ({@code 0} — D, {@code 1} — E) в точках окна. */
    private static float consoleLeft(int button, int screenWidth) {
        return screenWidth - RIGHT_W + CONSOLE_BUTTONS[button][0];
    }

    private static float consoleBottom(int button) {
        return RIGHT_H - CONSOLE_BUTTONS[button][1] - CONSOLE_SIZE;
    }

    /** Есть ли графика панелей; без неё сведения показывает простая панель {@link Hud}. */
    public boolean available() {
        return leftBox.isPresent() && rightBox.isPresent() && buttons.isPresent();
    }

    /**
     * Перерисовывает мини-карту по новому снимку мира: точка на клетку, цвет — по рельефу,
     * территория подкрашена цветом владельца, города — белые.
     *
     * @param viewer игрок, чьими глазами смотреть сквозь туман войны: неразведанное — чёрное, владельцы и
     *               города — какими он их знает; {@link MapSnapshot#NONE} — всё как есть
     */
    public void setMap(MapSnapshot map, Color[] playerColors, float mapPixelWidth, float mapPixelHeight, int viewer) {
        this.mapPixelWidth = mapPixelWidth;
        this.mapPixelHeight = mapPixelHeight;
        GridTopology grid = map.grid();
        Pixmap pixmap = new Pixmap(grid.width(), grid.height(), Pixmap.Format.RGBA8888);
        pixmap.setColor(0, 0, 0, 1);
        pixmap.fill();
        // На сетке ромбов клетка занимает две точки в строке; на квадратной — одну.
        int span = Math.max(1, grid.width() * grid.height() / Math.max(1, grid.tileCount()));
        Color color = new Color();
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (!map.explored(viewer, tile)) {
                continue;
            }
            terrainColor(map, tile, color);
            int owner = map.knownOwner(viewer, tile);
            if (owner != MapSnapshot.NONE) {
                color.lerp(playerColors[owner % playerColors.length], 0.55f);
            }
            if (map.visible(viewer, tile) ? map.cityAt(tile) != MapSnapshot.NONE
                    : map.rememberedCityAt(viewer, tile) != MapSnapshot.NONE) {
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
    public Texture minimap() {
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

    // ---- Где что лежит на экране (координаты от левого нижнего угла окна)

    private static float commandLeft(int slot, int count, int screenWidth) {
        float total = count * BUTTON + (count - 1) * BUTTON_GAP;
        return (screenWidth - total) / 2f + slot * (BUTTON + BUTTON_GAP);
    }

    /**
     * Команды, доступные сейчас: два ряда, как в оригинале, — внизу обычные приказы, над ними умения
     * юнита. Того, что юнит сейчас сделать не может, в ряду нет.
     *
     * @param row 0 — нижний ряд, 1 — верхний
     */
    private static int[] commands(boolean unitSelected, int abilities, int row) {
        if (!unitSelected) {
            return new int[0];
        }
        int[] shown = new int[ROWS[row].length];
        int count = 0;
        for (int[] command : ROWS[row]) {
            if ((abilities & command[0]) != 0) {
                shown[count++] = command[1];
            }
        }
        return java.util.Arrays.copyOf(shown, count);
    }

    private static float rowBottom(int row) {
        return BUTTONS_BOTTOM + row * (BUTTON + BUTTON_GAP);
    }

    /** Кнопка меню под точкой экрана или {@link #MENU_NONE}; {@code left} — левый край первой кнопки. */
    public int menuButtonAt(int x, int yDown, int left) {
        if (menuButtons.isEmpty() || yDown < MENU_TOP || yDown >= MENU_TOP + MENU_SIZE) {
            return MENU_NONE;
        }
        int button = Math.floorDiv(x - left, MENU_STEP);
        return button >= 0 && button < MENU_CELL_X.length && x - left - button * MENU_STEP < MENU_SIZE ? button
                : MENU_NONE;
    }

    /** Рисует кнопки меню; {@code hover} — кнопка под курсором, {@code pressed} — зажата ли на ней мышь. */
    public void drawMenuButtons(SpriteBatch batch, int screenWidth, int screenHeight, int left, int hover, boolean pressed) {
        if (menuButtons.isEmpty()) {
            return;
        }
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        batch.begin();
        batch.setColor(Color.WHITE);
        for (int button = 0; button < MENU_CELL_X.length; button++) {
            int state = button != hover ? 0 : pressed ? 2 : 1;
            batch.draw(menuButtons.get(), left + button * MENU_STEP, screenHeight - MENU_TOP - MENU_SIZE, MENU_SIZE,
                    MENU_SIZE, MENU_CELL_X[button], MENU_CELL_Y[state], MENU_SIZE, MENU_SIZE, false, false);
        }
        batch.end();
    }

    /**
     * Команда под точкой экрана ({@code yDown} — от верхнего края) или {@link #NO_COMMAND}.
     *
     * @param consoleShown какие квадратные кнопки видны: биты {@link #CONSOLE_DIPLOMACY}, {@link #CONSOLE_ESPIONAGE}
     */
    public int commandAt(int x, int yDown, int screenWidth, int screenHeight, boolean unitSelected, int abilities,
                  int consoleShown) {
        int y = screenHeight - yDown;
        float turnLeft = screenWidth - RIGHT_W;
        if (x >= turnLeft && x < turnLeft + TURN_W && y >= RIGHT_H - TURN_H && y < RIGHT_H) {
            return COMMAND_END_TURN;
        }
        for (int button = 0; console.isPresent() && button < CONSOLE_BUTTONS.length; button++) {
            float left = consoleLeft(button, screenWidth);
            float bottom = consoleBottom(button);
            if ((consoleShown & 1 << button) != 0 && x >= left && x < left + CONSOLE_SIZE && y >= bottom
                    && y < bottom + CONSOLE_SIZE) {
                return COMMAND_DIPLOMACY + button;
            }
        }
        for (int button = 0; cycle[0].isPresent() && button < CYCLE_BUTTONS.length; button++) {
            float left = cycleLeft(button, screenWidth);
            float bottom = cycleBottom(button);
            if (x >= left && x < left + CYCLE_BUTTONS[button][4] && y >= bottom && y < bottom + CYCLE_H) {
                return COMMAND_CITY_PREV + button;
            }
        }
        for (int row = 0; row < 2; row++) {
            int[] shown = commands(unitSelected, abilities, row);
            for (int slot = 0; slot < shown.length; slot++) {
                float left = commandLeft(slot, shown.length, screenWidth);
                if (x >= left && x < left + BUTTON && y >= rowBottom(row) && y < rowBottom(row) + BUTTON) {
                    return shown[slot];
                }
            }
        }
        return NO_COMMAND;
    }

    /** Закрывает ли панель точку экрана: щелчок здесь не должен доставаться карте. */
    public boolean contains(int x, int yDown, int screenWidth, int screenHeight) {
        int y = screenHeight - yDown;
        return x < LEFT_W && y < LEFT_H || x >= screenWidth - RIGHT_W && y < RIGHT_H
                || cycle[0].isPresent() && x >= cycleLeft(0, screenWidth)
                && x < cycleLeft(CYCLE_BUTTONS.length - 1, screenWidth) + CYCLE_BUTTONS[CYCLE_BUTTONS.length - 1][4]
                && y < RIGHT_H + CYCLE_BUTTONS[1][1];
    }

    /**
     * Точка мира, на которую указывает щелчок по мини-карте.
     *
     * @return {@code {x, y}} в мировых координатах или {@code null}, если щелчок мимо мини-карты
     */
    public float[] minimapTarget(int x, int yDown, int screenHeight) {
        int y = screenHeight - yDown;
        if (x < MINI_X || x >= MINI_X + MINI_W || y < MINI_Y || y >= MINI_Y + MINI_H) {
            return null;
        }
        float fx = (x - MINI_X) / (float) MINI_W;
        float fy = 1 - (y - MINI_Y) / (float) MINI_H;
        return new float[] {fx * mapPixelWidth, -fy * mapPixelHeight};
    }

    private static String commandName(int command, boolean russian) {
        return switch (command) {
            case COMMAND_SKIP -> "Hold: skip the turn (Space)";
            case COMMAND_WAIT -> "Wait: next unit (W)";
            case COMMAND_FORTIFY -> "Fortify (F)";
            case COMMAND_SENTRY -> "Sentry (Y)";
            case COMMAND_GOTO -> "Go to (G)";
            case COMMAND_PILLAGE -> "Pillage (P)";
            case COMMAND_JOIN_CITY -> "Join city (Shift+J)";
            case COMMAND_UPGRADE -> "Upgrade unit (U)";
            case COMMAND_FORTRESS -> "Build fortress (Ctrl+F)";
            case COMMAND_AIRFIELD -> "Build airfield (Ctrl+A)";
            case COMMAND_BOMBARD -> "Bombard (B)";
            case COMMAND_BOMBING -> "Bombing mission (B)";
            case COMMAND_INTERCEPT -> "Air superiority mission (S)";
            case COMMAND_REBASE -> "Re-base mission (G)";
            case COMMAND_ROAD_TO -> "Build road to (Ctrl+R)";
            case COMMAND_RAILROAD -> "Build railroad (Shift+R)";
            case COMMAND_RAILROAD_TO -> "Build railroad to (Ctrl+Shift+R)";
            case COMMAND_DISBAND -> russian ? "Распустить (D)" : "Disband (D)";
            case COMMAND_COLONY -> "Build colony (B)";
            case COMMAND_FOUND_CITY -> russian ? "Основать город (B)" : "Found city (B)";
            case COMMAND_END_TURN -> russian ? "Конец хода (Enter)" : "End turn (Enter)";
            case COMMAND_ROAD -> "Build road (R)";
            case COMMAND_MINE -> "Build mine (M)";
            case COMMAND_IRRIGATE -> "Irrigate (I)";
            case COMMAND_CLEAR_FOREST -> "Clear forest (Shift+C)";
            case COMMAND_CLEAR_WETLANDS -> "Clear wetlands (Shift+C)";
            case COMMAND_CITY_PREV -> "Previous city";
            case COMMAND_CITY -> "Center on city";
            case COMMAND_CITY_NEXT -> "Next city";
            case COMMAND_STACK_ALL -> "Move units in stack (X)";
            case COMMAND_STACK_TYPE -> "Move units of same type in stack (Ctrl+X)";
            case COMMAND_UNIT_PREV -> "Previous unit";
            case COMMAND_UNIT -> "Center on unit (C)";
            case COMMAND_UNIT_NEXT -> "Next unit (W)";
            case COMMAND_DIPLOMACY -> "Start Diplomacy";
            case COMMAND_ESPIONAGE -> "Espionage";
            default -> "";
        };
    }

    /**
     * @param lines        строки для панели сведений; первая — заголовок
     * @param hover        команда под курсором или {@link #NO_COMMAND}
     * @param hoverTurns   за сколько ходов будет сделана работа под курсором; 0 — не работа, число не пишется
     * @param pressed      команда, на которой сейчас зажата кнопка мыши, или {@link #NO_COMMAND}
     * @param turnReady    всем юнитам игрока уже нечем ходить: кнопка конца хода мигает
     * @param blink        доля от 0 до 1 для мигания
     * @param consoleShown какие квадратные кнопки видны: биты {@link #CONSOLE_DIPLOMACY}, {@link #CONSOLE_ESPIONAGE}
     * @param consoleOpen  квадратная кнопка, чьё окно сейчас открыто (она нажата), или {@link #NO_COMMAND}
     */
    public void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, OrthographicCamera camera,
              String[] lines, int hover, int hoverTurns, int pressed, boolean unitSelected, int abilities,
              boolean turnReady, float blink, int consoleShown, int consoleOpen) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        float rightX = screenWidth - RIGHT_W;

        batch.begin();
        batch.setColor(Color.WHITE);
        batch.draw(leftBox.get(), 0, 0);
        if (minimap != null) {
            batch.draw(minimap, MINI_X, MINI_Y, MINI_W, MINI_H);
        }
        batch.draw(rightBox.get(), rightX, 0);
        nextTurn.ifPresent(texture -> {
            // Три состояния кнопки в листе: обычное, под курсором и нажатое. Обычная уже нарисована в левом
            // верхнем углу листа панели — состояние кладётся точно на неё, иначе кнопка двоится. Когда всем
            // юнитам уже нечем ходить, кнопка мигает, зовя закончить ход.
            int state = pressed == COMMAND_END_TURN && hover == COMMAND_END_TURN ? 2
                    : hover == COMMAND_END_TURN ? 1 : turnReady && blink > 0.5f ? 1 : 0;
            batch.draw(texture, rightX, RIGHT_H - TURN_H, TURN_W, TURN_H,
                    state * TURN_W, 0, TURN_W, TURN_H, false, false);
        });
        for (int button = 0; cycle[0].isPresent() && button < CYCLE_BUTTONS.length; button++) {
            int command = COMMAND_CITY_PREV + button;
            int state = hover != command ? 0 : pressed == command ? 2 : 1;
            Texture sheet = cycle[state].orElse(cycle[0].get());
            int[] cell = CYCLE_BUTTONS[button];
            batch.draw(sheet, cycleLeft(button, screenWidth), cycleBottom(button), cell[4], CYCLE_H,
                    cell[2], cell[3], cell[4], CYCLE_H, false, false);
        }
        for (int button = 0; console.isPresent() && button < CONSOLE_BUTTONS.length; button++) {
            int command = COMMAND_DIPLOMACY + button;
            if ((consoleShown & 1 << button) == 0) {
                continue;
            }
            // Как в оригинале: под курсором кнопка оранжевая, нажатая (и пока открыто её окно) — голубая.
            int state = consoleOpen == command || pressed == command && hover == command ? 2 : hover == command ? 1 : 0;
            float left = consoleLeft(button, screenWidth);
            float bottom = consoleBottom(button);
            batch.draw(console.get(), left, bottom, CONSOLE_SIZE, CONSOLE_SIZE, 1 + state * 16, 1, CONSOLE_SIZE,
                    CONSOLE_SIZE, false, false);
            font.setColor(Color.BLACK);
            font.draw(batch, CONSOLE_LETTERS[button], left, bottom + CONSOLE_SIZE - 1, CONSOLE_SIZE, Align.center,
                    false);
        }
        for (int i = 0; i < lines.length; i++) {
            font.setColor(INK);
            font.draw(batch, lines[i], rightX + 54, RIGHT_H - 26 - i * 19, RIGHT_W - 88, Align.left, false);
        }
        for (int row = 0; row < 2; row++) {
            int[] shown = commands(unitSelected, abilities, row);
            for (int slot = 0; slot < shown.length; slot++) {
                int[] cell = COMMAND_CELL[shown[slot]];
                // Как в оригинале, у кнопки три листа: обычный, под курсором и нажатый.
                boolean over = hover == shown[slot];
                Texture sheet = over && pressed == shown[slot] && buttonsPressed.isPresent() ? buttonsPressed.get()
                        : over && buttonsHover.isPresent() ? buttonsHover.get() : buttons.get();
                batch.draw(sheet, commandLeft(slot, shown.length, screenWidth), rowBottom(row), BUTTON, BUTTON,
                        cell[0] * BUTTON, cell[1] * BUTTON, BUTTON, BUTTON, false, false);
            }
        }
        if (hover != NO_COMMAND) {
            // Подсказка к кнопке под курсором: белым с тенью над рядами кнопок; у работы — за сколько ходов.
            String name = commandName(hover, russian)
                    + (hoverTurns <= 0 ? "" : hoverTurns == 1 ? " (1 turn)" : " (" + hoverTurns + " turns)");
            float y = rowBottom(1) + BUTTON + 24;
            font.setColor(Color.BLACK);
            font.draw(batch, name, 1, y - 1, screenWidth, Align.center, false);
            font.setColor(Color.WHITE);
            font.draw(batch, name, 0, y, screenWidth, Align.center, false);
        }
        font.setColor(Color.WHITE);
        batch.end();

        // Рамка на мини-карте: какая часть мира сейчас видна.
        float left = (camera.position.x - camera.viewportWidth * camera.zoom / 2) / mapPixelWidth;
        float right = (camera.position.x + camera.viewportWidth * camera.zoom / 2) / mapPixelWidth;
        float top = -(camera.position.y + camera.viewportHeight * camera.zoom / 2) / mapPixelHeight;
        float bottom = -(camera.position.y - camera.viewportHeight * camera.zoom / 2) / mapPixelHeight;
        float x0 = MINI_X + MINI_W * Math.max(0, Math.min(1, left));
        float x1 = MINI_X + MINI_W * Math.max(0, Math.min(1, right));
        float y0 = MINI_Y + MINI_H * (1 - Math.max(0, Math.min(1, bottom)));
        float y1 = MINI_Y + MINI_H * (1 - Math.max(0, Math.min(1, top)));
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(Color.WHITE);
        shapes.rect(x0, y0, x1 - x0, y1 - y0);
        shapes.end();
    }

    @Override
    public void dispose() {
        leftBox.ifPresent(Texture::dispose);
        rightBox.ifPresent(Texture::dispose);
        buttons.ifPresent(Texture::dispose);
        buttonsHover.ifPresent(Texture::dispose);
        menuButtons.ifPresent(Texture::dispose);
        buttonsPressed.ifPresent(Texture::dispose);
        nextTurn.ifPresent(Texture::dispose);
        console.ifPresent(Texture::dispose);
        for (Optional<Texture> sheet : cycle) {
            sheet.ifPresent(Texture::dispose);
        }
        if (minimap != null) {
            minimap.dispose();
        }
    }
}
