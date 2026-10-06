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
 * в котором видна карта округи; вверху имя города и головы жителей, внизу запас еды, полосы щитов
 * и торговли, производство и гарнизон. Значки — из {@code CityIcons.pcx}, головы — из
 * {@code Art/SmallHeads/popHeads.pcx}, крестик — из {@code XandView.pcx}.
 *
 * <p>Щелчок по блоку производства открывает поверх карты список того, что город может строить;
 * список живёт здесь же ({@link #openChooser}, {@link #chooserTypeAt}).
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
    private static final int CLOSE_X = WIDTH - 44;
    private static final int CLOSE_Y = 6;
    private static final int CLOSE_W = 37;
    private static final int CLOSE_H = 44;
    private static final int HEAD = 50;
    /** Вырезки значков в листе {@code CityIcons.pcx}: x, y, ширина, высота. */
    private static final int[] LUXURY = {7, 2, 18, 27};
    private static final int[] SCIENCE = {39, 3, 16, 28};
    private static final int[] COMMERCE = {66, 4, 25, 24};
    private static final int[] SHIELD = {132, 9, 16, 18};
    private static final int[] FOOD = {192, 8, 20, 19};
    /** Блок производства в рамке: по щелчку открывается список. */
    private static final int PRODUCTION_X = 8;
    private static final int PRODUCTION_Y = 512;
    private static final int PRODUCTION_W = 142;
    private static final int PRODUCTION_H = 200;
    /** Список производства: место в рамке (поверх окна с картой) и высота строки. */
    private static final int CHOOSER_X = 16;
    private static final int CHOOSER_Y = WINDOW_TOP + 12;
    private static final int CHOOSER_W = 330;
    private static final int CHOOSER_ROW = 36;
    private static final int CHOOSER_HEADER = 30;
    /** Больше строк в окно с картой не помещается; прокрутки у списка пока нет. */
    private static final int CHOOSER_MAX_ROWS = 10;
    private static final Color PARCHMENT = new Color(0.93f, 0.87f, 0.72f, 0.97f);
    private static final Color PARCHMENT_EDGE = new Color(0.35f, 0.25f, 0.12f, 1);
    private static final Color ROW_HOVER = new Color(0.80f, 0.66f, 0.38f, 1);
    private static final Color ROW_CURRENT = new Color(0.86f, 0.78f, 0.58f, 1);
    private static final Color HOT_INK = new Color(0.60f, 0.12f, 0.05f, 1);
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);

    private final Optional<Texture> background;
    private final Optional<Texture> icons;
    private final Optional<Texture> heads;
    private final Optional<Texture> close;
    private final BitmapFont font;
    private final boolean russian;
    private final int[] area = new int[CityRules.MAX_WORK_AREA];
    /** Город, для которого открыт список производства, или {@link MapSnapshot#NONE}. */
    private int chooserCity = MapSnapshot.NONE;

    /** Положение рамки на экране: левый нижний угол и масштаб; считается в {@link #layout}. */
    private float originX;
    private float originY;
    private float scale = 1;

    CityScreen(Optional<Civ3Install> civ3, BitmapFont font, boolean russian) {
        this.background = load(civ3, "Art/city screen/background.pcx");
        this.icons = load(civ3, "Art/city screen/CityIcons.pcx");
        this.heads = load(civ3, "Art/SmallHeads/popHeads.pcx");
        this.close = load(civ3, "Art/city screen/XandView.pcx");
        this.font = font;
        this.russian = russian;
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

    /** Попадает ли точка экрана в блок производства. */
    boolean productionHit(int x, int yDown, int screenHeight) {
        float y = screenHeight - yDown;
        return x >= sx(PRODUCTION_X) && x < sx(PRODUCTION_X + PRODUCTION_W)
                && y <= sy(PRODUCTION_Y) && y > sy(PRODUCTION_Y + PRODUCTION_H);
    }

    void openChooser(int city) {
        chooserCity = city;
    }

    void closeChooser() {
        chooserCity = MapSnapshot.NONE;
    }

    /** Открыт ли список производства этого города. */
    boolean chooserOpen(int city) {
        return city != MapSnapshot.NONE && chooserCity == city;
    }

    /** Сколько строк в списке: типы, которые город может строить, но не больше, чем помещается. */
    private static int chooserRows(MapSnapshot map, int city) {
        int rows = 0;
        for (int type = 0; type < map.unitTypes().size(); type++) {
            rows += map.cityCanBuild(city, type) ? 1 : 0;
        }
        return Math.min(rows, CHOOSER_MAX_ROWS);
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
        for (int type = 0; type < map.unitTypes().size() && row < CHOOSER_MAX_ROWS; type++) {
            if (!map.cityCanBuild(city, type)) {
                continue;
            }
            float top = CHOOSER_Y + CHOOSER_HEADER + row * CHOOSER_ROW;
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
     * @param units      рисует значки юнитов гарнизона
     * @param closeState      состояние крестика: 0 — обычный, 1 — под курсором, 2 — нажат
     * @param productionHover курсор над блоком производства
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
        int surplus = map.cityFoodSurplus(city);
        int stock = map.cityFoodStock(city);
        int box = map.cityGrowthFood(city);

        batch.begin();
        batch.setColor(Color.WHITE);
        batch.draw(background.get(), originX, originY, WIDTH * scale, HEIGHT * scale);
        close.ifPresent(texture -> batch.draw(texture, sx(CLOSE_X), sy(CLOSE_Y + CLOSE_H), CLOSE_W * scale,
                CLOSE_H * scale, closeState * CLOSE_W, 45, CLOSE_W, CLOSE_H, false, false));

        // Верх: имя и головы жителей посередине, владелец слева, размер справа.
        font.getData().setScale(1.35f);
        text(batch, map.cityName(city) + (map.isCapital(city) ? (russian ? " (столица)" : " (capital)") : ""), 303, 6, 407, Align.center, INK);
        font.getData().setScale(1);
        if (heads.isPresent()) {
            // Жители на клетках — довольные труженики, остальные — артисты; мужчины и женщины через одного.
            float step = Math.min(HEAD - 6, (407f - HEAD) / Math.max(1, population - 1));
            float left = 303 + (407 - (HEAD + step * (population - 1))) / 2;
            for (int citizen = 0; citizen < population; citizen++) {
                boolean idle = citizen >= working;
                batch.draw(heads.get(), sx(left + citizen * step), sy(34 + HEAD), HEAD * scale, HEAD * scale,
                        idle ? HEAD : citizen % 2 * HEAD, idle ? 16 * HEAD : HEAD, HEAD, HEAD, false, false);
            }
        }
        text(batch, (russian ? "Игрок " : "Player ") + (map.cityOwner(city) + 1), 12, 10, 280, Align.left, INK);
        text(batch, russian ? "Построек пока нет" : "No buildings yet", 12, 34, 280, Align.left, FAINT_INK);
        text(batch, (russian ? "Размер " : "Size ") + population, 846, 10, 130, Align.left, INK);
        text(batch, (russian ? "Работают " : "Working ") + working + (russian ? " из " : " of ") + population,
                846, 34, 170, Align.left, FAINT_INK);
        text(batch, (russian ? "Ход " : "Turn ") + map.turn(), 846, 58, 130, Align.left, FAINT_INK);

        // Низ слева: производство и запас еды.
        text(batch, russian ? "Производство" : "Production", 8, 518, 140, Align.center,
                productionHover ? HOT_INK : INK);
        int build = map.cityBuild(city);
        if (build == MapSnapshot.NONE) {
            text(batch, russian ? "ничего не строится" : "nothing is built", 8, 544, 140, Align.center, FAINT_INK);
        } else {
            String id = map.unitTypes().get(build).id();
            int cost = map.unitTypes().get(build).cost();
            int turns = map.cityBuildTurns(city);
            units.drawIcon(batch, font, id, sx(8 + 46), sy(540 + 48), 48 * scale);
            text(batch, Civ3UnitRenderer.displayName(id), 8, 594, 140, Align.center, productionHover ? HOT_INK : INK);
            // Накопленные щиты — рядами по десять, как в ящике производства оригинала.
            int shown = Math.min(map.cityShieldStock(city), 40);
            for (int i = 0; i < shown; i++) {
                icon(batch, SHIELD, 14 + i % 10 * 13, 616 + i / 10 * 15, 13);
            }
            int rows = Math.max(1, (shown + 9) / 10);
            text(batch, map.cityShieldStock(city) + " / " + cost, 8, 620 + rows * 15, 140, Align.center, INK);
            int needs = map.unitTypes().get(build).populationCost();
            String when = turns < 0 ? (russian ? "щитов нет" : "no shields")
                    : needs >= map.cityPopulation(city) && turns == 1 ? (russian ? "ждёт жителей" : "needs citizens")
                    : (russian ? "через " : "in ") + turns + (russian ? " ход." : turns == 1 ? " turn" : " turns");
            text(batch, when, 8, 640 + rows * 15, 140, Align.center, FAINT_INK);
        }
        text(batch, "+" + map.cityShields(city) + (russian ? " щит. за ход" : " shields a turn"), 8, 692, 140,
                Align.center, INK);

        text(batch, russian ? "Еда" : "Food", 158, 518, 120, Align.center, INK);
        // Запас еды — хлебами по пять в ряд, как в амбаре оригинала.
        for (int i = 0; i < stock; i++) {
            icon(batch, FOOD, 164 + i % 5 * 22, 544 + i / 5 * 20, 18);
        }
        int rows = Math.max(1, (box + 4) / 5);
        text(batch, stock + " / " + box, 158, 548 + rows * 20, 120, Align.center, INK);
        text(batch, (surplus > 0 ? "+" : "") + surplus + (russian ? " за ход" : " a turn"), 158, 568 + rows * 20, 120,
                Align.center, surplus < 0 ? Color.FIREBRICK : INK);
        String growth = surplus > 0
                ? (russian ? "рост через " : "grows in ") + (box - stock + surplus - 1) / surplus
                : surplus < 0 ? (russian ? "голод" : "starving") : (russian ? "не растёт" : "no growth");
        text(batch, growth, 158, 588 + rows * 20, 120, Align.center, FAINT_INK);

        // Полосы: щиты, торговля и на что она идёт. Науки и роскоши пока нет — вся торговля в казну.
        row(batch, SHIELD, map.cityShields(city), 294, 524, 560, 20);
        text(batch, Integer.toString(map.cityShields(city)), 916, 524, 60, Align.left, INK);
        row(batch, COMMERCE, map.cityCommerce(city), 294, 570, 470, 20);
        text(batch, Integer.toString(map.cityCommerce(city)), 786, 570, 60, Align.left, INK);
        row(batch, LUXURY, 0, 294, 628, 380, 18);
        row(batch, COMMERCE, map.cityCommerce(city), 294, 658, 380, 18);
        row(batch, SCIENCE, 0, 294, 690, 380, 18);
        text(batch, russian ? "роскошь 0" : "luxury 0", 690, 628, 80, Align.left, FAINT_INK);
        text(batch, (russian ? "казна " : "taxes ") + map.cityCommerce(city), 690, 658, 80, Align.left, INK);
        text(batch, russian ? "наука 0" : "science 0", 690, 690, 80, Align.left, FAINT_INK);

        // Низ справа: гарнизон — юниты, стоящие в городе.
        text(batch, russian ? "Гарнизон" : "Garrison", 776, 612, 120, Align.left, INK);
        int slot = 0;
        for (int unit = map.firstUnitAt(map.cityTile(city)); unit != MapSnapshot.NONE; unit = map.nextUnit(unit)) {
            units.drawIcon(batch, font, map.unitDef(unit).id(), sx(776 + slot % 3 * 40), sy(636 + slot / 3 * 40 + 36),
                    36 * scale);
            slot++;
        }
        if (slot == 0) {
            text(batch, russian ? "пусто" : "empty", 776, 636, 120, Align.left, FAINT_INK);
        }
        text(batch, russian ? "Щелчок по клетке — поставить или снять жителя  ·  по производству — выбрать, что строить"
                        : "Click a tile to place or remove a citizen  ·  click production to choose what to build",
                160, 722, 610, Align.center, FAINT_INK);
        text(batch, russian ? "по городу — расставить заново  ·  Enter — конец хода  ·  Esc — закрыть"
                : "the city: reassign  ·  Enter ends the turn  ·  Esc closes", 160, 742, 610, Align.center, FAINT_INK);
        batch.end();

        // Полоска цвета владельца под именем города.
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(ownerColor);
        shapes.rect(sx(303 + 150), sy(31), 107 * scale, 2 * scale);
        shapes.end();
        if (chooserOpen(city)) {
            drawChooser(shapes, batch, map, city, units, chooserHover);
        }
    }

    /** Список производства поверх окна с картой: значок, имя, цена в щитах и через сколько ходов будет готово. */
    private void drawChooser(ShapeRenderer shapes, SpriteBatch batch, MapSnapshot map, int city,
                             Civ3UnitRenderer units, int hover) {
        int rows = chooserRows(map, city);
        float height = CHOOSER_HEADER + rows * CHOOSER_ROW + 6;
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.45f);
        shapes.rect(sx(CHOOSER_X + 4), sy(CHOOSER_Y + height + 4), CHOOSER_W * scale, height * scale);
        shapes.setColor(PARCHMENT_EDGE);
        shapes.rect(sx(CHOOSER_X - 2), sy(CHOOSER_Y + height + 2), (CHOOSER_W + 4) * scale, (height + 4) * scale);
        shapes.setColor(PARCHMENT);
        shapes.rect(sx(CHOOSER_X), sy(CHOOSER_Y + height), CHOOSER_W * scale, height * scale);
        int row = 0;
        for (int type = 0; type < map.unitTypes().size() && row < rows; type++) {
            if (!map.cityCanBuild(city, type)) {
                continue;
            }
            if (type == hover || type == map.cityBuild(city)) {
                shapes.setColor(type == hover ? ROW_HOVER : ROW_CURRENT);
                shapes.rect(sx(CHOOSER_X + 3), sy(CHOOSER_Y + CHOOSER_HEADER + (row + 1) * CHOOSER_ROW),
                        (CHOOSER_W - 6) * scale, CHOOSER_ROW * scale);
            }
            row++;
        }
        shapes.end();

        batch.begin();
        batch.setColor(Color.WHITE);
        text(batch, russian ? "Что строить?" : "What shall we build?", CHOOSER_X, CHOOSER_Y + 8, CHOOSER_W,
                Align.center, INK);
        row = 0;
        for (int type = 0; type < map.unitTypes().size() && row < rows; type++) {
            if (!map.cityCanBuild(city, type)) {
                continue;
            }
            float top = CHOOSER_Y + CHOOSER_HEADER + row * CHOOSER_ROW;
            String id = map.unitTypes().get(type).id();
            int turns = map.cityBuildTurns(city, type);
            units.drawIcon(batch, font, id, sx(CHOOSER_X + 8), sy(top + 2 + 32), 32 * scale);
            text(batch, Civ3UnitRenderer.displayName(id), CHOOSER_X + 48, top + 11, 150, Align.left, INK);
            text(batch, map.unitTypes().get(type).cost() + (russian ? " щит.  ·  " : " sh.  ·  ")
                            + (turns < 0 ? "-" : Integer.toString(turns)) + (russian ? " ход." : " t."),
                    CHOOSER_X + 190, top + 11, CHOOSER_W - 200, Align.right, FAINT_INK);
            row++;
        }
        batch.end();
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
        heads.ifPresent(Texture::dispose);
        close.ifPresent(Texture::dispose);
    }
}
