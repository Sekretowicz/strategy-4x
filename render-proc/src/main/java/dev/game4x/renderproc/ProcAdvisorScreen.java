package dev.game4x.renderproc;

import dev.game4x.rendercommon.UnitNames;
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
 * Экраны шести советников для режима с собственной графикой: одно окно с закладками (F1–F6 или щелчок),
 * внутри — таблицы и строки текста из снимка мира. Внутренние: города (щелчок открывает город), казна,
 * армия по типам, державы (контакт, война, отношение), культура городов, наука (текущая технология и список
 * доступных — щелчок ставит её изучаться). Только рисует и отвечает, что под курсором; действие выполняет
 * {@code PrototypeGame}.
 */
public final class ProcAdvisorScreen {

    public static final int NONE = -1;
    public static final int ACTION_CLOSE = -2;
    /** Закладки возвращаются как {@code TAB + номер}, города и технологии — {@code CITY + номер}, {@code TECH + номер}. */
    public static final int TAB = 1000;
    public static final int CITY = 2000;
    public static final int TECH = 100000;
    /** Щелчок по державе на странице внешнего советника: {@code TALK + номер} — начать переговоры. */
    public static final int TALK = 200000;
    /** Щелчки на закладке «Trade»: ставка науки, ставка роскоши, революция. */
    public static final int RATE_SCIENCE = 300000;
    public static final int RATE_LUXURY = 300001;
    public static final int REVOLUTION = 300002;
    /** Закладка эпохи на странице науки: {@code ERA_TAB + номер эпохи}. */
    public static final int ERA_TAB = 300010;
    /** Щелчок по строке «View by» у военного советника: переключить «по юнитам» и «по городам». */
    public static final int ARMY_VIEW = 300003;
    /** Щелчок по строке города на странице культуры (не по имени): показать справа его постройки. */
    public static final int CULTURE_PICK = 500000;

    private static final String[] NAMES = {"Domestic", "Trade", "Military", "Foreign", "Cultural", "Science"};
    private static final String[] CODES = {"1f3e0", "1f4b0", "1f6e1", "1f451", "1f3a8", "1f52c"};
    private static final int W = 900;
    private static final int H = 560;
    private static final int ROW = 22;
    private static final Color BACK = new Color(0.16f, 0.11f, 0.07f, 0.97f);
    private static final Color PANEL = new Color(0.24f, 0.17f, 0.11f, 1f);
    private static final Color BUTTON = new Color(0.40f, 0.29f, 0.17f, 1f);
    private static final Color HIGHLIGHT = new Color(0.58f, 0.43f, 0.20f, 1f);
    private static final Color GOLD = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color MUTED = new Color(0.72f, 0.66f, 0.55f, 1f);
    private static final Color SCIENCE_FILL = new Color(0.30f, 0.55f, 0.85f, 1f);
    private static final Color LUXURY_FILL = new Color(0.85f, 0.55f, 0.75f, 1f);
    private static final Color TAX_FILL = new Color(0.85f, 0.70f, 0.25f, 1f);

    /** Ползунки науки и развлечений на странице внутреннего советника, как в оригинале: 0..100 % шагом 10. */
    public static final int SCIENCE_SLIDER = 0;
    public static final int LUXURY_SLIDER = 1;
    private static final int SLIDER_W = 300;
    private static final int SLIDER_H = 16;
    private static final int TOP_BOX = 128;
    /** Веса столбцов таблицы городов: имя, размер, еда, щиты, торговля, жители, наука, казна, строится. */
    private static final float[] CITY_WEIGHTS = {1.5f, 0.6f, 0.7f, 0.8f, 0.7f, 1.1f, 0.8f, 0.7f, 2.1f};

    private final ProcSprites sprites;
    private int kind = NONE;
    private int scroll;
    /** Военный советник: false — армия по типам юнитов, true — гарнизоны по городам. */
    private boolean armyByCity;
    /** Город, чьи постройки показаны на странице культуры; -1 — никакой. */
    private int culturePick = -1;
    private Color[] playerColors;
    private static final int MAP_W = 300;
    private static final int MAP_H = 140;
    private static final int TOP_MAP = 165;
    /** Места рамок технологий из .biq: id → {x, y} на экране оригинала 1024×768; пусто — раскладка своя. */
    private java.util.Map<String, int[]> positions = java.util.Map.of();
    private java.util.List<dev.game4x.core.data.TechDef> laidOut;
    private java.util.Map<String, int[]> laidOutFor;
    /** Места рамок, «проектные» точки: по технологиям списка. */
    private int[] designX = new int[0];
    private int[] designY = new int[0];
    private int eraCount = 1;
    /** Какая эпоха показана; -1 — эпоха игрока, пока он не листал. */
    private int shownEra = -1;
    /** Эпоха игрока по последнему кадру: с неё начинает листание колесом. */
    private int currentEra;
    private float minX;
    private float minY;
    private float spanX = 1;
    private float spanY = 1;
    private static final float DESIGN_BOX_W = 156;
    private static final float DESIGN_BOX_H = 58;
    private static final int ERA_TAB_H = 28;
    private static final int ERA_TAB_W = 210;
    private static final String[] ERA_NAMES = {"Ancient Times", "Middle Ages", "Industrial Ages", "Modern Times"};

    public ProcAdvisorScreen(ProcSprites sprites) {
        this.sprites = sprites;
    }

    public boolean isOpen() {
        return kind != NONE;
    }

    public int kind() {
        return kind;
    }

    /** Места рамок из сценария ({@code Civ3Scenario.techPositions}); без них дерево раскладывается само. */
    public void setTechPositions(java.util.Map<String, int[]> positions) {
        this.positions = positions == null ? java.util.Map.of() : positions;
        laidOut = null;
    }

    /** Показать эпоху (страницу дерева технологий). */
    public void showEra(int era) {
        shownEra = Math.max(0, era);
    }

    public void open(int advisor) {
        if (advisor != kind) {
            scroll = 0;
            shownEra = -1;
            culturePick = -1;
        }
        kind = advisor;
    }

    public void close() {
        kind = NONE;
    }

    public void setArmyByCity(boolean byCity) {
        armyByCity = byCity;
    }

    /** Цвета игроков по номерам (массив меняется хозяином на месте). */
    public void setPlayerColors(Color[] colors) {
        this.playerColors = colors;
    }

    public void pickCultureCity(int city) {
        culturePick = culturePick == city ? -1 : city;
    }

    private Color colorOf(int player) {
        return playerColors != null && player >= 0 && player < playerColors.length ? playerColors[player] : Color.GRAY;
    }

    public void toggleArmyView() {
        armyByCity = !armyByCity;
        scroll = 0;
    }

    public void scroll(int rows) {
        if (kind == 5) {
            shownEra = Math.max(0, Math.min(eraCount - 1, (shownEra < 0 ? currentEra : shownEra) + rows));
            return;
        }
        scroll = Math.max(0, scroll + rows);
    }

    private static float left(int width) {
        return (width - W) / 2f;
    }

    private static float bottom(int height) {
        return (height - H) / 2f;
    }

    private static boolean inside(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static float tabX(int width, int tab) {
        return left(width) + 10 + tab * 142;
    }

    /** Одна строка таблицы: что показать по колонкам и что вернуть при щелчке ({@link #NONE} — ничего). */
    private record Row(String[] cells, int action, boolean header, String icon) {
        Row(String[] cells, int action, boolean header) {
            this(cells, action, header, null);
        }
    }

    private List<Row> rows(MapSnapshot map, int player) {
        List<Row> rows = new ArrayList<>();
        switch (kind) {
            case 0 -> {
                rows.add(head("City", "Size", "Food", "Shields", "Trade", "Mood h/c/u", "Science", "Gold", "Building"));
                for (int city = 0; city < map.cityCount(); city++) {
                    if (map.cityOwner(city) != player) {
                        continue;
                    }
                    int construction = map.cityConstruction(city);
                    int build = map.cityBuild(city);
                    String making = construction != MapSnapshot.NONE ? map.buildings().get(construction).name()
                            : build != MapSnapshot.NONE ? UnitNames.display(map.unitTypes().get(build).id())
                            : "-";
                    rows.add(new Row(new String[]{map.cityName(city), "" + map.cityPopulation(city),
                            (map.cityFoodSurplus(city) >= 0 ? "+" : "") + map.cityFoodSurplus(city), "" + map.cityShields(city),
                            "" + map.cityCommerce(city), map.cityHappy(city) + "/" + map.cityContent(city) + "/"
                            + map.cityUnhappy(city) + (map.cityDisorder(city) ? " !" : ""),
                            "" + map.cityScience(city), "" + map.cityTaxes(city), making}, CITY + city, false));
                }
            }
            case 1 -> {
                // Страница рисуется целиком в drawTrade: значки ресурсов и списки городов.
            }
            case 2 -> {
                rows.add(new Row(new String[]{"View by:  " + (armyByCity ? "City" : "Unit") + "   (click to switch to "
                        + (armyByCity ? "Unit" : "City") + ")", "", "", "", "", "", ""}, ARMY_VIEW, false));
                if (armyByCity) {
                    cityArmies(rows, map, player);
                    break;
                }
                rows.add(head("Unit type", "Count", "Attack", "Defense", "Moves", "Cost", ""));
                int[] counts = new int[map.unitTypes().size()];
                for (int unit = 0; unit < map.unitSlots(); unit++) {
                    if (map.unitExists(unit) && map.unitOwner(unit) == player) {
                        counts[map.unitTypeIndex(unit)]++;
                    }
                }
                for (int type = 0; type < counts.length; type++) {
                    if (counts[type] > 0) {
                        var def = map.unitTypes().get(type);
                        rows.add(new Row(new String[]{"      " + UnitNames.display(def.id()), "" + counts[type],
                                "" + def.attack(), "" + def.defense(), "" + def.moves(), "" + def.cost(), ""},
                                NONE, false, def.id()));
                    }
                }
                if (rows.size() == 1) {
                    rows.add(text("You have no units."));
                }
                rows.add(text(" "));
                rows.add(head("Rival armies", "Units", "Attack", "Defense", "", "", ""));
                int headerAt = rows.size();
                for (int other = 0; other < map.playerCount(); other++) {
                    if (other == player || map.playerDefeated(other) || other == map.barbarianPlayer()
                            || !map.hasContact(player, other)) {
                        continue;
                    }
                    int units = 0;
                    int attack = 0;
                    int defense = 0;
                    for (int unit = 0; unit < map.unitSlots(); unit++) {
                        if (map.unitExists(unit) && map.unitOwner(unit) == other) {
                            var def = map.unitTypes().get(map.unitTypeIndex(unit));
                            units++;
                            attack += def.attack();
                            defense += def.defense();
                        }
                    }
                    rows.add(new Row(new String[]{map.playerName(other) + (map.atWar(player, other) ? " (war)" : ""),
                            "" + units, "" + attack, "" + defense, "", "", ""}, NONE, false));
                }
                if (rows.size() == headerAt) {
                    rows.add(text("No contact with other civilizations yet."));
                }
            }
            case 3 -> {
                // Рисуется кругом в drawForeign.
            }
            case 4 -> {
                rows.add(head("City", "Culture", "Per turn", "Borders", "Next border", "", ""));
                for (int city = 0; city < map.cityCount(); city++) {
                    if (map.cityOwner(city) == player) {
                        rows.add(new Row(new String[]{map.cityName(city), "" + map.cityCulture(city),
                                "" + map.cityCultureGain(city), "" + map.cityBorderLevel(city), "", "", ""},
                                CITY + city, false));
                    }
                }
            }
            default -> {
                int research = map.playerResearch(player);
                rows.add(text("Researching: " + (research == MapSnapshot.NONE ? "nothing"
                        : map.techs().get(research).name() + " (" + map.playerResearchTurns(player) + " turns)")
                        + "     " + map.playerScience(player) + " beakers per turn"));
                int known = 0;
                for (int tech = 0; tech < map.techs().size(); tech++) {
                    known += map.playerKnows(player, tech) ? 1 : 0;
                }
                rows.add(text("Known technologies: " + known + " of " + map.techs().size()
                        + ".  Click a blue box to research it; pick an era below or use the wheel."));
            }
        }
        if ((kind == 0 || kind == 4) && rows.size() == 1) {
            rows.add(text("You have no cities yet."));
        }
        return rows;
    }

    /** Армия по городам: гарнизон каждого своего города, сумма атаки и защиты и что город строит. */
    private static void cityArmies(List<Row> rows, MapSnapshot map, int player) {
        rows.add(head("City", "Units", "Attack", "Defense", "Garrison", "", "Building"));
        int cities = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) != player) {
                continue;
            }
            cities++;
            int units = 0;
            int attack = 0;
            int defense = 0;
            for (int unit = 0; unit < map.unitSlots(); unit++) {
                if (map.unitExists(unit) && map.unitOwner(unit) == player && map.unitTile(unit) == map.cityTile(city)) {
                    var def = map.unitTypes().get(map.unitTypeIndex(unit));
                    units++;
                    attack += def.attack();
                    defense += def.defense();
                }
            }
            int build = map.cityBuild(city);
            int construction = map.cityConstruction(city);
            String making = construction != MapSnapshot.NONE ? map.buildings().get(construction).name()
                    : build != MapSnapshot.NONE ? UnitNames.display(map.unitTypes().get(build).id()) : "-";
            rows.add(new Row(new String[]{map.cityName(city), "" + units, "" + attack, "" + defense, "", "", making},
                    CITY + city, false));
        }
        if (cities == 0) {
            rows.add(text("You have no cities yet."));
        }
    }

    private static Row head(String... cells) {
        return new Row(cells, NONE, true);
    }

    private static Row text(String line) {
        return new Row(new String[]{line, "", "", "", "", "", ""}, NONE, false);
    }

    /** Места рамок в проектных точках: из .biq, а у технологии без места — столбцы по цепочке требований эпохи. */
    private void layout(MapSnapshot map) {
        if (laidOut == map.techs() && laidOutFor == positions) {
            return;
        }
        laidOut = map.techs();
        laidOutFor = positions;
        int count = laidOut.size();
        java.util.Map<String, Integer> index = new java.util.TreeMap<>();
        eraCount = 1;
        for (int i = 0; i < count; i++) {
            index.put(laidOut.get(i).id(), i);
            eraCount = Math.max(eraCount, laidOut.get(i).era() + 1);
        }
        int[] depth = new int[count];
        for (int pass = 0; pass < count; pass++) {
            boolean changed = false;
            for (int i = 0; i < count; i++) {
                for (String requirement : laidOut.get(i).requires()) {
                    Integer at = index.get(requirement);
                    if (at != null && laidOut.get(at).era() == laidOut.get(i).era() && depth[at] + 1 > depth[i]) {
                        depth[i] = depth[at] + 1;
                        changed = true;
                    }
                }
            }
            if (!changed) {
                break;
            }
        }
        designX = new int[count];
        designY = new int[count];
        int[][] used = new int[eraCount][count + 1];
        for (int i = 0; i < count; i++) {
            int[] at = positions.get(laidOut.get(i).id());
            if (at != null) {
                designX[i] = at[0];
                designY[i] = at[1];
            } else {
                int row = used[laidOut.get(i).era()][depth[i]]++;
                designX[i] = 75 + depth[i] * 180;
                designY[i] = 70 + row * 85;
            }
        }
        minX = Float.MAX_VALUE;
        minY = Float.MAX_VALUE;
        float maxX = 0;
        float maxY = 0;
        for (int i = 0; i < count; i++) {
            minX = Math.min(minX, designX[i]);
            minY = Math.min(minY, designY[i]);
            maxX = Math.max(maxX, designX[i] + DESIGN_BOX_W);
            maxY = Math.max(maxY, designY[i] + DESIGN_BOX_H);
        }
        spanX = Math.max(1, maxX - minX);
        spanY = Math.max(1, maxY - minY);
    }

    private int era(MapSnapshot map, int player) {
        currentEra = Math.max(0, Math.min(eraCount - 1, map.playerEra(player)));
        return Math.max(0, Math.min(eraCount - 1,
                shownEra >= 0 ? shownEra : map.playerEra(player)));
    }

    private float treeLeft(int width) {
        return left(width) + 14;
    }

    /** Низ самого дерева: под ним полоса закладок эпох. */
    private float treeBottom(int height) {
        return bottom(height) + 14 + ERA_TAB_H + 6;
    }

    private float treeWidth() {
        return W - 28;
    }

    private float treeHeight() {
        return H - 120 - ERA_TAB_H - 6;
    }

    private float scaleX() {
        return (treeWidth() - 16) / spanX;
    }

    private float scaleY() {
        return (treeHeight() - 16) / spanY;
    }

    private float boxW() {
        return DESIGN_BOX_W * scaleX();
    }

    private float boxH() {
        return DESIGN_BOX_H * scaleY();
    }

    private float boxX(int width, int tech) {
        return treeLeft(width) + 8 + (designX[tech] - minX) * scaleX();
    }

    private float boxY(int height, int tech) {
        return treeBottom(height) + treeHeight() - 8 - boxH() - (designY[tech] - minY) * scaleY();
    }

    private float eraTabX(int width, int era) {
        return treeLeft(width) + era * (ERA_TAB_W + 6);
    }

    private static String eraName(int era, int count) {
        return count == ERA_NAMES.length ? ERA_NAMES[era] : "Era " + (era + 1);
    }

    private int treeHit(MapSnapshot map, int player, int width, int height, int mouseX, float y) {
        layout(map);
        for (int era = 0; era < eraCount; era++) {
            if (inside(mouseX, y, eraTabX(width, era), bottom(height) + 14, ERA_TAB_W, ERA_TAB_H)) {
                return ERA_TAB + era;
            }
        }
        if (!inside(mouseX, y, treeLeft(width), treeBottom(height), treeWidth(), treeHeight())) {
            return NONE;
        }
        int era = era(map, player);
        for (int tech = 0; tech < laidOut.size(); tech++) {
            if (laidOut.get(tech).era() == era
                    && inside(mouseX, y, boxX(width, tech), boxY(height, tech), boxW(), boxH())) {
                return TECH + tech;
            }
        }
        return NONE;
    }

    private void drawTree(ShapeRenderer shapes, SpriteBatch batch, BitmapFont small, MapSnapshot map, int player,
                          int width, int height, int hover) {
        layout(map);
        int era = era(map, player);
        int researching = map.playerResearch(player);
        java.util.Map<String, Integer> index = new java.util.TreeMap<>();
        for (int i = 0; i < laidOut.size(); i++) {
            index.put(laidOut.get(i).id(), i);
        }
        float bw = boxW();
        float bh = boxH();
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (int tech = 0; tech < laidOut.size(); tech++) {
            if (laidOut.get(tech).era() != era) {
                continue;
            }
            for (String requirement : laidOut.get(tech).requires()) {
                Integer from = index.get(requirement);
                if (from == null || laidOut.get(from).era() != era) {
                    continue;
                }
                shapes.setColor(map.playerKnows(player, from) ? new Color(0.35f, 0.7f, 0.4f, 1f)
                        : new Color(0.35f, 0.4f, 0.5f, 1f));
                float fx = boxX(width, from);
                float fy = boxY(height, from);
                float tx = boxX(width, tech);
                float ty = boxY(height, tech);
                if (tx >= fx + bw + 6) {
                    float y1 = fy + bh / 2f;
                    float y2 = ty + bh / 2f;
                    float mid = (fx + bw + tx) / 2f;
                    shapes.rectLine(fx + bw, y1, mid, y1, 1.5f);
                    shapes.rectLine(mid, y1, mid, y2, 1.5f);
                    shapes.rectLine(mid, y2, tx, y2, 1.5f);
                } else {
                    // Рамки одна над другой: от края к краю по вертикали.
                    float x1 = fx + bw / 2f;
                    float x2 = tx + bw / 2f;
                    boolean down = ty < fy;
                    float y1 = down ? fy : fy + bh;
                    float y2 = down ? ty + bh : ty;
                    float mid = (y1 + y2) / 2f;
                    shapes.rectLine(x1, y1, x1, mid, 1.5f);
                    shapes.rectLine(x1, mid, x2, mid, 1.5f);
                    shapes.rectLine(x2, mid, x2, y2, 1.5f);
                }
            }
        }
        for (int tech = 0; tech < laidOut.size(); tech++) {
            if (laidOut.get(tech).era() != era) {
                continue;
            }
            boolean known = map.playerKnows(player, tech);
            boolean available = !known && map.playerCanResearch(player, tech);
            Color color = tech == researching ? new Color(0.85f, 0.55f, 0.15f, 1f)
                    : known ? new Color(0.22f, 0.5f, 0.28f, 1f)
                    : available ? new Color(0.22f, 0.38f, 0.62f, 1f) : new Color(0.2f, 0.23f, 0.29f, 1f);
            if (hover == TECH + tech) {
                color = color.cpy().lerp(Color.WHITE, 0.3f);
            }
            shapes.setColor(color);
            shapes.rect(boxX(width, tech), boxY(height, tech), bw, bh);
            if (map.techQueuePlace(player, tech) > 0 && !known) {
                shapes.setColor(0.75f, 0.45f, 0.9f, 1f);
                shapes.rect(boxX(width, tech), boxY(height, tech), 4, bh);
            }
        }
        for (int e = 0; e < eraCount; e++) {
            shapes.setColor(e == era ? HIGHLIGHT : hover == ERA_TAB + e ? BUTTON.cpy().lerp(Color.WHITE, 0.2f) : BUTTON);
            shapes.rect(eraTabX(width, e), bottom(height) + 14, ERA_TAB_W, ERA_TAB_H);
        }
        shapes.end();
        batch.begin();
        for (int tech = 0; tech < laidOut.size(); tech++) {
            if (laidOut.get(tech).era() != era) {
                continue;
            }
            boolean known = map.playerKnows(player, tech);
            small.setColor(known || map.playerCanResearch(player, tech) || tech == researching ? Color.WHITE : MUTED);
            String name = laidOut.get(tech).name();
            small.draw(batch, name, boxX(width, tech) + 8, boxY(height, tech) + bh - 6, 0, name.length(), bw - 12,
                    Align.left, false, "..");
            small.setColor(known ? new Color(0.8f, 0.95f, 0.8f, 1f) : MUTED);
            small.draw(batch, known ? "known" : laidOut.get(tech).cost() + " beakers", boxX(width, tech) + 8,
                    boxY(height, tech) + 15, bw - 12, Align.left, false);
        }
        for (int e = 0; e < eraCount; e++) {
            int known = 0;
            int total = 0;
            for (int tech = 0; tech < laidOut.size(); tech++) {
                if (laidOut.get(tech).era() == e) {
                    total++;
                    known += map.playerKnows(player, tech) ? 1 : 0;
                }
            }
            small.setColor(Color.WHITE);
            small.draw(batch, eraName(e, eraCount) + "  " + known + "/" + total, eraTabX(width, e) + 6,
                    bottom(height) + 14 + ERA_TAB_H - 8, ERA_TAB_W - 12, Align.center, false);
        }
        batch.end();
    }

    /** Сколько места сверху занимает шапка страницы (у внутреннего советника — казна и ползунки). */
    private int topOffset() {
        return kind == 0 ? TOP_BOX : kind == 2 || kind == 4 ? TOP_MAP : 0;
    }

    private int visibleRows() {
        return (H - 120 - topOffset()) / ROW;
    }

    private float rowY(int height, int index) {
        return bottom(height) + H - 90 - topOffset() - index * ROW;
    }

    private float sliderTrackX(int width) {
        return left(width) + W - 30 - SLIDER_W - 60;
    }

    private float sliderTrackY(int height, int slider) {
        return bottom(height) + H - 78 - slider * 36;
    }

    /** Какой ползунок под курсором (с запасом по краям), или -1; только на странице внутреннего советника. */
    public int sliderAt(int mouseX, int mouseY, int width, int height) {
        if (kind != 0) {
            return -1;
        }
        float y = height - mouseY;
        for (int slider = 0; slider < 2; slider++) {
            if (inside(mouseX, y, sliderTrackX(width) - 10, sliderTrackY(height, slider) - 10, SLIDER_W + 20,
                    SLIDER_H + 20)) {
                return slider;
            }
        }
        return -1;
    }

    /** Доля 0..100 шагом 10 по месту курсора на дорожке; при перетаскивании курсор может уйти за её край. */
    public int sliderValue(int mouseX, int width) {
        float t = (mouseX - sliderTrackX(width)) / SLIDER_W;
        return Math.max(0, Math.min(100, Math.round(t * 10) * 10));
    }

    private void drawSliders(ShapeRenderer shapes, int width, int height, MapSnapshot map, int player) {
        float tx = sliderTrackX(width);
        int[] rates = {map.playerScienceRate(player), map.playerLuxuryRate(player)};
        Color[] fills = {SCIENCE_FILL, LUXURY_FILL};
        for (int slider = 0; slider < 2; slider++) {
            float ty = sliderTrackY(height, slider);
            shapes.setColor(0.10f, 0.07f, 0.04f, 1f);
            shapes.rect(tx - 2, ty - 2, SLIDER_W + 4, SLIDER_H + 4);
            shapes.setColor(fills[slider]);
            shapes.rect(tx, ty, SLIDER_W * rates[slider] / 100f, SLIDER_H);
            shapes.setColor(0.8f, 0.7f, 0.5f, 1f);
            for (int tick = 0; tick <= 10; tick++) {
                shapes.rect(tx + tick * SLIDER_W / 10f - 1, ty - 5, 2, 4);
            }
            float thumb = tx + SLIDER_W * rates[slider] / 100f;
            shapes.setColor(GOLD);
            shapes.rect(thumb - 5, ty - 4, 10, SLIDER_H + 8);
        }
    }

    /** Что под курсором: {@code ACTION_CLOSE}, {@code TAB + n}, {@code CITY + город}, {@code TECH + технология}. */
    public int hit(int mouseX, int mouseY, int width, int height, MapSnapshot map, int player) {
        float y = height - mouseY;
        if (inside(mouseX, y, left(width) + W - 34, bottom(height) + H - 36, 28, 28)) {
            return ACTION_CLOSE;
        }
        for (int tab = 0; tab < NAMES.length; tab++) {
            if (inside(mouseX, y, tabX(width, tab), bottom(height) + H - 40, 136, 34)) {
                return TAB + tab;
            }
        }
        if (kind == 5) {
            return treeHit(map, player, width, height, mouseX, y);
        }
        if (kind == 0 && inside(mouseX, y, left(width) + 20, bottom(height) + H - 50 - 76, 400, ROW)) {
            return REVOLUTION;
        }
        if (kind == 3) {
            int other = leaderAt(map, player, width, height, mouseX, y);
            return other < 0 ? NONE : TALK + other;
        }
        List<Row> rows = rows(map, player);
        int first = Math.min(scroll, Math.max(0, rows.size() - visibleRows()));
        for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
            Row row = rows.get(first + i);
            if (row.action != NONE && inside(mouseX, y, left(width) + 14, rowY(height, i), W - 28, ROW - 2)) {
                if (kind == 4 && mouseX > left(width) + 20 + (W - 40) / 7f) {
                    return CULTURE_PICK + (row.action - CITY);
                }
                return row.action;
            }
        }
        return NONE;
    }

    private void drawDomesticTop(SpriteBatch batch, BitmapFont small, BitmapFont font, MapSnapshot map, int player,
                                 int width, int height) {
        float x0 = left(width);
        float top = bottom(height) + H - 50;
        font.setColor(GOLD);
        font.draw(batch, "DOMESTIC ADVISOR", x0 + 20, top - 6);
        small.setColor(Color.WHITE);
        int income = map.playerIncome(player);
        small.draw(batch, "Treasury: " + map.playerGold(player) + " gold   (" + (income >= 0 ? "+" : "") + income
                + " per turn)", x0 + 20, top - 38, 400, Align.left, false);
        int research = map.playerResearch(player);
        small.draw(batch, "Researching: " + (research == MapSnapshot.NONE ? "nothing"
                : map.techs().get(research).name() + " (" + map.playerResearchTurns(player) + " turns)"),
                x0 + 20, top - 60, 420, Align.left, false);
        int government = map.playerGovernment(player);
        small.draw(batch, "Government: " + (government == MapSnapshot.NONE ? "Anarchy"
                : map.governments().get(government).name()) + "   (click: revolution)", x0 + 20, top - 82, 400,
                Align.left, false);
        small.setColor(MUTED);
        small.draw(batch, "Drag the sliders to set the share of trade", x0 + 20, top - 106, 420, Align.left, false);
        float tx = sliderTrackX(width);
        int science = map.playerScienceRate(player);
        int luxury = map.playerLuxuryRate(player);
        small.setColor(SCIENCE_FILL);
        small.draw(batch, "Science " + science + "%  (" + map.playerScience(player) + " beakers)", tx - 190,
                sliderTrackY(height, 0) + 14, 180, Align.right, false);
        small.setColor(LUXURY_FILL);
        small.draw(batch, "Luxury " + luxury + "%", tx - 190, sliderTrackY(height, 1) + 14, 180, Align.right, false);
        small.setColor(TAX_FILL);
        small.draw(batch, "Taxes " + Math.max(0, 100 - science - luxury) + "%", tx, sliderTrackY(height, 1) - 22,
                SLIDER_W, Align.center, false);
    }

    private static final int TRADE_ICON_STEP = 28;

    /** Торговый советник: свои ресурсы, города торговой сети и вне её со значками дошедших ресурсов, державы справа. */
    private void drawTrade(SpriteBatch batch, BitmapFont small, BitmapFont font, MapSnapshot map, int player,
                           int width, int height) {
        float x0 = left(width);
        float top = bottom(height) + H - 56;
        font.setColor(GOLD);
        font.draw(batch, "TRADE ADVISOR", x0 + 20, top - 2);
        var types = map.resourceTypes();
        int[] local = new int[types.size()];
        for (int tile = 0; tile < map.grid().tileCount(); tile++) {
            int type = map.resourceIndex(tile);
            if (type >= 0 && type < local.length && map.tileOwner(tile) == player
                    && types.get(type).kind() != dev.game4x.core.data.ResourceDef.Kind.BONUS) {
                local[type]++;
            }
        }
        small.setColor(GOLD);
        small.draw(batch, "Local", x0 + 20, top - 36, 100, Align.left, false);
        int shown = 0;
        for (int type = 0; type < local.length; type++) {
            if (local[type] == 0) {
                continue;
            }
            float ix = x0 + 90 + shown * 38;
            sprites.drawResource(batch, sprites.resourceIcon(types.get(type).id(), types.get(type).name()), ix + 11,
                    top - 44);
            small.setColor(Color.WHITE);
            small.draw(batch, "x" + local[type], ix + 22, top - 38, 22, Align.left, false);
            if (++shown >= 10) {
                break;
            }
        }
        if (shown == 0) {
            small.setColor(MUTED);
            small.draw(batch, "No strategic or luxury resources in your borders", x0 + 90, top - 36, 400,
                    Align.left, false);
        }
        float y = top - 76;
        for (int pass = 0; pass < 2; pass++) {
            int count = 0;
            for (int city = 0; city < map.cityCount(); city++) {
                if (map.cityOwner(city) == player && map.cityConnected(city) == (pass == 0)) {
                    count++;
                }
            }
            small.setColor(GOLD);
            small.draw(batch, (pass == 0 ? "Trading Cities (" : "Unconnected Cities (") + count + ")", x0 + 20, y,
                    420, Align.left, false);
            y -= 24;
            int rowsLeft = pass == 0 ? 8 : 6;
            for (int city = 0; city < map.cityCount() && rowsLeft > 0; city++) {
                if (map.cityOwner(city) != player || map.cityConnected(city) != (pass == 0)) {
                    continue;
                }
                small.setColor(Color.WHITE);
                small.draw(batch, map.cityName(city), x0 + 28, y, 150, Align.left, false);
                int icons = 0;
                for (int type = 0; type < types.size() && icons < 9; type++) {
                    if (types.get(type).kind() != dev.game4x.core.data.ResourceDef.Kind.BONUS
                            && map.cityHasResource(city, type)) {
                        sprites.drawResource(batch, sprites.resourceIcon(types.get(type).id(), types.get(type).name()),
                                x0 + 205 + icons * TRADE_ICON_STEP, y - 6);
                        icons++;
                    }
                }
                y -= 24;
                rowsLeft--;
            }
            y -= 12;
        }
        float rx = x0 + 500;
        for (int pass = 0; pass < 2; pass++) {
            small.setColor(GOLD);
            small.draw(batch, pass == 0 ? "Can trade with" : "Cannot trade with", rx, top - 36 - pass * 0f
                    - (pass == 0 ? 0 : tradeSplit(map, player) * 22 + 34), 300, Align.left, false);
        }
        float ry = top - 60;
        float ryNo = top - 36 - tradeSplit(map, player) * 22 - 34 - 24;
        for (int other = 0; other < map.playerCount(); other++) {
            if (other == player || map.playerDefeated(other) || other == map.barbarianPlayer()
                    || !map.hasContact(player, other)) {
                continue;
            }
            boolean can = !map.atWar(player, other);
            small.setColor(Color.WHITE);
            small.draw(batch, map.playerName(other) + (can ? "" : "  (at war)"), rx + 8, can ? ry : ryNo, 300,
                    Align.left, false);
            if (can) {
                ry -= 22;
            } else {
                ryNo -= 22;
            }
        }
    }

    /** Со сколькими знакомыми державами игрок не воюет. */
    private static int tradeSplit(MapSnapshot map, int player) {
        int count = 0;
        for (int other = 0; other < map.playerCount(); other++) {
            if (other != player && !map.playerDefeated(other) && other != map.barbarianPlayer()
                    && map.hasContact(player, other) && !map.atWar(player, other)) {
                count++;
            }
        }
        return Math.max(count, 1);
    }

    /** Мини-карта разведанного: суша и вода, цвета границ, города квадратами, юниты точками. */
    private void drawMiniMap(ShapeRenderer shapes, MapSnapshot map, int player, float mx, float my) {
        var grid = map.grid();
        int gw = Math.max(1, grid.width());
        int gh = Math.max(1, grid.height());
        float cw = MAP_W / (float) gw;
        float ch = MAP_H / (float) gh;
        shapes.setColor(0, 0, 0, 1f);
        shapes.rect(mx - 2, my - 2, MAP_W + 4, MAP_H + 4);
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (!map.explored(player, tile)) {
                continue;
            }
            Color base = map.isWater(tile) ? new Color(0.12f, 0.25f, 0.50f, 1f) : new Color(0.55f, 0.50f, 0.30f, 1f);
            int owner = map.knownOwner(player, tile);
            if (owner != MapSnapshot.NONE && !map.isWater(tile)) {
                base.lerp(colorOf(owner), 0.55f);
            }
            shapes.setColor(base);
            shapes.rect(mx + grid.x(tile) * cw, my + (gh - 1 - grid.y(tile)) * ch, Math.min(2 * cw, MAP_W), ch);
        }
        for (int city = 0; city < map.cityCount(); city++) {
            int tile = map.cityTile(city);
            if (!map.explored(player, tile)) {
                continue;
            }
            float px = mx + grid.x(tile) * cw + cw;
            float py = my + (gh - 1 - grid.y(tile)) * ch + ch / 2f;
            shapes.setColor(Color.WHITE);
            shapes.rect(px - 4, py - 3, 8, 6);
            shapes.setColor(colorOf(map.cityOwner(city)));
            shapes.rect(px - 3, py - 2, 6, 4);
        }
        if (kind == 2) {
            for (int unit = 0; unit < map.unitSlots(); unit++) {
                if (!map.unitExists(unit)) {
                    continue;
                }
                int owner = map.unitOwner(unit);
                int tile = map.unitTile(unit);
                if (owner != player && !(map.hasContact(player, owner) && map.explored(player, tile))) {
                    continue;
                }
                float px = mx + grid.x(tile) * cw + cw;
                float py = my + (gh - 1 - grid.y(tile)) * ch + ch / 2f;
                shapes.setColor(colorOf(owner));
                shapes.rect(px - 1.5f, py - 1.5f, 3, 3);
            }
        }
    }

    /** Реплика советника справа от мини-карты: значок и две-три фразы по делам игрока. */
    private void drawSpeech(SpriteBatch batch, BitmapFont small, MapSnapshot map, int player, float x, float y) {
        TextureRegion icon = sprites.emoji(CODES[kind]);
        if (icon != null) {
            batch.draw(icon, x + 10, y + MAP_H - 58, 48, 48);
        }
        String text;
        if (kind == 2) {
            int units = 0;
            int attack = 0;
            int defense = 0;
            int strongest = 0;
            for (int other = 0; other < map.playerCount(); other++) {
                int count = 0;
                for (int unit = 0; unit < map.unitSlots(); unit++) {
                    if (map.unitExists(unit) && map.unitOwner(unit) == other) {
                        count++;
                        if (other == player) {
                            var def = map.unitTypes().get(map.unitTypeIndex(unit));
                            attack += def.attack();
                            defense += def.defense();
                        }
                    }
                }
                if (other == player) {
                    units = count;
                } else if (map.hasContact(player, other) && other != map.barbarianPlayer()) {
                    strongest = Math.max(strongest, count);
                }
            }
            text = "Commander, we field " + units + " units: attack " + attack + ", defense " + defense + ". "
                    + (strongest == 0 ? "We know of no rival armies." : "The largest rival army has " + strongest
                    + " units.");
        } else {
            int culture = 0;
            int gain = 0;
            int cities = 0;
            for (int city = 0; city < map.cityCount(); city++) {
                if (map.cityOwner(city) == player) {
                    cities++;
                    culture += map.cityCulture(city);
                    gain += map.cityCultureGain(city);
                }
            }
            text = "Our " + cities + " cities hold " + culture + " culture, and it grows by " + gain
                    + " each turn.";
        }
        small.setColor(Color.WHITE);
        small.draw(batch, text, x + 70, y + MAP_H - 10, 250, Align.left, true);
    }

    /** Постройки выбранного на странице культуры города и культура каждой. */
    private void drawCultureDetail(SpriteBatch batch, BitmapFont small, MapSnapshot map, int player, float x, float top) {
        small.setColor(MUTED);
        if (culturePick < 0 || culturePick >= map.cityCount() || map.cityOwner(culturePick) != player) {
            small.draw(batch, "Click a city's row to see its buildings; click its name to open the city.", x, top - 6,
                    200, Align.left, true);
            return;
        }
        small.setColor(GOLD);
        small.draw(batch, map.cityName(culturePick), x, top - 6, 200, Align.left, false);
        float y = top - 30;
        int lines = 0;
        for (int b = 0; b < map.buildings().size() && lines < 6; b++) {
            var def = map.buildings().get(b);
            if (def.culture() > 0 && map.cityHasBuilding(culturePick, b)) {
                small.setColor(Color.WHITE);
                small.draw(batch, def.name(), x, y, 150, Align.left, false);
                small.draw(batch, "+" + def.culture(), x + 150, y, 50, Align.right, false);
                y -= 20;
                lines++;
            }
        }
        if (lines == 0) {
            small.setColor(MUTED);
            small.draw(batch, "No culture buildings yet.", x, y, 200, Align.left, false);
        }
    }

    private static final int LEADER_R = 28;

    /** Центр места правителя: сам игрок сверху, остальные знакомые по кругу по часовой стрелке. */
    private float[] leaderPos(MapSnapshot map, int player, int other, int width, int height) {
        float cx = left(width) + W / 2f;
        float cy = bottom(height) + 262;
        if (other == player) {
            return new float[]{cx, cy + 150};
        }
        int total = 0;
        int index = 0;
        for (int p = 0; p < map.playerCount(); p++) {
            if (p == player || !leaderShown(map, player, p)) {
                continue;
            }
            if (p == other) {
                index = total;
            }
            total++;
        }
        double angle = Math.PI / 2 - 2 * Math.PI * (index + 1) / (total + 1);
        return new float[]{cx + (float) (330 * Math.cos(angle)), cy + (float) (150 * Math.sin(angle))};
    }

    private boolean leaderShown(MapSnapshot map, int player, int other) {
        return other != player && !map.playerDefeated(other) && other != map.barbarianPlayer()
                && map.hasContact(player, other);
    }

    private int leaderAt(MapSnapshot map, int player, int width, int height, float mx, float my) {
        for (int other = 0; other < map.playerCount(); other++) {
            if (!leaderShown(map, player, other)) {
                continue;
            }
            float[] at = leaderPos(map, player, other, width, height);
            if (Math.abs(mx - at[0]) <= 70 && my >= at[1] - LEADER_R - 34 && my <= at[1] + LEADER_R) {
                return other;
            }
        }
        return -1;
    }

    private void drawForeignShapes(ShapeRenderer shapes, MapSnapshot map, int player, int width, int height,
                                   int hover) {
        for (int a = 0; a < map.playerCount(); a++) {
            for (int b = a + 1; b < map.playerCount(); b++) {
                boolean shownA = a == player || leaderShown(map, player, a);
                boolean shownB = b == player || leaderShown(map, player, b);
                if (!shownA || !shownB) {
                    continue;
                }
                boolean war = map.atWar(a, b);
                if (!war && a != player) {
                    continue;
                }
                float[] p = leaderPos(map, player, a, width, height);
                float[] q = leaderPos(map, player, b, width, height);
                shapes.setColor(war ? new Color(0.85f, 0.15f, 0.12f, 1f) : new Color(0.35f, 0.7f, 0.4f, 1f));
                shapes.rectLine(p[0], p[1], q[0], q[1], war ? 3f : 1.5f);
            }
        }
        for (int p = 0; p < map.playerCount(); p++) {
            if (p != player && !leaderShown(map, player, p)) {
                continue;
            }
            float[] at = leaderPos(map, player, p, width, height);
            if (hover == TALK + p) {
                shapes.setColor(GOLD);
                shapes.circle(at[0], at[1], LEADER_R + 4, 32);
            }
            shapes.setColor(Color.WHITE);
            shapes.circle(at[0], at[1], LEADER_R + 1, 32);
            shapes.setColor(colorOf(p));
            shapes.circle(at[0], at[1], LEADER_R - 1, 32);
        }
    }

    private void drawForeignLabels(SpriteBatch batch, BitmapFont small, BitmapFont font, MapSnapshot map, int player,
                                   int width, int height) {
        font.setColor(GOLD);
        font.draw(batch, "FOREIGN ADVISOR", left(width) + 20, bottom(height) + H - 56);
        TextureRegion crown = sprites.emoji(CODES[3]);
        for (int p = 0; p < map.playerCount(); p++) {
            if (p != player && !leaderShown(map, player, p)) {
                continue;
            }
            float[] at = leaderPos(map, player, p, width, height);
            if (crown != null) {
                batch.draw(crown, at[0] - 16, at[1] - 16, 32, 32);
            }
            small.setColor(Color.WHITE);
            small.draw(batch, map.playerLeader(p) + " of " + map.playerName(p), at[0] - 90, at[1] - LEADER_R - 6, 180,
                    Align.center, false);
            small.setColor(p == player ? GOLD : map.atWar(player, p) ? new Color(1f, 0.45f, 0.4f, 1f) : MUTED);
            small.draw(batch, p == player ? "You" : map.atWar(player, p) ? "At war" : "At peace", at[0] - 90,
                    at[1] - LEADER_R - 24, 180, Align.center, false);
        }
        small.setColor(MUTED);
        small.draw(batch, "Click a ruler to talk.  F11 - pick whom to talk to, F12 - espionage.", left(width),
                bottom(height) + 24, W, Align.center, false);
    }

    public void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, BitmapFont small, MapSnapshot map,
              int player, int width, int height, int hover) {
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        float x0 = left(width);
        float y0 = bottom(height);
        List<Row> rows = rows(map, player);
        int first = Math.min(scroll, Math.max(0, rows.size() - visibleRows()));
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.55f);
        shapes.rect(0, 0, width, height);
        shapes.setColor(BACK);
        shapes.rect(x0, y0, W, H);
        shapes.setColor(PANEL);
        shapes.rect(x0 + 8, y0 + 8, W - 16, H - 52);
        for (int tab = 0; tab < NAMES.length; tab++) {
            shapes.setColor(tab == kind ? HIGHLIGHT : hover == TAB + tab ? BUTTON : PANEL);
            shapes.rect(tabX(width, tab), y0 + H - 40, 136, 34);
        }
        shapes.setColor(hover == ACTION_CLOSE ? HIGHLIGHT : BUTTON);
        shapes.rect(x0 + W - 34, y0 + H - 36, 28, 28);
        if (kind == 0) {
            shapes.setColor(0.18f, 0.12f, 0.08f, 1f);
            shapes.rect(x0 + 14, y0 + H - 50 - TOP_BOX + 6, W - 28, TOP_BOX - 10);
            if (hover == REVOLUTION) {
                shapes.setColor(BUTTON);
                shapes.rect(x0 + 20, y0 + H - 50 - 76, 400, ROW);
            }
            drawSliders(shapes, width, height, map, player);
        }
        if (kind == 2 || kind == 4) {
            drawMiniMap(shapes, map, player, x0 + 20, y0 + H - 84 - MAP_H);
            shapes.setColor(0.18f, 0.12f, 0.08f, 1f);
            shapes.rect(x0 + W - 350, y0 + H - 84 - MAP_H, 330, MAP_H);
        }
        if (kind == 3) {
            drawForeignShapes(shapes, map, player, width, height, hover);
        }
        if (kind == 4) {
            float unit = (W - 40) / 7f;
            for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
                Row row = rows.get(first + i);
                if (row.action < CITY || row.action >= TECH) {
                    continue;
                }
                int city = row.action - CITY;
                int next = map.cityNextBorderCulture(city);
                float share = next <= 0 ? 1f : Math.min(1f, map.cityCulture(city) / (float) next);
                float bx = x0 + 20 + unit * 4;
                shapes.setColor(0.10f, 0.07f, 0.04f, 1f);
                shapes.rect(bx, rowY(height, i) + 4, unit * 2 - 10, 12);
                shapes.setColor(0.75f, 0.40f, 0.80f, 1f);
                shapes.rect(bx + 1, rowY(height, i) + 5, (unit * 2 - 12) * share, 10);
            }
        }
        for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
            Row row = rows.get(first + i);
            boolean picked = kind == 4 && row.action >= CITY && row.action < TECH
                    && (hover == CULTURE_PICK + row.action - CITY || culturePick == row.action - CITY);
            if (row.action != NONE && (hover == row.action || picked)) {
                shapes.setColor(BUTTON);
                shapes.rect(x0 + 14, rowY(height, i), W - 28, ROW - 2);
            } else if (row.header) {
                shapes.setColor(0.14f, 0.09f, 0.05f, 1f);
                shapes.rect(x0 + 14, rowY(height, i), W - 28, ROW - 2);
            }
        }
        shapes.end();
        batch.begin();
        for (int tab = 0; tab < NAMES.length; tab++) {
            TextureRegion icon = sprites.emoji(CODES[tab]);
            if (icon != null) {
                batch.draw(icon, tabX(width, tab) + 8, y0 + H - 35, 24, 24);
            }
            small.setColor(Color.WHITE);
            small.draw(batch, NAMES[tab] + " F" + (tab + 1), tabX(width, tab) + 36, y0 + H - 17, 98, Align.left,
                    false);
        }
        small.setColor(Color.WHITE);
        small.draw(batch, "X", x0 + W - 34, y0 + H - 16, 28, Align.center, false);
        if (kind == 0) {
            drawDomesticTop(batch, small, font, map, player, width, height);
        }
        if (kind == 1) {
            drawTrade(batch, small, font, map, player, width, height);
        }
        if (kind == 3) {
            drawForeignLabels(batch, small, font, map, player, width, height);
        }
        if (kind == 2 || kind == 4) {
            drawSpeech(batch, small, map, player, x0 + W - 350, y0 + H - 84 - MAP_H);
        }
        if (kind == 4) {
            drawCultureDetail(batch, small, map, player, x0 + 340, y0 + H - 84);
        }
        if (kind == 2) {
            small.setColor(MUTED);
            small.draw(batch, "Squares are cities, dots are units;", x0 + 340, y0 + H - 90, 200, Align.left, true);
            small.draw(batch, "colors are the civilizations.", x0 + 340, y0 + H - 124, 200, Align.left, true);
        }
        if (kind == 2 || kind == 4) {
            font.setColor(GOLD);
            font.draw(batch, kind == 2 ? "MILITARY ADVISOR" : "CULTURAL ADVISOR", x0 + 20, y0 + H - 56);
        }
        if (kind == 2 && armyByCity) {
            float unitW = (W - 40) / 7f;
            for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
                Row row = rows.get(first + i);
                if (row.action < CITY || row.action >= TECH) {
                    continue;
                }
                int icons = 0;
                for (int unit = 0; unit < map.unitSlots() && icons < 11; unit++) {
                    if (map.unitExists(unit) && map.unitOwner(unit) == player
                            && map.unitTile(unit) == map.cityTile(row.action - CITY)) {
                        var icon = sprites.unitIcon(map.unitTypes().get(map.unitTypeIndex(unit)).id());
                        if (icon != null) {
                            batch.draw(icon, x0 + 20 + unitW * 4 + icons * 22, rowY(height, i) - 1, 20, 20);
                        }
                        icons++;
                    }
                }
            }
        }
        if (kind == 2 && !armyByCity) {
            for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
                Row row = rows.get(first + i);
                if (row.icon != null && sprites.unitIcon(row.icon) != null) {
                    batch.draw(sprites.unitIcon(row.icon), x0 + 22, rowY(height, i) - 1, 20, 20);
                }
            }
        }
        for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
            Row row = rows.get(first + i);
            small.setColor(row.header ? GOLD : Color.WHITE);
            float ty = rowY(height, i) + 16;
            boolean line = row.cells.length > 1 && row.cells[1].isEmpty() && !row.header;
            if (line) {
                small.draw(batch, row.cells[0], x0 + 20, ty, W - 40, Align.left, false);
                continue;
            }
            int cols = row.cells.length;
            boolean cityTable = cols == CITY_WEIGHTS.length;
            float unit = (W - 40) / (cityTable ? 9f : (float) cols);
            float cx = x0 + 20;
            for (int c = 0; c < cols; c++) {
                float cw = unit * (cityTable ? CITY_WEIGHTS[c] : 1f);
                boolean leftAligned = c == 0 || c == cols - 1;
                small.draw(batch, row.cells[c], cx, ty, cw - (leftAligned ? 6 : 12),
                        leftAligned ? Align.left : Align.right, false);
                cx += cw;
            }
        }
        if (rows.size() > visibleRows() && kind != 5) {
            small.setColor(MUTED);
            small.draw(batch, "Scroll for more", x0, y0 + 18, W, Align.center, false);
        }
        batch.end();
        if (kind == 5) {
            drawTree(shapes, batch, small, map, player, width, height, hover);
        }
    }
}
