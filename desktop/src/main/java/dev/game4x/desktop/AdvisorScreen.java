package dev.game4x.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.view.MapSnapshot;

import java.util.Map;
import java.util.Optional;

/**
 * Экраны советников Civ3 на родных фонах {@code Art/Advisors} (1024×768): внутренний, торговый,
 * военный, внешний, культурный и научный. Показывают то, что в игре уже есть; чего нет
 * (дипломатия, культура, расходы казны), о том сказано на самом экране.
 *
 * <p>Научный экран — дерево технологий эпохи: фон со стрелками и рамки технологий
 * ({@code techboxes.pcx}) на местах, записанных в правилах игры. Щелчок по доступной технологии
 * выбирает её для изучения. Внутренний экран — казна, ползунок науки и список городов; щелчок по
 * городу открывает его.
 *
 * <p>Как и экран города, рисуется по центру окна в своём размере; координаты ниже — в пикселях
 * фона от его левого верхнего угла.
 */
final class AdvisorScreen implements Disposable {

    static final int NONE = -1;
    static final int DOMESTIC = 0;
    static final int TRADE = 1;
    static final int MILITARY = 2;
    static final int FOREIGN = 3;
    static final int CULTURE = 4;
    static final int SCIENCE = 5;
    private static final String[] TITLES = {"DOMESTIC ADVISOR", "TRADE ADVISOR", "MILITARY ADVISOR",
            "FOREIGN ADVISOR", "CULTURAL ADVISOR", "SCIENCE ADVISOR"};
    /** Листы портретов советников: столбцы — настроение, строки — эпоха. */
    private static final String[] PORTRAITS = {"DOMESTIC", "TRADE", "MILITARY", "FOREIGN", "CULTURE", "SCIENCE"};
    private static final int HAPPY = 0;
    private static final int SAD = 2;
    private static final int SURPRISED = 3;
    private static final String[] ERAS = {"Ancient Times", "Middle Ages", "Industrial Ages", "Modern Times"};

    /** Что значит щелчок: ничего, закрыть, открыть город, изучать технологию. */
    static final int ACT_NONE = 0;
    static final int ACT_CLOSE = 1;
    static final int ACT_CITY = 2;
    static final int ACT_RESEARCH = 3;

    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    private static final int CLOSE_X = 975;
    private static final int CLOSE_Y = 726;
    private static final int CLOSE_W = 28;
    private static final int CLOSE_H = 34;
    /** Головы советников в столбик слева, как в оригинале: по ним переходят от одного к другому. */
    private static final int TAB_X = 6;
    private static final int TAB_Y = 242;
    private static final int TAB_STEP = 62;
    private static final int TAB_SIZE = 56;
    /** Портрет советника справа вверху и рамка с его репликой под ним. */
    private static final int PORTRAIT_X = 850;
    private static final int PORTRAIT_CELL = 150;
    private static final int PORTRAIT_TOP = 40;
    private static final int PORTRAIT_SHOWN = 108;
    /** Сколько строк сверху ячейки портрета не показывается: над причёской в листе пусто. */
    private static final int PORTRAIT_SKIP = 2;
    /** Верх портрета на экране: низ его на несколько точек заходит за рамку с репликой. */
    private static final int PORTRAIT_Y = 6;
    private static final int SPEECH_X = 801;
    private static final int SPEECH_Y = 106;
    private static final int SPEECH_W = 207;
    private static final int SPEECH_H = 132;
    /** Список городов внутреннего советника: первая строка, шаг и сколько строк помещается. */
    private static final int ROW_Y = 282;
    private static final int ROW_H = 45;
    private static final int ROWS = 9;
    /**
     * Ползунки внутреннего советника — наука и развлечения. Дорожки нарисованы на фоне: по X от
     * {@link #SLIDER_X} на {@link #SLIDER_W}, по Y — {@link #SLIDER_TRACK_Y}. Под дорожкой науки и
     * над дорожкой развлечений — «−» слева и «+» справа из {@code domestic_plusminus.pcx}.
     */
    static final int SCIENCE_SLIDER = 0;
    static final int LUXURY_SLIDER = 1;
    private static final int SLIDER_X = 566;
    private static final int SLIDER_W = 190;
    private static final int[] SLIDER_TRACK_Y = {101, 146};
    private static final int MINUS_X = 563;
    private static final int PLUS_X = 735;
    private static final int[] MINUS_Y = {116, 130};
    private static final int[] PLUS_Y = {112, 126};
    private static final int SIGN_W = 11;
    private static final int MINUS_H = 5;
    private static final int PLUS_H = 12;
    /** Рамка технологии в листе: ширина, высота, шаг столбцов состояний и строка по эпохе. */
    private static final int BOX_W = 160;
    private static final int BOX_H = 70;
    private static final int BOX_STEP = 189;
    private static final int[] BOX_ROW_Y = {88, 445, 798, 1156};
    /** Кнопки смены эпохи внизу научного экрана. */
    private static final int NAV_W = 130;
    private static final int NAV_H = 33;
    private static final int NAV_Y = 722;
    private static final int NAV_PREVIOUS_X = 284;
    private static final int NAV_NEXT_X = 612;
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);
    private static final Color HOT_INK = new Color(0.60f, 0.12f, 0.05f, 1);
    private static final Color GREEN_INK = new Color(0.10f, 0.45f, 0.10f, 1);
    private static final Color BLUE_INK = new Color(0.10f, 0.20f, 0.60f, 1);
    private static final Color PURPLE_INK = new Color(0.55f, 0.10f, 0.55f, 1);
    private static final Color GOLD_INK = new Color(0.50f, 0.42f, 0.05f, 1);
    /** Вырезки значков в листе {@code CityIcons.pcx}: x, y, ширина, высота. */
    private static final int[] FLASK = {39, 3, 16, 28};
    private static final int[] FACE = {382, 9, 13, 15};
    private static final int[] COMMERCE = {66, 4, 25, 24};
    private static final int[] SHIELD = {132, 9, 16, 18};
    private static final int[] FOOD = {192, 8, 20, 19};
    private static final Color ROW_HOVER = new Color(0.80f, 0.66f, 0.38f, 0.45f);

    private final Optional<Texture>[] backgrounds;
    private final Optional<Texture>[] scienceBackgrounds;
    private final Optional<Texture> boxes;
    private final Optional<Texture> exit;
    private final Optional<Texture> nav;
    private final Optional<Texture> icons;
    private final Optional<Texture> tabs;
    private final Optional<Texture> signs;
    private final Optional<Texture> speech;
    private final CitizenHeads heads;
    private final Optional<Texture>[] portraits;
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private Map<String, int[]> techPositions = Map.of();

    private int kind = NONE;
    /** На сколько строк прокручен список городов внутреннего советника. */
    private int scroll;
    /** Эпоха, дерево которой показывает научный экран. */
    private int era;
    private int actionValue;
    private float originX;
    private float originY;
    private float scale = 1;

    @SuppressWarnings("unchecked")
    AdvisorScreen(Optional<Civ3Install> civ3, BitmapFont font, BitmapFont smallFont, CitizenHeads heads) {
        this.font = font;
        this.smallFont = smallFont;
        String[] files = {"domestic", "trade", "military", "foreign", "culture"};
        backgrounds = new Optional[files.length];
        for (int i = 0; i < files.length; i++) {
            backgrounds[i] = load(civ3, "Art/Advisors/" + files[i] + ".pcx");
        }
        String[] science = {"science_ancient", "science_middle", "science_industrial", "science_modern"};
        scienceBackgrounds = new Optional[science.length];
        for (int i = 0; i < science.length; i++) {
            scienceBackgrounds[i] = load(civ3, "Art/Advisors/" + science[i] + ".pcx");
        }
        boxes = load(civ3, "Art/Advisors/techboxes.pcx");
        exit = load(civ3, "Art/Advisors/advisor_EXIT.pcx");
        nav = load(civ3, "Art/Tech Chooser/scienceNAV.pcx");
        icons = load(civ3, "Art/city screen/CityIcons.pcx");
        tabs = load(civ3, "Art/SmallHeads/advisor_tab.pcx");
        signs = load(civ3, "Art/Advisors/domestic_plusminus.pcx");
        speech = load(civ3, "Art/Advisors/dialogbox.pcx");
        this.heads = heads;
        portraits = new Optional[PORTRAITS.length];
        for (int i = 0; i < PORTRAITS.length; i++) {
            portraits[i] = load(civ3, "Art/SmallHeads/popup" + PORTRAITS[i] + ".pcx");
        }
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли фоны советников; без них экраны не открываются. */
    boolean available() {
        return backgrounds[DOMESTIC].isPresent();
    }

    /** @param positions левый верхний угол рамки технологии на научном экране по её id */
    void setTechPositions(Map<String, int[]> positions) {
        techPositions = positions;
    }

    /** Открывает советника; научный встаёт на эпоху технологии, которую игрок изучает или может изучать. */
    void open(int advisor, MapSnapshot map, int player) {
        kind = advisor;
        scroll = 0;
        if (advisor == SCIENCE && player < map.playerCount()) {
            int tech = map.playerResearch(player);
            for (int other = 0; tech == MapSnapshot.NONE && other < map.techs().size(); other++) {
                tech = map.playerCanResearch(player, other) ? other : tech;
            }
            era = tech == MapSnapshot.NONE ? 0 : Math.min(ERAS.length - 1, Math.max(0, map.techs().get(tech).era()));
        }
    }

    void close() {
        kind = NONE;
    }

    /** Какой советник открыт или {@link #NONE}. */
    int kind() {
        return kind;
    }

    /** Листает эпохи на научном экране. */
    void shiftEra(int step) {
        era = Math.max(0, Math.min(ERAS.length - 1, era + step));
    }

    /** К чему относится последнее действие: номер города, технологии или новая доля науки. */
    int actionValue() {
        return actionValue;
    }

    void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    private float sx(float x) {
        return originX + x * scale;
    }

    private float sy(float yFromTop) {
        return originY + (HEIGHT - yFromTop) * scale;
    }

    /** Точка экрана в координатах фона. */
    private float frameX(int x) {
        return (x - originX) / scale;
    }

    private float frameY(int yDown, int screenHeight) {
        return HEIGHT - (screenHeight - yDown - originY) / scale;
    }

    private static boolean inside(float x, float y, float left, float top, float width, float height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    /** Города игрока по порядку основания: номер города в строке списка или {@link MapSnapshot#NONE}. */
    private static int cityInRow(MapSnapshot map, int player, int row) {
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) == player && row-- == 0) {
                return city;
            }
        }
        return MapSnapshot.NONE;
    }

    /** Технология, чья рамка под точкой фона, или {@link MapSnapshot#NONE}. */
    private int techAt(MapSnapshot map, float x, float y) {
        for (int tech = 0; tech < map.techs().size(); tech++) {
            TechDef def = map.techs().get(tech);
            int[] at = techPositions.get(def.id());
            if (def.era() == era && at != null && inside(x, y, at[0], at[1], BOX_W, BOX_H)) {
                return tech;
            }
        }
        return MapSnapshot.NONE;
    }

    /** Знак ползунка под точкой фона: -1 — «−», 1 — «+», 0 — ни тот ни другой. Зона щелчка шире самой картинки. */
    private static int signAt(int slider, float fx, float fy) {
        if (inside(fx, fy, MINUS_X - 4, MINUS_Y[slider] - 5, SIGN_W + 8, MINUS_H + 10)) {
            return -1;
        }
        return inside(fx, fy, PLUS_X - 4, PLUS_Y[slider] - 2, SIGN_W + 8, PLUS_H + 4) ? 1 : 0;
    }

    /**
     * Новое значение ползунка, на которое указывает точка экрана: щелчок по дорожке ставит ручку
     * под курсор, по «−» и «+» — сдвигает на десять. Доли идут десятками процентов, как в оригинале.
     *
     * @param slider    {@link #SCIENCE_SLIDER} или {@link #LUXURY_SLIDER}
     * @param current   нынешнее значение
     * @param trackOnly смотреть только дорожку: так ручку тянут зажатой мышью
     * @return значение 0..100 или -1, если точка не на ползунке
     */
    int sliderValue(int slider, int x, int yDown, int screenHeight, int current, boolean trackOnly) {
        if (kind != DOMESTIC) {
            return -1;
        }
        float fx = frameX(x);
        float fy = frameY(yDown, screenHeight);
        if (inside(fx, fy, SLIDER_X - 10, SLIDER_TRACK_Y[slider] - 8, SLIDER_W + 20, 16)) {
            return Math.max(0, Math.min(10, Math.round((fx - SLIDER_X) / SLIDER_W * 10))) * 10;
        }
        int sign = trackOnly ? 0 : signAt(slider, fx, fy);
        return sign == 0 ? -1 : Math.max(0, Math.min(100, current + sign * 10));
    }

    /** Прокручивает список городов внутреннего советника на {@code rows} строк. */
    void scroll(int rows, MapSnapshot map, int player) {
        int cities = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            cities += map.cityOwner(city) == player ? 1 : 0;
        }
        scroll = Math.max(0, Math.min(Math.max(0, cities - ROWS), scroll + rows));
    }

    /**
     * Щелчок по экрану советника.
     *
     * @return что он значит ({@code ACT_*}); подробность — в {@link #actionValue()}
     */
    int click(int x, int yDown, int screenHeight, MapSnapshot map, int player) {
        float fx = frameX(x);
        float fy = frameY(yDown, screenHeight);
        if (inside(fx, fy, CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H)) {
            return ACT_CLOSE;
        }
        for (int tab = 0; tab < TITLES.length; tab++) {
            if (inside(fx, fy, TAB_X, TAB_Y + tab * TAB_STEP, TAB_SIZE, TAB_SIZE)) {
                open(tab, map, player);
                return ACT_NONE;
            }
        }
        if (kind == DOMESTIC) {
            int row = (int) Math.floor((fy - ROW_Y) / ROW_H);
            int city = fy >= ROW_Y && row < ROWS && fx > 76 && fx < 972 ? cityInRow(map, player, row + scroll)
                    : MapSnapshot.NONE;
            if (city != MapSnapshot.NONE) {
                actionValue = city;
                return ACT_CITY;
            }
        } else if (kind == SCIENCE) {
            if (inside(fx, fy, NAV_PREVIOUS_X, NAV_Y, NAV_W, NAV_H)) {
                shiftEra(-1);
            } else if (inside(fx, fy, NAV_NEXT_X, NAV_Y, NAV_W, NAV_H)) {
                shiftEra(1);
            } else {
                int tech = techAt(map, fx, fy);
                if (tech != MapSnapshot.NONE && map.playerCanResearch(player, tech)) {
                    actionValue = tech;
                    return ACT_RESEARCH;
                }
            }
        }
        return ACT_NONE;
    }

    /**
     * @param units  рисует значки юнитов на военном экране
     * @param mouseX курсор: подсвечивает то, по чему можно щёлкнуть
     */
    void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, MapSnapshot map,
              int player, Color[] playerColors, Civ3UnitRenderer units, int mouseX, int mouseYDown) {
        layout(screenWidth, screenHeight);
        float fx = frameX(mouseX);
        float fy = frameY(mouseYDown, screenHeight);
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Gdx.gl.glDisable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(0, 0, screenWidth, screenHeight);
        shapes.end();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        Optional<Texture> background = kind == SCIENCE ? scienceBackgrounds[era].or(() -> scienceBackgrounds[0])
                : backgrounds[kind];
        batch.begin();
        batch.setColor(Color.WHITE);
        background.ifPresent(texture -> batch.draw(texture, originX, originY, WIDTH * scale, HEIGHT * scale));
        int closeState = inside(fx, fy, CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H) ? 1 : 0;
        exit.ifPresent(texture -> batch.draw(texture, sx(CLOSE_X), sy(CLOSE_Y + CLOSE_H), CLOSE_W * scale,
                CLOSE_H * scale, closeState * CLOSE_W, 0, CLOSE_W, CLOSE_H, false, false));
        // Заголовок вразрядку, как в оригинале.
        StringBuilder title = new StringBuilder();
        for (char letter : TITLES[kind].toCharArray()) {
            title.append(letter).append(letter == ' ' ? "   " : "  ");
        }
        font.getData().setScale(1.5f);
        text(font, batch, title.toString().trim(), 40, 18, 800, Align.center, INK);
        font.getData().setScale(1);
        for (int tab = 0; tab < TITLES.length; tab++) {
            int row = tab;
            int state = tab == kind ? 2 : inside(fx, fy, TAB_X, TAB_Y + tab * TAB_STEP, TAB_SIZE, TAB_SIZE) ? 1 : 0;
            tabs.ifPresent(texture -> batch.draw(texture, sx(TAB_X), sy(TAB_Y + row * TAB_STEP + TAB_SIZE),
                    TAB_SIZE * scale, TAB_SIZE * scale, state * TAB_SIZE, row * TAB_SIZE, TAB_SIZE, TAB_SIZE, false, false));
        }
        drawAdvisor(batch, map, player);
        switch (kind) {
            case DOMESTIC -> drawDomestic(batch, map, player, units, fx, fy);
            case TRADE -> drawTrade(batch, map, player);
            case MILITARY -> drawMilitary(batch, map, player, units);
            case FOREIGN -> drawForeign(batch, map, player);
            case CULTURE -> drawCulture(batch, map, player);
            default -> drawScience(batch, map, player, fx, fy);
        }
        batch.end();

        // SpriteBatch, закончив, выключает смешивание: без него полупрозрачная подсветка легла бы сплошной.
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        if (kind == DOMESTIC) {
            // Подсветка строки города под курсором.
            int row = (int) Math.floor((fy - ROW_Y) / ROW_H);
            if (fy >= ROW_Y && row < ROWS && fx > 76 && fx < 972
                    && cityInRow(map, player, row + scroll) != MapSnapshot.NONE) {
                shapes.setColor(ROW_HOVER);
                shapes.rect(sx(78), sy(ROW_Y + (row + 1) * ROW_H - 2), 892 * scale, (ROW_H - 2) * scale);
            }
        } else if (kind == FOREIGN) {
            for (int other = 0; other < map.playerCount(); other++) {
                shapes.setColor(playerColors[other % playerColors.length]);
                shapes.rect(sx(96), sy(140 + other * 30 + 16), 16 * scale, 16 * scale);
            }
        }
        shapes.end();
    }

    /** Эпоха игрока: эпоха того, что он изучает или может изучать; по ней одет советник. */
    private static int playerEra(MapSnapshot map, int player) {
        int tech = map.playerResearch(player);
        for (int other = 0; tech == MapSnapshot.NONE && other < map.techs().size(); other++) {
            tech = map.playerCanResearch(player, other) ? other : tech;
        }
        return tech == MapSnapshot.NONE ? 0 : Math.min(ERAS.length - 1, Math.max(0, map.techs().get(tech).era()));
    }

    /** Портрет советника с выражением лица по делам игрока и его реплика в рамке. */
    private void drawAdvisor(SpriteBatch batch, MapSnapshot map, int player) {
        int cities = 0;
        int starving = 0;
        int units = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) == player) {
                cities++;
                starving += map.cityFoodSurplus(city) < 0 ? 1 : 0;
            }
        }
        for (int unit = 0; unit < map.unitSlots(); unit++) {
            units += map.unitExists(unit) && map.unitOwner(unit) == player && map.unitDef(unit).attack() > 0 ? 1 : 0;
        }
        int research = map.playerResearch(player);
        int mood = HAPPY;
        String remark;
        switch (kind) {
            case DOMESTIC -> {
                mood = cities == 0 || starving > 0 ? SAD : HAPPY;
                remark = cities == 0 ? "We have no cities yet. Let us found one."
                        : starving > 0 ? starving + (starving == 1 ? " of our cities is" : " of our cities are") + " starving!"
                        : "Our cities are doing well.";
            }
            case TRADE -> remark = "We have no one to trade with yet.";
            case MILITARY -> {
                mood = units == 0 ? SAD : HAPPY;
                remark = units == 0 ? "We have no army to speak of."
                        : "We have " + units + (units == 1 ? " fighting unit." : " fighting units.");
            }
            case FOREIGN -> {
                mood = SAD;
                remark = "We are at war with everyone we know.";
            }
            case CULTURE -> remark = "Our people have no culture to boast of yet.";
            default -> {
                mood = research == MapSnapshot.NONE ? SURPRISED : HAPPY;
                remark = research == MapSnapshot.NONE ? "Our wise men await your orders. What shall we study?"
                        : map.techs().get(research).name() + " will be ours in " + map.playerResearchTurns(player)
                        + (map.playerResearchTurns(player) == 1 ? " turn." : " turns.");
            }
        }
        int column = mood;
        int row = Math.min(ERAS.length - 1, map.playerEra(player));
        portraits[kind].ifPresent(texture -> batch.draw(texture, sx(PORTRAIT_X), sy(PORTRAIT_Y + PORTRAIT_SHOWN),
                PORTRAIT_CELL * scale, PORTRAIT_SHOWN * scale, column * PORTRAIT_CELL,
                PORTRAIT_TOP + row * PORTRAIT_CELL + PORTRAIT_SKIP, PORTRAIT_CELL, PORTRAIT_SHOWN,
                false, false));
        speech.ifPresent(texture -> batch.draw(texture, sx(SPEECH_X), sy(SPEECH_Y + SPEECH_H), SPEECH_W * scale,
                SPEECH_H * scale));
        smallFont.setColor(Color.BLACK);
        smallFont.draw(batch, remark, sx(SPEECH_X + 12), sy(SPEECH_Y + 12), (SPEECH_W - 24) * scale, Align.left, true);
        smallFont.setColor(Color.WHITE);
    }

    private void drawDomestic(SpriteBatch batch, MapSnapshot map, int player, Civ3UnitRenderer units, float fx,
                              float fy) {
        int rate = map.playerScienceRate(player);
        int income = map.playerIncome(player) + map.playerScience(player);
        // Как в оригинале: доход — вся торговля городов, наука — первая из трат.
        String[] sources = {"From cities: +" + income, "From taxmen: +0", "From other civs: +0", "From interest: +0"};
        for (int line = 0; line < sources.length; line++) {
            text(smallFont, batch, sources[line], 80, 98 + line * 16, 128, Align.right, INK);
        }
        text(smallFont, batch, "Income: " + income, 250, 106, 120, Align.left, GREEN_INK);
        int luxury = map.playerLuxury(player);
        String[] costs = {"-" + map.playerScience(player) + ": Science", "-" + luxury + ": Entertainment",
                "-0: Corruption", "-0: Maintenance", "-0: Unit costs", "-0: To other civs"};
        for (int line = 0; line < costs.length; line++) {
            text(smallFont, batch, costs[line], 384, 90 + line * 16, 160, Align.left, INK);
        }
        text(smallFont, batch, "Expenses: " + (map.playerScience(player) + luxury), 250, 154, 120, Align.left, HOT_INK);
        text(smallFont, batch, "Treasury: " + map.playerGold(player) + " Gold", 92, 197, 148, Align.left, FAINT_INK);
        text(smallFont, batch, "Net Gain:+" + map.playerIncome(player), 250, 197, 110, Align.left, INK);
        // Ползунки: ручка-колба на дорожке науки, ручка-лицо на дорожке развлечений, проценты — в
        // рамках справа, «−» и «+» — между дорожками.
        int[] rates = {rate, map.playerLuxuryRate(player)};
        for (int slider = 0; slider < 2; slider++) {
            int at = slider;
            int sign = signAt(slider, fx, fy);
            signs.ifPresent(texture -> {
                batch.draw(texture, sx(MINUS_X), sy(MINUS_Y[at] + MINUS_H), SIGN_W * scale, MINUS_H * scale,
                        1 + (sign < 0 ? 12 : 0), 2, SIGN_W, MINUS_H, false, false);
                batch.draw(texture, sx(PLUS_X), sy(PLUS_Y[at] + PLUS_H), SIGN_W * scale, PLUS_H * scale,
                        1 + (sign > 0 ? 12 : 0), 9, SIGN_W, PLUS_H, false, false);
            });
            float knob = SLIDER_X + SLIDER_W * rates[slider] / 100f;
            if (slider == SCIENCE_SLIDER) {
                icon(batch, FLASK, knob - 7, SLIDER_TRACK_Y[slider] - 17, 26);
            } else {
                icon(batch, FACE, knob - 7, SLIDER_TRACK_Y[slider] - 8, 16);
            }
            text(smallFont, batch, rates[slider] + "%", 757, SLIDER_TRACK_Y[slider] - 6, 30, Align.center, INK);
        }
        text(smallFont, batch, "Government", 560, 192, 90, Align.left, INK);
        text(smallFont, batch, "not in the game yet", 658, 192, 140, Align.left, FAINT_INK);

        text(smallFont, batch, "Cities", 116, 256, 100, Align.left, INK);
        icon(batch, FOOD, 240, 250, 22);
        icon(batch, SHIELD, 286, 250, 22);
        icon(batch, COMMERCE, 330, 250, 22);
        icon(batch, FLASK, 490, 247, 26);
        icon(batch, COMMERCE, 530, 250, 22);
        text(smallFont, batch, "Population", 640, 256, 180, Align.center, INK);
        text(smallFont, batch, "Producing", 870, 256, 100, Align.center, INK);
        int row = 0;
        int more = 0;
        int skipped = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) != player) {
                continue;
            }
            if (skipped < scroll) {
                skipped++;
                continue;
            }
            if (row >= ROWS) {
                more++;
                continue;
            }
            float y = ROW_Y + row * ROW_H + 26;
            int surplus = map.cityFoodSurplus(city);
            text(smallFont, batch, map.cityName(city), 111, y, 120, Align.left, Color.BLACK);
            // Еда: всего и излишек через точку, как в оригинале; голод — красным.
            text(smallFont, batch, map.cityFood(city) + "." + Math.max(0, surplus), 232, y, 40, Align.center,
                    surplus < 0 ? Color.RED : HOT_INK);
            text(smallFont, batch, Integer.toString(map.cityShields(city)), 278, y, 40, Align.center, BLUE_INK);
            text(smallFont, batch, Integer.toString(map.cityCommerce(city)), 322, y, 40, Align.center, Color.BLACK);
            text(smallFont, batch, Integer.toString(map.cityScience(city)), 478, y, 40, Align.center, PURPLE_INK);
            text(smallFont, batch, Integer.toString(map.cityTaxes(city)), 522, y, 40, Align.center, GOLD_INK);
            if (heads.available()) {
                int population = map.cityPopulation(city);
                float step = Math.min(30, 210f / Math.max(1, population));
                for (int citizen = 0; citizen < population; citizen++) {
                    heads.draw(batch, player, map.playerEra(player), citizen, false, sx(606 + citizen * step),
                            sy(y + 24), 40 * scale);
                }
            }
            int build = map.cityBuild(city);
            int turns = map.cityBuildTurns(city);
            if (build == MapSnapshot.NONE) {
                text(smallFont, batch, "nothing", 895, y, 80, Align.left, FAINT_INK);
            } else {
                String id = map.unitTypes().get(build).id();
                units.drawIcon(batch, font, id, sx(858), sy(y + 22), 32 * scale);
                text(smallFont, batch, Civ3UnitRenderer.displayName(id), 895, y - 8, 80, Align.left, BLUE_INK);
                text(smallFont, batch, turns < 0 ? "(never)" : "(" + turns + (turns == 1 ? " turn)" : " turns)"), 895, y + 6, 80,
                        Align.left, BLUE_INK);
            }
            row++;
        }
        if (row == 0) {
            text(font, batch, "No cities yet", 90, ROW_Y + 14, 400, Align.left, FAINT_INK);
        }
        if (more > 0 || scroll > 0) {
            // Стрелки прокрутки справа от списка, как полоса прокрутки оригинала; листает и колесо мыши.
            text(smallFont, batch, scroll > 0 ? "^" : "", 962, ROW_Y + 6, 14, Align.center, INK);
            text(smallFont, batch, more > 0 ? "v" : "", 962, ROW_Y + ROWS * ROW_H - 18, 14, Align.center, INK);
            text(smallFont, batch, (scroll + 1) + "-" + (scroll + row) + " of " + (scroll + row + more), 760, 704, 200,
                    Align.right, FAINT_INK);
        }
    }

    private void drawTrade(SpriteBatch batch, MapSnapshot map, int player) {
        text(font, batch, "Resources inside our borders", 96, 100, 600, Align.left, INK);
        int[] counts = new int[map.resourceTypes().size()];
        for (int tile = 0; tile < map.grid().tileCount(); tile++) {
            if (map.tileOwner(tile) == player && map.resourceIndex(tile) != MapSnapshot.NO_TYPE) {
                counts[map.resourceIndex(tile)]++;
            }
        }
        float[] columnY = {140, 140, 140};
        String[] titles = {"STRATEGIC", "LUXURIES", "BONUS"};
        for (int column = 0; column < 3; column++) {
            text(smallFont, batch, titles[column], 96 + column * 290, columnY[column], 260, Align.left, INK);
            columnY[column] += 24;
        }
        for (int type = 0; type < counts.length; type++) {
            if (counts[type] == 0) {
                continue;
            }
            ResourceDef def = map.resourceTypes().get(type);
            int column = def.kind() == ResourceDef.Kind.STRATEGIC ? 0 : def.kind() == ResourceDef.Kind.LUXURY ? 1 : 2;
            text(smallFont, batch, def.name() + "  x" + counts[type], 96 + column * 290, columnY[column], 260, Align.left,
                    INK);
            columnY[column] += 20;
        }
        text(smallFont, batch, "Trade between civilizations is not in the game yet.", 96, 680, 800, Align.left, FAINT_INK);
    }

    private void drawMilitary(SpriteBatch batch, MapSnapshot map, int player, Civ3UnitRenderer units) {
        int types = map.unitTypes().size();
        int[] counts = new int[types];
        int[] others = new int[map.playerCount()];
        int total = 0;
        for (int unit = 0; unit < map.unitSlots(); unit++) {
            if (!map.unitExists(unit)) {
                continue;
            }
            if (map.unitOwner(unit) == player) {
                counts[map.unitTypes().indexOf(map.unitDef(unit))]++;
                total++;
            } else {
                others[map.unitOwner(unit)]++;
            }
        }
        text(font, batch, "Our forces: " + total + (total == 1 ? " unit" : " units"), 96, 100, 290, Align.left, INK);
        // Левый лист — наши юниты по типам, правый — сколько юнитов у остальных.
        text(smallFont, batch, "OUR UNITS", 112, 262, 400, Align.left, INK);
        text(smallFont, batch, "OTHER CIVILIZATIONS", 572, 262, 380, Align.left, INK);
        int shown = 0;
        for (int type = 0; type < types && shown < 8; type++) {
            if (counts[type] == 0) {
                continue;
            }
            var def = map.unitTypes().get(type);
            float y = 296 + shown * 45;
            units.drawIcon(batch, font, def.id(), sx(112), sy(y + 34), 32 * scale);
            text(font, batch, Civ3UnitRenderer.displayName(def.id()) + "  x" + counts[type], 154, y + 8, 300, Align.left,
                    INK);
            text(smallFont, batch, def.attack() + "." + def.defense() + "." + def.moves(), 430, y + 10, 80, Align.left,
                    FAINT_INK);
            shown++;
        }
        int row = 0;
        for (int other = 0; other < others.length && row < 8; other++) {
            if (other == player) {
                continue;
            }
            text(font, batch, map.playerName(other), 572, 304 + row * 45, 250, Align.left, INK);
            text(smallFont, batch, others[other] + (others[other] == 1 ? " unit" : " units"), 830, 306 + row * 45, 120,
                    Align.left, INK);
            row++;
        }
    }

    private void drawForeign(SpriteBatch batch, MapSnapshot map, int player) {
        text(font, batch, "Known civilizations", 96, 100, 600, Align.left, INK);
        for (int other = 0; other < map.playerCount(); other++) {
            int cities = 0;
            int units = 0;
            for (int city = 0; city < map.cityCount(); city++) {
                cities += map.cityOwner(city) == other ? 1 : 0;
            }
            for (int unit = 0; unit < map.unitSlots(); unit++) {
                units += map.unitExists(unit) && map.unitOwner(unit) == other ? 1 : 0;
            }
            float y = 140 + other * 30;
            String leader = map.playerLeader(other);
            text(font, batch, map.playerName(other) + (leader.isEmpty() ? "" : "  (" + leader + ")"), 124, y, 330, Align.left,
                    other == player ? HOT_INK : INK);
            text(smallFont, batch, cities + (cities == 1 ? " city" : " cities") + ",  " + units
                            + (units == 1 ? " unit" : " units"), 470, y + 2, 220, Align.left, INK);
            text(smallFont, batch, other == player ? "this is us" : "at war", 700, y + 2, 200, Align.left,
                    other == player ? FAINT_INK : HOT_INK);
        }
        text(smallFont, batch, "Diplomacy is not in the game yet: every other civilization is an enemy.", 96, 680, 800,
                Align.left, FAINT_INK);
    }

    private void drawCulture(SpriteBatch batch, MapSnapshot map, int player) {
        text(font, batch, "Our cities", 96, 100, 600, Align.left, INK);
        int row = 0;
        for (int city = 0; city < map.cityCount() && row < 24; city++) {
            if (map.cityOwner(city) != player) {
                continue;
            }
            text(smallFont, batch, map.cityName(city) + "   size " + map.cityPopulation(city), 96 + row / 12 * 300,
                    140 + row % 12 * 22, 280, Align.left, INK);
            row++;
        }
        text(smallFont, batch, "Culture is not in the game yet: cities have no buildings and borders do not grow.", 96,
                680, 800, Align.left, FAINT_INK);
    }

    private void drawScience(SpriteBatch batch, MapSnapshot map, int player, float fx, float fy) {
        int research = map.playerResearch(player);
        text(smallFont, batch, ERAS[era] + "   -   " + (research == MapSnapshot.NONE ? "researching nothing"
                : "researching " + map.techs().get(research).name() + ": " + map.playerBeakers(player) + "/"
                + map.techCost(research) + " beakers, " + map.playerResearchTurns(player) + " turns")
                + "   -   " + map.playerScience(player) + " beakers per turn", 40, 42, 800, Align.center, INK);
        int hovered = techAt(map, fx, fy);
        for (int tech = 0; tech < map.techs().size(); tech++) {
            TechDef def = map.techs().get(tech);
            int[] at = techPositions.get(def.id());
            if (def.era() != era || at == null) {
                continue;
            }
            // Столбцы листа: известна, изучается, можно изучать, пока закрыта.
            boolean possible = map.playerCanResearch(player, tech);
            int state = map.playerKnows(player, tech) ? 0 : tech == research ? 1 : possible ? 2 : 3;
            boxes.ifPresent(texture -> batch.draw(texture, sx(at[0]), sy(at[1] + BOX_H), BOX_W * scale, BOX_H * scale,
                    state * BOX_STEP, BOX_ROW_Y[era], BOX_W, BOX_H, false, false));
            text(smallFont, batch, def.name() + (def.optional() ? " *" : ""), at[0] + 8, at[1] + 6, BOX_W - 14, Align.left,
                    tech == hovered && possible ? HOT_INK : INK);
            String note = state == 0 ? "known" : possible ? map.techTurns(player, tech) + " turns" : "";
            text(smallFont, batch, note, at[0] + 56, at[1] + 40, BOX_W - 62, Align.left, FAINT_INK);
        }
        for (int side = 0; side < 2; side++) {
            int x = side == 0 ? NAV_PREVIOUS_X : NAV_NEXT_X;
            boolean enabled = side == 0 ? era > 0 : era < ERAS.length - 1;
            int state = enabled && inside(fx, fy, x, NAV_Y, NAV_W, NAV_H) ? 1 : 0;
            nav.ifPresent(texture -> batch.draw(texture, sx(x), sy(NAV_Y + NAV_H), NAV_W * scale, NAV_H * scale,
                    0, state * 34, NAV_W, NAV_H, false, false));
            text(smallFont, batch, !enabled ? "" : side == 0 ? "<  " + ERAS[era - 1] : ERAS[era + 1] + "  >", x,
                    NAV_Y + 9, NAV_W, Align.center, INK);
        }
        text(smallFont, batch, "* not required to enter the next era", 80, 730, 200, Align.left, FAINT_INK);
    }

    private void icon(SpriteBatch batch, int[] source, float x, float yFromTop, float height) {
        float width = height * source[2] / source[3];
        icons.ifPresent(texture -> batch.draw(texture, sx(x), sy(yFromTop + height), width * scale, height * scale,
                source[0], source[1], source[2], source[3], false, false));
    }

    private void text(BitmapFont with, SpriteBatch batch, String value, float x, float yFromTop, float width, int align,
                      Color color) {
        with.setColor(color);
        with.draw(batch, value, sx(x), sy(yFromTop), width * scale, align, false);
        with.setColor(Color.WHITE);
    }

    @Override
    public void dispose() {
        for (Optional<Texture> texture : backgrounds) {
            texture.ifPresent(Texture::dispose);
        }
        for (Optional<Texture> texture : scienceBackgrounds) {
            texture.ifPresent(Texture::dispose);
        }
        boxes.ifPresent(Texture::dispose);
        exit.ifPresent(Texture::dispose);
        nav.ifPresent(Texture::dispose);
        icons.ifPresent(Texture::dispose);
        tabs.ifPresent(Texture::dispose);
        signs.ifPresent(Texture::dispose);
        speech.ifPresent(Texture::dispose);
        for (Optional<Texture> texture : portraits) {
            texture.ifPresent(Texture::dispose);
        }
    }
}
