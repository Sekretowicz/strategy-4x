package dev.game4x.civ3render;

import dev.game4x.rendercommon.UnitNames;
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
import dev.game4x.assets.civ3.Civ3PediaIcons;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Экраны советников Civ3 на родных фонах {@code Art/Advisors} (1024×768): внутренний, торговый,
 * военный, внешний, культурный и научный. Показывают то, что в игре уже есть; чего нет
 * (дипломатия, культура, расходы казны), о том сказано на самом экране.
 *
 * <p>Научный экран — дерево технологий эпохи: фон со стрелками и рамки технологий
 * ({@code techboxes.pcx}) на местах, записанных в правилах игры. Щелчок по доступной технологии
 * выбирает её для изучения, по закрытой — ставит в очередь её и всё, что для неё нужно. Внутренний экран — казна, ползунок науки и список городов; щелчок по
 * городу открывает его.
 *
 * <p>Как и экран города, рисуется по центру окна в своём размере; координаты ниже — в пикселях
 * фона от его левого верхнего угла.
 */
public final class AdvisorScreen implements Disposable {

    public static final int NONE = -1;
    public static final int DOMESTIC = 0;
    public static final int TRADE = 1;
    public static final int MILITARY = 2;
    public static final int FOREIGN = 3;
    public static final int CULTURE = 4;
    public static final int SCIENCE = 5;
    private static final String[] TITLES = {"DOMESTIC ADVISOR", "TRADE ADVISOR", "MILITARY ADVISOR",
            "FOREIGN ADVISOR", "CULTURAL ADVISOR", "SCIENCE ADVISOR"};
    /** Листы портретов советников: столбцы — настроение, строки — эпоха. */
    private static final String[] PORTRAITS = {"DOMESTIC", "TRADE", "MILITARY", "FOREIGN", "CULTURE", "SCIENCE"};
    private static final int HAPPY = 0;
    private static final int SAD = 2;
    private static final int SURPRISED = 3;
    private static final String[] ERAS = {"Ancient Times", "Middle Ages", "Industrial Ages", "Modern Times"};

    /** Что значит щелчок: ничего, закрыть, открыть город, изучать технологию, перейти к юниту на карте. */
    /** Промежуток между кучками голов разного настроения в списке городов. */
    private static final int HEAD_GAP = 8;
    public static final int ACT_NONE = 0;
    public static final int ACT_CLOSE = 1;
    public static final int ACT_CITY = 2;
    public static final int ACT_RESEARCH = 3;
    public static final int ACT_UNIT = 4;
    /** Щелчок по строке «Government»: игрок хочет революции (или выбирает форму правления после неё). */
    public static final int ACT_GOVERNMENT = 5;
    /** Щелчок по правителю у внешнего советника: начать с ним переговоры. */
    public static final int ACT_TALK = 6;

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
    public static final int SCIENCE_SLIDER = 0;
    public static final int LUXURY_SLIDER = 1;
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
    /**
     * Рамки технологий в листе {@code techboxes.pcx}: по эпохе четыре размера — малая, средняя,
     * высокая, широкая, у каждого {@code {x, y, ширина, высота}} столбца «известна»; столбцы
     * остальных состояний идут с шагом {@link #BOX_STEP}.
     */
    private static final int[][][] BOXES = {
            {{3, 9, 98, 64}, {1, 88, 159, 70}, {1, 170, 161, 101}, {1, 278, 188, 70}},
            {{3, 365, 98, 64}, {1, 445, 159, 70}, {1, 529, 160, 100}, {1, 636, 188, 70}},
            {{3, 719, 104, 67}, {3, 798, 158, 75}, {2, 883, 159, 101}, {1, 989, 188, 72}},
            {{1, 1075, 106, 69}, {1, 1156, 163, 75}, {1, 1238, 163, 103}, {1, 1346, 188, 72}}};
    private static final int BOX_SMALL = 0;
    private static final int BOX_MEDIUM = 1;
    private static final int BOX_TALL = 2;
    private static final int BOX_WIDE = 3;
    private static final int BOX_STEP = 189;
    /** Сколько значков открываемого входит в рамку каждого размера; у высокой они в два ряда. */
    private static final int[] BOX_UNLOCKS = {1, 3, 6, 4};
    private static final int TALL_ROW = 3;
    /** Значки в рамке от её левого верхнего угла: технология, затем открываемое с шагом. */
    private static final int TECH_ICON_X = 9;
    private static final int TECH_ICON_Y = 27;
    private static final int TECH_ICON_SIZE = 32;
    private static final int UNLOCK_X = 47;
    private static final int UNLOCK_STEP = 33;
    /** Название технологии в шапке рамки. */
    private static final int TECH_NAME_X = 13;
    private static final int TECH_NAME_Y = 8;
    /** Знак «для смены эпохи не нужна» в листе {@code non_required.pcx}; висит на правом верхнем углу рамки. */
    private static final int[] OPTIONAL_SIGN = {5, 1, 21, 21};
    /** Кнопки смены эпохи внизу научного экрана, стрелки снаружи от них и название эпохи между ними. */
    private static final int NAV_W = 128;
    private static final int NAV_H = 33;
    private static final int NAV_Y = 728;
    private static final int NAV_PREVIOUS_X = 229;
    private static final int NAV_NEXT_X = 671;
    private static final int NAV_ARROW_W = 44;
    private static final int NAV_ARROW_H = 9;
    private static final int NAV_ARROW_SHEET_Y = 103;
    private static final Color TECH_INK = new Color(0.06f, 0.12f, 0.40f, 1);
    /** Название в зелёной рамке — изучаемая и стоящие в очереди: голубое, как в оригинале. */
    private static final Color QUEUE_INK = new Color(0.00f, 0.66f, 0.84f, 1);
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
    /** Значки шапки списка городов: потери щитов, коррупция, съеденная еда, содержание, сундук казны. */
    private static final int[] WASTE = {163, 9, 16, 18};
    private static final int[] CORRUPTION = {97, 4, 25, 24};
    private static final int[] EATEN = {221, 10, 22, 16};
    private static final int[] UPKEEP = {536, 10, 15, 15};
    private static final int[] CHEST = {746, 3, 29, 27};
    /**
     * Середины столбцов чисел в списке городов, слева направо как в оригинале: еда
     * (съедено.излишек), щиты (потери.произведено), торговля (коррупция.остаток), содержание
     * построек, жители (счастливые.довольные), наука, казна.
     */
    private static final int[] CITY_COLUMN_X = {252, 300, 347, 405, 455, 498, 541};
    private static final Color RED_INK = new Color(0.85f, 0.10f, 0.10f, 1);
    /** Значки ресурсов в листе {@code resources.pcx}: ячейка и сколько их в строке. */
    private static final int RESOURCE_ICON = 50;
    private static final int RESOURCE_COLUMNS = 6;
    /** Торговый советник: строки «Local», «Import», «Export» и шаг значков в строке. */
    private static final int[] TRADE_ROW_Y = {141, 201, 260};
    private static final int TRADE_ICON_X = 137;
    private static final int TRADE_ICON_STEP = 36;
    private static final int TRADE_ICON_SPAN = 600;
    /** Списки под строками ресурсов лежат на линейках фона: первая строка и шаг; сколько строк входит. */
    private static final int TRADE_LIST_Y = 384;
    private static final int TRADE_LIST_STEP = 44;
    private static final int TRADE_LIST_ROWS = 8;
    private static final int UNCONNECTED_X = 285;
    private static final int PARTNER_X = 589;
    /**
     * Военный советник по снимку оригинала: слева своя армия, справа — выбранной чужой цивилизации.
     * Строки лежат на линейках фона; правая страница сдвинута на {@link #ARMY_SHIFT}.
     */
    private static final int ARMY_SHIFT = 445;
    private static final int ARMY_ROW_Y = 381;
    private static final int ARMY_ROW_H = 45;
    private static final int ARMY_ROWS = 6;
    private static final int ARMY_NAME_X = 113;
    private static final int ARMY_ICON_X = 185;
    private static final int ARMY_ICON = 32;
    /** До какого X тянутся значки гарнизона; правее — то, что город строит. */
    private static final int ARMY_ICON_END = 490;
    private static final int ARMY_BUILD_X = 497;
    /** Сколько значков помещается в строке типа юнита; остальные достаются полосой прокрутки под ней. */
    private static final int ARMY_SLOTS = 10;
    /** Полоса прокрутки строки: левый край, ширина, отступ вниз от середины строки, высота, ширина стрелки. */
    private static final int BAR_X = 188;
    private static final int BAR_W = 300;
    private static final int BAR_DY = 18;
    private static final int BAR_H = 9;
    private static final int BAR_END = 12;
    private static final Color BAR_TRACK = new Color(0.62f, 0.64f, 0.52f, 1);
    private static final Color BAR_THUMB = new Color(0.16f, 0.36f, 0.24f, 1);
    private static final Color CROSSHAIR = new Color(0.25f, 0.90f, 0.85f, 1);
    /** Переключатель «View by City | Unit»: слова и строка, по которой их щёлкают. */
    private static final int VIEW_Y = 321;
    private static final int VIEW_CITY_X = 157;
    private static final int VIEW_UNIT_X = 194;
    /** Заголовки страниц: левый край, ширина; по правому щёлкают, чтобы выбрать, с кем сравнивать. */
    private static final int ARMY_HEADER_X = 101;
    private static final int ARMY_HEADER_W = 419;
    private static final int RIVAL_HEADER_X = 560;
    private static final int RIVAL_HEADER_W = 396;
    private static final int ARMY_HEADER_Y = 249;
    private static final int ARMY_HEADER_H = 40;
    /** Выпадающий список цивилизаций под правым заголовком. */
    private static final int MENU_X = 608;
    private static final int MENU_Y = 261;
    private static final int MENU_W = 168;
    private static final int MENU_ROW = 17;
    private static final int MENU_ROWS = 28;
    /** Окно мини-карты военного советника. */
    private static final int ARMY_MAP_X = 79;
    private static final int ARMY_MAP_Y = 91;
    private static final int ARMY_MAP_W = 297;
    private static final int ARMY_MAP_H = 142;
    private static final Color LINK_INK = new Color(0.10f, 0.45f, 0.75f, 1);
    private static final Color MENU_HOVER = new Color(0.93f, 0.62f, 0.20f, 1);
    private static final Color ROW_HOVER = new Color(0.80f, 0.66f, 0.38f, 0.45f);
    /** Культурный советник: линейка первой строки списка городов на фоне, шаг строк и сколько их видно. */
    private static final int CULTURE_ROW_Y = 335;
    private static final int CULTURE_ROW_H = 45;
    private static final int CULTURE_ROWS = 8;
    private static final int CULTURE_NAME_X = 124;
    /** Сколько построек помещается на странице города у культурного советника. */
    private static final int CULTURE_PAGE_ROWS = 20;
    /** Середины столбцов: культура, влияние, прирост, «=», постройки, «+», чудеса. */
    private static final int[] CULTURE_COLUMN_X = {257, 332, 406, 451, 496, 546, 595};
    /** Рамка мини-карты на фоне культурного советника. */
    private static final int CULTURE_MAP_X = 81;
    private static final int CULTURE_MAP_Y = 91;
    /** Страница выбранного города справа. */
    private static final int CULTURE_PAGE_X = 724;
    private static final int CULTURE_PAGE_W = 262;
    /** Пустая шкала до расширения границ в листе {@code cultureometer.pcx}. */
    private static final int[] METER = {1, 1, 73, 13};
    private static final Color METER_FILL = new Color(222 / 255f, 198 / 255f, 82 / 255f, 1);
    /** Стрелка от выбранного города к его странице в листе {@code arrowdot.pcx}. */
    private static final int[] ARROW = {1, 1, 50, 13};
    private static final Color ORANGE_INK = new Color(0.90f, 0.40f, 0.10f, 1);

    private final Optional<Texture>[] backgrounds;
    private final Optional<Texture>[] scienceBackgrounds;
    private final Optional<Texture> boxes;
    private final Optional<Texture> exit;
    private final Optional<Texture> nav;
    private final Optional<Texture> optionalSign;
    private final Optional<Texture> icons;
    private final Optional<Texture> tabs;
    private final Optional<Texture> signs;
    private final Optional<Texture> speech;
    private final Optional<Texture> resources;
    private final Optional<Texture> meter;
    private final Optional<Texture> arrow;
    private final CitizenHeads heads;
    /** Страница внешнего советника: круг правителей и линии соглашений. */
    private final ForeignAdvisor foreign;
    private final Optional<Texture>[] portraits;
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private Map<String, int[]> techPositions = Map.of();
    private final Optional<Civ3Install> civ3;
    private final Civ3PediaIcons pediaIcons;
    private Map<String, String> techPediaKeys = Map.of();
    private Map<String, List<String>> techBuildings = Map.of();
    private Map<String, String> unitPediaKeys = Map.of();
    /**
     * Мелкие картинки цивилопедии по ключу её записи ({@code PRTO_Warrior}, {@code BLDG_Granary}):
     * у юнита одна, у постройки по одной на эпоху или культурную группу. Грузятся при первом показе;
     * пустой массив — записи нет, пустая ячейка — нет файла.
     */
    private final Map<String, Optional<Texture>[]> pediaSmall = new HashMap<>();
    /**
     * Рабочее место: что открывает технология, не больше, чем входит в самую вместительную рамку.
     * Неотрицательное число — номер типа юнита; отрицательное — постройка: {@code -1 - номер} в списке
     * построек технологии.
     */
    private final int[] unlocks = new int[6];
    /** Технология под курсором на научном экране или {@link MapSnapshot#NONE}. */
    private int hoverTech = MapSnapshot.NONE;
    /** Значки технологий по id; грузятся, когда рамку впервые рисуют. Пусто — значка нет. */
    private final Map<String, Optional<Texture>> techIcons = new HashMap<>();
    private Map<String, Integer> resourceIcons = Map.of();
    /**
     * Торговый советник: что другой игрок может сейчас продать нашему (номера ресурсов) или {@code null},
     * если торгового пути между столицами нет. Спрашивается один раз, когда советника открывают.
     */
    private java.util.function.IntFunction<int[]> tradeDesk = other -> null;
    private int[][] tradeGoods = new int[0][];
    /** Рабочее место: клетки своих источников ресурсов для строки «Local». */
    private final int[] localTiles = new int[256];
    /**
     * Места с подписью под курсором, собранные за кадр: по четыре числа (левый край, верх, ширина, высота в
     * точках фона) и текст. Подпись рисуется последней, поверх всего.
     */
    private final float[] tipBox = new float[4 * 96];
    private final String[] tipText = new String[96];
    private int tips;
    /** Стоял ли курсор в прошлом кадре над местом с подписью: там указатель — стрелка с книгой. */
    private boolean pediaHover;
    /** Над каким местом сейчас стоит подпись (номер за кадр, -1 — ни над каким) и где курсор вошёл в него. */
    private int tipShown = -1;
    private float tipAtX;
    private float tipAtY;
    private final com.badlogic.gdx.graphics.g2d.GlyphLayout tipLayout = new com.badlogic.gdx.graphics.g2d.GlyphLayout();

    private int kind = NONE;
    /** На сколько строк прокручен список городов внутреннего или культурного советника. */
    private int scroll;
    /** Культурный советник: город, чья страница открыта справа, или {@link MapSnapshot#NONE}. */
    private int cultureCity = MapSnapshot.NONE;
    /** Эпоха, дерево которой показывает научный экран. */
    private int era;
    /** Военный советник: с кем сравниваем (номер игрока или {@link MapSnapshot#NONE}) и открыт ли их список. */
    private int rival = MapSnapshot.NONE;
    private boolean rivalMenu;
    /** Военный советник, по страницам (своя, чужая): разбивка по типам юнитов вместо городов и прокрутка строк. */
    private final boolean[] armyByUnit = new boolean[2];
    private final int[] armyScroll = new int[2];
    /** По страницам: на сколько юнитов прокручена вбок строка каждого типа. */
    private final int[][] armyOffset = new int[2][0];
    /** Рабочее место под видимые строки страницы и сколько строк осталось ниже них. */
    private final int[] armyLine = new int[ARMY_ROWS];
    private int armyMore;
    /** Юнит военного советника под курсором или {@link MapSnapshot#NONE}. */
    private int hoverUnit = MapSnapshot.NONE;
    private Color[] colors;
    private int actionValue;
    private float originX;
    private float originY;
    private float scale = 1;

    @SuppressWarnings("unchecked")
    public AdvisorScreen(Optional<Civ3Install> civ3, BitmapFont font, BitmapFont smallFont, CitizenHeads heads,
                  LeaderArt leaders) {
        this.font = font;
        this.smallFont = smallFont;
        foreign = new ForeignAdvisor(civ3, leaders, font, smallFont);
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
        optionalSign = load(civ3, "Art/Advisors/non_required.pcx");
        icons = load(civ3, "Art/city screen/CityIcons.pcx");
        tabs = load(civ3, "Art/SmallHeads/advisor_tab.pcx");
        signs = load(civ3, "Art/Advisors/domestic_plusminus.pcx");
        speech = load(civ3, "Art/Advisors/dialogbox.pcx");
        resources = load(civ3, "Art/resources.pcx");
        meter = load(civ3, "Art/Advisors/cultureometer.pcx");
        arrow = load(civ3, "Art/Advisors/arrowdot.pcx");
        this.heads = heads;
        this.civ3 = civ3;
        pediaIcons = Civ3PediaIcons.read(civ3.map(Civ3Install::searchRoots).orElse(List.of()));
        portraits = new Optional[PORTRAITS.length];
        for (int i = 0; i < PORTRAITS.length; i++) {
            portraits[i] = load(civ3, "Art/SmallHeads/popup" + PORTRAITS[i] + ".pcx");
        }
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли фоны советников; без них экраны не открываются. */
    public boolean available() {
        return backgrounds[DOMESTIC].isPresent();
    }

    /** @param positions левый верхний угол рамки технологии на научном экране по её id */
    public void setTechPositions(Map<String, int[]> positions) {
        techPositions = positions;
    }

    /**
     * @param pediaKeys ключ записи цивилопедии по id технологии; значок ищется по нему в {@code PediaIcons.txt}
     * @param unitKeys  ключ записи цивилопедии по id типа юнита
     * @param buildings ключи цивилопедии построек, которые открывает технология, по её id
     */
    public void setTechIcons(Map<String, String> pediaKeys, Map<String, String> unitKeys,
                      Map<String, List<String>> buildings) {
        techPediaKeys = pediaKeys;
        unitPediaKeys = unitKeys;
        techBuildings = buildings;
        disposePediaSmall();
        techIcons.values().forEach(texture -> texture.ifPresent(Texture::dispose));
        techIcons.clear();
    }

    private Optional<Texture> techIcon(String tech) {
        return techIcons.computeIfAbsent(tech, id -> Optional.ofNullable(techPediaKeys.get(id))
                .flatMap(pediaIcons::first).flatMap(path -> load(civ3, path)));
    }

    private void disposePediaSmall() {
        for (Optional<Texture>[] icons : pediaSmall.values()) {
            for (Optional<Texture> icon : icons) {
                icon.ifPresent(Texture::dispose);
            }
        }
        pediaSmall.clear();
    }

    /**
     * Мелкие картинки записи цивилопедии. Запись юнита в {@code PediaIcons.txt} — крупная и мелкая;
     * запись постройки — слово SINGLE, ERA или CULTURE, номер в листе значков, затем крупные
     * картинки (одна, четыре по эпохам или пять по культурным группам) и столько же мелких.
     */
    @SuppressWarnings("unchecked")
    private Optional<Texture>[] pediaSmall(String pediaKey) {
        Optional<Texture>[] icons = pediaSmall.get(pediaKey);
        if (icons == null) {
            List<String> lines = pediaIcons.lines("ICON_" + pediaKey);
            // Пути картинок отличает расширение: у построек перед ними два служебных слова.
            int first = 0;
            while (first < lines.size() && !lines.get(first).toLowerCase(Locale.ROOT).endsWith(".pcx")) {
                first++;
            }
            int variants = (lines.size() - first) / 2;
            icons = new Optional[variants];
            for (int i = 0; i < variants; i++) {
                icons[i] = load(civ3, lines.get(first + variants + i));
            }
            pediaSmall.put(pediaKey, icons);
        }
        return icons;
    }

    /**
     * Заполняет {@link #unlocks} тем, что технология откроет игроку: юниты, положенные его
     * цивилизации, затем постройки и чудеса. Лишнее, что не входит в рамку, отбрасывается.
     *
     * @return сколько значков получилось
     */
    private int unlocks(MapSnapshot map, int player, TechDef def) {
        int count = 0;
        for (int type = 0; type < map.unitTypes().size() && count < unlocks.length; type++) {
            if (def.id().equals(map.unitTypes().get(type).requiresTech()) && map.playerUnitAvailable(player, type)) {
                unlocks[count++] = type;
            }
        }
        List<String> built = techBuildings.getOrDefault(def.id(), List.of());
        for (int i = 0; i < built.size() && count < unlocks.length; i++) {
            if (pediaSmall(built.get(i)).length > 0) {
                unlocks[count++] = -1 - i;
            }
        }
        return count;
    }

    /** Размер рамки под число значков открываемого: самая тесная, в которую они входят. */
    private static int boxSize(int count) {
        return count <= BOX_UNLOCKS[BOX_SMALL] ? BOX_SMALL : count <= BOX_UNLOCKS[BOX_MEDIUM] ? BOX_MEDIUM
                : count <= BOX_UNLOCKS[BOX_WIDE] ? BOX_WIDE : BOX_TALL;
    }

    /** @param icons номер значка в листе {@code resources.pcx} по id ресурса */
    /** @param desk что игрок с этим номером может продать активному: номера ресурсов; {@code null} — пути нет */
    public void setTradeDesk(java.util.function.IntFunction<int[]> desk) {
        tradeDesk = desk;
    }

    /** Над значком ли ресурса курсор: клиент ставит указатель цивилопедии. */
    public boolean pediaHover() {
        return kind != NONE && pediaHover;
    }

    private void tip(float x, float yFromTop, float width, float height, String text) {
        if (tips < tipText.length) {
            tipBox[tips * 4] = x;
            tipBox[tips * 4 + 1] = yFromTop;
            tipBox[tips * 4 + 2] = width;
            tipBox[tips * 4 + 3] = height;
            tipText[tips++] = text;
        }
    }

    /**
     * Подпись места под курсором — белая табличка в тонкой рамке, как в оригинале: встаёт чуть выше и левее
     * точки, где курсор вошёл в это место, и стоит там, пока он его не покинет.
     */
    private void drawTip(ShapeRenderer shapes, SpriteBatch batch, float fx, float fy) {
        int found = -1;
        for (int i = 0; i < tips; i++) {
            if (inside(fx, fy, tipBox[i * 4], tipBox[i * 4 + 1], tipBox[i * 4 + 2], tipBox[i * 4 + 3])) {
                found = i;
            }
        }
        if (found != tipShown) {
            tipShown = found;
            tipAtX = fx;
            tipAtY = fy;
        }
        pediaHover = found >= 0;
        if (found < 0) {
            return;
        }
        String text = tipText[found];
        tipLayout.setText(smallFont, text);
        float width = tipLayout.width / scale + 8;
        float left = Math.max(70, Math.min(WIDTH - 70 - width, tipAtX - 45));
        float top = tipAtY - 22;
        Gdx.gl.glDisable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(sx(left - 1), sy(top + 16), (width + 2) * scale, 17 * scale);
        shapes.setColor(Color.WHITE);
        shapes.rect(sx(left), sy(top + 15), width * scale, 15 * scale);
        shapes.end();
        batch.begin();
        text(smallFont, batch, text, left + 4, top + 2, width, Align.left, Color.BLACK);
        batch.end();
    }

    public void setResourceIcons(Map<String, Integer> icons) {
        resourceIcons = icons;
    }

    /** Открывает советника; научный встаёт на эпоху технологии, которую игрок изучает или может изучать. */
    public void open(int advisor, MapSnapshot map, int player) {
        kind = advisor;
        tipShown = -1;
        foreign.open(player);
        tradeGoods = new int[advisor == TRADE ? map.playerCount() : 0][];
        for (int other = 0; other < tradeGoods.length; other++) {
            tradeGoods[other] = other == player || !map.hasContact(player, other) ? null : tradeDesk.apply(other);
        }
        scroll = 0;
        cultureCity = cityInRow(map, player, 0);
        rivalMenu = false;
        armyScroll[0] = armyScroll[1] = 0;
        if (rival == player || rival >= map.playerCount()) {
            rival = MapSnapshot.NONE;
        }
        if (rival == MapSnapshot.NONE) {
            rival = otherPlayer(map, player, 0);
        }
        if (advisor == SCIENCE && player < map.playerCount()) {
            int tech = map.playerResearch(player);
            for (int other = 0; tech == MapSnapshot.NONE && other < map.techs().size(); other++) {
                tech = map.playerCanResearch(player, other) ? other : tech;
            }
            era = tech == MapSnapshot.NONE ? 0 : Math.min(ERAS.length - 1, Math.max(0, map.techs().get(tech).era()));
        }
    }

    public void close() {
        kind = NONE;
    }

    /** Какой советник открыт или {@link #NONE}. */
    public int kind() {
        return kind;
    }

    /** Страница внешнего советника: проверке по кадру — выделить игрока и переключить вид соглашений. */
    public ForeignAdvisor foreign() {
        return foreign;
    }

    /** Военный советник: показывать обе армии по типам юнитов ({@code true}) или по городам. */
    public void setArmyView(boolean byUnit) {
        armyByUnit[0] = armyByUnit[1] = byUnit;
        armyScroll[0] = armyScroll[1] = 0;
    }

    /** Военный советник: с каким игроком сравнивать армию. */
    public void setRival(int player) {
        rival = player;
        armyScroll[1] = 0;
        armyOffset[1] = new int[0];
    }

    /** Военный советник: раскрывает список цивилизаций, с которыми можно сравнить армию. */
    public void openRivalMenu() {
        rivalMenu = true;
    }

    /** Листает эпохи на научном экране. */
    public void shiftEra(int step) {
        era = Math.max(0, Math.min(ERAS.length - 1, era + step));
    }

    /** К чему относится последнее действие: номер города, технологии или юнита. */
    public int actionValue() {
        return actionValue;
    }

    public void layout(int screenWidth, int screenHeight) {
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

    /** Чужой игрок по порядку, не считая {@code player}: номер игрока или {@link MapSnapshot#NONE}. */
    private static int otherPlayer(MapSnapshot map, int player, int row) {
        for (int other = 0; other < map.playerCount(); other++) {
            if (other != player && row-- == 0) {
                return other;
            }
        }
        return MapSnapshot.NONE;
    }

    /** Сколько у игрока юнитов каждого типа. */
    private static int[] unitCounts(MapSnapshot map, int owner) {
        int[] counts = new int[map.unitTypes().size()];
        for (int unit = 0; unit < map.unitSlots(); unit++) {
            if (map.unitExists(unit) && map.unitOwner(unit) == owner) {
                counts[map.unitTypeIndex(unit)]++;
            }
        }
        return counts;
    }

    /** Сколько строк в списке армии игрока: городов или типов юнитов, которые у него есть. */
    private static int armyRows(MapSnapshot map, int owner, boolean byUnit) {
        int rows = 0;
        if (byUnit) {
            for (int count : unitCounts(map, owner)) {
                rows += count > 0 ? 1 : 0;
            }
        } else {
            for (int city = 0; city < map.cityCount(); city++) {
                rows += map.cityOwner(city) == owner ? 1 : 0;
            }
        }
        return rows;
    }

    /** Грубая сила армии для реплики советника: сумма атаки и защиты всех юнитов. */
    private static int armyStrength(MapSnapshot map, int owner) {
        int strength = 0;
        for (int unit = 0; unit < map.unitSlots(); unit++) {
            if (map.unitExists(unit) && map.unitOwner(unit) == owner) {
                strength += map.unitDef(unit).attack() + map.unitDef(unit).defense();
            }
        }
        return strength;
    }

    /** Технология, чья рамка под точкой фона, или {@link MapSnapshot#NONE}. */
    private int techAt(MapSnapshot map, int player, float x, float y) {
        for (int tech = 0; tech < map.techs().size(); tech++) {
            TechDef def = map.techs().get(tech);
            int[] at = techPositions.get(def.id());
            if (def.era() != era || at == null) {
                continue;
            }
            int[] box = BOXES[era][boxSize(unlocks(map, player, def))];
            if (inside(x, y, at[0], at[1], box[2], box[3])) {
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
     * под курсор, по «−» и «+» — сдвигает на шаг. Доли идут шагами по {@link ResearchRules#RATE_STEP}
     * процентов (в оригинале — десятками); лишнее сверх ста уступает другой ползунок — это решает ядро.
     *
     * @param slider    {@link #SCIENCE_SLIDER} или {@link #LUXURY_SLIDER}
     * @param current   нынешнее значение
     * @param trackOnly смотреть только дорожку: так ручку тянут зажатой мышью
     * @return значение 0..100 или -1, если точка не на ползунке
     */
    public int sliderValue(int slider, int x, int yDown, int screenHeight, int current, boolean trackOnly) {
        if (kind != DOMESTIC) {
            return -1;
        }
        float fx = frameX(x);
        float fy = frameY(yDown, screenHeight);
        if (inside(fx, fy, SLIDER_X - 10, SLIDER_TRACK_Y[slider] - 8, SLIDER_W + 20, 16)) {
            int steps = 100 / ResearchRules.RATE_STEP;
            return Math.max(0, Math.min(steps, Math.round((fx - SLIDER_X) / SLIDER_W * steps)))
                    * ResearchRules.RATE_STEP;
        }
        int sign = trackOnly ? 0 : signAt(slider, fx, fy);
        return sign == 0 ? -1 : Math.max(0, Math.min(100, current + sign * ResearchRules.RATE_STEP));
    }

    /**
     * Прокручивает на {@code rows} строк список городов внутреннего советника или ту страницу
     * военного, над которой курсор.
     */
    public void scroll(int rows, MapSnapshot map, int player, int mouseX) {
        if (kind == MILITARY) {
            int side = frameX(mouseX) < RIVAL_HEADER_X - 20 ? 0 : 1;
            int owner = side == 0 ? player : rival;
            int all = owner == MapSnapshot.NONE ? 0 : armyRows(map, owner, armyByUnit[side]);
            armyScroll[side] = Math.max(0, Math.min(Math.max(0, all - ARMY_ROWS), armyScroll[side] + rows));
            return;
        }
        int cities = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            cities += map.cityOwner(city) == player ? 1 : 0;
        }
        scroll = Math.max(0, Math.min(Math.max(0, cities - (kind == CULTURE ? CULTURE_ROWS : ROWS)), scroll + rows));
    }

    /**
     * Щелчок по экрану советника.
     *
     * @return что он значит ({@code ACT_*}); подробность — в {@link #actionValue()}
     */
    public int click(int x, int yDown, int screenHeight, MapSnapshot map, int player) {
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
        if (kind == DOMESTIC && inside(fx, fy, 556, 186, 250, 20)) {
            return ACT_GOVERNMENT;
        }
        if (kind == DOMESTIC) {
            int row = (int) Math.floor((fy - ROW_Y) / ROW_H);
            int city = fy >= ROW_Y && row < ROWS && fx > 76 && fx < 972 ? cityInRow(map, player, row + scroll)
                    : MapSnapshot.NONE;
            if (city != MapSnapshot.NONE) {
                actionValue = city;
                return ACT_CITY;
            }
        } else if (kind == MILITARY) {
            if (rivalMenu) {
                // Щелчок при открытом списке выбирает цивилизацию или просто закрывает его.
                rivalMenu = false;
                int row = (int) Math.floor((fy - MENU_Y) / MENU_ROW);
                int chosen = fx >= MENU_X && fx < MENU_X + MENU_W && row >= 0 && row < MENU_ROWS
                        ? otherPlayer(map, player, row) : MapSnapshot.NONE;
                if (chosen != MapSnapshot.NONE) {
                    setRival(chosen);
                }
                return ACT_NONE;
            }
            if (inside(fx, fy, RIVAL_HEADER_X, ARMY_HEADER_Y, RIVAL_HEADER_W, ARMY_HEADER_H)) {
                rivalMenu = map.playerCount() > 1;
                return ACT_NONE;
            }
            for (int side = 0; side < 2; side++) {
                int shift = side * ARMY_SHIFT;
                boolean toCity = inside(fx, fy, shift + VIEW_CITY_X - 4, VIEW_Y - 5, 32, 22);
                if (toCity || inside(fx, fy, shift + VIEW_UNIT_X - 2, VIEW_Y - 5, 36, 22)) {
                    armyByUnit[side] = !toCity;
                    armyScroll[side] = 0;
                    return ACT_NONE;
                }
            }
            if (clickArmyBar(map, player, fx, fy)) {
                return ACT_NONE;
            }
            // Щелчок по юниту закрывает советника и показывает этого юнита на карте.
            int unit = armyUnitAt(map, player, fx, fy);
            if (unit != MapSnapshot.NONE) {
                actionValue = unit;
                return ACT_UNIT;
            }
            // Щелчок по названию своего города открывает его, как у внутреннего советника.
            int row = armyRow(fy);
            int city = !armyByUnit[0] && row >= 0 && row < ARMY_ROWS && fx >= ARMY_NAME_X - 6 && fx < ARMY_ICON_X
                    ? cityInRow(map, player, row + armyScroll[0]) : MapSnapshot.NONE;
            if (city != MapSnapshot.NONE) {
                actionValue = city;
                return ACT_CITY;
            }
        } else if (kind == FOREIGN) {
            boolean shift = Gdx.input.isKeyPressed(com.badlogic.gdx.Input.Keys.SHIFT_LEFT)
                    || Gdx.input.isKeyPressed(com.badlogic.gdx.Input.Keys.SHIFT_RIGHT);
            int other = foreign.click(map, player, fx, fy, shift);
            if (other != MapSnapshot.NONE) {
                actionValue = other;
                return ACT_TALK;
            }
        } else if (kind == CULTURE) {
            // Щелчок по имени города открывает сам город, по остальной строке — его страницу справа.
            int city = cultureCityAt(map, player, fx, fy);
            if (city != MapSnapshot.NONE && onCultureName(fx, fy)) {
                actionValue = city;
                return ACT_CITY;
            }
            cultureCity = city == MapSnapshot.NONE ? cultureCity : city;
        } else if (kind == SCIENCE) {
            if (inside(fx, fy, NAV_PREVIOUS_X - NAV_ARROW_W, NAV_Y, NAV_W + NAV_ARROW_W, NAV_H)) {
                shiftEra(-1);
            } else if (inside(fx, fy, NAV_NEXT_X, NAV_Y, NAV_W + NAV_ARROW_W, NAV_H)) {
                shiftEra(1);
            } else {
                int tech = techAt(map, player, fx, fy);
                if (tech != MapSnapshot.NONE && !map.playerKnows(player, tech)) {
                    actionValue = tech;
                    return ACT_RESEARCH;
                }
            }
        }
        return ACT_NONE;
    }

    /**
     * @param units   рисует значки юнитов на военном экране
     * @param minimap мини-карта мира для военного экрана или {@code null}
     * @param mouseX  курсор: подсвечивает то, по чему можно щёлкнуть
     */
    public void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, MapSnapshot map,
              int player, Color[] playerColors, Civ3UnitRenderer units, Texture minimap, int mouseX, int mouseYDown) {
        layout(screenWidth, screenHeight);
        float fx = frameX(mouseX);
        float fy = frameY(mouseYDown, screenHeight);
        colors = playerColors;
        hoverUnit = kind == MILITARY && !rivalMenu ? armyUnitAt(map, player, fx, fy) : MapSnapshot.NONE;
        hoverTech = kind == SCIENCE && player < map.playerCount() ? techAt(map, player, fx, fy) : MapSnapshot.NONE;
        tips = 0;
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
            case MILITARY -> drawMilitary(batch, map, player, units, minimap);
            case FOREIGN -> {
                // Страница рисуется после: её линии лежат под головами правителей.
            }
            case CULTURE -> drawCulture(batch, map, player, minimap, fx, fy);
            default -> drawScience(batch, map, player, units, fx, fy);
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
        } else if (kind == MILITARY) {
            drawArmyShapes(shapes, map, player, playerColors);
        } else if (kind == CULTURE) {
            // Города всех игроков точками на мини-карте.
            GridTopology grid = map.grid();
            for (int city = 0; city < map.cityCount(); city++) {
                int tile = map.cityTile(city);
                shapes.setColor(playerColors[map.cityOwner(city) % playerColors.length]);
                shapes.rect(sx(CULTURE_MAP_X + (grid.x(tile) + 0.5f) / grid.width() * ARMY_MAP_W) - 1.5f,
                        sy(CULTURE_MAP_Y + (grid.y(tile) + 0.5f) / grid.height() * ARMY_MAP_H) - 1.5f, 3, 3);
            }
            // Шкалы под именами городов: какая доля культуры до следующего расширения границ набрана.
            // В листе шкалы только пустая рамка — заливка рисуется кодом внутри неё.
            shapes.setColor(METER_FILL);
            int row = -scroll;
            for (int city = 0; city < map.cityCount() && row < CULTURE_ROWS; city++) {
                if (map.cityOwner(city) != player) {
                    continue;
                }
                int next = map.cityNextBorderCulture(city);
                float filled = next <= 0 ? 1 : Math.min(1f, map.cityCulture(city) / (float) next);
                if (row >= 0 && filled > 0) {
                    float line = CULTURE_ROW_Y + row * CULTURE_ROW_H;
                    shapes.rect(sx(CULTURE_NAME_X + 2), sy(line + 5 + METER[3] - 2), (METER[2] - 4) * filled * scale,
                            (METER[3] - 4) * scale);
                }
                row++;
            }
        }
        int menuRows = kind == MILITARY && rivalMenu ? Math.min(MENU_ROWS, map.playerCount() - 1) : 0;
        if (menuRows > 0) {
            shapes.setColor(FAINT_INK);
            shapes.rect(sx(MENU_X - 1), sy(MENU_Y + menuRows * MENU_ROW + 1), (MENU_W + 2) * scale,
                    (menuRows * MENU_ROW + 2) * scale);
            shapes.setColor(Color.WHITE);
            shapes.rect(sx(MENU_X), sy(MENU_Y + menuRows * MENU_ROW), MENU_W * scale, menuRows * MENU_ROW * scale);
            int row = (int) Math.floor((fy - MENU_Y) / MENU_ROW);
            if (fx >= MENU_X && fx < MENU_X + MENU_W && row >= 0 && row < menuRows) {
                shapes.setColor(MENU_HOVER);
                shapes.rect(sx(MENU_X), sy(MENU_Y + (row + 1) * MENU_ROW), MENU_W * scale, MENU_ROW * scale);
            }
        }
        shapes.end();
        if (menuRows > 0) {
            batch.begin();
            for (int row = 0; row < menuRows; row++) {
                 text(smallFont, batch, "Army : " + map.playerName(otherPlayer(map, player, row)), MENU_X + 12,
                        MENU_Y + row * MENU_ROW + 3, MENU_W - 16, Align.left, Color.BLACK);
            }
            batch.end();
        }
        if (kind == FOREIGN) {
            foreign.draw(shapes, batch, originX, originY, scale, map, player, playerColors, fx, fy);
        }
        drawTip(shapes, batch, fx, fy);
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
        int culture = 0;
        int cultureGain = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) == player) {
                cities++;
                culture += map.cityCulture(city);
                cultureGain += map.cityCultureGain(city);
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
            case TRADE -> {
                int partners = 0;
                for (int[] goods : tradeGoods) {
                    partners += goods != null ? 1 : 0;
                }
                remark = partners == 0 ? "We have no one to trade with yet."
                        : "We can trade with " + partners + (partners == 1 ? " nation." : " nations.");
            }
            case MILITARY -> {
                // Сравнение с армией выбранной цивилизации; разница меньше трети считается равенством.
                int ours = armyStrength(map, player);
                int theirs = rival == MapSnapshot.NONE ? 0 : armyStrength(map, rival);
                mood = units == 0 || ours * 4 < theirs * 3 ? SAD : HAPPY;
                remark = units == 0 ? "We have no army to speak of."
                        : rival == MapSnapshot.NONE ? "We have " + units + (units == 1 ? " fighting unit." : " fighting units.")
                        : ours * 3 > theirs * 4 ? "Compared to these guys, we have a strong military!"
                        : ours * 4 < theirs * 3 ? "Compared to these guys, our military is weak."
                        : "Compared to these guys, we have an average military.";
            }
            case FOREIGN -> {
                mood = foreign.worried(map, player) ? SAD : HAPPY;
                remark = foreign.remark(map, player);
            }
            case CULTURE -> remark = cultureGain > 0 ? "Our culture grows by " + cultureGain + " every turn."
                    : culture == 0 ? "Our people have no culture to boast of yet. Build temples and libraries!"
                    : "Our culture is known, but nothing adds to it: we have no temples or libraries.";
            default -> {
                mood = research == MapSnapshot.NONE ? SURPRISED : HAPPY;
                // Срок изучения в рамках оригинал не пишет: о технологии под курсором говорит советник.
                boolean asked = hoverTech != MapSnapshot.NONE && hoverTech != research
                        && map.playerCanResearch(player, hoverTech);
                int turns = asked ? map.techTurns(player, hoverTech) : map.playerResearchTurns(player);
                String span = turns + (turns == 1 ? " turn." : " turns.");
                // Цель — последняя в очереди исследований.
                int goal = MapSnapshot.NONE;
                int queued = 0;
                for (int tech = 0; tech < map.techs().size(); tech++) {
                    int place = map.techQueuePlace(player, tech);
                    goal = place > queued ? tech : goal;
                    queued = Math.max(queued, place);
                }
                boolean closed = hoverTech != MapSnapshot.NONE && !asked && hoverTech != research
                        && !map.playerKnows(player, hoverTech);
                remark = asked ? map.techs().get(hoverTech).name() + " would take our wise men " + span
                        : closed ? map.techs().get(hoverTech).name()
                        + " needs other advances first. Shall we make it our goal?"
                        : research == MapSnapshot.NONE ? "Our wise men await your orders. What shall we study?"
                        : map.techs().get(research).name() + " will be ours in " + span + " We have "
                        + map.playerBeakers(player) + " of " + map.techCost(research) + " beakers and add "
                        + map.playerScience(player) + " a turn."
                        + (goal == MapSnapshot.NONE ? "" : " Then " + queued + " more toward "
                        + map.techs().get(goal).name() + ".");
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
        // Под ползунком науки — изучаемая технология и срок при нынешней доле, чтобы видеть, что даёт ползунок.
        int research = map.playerResearch(player);
        int researchTurns = map.playerResearchTurns(player);
         text(smallFont, batch, research == MapSnapshot.NONE ? "No research"
                        : map.techs().get(research).name() + (researchTurns < 0 ? " (never)"
                        : " (" + researchTurns + (researchTurns == 1 ? " turn)" : " turns)")),
                SLIDER_X + 12, 116, SLIDER_W - 24, Align.center, research == MapSnapshot.NONE ? FAINT_INK : INK);
        text(smallFont, batch, "Government", 560, 192, 90, Align.left, INK);
        // Форма правления; щелчок по строке — революция. Во время анархии — сколько её осталось.
        int government = map.playerGovernment(player);
        int anarchy = map.playerAnarchy(player);
         text(smallFont, batch, government == MapSnapshot.NONE ? "none in these rules"
                : map.governments().get(government).name() + (anarchy > 0 ? " (" + anarchy + " more turns)" : ""),
                658, 192, 140, Align.left, government == MapSnapshot.NONE ? FAINT_INK : BLUE_INK);

        text(smallFont, batch, "Cities", 116, 256, 100, Align.left, INK);
        // Значки шапки: у парных чисел два значка внахлёст — что теряется и что остаётся.
        icon(batch, EATEN, CITY_COLUMN_X[0] - 18, 254, 17);
        icon(batch, FOOD, CITY_COLUMN_X[0] - 7, 250, 22);
        icon(batch, WASTE, CITY_COLUMN_X[1] - 15, 249, 22);
        icon(batch, SHIELD, CITY_COLUMN_X[1] - 3, 252, 22);
        icon(batch, CORRUPTION, CITY_COLUMN_X[2] - 18, 248, 22);
        icon(batch, COMMERCE, CITY_COLUMN_X[2] - 6, 252, 22);
        icon(batch, UPKEEP, CITY_COLUMN_X[3] - 10, 252, 20);
        icon(batch, FACE, CITY_COLUMN_X[4] - 14, 253, 17);
        icon(batch, FACE, CITY_COLUMN_X[4] - 1, 253, 17);
        icon(batch, FLASK, CITY_COLUMN_X[5] - 8, 247, 26);
        icon(batch, CHEST, CITY_COLUMN_X[6] - 13, 249, 24);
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
             text(smallFont, batch, map.cityName(city), 111, y, 120, Align.left,
                    map.cityDisorder(city) ? Color.RED : Color.BLACK);
            // Еда: съедено жителями и излишек через точку, как в оригинале; голод — красным.
            // Потерь щитов и коррупции в игре нет: первые числа этих пар — нули.
            String[] values = {(map.cityFood(city) - surplus) + "." + Math.max(0, surplus), "0." + map.cityShields(city),
                    "0." + map.cityCommerce(city), Integer.toString(map.cityMaintenance(city)),
                    map.cityHappy(city) + "." + map.cityContent(city), Integer.toString(map.cityScience(city)),
                    Integer.toString(map.cityTaxes(city))};
            Color[] inks = {surplus < 0 ? Color.RED : HOT_INK, BLUE_INK, Color.BLACK, HOT_INK, BLUE_INK, PURPLE_INK,
                    GOLD_INK};
            for (int column = 0; column < values.length; column++) {
                text(smallFont, batch, values[column], CITY_COLUMN_X[column] - 22, y, 44, Align.center, inks[column]);
            }
            if (heads.available()) {
                int population = map.cityPopulation(city);
                // Кучки по настроению разделены промежутком, как на экране города.
                float step = Math.min(30, (210f - 3 * HEAD_GAP) / Math.max(1, population));
                for (int citizen = 0; citizen < population; citizen++) {
                    heads.draw(batch, map.citizenNation(city, citizen), map.playerEra(player), citizen,
                            CitizenHeads.mood(map, city, citizen),
                             sx(606 + citizen * step + HEAD_GAP * CitizenHeads.gapsBefore(map, city, citizen)),
                            sy(y + 24), 40 * scale);
                }
            }
            int build = map.cityBuild(city);
            int turns = map.cityBuildTurns(city);
            if (map.cityConstruction(city) != MapSnapshot.NONE) {
                 text(smallFont, batch, map.buildings().get(map.cityConstruction(city)).name(), 860, y - 8, 115,
                        Align.left, BLUE_INK);
                 text(smallFont, batch, turns < 0 ? "(never)" : "(" + turns + (turns == 1 ? " turn)" : " turns)"), 895, y + 6, 80,
                        Align.left, BLUE_INK);
            } else if (build == MapSnapshot.NONE) {
                text(smallFont, batch, "nothing", 895, y, 80, Align.left, FAINT_INK);
            } else {
                String id = map.unitTypes().get(build).id();
                units.drawIcon(batch, font, id, sx(858), sy(y + 22), 32 * scale, colors[player % colors.length]);
                text(smallFont, batch, UnitNames.display(id), 895, y - 8, 80, Align.left, BLUE_INK);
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

    /**
     * Торговый советник по раскладке оригинала: вверху свои ресурсы значками (по значку на каждый
     * источник в границах), ввоз и вывоз; внизу города и те, с кем можно торговать. Торговой сети и
     * дипломатии в игре нет, поэтому все города считаются торгующими, а все чужие — недоступными.
     */
    private void drawTrade(SpriteBatch batch, MapSnapshot map, int player) {
        text(smallFont, batch, map.playerName(player) + " - Trade Agreements", 99, 92, 600, Align.left, Color.BLACK);
        String[] rows = {"Local", "Import", "Export"};
        for (int row = 0; row < rows.length; row++) {
            text(smallFont, batch, rows[row], 99, TRADE_ROW_Y[row] - 6, 60, Align.left, Color.BLACK);
        }
        int sources = 0;
        for (int tile = 0; tile < map.grid().tileCount() && sources < localTiles.length; tile++) {
            int type = map.tileOwner(tile) == player ? map.resourceIndex(tile) : MapSnapshot.NO_TYPE;
            // Бонусные ресурсы не торгуются: оригинал их здесь не показывает.
            if (type != MapSnapshot.NO_TYPE && map.resourceTypes().get(type).kind() != ResourceDef.Kind.BONUS) {
                localTiles[sources++] = tile;
            }
        }
        // Значки идут вплотную, а когда не помещаются — внахлёст; под курсором — у какого города источник.
        float step = Math.min(TRADE_ICON_STEP, TRADE_ICON_SPAN / (float) Math.max(1, sources));
        int shown = 0;
        for (int type = 0; type < map.resourceTypes().size(); type++) {
            Integer icon = resourceIcons.get(map.resourceTypes().get(type).id());
            for (int source = 0; source < sources; source++) {
                if (map.resourceIndex(localTiles[source]) != type) {
                    continue;
                }
                float x = TRADE_ICON_X + shown++ * step;
                resourceIcon(batch, icon, x, TRADE_ROW_Y[0] - RESOURCE_ICON / 2f);
                int near = nearestCity(map, player, localTiles[source]);
                if (near != MapSnapshot.NONE) {
                    tip(x + 7, TRADE_ROW_Y[0] - 16, Math.min(36, step), 32, "Near " + map.cityName(near));
                }
            }
        }

        // Ввоз и вывоз — ресурсы действующих сделок игрока: значок на источник.
        int[] traded = new int[3];
        for (int deal = 0; deal < map.dealCount(); deal++) {
            if (map.dealFirst(deal) != player && map.dealSecond(deal) != player) {
                continue;
            }
            for (int i = 0; i < map.dealItemCount(deal); i++) {
                long item = map.dealItem(deal, i);
                if (DealRules.kind(item) == DealRules.Kind.RESOURCE) {
                    int line = DealRules.giver(item) == player ? 2 : 1;
                    ResourceDef resource = map.resourceTypes().get(DealRules.arg(item));
                    float x = TRADE_ICON_X + traded[line]++ * TRADE_ICON_STEP;
                    resourceIcon(batch, resourceIcons.get(resource.id()), x, TRADE_ROW_Y[line] - RESOURCE_ICON / 2f);
                    int partner = map.dealFirst(deal) == player ? map.dealSecond(deal) : map.dealFirst(deal);
                     tip(x + 7, TRADE_ROW_Y[line] - 16, 36, 32, "Fine " + resource.name() + " ("
                            + map.playerName(partner) + ")");
                }
            }
        }

        // Города в сети столицы — торгующие; остальные — со значками того, что до них всё же дошло.
        text(smallFont, batch, "Trading Cities", 96, 335, 150, Align.left, GREEN_INK);
        text(smallFont, batch, "Unconnected Cities", 295, 335, 200, Align.left, RED_INK);
        int trading = 0;
        int unconnected = 0;
        int capital = MapSnapshot.NONE;
        for (int city = 0; city < map.cityCount(); city++) {
            capital = map.cityOwner(city) == player && map.isCapital(city) ? city : capital;
        }
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) != player) {
                continue;
            }
            if (map.cityConnected(city)) {
                if (trading < 20) {
                    text(smallFont, batch, map.cityName(city), 96, 365 + trading++ * 16, 150, Align.left, GREEN_INK);
                }
            } else if (unconnected < TRADE_LIST_ROWS) {
                float y = TRADE_LIST_Y + unconnected++ * TRADE_LIST_STEP;
                label(batch, map.cityName(city), UNCONNECTED_X, y - 6, 76, Align.left, RED_INK);
                // Чего городу не хватает до столицы: на одном с ней материке — дороги, иначе — пути по морю.
                 tip(UNCONNECTED_X, y - 16, 230, 32, "We need a " + (capital != MapSnapshot.NONE
                        && map.cityContinent(city) == map.cityContinent(capital) ? "Land Route" : "Sea Route") + " to "
                        + map.cityName(city));
                int icons = 0;
                for (int type = 0; type < map.resourceTypes().size() && icons < 4; type++) {
                    if (map.resourceTypes().get(type).kind() != ResourceDef.Kind.BONUS && map.cityHasResource(city, type)) {
                         resourceIcon(batch, resourceIcons.get(map.resourceTypes().get(type).id()),
                                UNCONNECTED_X + 80 + icons++ * TRADE_ICON_STEP, y - RESOURCE_ICON / 2f);
                    }
                }
            }
        }

        // Знакомые игроки одним списком: сначала те, с чьей столицей есть торговый путь, — со значками того,
        // что они могут нам продать; затем заголовок и остальные.
        text(smallFont, batch, "Can trade with", PARTNER_X, 334, 300, Align.left, RED_INK);
        int row = 0;
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1 && row < TRADE_LIST_ROWS) {
                 text(smallFont, batch, "Cannot Trade With", PARTNER_X, TRADE_LIST_Y - 6 + row++ * TRADE_LIST_STEP, 300,
                        Align.left, RED_INK);
            }
            for (int other = 0; other < map.playerCount() && row < TRADE_LIST_ROWS; other++) {
                int[] goods = other < tradeGoods.length ? tradeGoods[other] : null;
                if (other == player || !map.hasContact(player, other) || map.playerDefeated(other)
                        || (goods != null) != (pass == 0)) {
                    continue;
                }
                float y = TRADE_LIST_Y + row++ * TRADE_LIST_STEP;
                label(batch, map.playerName(other), PARTNER_X, y - 6, 82, Align.left, Color.BLACK);
                for (int i = 0; goods != null && i < goods.length && i < 6; i++) {
                     resourceIcon(batch, resourceIcons.get(map.resourceTypes().get(goods[i]).id()),
                            PARTNER_X + 90 + i * TRADE_ICON_STEP, y - RESOURCE_ICON / 2f);
                    tip(PARTNER_X + 97 + i * TRADE_ICON_STEP, y - 16, 36, 32, map.resourceTypes().get(goods[i]).name());
                }
            }
        }
    }

    /** Ближайший к клетке город игрока или {@link MapSnapshot#NONE}. */
    private static int nearestCity(MapSnapshot map, int player, int tile) {
        int best = MapSnapshot.NONE;
        int least = Integer.MAX_VALUE;
        for (int city = 0; city < map.cityCount(); city++) {
            int distance = map.cityOwner(city) == player ? map.grid().distance(tile, map.cityTile(city)) : least;
            if (distance < least) {
                least = distance;
                best = city;
            }
        }
        return best;
    }

    /** Значок ресурса в свою величину; ресурс без значка в листе не рисуется. */
    private void resourceIcon(SpriteBatch batch, Integer icon, float x, float yFromTop) {
        resources.ifPresent(texture -> {
            if (icon != null && icon >= 0 && (icon / RESOURCE_COLUMNS + 1) * RESOURCE_ICON <= texture.getHeight()) {
                batch.draw(texture, sx(x), sy(yFromTop + RESOURCE_ICON), RESOURCE_ICON * scale, RESOURCE_ICON * scale,
                        icon % RESOURCE_COLUMNS * RESOURCE_ICON, icon / RESOURCE_COLUMNS * RESOURCE_ICON, RESOURCE_ICON,
                        RESOURCE_ICON, false, false);
            }
        });
    }

    /**
     * Военный советник по раскладке оригинала: мини-карта с юнитами, три счётчика, слева своя армия,
     * справа — цивилизации, выбранной в списке под правым заголовком. Чужую армию видно целиком, как
     * в оригинале при шпионе или в режиме разработчика: разведки в игре нет. Содержания юнитов, лидеров
     * и счёта пленных и потерь в игре тоже нет, поэтому эти рамки пусты.
     */
    private void drawMilitary(SpriteBatch batch, MapSnapshot map, int player, Civ3UnitRenderer units, Texture minimap) {
        if (minimap != null) {
            batch.draw(minimap, sx(ARMY_MAP_X), sy(ARMY_MAP_Y + ARMY_MAP_H), ARMY_MAP_W * scale, ARMY_MAP_H * scale);
        }
        int total = 0;
        for (int unit = 0; unit < map.unitSlots(); unit++) {
            total += map.unitExists(unit) && map.unitOwner(unit) == player ? 1 : 0;
        }
        String[] counters = {"Total Units", Integer.toString(total), "Allowed Units", "no limit", "Army Support Cost",
                "0 gold/turn"};
        Color[] inks = {BLUE_INK, GREEN_INK, HOT_INK};
        for (int line = 0; line < counters.length; line++) {
             text(smallFont, batch, counters[line], 388, 95 + line / 2 * 50 + line % 2 * 19, 150, Align.center,
                    inks[line / 2]);
        }
        text(smallFont, batch, "Available Leader", 586, 113, 167, Align.center, Color.BLACK);

         text(font, batch, "The Army of " + map.playerName(player), ARMY_HEADER_X, 261, ARMY_HEADER_W, Align.center,
                Color.BLACK);
         text(font, batch, rival == MapSnapshot.NONE ? "No other civilizations" : "The Army of " + map.playerName(rival),
                RIVAL_HEADER_X, 261, RIVAL_HEADER_W, Align.center, rivalMenu ? MENU_HOVER : Color.BLACK);
        drawArmy(batch, map, player, 0, units);
        if (rival != MapSnapshot.NONE) {
            // Дипломатии нет: все чужие — враги, как и у внешнего советника.
            text(smallFont, batch, "At War", 855, 296, 100, Align.left, HOT_INK);
        }
        drawArmy(batch, map, rival, 1, units);

        String them = rival == MapSnapshot.NONE ? "they" : map.playerName(rival);
        String[] boxes = {"Captured Units (0 gold)", "Lost Units", "Units " + them + " captured", "Units " + them + " lost"};
        int[] boxX = {134, 318, 587, 771};
        int[] boxW = {183, 165, 183, 165};
        for (int box = 0; box < boxes.length; box++) {
            label(batch, boxes[box], boxX[box] + 4, 657, boxW[box] - 8, Align.center, Color.BLACK);
        }
    }

    /**
     * Строки страницы военного советника, которые сейчас видны: номера городов или типов юнитов.
     * Сколько строк осталось ниже видимых, кладёт в {@link #armyMore}.
     *
     * @param owner чья армия или {@link MapSnapshot#NONE}
     * @param side  0 — левая страница, 1 — правая
     * @param out   место под {@link #ARMY_ROWS} номеров
     * @return сколько строк записано
     */
    private int armyLines(MapSnapshot map, int owner, int side, int[] out) {
        armyMore = 0;
        if (owner == MapSnapshot.NONE) {
            return 0;
        }
        boolean byUnit = armyByUnit[side];
        int[] counts = byUnit ? unitCounts(map, owner) : null;
        int lines = byUnit ? counts.length : map.cityCount();
        int shown = 0;
        int skipped = 0;
        for (int line = 0; line < lines; line++) {
            if (byUnit ? counts[line] == 0 : map.cityOwner(line) != owner) {
                continue;
            }
            if (skipped < armyScroll[side]) {
                skipped++;
            } else if (shown < ARMY_ROWS) {
                out[shown++] = line;
            } else {
                armyMore++;
            }
        }
        return shown;
    }

    /** На сколько юнитов прокручена вбок строка каждого типа на странице. */
    private int[] armyOffsets(MapSnapshot map, int side) {
        if (armyOffset[side].length != map.unitTypes().size()) {
            armyOffset[side] = new int[map.unitTypes().size()];
        }
        return armyOffset[side];
    }

    private static int garrison(MapSnapshot map, int city) {
        int garrison = 0;
        for (int unit = map.firstUnitAt(map.cityTile(city)); unit != MapSnapshot.NONE; unit = map.nextUnit(unit)) {
            garrison++;
        }
        return garrison;
    }

    /** Шаг значков гарнизона: вплотную, а когда не помещаются до значка стройки — внахлёст. */
    private static float garrisonStep(int garrison) {
        return Math.min(ARMY_ICON, (ARMY_ICON_END - ARMY_ICON_X - ARMY_ICON) / (float) Math.max(1, garrison - 1));
    }

    /**
     * Юнит в ячейке строки: в виде по типам — с учётом прокрутки строки вбок, в виде по городам —
     * по порядку в стопке на клетке города.
     *
     * @param line номер типа юнита или города
     * @return номер юнита или {@link MapSnapshot#NONE}
     */
    private int armyUnit(MapSnapshot map, int owner, int side, int line, int slot) {
        if (slot < 0) {
            return MapSnapshot.NONE;
        }
        if (!armyByUnit[side]) {
            int unit = map.firstUnitAt(map.cityTile(line));
            while (unit != MapSnapshot.NONE && slot-- > 0) {
                unit = map.nextUnit(unit);
            }
            return unit;
        }
        int skip = slot < ARMY_SLOTS ? armyOffsets(map, side)[line] + slot : Integer.MAX_VALUE;
        for (int unit = 0; unit < map.unitSlots(); unit++) {
            if (map.unitExists(unit) && map.unitOwner(unit) == owner && map.unitTypeIndex(unit) == line
                    && skip-- == 0) {
                return unit;
            }
        }
        return MapSnapshot.NONE;
    }

    /** Страница под точкой фона: 0 — своя армия, 1 — чужая. */
    private static int armySide(float fx) {
        return fx < RIVAL_HEADER_X - 20 ? 0 : 1;
    }

    /** Строка списка армии, в полосе которой лежит точка фона (может оказаться за пределами списка). */
    private static int armyRow(float fy) {
        return (int) Math.floor((fy - ARMY_ROW_Y + ARMY_ROW_H / 2f) / ARMY_ROW_H);
    }

    /** Юнит, значок которого под точкой фона, или {@link MapSnapshot#NONE}. */
    private int armyUnitAt(MapSnapshot map, int player, float fx, float fy) {
        int side = armySide(fx);
        int owner = side == 0 ? player : rival;
        int row = armyRow(fy);
        int shown = armyLines(map, owner, side, armyLine);
        float x = fx - side * ARMY_SHIFT - ARMY_ICON_X;
        if (row < 0 || row >= shown || x < 0 || Math.abs(fy - ARMY_ROW_Y - row * ARMY_ROW_H) > ARMY_ICON / 2f) {
            return MapSnapshot.NONE;
        }
        if (armyByUnit[side]) {
            return armyUnit(map, owner, side, armyLine[row], (int) (x / ARMY_ICON));
        }
        int garrison = garrison(map, armyLine[row]);
        float step = garrisonStep(garrison);
        return x >= (garrison - 1) * step + ARMY_ICON ? MapSnapshot.NONE
                : armyUnit(map, owner, side, armyLine[row], Math.min(garrison - 1, (int) (x / step)));
    }

    /**
     * Щелчок по полосе прокрутки под строкой типа, юнитов которого больше, чем помещается: стрелки
     * по краям сдвигают на юнита, щелчок по дорожке ставит ползунок под курсор.
     *
     * @return попал ли щелчок в полосу
     */
    private boolean clickArmyBar(MapSnapshot map, int player, float fx, float fy) {
        int side = armySide(fx);
        int owner = side == 0 ? player : rival;
        int row = armyRow(fy);
        float x = fx - side * ARMY_SHIFT - BAR_X;
        float y = fy - ARMY_ROW_Y - row * ARMY_ROW_H - BAR_DY;
        if (!armyByUnit[side] || row < 0 || row >= armyLines(map, owner, side, armyLine) || x < 0 || x >= BAR_W
                || y < -3 || y >= BAR_H + 2) {
            return false;
        }
        int line = armyLine[row];
        int hidden = unitCounts(map, owner)[line] - ARMY_SLOTS;
        if (hidden <= 0) {
            return false;
        }
        int[] offsets = armyOffsets(map, side);
        int wanted = x < BAR_END ? offsets[line] - 1 : x >= BAR_W - BAR_END ? offsets[line] + 1
                : Math.round((x - BAR_END) / (BAR_W - 2 * BAR_END) * hidden);
        offsets[line] = Math.max(0, Math.min(hidden, wanted));
        return true;
    }

    /** Полосы прокрутки строк и перекрестье на мини-карте; вызывать между {@code shapes.begin(Filled)} и {@code end()}. */
    private void drawArmyShapes(ShapeRenderer shapes, MapSnapshot map, int player, Color[] playerColors) {
        GridTopology grid = map.grid();
        // Юниты обеих армий точками на мини-карте: сначала чужие, свои поверх.
        for (int pass = 0; pass < 2; pass++) {
            int owner = pass == 0 ? rival : player;
            for (int unit = 0; unit < map.unitSlots() && owner != MapSnapshot.NONE; unit++) {
                if (map.unitExists(unit) && map.unitOwner(unit) == owner) {
                    int tile = map.unitTile(unit);
                    shapes.setColor(playerColors[owner % playerColors.length]);
                    shapes.rect(sx(ARMY_MAP_X + (grid.x(tile) + 0.5f) / grid.width() * ARMY_MAP_W) - 1.5f,
                            sy(ARMY_MAP_Y + (grid.y(tile) + 0.5f) / grid.height() * ARMY_MAP_H) - 1.5f, 3, 3);
                }
            }
        }
        // Юнит под курсором: перекрестье через всю мини-карту сходится на его клетке.
        if (map.unitExists(hoverUnit)) {
            int tile = map.unitTile(hoverUnit);
            float x = sx(ARMY_MAP_X + (grid.x(tile) + 0.5f) / grid.width() * ARMY_MAP_W);
            float y = sy(ARMY_MAP_Y + (grid.y(tile) + 0.5f) / grid.height() * ARMY_MAP_H);
            shapes.setColor(CROSSHAIR);
            shapes.rect(sx(ARMY_MAP_X), y - 0.5f, ARMY_MAP_W * scale, 1);
            shapes.rect(x - 0.5f, sy(ARMY_MAP_Y + ARMY_MAP_H), 1, ARMY_MAP_H * scale);
        }
        for (int side = 0; side < 2; side++) {
            int owner = side == 0 ? player : rival;
            int shown = armyByUnit[side] ? armyLines(map, owner, side, armyLine) : 0;
            int[] counts = shown == 0 ? null : unitCounts(map, owner);
            for (int row = 0; row < shown; row++) {
                int hidden = counts[armyLine[row]] - ARMY_SLOTS;
                if (hidden <= 0) {
                    continue;
                }
                float left = side * ARMY_SHIFT + BAR_X;
                float top = ARMY_ROW_Y + row * ARMY_ROW_H + BAR_DY;
                float track = BAR_W - 2 * BAR_END;
                float thumb = Math.max(16, track * ARMY_SLOTS / counts[armyLine[row]]);
                shapes.setColor(BAR_TRACK);
                shapes.rect(sx(left), sy(top + BAR_H), BAR_W * scale, BAR_H * scale);
                shapes.setColor(BAR_THUMB);
                shapes.rect(sx(left + BAR_END + (track - thumb) * armyOffsets(map, side)[armyLine[row]] / hidden),
                        sy(top + BAR_H - 1), thumb * scale, (BAR_H - 2) * scale);
                shapes.triangle(sx(left + 2), sy(top + BAR_H / 2f), sx(left + BAR_END - 3), sy(top + 1),
                        sx(left + BAR_END - 3), sy(top + BAR_H - 1));
                shapes.triangle(sx(left + BAR_W - 2), sy(top + BAR_H / 2f), sx(left + BAR_W - BAR_END + 3), sy(top + 1),
                        sx(left + BAR_W - BAR_END + 3), sy(top + BAR_H - 1));
            }
        }
    }

    /**
     * Одна страница военного советника: армия игрока по городам (гарнизон и какого военного юнита
     * город строит) или по типам юнитов (сколько каждого). Значки — в цвете владельца.
     *
     * @param owner чья армия или {@link MapSnapshot#NONE}
     * @param side  0 — левая страница, 1 — правая
     */
    private void drawArmy(SpriteBatch batch, MapSnapshot map, int owner, int side, Civ3UnitRenderer units) {
        int shift = side * ARMY_SHIFT;
        boolean byUnit = armyByUnit[side];
        // Синим — тот вид, что показан сейчас.
        text(smallFont, batch, "View by", shift + 108, VIEW_Y, 50, Align.left, Color.BLACK);
        text(smallFont, batch, "City", shift + VIEW_CITY_X, VIEW_Y, 30, Align.left, byUnit ? Color.BLACK : LINK_INK);
        text(smallFont, batch, "|", shift + 184, VIEW_Y, 8, Align.left, Color.BLACK);
        text(smallFont, batch, "Unit", shift + VIEW_UNIT_X, VIEW_Y, 30, Align.left, byUnit ? LINK_INK : Color.BLACK);
        int shown = armyLines(map, owner, side, armyLine);
        int more = armyMore;
        if (owner == MapSnapshot.NONE) {
            return;
        }
        Color color = colors[owner % colors.length];
        int[] counts = byUnit ? unitCounts(map, owner) : null;
        for (int row = 0; row < shown; row++) {
            int line = armyLine[row];
            float y = ARMY_ROW_Y + row * ARMY_ROW_H;
            float iconY = sy(y + ARMY_ICON / 2f);
            if (byUnit) {
                String id = map.unitTypes().get(line).id();
                text(smallFont, batch, "(" + counts[line] + ")", shift + 78, y - 7, 32, Align.right, Color.BLACK);
                 label(batch, UnitNames.display(id), shift + ARMY_NAME_X, y - 7, ARMY_ICON_X - ARMY_NAME_X - 4,
                        Align.left, Color.BLACK);
                // Что не поместилось в ряд, достаётся полосой прокрутки под ним.
                for (int slot = 0; slot < Math.min(ARMY_SLOTS, counts[line]); slot++) {
                    units.drawIcon(batch, font, id, sx(shift + ARMY_ICON_X + slot * ARMY_ICON), iconY,
                            ARMY_ICON * scale, color);
                }
                continue;
            }
             label(batch, map.cityName(line), shift + ARMY_NAME_X, y - 7, ARMY_ICON_X - ARMY_NAME_X - 4, Align.left,
                    Color.BLACK);
            float step = garrisonStep(garrison(map, line));
            int slot = 0;
            for (int unit = map.firstUnitAt(map.cityTile(line)); unit != MapSnapshot.NONE; unit = map.nextUnit(unit)) {
                units.drawIcon(batch, font, map.unitDef(unit).id(), sx(shift + ARMY_ICON_X + slot++ * step), iconY,
                        ARMY_ICON * scale, colors[map.unitOwner(unit) % colors.length]);
            }
            // Справа — военный юнит, который город строит, и через сколько ходов достроит.
            int build = map.cityBuild(line);
            int turns = map.cityBuildTurns(line);
            if (build != MapSnapshot.NONE && (map.unitTypes().get(build).attack() > 0
                    || map.unitTypes().get(build).defense() > 0)) {
                units.drawIcon(batch, font, map.unitTypes().get(build).id(), sx(shift + ARMY_BUILD_X), iconY,
                        ARMY_ICON * scale, color);
                 text(smallFont, batch, turns < 0 ? "never" : turns + (turns == 1 ? " turn" : " turns"),
                        shift + ARMY_BUILD_X - 40, y - 30, 72, Align.right, BLUE_INK);
            }
        }
        // Стрелки прокрутки у левого края страницы; листает и колесо мыши.
        float arrowX = side == 0 ? 68 : 541;
        text(smallFont, batch, armyScroll[side] > 0 ? "^" : "", arrowX, ARMY_ROW_Y - 28, 14, Align.center, INK);
         text(smallFont, batch, more > 0 ? "v" : "", arrowX, ARMY_ROW_Y + (ARMY_ROWS - 1) * ARMY_ROW_H + 12, 14,
                Align.center, INK);
    }

    /** Строка в отведённую ширину: что не поместилось, заменяется многоточием. */
    private void label(SpriteBatch batch, String value, float x, float yFromTop, float width, int align, Color color) {
        smallFont.setColor(color);
        smallFont.draw(batch, value, sx(x), sy(yFromTop), 0, value.length(), width * scale, align, false, "...");
        smallFont.setColor(Color.WHITE);
    }

    /** Город, по строке которого в списке культурного советника пришлась точка фона, или {@link MapSnapshot#NONE}. */
    private int cultureCityAt(MapSnapshot map, int player, float fx, float fy) {
        int row = (int) Math.floor((fy - CULTURE_ROW_Y + 24) / CULTURE_ROW_H);
        return row >= 0 && row < CULTURE_ROWS && fx >= 110 && fx < 672 ? cityInRow(map, player, row + scroll)
                : MapSnapshot.NONE;
    }

    /** Пришлась ли точка фона на имя города в строке списка культурного советника (а не на шкалу и числа). */
    private static boolean onCultureName(float fx, float fy) {
        float inRow = (fy - CULTURE_ROW_Y + 24) % CULTURE_ROW_H;
        return fx >= CULTURE_NAME_X - 4 && fx < CULTURE_NAME_X + 108 && inRow >= 6 && inRow < 24;
    }

    /**
     * Культурный советник по раскладке оригинала: мини-карта с городами, общая культура, список своих
     * городов (накопленная культура, уровень влияния, прирост за ход = постройки + чудеса) и справа
     * страница выбранного города с его культурными постройками. Культура города и уровень влияния
     * (расширений границ плюс один) — из снимка; прирост — культура построек города за ход.
     */
    private void drawCulture(SpriteBatch batch, MapSnapshot map, int player, Texture minimap, float fx, float fy) {
        if (minimap != null) {
            batch.draw(minimap, sx(CULTURE_MAP_X), sy(CULTURE_MAP_Y + ARMY_MAP_H), ARMY_MAP_W * scale,
                    ARMY_MAP_H * scale);
        }
        text(smallFont, batch, "Our Total Culture Value:", 493, 114, 187, Align.center, GREEN_INK);
        int total = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            total += map.cityOwner(city) == player ? map.cityCulture(city) : 0;
        }
        text(smallFont, batch, String.valueOf(total), 493, 133, 187, Align.center, GREEN_INK);
        // Летосчисления в игре нет: вместо даты — номер хода.
        text(font, batch, "Current Date: Turn " + map.turn(), 440, 199, 320, Align.center, Color.BLACK);

        text(smallFont, batch, "Cities", CULTURE_NAME_X, 262, 80, Align.left, Color.BLACK);
        String[] headers = {"Culture", "Influence", "Culture", null, "Improvements", null, "Wonders"};
        Color[] inks = {Color.BLACK, Color.BLACK, BLUE_INK, Color.BLACK, GOLD_INK, Color.BLACK, ORANGE_INK};
        for (int column = 0; column < headers.length; column++) {
            if (headers[column] != null) {
                 text(smallFont, batch, headers[column], CULTURE_COLUMN_X[column] - 50, column == 2 ? 253 : 261, 100,
                        Align.center, inks[column]);
            }
        }
        text(smallFont, batch, "Rating", CULTURE_COLUMN_X[2] - 50, 270, 100, Align.center, BLUE_INK);

        if (cultureCity == MapSnapshot.NONE || cultureCity >= map.cityCount() || map.cityOwner(cultureCity) != player) {
            cultureCity = cityInRow(map, player, 0);
        }
        int hovered = cultureCityAt(map, player, fx, fy);
        String[] values = {"0", "1", "0", "=", "0", "+", "0"};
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
            if (row >= CULTURE_ROWS) {
                more++;
                continue;
            }
            float line = CULTURE_ROW_Y + row * CULTURE_ROW_H;
             label(batch, map.cityName(city), CULTURE_NAME_X, line - 15, 108, Align.left,
                    city == hovered && onCultureName(fx, fy) ? HOT_INK : city == cultureCity ? LINK_INK : Color.BLACK);
            meter.ifPresent(texture -> batch.draw(texture, sx(CULTURE_NAME_X), sy(line + 5 + METER[3]),
                    METER[2] * scale, METER[3] * scale, METER[0], METER[1], METER[2], METER[3], false, false));
            values[0] = String.valueOf(map.cityCulture(city));
            values[1] = String.valueOf(map.cityBorderLevel(city) + 1);
            int wonders = wonderCulture(map, city);
            values[2] = String.valueOf(map.cityCultureGain(city));
            values[4] = String.valueOf(map.cityCultureGain(city) - wonders);
            values[6] = String.valueOf(wonders);
            for (int column = 0; column < values.length; column++) {
                 text(smallFont, batch, values[column], CULTURE_COLUMN_X[column] - 20, line - 7, 40, Align.center,
                        inks[column]);
            }
            if (city == cultureCity) {
                arrow.ifPresent(texture -> batch.draw(texture, sx(671), sy(line + 7), ARROW[2] * scale,
                        ARROW[3] * scale, ARROW[0], ARROW[1], ARROW[2], ARROW[3], false, false));
            }
            row++;
        }
        if (row == 0) {
            text(font, batch, "No cities yet", CULTURE_NAME_X, CULTURE_ROW_Y - 22, 400, Align.left, FAINT_INK);
        }
        // Стрелки прокрутки слева от списка, где у оригинала полоса прокрутки; листает и колесо мыши.
        text(smallFont, batch, scroll > 0 ? "^" : "", 92, CULTURE_ROW_Y - 14, 14, Align.center, INK);
         text(smallFont, batch, more > 0 ? "v" : "", 92, CULTURE_ROW_Y + (CULTURE_ROWS - 1) * CULTURE_ROW_H, 14,
                Align.center, INK);

        if (cultureCity != MapSnapshot.NONE) {
            String name = map.cityName(cultureCity);
            font.setColor(Color.BLACK);
            font.draw(batch, name, sx(CULTURE_PAGE_X + 20), sy(258), 0, name.length(), (CULTURE_PAGE_W - 40) * scale,
                    Align.center, false, "...");
            font.setColor(Color.WHITE);
            // Постройки города и культура, которую каждая даёт за ход; чудеса — своим цветом.
            int listed = 0;
            int owned = 0;
            for (int building = 0; building < map.buildings().size(); building++) {
                if (!map.cityHasBuilding(cultureCity, building)) {
                    continue;
                }
                if (owned++ < CULTURE_PAGE_ROWS) {
                    var def = map.buildings().get(building);
                    Color ink = def.kind() == BuildingDef.Kind.IMPROVEMENT ? Color.BLACK : ORANGE_INK;
                    float y = 300 + listed++ * 18;
                    text(smallFont, batch, def.name(), CULTURE_PAGE_X + 24, y, CULTURE_PAGE_W - 80, Align.left, ink);
                     text(smallFont, batch, def.culture() > 0 ? "+" + def.culture() : "", CULTURE_PAGE_X + CULTURE_PAGE_W - 60,
                            y, 36, Align.right, ink);
                }
            }
            if (owned > CULTURE_PAGE_ROWS) {
                 text(smallFont, batch, "+" + (owned - CULTURE_PAGE_ROWS) + " more", CULTURE_PAGE_X + 24,
                        300 + listed * 18, CULTURE_PAGE_W - 48, Align.left, FAINT_INK);
            }
            if (owned == 0) {
                smallFont.setColor(FAINT_INK);
                smallFont.draw(batch, "No improvements in this city.",
                        sx(CULTURE_PAGE_X + 24), sy(318), (CULTURE_PAGE_W - 48) * scale, Align.center, true);
                smallFont.setColor(Color.WHITE);
            }
        }
    }

    /** Сколько культуры за ход дают городу его чудеса, великие и малые. */
    private static int wonderCulture(MapSnapshot map, int city) {
        int sum = 0;
        for (int building = 0; building < map.buildings().size(); building++) {
            var def = map.buildings().get(building);
            if (def.kind() != BuildingDef.Kind.IMPROVEMENT && map.cityHasBuilding(city, building)) {
                sum += def.culture();
            }
        }
        return sum;
    }

    private void drawScience(SpriteBatch batch, MapSnapshot map, int player, Civ3UnitRenderer units, float fx,
                             float fy) {
        int research = map.playerResearch(player);
        Color owner = colors[player % colors.length];
        int playerEra = Math.min(ERAS.length - 1, map.playerEra(player));
        boolean queue = false;
        for (int tech = 0; tech < map.techs().size() && !queue; tech++) {
            queue = map.techQueuePlace(player, tech) > 0;
        }
        for (int tech = 0; tech < map.techs().size(); tech++) {
            TechDef def = map.techs().get(tech);
            int[] at = techPositions.get(def.id());
            if (def.era() != era || at == null) {
                continue;
            }
            int count = unlocks(map, player, def);
            int size = boxSize(count);
            int[] box = BOXES[era][size];
            // Столбцы листа: известна, изучается (и стоит в очереди), можно изучать, пока закрыта.
            boolean possible = map.playerCanResearch(player, tech);
            int place = map.techQueuePlace(player, tech);
            int state = map.playerKnows(player, tech) ? 0 : tech == research || place > 0 ? 1 : possible ? 2 : 3;
            // Как в оригинале: при очереди перед названием — место, изучаемая первая.
            String name = !queue ? def.name() : tech == research ? "1." + def.name()
                    : place > 0 ? (place + 1) + "." + def.name() : def.name();
            // У открытой для изучения — срок в скобках, как в оригинале.
            if (possible) {
                int turns = map.techTurns(player, tech);
                name += " (" + turns + (turns == 1 ? " turn)" : " turns)");
            }
            boxes.ifPresent(texture -> batch.draw(texture, sx(at[0]), sy(at[1] + box[3]), box[2] * scale, box[3] * scale,
                    box[0] + state * BOX_STEP, box[1], box[2], box[3], false, false));
            smallFont.setColor(tech == hoverTech && state != 0 ? HOT_INK : state == 1 ? QUEUE_INK : TECH_INK);
            smallFont.draw(batch, name, sx(at[0] + TECH_NAME_X), sy(at[1] + TECH_NAME_Y), 0, name.length(),
                    (box[2] - TECH_NAME_X - 7) * scale, Align.left, false, "...");
            smallFont.setColor(Color.WHITE);
            float iconSize = TECH_ICON_SIZE * scale;
             techIcon(def.id()).ifPresent(texture -> batch.draw(texture, sx(at[0] + TECH_ICON_X),
                    sy(at[1] + TECH_ICON_Y + TECH_ICON_SIZE), iconSize, iconSize));
            int perRow = size == BOX_TALL ? TALL_ROW : BOX_UNLOCKS[size];
            for (int i = 0; i < count; i++) {
                float x = sx(at[0] + UNLOCK_X + i % perRow * UNLOCK_STEP);
                float y = sy(at[1] + TECH_ICON_Y + i / perRow * UNLOCK_STEP + TECH_ICON_SIZE);
                // Картинки — из цивилопедии, как в оригинале: у юнита одна, у постройки своя на эпоху
                // (по эпохе игрока) либо на культурную группу — тогда берётся первая.
                int unlock = unlocks[i];
                String unitId = unlock >= 0 ? map.unitTypes().get(unlock).id() : null;
                String key = unlock >= 0 ? unitPediaKeys.get(unitId)
                        : techBuildings.get(def.id()).get(-1 - unlock);
                Optional<Texture>[] icons = key == null ? null : pediaSmall(key);
                Optional<Texture> icon = icons == null || icons.length == 0 ? Optional.empty()
                        : icons[icons.length == ERAS.length ? playerEra : 0];
                if (icon.isPresent()) {
                    batch.draw(icon.get(), x, y, iconSize, iconSize);
                } else if (unitId != null) {
                    // Без записи в цивилопедии у юнита остаётся значок с карты.
                    units.drawIcon(batch, font, unitId, x, y, iconSize, owner);
                }
            }
            if (def.optional()) {
                optionalSign.ifPresent(texture -> batch.draw(texture, sx(at[0] + box[2] - 14),
                         sy(at[1] - 6 + OPTIONAL_SIGN[3]), OPTIONAL_SIGN[2] * scale, OPTIONAL_SIGN[3] * scale,
                        OPTIONAL_SIGN[0], OPTIONAL_SIGN[1], OPTIONAL_SIGN[2], OPTIONAL_SIGN[3], false, false));
            }
        }
        for (int side = 0; side < 2; side++) {
            if (side == 0 ? era == 0 : era == ERAS.length - 1) {
                continue;
            }
            int x = side == 0 ? NAV_PREVIOUS_X : NAV_NEXT_X;
            int arrowX = side == 0 ? x - NAV_ARROW_W + 2 : x + NAV_W - 2;
            int state = inside(fx, fy, Math.min(x, arrowX), NAV_Y, NAV_W + NAV_ARROW_W, NAV_H) ? 1 : 0;
            int arrow = side;
            nav.ifPresent(texture -> {
                batch.draw(texture, sx(x), sy(NAV_Y + NAV_H), NAV_W * scale, NAV_H * scale,
                        1, 1 + state * (NAV_H + 1), NAV_W, NAV_H, false, false);
                batch.draw(texture, sx(arrowX), sy(NAV_Y + (NAV_H + NAV_ARROW_H) / 2f), NAV_ARROW_W * scale,
                        NAV_ARROW_H * scale, 1 + arrow * (NAV_ARROW_W + 1), NAV_ARROW_SHEET_Y, NAV_ARROW_W, NAV_ARROW_H,
                        false, false);
            });
             text(smallFont, batch, "To " + ERAS[era + (side == 0 ? -1 : 1)], x, NAV_Y + 10, NAV_W, Align.center,
                    Color.BLACK);
        }
        font.getData().setScale(1.6f);
         text(font, batch, ERAS[era], NAV_PREVIOUS_X + NAV_W, NAV_Y + 3, NAV_NEXT_X - NAV_PREVIOUS_X - NAV_W, Align.center,
                Color.BLACK);
        font.getData().setScale(1);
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
        techIcons.values().forEach(texture -> texture.ifPresent(Texture::dispose));
        exit.ifPresent(Texture::dispose);
        nav.ifPresent(Texture::dispose);
        optionalSign.ifPresent(Texture::dispose);
        disposePediaSmall();
        icons.ifPresent(Texture::dispose);
        tabs.ifPresent(Texture::dispose);
        signs.ifPresent(Texture::dispose);
        speech.ifPresent(Texture::dispose);
        resources.ifPresent(Texture::dispose);
        meter.ifPresent(Texture::dispose);
        arrow.ifPresent(Texture::dispose);
        foreign.dispose();
        for (Optional<Texture> texture : portraits) {
            texture.ifPresent(Texture::dispose);
        }
    }
}
