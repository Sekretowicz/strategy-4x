package dev.game4x.desktop;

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
final class ProcAdvisorScreen {

    static final int NONE = -1;
    static final int ACTION_CLOSE = -2;
    /** Закладки возвращаются как {@code TAB + номер}, города и технологии — {@code CITY + номер}, {@code TECH + номер}. */
    static final int TAB = 1000;
    static final int CITY = 2000;
    static final int TECH = 100000;
    /** Щелчок по державе на странице внешнего советника: {@code TALK + номер} — начать переговоры. */
    static final int TALK = 200000;
    /** Щелчки на закладке «Trade»: ставка науки, ставка роскоши, революция. */
    static final int RATE_SCIENCE = 300000;
    static final int RATE_LUXURY = 300001;
    static final int REVOLUTION = 300002;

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

    ProcAdvisorScreen(ProcSprites sprites) {
        this.sprites = sprites;
    }

    boolean isOpen() {
        return kind != NONE;
    }

    int kind() {
        return kind;
    }

    void open(int advisor) {
        if (advisor != kind) {
            scroll = 0;
        }
        kind = advisor;
    }

    void close() {
        kind = NONE;
    }

    void scroll(int rows) {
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
                            : build != MapSnapshot.NONE ? Civ3UnitRenderer.displayName(map.unitTypes().get(build).id())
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
                        rows.add(new Row(new String[]{Civ3UnitRenderer.displayName(def.id()), "" + counts[type],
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
                rows.add(head("Available technology", "Cost", "Era", "", "", "", ""));
                for (int tech = 0; tech < map.techs().size(); tech++) {
                    if (map.playerCanResearch(player, tech) && !map.playerKnows(player, tech)) {
                        rows.add(new Row(new String[]{map.techs().get(tech).name(), "" + map.techs().get(tech).cost(),
                                "" + map.techs().get(tech).era(), "", "", "", ""}, TECH + tech, false));
                    }
                }
                int known = 0;
                for (int tech = 0; tech < map.techs().size(); tech++) {
                    known += map.playerKnows(player, tech) ? 1 : 0;
                }
                rows.add(text("Known technologies: " + known + " of " + map.techs().size()));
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

    private int visibleRows() {
        return (H - 120) / ROW;
    }

    private float rowY(int height, int index) {
        return bottom(height) + H - 90 - index * ROW;
    }

    /** Что под курсором: {@code ACTION_CLOSE}, {@code TAB + n}, {@code CITY + город}, {@code TECH + технология}. */
    int hit(int mouseX, int mouseY, int width, int height, MapSnapshot map, int player) {
        float y = height - mouseY;
        if (inside(mouseX, y, left(width) + W - 34, bottom(height) + H - 36, 28, 28)) {
            return ACTION_CLOSE;
        }
        for (int tab = 0; tab < NAMES.length; tab++) {
            if (inside(mouseX, y, tabX(width, tab), bottom(height) + H - 40, 136, 34)) {
                return TAB + tab;
            }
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

    void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, BitmapFont small, MapSnapshot map,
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
        if (rows.size() > visibleRows()) {
            small.setColor(MUTED);
            small.draw(batch, "Scroll for more", x0, y0 + 18, W, Align.center, false);
        }
        batch.end();
    }
}
