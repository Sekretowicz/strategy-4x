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

    private static final String[] NAMES = {"Domestic", "Trade", "Military", "Foreign", "Culture", "Science"};
    private static final String[] CODES = {"1f3e0", "1f4b0", "1f6e1", "1f451", "1f3a8", "1f52c"};
    private static final int W = 900;
    private static final int H = 560;
    private static final int ROW = 22;
    private static final Color BACK = new Color(0.07f, 0.09f, 0.13f, 0.97f);
    private static final Color PANEL = new Color(0.13f, 0.17f, 0.23f, 1f);
    private static final Color BUTTON = new Color(0.22f, 0.32f, 0.44f, 1f);
    private static final Color HIGHLIGHT = new Color(0.30f, 0.46f, 0.62f, 1f);
    private static final Color GOLD = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color MUTED = new Color(0.65f, 0.7f, 0.78f, 1f);

    private final ProcSprites sprites;
    private int kind = NONE;
    private int scroll;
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
        }
        kind = advisor;
    }

    public void close() {
        kind = NONE;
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
    private record Row(String[] cells, int action, boolean header) {
    }

    private List<Row> rows(MapSnapshot map, int player) {
        List<Row> rows = new ArrayList<>();
        switch (kind) {
            case 0 -> {
                rows.add(head("City", "Size", "Food", "Shields", "Gold", "Science", "Building"));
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
                            "" + map.cityFood(city), "" + map.cityShields(city), "" + map.cityTaxes(city),
                            "" + map.cityScience(city), making}, CITY + city, false));
                }
            }
            case 1 -> {
                rows.add(head("Treasury", "", "", "", "", "", ""));
                rows.add(text("Gold: " + map.playerGold(player) + "  (" + (map.playerIncome(player) >= 0 ? "+" : "")
                        + map.playerIncome(player) + " per turn)"));
                rows.add(new Row(new String[]{"Science: " + map.playerScience(player) + " beakers per turn, "
                        + map.playerScienceRate(player) + "% of trade  (click: +10%)", ""}, RATE_SCIENCE, false));
                rows.add(new Row(new String[]{"Luxury: " + map.playerLuxuryRate(player)
                        + "% of trade  (click: +10%)", ""}, RATE_LUXURY, false));
                int government = map.playerGovernment(player);
                rows.add(new Row(new String[]{"Government: " + (government == MapSnapshot.NONE ? "Anarchy"
                        : map.governments().get(government).name()) + "  (click: revolution)", ""}, REVOLUTION,
                        false));
            }
            case 2 -> {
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
                        rows.add(new Row(new String[]{UnitNames.display(def.id()), "" + counts[type],
                                "" + def.attack(), "" + def.defense(), "" + def.moves(), "" + def.cost(), ""},
                                NONE, false));
                    }
                }
            }
            case 3 -> {
                rows.add(head("Civilization", "Leader", "Contact", "Status", "Score", "", ""));
                rows.add(text("Click a civilization to talk to it.  F11 — pick whom to talk to, F12 — espionage."));
                for (int other = 0; other < map.playerCount(); other++) {
                    if (other == player || map.playerDefeated(other) || other == map.barbarianPlayer()) {
                        continue;
                    }
                    boolean contact = map.hasContact(player, other);
                    rows.add(new Row(new String[]{map.playerName(other), contact ? map.playerLeader(other) : "?",
                            contact ? "yes" : "no", !contact ? "-" : map.atWar(player, other) ? "WAR" : "peace",
                            contact ? "" + map.playerScore(other) : "?", contact ? "Click to talk" : "", ""},
                            contact ? TALK + other : NONE, false));
                }
            }
            case 4 -> {
                rows.add(head("City", "Culture", "Per turn", "Border level", "", "", ""));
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

    private int visibleRows() {
        return (H - 120) / ROW;
    }

    private float rowY(int height, int index) {
        return bottom(height) + H - 90 - index * ROW;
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
        List<Row> rows = rows(map, player);
        int first = Math.min(scroll, Math.max(0, rows.size() - visibleRows()));
        for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
            Row row = rows.get(first + i);
            if (row.action != NONE && inside(mouseX, y, left(width) + 14, rowY(height, i), W - 28, ROW - 2)) {
                return row.action;
            }
        }
        return NONE;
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
        for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
            Row row = rows.get(first + i);
            if (row.action != NONE && hover == row.action) {
                shapes.setColor(BUTTON);
                shapes.rect(x0 + 14, rowY(height, i), W - 28, ROW - 2);
            } else if (row.header) {
                shapes.setColor(0.10f, 0.13f, 0.18f, 1f);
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
        float colWidth = (W - 40) / 7f;
        for (int i = 0; i < visibleRows() && first + i < rows.size(); i++) {
            Row row = rows.get(first + i);
            small.setColor(row.header ? GOLD : Color.WHITE);
            float ty = rowY(height, i) + 16;
            boolean line = row.cells.length > 1 && row.cells[1].isEmpty() && !row.header;
            if (line) {
                small.draw(batch, row.cells[0], x0 + 20, ty, W - 40, Align.left, false);
                continue;
            }
            for (int c = 0; c < row.cells.length; c++) {
                float cx = x0 + 20 + c * colWidth;
                float cw = c == 0 || c == 6 ? colWidth * (c == 6 ? 1f : 1f) : colWidth - 10;
                small.draw(batch, row.cells[c], cx, ty, cw - 6, c == 0 || c == 6 ? Align.left : Align.right, false);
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
