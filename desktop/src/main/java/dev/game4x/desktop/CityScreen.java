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
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.view.MapSnapshot;

import java.util.Optional;

/**
 * Экран города Civ3: пергаментная рамка {@code Art/city screen/background.pcx} (1024×768) с окном,
 * в котором видна карта округи. Раскладка снята со снимков оригинала: вверху имя города, в окне
 * с картой внизу — головы жителей; под окном слева список построек и роскошь, посередине полосы
 * производства, еды и торговли, ящик еды, гарнизон, справа кнопка производства
 * ({@code ProdButton.pcx}) и ящик щитов. Щелчок по кнопке открывает справа поверх карты список
 * того, что город может строить ({@code ProductionQueueBox.pcx}).
 *
 * <p>Рамка рисуется по центру окна в своём размере (в маленьком окне — ужимается). Все координаты
 * ниже — в пикселях рамки, от её левого верхнего угла.
 */
final class CityScreen implements Disposable {

    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    /** Окно в рамке, сквозь которое видна карта. */
    private static final int WINDOW_TOP = 92;
    private static final int WINDOW_BOTTOM = 508;
    /** Крестик закрытия: место в рамке и вырезка в листе. */
    private static final int CLOSE_X = 955;
    private static final int CLOSE_Y = 16;
    private static final int CLOSE_W = 37;
    private static final int CLOSE_H = 44;
    private static final int HEAD = 50;
    /** Вырезки значков в листе {@code CityIcons.pcx}: x, y, ширина, высота. */
    private static final int[] LUXURY = {7, 2, 18, 27};
    private static final int[] SCIENCE = {39, 3, 16, 28};
    private static final int[] COMMERCE = {66, 4, 25, 24};
    private static final int[] SHIELD = {132, 9, 16, 18};
    private static final int[] FOOD = {192, 8, 20, 19};
    /** Пустые места в ящиках щитов и еды: бледные щит и хлеб. */
    private static final int[] EMPTY_SHIELD = {256, 10, 15, 16};
    private static final int[] EMPTY_FOOD = {285, 9, 19, 17};
    /** Кнопка производства: место в рамке; в листе три состояния по {@link #BUTTON_W} в ряд. */
    private static final int BUTTON_X = 904;
    private static final int BUTTON_Y = 512;
    private static final int BUTTON_W = 116;
    private static final int BUTTON_H = 95;
    /** Ящик щитов под кнопкой производства и ящик еды: левый верхний угол и ширина. */
    private static final int SHIELD_BOX_X = 908;
    private static final int SHIELD_BOX_Y = 628;
    private static final int SHIELD_BOX_W = 110;
    private static final int FOOD_BOX_X = 800;
    private static final int FOOD_BOX_Y = 580;
    private static final int FOOD_BOX_W = 72;
    /** Список производства: место в рамке (справа поверх окна с картой), первая строка и шаг строк. */
    private static final int CHOOSER_X = 814;
    private static final int CHOOSER_Y = 129;
    private static final int CHOOSER_W = 203;
    private static final int CHOOSER_H = 360;
    private static final int CHOOSER_FIRST_ROW = 62;
    private static final int CHOOSER_ROW = 41;
    /** Больше строк в список не помещается; прокрутки у него пока нет. */
    private static final int CHOOSER_MAX_ROWS = 7;
    private static final Color ROW_HOVER = new Color(0.80f, 0.66f, 0.38f, 0.8f);
    private static final Color ROW_CURRENT = new Color(0.80f, 0.70f, 0.45f, 0.45f);
    private static final Color CELL = new Color(0.62f, 0.52f, 0.36f, 0.55f);
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);

    private final Optional<Texture> background;
    private final Optional<Texture> icons;
    private final CitizenHeads heads;
    private final Optional<Texture> close;
    private final Optional<Texture> button;
    private final Optional<Texture> queueBox;
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private final int[] area = new int[CityRules.MAX_WORK_AREA];
    /** Город, для которого открыт список производства, или {@link MapSnapshot#NONE}. */
    private int chooserCity = MapSnapshot.NONE;
    /** Сколько первых строк списка производства прокручено вверх. */
    private int chooserScroll;

    /** Положение рамки на экране: левый нижний угол и масштаб; считается в {@link #layout}. */
    private float originX;
    private float originY;
    private float scale = 1;

    CityScreen(Optional<Civ3Install> civ3, BitmapFont font, BitmapFont smallFont, CitizenHeads heads) {
        this.smallFont = smallFont;
        this.background = load(civ3, "Art/city screen/background.pcx");
        this.icons = load(civ3, "Art/city screen/CityIcons.pcx");
        this.heads = heads;
        this.close = load(civ3, "Art/city screen/XandView.pcx");
        this.button = load(civ3, "Art/city screen/ProdButton.pcx");
        this.queueBox = load(civ3, "Art/city screen/ProductionQueueBox.pcx");
        this.font = font;
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли рамка экрана города; без неё город открывается прямо на карте, без этого экрана. */
    boolean available() {
        return background.isPresent() && icons.isPresent();
    }

    /** Пересчитывает положение рамки под размер окна; вызывать перед остальными методами кадра. */
    void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    /** Экранная координата X точки рамки. */
    private float sx(float x) {
        return originX + x * scale;
    }

    /** Экранная координата Y (от нижнего края окна) точки рамки, заданной от её верха. */
    private float sy(float yFromTop) {
        return originY + (HEIGHT - yFromTop) * scale;
    }

    /** Середина окна с картой на экране: сюда камера ставит город. */
    float windowCenterX() {
        return sx(WIDTH / 2f);
    }

    float windowCenterY() {
        return sy((WINDOW_TOP + WINDOW_BOTTOM) / 2f);
    }

    /** Попадает ли точка экрана ({@code yDown} — от верхнего края) в окно с картой. */
    boolean insideWindow(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        return x >= sx(0) && x < sx(WIDTH) && y <= sy(WINDOW_TOP) && y > sy(WINDOW_BOTTOM);
    }

    boolean closeHit(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        return x >= sx(CLOSE_X) && x < sx(CLOSE_X + CLOSE_W) && y <= sy(CLOSE_Y) && y > sy(CLOSE_Y + CLOSE_H);
    }

    /** Попадает ли точка экрана в кнопку производства. */
    boolean productionHit(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        return x >= sx(BUTTON_X) && x < sx(BUTTON_X + BUTTON_W) && y <= sy(BUTTON_Y) && y > sy(BUTTON_Y + BUTTON_H);
    }

    void openChooser(int city) {
        chooserScroll = 0;
        chooserCity = city;
    }

    /** Прокручивает список производства на {@code rows} строк: он длиннее, чем помещается в рамку. */
    void scrollChooser(int rows, MapSnapshot map, int city) {
        int count = 0;
        for (int type = 0; type < map.unitTypes().size(); type++) {
            count += map.cityCanBuild(city, type) ? 1 : 0;
        }
        chooserScroll = Math.max(0, Math.min(Math.max(0, count - CHOOSER_MAX_ROWS), chooserScroll + rows));
    }

    void closeChooser() {
        chooserCity = MapSnapshot.NONE;
    }

    /** Открыт ли список производства этого города. */
    boolean chooserOpen(int city) {
        return city != MapSnapshot.NONE && chooserCity == city;
    }

    /** Тип юнита в строке списка под точкой экрана или {@link MapSnapshot#NONE}. */
    int chooserTypeAt(int x, int yDown, int screenHeight, MapSnapshot map, int city) {
        if (!chooserOpen(city)) {
            return MapSnapshot.NONE;
        }
        float y = screenHeight - yDown;
        if (x < sx(CHOOSER_X) || x >= sx(CHOOSER_X + CHOOSER_W)) {
            return MapSnapshot.NONE;
        }
        int row = 0;
        int skipped = 0;
        for (int type = 0; type < map.unitTypes().size() && row < CHOOSER_MAX_ROWS; type++) {
            if (!map.cityCanBuild(city, type) || skipped++ < chooserScroll) {
                continue;
            }
            float top = CHOOSER_Y + CHOOSER_FIRST_ROW + row * CHOOSER_ROW;
            if (y <= sy(top) && y > sy(top + CHOOSER_ROW)) {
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
    void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, MapSnapshot map,
              int city, Civ3UnitRenderer units, Color ownerColor, int closeState, boolean productionHover,
              int chooserHover) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);

        // В большом окне вокруг рамки — чёрные поля, как в оригинале.
        Gdx.gl.glDisable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(0, 0, originX, screenHeight);
        shapes.rect(sx(WIDTH), 0, screenWidth - sx(WIDTH), screenHeight);
        shapes.rect(0, 0, screenWidth, originY);
        shapes.rect(0, sy(0), screenWidth, screenHeight - sy(0));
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
        int cost = build == MapSnapshot.NONE ? 0 : map.unitTypes().get(build).cost();
        int shieldStock = map.cityShieldStock(city);
        // Ящики еды и щитов — клетки по числу нужного; когда клеток много, они мельче.
        int foodColumns = foodBox <= 28 ? 4 : 8;
        int shieldColumns = cost <= 80 ? 10 : 20;

        batch.begin();
        batch.setColor(Color.WHITE);
        batch.draw(background.get(), originX, originY, WIDTH * scale, HEIGHT * scale);
        batch.end();

        // Полоска цвета владельца под именем города.
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(ownerColor);
        shapes.rect(sx(452), sy(38), 120 * scale, 2 * scale);
        shapes.end();

        batch.begin();
        batch.setColor(Color.WHITE);
        close.ifPresent(texture -> batch.draw(texture, sx(CLOSE_X), sy(CLOSE_Y + CLOSE_H), CLOSE_W * scale,
                CLOSE_H * scale, closeState * CLOSE_W, 45, CLOSE_W, CLOSE_H, false, false));

        // Верх: слева и справа — то, чего в игре ещё нет; посередине имя города и главное о нём.
        small(batch, "STRATEGIC RESOURCES", 17, 9, 270, Align.left, INK);
        small(batch, "CULTURE", 713, 9, 120, Align.left, INK);
        font.getData().setScale(1.35f);
        text(batch, map.cityName(city), 303, 8, 407, Align.center, INK);
        font.getData().setScale(1);
        small(batch, map.playerName(map.cityOwner(city)).toUpperCase(), 425, 48, 95, Align.left, INK);
        small(batch, "SIZE " + population, 425, 64, 90, Align.left, INK);
        small(batch, "TURN " + map.turn(), 524, 48, 90, Align.left, INK);
        if (map.isCapital(city)) {
            small(batch, "CAPITAL", 524, 64, 90, Align.left, INK);
        }

        // Головы жителей — внизу окна с картой. Жители на клетках — довольные труженики, остальные —
        // артисты; лица — культурной группы и эпохи владельца, мужчины и женщины через одного.
        if (heads.available()) {
            int owner = map.cityOwner(city);
            float step = Math.min(HEAD - 5, (WIDTH - 2f * HEAD) / Math.max(1, population));
            float left = (WIDTH - (HEAD + step * (population - 1))) / 2;
            for (int citizen = 0; citizen < population; citizen++) {
                heads.draw(batch, owner, map.playerEra(owner), citizen, citizen >= working,
                        sx(left + citizen * step), sy(432 + HEAD), HEAD * scale);
            }
        }

        // Низ слева: постройки и роскошь — заголовки на своих местах, наполнять пока нечем.
        small(batch, "IMPROVEMENTS", 11, 515, 140, Align.left, INK);
        small(batch, "none yet", 11, 538, 140, Align.left, FAINT_INK);
        small(batch, "LUXURIES", 162, 515, 115, Align.left, INK);
        small(batch, "POLLUTION", 162, 719, 115, Align.left, INK);

        // Производство: щиты за ход на синей полосе, справа налево.
        small(batch, "PRODUCTION   " + shields + " per turn", 294, 513, 300, Align.left, INK);
        rowFromRight(batch, SHIELD, shields, 290, 832, 527, 18, 28);

        // Еда: слева плотно — то, что съедают жители, справа вразрядку — излишек на рост.
        small(batch, "FOOD   " + food + " per turn", 294, 560, 300, Align.left, INK);
        int eaten = Math.min(food, food - surplus);
        row(batch, FOOD, eaten, 290, 573, 210, 17);
        rowFromRight(batch, FOOD, Math.max(0, surplus), 510, 768, 573, 17, 30);
        String growth = surplus > 0 ? "Growth in " + turns((foodBox - foodStock + surplus - 1) / surplus)
                : surplus < 0 ? "Starvation!" : "No growth";
        small(batch, growth, 776, 560, 124, Align.center, surplus < 0 ? Color.FIREBRICK : INK);
        fill(batch, FOOD, EMPTY_FOOD, foodStock, FOOD_BOX_X, FOOD_BOX_Y, FOOD_BOX_W, foodColumns, foodBox);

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
        icon(batch, LUXURY, 694, 687, 24);
        icon(batch, COMMERCE, 690, 624, 22);

        // Гарнизон — юниты, стоящие в городе, одним рядом.
        small(batch, "GARRISON", 305, 719, 120, Align.left, INK);
        int slot = 0;
        for (int unit = map.firstUnitAt(map.cityTile(city)); unit != MapSnapshot.NONE && slot < 18;
                unit = map.nextUnit(unit)) {
            units.drawIcon(batch, font, map.unitDef(unit).id(), sx(295 + slot * 33), sy(734 + 32), 32 * scale);
            slot++;
        }

        // Справа: кнопка производства и ящик щитов под ней.
        boolean chooser = chooserOpen(city);
        int state = chooser ? 2 : productionHover ? 1 : 0;
        button.ifPresent(texture -> batch.draw(texture, sx(BUTTON_X), sy(BUTTON_Y + BUTTON_H), BUTTON_W * scale,
                BUTTON_H * scale, state * BUTTON_W, 0, BUTTON_W, BUTTON_H, false, false));
        if (build == MapSnapshot.NONE) {
            small(batch, "Nothing", BUTTON_X + 8, 548, BUTTON_W - 8, Align.center, FAINT_INK);
            small(batch, "Nothing to build", 904, 611, 118, Align.center, FAINT_INK);
        } else {
            String id = map.unitTypes().get(build).id();
            int left = map.cityBuildTurns(city);
            units.drawIcon(batch, font, id, sx(BUTTON_X + 8 + (BUTTON_W - 8 - 44) / 2f), sy(524 + 44), 44 * scale);
            small(batch, Civ3UnitRenderer.displayName(id), BUTTON_X + 8, 574, BUTTON_W - 8, Align.center, INK);
            boolean waits = left == 1 && map.unitTypes().get(build).populationCost() >= population;
            small(batch, left < 0 ? "No shields" : waits ? "Needs citizens" : "Complete in " + turns(left),
                    900, 611, 124, Align.center, INK);
            fill(batch, SHIELD, EMPTY_SHIELD, shieldStock, SHIELD_BOX_X, SHIELD_BOX_Y, SHIELD_BOX_W, shieldColumns,
                    cost);
        }
        batch.end();

        if (chooser) {
            drawChooser(shapes, batch, map, city, units, chooserHover);
        }
    }

    private static String turns(int count) {
        return count + (count == 1 ? " turn" : " turns");
    }

    /** Список производства: значок, имя с силой атаки, защиты и ходом, через сколько ходов будет готово. */
    private void drawChooser(ShapeRenderer shapes, SpriteBatch batch, MapSnapshot map, int city,
                             Civ3UnitRenderer units, int hover) {
        batch.begin();
        batch.setColor(Color.WHITE);
        queueBox.ifPresent(texture -> batch.draw(texture, sx(CHOOSER_X), sy(CHOOSER_Y + CHOOSER_H),
                CHOOSER_W * scale, CHOOSER_H * scale));
        batch.end();

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        if (queueBox.isEmpty()) {
            shapes.setColor(0.93f, 0.87f, 0.72f, 1);
            shapes.rect(sx(CHOOSER_X), sy(CHOOSER_Y + CHOOSER_H), CHOOSER_W * scale, CHOOSER_H * scale);
        }
        shapes.setColor(CELL);
        shapes.rect(sx(CHOOSER_X + 4), sy(CHOOSER_Y + CHOOSER_FIRST_ROW - 5), (CHOOSER_W - 8) * scale, scale);
        int row = 0;
        int skipped = 0;
        for (int type = 0; type < map.unitTypes().size() && row < CHOOSER_MAX_ROWS; type++) {
            if (!map.cityCanBuild(city, type) || skipped++ < chooserScroll) {
                continue;
            }
            if (type == hover || type == map.cityBuild(city)) {
                shapes.setColor(type == hover ? ROW_HOVER : ROW_CURRENT);
                shapes.rect(sx(CHOOSER_X + 4), sy(CHOOSER_Y + CHOOSER_FIRST_ROW + (row + 1) * CHOOSER_ROW),
                        (CHOOSER_W - 8) * scale, CHOOSER_ROW * scale);
            }
            row++;
        }
        shapes.end();

        batch.begin();
        batch.setColor(Color.WHITE);
        small(batch, "PRODUCTION", CHOOSER_X, CHOOSER_Y + 10, CHOOSER_W, Align.center, INK);
        small(batch, "choose what to build (wheel scrolls)", CHOOSER_X, CHOOSER_Y + 32, CHOOSER_W, Align.center,
                FAINT_INK);
        row = 0;
        skipped = 0;
        for (int type = 0; type < map.unitTypes().size() && row < CHOOSER_MAX_ROWS; type++) {
            if (!map.cityCanBuild(city, type) || skipped++ < chooserScroll) {
                continue;
            }
            float top = CHOOSER_Y + CHOOSER_FIRST_ROW + row * CHOOSER_ROW;
            var def = map.unitTypes().get(type);
            int left = map.cityBuildTurns(city, type);
            units.drawIcon(batch, font, def.id(), sx(CHOOSER_X + 8), sy(top + 4 + 32), 32 * scale);
            small(batch, Civ3UnitRenderer.displayName(def.id()) + "  " + def.attack() + "." + def.defense() + "."
                    + def.moves(), CHOOSER_X + 44, top + 14, 100, Align.left, INK);
            small(batch, left < 0 ? "-" : turns(left), CHOOSER_X + 130, top + 14, CHOOSER_W - 140, Align.right, INK);
            row++;
        }
        batch.end();
    }

    /**
     * Ящик из {@code count} мест по {@code columns} в ряд: первые {@code stock} заняты значком,
     * остальные — его бледным «пустым» двойником из того же листа, как в оригинале.
     */
    private void fill(SpriteBatch batch, int[] full, int[] empty, int stock, float x, float yFromTop, float width,
                      int columns, int count) {
        float cell = width / columns;
        float height = cell - 1;
        for (int i = 0; i < count; i++) {
            int[] source = i < stock ? full : empty;
            float iconWidth = height * source[2] / source[3];
            icon(batch, source, x + i % columns * cell + (cell - iconWidth) / 2, yFromTop + i / columns * cell, height);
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

    /** Ряд из {@code count} значков слева направо; если не помещаются в {@code maxWidth} — внахлёст. */
    private void row(SpriteBatch batch, int[] source, int count, float x, float yFromTop, float maxWidth,
                     float height) {
        float width = height * source[2] / source[3];
        float step = count <= 1 ? 0 : Math.min(width + 2, (maxWidth - width) / (count - 1));
        for (int i = 0; i < count; i++) {
            icon(batch, source, x + i * step, yFromTop, height);
        }
    }

    @Override
    public void dispose() {
        background.ifPresent(Texture::dispose);
        icons.ifPresent(Texture::dispose);
        close.ifPresent(Texture::dispose);
        button.ifPresent(Texture::dispose);
        queueBox.ifPresent(Texture::dispose);
    }
}
