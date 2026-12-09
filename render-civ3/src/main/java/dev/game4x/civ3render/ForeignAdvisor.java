package dev.game4x.civ3render;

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
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.view.MapSnapshot;

import java.util.Optional;

/**
 * Страница внешнего советника по снимку оригинала: правители по кругу (сверху всегда сам игрок, остальные
 * знакомые ему — по сторонам от него), между выделенными и прочими — линии соглашений, справа — панель,
 * где виды соглашений включают и выключают; вторая закладка панели — торговля (действующие и возможные
 * партнёры, эмбарго). Сначала выделен сам игрок; щелчок по любому правителю (и по себе) выделяет его одного, Shift+щелчок
 * добавляет к выделенным и убирает из них, двойной щелчок начинает переговоры.
 *
 * <p>Координаты — в точках фона советника (1024×768) от его левого верхнего угла; куда фон лёг на
 * экране, говорит {@link AdvisorScreen}. Больше {@link #SLOTS} правителей на круге не помещается —
 * лишние пока не показаны.
 */
public final class ForeignAdvisor implements Disposable {

    /** Закладки панели. */
    public static final int TREATIES = 0;
    public static final int TRADES = 1;
    /** Виды соглашений в порядке строк закладки «Treaties». */
    public static final int WAR = 0;
    public static final int PEACE = 1;
    public static final int PROTECTION = 2;
    public static final int PASSAGE = 3;
    public static final int ALLIANCE = 4;
    public static final int LOCKED = 5;
    /** Строки закладки «Trades»: идёт торговля, торговля возможна, эмбарго. */
    public static final int ACTIVE = 0;
    public static final int POTENTIAL = 1;
    public static final int EMBARGO = 2;
    private static final String[] TABS = {"Treaties", "Trades", "Details"};
    private static final int[] TAB_X = {6, 78, 153};
    private static final String[][] ROWS = {{"War", "Peace", "Mutual Protection", "Right of Passage",
            "Military Alliance", "Locked Alliance"}, {"Active", "Potential", "Embargo"}};
    private static final Color ORANGE = new Color(0.93f, 0.50f, 0.25f, 1);
    private static final Color BLUE = new Color(0.47f, 0.42f, 0.85f, 1);
    private static final Color[][] ROW_COLORS = {{new Color(0.93f, 0.42f, 0.38f, 1), BLUE,
             new Color(0.25f, 0.62f, 0.58f, 1), new Color(0.25f, 0.65f, 0.25f, 1), ORANGE,
            new Color(0.62f, 0.62f, 0.58f, 1)}, {BLUE, new Color(0.72f, 0.68f, 0.36f, 1), ORANGE}};
    /** Строка закладки с двумя линиями: пунктир между участниками («With») и сплошная к цели («Against»). */
    private static final int[] PAIRED = {ALLIANCE, EMBARGO};
    /** Линия к цели союза или эмбарго. */
    private static final int AGAINST = 7;
    /** За сколько секунд второй щелчок по тому же правителю считается двойным. */
    private static final float DOUBLE_CLICK = 0.4f;

    /** Круг правителей: середина, радиус и сторона головы. */
    private static final int CENTER_X = 421;
    private static final int CENTER_Y = 407;
    private static final int RADIUS = 251;
    private static final int HEAD = LeaderArt.HEAD;
    public static final int SLOTS = 8;
    /** Места на круге в порядке заполнения, в восьмых долях оборота от верха по часовой стрелке. */
    private static final int[] SLOT_TURN = {0, 7, 1, 6, 2, 5, 3, 4};
    /** Панель соглашений: лист {@code foreignTAB.pcx}, первая из трёх вырезок — закладка «Treaties». */
    private static final int PANEL_X = 737;
    private static final int PANEL_Y = 291;
    private static final int[] PANEL = {1, 1, 222, 236};
    private static final int ROW_Y = 332;
    private static final int ROW_STEP = 33;
    private static final int CHECK_X = 746;
    private static final int CHECK = 15;
    private static final int SAMPLE_LEFT = 770;
    private static final int SAMPLE_RIGHT = 950;
    private static final int ALL_Y = 538;
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);
    private static final Color TAB_INK = new Color(0.10f, 0.45f, 0.75f, 1);

    private final LeaderArt leaders;
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private final Optional<Texture> panel;
    private final Optional<Texture> checks;
    /** Кто на каком месте круга сейчас; {@link MapSnapshot#NONE} — место пусто. */
    private final int[] slotPlayer = new int[SLOTS];
    /** Сколько знакомых на круг не поместилось. */
    private int hidden;
    /** Выделенные игроки — бит на номер игрока; сначала — сам игрок, чей это советник. */
    private long selected;
    /** Открытая закладка панели и включённые строки каждой — бит на строку. */
    private int tab = TREATIES;
    private final int[] shown = {1 << WAR | 1 << PEACE, 1 << ACTIVE | 1 << POTENTIAL};
    /** Последний щелчок по правителю: место на круге и когда — для двойного щелчка. */
    private int lastSlot = -1;
    private long lastClick;
    private float originX;
    private float originY;
    private float scale = 1;

    public ForeignAdvisor(Optional<Civ3Install> civ3, LeaderArt leaders, BitmapFont font, BitmapFont smallFont) {
        this.leaders = leaders;
        this.font = font;
        this.smallFont = smallFont;
        panel = load(civ3, "Art/Advisors/foreignTAB.pcx");
        checks = load(civ3, "Art/3checkboxes-USE.pcx");
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Страницу открыли заново: выделен только сам игрок. */
    public void open(int player) {
        selected = 1L << player;
    }

    /** Выделяет ещё одного игрока, как Shift+щелчок. */
    public void select(int player) {
        selected |= 1L << player;
    }

    /** Открывает закладку панели. */
    public void setTab(int opened) {
        tab = opened;
    }

    /** Включает и выключает строку открытой закладки. */
    public void toggle(int row) {
        shown[tab] ^= 1 << row;
    }

    private float sx(float x) {
        return originX + x * scale;
    }

    private float sy(float yFromTop) {
        return originY + (768 - yFromTop) * scale;
    }

    private static float slotX(int slot) {
        return CENTER_X + RADIUS * (float) Math.sin(SLOT_TURN[slot] * Math.PI / 4);
    }

    private static float slotY(int slot) {
        return CENTER_Y - RADIUS * (float) Math.cos(SLOT_TURN[slot] * Math.PI / 4);
    }

    /** Рассаживает по кругу игрока и знакомых ему живых игроков по порядку номеров. */
    private void seat(MapSnapshot map, int player) {
        java.util.Arrays.fill(slotPlayer, MapSnapshot.NONE);
        slotPlayer[0] = player;
        int slot = 1;
        hidden = 0;
        for (int other = 0; other < map.playerCount(); other++) {
            if (other == player || !map.hasContact(player, other) || map.playerDefeated(other)) {
                continue;
            }
            if (slot < SLOTS) {
                slotPlayer[slot++] = other;
            } else {
                hidden++;
            }
        }
    }

    private boolean isSelected(int player) {
        return (selected >>> player & 1) != 0;
    }

    /** Место на круге, на голову которого пришлась точка фона, или -1. */
    private int slotAt(float fx, float fy) {
        for (int slot = 0; slot < SLOTS; slot++) {
            float dx = fx - slotX(slot);
            float dy = fy - slotY(slot);
            if (slotPlayer[slot] != MapSnapshot.NONE && dx * dx + dy * dy <= HEAD * HEAD / 4f) {
                return slot;
            }
        }
        return -1;
    }

    private int rowAt(float fx, float fy) {
        int row = (int) Math.floor((fy - ROW_Y) / ROW_STEP);
        return fx >= CHECK_X - 2 && fx < SAMPLE_RIGHT + 6 && fy >= ROW_Y && row < ROWS[tab].length ? row : -1;
    }

    /** Закладка панели под точкой фона или -1; «Details» пока не открывается. */
    private static int tabAt(float fx, float fy) {
        return fy < PANEL_Y || fy >= PANEL_Y + 20 || fx < PANEL_X || fx >= PANEL_X + 148 ? -1
                : fx < PANEL_X + 74 ? TREATIES : TRADES;
    }

    /**
     * Щелчок по странице: по правителю — выделяет его одного, с Shift — добавляет к выделенным или убирает.
     *
     * @return игрок, с которым начать переговоры (двойной щелчок по нему), или {@link MapSnapshot#NONE}
     */
    public int click(MapSnapshot map, int player, float fx, float fy, boolean shift) {
        seat(map, player);
        int slot = slotAt(fx, fy);
        long now = System.nanoTime();
        boolean twice = slot > 0 && slot == lastSlot && now - lastClick < DOUBLE_CLICK * 1e9;
        lastSlot = slot;
        lastClick = now;
        if (slot >= 0) {
            if (twice) {
                lastSlot = -1;
                return slotPlayer[slot];
            }
            long bit = 1L << slotPlayer[slot];
            selected = shift ? selected ^ bit : bit;
            return MapSnapshot.NONE;
        }
        int row = rowAt(fx, fy);
        if (tabAt(fx, fy) >= 0) {
            tab = tabAt(fx, fy);
        } else if (row >= 0) {
            toggle(row);
        } else if (fy >= ALL_Y && fy < ALL_Y + 20 && fx >= 740 && fx < 820) {
            shown[tab] = (1 << ROWS[tab].length) - 1;
        } else if (fy >= ALL_Y && fy < ALL_Y + 20 && fx >= 900 && fx < 960) {
            shown[tab] = 0;
        }
        return MapSnapshot.NONE;
    }

    /** Реплика советника: с кем из знакомых игрок воюет. */
    public String remark(MapSnapshot map, int player) {
        seat(map, player);
        int known = 0;
        int wars = 0;
        String enemy = "";
        for (int other = 0; other < map.playerCount(); other++) {
            if (other != player && map.hasContact(player, other) && !map.playerDefeated(other)) {
                known++;
                if (map.atWar(player, other)) {
                    wars++;
                    enemy = map.playerName(other);
                }
            }
        }
        return known == 0 ? "We have not met any other nation yet."
                : wars == 0 ? "We are at peace with everyone we know."
                : wars == 1 ? "We are at war with " + enemy + "."
                : wars == known ? "We are at war with everyone we know."
                : "We are at war with " + wars + " nations.";
    }

    /** Грустит ли советник: игрок воюет хоть с кем-то из знакомых. */
    public boolean worried(MapSnapshot map, int player) {
        for (int other = 0; other < map.playerCount(); other++) {
            if (other != player && map.hasContact(player, other) && map.atWar(player, other)
                    && !map.playerDefeated(other)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Есть ли у двоих действующая сделка с пунктом этого вида.
     *
     * @param target третья сторона пункта; {@link MapSnapshot#NONE} — любая или никакой
     */
    private static boolean dealt(MapSnapshot map, int a, int b, DealRules.Kind kind, int target) {
        for (int deal = 0; deal < map.dealCount(); deal++) {
            if (map.dealFirst(deal) == a && map.dealSecond(deal) == b
                    || map.dealFirst(deal) == b && map.dealSecond(deal) == a) {
                for (int i = 0; i < map.dealItemCount(deal); i++) {
                    long item = map.dealItem(deal, i);
                    if (DealRules.kind(item) == kind && (target == MapSnapshot.NONE || DealRules.arg(item) == target)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Какие линии открытой закладки соединяют двоих: бит на строку ({@link #AGAINST} — один из них цель союза
     * или эмбарго выделенного). Спрашивают только о паре, где хоть один выделен.
     */
    private int links(MapSnapshot map, int a, int b) {
        int mask = 0;
        boolean war = map.atWar(a, b);
        DealRules.Kind joint = tab == TREATIES ? DealRules.Kind.ALLIANCE : DealRules.Kind.EMBARGO;
        if (tab == TREATIES) {
            mask |= war ? 1 << WAR : 0;
            mask |= !war && map.hasContact(a, b) ? 1 << PEACE : 0;
            mask |= map.mutualProtection(a, b) ? 1 << PROTECTION : 0;
            mask |= map.rightOfPassage(a, b) ? 1 << PASSAGE : 0;
            mask |= map.relationLocked(a, b) && !war ? 1 << LOCKED : 0;
        } else {
            // Торгуют — идёт сделка с ресурсом или золотом за ход; могли бы — знакомы и не воюют. Есть ли
            // между столицами торговый путь, снимок не знает, поэтому «Potential» шире, чем в оригинале.
            boolean active = dealt(map, a, b, DealRules.Kind.RESOURCE, MapSnapshot.NONE)
                    || dealt(map, a, b, DealRules.Kind.GOLD_PER_TURN, MapSnapshot.NONE);
            mask |= active ? 1 << ACTIVE : 0;
            mask |= !active && !war && map.hasContact(a, b) ? 1 << POTENTIAL : 0;
        }
        mask |= dealt(map, a, b, joint, MapSnapshot.NONE) ? 1 << PAIRED[tab] : 0;
        for (int third = 0; third < map.playerCount(); third++) {
            // Союз или эмбарго выделенного с третьим против другого конца линии.
            if (third != a && third != b && (isSelected(a) && dealt(map, a, third, joint, b)
                    || isSelected(b) && dealt(map, b, third, joint, a))) {
                mask |= 1 << AGAINST;
            }
        }
        // Цель рисуется той же строкой панели, что и само соглашение.
        int visible = shown[tab] | ((shown[tab] >>> PAIRED[tab] & 1) << AGAINST);
        return mask & visible;
    }

    /**
     * Рисует страницу поверх фона советника: линии, головы с подписями, панель соглашений.
     *
     * @param fx курсор в точках фона: подсвечивает то, по чему можно щёлкнуть
     */
    public void draw(ShapeRenderer shapes, SpriteBatch batch, float frameX, float frameY, float frameScale, MapSnapshot map,
              int player, Color[] colors, float fx, float fy) {
        originX = frameX;
        originY = frameY;
        scale = frameScale;
        seat(map, player);
        int hover = slotAt(fx, fy);

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (int a = 0; a < SLOTS; a++) {
            for (int b = a + 1; b < SLOTS; b++) {
                int first = slotPlayer[a];
                int second = slotPlayer[b];
                if (first == MapSnapshot.NONE || second == MapSnapshot.NONE
                        || !isSelected(first) && !isSelected(second)) {
                    continue;
                }
                int links = links(map, first, second);
                // Несколько соглашений пары идут рядом: линии сдвинуты поперёк, вся связка — по середине.
                int count = Integer.bitCount(links);
                float nx = -(slotY(b) - slotY(a));
                float ny = slotX(b) - slotX(a);
                float length = (float) Math.sqrt(nx * nx + ny * ny);
                int index = 0;
                for (int kind = 0; kind <= AGAINST; kind++) {
                    if ((links >>> kind & 1) == 0) {
                        continue;
                    }
                    float shift = (index++ - (count - 1) / 2f) * 5;
                    shapes.setColor(ROW_COLORS[tab][kind == AGAINST ? PAIRED[tab] : kind]);
                     line(shapes, slotX(a) + nx / length * shift, slotY(a) + ny / length * shift,
                            slotX(b) + nx / length * shift, slotY(b) + ny / length * shift, kind == PAIRED[tab]);
                }
            }
        }
        // Выделенный обведён цветом своей державы; у кого нет листа голов, тот — круг своего цвета.
        for (int slot = 0; slot < SLOTS; slot++) {
            int who = slotPlayer[slot];
            if (who != MapSnapshot.NONE && isSelected(who)) {
                shapes.setColor(new Color(colors[who % colors.length]).mul(0.6f, 0.6f, 0.6f, 1));
                shapes.circle(sx(slotX(slot)), sy(slotY(slot)), (HEAD / 2f + 4) * scale, 64);
            }
            if (who != MapSnapshot.NONE && !leaders.hasHead(who)) {
                shapes.setColor(colors[who % colors.length]);
                shapes.circle(sx(slotX(slot)), sy(slotY(slot)), HEAD / 2f * scale, 48);
            }
        }
        shapes.end();

        batch.begin();
        batch.setColor(Color.WHITE);
        for (int slot = 0; slot < SLOTS; slot++) {
            int who = slotPlayer[slot];
            if (who == MapSnapshot.NONE) {
                continue;
            }
            float left = slotX(slot) - HEAD / 2f;
            float top = slotY(slot) - HEAD / 2f;
            if (leaders.hasHead(who)) {
                int mood = who == player ? LeaderArt.HAPPY : map.atWar(player, who) ? LeaderArt.ANGRY
                        : LeaderArt.NEUTRAL;
                leaders.drawHead(batch, who, map.playerEra(who), mood, sx(left), sy(top + HEAD), HEAD * scale);
            } else {
                font.getData().setScale(2);
                 text(font, batch, map.playerName(who).substring(0, 1), left, slotY(slot) - 16, HEAD, Align.center,
                        Color.WHITE);
                font.getData().setScale(1);
            }
            // Подпись под головой, в цвете державы; у правителя под курсором — ярче.
            Color ink = new Color(colors[who % colors.length]).mul(0.55f, 0.55f, 0.55f, 1);
            smallFont.setColor(slot == hover && slot > 0 ? colors[who % colors.length] : who == player ? FAINT_INK : ink);
            smallFont.draw(batch, leaders.label(map, who), sx(left), sy(top + HEAD + 8), 112 * scale, Align.left, true);
            smallFont.setColor(Color.WHITE);
        }
        if (hidden > 0) {
            text(smallFont, batch, "+" + hidden + " more not shown", 90, 690, 300, Align.left, FAINT_INK);
        }
        int open = tab;
        panel.ifPresent(texture -> batch.draw(texture, sx(PANEL_X), sy(PANEL_Y + PANEL[3]), PANEL[2] * scale,
                PANEL[3] * scale, PANEL[0] + open * (PANEL[2] + 2), PANEL[1], PANEL[2], PANEL[3], false, false));
        for (int i = 0; i < TABS.length; i++) {
             text(smallFont, batch, TABS[i], PANEL_X + TAB_X[i], PANEL_Y + 4, 60, Align.left,
                    i == tab ? TAB_INK : i == tabAt(fx, fy) ? INK : i > TRADES ? FAINT_INK : Color.BLACK);
        }
        String[] names = ROWS[tab];
        int hoverRow = rowAt(fx, fy);
        for (int row = 0; row < names.length; row++) {
            int state = (shown[tab] >>> row & 1) != 0 ? 2 : row == hoverRow ? 1 : 0;
            float y = ROW_Y + row * ROW_STEP;
            checks.ifPresent(texture -> batch.draw(texture, sx(CHECK_X), sy(y + CHECK), CHECK * scale, CHECK * scale,
                    1 + state * (CHECK + 1), 1, CHECK, CHECK, false, false));
             text(smallFont, batch, names[row], SAMPLE_LEFT, y + 1, SAMPLE_RIGHT - SAMPLE_LEFT, Align.center,
                    new Color(ROW_COLORS[tab][row]).mul(0.8f, 0.8f, 0.8f, 1));
        }
        text(smallFont, batch, "With", SAMPLE_LEFT, ROW_Y + PAIRED[tab] * ROW_STEP + 12, 30, Align.left, ORANGE);
         text(smallFont, batch, "Against", SAMPLE_RIGHT - 44, ROW_Y + PAIRED[tab] * ROW_STEP + 12, 44, Align.right,
                ORANGE);
        boolean overAll = fy >= ALL_Y && fy < ALL_Y + 20;
         text(smallFont, batch, "Select All", 745, ALL_Y + 2, 80, Align.left,
                overAll && fx >= 740 && fx < 820 ? TAB_INK : Color.BLACK);
         text(smallFont, batch, "All Off", 880, ALL_Y + 2, 72, Align.right,
                overAll && fx >= 900 && fx < 960 ? TAB_INK : Color.BLACK);
        // Ширина подписей нужна образцам линий, а шрифт мерить можно только здесь.
        float[] gaps = new float[names.length];
        for (int row = 0; row < names.length; row++) {
            gaps[row] = new com.badlogic.gdx.graphics.g2d.GlyphLayout(smallFont, names[row]).width / scale / 2 + 6;
        }
        batch.end();

        // Образцы линий по сторонам от подписи: у союза слева пунктир («с кем»), справа сплошная («против кого»).
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        float middle = (SAMPLE_LEFT + SAMPLE_RIGHT) / 2f;
        for (int row = 0; row < names.length; row++) {
            float y = ROW_Y + row * ROW_STEP + 8;
            shapes.setColor(ROW_COLORS[tab][row]);
            line(shapes, SAMPLE_LEFT, y, middle - gaps[row], y, row == PAIRED[tab]);
            line(shapes, middle + gaps[row], y, SAMPLE_RIGHT, y, false);
        }
        shapes.end();
    }

    /** Отрезок в точках фона; пунктир — штрихами по восемь точек через четыре. */
    private void line(ShapeRenderer shapes, float x1, float y1, float x2, float y2, boolean dashed) {
        float width = Math.max(1.5f, 2.5f * scale);
        if (!dashed) {
            shapes.rectLine(sx(x1), sy(y1), sx(x2), sy(y2), width);
            return;
        }
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        for (float at = 0; at < length; at += 12) {
            float from = at / length;
            float to = Math.min(length, at + 8) / length;
            shapes.rectLine(sx(x1 + (x2 - x1) * from), sy(y1 + (y2 - y1) * from), sx(x1 + (x2 - x1) * to),
                    sy(y1 + (y2 - y1) * to), width);
        }
    }

    private void text(BitmapFont with, SpriteBatch batch, String value, float x, float yFromTop, float width, int align,
                      Color color) {
        with.setColor(color);
        with.draw(batch, value, sx(x), sy(yFromTop), width * scale, align, false);
        with.setColor(Color.WHITE);
    }

    @Override
    public void dispose() {
        panel.ifPresent(Texture::dispose);
        checks.ifPresent(Texture::dispose);
    }
}
