package dev.game4x.renderproc;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.core.view.MapSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Экран города для режима с собственной графикой: окно посередине с шапкой (имя, размер, державa, стрелки к
 * соседним городам), сводкой «значок — число», рядом жителей, постройками и списком того, что город может
 * строить сейчас (щелчок по строке меняет производство). Карту под окном не показывает: клетки округи
 * переставляются на самой карте, как и без экрана города. Только рисует и отвечает «что под курсором» —
 * действие выполняет {@code PrototypeGame}.
 */
public final class ProcCityScreen {

    public static final int NONE = -1;
    public static final int ACTION_CLOSE = -2;
    public static final int ACTION_PREVIOUS = -3;
    public static final int ACTION_NEXT = -4;
    public static final int ACTION_HURRY = -5;
    public static final int ACTION_WORKERS = -6;

    /** Клетка округи под курсором: {@code AREA + номер клетки}. */
    public static final int AREA = 1_000_000;
    private static final float AREA_SCALE = 0.62f;
    private static final int W = 1040;
    private static final int H = 500;
    private static final int ROW = 24;
    private static final Color BACK = new Color(0.07f, 0.09f, 0.13f, 0.96f);
    private static final Color PANEL = new Color(0.13f, 0.17f, 0.23f, 1f);
    private static final Color BUTTON = new Color(0.22f, 0.32f, 0.44f, 1f);
    private static final Color HIGHLIGHT = new Color(0.30f, 0.46f, 0.62f, 1f);
    private static final Color GOLD = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color MUTED = new Color(0.65f, 0.7f, 0.78f, 1f);

    /** Где клетка относительно города на карте в точках экрана (ромб 128×64, как в проекции), с учётом заворота. */
    public interface Offset {
        float[] of(int city, int tile);
    }

    private final ProcSprites sprites;
    private int listScroll;

    public ProcCityScreen(ProcSprites sprites) {
        this.sprites = sprites;
    }

    private static float left(int width) {
        return (width - W) / 2f;
    }

    private static float bottom(int height) {
        return (height - H) / 2f;
    }

    /** Строки «можно строить»: номера в общем списке «типы юнитов, затем постройки». */
    public static List<Integer> offered(MapSnapshot map, int city) {
        List<Integer> items = new ArrayList<>();
        int units = map.unitTypes().size();
        for (int type = 0; type < units; type++) {
            if (map.cityCanBuild(city, type)) {
                items.add(type);
            }
        }
        for (int building = 0; building < map.buildings().size(); building++) {
            if (map.cityCanConstruct(city, building)) {
                items.add(units + building);
            }
        }
        return items;
    }

    private static int current(MapSnapshot map, int city) {
        int construction = map.cityConstruction(city);
        return construction == MapSnapshot.NONE ? map.cityBuild(city) : map.unitTypes().size() + construction;
    }

    private static String itemName(MapSnapshot map, int item) {
        int units = map.unitTypes().size();
        return item < units ? UnitNames.display(map.unitTypes().get(item).id())
                : map.buildings().get(item - units).name();
    }

    private static String itemIconCode(MapSnapshot map, int item) {
        int units = map.unitTypes().size();
        return item < units ? null : "1f3db";
    }

    private int rows() {
        return 13;
    }

    private float listX(int width) {
        return left(width) + W - 250;
    }

    private float rowTop(int height, int row) {
        return bottom(height) + H - 100 - row * ROW;
    }

    /** Прокрутка списка производства колесом. */
    public void scroll(int rows, MapSnapshot map, int city) {
        int max = Math.max(0, offered(map, city).size() - rows());
        listScroll = Math.max(0, Math.min(max, listScroll + rows));
    }

    public void reset() {
        listScroll = 0;
    }

    /**
     * Что под курсором: номер строки списка производства (от нуля и выше), {@code ACTION_*} или {@link #NONE}.
     * {@code mouseY} — от верхнего края окна.
     */
    public int hit(int mouseX, int mouseY, int width, int height, MapSnapshot map, int city) {
        float y = height - mouseY;
        float x0 = left(width);
        float y0 = bottom(height);
        if (inside(mouseX, y, x0 + W - 34, y0 + H - 34, 28, 28)) {
            return ACTION_CLOSE;
        }
        if (inside(mouseX, y, x0 + 10, y0 + H - 34, 28, 28)) {
            return ACTION_PREVIOUS;
        }
        if (inside(mouseX, y, x0 + 42, y0 + H - 34, 28, 28)) {
            return ACTION_NEXT;
        }
        if (inside(mouseX, y, x0 + 12, y0 + 14, 150, 30)) {
            return ACTION_HURRY;
        }
        if (inside(mouseX, y, x0 + 170, y0 + 14, 150, 30)) {
            return ACTION_WORKERS;
        }
        List<Integer> items = offered(map, city);
        for (int row = 0; row < rows() && listScroll + row < items.size(); row++) {
            if (inside(mouseX, y, listX(width), rowTop(height, row), 240, ROW - 2)) {
                return listScroll + row;
            }
        }
        if (offset != null) {
            int[] area = new int[dev.game4x.core.rules.CityRules.MAX_WORK_AREA];
            int count = map.cityWorkArea(city, area);
            float cx = areaCenterX(width);
            float cy = areaCenterY(height);
            for (int i = 0; i < count; i++) {
                float[] at = offset.of(city, area[i]);
                float dx = mouseX - (cx + at[0] * AREA_SCALE);
                float dy = y - (cy + at[1] * AREA_SCALE);
                if (Math.abs(dx) / (64 * AREA_SCALE) + Math.abs(dy) / (32 * AREA_SCALE) <= 1f) {
                    return AREA + area[i];
                }
            }
        }
        return NONE;
    }

    private Offset offset;

    public void setOffset(Offset offset) {
        this.offset = offset;
    }

    private float areaCenterX(int width) {
        return left(width) + 14 + 470 + 14 + 135;
    }

    private float areaCenterY(int height) {
        return bottom(height) + H / 2f - 10;
    }

    /** Номер в общем списке производства для строки списка, которую вернул {@link #hit}. */
    public int itemAt(int row, MapSnapshot map, int city) {
        List<Integer> items = offered(map, city);
        return row >= 0 && row < items.size() ? items.get(row) : NONE;
    }

    public boolean contains(int mouseX, int mouseY, int width, int height) {
        float y = height - mouseY;
        return inside(mouseX, y, left(width), bottom(height), W, H);
    }

    private static boolean inside(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, BitmapFont small, MapSnapshot map, int city,
              Color owner, int width, int height, int hover) {
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        float x0 = left(width);
        float y0 = bottom(height);
        List<Integer> items = offered(map, city);
        int building = current(map, city);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.55f);
        shapes.rect(0, 0, width, height);
        shapes.setColor(BACK);
        shapes.rect(x0, y0, W, H);
        shapes.setColor(owner);
        shapes.rect(x0, y0 + H - 44, W, 44);
        shapes.setColor(PANEL);
        shapes.rect(x0 + 10, y0 + 56, 470, H - 56 - 54);
        shapes.rect(listX(width) - 6, y0 + 56, 256, H - 56 - 54);
        button(shapes, x0 + W - 34, y0 + H - 34, 28, 28, hover == ACTION_CLOSE);
        button(shapes, x0 + 10, y0 + H - 34, 28, 28, hover == ACTION_PREVIOUS);
        button(shapes, x0 + 42, y0 + H - 34, 28, 28, hover == ACTION_NEXT);
        button(shapes, x0 + 12, y0 + 14, 150, 30, hover == ACTION_HURRY);
        button(shapes, x0 + 170, y0 + 14, 150, 30, hover == ACTION_WORKERS);
        for (int row = 0; row < rows() && listScroll + row < items.size(); row++) {
            int item = items.get(listScroll + row);
            boolean chosen = item == building;
            boolean hot = hover == listScroll + row;
            if (chosen || hot) {
                shapes.setColor(chosen ? HIGHLIGHT : BUTTON);
                shapes.rect(listX(width), rowTop(height, row), 240, ROW - 2);
            }
        }
        // Шкала накопленных щитов: заливка до стоимости текущего производства.
        int cost = building == MapSnapshot.NONE ? 0 : productionCost(map, city, building);
        if (cost > 0) {
            float part = Math.min(1f, map.cityShieldStock(city) / (float) cost);
            shapes.setColor(0.12f, 0.15f, 0.2f, 1f);
            shapes.rect(x0 + 24, y0 + H - 134, 440, 12);
            shapes.setColor(0.85f, 0.6f, 0.2f, 1f);
            shapes.rect(x0 + 24, y0 + H - 134, 440 * part, 12);
        }
        // Рост: еда к порогу.
        int growth = map.cityGrowthFood(city);
        if (growth > 0) {
            float part = Math.max(0f, Math.min(1f, map.cityFoodStock(city) / (float) growth));
            shapes.setColor(0.12f, 0.15f, 0.2f, 1f);
            shapes.rect(x0 + 24, y0 + H - 94, 440, 12);
            shapes.setColor(0.4f, 0.75f, 0.35f, 1f);
            shapes.rect(x0 + 24, y0 + H - 94, 440 * part, 12);
        }
        shapes.end();
        batch.begin();
        int population = map.cityPopulation(city);
        font.setColor(Color.WHITE);
        font.draw(batch, map.cityName(city) + "  (size " + population + ")", x0 + 82, y0 + H - 14, W - 130,
                Align.left, false);
        small.setColor(Color.WHITE);
        small.draw(batch, map.playerName(map.cityOwner(city)), x0 + 82, y0 + H - 32, 300, Align.left, false);
        small.draw(batch, "<", x0 + 10, y0 + H - 14, 28, Align.center, false);
        small.draw(batch, ">", x0 + 42, y0 + H - 14, 28, Align.center, false);
        small.draw(batch, "X", x0 + W - 34, y0 + H - 14, 28, Align.center, false);
        small.draw(batch, "Hurry production", x0 + 12, y0 + 34, 150, Align.center, false);
        small.draw(batch, "Auto-assign workers", x0 + 170, y0 + 34, 150, Align.center, false);

        float top = y0 + H - 64;
        font.setColor(GOLD);
        font.draw(batch, "Growth", x0 + 24, top, 200, Align.left, false);
        font.draw(batch, "Production", x0 + 24, top - 44, 200, Align.left, false);
        int surplus = map.cityFoodSurplus(city);
        small.setColor(Color.WHITE);
        small.draw(batch, map.cityFoodStock(city) + " / " + growth + "   (" + (surplus >= 0 ? "+" : "") + surplus
                + " per turn)", x0 + 120, top - 1, 340, Align.right, false);
        String making = building == MapSnapshot.NONE ? "nothing" : itemName(map, building);
        small.draw(batch, making + "   " + map.cityShieldStock(city) + " / " + (cost > 0 ? cost : "-") + "   "
                + turnsText(map, city, building), x0 + 120, top - 43, 340, Align.right, false);

        // Сводка: значок и число.
        float rowY = y0 + H - 170;
        stat(batch, small, "1f33e", "Food", map.cityFood(city), x0 + 24, rowY);
        stat(batch, small, "1f528", "Shields", map.cityShields(city), x0 + 24 + 150, rowY);
        stat(batch, small, "1f4b0", "Gold", map.cityTaxes(city), x0 + 24 + 300, rowY);
        stat(batch, small, "1f52c", "Science", map.cityScience(city), x0 + 24, rowY - 30);
        stat(batch, small, "1f48e", "Luxury", map.cityLuxury(city), x0 + 24 + 150, rowY - 30);
        stat(batch, small, "1f3a8", "Culture", map.cityCulture(city), x0 + 24 + 300, rowY - 30);

        // Жители.
        float faceY = rowY - 100;
        font.setColor(GOLD);
        font.draw(batch, "Citizens", x0 + 24, faceY + 40, 200, Align.left, false);
        batch.end();
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        int happy = map.cityHappy(city);
        int content = map.cityContent(city);
        int unhappy = map.cityUnhappy(city);
        int entertainers = map.cityEntertainers(city);
        int drawn = 0;
        float step = Math.min(22f, 440f / Math.max(1, population));
        for (int kind = 0; kind < 4; kind++) {
            int count = kind == 0 ? happy : kind == 1 ? content : kind == 2 ? unhappy : entertainers;
            Color face = kind == 0 ? new Color(0.95f, 0.85f, 0.2f, 1f) : kind == 1 ? new Color(0.5f, 0.8f, 0.5f, 1f)
                    : kind == 2 ? new Color(0.85f, 0.3f, 0.3f, 1f) : new Color(0.7f, 0.5f, 0.95f, 1f);
            for (int i = 0; i < count; i++, drawn++) {
                float cx = x0 + 34 + drawn * step + kind * 6;
                shapes.setColor(face);
                shapes.circle(cx, faceY - 4, 8);
                shapes.setColor(0.1f, 0.1f, 0.1f, 1f);
                shapes.rect(cx - 3, faceY - 1, 2, 2);
                shapes.rect(cx + 1, faceY - 1, 2, 2);
            }
        }
        shapes.end();
        batch.begin();
        small.setColor(MUTED);
        small.draw(batch, happy + " happy, " + content + " content, " + unhappy + " unhappy, " + entertainers
                + " entertainers" + (map.cityDisorder(city) ? "  —  CIVIL DISORDER" : map.cityCelebrating(city)
                ? "  —  celebrating" : ""), x0 + 24, faceY - 20, 440, Align.left, false);

        // Постройки.
        float buildingsTop = faceY - 44;
        font.setColor(GOLD);
        font.draw(batch, "Buildings", x0 + 24, buildingsTop, 200, Align.left, false);
        int column = 0;
        int line = 0;
        small.setColor(Color.WHITE);
        TextureRegion house = sprites.emoji("1f3db");
        for (int i = 0; i < map.buildings().size(); i++) {
            if (!map.cityHasBuilding(city, i)) {
                continue;
            }
            float bx = x0 + 24 + column * 150;
            float by = buildingsTop - 24 - line * 20;
            if (by < y0 + 60) {
                break;
            }
            if (house != null) {
                batch.draw(house, bx, by - 14, 14, 14);
            }
            small.draw(batch, map.buildings().get(i).name(), bx + 18, by, 130, Align.left, false);
            if (++column == 3) {
                column = 0;
                line++;
            }
        }

        // Список производства.
        font.setColor(GOLD);
        font.draw(batch, "Build", listX(width), y0 + H - 62, 200, Align.left, false);
        for (int row = 0; row < rows() && listScroll + row < items.size(); row++) {
            int item = items.get(listScroll + row);
            small.setColor(Color.WHITE);
            int units = map.unitTypes().size();
            TextureRegion icon = item < units ? sprites.unitIcon(map.unitTypes().get(item).id())
                    : sprites.emoji("1f3db");
            float ry = rowTop(height, row);
            if (icon != null) {
                batch.draw(icon, listX(width) + 4, ry + 2, 18, 18);
            }
            small.draw(batch, itemName(map, item), listX(width) + 28, ry + 17, 150, Align.left, false);
            small.draw(batch, productionCostOf(map, city, item) + "", listX(width) + 180, ry + 17, 54, Align.right,
                    false);
        }
        if (items.size() > rows()) {
            small.setColor(MUTED);
            small.draw(batch, "Scroll for more", listX(width), y0 + 66, 240, Align.center, false);
        }
        batch.end();
        drawArea(shapes, batch, small, map, city, width, height, hover);
    }

    /** Округа города ромбами: занятые — зелёные, чужие — красные, свободные — серые; щелчок ставит или снимает жителя. */
    private void drawArea(ShapeRenderer shapes, SpriteBatch batch, BitmapFont small, MapSnapshot map, int city,
                          int width, int height, int hover) {
        if (offset == null) {
            return;
        }
        int[] area = new int[dev.game4x.core.rules.CityRules.MAX_WORK_AREA];
        int count = map.cityWorkArea(city, area);
        float cx = areaCenterX(width);
        float cy = areaCenterY(height);
        float hw = 64 * AREA_SCALE;
        float hh = 32 * AREA_SCALE;
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(PANEL);
        shapes.rect(left(width) + 14 + 470 + 14 - 6, bottom(height) + 56, 282, H - 56 - 54);
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            float[] at = offset.of(city, tile);
            int worker = map.tileWorker(tile);
            boolean mine = worker == city || map.cityAt(tile) == city;
            Color color = mine ? new Color(0.25f, 0.55f, 0.28f, 1f) : worker != MapSnapshot.NONE
                    ? new Color(0.55f, 0.28f, 0.25f, 1f) : new Color(0.28f, 0.32f, 0.38f, 1f);
            if (hover == AREA + tile) {
                color = color.cpy().lerp(Color.WHITE, 0.35f);
            }
            float x = cx + at[0] * AREA_SCALE;
            float y = cy + at[1] * AREA_SCALE;
            shapes.setColor(color);
            shapes.triangle(x - hw, y, x, y + hh, x + hw, y);
            shapes.triangle(x - hw, y, x, y - hh, x + hw, y);
            shapes.setColor(0.07f, 0.09f, 0.13f, 1f);
            shapes.rectLine(x - hw, y, x, y + hh, 1.5f);
            shapes.rectLine(x, y + hh, x + hw, y, 1.5f);
            shapes.rectLine(x + hw, y, x, y - hh, 1.5f);
            shapes.rectLine(x, y - hh, x - hw, y, 1.5f);
        }
        shapes.end();
        batch.begin();
        small.setColor(GOLD);
        small.draw(batch, "Worked tiles (click)", left(width) + 14 + 470 + 14, bottom(height) + H - 62, 270,
                Align.center, false);
        small.setColor(Color.WHITE);
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            float[] at = offset.of(city, tile);
            String yield = tile == map.cityTile(city) ? "City" : map.tileFood(tile) + "/" + map.tileShields(tile)
                    + "/" + map.tileCommerce(tile);
            small.draw(batch, yield, cx + at[0] * AREA_SCALE - hw, cy + at[1] * AREA_SCALE + 5, 2 * hw,
                    Align.center, false);
        }
        small.setColor(MUTED);
        small.draw(batch, "food / shields / trade", left(width) + 14 + 470 + 14, bottom(height) + 78, 270,
                Align.center, false);
        batch.end();
    }

    private static void button(ShapeRenderer shapes, float x, float y, float w, float h, boolean hot) {
        shapes.setColor(hot ? HIGHLIGHT : BUTTON);
        shapes.rect(x, y, w, h);
    }

    private void stat(SpriteBatch batch, BitmapFont small, String code, String label, int value, float x, float y) {
        TextureRegion icon = sprites.emoji(code);
        if (icon != null) {
            batch.draw(icon, x, y - 16, 20, 20);
        }
        small.setColor(MUTED);
        small.draw(batch, label, x + 26, y, 70, Align.left, false);
        small.setColor(Color.WHITE);
        small.draw(batch, String.valueOf(value), x + 96, y, 40, Align.right, false);
    }

    private static int productionCost(MapSnapshot map, int city, int item) {
        return map.cityBuildCost(city) > 0 && item == current(map, city) ? map.cityBuildCost(city)
                : productionCostOf(map, city, item);
    }

    private static int productionCostOf(MapSnapshot map, int city, int item) {
        int units = map.unitTypes().size();
        return item < units ? map.unitTypes().get(item).cost() : map.cityBuildingCost(city, item - units);
    }

    private static String turnsText(MapSnapshot map, int city, int item) {
        if (item == MapSnapshot.NONE) {
            return "";
        }
        int units = map.unitTypes().size();
        int turns = item < units ? map.cityBuildTurns(city, item) : map.cityConstructionTurns(city, item - units);
        return turns < 0 ? "(never)" : "(" + turns + (turns == 1 ? " turn)" : " turns)");
    }
}
