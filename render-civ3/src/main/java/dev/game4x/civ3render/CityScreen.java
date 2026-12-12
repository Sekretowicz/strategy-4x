package dev.game4x.civ3render;

import dev.game4x.rendercommon.UnitNames;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.mechanics.CityRules;
import dev.game4x.core.view.MapSnapshot;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Экран города Civ3: пергаментная рамка {@code Art/city screen/background.pcx} (1024×768) с окном,
 * в котором видна карта округи. Раскладка снята со снимков оригинала: вверху имя города, в окне
 * с картой внизу — головы жителей; под окном слева список построек и роскошь, посередине полосы
 * производства, еды и торговли, ящик еды, гарнизон, справа кнопка производства
 * ({@code ProdButton.pcx}) и ящик щитов. Щелчок по кнопке открывает справа поверх карты список
 * того, что город может строить ({@code ProductionQueueBox.pcx}).
 *
 * <p>Рамка рисуется в своей ширине и не растягивается: лист цельный, пергамент и полосы в нём
 * запечены. По высоте она занимает всё окно — верхняя полоса у верха, нижняя панель у низа, окну
 * с картой достаётся вся высота между ними. Рамка стоит посередине окна; поле слева от неё
 * занимает плашка — список городов владельца карточками: имя и размер, сетка чисел города
 * со значками и что город строит (значок, название, срок). Щелчок по производству открывает
 * список производства этого города, по остальной строке — сам город. Города
 * листают и стрелки по бокам от имени ({@code cityMgmtButtons.pcx}). В узком окне плашки нет,
 * в маленьком — всё ужимается.
 *
 * <p>Все координаты ниже — в пикселях рамки, от её левого верхнего угла; всё, что ниже
 * {@link #ANCHOR_Y}, прибито к низу окна (см. {@link #sy}).
 */
public final class CityScreen implements Disposable {

    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    /** Окно в рамке, сквозь которое видна карта. */
    private static final int WINDOW_TOP = 92;
    private static final int WINDOW_BOTTOM = 508;
    /** Всё, что в рамке ниже этой строки, прибито к низу окна: карта, головы, список, нижняя панель. */
    private static final int ANCHOR_Y = 120;
    /** С такой высоты окна в пикселях рамка рисуется вдвое крупнее. */
    private static final int DOUBLE_HEIGHT = 2 * 1080;
    /**
     * Стрелки «предыдущий город» и «следующий» по бокам от имени: места в рамке и клетки листа
     * {@code cityMgmtButtons.pcx} — столбцы «влево», «вправо», строки — обычная, под курсором, нажатая.
     */
    private static final int[] ARROW_X = {368, 608};
    private static final int ARROW_Y = 21;
    private static final int ARROW_W = 42;
    private static final int ARROW_H = 47;
    private static final int ARROW_STEP_X = 43;
    private static final int ARROW_STEP_Y = 48;
    /**
     * Плашка городов слева от рамки занимает всё левое поле; уже {@link #LIST_MIN} её нет. Город в
     * ней — карточка: сверху имя и размер, слева сетка «значок и число» в два столбца
     * ({@link #LIST_CELLS} ячейки), справа производство — значок, название и срок.
     */
    private static final int LIST_MIN = 220;
    private static final int LIST_BUILD_W = 132;
    private static final int LIST_PAD = 8;
    /** Карточки: верх первой — под шапкой, вровень с окном карты; шаг и высота; отступ карточки от краёв плашки. */
    private static final int LIST_FIRST_ROW = 98;
    private static final int LIST_ROW = 64;
    private static final int LIST_CARD_H = 60;
    private static final int LIST_CARD_INSET = 4;
    private static final int LIST_ICON = 32;
    /** Сетка чисел в карточке: верх от верха карточки, шаг строк, столбцов, высота значка. */
    private static final int LIST_GRID_Y = 23;
    private static final int LIST_GRID_ROW = 17;
    private static final int LIST_GRID_COLUMNS = 2;
    private static final int LIST_GRID_ICON = 14;
    /**
     * Ячейки сетки по порядку: еда (съедено.излишек), щиты (произведено.потери); наука, торговля
     * (остаток.коррупция) — одиночные значки в левом столбце, парные в правом. У парных чисел два значка внахлёст, на них отведено это место.
     */
    private static final int LIST_CELLS = 4;
    private static final int LIST_GRID_ICONS_W = 26;
    /** Список производства, открытый из строки плашки: отступ от её края и на сколько он выше строки. */
    private static final int LIST_CHOOSER_X = 4;
    private static final int LIST_CHOOSER_ABOVE = 60;
    /** Крестик закрытия: место в рамке и вырезка в листе. */
    private static final int CLOSE_X = 955;
    private static final int CLOSE_Y = 16;
    private static final int CLOSE_W = 37;
    private static final int CLOSE_H = 44;
    private static final int HEAD = 50;
    /** Вырезки значков в листе {@code CityIcons.pcx}: x, y, ширина, высота. */
    /** Доля торговли на развлечения — весёлое лицо, как в оригинале (бокал из того же листа там не используется). */
    private static final int[] LUXURY = {382, 9, 13, 15};
    private static final int[] SCIENCE = {39, 3, 16, 28};
    private static final int[] COMMERCE = {66, 4, 25, 24};
    private static final int[] SHIELD = {132, 9, 16, 18};
    private static final int[] FOOD = {192, 8, 20, 19};
    /** Пустые места в ящиках щитов и еды: бледные щит и хлеб. */
    private static final int[] EMPTY_SHIELD = {256, 10, 15, 16};
    private static final int[] EMPTY_FOOD = {285, 9, 19, 17};
    /** Сундук — казна державы в шапке списка городов. */
    private static final int[] CHEST = {746, 3, 29, 27};
    /** Красные щит и монеты — потери щитов и коррупция; в списке городов. */
    private static final int[] WASTE = {163, 9, 16, 18};
    private static final int[] CORRUPTION = {97, 4, 25, 24};
    /** Кнопка производства: место в рамке; в листе три состояния по {@link #BUTTON_W} в ряд. */
    private static final int BUTTON_X = 904;
    private static final int BUTTON_Y = 512;
    private static final int BUTTON_W = 116;
    private static final int BUTTON_H = 95;
    /** Кнопки на стрелке производства, как в оригинале: наместник города и ускорение производства. */
    public static final int NO_ACTION = -1;
    public static final int ACTION_GOVERNOR = 0;
    public static final int ACTION_HURRY = 1;
    /** Места и размер кнопок — те, что подписаны в самих листах оригинала: 28×28 от (835, 520) и (860, 520). */
    private static final int[] ACTION_X = {835, 860};
    private static final int ACTION_Y = 520;
    private static final int ACTION_SIZE = 28;
    /** Кнопка в листе: 28×28, состояния через 29 точек. */
    private static final int ACTION_CELL = 28;
    private static final int ACTION_PITCH = 29;
    /**
     * Шкала культуры в шапке: рамка запечена в листе рамки, заливку — долю культуры от порога
     * следующего расширения границ — рисует код. Место заливки внутри рамки: x, y, ширина, высота.
     */
    private static final int[] CULTURE_BAR = {719, 37, 107, 16};
    private static final Color CULTURE_FILL = new Color(222 / 255f, 198 / 255f, 82 / 255f, 1);
    /** Жителей в городе единичного размера: население — эта величина на сумму 1..размер, как в оригинале. */
    private static final int POPULATION_UNIT = 10_000;
    /** Верх ряда голов жителей. */
    private static final int HEADS_Y = 432;
    /** Промежуток между кучками голов разного настроения. */
    private static final int HEAD_GAP = 14;
    /** Клетка листа значков роскоши. */
    private static final int LUXURY_CELL = 22;
    /**
     * Стратегические ресурсы в шапке слева: значки из {@code resources.pcx} (клетка листа и сколько их
     * в строке) в родном размере в ряд, под каждым — число источников в сети города. Рисунок занимает
     * середину клетки, поэтому клетки идут внахлёст: левый край ряда, верх, шаг, верх числа и сколько
     * значков помещается до стрелки.
     */
    private static final int RESOURCE_CELL = 50;
    private static final int RESOURCE_COLUMNS = 6;
    private static final int STRATEGIC_X = 6;
    private static final int STRATEGIC_Y = 20;
    private static final int STRATEGIC_STEP = 36;
    private static final int STRATEGIC_COUNT_Y = 66;
    private static final int STRATEGIC_MAX = 9;
    /**
     * Гарнизон: шаг значков, сколько их в ряду, верх значка. Слева от значка полоска здоровья — деление
     * на очко, высотой не больше {@link #GARRISON_BAR_H}; над ней огонёк движения, тот же, что у
     * юнитов на карте ({@link Civ3UnitRenderer#drawLed}).
     */
    private static final int GARRISON_X = 295;
    private static final int GARRISON_Y = 734;
    private static final int GARRISON_STEP = 38;
    private static final int GARRISON_SLOTS = 13;
    private static final int GARRISON_BAR_H = 20;
    private static final int GARRISON_HP_STEP = 5;
    /**
     * Ящик щитов под кнопкой производства и ящик еды: левый верхний угол, ширина и высота. Оба идут
     * до низа рамки и заняты целиком, сколько бы мест в них ни было.
     */
    private static final int SHIELD_BOX_X = 905;
    private static final int SHIELD_BOX_Y = 628;
    private static final int SHIELD_BOX_W = 110;
    private static final int SHIELD_BOX_H = 132;
    private static final int FOOD_BOX_X = 800;
    private static final int FOOD_BOX_Y = 580;
    private static final int FOOD_BOX_W = 72;
    private static final int FOOD_BOX_H = 176;
    /** Рядов в полном ящике: цена и порог роста в Civ3 кратны десяти, столбцов — десятая доля мест. */
    private static final int BOX_ROWS = 10;
    /** Список производства: место в рамке (справа поверх окна с картой), первая строка и шаг строк. */
    private static final int CHOOSER_X = 814;
    private static final int CHOOSER_Y = 129;
    private static final int CHOOSER_W = 203;
    private static final int CHOOSER_H = 360;
    private static final int CHOOSER_FIRST_ROW = 62;
    private static final int CHOOSER_ROW = 41;
    /** Больше строк в список не помещается; прокрутки у него пока нет. */
    private static final int CHOOSER_MAX_ROWS = 7;
    /** Список построек города слева внизу: первая строка, шаг и сколько строк помещается; дальше — колесом. */
    private static final int IMPROVEMENTS_Y = 530;
    private static final int IMPROVEMENT_ROW = 32;
    private static final int IMPROVEMENT_ROWS = 7;
    /** Полоса прокрутки списка построек: левый край и ширина. */
    private static final int IMPROVEMENT_BAR_X = 146;
    private static final int IMPROVEMENT_BAR_W = 6;
    /** Мелкие значки в строке постройки: содержание (красная монета), культура (нота), довольный житель. */
    private static final int[] UPKEEP = {536, 10, 15, 15};
    private static final int[] NOTE = {567, 8, 14, 16};
    private static final int[] HAPPY = {599, 9, 13, 15};
    private static final Color BAR_TRACK = new Color(0.62f, 0.52f, 0.36f, 0.35f);
    private static final Color BAR_THUMB = new Color(0.45f, 0.36f, 0.24f, 0.9f);
    private static final Color ROW_HOVER = new Color(0.80f, 0.66f, 0.38f, 0.8f);
    private static final Color ROW_CURRENT = new Color(0.80f, 0.70f, 0.45f, 0.45f);
    private static final Color CELL = new Color(0.62f, 0.52f, 0.36f, 0.55f);
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);
    /** Производство в списке городов — синим, как у внутреннего советника. */
    private static final Color BUILD_INK = new Color(0.10f, 0.20f, 0.60f, 1);
    /** Карточка города в списке: светлая подложка и кайма. */
    private static final Color CARD = new Color(1f, 0.98f, 0.90f, 0.45f);
    private static final Color CARD_EDGE = new Color(0.55f, 0.45f, 0.30f, 0.8f);
    private static final Color PAPER = new Color(0.93f, 0.87f, 0.72f, 1);
    private static final Color SEAM_DARK = new Color(0.42f, 0.33f, 0.20f, 1);
    private static final Color SEAM_LIGHT = new Color(0.98f, 0.94f, 0.82f, 1);

    private final Optional<Texture> background;
    private final Optional<Texture> icons;
    private final CitizenHeads heads;
    /** Житель, над чьей головой стоит курсор: номер в ряду лиц или -1. */
    private int citizenHover = -1;
    private final GlyphLayout hintLayout = new GlyphLayout();
    private static final String[] MOOD_NAMES = {"Happy citizen", "Content citizen", "Unhappy citizen", "Entertainer",
            "Resisting citizen"};
    private final Optional<Texture> close;
    private final Optional<Texture> button;
    private final Optional<Texture> queueBox;
    private final Optional<Texture> arrows;
    /** Пергамент плашки городов — лист всплывающих окон, кладётся повторами. */
    private final Optional<Texture> paper;
    /** Кнопки на стрелке производства: наместник и ускорение; в листе три состояния в ряд. */
    private final Optional<Texture> governButton;
    private final Optional<Texture> hurryButton;
    /** Значки видов роскоши: в ряд, в порядке видов роскоши в правилах. */
    private final Optional<Texture> luxuryIcons;
    /** Значки ресурсов и номер значка в листе по id ресурса. */
    private final Optional<Texture> resources;
    private Map<String, Integer> resourceIcons = Map.of();
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private final int[] area = new int[CityRules.MAX_WORK_AREA];
    /** Город, для которого открыт список производства, или {@link MapSnapshot#NONE}. */
    private int chooserCity = MapSnapshot.NONE;
    /** Сколько первых строк списка производства прокручено вверх. */
    private int chooserScroll;
    /** Строка плашки городов, из которой открыт список производства; -1 — он открыт кнопкой в рамке. */
    private int chooserRow = -1;

    /** Сколько первых построек города прокручено вверх и для какого города это число. */
    private int improvementScroll;
    private int improvementCity = MapSnapshot.NONE;
    /** Значки построек; без них постройки идут одними подписями. */
    private BuildingIcons buildingIcons;

    /**
     * Раскладка под окно, считается в {@link #layout}: масштаб, высота окна в пикселях, левый край
     * рамки и плашки городов и её ширина (ноль — плашки нет), на сколько окно выше рамки — всё,
     * кроме высоты окна, в пикселях рамки.
     */
    private float scale = 1;
    private float screenH = HEIGHT;
    private float frameX;
    private float listX;
    private float listW;
    private float drop;
    /** Сколько первых городов владельца прокручено в плашке вверх. */
    private int listScroll;

    public CityScreen(Optional<Civ3Install> civ3, BitmapFont font, BitmapFont smallFont, CitizenHeads heads) {
        this.smallFont = smallFont;
        this.background = load(civ3, "Art/city screen/background.pcx");
        this.icons = load(civ3, "Art/city screen/CityIcons.pcx");
        this.heads = heads;
        this.close = load(civ3, "Art/city screen/XandView.pcx");
        this.button = load(civ3, "Art/city screen/ProdButton.pcx");
        this.queueBox = load(civ3, "Art/city screen/ProductionQueueBox.pcx");
        this.arrows = load(civ3, "Art/city screen/cityMgmtButtons.pcx");
        this.paper = load(civ3, "Art/PopUpandMenuBackground.pcx");
        this.governButton = load(civ3, "Art/city screen/govern.pcx");
        this.hurryButton = load(civ3, "Art/city screen/HurryButton.pcx");
        this.luxuryIcons = load(civ3, "Art/city screen/luxuryicons_small.pcx");
        this.resources = load(civ3, "Art/resources.pcx");
        this.font = font;
    }

    public void setBuildingIcons(BuildingIcons icons) {
        buildingIcons = icons;
    }

    /** @param icons номер значка в листе {@code resources.pcx} по id ресурса */
    public void setResourceIcons(Map<String, Integer> icons) {
        resourceIcons = icons;
    }

    /**
     * Строки списка производства нумеруются подряд: сначала типы юнитов, за ними постройки — номер
     * постройки плюс число типов юнитов.
     */
    private static int items(MapSnapshot map) {
        return map.unitTypes().size() + map.buildings().size();
    }

    /** Может ли город строить то, что стоит в строке списка. */
    private static boolean offered(MapSnapshot map, int city, int item) {
        int units = map.unitTypes().size();
        return item < units ? map.cityCanBuild(city, item) : map.cityCanConstruct(city, item - units);
    }

    /** Строка списка с тем, что город строит сейчас, или {@link MapSnapshot#NONE}. */
    private static int current(MapSnapshot map, int city) {
        int construction = map.cityConstruction(city);
        return construction == MapSnapshot.NONE ? map.cityBuild(city) : map.unitTypes().size() + construction;
    }

    /** Значок постройки по правилам её владельца; без значка — ничего. */
    private void buildingIcon(SpriteBatch batch, MapSnapshot map, int city, int building, float x, float yFromTop,
                              float size) {
        if (buildingIcons != null) {
            int owner = map.cityOwner(city);
            buildingIcons.draw(batch, map.buildings().get(building).id(), map.playerEra(owner), heads.culture(owner),
                    sx(x), sy(yFromTop + size), size * scale);
        }
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли рамка экрана города; без неё город открывается прямо на карте, без этого экрана. */
    public boolean available() {
        return background.isPresent() && icons.isPresent();
    }

    /** Пересчитывает раскладку под размер окна; вызывать перед остальными методами кадра. */
    public void layout(int screenWidth, int screenHeight) {
        scale = screenHeight >= DOUBLE_HEIGHT ? 2
                : Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        screenH = screenHeight;
        frameX = Math.max(0, screenWidth / scale - WIDTH) / 2;
        listW = frameX < LIST_MIN ? 0 : frameX;
        listX = 0;
        drop = Math.max(0, screenHeight / scale - HEIGHT);
    }

    /** Экранная координата X точки рамки. */
    private float sx(float x) {
        return (frameX + x) * scale;
    }

    /**
     * Экранная координата Y (от нижнего края окна) точки рамки, заданной от её верха: верхняя полоса
     * прибита к верху окна, всё, что ниже {@link #ANCHOR_Y}, — к низу.
     */
    private float sy(float yFromTop) {
        return screenH - (yFromTop >= ANCHOR_Y ? yFromTop + drop : yFromTop) * scale;
    }

    /** Середина окна с картой на экране: сюда камера ставит город. */
    public float windowCenterX() {
        return sx(WIDTH / 2f);
    }

    public float windowCenterY() {
        return screenH - (WINDOW_TOP + WINDOW_BOTTOM + drop) / 2f * scale;
    }

    /** Попадает ли точка экрана ({@code yDown} — от верхнего края) в окно с картой. */
    public boolean insideWindow(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        return x >= sx(0) && x < sx(WIDTH) && y <= screenH - WINDOW_TOP * scale && y > sy(WINDOW_BOTTOM);
    }

    /** Стрелка под точкой экрана: -1 — «предыдущий город», 1 — «следующий», 0 — мимо. */
    public int arrowAt(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        for (int arrow = 0; arrow < ARROW_X.length; arrow++) {
            if (x >= sx(ARROW_X[arrow]) && x < sx(ARROW_X[arrow] + ARROW_W) && y <= sy(ARROW_Y)
                    && y > sy(ARROW_Y + ARROW_H)) {
                return arrow == 0 ? -1 : 1;
            }
        }
        return 0;
    }

    /** Сколько городов у владельца этого города. */
    private static int siblings(MapSnapshot map, int city) {
        int count = 0;
        for (int other = 0; other < map.cityCount(); other++) {
            count += map.cityOwner(other) == map.cityOwner(city) ? 1 : 0;
        }
        return count;
    }

    /** Соседний по номеру город того же владельца, по кругу: {@code step} — 1 вперёд, -1 назад. */
    public static int neighborCity(MapSnapshot map, int city, int step) {
        int count = map.cityCount();
        for (int other = Math.floorMod(city + step, count); other != city; other = Math.floorMod(other + step, count)) {
            if (map.cityOwner(other) == map.cityOwner(city)) {
                return other;
            }
        }
        return city;
    }

    /** Сколько строк помещается в плашку городов. */
    private int listRows() {
        return Math.max(1, (int) (HEIGHT + drop - LIST_FIRST_ROW - 8) / LIST_ROW);
    }

    /** Сдвигает список городов ровно настолько, чтобы открытый город был виден. */
    private void keepListed(MapSnapshot map, int city) {
        int index = 0;
        for (int other = 0; other < city; other++) {
            index += map.cityOwner(other) == map.cityOwner(city) ? 1 : 0;
        }
        int rows = listRows();
        listScroll = Math.max(index - rows + 1, Math.min(listScroll, index));
    }

    /** Город в строке плашки под точкой экрана или {@link MapSnapshot#NONE}; {@code city} — открытый город. */
    public int listCityAt(int x, int yDown, int screenHeight, MapSnapshot map, int city) {
        float ux = x / scale;
        float uy = yDown / scale;
        if (listW == 0 || ux < listX || ux >= listX + listW || uy < LIST_FIRST_ROW) {
            return MapSnapshot.NONE;
        }
        keepListed(map, city);
        int row = (int) (uy - LIST_FIRST_ROW) / LIST_ROW + listScroll;
        if (row >= listScroll + listRows()) {
            return MapSnapshot.NONE;
        }
        for (int other = 0; other < map.cityCount(); other++) {
            if (map.cityOwner(other) == map.cityOwner(city) && row-- == 0) {
                return other;
            }
        }
        return MapSnapshot.NONE;
    }

    /** Попадает ли точка экрана в столбец производства плашки городов. */
    public boolean listProductionAt(int x) {
        float ux = x / scale;
        return listW > 0 && ux >= listX + listW - LIST_CARD_INSET - LIST_PAD - LIST_BUILD_W && ux < listX + listW;
    }

    public boolean closeHit(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        return x >= sx(CLOSE_X) && x < sx(CLOSE_X + CLOSE_W) && y <= sy(CLOSE_Y) && y > sy(CLOSE_Y + CLOSE_H);
    }

    /** Попадает ли точка экрана в кнопку производства. */
    public boolean productionHit(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        return x >= sx(BUTTON_X) && x < sx(BUTTON_X + BUTTON_W) && y <= sy(BUTTON_Y) && y > sy(BUTTON_Y + BUTTON_H);
    }

    /** Кнопка на стрелке производства под точкой экрана ({@code ACTION_*}) или {@link #NO_ACTION}. */
    public int actionAt(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        for (int action = 0; action < ACTION_X.length; action++) {
            if (x >= sx(ACTION_X[action]) && x < sx(ACTION_X[action] + ACTION_SIZE) && y <= sy(ACTION_Y)
                    && y > sy(ACTION_Y + ACTION_SIZE)) {
                return action;
            }
        }
        return NO_ACTION;
    }

    /** На сколько голова жителя сдвинута от предыдущей: чем больше город, тем теснее. */
    private static float headStep(int population) {
        return Math.min(HEAD - 5, (WIDTH - 2f * HEAD - 3 * HEAD_GAP) / Math.max(1, population));
    }

    /** Левый край головы жителя: головы идут кучками по настроению, между кучками — промежуток. */
    private static float headX(MapSnapshot map, int city, int citizen) {
        int population = map.cityPopulation(city);
        float step = headStep(population);
        float width = HEAD + step * (population - 1)
                + HEAD_GAP * CitizenHeads.gapsBefore(map, city, population - 1);
        return (WIDTH - width) / 2 + citizen * step + HEAD_GAP * CitizenHeads.gapsBefore(map, city, citizen);
    }

    /** Над чьей головой курсор: над ней появится табличка с настроением и национальностью жителя. */
    public void hoverCitizen(int citizen) {
        citizenHover = citizen;
    }

    /**
     * Табличка над головой жителя под курсором, как в оригинале: настроение и в скобках держава, из
     * которой он родом, — «Unhappy citizen (Japan)».
     */
    private void drawCitizenHint(ShapeRenderer shapes, SpriteBatch batch, MapSnapshot map, int city) {
        if (citizenHover < 0 || citizenHover >= map.cityPopulation(city)) {
            return;
        }
        int nation = map.citizenNation(city, citizenHover);
        String text = MOOD_NAMES[moodName(CitizenHeads.mood(map, city, citizenHover))] + " (" + map.playerName(nation)
                + ")";
        hintLayout.setText(smallFont, text);
        float pad = 4 * scale;
        float width = hintLayout.width + 2 * pad;
        float height = hintLayout.height + 2 * pad;
        float x = Math.max(sx(0), Math.min(sx(WIDTH) - width, sx(headX(map, city, citizenHover) + HEAD / 2f) - width / 2));
        float y = sy(HEADS_Y) + 2 * scale;
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.75f);
        shapes.rect(x, y, width, height);
        shapes.end();
        batch.begin();
        smallFont.setColor(Color.WHITE);
        smallFont.draw(batch, hintLayout, x + pad, y + pad + hintLayout.height);
        batch.end();
    }

    /** Номер подписи настроения: счастлив, доволен, недоволен, развлекатель. */
    private static int moodName(int mood) {
        return mood == CitizenHeads.HAPPY ? 0 : mood == CitizenHeads.CONTENT ? 1 : mood == CitizenHeads.UNHAPPY ? 2
                : mood == CitizenHeads.RESISTER ? 4 : 3;
    }

    /** Житель города, по чьей голове пришёлся щелчок: номер слева направо или -1. */
    public int citizenAt(int x, int yDown, int screenHeight, MapSnapshot map, int city) {
        float y = screenHeight - yDown;
        int population = map.cityPopulation(city);
        if (y > sy(HEADS_Y) || y <= sy(HEADS_Y + HEAD)) {
            return -1;
        }
        // Головы стоят внахлёст, правая поверх левой: ищем справа.
        for (int citizen = population - 1; citizen >= 0; citizen--) {
            float left = headX(map, city, citizen);
            if (x >= sx(left) && x < sx(left + HEAD)) {
                return citizen;
            }
        }
        return -1;
    }

    /** Открывает список производства города кнопкой в рамке: он встаёт на своё место справа над кнопкой. */
    public void openChooser(int city) {
        chooserScroll = 0;
        chooserCity = city;
        chooserRow = -1;
    }

    /**
     * Открывает список производства города из его строки в плашке городов: список встаёт у края
     * плашки рядом со строкой. {@code shown} — город, открытый на экране.
     */
    public void openListChooser(MapSnapshot map, int city, int shown) {
        keepListed(map, shown);
        int index = 0;
        for (int other = 0; other < city; other++) {
            index += map.cityOwner(other) == map.cityOwner(city) ? 1 : 0;
        }
        chooserScroll = 0;
        chooserCity = city;
        chooserRow = Math.max(0, index - listScroll);
    }

    /** Прокручивает список производства на {@code rows} строк: он длиннее, чем помещается в рамку. */
    public void scrollChooser(int rows, MapSnapshot map, int city) {
        if (!chooserOpen()) {
            // Список закрыт — колесо листает постройки города.
            int owned = 0;
            for (int building = 0; building < map.buildings().size(); building++) {
                owned += map.cityHasBuilding(city, building) ? 1 : 0;
            }
            improvementScroll = Math.max(0, Math.min(Math.max(0, owned - IMPROVEMENT_ROWS), improvementScroll + rows));
            return;
        }
        int count = 0;
        for (int item = 0; item < items(map); item++) {
            count += offered(map, chooserCity, item) ? 1 : 0;
        }
        chooserScroll = Math.max(0, Math.min(Math.max(0, count - CHOOSER_MAX_ROWS), chooserScroll + rows));
    }

    public void closeChooser() {
        chooserCity = MapSnapshot.NONE;
        chooserRow = -1;
    }

    /** Открыт ли список производства. */
    public boolean chooserOpen() {
        return chooserCity != MapSnapshot.NONE;
    }

    /** Город, чьё производство выбирают в открытом списке, или {@link MapSnapshot#NONE}. */
    public int chooserCity() {
        return chooserCity;
    }

    /** Левый край списка производства в пикселях рамки. */
    private float chooserX() {
        return chooserRow < 0 ? CHOOSER_X : LIST_CHOOSER_X;
    }

    /** Верх списка производства от верха окна: у кнопки он прибит к низу, у строки плашки — рядом с ней. */
    private float chooserTop() {
        if (chooserRow < 0) {
            return CHOOSER_Y + drop;
        }
        float top = LIST_FIRST_ROW + chooserRow * LIST_ROW - LIST_CHOOSER_ABOVE;
        return Math.max(WINDOW_TOP + 4, Math.min(top, HEIGHT + drop - CHOOSER_H - 4));
    }

    /**
     * Что стоит в строке списка под точкой экрана: номер типа юнита, а у постройки — её номер плюс
     * число типов юнитов; {@link MapSnapshot#NONE} — ничего.
     */
    public int chooserTypeAt(int x, int yDown, int screenHeight, MapSnapshot map) {
        if (!chooserOpen()) {
            return MapSnapshot.NONE;
        }
        float ux = x / scale - frameX;
        float uy = yDown / scale;
        if (ux < chooserX() || ux >= chooserX() + CHOOSER_W) {
            return MapSnapshot.NONE;
        }
        int row = 0;
        int skipped = 0;
        for (int type = 0; type < items(map) && row < CHOOSER_MAX_ROWS; type++) {
            if (!offered(map, chooserCity, type) || skipped++ < chooserScroll) {
                continue;
            }
            float top = chooserTop() + CHOOSER_FIRST_ROW + row * CHOOSER_ROW;
            if (uy >= top && uy < top + CHOOSER_ROW) {
                return type;
            }
            row++;
        }
        return MapSnapshot.NONE;
    }

    /**
     * Рамка и всё, что на ней; карта округи к этому времени уже нарисована и видна сквозь окно.
     *
     * @param units           рисует значки юнитов
     * @param closeState      состояние крестика: 0 — обычный, 1 — под курсором, 2 — нажат
     * @param productionHover курсор над кнопкой производства
     * @param chooserHover    тип юнита в строке списка под курсором или {@link MapSnapshot#NONE}
     */
    public void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, MapSnapshot map,
              int city, Civ3UnitRenderer units, Color ownerColor, int closeState, boolean productionHover,
              int chooserHover, int actionHover) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);

        // В очень широком окне по бокам от плашки городов и рамки — чёрные поля, как в оригинале.
        Gdx.gl.glDisable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(0, 0, listW > 0 ? 0 : sx(0), screenHeight);
        shapes.rect(sx(WIDTH), 0, screenWidth - sx(WIDTH), screenHeight);
        shapes.rect(0, 0, screenWidth, sy(HEIGHT));
        shapes.end();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        int population = map.cityPopulation(city);
        int working = 0;
        for (int i = 0, n = map.cityWorkArea(city, area); i < n; i++) {
            working += map.tileWorker(area[i]) == city ? 1 : 0;
        }
        int food = map.cityFood(city);
        int surplus = map.cityFoodSurplus(city);
        int foodStock = map.cityFoodStock(city);
        int foodBox = map.cityGrowthFood(city);
        int shields = map.cityShields(city);
        int commerce = map.cityCommerce(city);
        int build = map.cityBuild(city);
        int construction = map.cityConstruction(city);
        int cost = Math.max(0, map.cityBuildCost(city));
        int shieldStock = map.cityShieldStock(city);

        batch.begin();
        batch.setColor(Color.WHITE);
        // Лист рамки тремя полосами: верх у верха окна, низ у низа, между ними прозрачное окно на карту.
        Texture frame = background.get();
        float windowTop = screenH - ANCHOR_Y * scale;
        batch.draw(frame, sx(0), windowTop, WIDTH * scale, ANCHOR_Y * scale, 0, 0, WIDTH, ANCHOR_Y, false, false);
        batch.draw(frame, sx(0), sy(WINDOW_BOTTOM), WIDTH * scale, windowTop - sy(WINDOW_BOTTOM), 0, ANCHOR_Y, WIDTH,
                WINDOW_BOTTOM - ANCHOR_Y, false, false);
        batch.draw(frame, sx(0), sy(HEIGHT), WIDTH * scale, (HEIGHT - WINDOW_BOTTOM) * scale, 0, WINDOW_BOTTOM, WIDTH,
                HEIGHT - WINDOW_BOTTOM, false, false);
        batch.end();
        if (listW > 0) {
            drawCityList(shapes, batch, map, city, units, ownerColor);
        }

        shapes.begin(ShapeRenderer.ShapeType.Filled);
        // Шкала культуры: доля накопленного от порога следующего расширения границ, как у советника.
        int culture = map.cityCulture(city);
        int nextBorder = map.cityNextBorderCulture(city);
        if (nextBorder > 0) {
            float filled = Math.min(1f, culture / (float) nextBorder);
            shapes.setColor(CULTURE_FILL);
            shapes.rect(sx(CULTURE_BAR[0]), sy(CULTURE_BAR[1] + CULTURE_BAR[3]), CULTURE_BAR[2] * filled * scale,
                    CULTURE_BAR[3] * scale);
        }
        // Полоски здоровья гарнизона: тёмная подложка во всю высоту, деления — по очку, цвет — по доле.
        int garrisonSlot = 0;
        for (int unit = map.firstUnitAt(map.cityTile(city)); unit != MapSnapshot.NONE && garrisonSlot < GARRISON_SLOTS;
                unit = map.nextUnit(unit)) {
            int full = map.unitMaxHitPoints(unit);
            int left = map.unitHitPoints(unit);
            float barX = GARRISON_X + garrisonSlot++ * GARRISON_STEP + 1;
            if (full <= 0) {
                // У гражданского юнита здоровья нет: только огонёк.
                continue;
            }
            float step = Math.min(GARRISON_HP_STEP, GARRISON_BAR_H / (float) full);
            float barBottom = GARRISON_Y + 31;
            shapes.setColor(0, 0, 0, 0.8f);
            shapes.rect(sx(barX), sy(barBottom + 1), 4 * scale, (full * step + 1) * scale);
            if (left * 3 > full * 2) {
                shapes.setColor(0.2f, 0.85f, 0.2f, 1);
            } else if (left * 3 > full) {
                shapes.setColor(0.95f, 0.85f, 0.15f, 1);
            } else {
                shapes.setColor(0.9f, 0.2f, 0.15f, 1);
            }
            for (int point = 0; point < left; point++) {
                shapes.rect(sx(barX + 1), sy(barBottom - point * step), 2 * scale, (step - 1) * scale);
            }
        }
        shapes.end();

        batch.begin();
        batch.setColor(Color.WHITE);
        close.ifPresent(texture -> batch.draw(texture, sx(CLOSE_X), sy(CLOSE_Y + CLOSE_H), CLOSE_W * scale,
                CLOSE_H * scale, closeState * CLOSE_W, 45, CLOSE_W, CLOSE_H, false, false));
        // Стрелки листают города владельца; у единственного города их нет.
        if (arrows.isPresent() && siblings(map, city) > 1) {
            int hovered = chooserOpen() ? 0 : arrowAt(Gdx.input.getX(), Gdx.input.getY(), screenHeight);
            boolean down = Gdx.input.isButtonPressed(com.badlogic.gdx.Input.Buttons.LEFT);
            for (int arrow = 0; arrow < ARROW_X.length; arrow++) {
                int state = hovered != (arrow == 0 ? -1 : 1) ? 0 : down ? 2 : 1;
                batch.draw(arrows.get(), sx(ARROW_X[arrow]), sy(ARROW_Y + ARROW_H), ARROW_W * scale, ARROW_H * scale,
                        1 + arrow * ARROW_STEP_X, 1 + state * ARROW_STEP_Y, ARROW_W, ARROW_H, false, false);
            }
        }

        // Верх: слева и справа — то, чего в игре ещё нет; посередине имя города и главное о нём.
        small(batch, "STRATEGIC RESOURCES", 17, 9, 270, Align.left, INK);
        // Значок на вид стратегического ресурса, дошедший до города, под ним — сколько источников в сети.
        int strategic = 0;
        for (int resource = 0; resource < map.resourceTypes().size() && strategic < STRATEGIC_MAX; resource++) {
            if (map.resourceTypes().get(resource).kind() != ResourceDef.Kind.STRATEGIC
                    || !map.cityHasResource(city, resource)) {
                continue;
            }
            float left = STRATEGIC_X + strategic++ * STRATEGIC_STEP;
            Integer cell = resourceIcons.get(map.resourceTypes().get(resource).id());
            if (resources.isPresent() && cell != null && cell >= 0
                    && (cell / RESOURCE_COLUMNS + 1) * RESOURCE_CELL <= resources.get().getHeight()) {
                batch.draw(resources.get(), sx(left), sy(STRATEGIC_Y + RESOURCE_CELL), RESOURCE_CELL * scale,
                        RESOURCE_CELL * scale, cell % RESOURCE_COLUMNS * RESOURCE_CELL,
                        cell / RESOURCE_COLUMNS * RESOURCE_CELL, RESOURCE_CELL, RESOURCE_CELL, false, false);
            } else {
                 small(batch, map.resourceTypes().get(resource).name(), left, STRATEGIC_Y + 18, RESOURCE_CELL,
                        Align.center, INK);
            }
             small(batch, String.valueOf(map.cityResourceCount(city, resource)), left, STRATEGIC_COUNT_Y,
                    RESOURCE_CELL, Align.center, INK);
        }
        int cultureGain = map.cityCultureGain(city);
        small(batch, "CULTURE", 713, 9, 60, Align.left, INK);
        small(batch, cultureGain + " per turn", 773, 9, 100, Align.left, INK);
        if (nextBorder > 0 && cultureGain > 0) {
             small(batch, "Expand in " + turns((nextBorder - culture + cultureGain - 1) / cultureGain), CULTURE_BAR[0],
                    CULTURE_BAR[1] + 2, CULTURE_BAR[2], Align.center, INK);
        }
        small(batch, "Total: " + culture + (nextBorder > 0 ? "/" + nextBorder : ""), 720, 61, 110, Align.left, INK);
        // Между стрелками, как в оригинале: имя, основание, под ними казна и форма правления,
        // население и дата. Календаря в игре нет — вместо дат номера ходов; основатель назван,
        // только если город с тех пор сменил владельца.
        int cityOwner = map.cityOwner(city);
        int founder = map.cityFounder(city);
        font.getData().setScale(1.35f);
        text(batch, map.cityName(city), 303, 6, 407, Align.center, INK);
        font.getData().setScale(1);
         small(batch, "Founded: Turn " + map.cityFoundedTurn(city)
                + (founder != cityOwner && founder < map.playerCount() ? " by " + map.playerName(founder) : ""),
                410, 33, 200, Align.center, FAINT_INK);
        small(batch, String.format(Locale.ROOT, "%,d GOLD", map.playerGold(cityOwner)), 425, 48, 95, Align.left, INK);
         small(batch, String.format(Locale.ROOT, "POP %,d", POPULATION_UNIT * population * (population + 1) / 2), 425,
                64, 95, Align.left, INK);
        int government = map.playerGovernment(cityOwner);
        if (government != MapSnapshot.NONE && government < map.governments().size()) {
             small(batch, map.governments().get(government).name().toUpperCase(Locale.ROOT), 524, 48, 90, Align.left,
                    INK);
        }
        small(batch, "TURN " + map.turn(), 524, 64, 90, Align.left, INK);

        // Головы жителей — внизу окна с картой: счастливые, довольные, недовольные, за ними
        // развлекатели; лица — эпохи владельца и культурной группы той державы, откуда житель родом;
        // мужчины и женщины через одного.
        if (heads.available()) {
            int owner = map.cityOwner(city);
            for (int citizen = 0; citizen < population; citizen++) {
                heads.draw(batch, map.citizenNation(city, citizen), map.playerEra(owner), citizen,
                        CitizenHeads.mood(map, city, citizen),
                        sx(headX(map, city, citizen)), sy(HEADS_Y + HEAD), HEAD * scale);
            }
        }
        if (map.cityDisorder(city)) {
            small(batch, "CIVIL DISORDER", 0, 420, WIDTH, Align.center, Color.FIREBRICK);
        } else if (map.cityCelebrating(city)) {
            small(batch, "WE LOVE THE KING DAY", 0, 420, WIDTH, Align.center, INK);
        }

        // Низ слева: постройки и роскошь — заголовки на своих местах, наполнять пока нечем.
        small(batch, "IMPROVEMENTS", 11, 515, 140, Align.left, INK);
        if (city != improvementCity) {
            improvementCity = city;
            improvementScroll = 0;
        }
        int listed = 0;
        int owned = 0;
        for (int building = 0; building < map.buildings().size(); building++) {
            if (!map.cityHasBuilding(city, building)) {
                continue;
            }
            if (owned++ >= improvementScroll && listed < IMPROVEMENT_ROWS) {
                // Строка как в оригинале: значок, имя, под ним красные монеты содержания; правее —
                // ноты культуры и довольные лица, по значку на единицу.
                float top = IMPROVEMENTS_Y + listed++ * IMPROVEMENT_ROW;
                var def = map.buildings().get(building);
                buildingIcon(batch, map, city, building, 3, top, IMPROVEMENT_ROW);
                small(batch, def.name(), 38, top + 1, 106, Align.left, INK);
                row(batch, UPKEEP, def.maintenance(), 38, top + 16, 50, 15);
                float notes = row(batch, NOTE, def.culture(), 90, top + 15, 34, 16);
                row(batch, HAPPY, def.happy(), notes + (def.culture() > 0 ? 2 : 0), top + 16, 144 - notes, 15);
            }
        }
        if (owned == 0) {
            small(batch, "none", 11, IMPROVEMENTS_Y + 6, 140, Align.left, FAINT_INK);
        }
        if (owned > IMPROVEMENT_ROWS) {
            // Полоса прокрутки: ползунок — видимая доля списка.
            float track = IMPROVEMENT_ROWS * IMPROVEMENT_ROW;
            float thumb = track * IMPROVEMENT_ROWS / owned;
            float offset = track * improvementScroll / owned;
            batch.end();
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(BAR_TRACK);
            shapes.rect(sx(IMPROVEMENT_BAR_X), sy(IMPROVEMENTS_Y + track), IMPROVEMENT_BAR_W * scale, track * scale);
            shapes.setColor(BAR_THUMB);
            shapes.rect(sx(IMPROVEMENT_BAR_X), sy(IMPROVEMENTS_Y + offset + thumb), IMPROVEMENT_BAR_W * scale,
                    thumb * scale);
            shapes.end();
            batch.begin();
            batch.setColor(Color.WHITE);
        }
        // Роскошь, как в оригинале: строка на вид, дошедший до города по торговой сети, — в скобках
        // число его источников в сети, значок и счастливые лица от него (с рынком каждая следующая
        // пара видов даёт на лицо больше).
        small(batch, "LUXURIES", 162, 515, 115, Align.left, INK);
        int luxuryFaces = map.cityLuxuryFaces(city);
        int kinds = 0;
        for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
            kinds += map.resourceTypes().get(resource).kind() == ResourceDef.Kind.LUXURY
                    && map.cityHasResource(city, resource) ? 1 : 0;
        }
        boolean market = luxuryFaces > kinds;
        float luxuryY = 533;
        int listedKinds = 0;
        int luxuryIcon = 0;
        for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
            if (map.resourceTypes().get(resource).kind() != ResourceDef.Kind.LUXURY) {
                continue;
            }
            int cell = luxuryIcon++;
            if (!map.cityHasResource(city, resource) || luxuryY > 690) {
                continue;
            }
            if (luxuryIcons.isPresent() && (cell + 1) * LUXURY_CELL <= luxuryIcons.get().getWidth()) {
                batch.draw(luxuryIcons.get(), sx(178), sy(luxuryY + 20), 20 * scale, 20 * scale,
                        cell * LUXURY_CELL + 1, 1, LUXURY_CELL - 2, LUXURY_CELL - 2, false, false);
            } else {
                small(batch, map.resourceTypes().get(resource).name(), 178, luxuryY + 4, 40, Align.left, INK);
            }
            small(batch, "(" + map.cityResourceCount(city, resource) + ")", 158, luxuryY + 4, 20, Align.left, INK);
            row(batch, HAPPY, market ? listedKinds / 2 + 1 : 1, 214, luxuryY + 3, 62, 15);
            listedKinds++;
            luxuryY += 22;
        }
        if (listedKinds == 0) {
            small(batch, "none", 166, luxuryY, 110, Align.left, FAINT_INK);
        }
        small(batch, "POLLUTION", 162, 719, 115, Align.left, INK);

        // Производство: щиты за ход на синей полосе, справа налево.
        small(batch, "PRODUCTION   " + shields + " per turn", 294, 513, 300, Align.left, INK);
        rowFromRight(batch, SHIELD, shields, 290, 832, 527, 18, 28);
        // На острие стрелки — кнопки наместника и ускорения производства.
        for (int action = 0; action < ACTION_X.length; action++) {
            Optional<Texture> sheet = action == ACTION_GOVERNOR ? governButton : hurryButton;
            int state = actionHover == action ? 1 : 0;
            int at = action;
            sheet.ifPresent(texture -> batch.draw(texture, sx(ACTION_X[at]), sy(ACTION_Y + ACTION_SIZE),
                    ACTION_SIZE * scale, ACTION_SIZE * scale, 1 + state * ACTION_PITCH, 0, ACTION_CELL, ACTION_CELL,
                    false, false));
            if (sheet.isEmpty()) {
                 small(batch, action == ACTION_GOVERNOR ? "G" : "H", ACTION_X[action], ACTION_Y + 4, ACTION_SIZE,
                        Align.center, actionHover == action ? Color.FIREBRICK : INK);
            }
        }

        // Еда: слева плотно — то, что съедают жители, справа вразрядку — излишек на рост.
        small(batch, "FOOD   " + food + " per turn", 294, 560, 300, Align.left, INK);
        int eaten = Math.min(food, food - surplus);
        row(batch, FOOD, eaten, 290, 573, 210, 17);
        rowFromRight(batch, FOOD, Math.max(0, surplus), 510, 768, 573, 17, 30);
        String growth = surplus > 0 ? "Growth in " + turns((foodBox - foodStock + surplus - 1) / surplus)
                : surplus < 0 ? "Starvation!" : "No growth";
        small(batch, growth, 776, 560, 124, Align.center, surplus < 0 ? Color.FIREBRICK : INK);
        fill(batch, FOOD, EMPTY_FOOD, foodStock, FOOD_BOX_X, FOOD_BOX_Y, FOOD_BOX_W, FOOD_BOX_H, foodBox);

        // Торговля: казна, наука, роскошь. Роскоши пока нет: торговля делится между казной и наукой.
        small(batch, "COMMERCE   " + commerce + " per turn", 294, 615, 300, Align.left, INK);
        int science = map.cityScience(city);
        int taxes = map.cityTaxes(city);
        int rate = map.playerScienceRate(map.cityOwner(city));
        rowFromRight(batch, COMMERCE, taxes, 292, 680, 626, 20, 14);
        rowFromRight(batch, COMMERCE, science, 292, 680, 657, 20, 14);
         small(batch, taxes + " (" + (100 - rate - map.playerLuxuryRate(map.cityOwner(city))) + "%)", 722, 630, 80,
                Align.left, INK);
        small(batch, science + " (" + rate + "%)", 722, 661, 80, Align.left, INK);
        int luxury = map.cityLuxury(city);
        int luxuryRate = map.playerLuxuryRate(map.cityOwner(city));
        rowFromRight(batch, COMMERCE, luxury, 292, 680, 688, 20, 14);
        small(batch, luxury + " (" + luxuryRate + "%)", 722, 693, 80, Align.left, INK);
        icon(batch, SCIENCE, 694, 655, 24);
        icon(batch, LUXURY, 697, 691, 16);
        icon(batch, COMMERCE, 690, 624, 22);

        // Гарнизон — юниты, стоящие в городе, одним рядом; над полоской здоровья каждого — огонёк:
        // зелёный — в этом ходу не ходил, жёлтый — ходил, но очки остались, красный — очков нет.
        small(batch, "GARRISON", 305, 719, 120, Align.left, INK);
        int slot = 0;
        for (int unit = map.firstUnitAt(map.cityTile(city)); unit != MapSnapshot.NONE && slot < GARRISON_SLOTS;
                unit = map.nextUnit(unit)) {
            float left = GARRISON_X + slot++ * GARRISON_STEP;
            units.drawIcon(batch, font, map.unitDef(unit).id(), sx(left + 5), sy(GARRISON_Y + 32), 32 * scale,
                    ownerColor);
            int full = map.unitMaxHitPoints(unit);
            float barH = full <= 0 ? 0 : full * Math.min(GARRISON_HP_STEP, GARRISON_BAR_H / (float) full);
            units.drawLed(batch, map, unit, sx(left), sy(GARRISON_Y + 31 - barH - 1), scale);
        }

        // Справа: кнопка производства и ящик щитов под ней.
        boolean chooser = chooserCity == city && chooserRow < 0;
        int state = chooser ? 2 : productionHover ? 1 : 0;
        button.ifPresent(texture -> batch.draw(texture, sx(BUTTON_X), sy(BUTTON_Y + BUTTON_H), BUTTON_W * scale,
                BUTTON_H * scale, state * BUTTON_W, 0, BUTTON_W, BUTTON_H, false, false));
        if (construction != MapSnapshot.NONE) {
            int left = map.cityBuildTurns(city);
            // Крупная картинка постройки в родном размере; мелкий значок, растянутый до кнопки, угловат.
            int owner = map.cityOwner(city);
            float largeX = BUTTON_X + 8 + (BUTTON_W - 8 - BuildingIcons.LARGE_W) / 2f;
            if (buildingIcons == null || !buildingIcons.drawLarge(batch, map.buildings().get(construction).id(),
                    map.playerEra(owner), heads.culture(owner), sx(largeX), sy(528 + BuildingIcons.LARGE_H), scale)) {
                buildingIcon(batch, map, city, construction, BUTTON_X + 8 + (BUTTON_W - 8 - 32) / 2f, 532, 32);
            }
            small(batch, map.buildings().get(construction).name(), BUTTON_X + 8, 574, BUTTON_W - 8, Align.center, INK);
            small(batch, left < 0 ? "No shields" : "Complete in " + turns(left), 900, 611, 124, Align.center, INK);
             fill(batch, SHIELD, EMPTY_SHIELD, shieldStock, SHIELD_BOX_X, SHIELD_BOX_Y, SHIELD_BOX_W, SHIELD_BOX_H,
                    cost);
        } else if (build == MapSnapshot.NONE) {
            small(batch, "Nothing", BUTTON_X + 8, 548, BUTTON_W - 8, Align.center, FAINT_INK);
            small(batch, "Nothing to build", 904, 611, 118, Align.center, FAINT_INK);
        } else {
            String id = map.unitTypes().get(build).id();
            int left = map.cityBuildTurns(city);
            // Юнит — стоп-кадр его ролика в родном размере, как в оригинале; без роликов — значок, тоже не растянутый.
            if (!units.drawStanding(batch, id, map.cityOwner(city), sx(BUTTON_X + 8 + (BUTTON_W - 8) / 2f), sy(556),
                    ownerColor)) {
                units.drawIcon(batch, font, id, sx(BUTTON_X + 8 + (BUTTON_W - 8 - 32) / 2f), sy(532 + 32), 32 * scale,
                        ownerColor);
            }
            small(batch, UnitNames.display(id), BUTTON_X + 8, 574, BUTTON_W - 8, Align.center, INK);
            boolean waits = left == 1 && map.unitTypes().get(build).populationCost() >= population;
             small(batch, left < 0 ? "No shields" : waits ? "Needs citizens" : "Complete in " + turns(left),
                    900, 611, 124, Align.center, INK);
             fill(batch, SHIELD, EMPTY_SHIELD, shieldStock, SHIELD_BOX_X, SHIELD_BOX_Y, SHIELD_BOX_W, SHIELD_BOX_H,
                    cost);
        }
        batch.end();
        drawCitizenHint(shapes, batch, map, city);

        if (chooserOpen()) {
            drawChooser(shapes, batch, map, chooserCity, units, chooserHover, ownerColor);
        }
    }

    /**
     * Плашка городов слева от рамки: пергамент, сверху чья это держава и сколько у неё городов,
     * ниже по карточке на город — имя и размер, сетка чисел со значками и производство (значок,
     * название, срок). Карточка открытого города подсвечена, карточка под курсором — ярче.
     */
    private void drawCityList(ShapeRenderer shapes, SpriteBatch batch, MapSnapshot map, int city,
                              Civ3UnitRenderer units, Color ownerColor) {
        float left = listX - frameX;
        float height = HEIGHT + drop;
        int owner = map.cityOwner(city);
        keepListed(map, city);
        int rows = listRows();
        int hover = chooserOpen() ? MapSnapshot.NONE
                : listCityAt(Gdx.input.getX(), Gdx.input.getY(), (int) screenH, map, city);
        boolean buildHover = listProductionAt(Gdx.input.getX());
        // Плашка целиком прибита к верху окна: на время её отрисовки привязка строк к низу выключена.
        float bottomDrop = drop;
        drop = 0;

        batch.begin();
        batch.setColor(Color.WHITE);
        if (paper.isPresent()) {
            Texture texture = paper.get();
            for (float y = 0; y < height; y += texture.getHeight()) {
                int partH = (int) Math.min(texture.getHeight(), height - y);
                for (float x = 0; x < listW; x += texture.getWidth()) {
                    int partW = (int) Math.min(texture.getWidth(), listW - x);
                    batch.draw(texture, sx(left + x), sy(y + partH), partW * scale, partH * scale, 0, 0, partW, partH,
                            false, false);
                }
            }
        }
        batch.end();

        float cardX = left + LIST_CARD_INSET;
        float cardW = listW - 2 * LIST_CARD_INSET;
        float textX = cardX + LIST_PAD;
        float buildX = cardX + cardW - LIST_PAD - LIST_BUILD_W;
        float cellW = (buildX - 6 - textX) / LIST_GRID_COLUMNS;

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        if (paper.isEmpty()) {
            shapes.setColor(PAPER);
            shapes.rect(sx(left), 0, listW * scale, screenH);
        }
        // Линия под шапкой — вровень с низом верхней полосы рамки; вторая — по краю у рамки.
        shapes.setColor(SEAM_DARK);
        shapes.rect(sx(left), sy(WINDOW_TOP - 2), listW * scale, scale);
        shapes.rect(sx(-2), 0, scale, screenH);
        shapes.setColor(SEAM_LIGHT);
        shapes.rect(sx(left), sy(WINDOW_TOP - 1), listW * scale, scale);
        shapes.rect(sx(-1), 0, scale, screenH);
        int row = 0;
        int skipped = 0;
        for (int other = 0; other < map.cityCount() && row < rows; other++) {
            if (map.cityOwner(other) != owner || skipped++ < listScroll) {
                continue;
            }
            float top = LIST_FIRST_ROW + row++ * LIST_ROW;
            // Карточка: кайма и подложка; у открытого города и под курсором подложка темнее.
            boolean whole = other == hover && !buildHover;
            shapes.setColor(CARD_EDGE);
            shapes.rect(sx(cardX), sy(top + LIST_CARD_H), cardW * scale, LIST_CARD_H * scale);
            shapes.setColor(PAPER);
            shapes.rect(sx(cardX + 1), sy(top + LIST_CARD_H - 1), (cardW - 2) * scale, (LIST_CARD_H - 2) * scale);
            shapes.setColor(whole ? ROW_HOVER : other == city ? ROW_CURRENT : CARD);
            shapes.rect(sx(cardX + 1), sy(top + LIST_CARD_H - 1), (cardW - 2) * scale, (LIST_CARD_H - 2) * scale);
            if (other == hover && buildHover) {
                // Курсор над производством: подсвечено оно одно — щелчок откроет список, а не город.
                shapes.setColor(ROW_HOVER);
                shapes.rect(sx(buildX - 4), sy(top + LIST_CARD_H - 1), (LIST_BUILD_W + LIST_PAD + 3) * scale,
                        (LIST_CARD_H - LIST_GRID_Y + 2) * scale);
            }
            // Черта между сеткой чисел и производством.
            shapes.setColor(CELL);
            shapes.rect(sx(buildX - 5), sy(top + LIST_CARD_H - 5), scale, (LIST_CARD_H - LIST_GRID_Y - 2) * scale);
        }
        shapes.end();

        batch.begin();
        batch.setColor(Color.WHITE);
        int count = siblings(map, city);
         small(batch, map.playerName(owner).toUpperCase() + ":  " + count + (count == 1 ? " city" : " cities"), textX, 9,
                listW - 2 * LIST_PAD, Align.left, INK);
        // Шапка — главное о державе: казна с приростом за ход, культура всех городов, что изучается и когда будет.
        int culture = 0;
        int cultureGain = 0;
        for (int other = 0; other < map.cityCount(); other++) {
            if (map.cityOwner(other) == owner) {
                culture += map.cityCulture(other);
                cultureGain += map.cityCultureGain(other);
            }
        }
        int income = map.playerIncome(owner);
        int research = map.playerResearch(owner);
        int researchTurns = map.playerResearchTurns(owner);
        float lineX = textX + 24;
        float lineW = listW - 2 * LIST_PAD - 24;
        icon(batch, CHEST, textX, 26, 16);
         small(batch, map.playerGold(owner) + " gold  (" + (income < 0 ? "" : "+") + income + " per turn)", lineX, 29, lineW,
                Align.left, INK);
        icon(batch, NOTE, textX + 2, 45, 16);
        small(batch, "Culture " + culture + "  (+" + cultureGain + " per turn)", lineX, 48, lineW, Align.left, INK);
        icon(batch, SCIENCE, textX + 4, 62, 20);
         small(batch, research == MapSnapshot.NONE ? "No research" : map.techs().get(research).name()
                + (researchTurns < 0 ? "  (never)" : "  (" + turns(researchTurns) + ")"), lineX, 67, lineW, Align.left, INK);
        int[][] cellIcons = {FOOD, SHIELD, SCIENCE, COMMERCE};
        int[][] lossIcons = {null, WASTE, null, CORRUPTION};
        row = 0;
        skipped = 0;
        for (int other = 0; other < map.cityCount() && row < rows; other++) {
            if (map.cityOwner(other) != owner || skipped++ < listScroll) {
                continue;
            }
            float top = LIST_FIRST_ROW + row++ * LIST_ROW;
            float nameW = cardW - 2 * LIST_PAD - 60;
            small(batch, clip(map.cityName(other), nameW), textX, top + 6, nameW, Align.left, Color.BLACK);
             small(batch, "size " + map.cityPopulation(other), cardX + cardW - LIST_PAD - 60, top + 6, 60, Align.right,
                    FAINT_INK);
            int surplus = map.cityFoodSurplus(other);
            for (int cell = 0; cell < LIST_CELLS; cell++) {
                // Потерь щитов и коррупции в игре нет: вторые числа этих пар — нули.
                String value = switch (cell) {
                    case 0 -> (map.cityFood(other) - surplus) + "." + Math.max(0, surplus);
                    case 1 -> map.cityShields(other) + ".0";
                    case 2 -> Integer.toString(map.cityScience(other));
                    default -> map.cityCommerce(other) + ".0";
                };
                float x = textX + cell % LIST_GRID_COLUMNS * cellW;
                float y = top + LIST_GRID_Y + cell / LIST_GRID_COLUMNS * LIST_GRID_ROW;
                // Одиночный значок стоит посередине места под значки, пара — что остаётся и поверх что теряется.
                int[] source = cellIcons[cell];
                float iconW = LIST_GRID_ICON * source[2] / (float) source[3];
                if (lossIcons[cell] == null) {
                    icon(batch, source, x + (LIST_GRID_ICONS_W - iconW) / 2, y, LIST_GRID_ICON);
                } else {
                    icon(batch, source, x, y, LIST_GRID_ICON);
                    icon(batch, lossIcons[cell], x + LIST_GRID_ICONS_W - iconW, y, LIST_GRID_ICON);
                }
                 small(batch, value, x + LIST_GRID_ICONS_W + 4, y + 2, cellW - LIST_GRID_ICONS_W - 4, Align.left,
                        cell == 0 && surplus < 0 ? Color.RED : INK);
            }
            // Производство как у советника: значок, справа название и под ним срок.
            float iconTop = top + LIST_GRID_Y + 1;
            float labelX = buildX + LIST_ICON + 4;
            float labelW = LIST_BUILD_W - LIST_ICON - 4;
            int construction = map.cityConstruction(other);
            int build = map.cityBuild(other);
            if (construction == MapSnapshot.NONE && build == MapSnapshot.NONE) {
                small(batch, "nothing", labelX, iconTop + 10, labelW, Align.left, FAINT_INK);
                continue;
            }
            int turns = map.cityBuildTurns(other);
             String name;
            if (construction != MapSnapshot.NONE) {
                name = map.buildings().get(construction).name();
                buildingIcon(batch, map, other, construction, buildX, iconTop, LIST_ICON);
            } else {
                String id = map.unitTypes().get(build).id();
                name = UnitNames.display(id);
                units.drawIcon(batch, font, id, sx(buildX), sy(iconTop + LIST_ICON), LIST_ICON * scale, ownerColor);
            }
            small(batch, clip(name, labelW), labelX, iconTop + 3, labelW, Align.left, BUILD_INK);
            small(batch, turns < 0 ? "never" : turns(turns), labelX, iconTop + 17, labelW, Align.left, BUILD_INK);
        }
        batch.end();
        drop = bottomDrop;
    }

    /** Подпись, обрезанная под ширину столбца: мелкий шрифт — примерно шесть с половиной пикселей на букву. */
    private static String clip(String value, float width) {
        int fit = Math.max(3, (int) (width / 6.5f));
        return value.length() <= fit ? value : value.substring(0, fit - 1) + ".";
    }

    private static String turns(int count) {
        return count + (count == 1 ? " turn" : " turns");
    }

    /** Список производства: значок, имя с силой атаки, защиты и ходом, через сколько ходов будет готово. */
    private void drawChooser(ShapeRenderer shapes, SpriteBatch batch, MapSnapshot map, int city,
                             Civ3UnitRenderer units, int hover, Color ownerColor) {
        // Место списка отсчитывается от верха окна: на время отрисовки привязка к низу выключена.
        float cx = chooserX();
        float cy = chooserTop();
        float bottomDrop = drop;
        drop = 0;
        batch.begin();
        batch.setColor(Color.WHITE);
        queueBox.ifPresent(texture -> batch.draw(texture, sx(cx), sy(cy + CHOOSER_H),
                CHOOSER_W * scale, CHOOSER_H * scale));
        batch.end();

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        if (queueBox.isEmpty()) {
            shapes.setColor(0.93f, 0.87f, 0.72f, 1);
            shapes.rect(sx(cx), sy(cy + CHOOSER_H), CHOOSER_W * scale, CHOOSER_H * scale);
        }
        shapes.setColor(CELL);
        shapes.rect(sx(cx + 4), sy(cy + CHOOSER_FIRST_ROW - 5), (CHOOSER_W - 8) * scale, scale);
        int row = 0;
        int skipped = 0;
        for (int type = 0; type < items(map) && row < CHOOSER_MAX_ROWS; type++) {
            if (!offered(map, city, type) || skipped++ < chooserScroll) {
                continue;
            }
            if (type == hover || type == current(map, city)) {
                shapes.setColor(type == hover ? ROW_HOVER : ROW_CURRENT);
                shapes.rect(sx(cx + 4), sy(cy + CHOOSER_FIRST_ROW + (row + 1) * CHOOSER_ROW),
                        (CHOOSER_W - 8) * scale, CHOOSER_ROW * scale);
            }
            row++;
        }
        shapes.end();

        batch.begin();
        batch.setColor(Color.WHITE);
        small(batch, "PRODUCTION", cx, cy + 10, CHOOSER_W, Align.center, INK);
         small(batch, "choose what to build (wheel scrolls)", cx, cy + 32, CHOOSER_W, Align.center,
                FAINT_INK);
        row = 0;
        skipped = 0;
        for (int type = 0; type < items(map) && row < CHOOSER_MAX_ROWS; type++) {
            if (!offered(map, city, type) || skipped++ < chooserScroll) {
                continue;
            }
            float top = cy + CHOOSER_FIRST_ROW + row * CHOOSER_ROW;
            if (type >= map.unitTypes().size()) {
                // Постройка: значок, имя и под ним срок — имена чудес длинные.
                int building = type - map.unitTypes().size();
                int turns = map.cityConstructionTurns(city, building);
                buildingIcon(batch, map, city, building, cx + 8, top + 4, 32);
                 small(batch, map.buildings().get(building).name(), cx + 44, top + 7, CHOOSER_W - 50,
                        Align.left, INK);
                 small(batch, turns < 0 ? "-" : turns(turns), cx + 44, top + 23, CHOOSER_W - 50, Align.left,
                        FAINT_INK);
                row++;
                continue;
            }
            var def = map.unitTypes().get(type);
            int left = map.cityBuildTurns(city, type);
            units.drawIcon(batch, font, def.id(), sx(cx + 8), sy(top + 4 + 32), 32 * scale, ownerColor);
             small(batch, UnitNames.display(def.id()) + "  " + def.attack() + "." + def.defense() + "."
                    + def.moves(), cx + 44, top + 14, 100, Align.left, INK);
            small(batch, left < 0 ? "-" : turns(left), cx + 130, top + 14, CHOOSER_W - 140, Align.right, INK);
            row++;
        }
        batch.end();
        drop = bottomDrop;
    }

    /**
     * Ящик из {@code count} мест, растянутый на всю отведённую область, как в оригинале: рядов
     * {@link #BOX_ROWS}, столбцов — сколько для этого нужно; шаг по обеим осям — область, делённая
     * на число рядов и столбцов. Значки своего размера из листа: при тесном шаге идут внахлёст.
     * Первые {@code stock} мест заняты значком, остальные — его бледным «пустым» двойником.
     */
    private void fill(SpriteBatch batch, int[] full, int[] empty, int stock, float x, float yFromTop, float width,
                      float height, int count) {
        if (count <= 0) {
            return;
        }
        int columns = (count + BOX_ROWS - 1) / BOX_ROWS;
        int rows = (count + columns - 1) / columns;
        float stepX = width / columns;
        float stepY = height / rows;
        for (int i = 0; i < count; i++) {
            int[] source = i < stock ? full : empty;
             icon(batch, source, x + i % columns * stepX + (stepX - source[2]) / 2,
                    yFromTop + i / columns * stepY + (stepY - source[3]) / 2, source[3]);
        }
    }

    /** Мелкая подпись: шрифт панели крупнее, чем нужно рамке Civ3. */
    private void small(SpriteBatch batch, String value, float x, float yFromTop, float width, int align, Color color) {
        smallFont.setColor(color);
        smallFont.draw(batch, value, sx(x), sy(yFromTop), width * scale, align, false);
        smallFont.setColor(Color.WHITE);
    }

    /** Ряд значков, прижатый к правому краю {@code right}; не помещаются до {@code left} — идут внахлёст. */
    private void rowFromRight(SpriteBatch batch, int[] source, int count, float left, float right, float yFromTop,
                              float height, float step) {
        float width = height * source[2] / source[3];
        float fit = count <= 1 ? step : Math.min(step, (right - left - width) / (count - 1));
        for (int i = 0; i < count; i++) {
            icon(batch, source, right - width - (count - 1 - i) * fit, yFromTop, height);
        }
    }

    private void text(SpriteBatch batch, String value, float x, float yFromTop, float width, int align, Color color) {
        font.setColor(color);
        font.draw(batch, value, sx(x), sy(yFromTop), width * scale, align, false);
        font.setColor(Color.WHITE);
    }

    private void icon(SpriteBatch batch, int[] source, float x, float yFromTop, float height) {
        float width = height * source[2] / source[3];
        batch.draw(icons.get(), sx(x), sy(yFromTop + height), width * scale, height * scale,
                source[0], source[1], source[2], source[3], false, false);
    }

    /**
     * Ряд из {@code count} значков слева направо; если не помещаются в {@code maxWidth} — внахлёст.
     *
     * @return правый край ряда; без значков — {@code x}
     */
    private float row(SpriteBatch batch, int[] source, int count, float x, float yFromTop, float maxWidth,
                      float height) {
        float width = height * source[2] / source[3];
        float step = count <= 1 ? 0 : Math.min(width + 2, (maxWidth - width) / (count - 1));
        for (int i = 0; i < count; i++) {
            icon(batch, source, x + i * step, yFromTop, height);
        }
        return count <= 0 ? x : x + (count - 1) * step + width;
    }

    @Override
    public void dispose() {
        background.ifPresent(Texture::dispose);
        icons.ifPresent(Texture::dispose);
        close.ifPresent(Texture::dispose);
        button.ifPresent(Texture::dispose);
        queueBox.ifPresent(Texture::dispose);
        arrows.ifPresent(Texture::dispose);
        paper.ifPresent(Texture::dispose);
        governButton.ifPresent(Texture::dispose);
        hurryButton.ifPresent(Texture::dispose);
        luxuryIcons.ifPresent(Texture::dispose);
        resources.ifPresent(Texture::dispose);
    }
}
