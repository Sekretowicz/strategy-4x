package dev.game4x.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.core.ai.DealAi;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Переговоры для режима с собственной графикой: окно с тремя столбцами — что может дать собеседник, стол,
 * что может дать игрок — и кнопками ответов (предложить, «что хочешь за это», «что дашь за это», убрать всё,
 * мир или война, действующие сделки). Правила и ИИ те же, что у {@code DiplomacyScreen}: {@code DealRules},
 * {@code DealAi}, {@code DiplomacyRules}; реплик оригинала нет — короткие свои.
 */
final class ProcDiplomacyScreen {

    private static final int W = 980;
    private static final int H = 620;
    private static final int ROW = 22;
    private static final int COL_W = 300;
    private static final Color BACK = new Color(0.07f, 0.09f, 0.13f, 0.97f);
    private static final Color PANEL = new Color(0.13f, 0.17f, 0.23f, 1f);
    private static final Color BUTTON = new Color(0.22f, 0.32f, 0.44f, 1f);
    private static final Color HIGHLIGHT = new Color(0.30f, 0.46f, 0.62f, 1f);
    private static final Color GOLD = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color MUTED = new Color(0.65f, 0.7f, 0.78f, 1f);
    private static final String[] BUTTONS = {"Propose deal", "Ask for terms",
            "Ask for offer", "Clear table", "", "Active deals", "Goodbye"};

    private final Runnable changed;
    private World world;
    private int me;
    private int other;
    private boolean open;
    private boolean active;
    private boolean confirmWar;
    private String reply = "";
    private final List<Long> deal = new ArrayList<>();
    private long[][] offers = {new long[0], new long[0]};
    private final int[] scroll = new int[2];
    private int hover = -1;
    private int hoverRow = -1;
    private int hoverSide = -1;

    ProcDiplomacyScreen(Runnable changed) {
        this.changed = changed;
    }

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    void open(World inWorld, int player, int with) {
        world = inWorld;
        me = player;
        other = with;
        open = true;
        active = false;
        confirmWar = false;
        deal.clear();
        scroll[0] = scroll[1] = 0;
        refreshOffers();
        reply = world.atWar(me, other) ? "We are at war. Speak, or leave." : "Greetings. What do you propose?";
    }

    void offer(World inWorld, int player, int with, long[] items) {
        open(inWorld, player, with);
        for (long item : items) {
            deal.add(item);
        }
        reply = "I have a proposal for you. Do you accept?";
    }

    void back() {
        if (active) {
            active = false;
        } else {
            close();
        }
    }

    private void refreshOffers() {
        offers[0] = DealRules.offerable(world, other, me);
        offers[1] = DealRules.offerable(world, me, other);
    }

    private long[] items() {
        long[] items = new long[deal.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = deal.get(i);
        }
        return items;
    }

    private String playerName(int player) {
        return world.playerCiv(player) == null ? "Player " + (player + 1) : world.playerCiv(player).name();
    }

    private String label(long item) {
        int arg = DealRules.arg(item);
        return switch (DealRules.kind(item)) {
            case PEACE -> "Peace Treaty";
            case ROP -> "Right of Passage";
            case MPP -> "Mutual Protection Pact";
            case ALLIANCE -> "Alliance vs. " + playerName(arg);
            case EMBARGO -> "Embargo vs. " + playerName(arg);
            case CONTACT -> "Contact with " + playerName(arg);
            case WORLD_MAP -> "World Map";
            case TERRITORY_MAP -> "Territory Map";
            case RESOURCE -> world.map().resourceTypes().get(arg).name()
                    + (world.map().resourceTypes().get(arg).kind() == ResourceDef.Kind.LUXURY ? " (luxury)" : "");
            case GOLD -> "Gold (up to " + DealRules.amount(item) + ")";
            case GOLD_PER_TURN -> "Gold per turn (up to " + DealRules.amount(item) + ")";
            case TECH -> world.techs().get(arg).name();
            case CITY -> "City: " + world.cityName(arg);
            case WORKER -> "Worker: " + Civ3UnitRenderer.displayName(world.unitDef(arg).id());
        };
    }

    private String tableLabel(long item) {
        return switch (DealRules.kind(item)) {
            case GOLD -> DealRules.amount(item) + " Gold";
            case GOLD_PER_TURN -> DealRules.amount(item) + " Gold per turn";
            default -> label(item);
        };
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

    private float listX(int width, int side) {
        return left(width) + 14 + (side == 0 ? 0 : 2 * (COL_W + 14));
    }

    private float tableX(int width) {
        return left(width) + 14 + COL_W + 14;
    }

    private float rowTop(int height, int row) {
        return bottom(height) + H - 220 - (row + 1) * ROW;
    }

    private int visible() {
        return (H - 220 - 120) / ROW;
    }

    private float buttonX(int width, int index) {
        return left(width) + 14 + index * 136;
    }

    private String buttonLabel(int index) {
        if (index == 4) {
            return world.atWar(me, other) ? "Discuss peace" : confirmWar ? "Really declare war?" : "Declare war";
        }
        return BUTTONS[index];
    }

    /** Колесо над списком стороны. */
    void scroll(int amount, int x, int width) {
        int side = x < width / 2 ? 0 : 1;
        int max = Math.max(0, offers[side].length - visible());
        scroll[side] = Math.max(0, Math.min(max, scroll[side] + amount));
    }

    /** Что под курсором: {@code [тип, сторона, строка]}; тип 0 — строка списка, 1 — стол, 2 — кнопка, 3 — крестик. */
    private int[] at(int mouseX, int mouseY, int width, int height) {
        float y = height - mouseY;
        if (inside(mouseX, y, left(width) + W - 34, bottom(height) + H - 34, 28, 28)) {
            return new int[]{3, 0, 0};
        }
        for (int i = 0; i < BUTTONS.length; i++) {
            if (inside(mouseX, y, buttonX(width, i), bottom(height) + 14, 130, 36)) {
                return new int[]{2, 0, i};
            }
        }
        for (int side = 0; side < 2; side++) {
            for (int row = 0; row < visible() && scroll[side] + row < offers[side].length; row++) {
                if (inside(mouseX, y, listX(width, side), rowTop(height, row), COL_W, ROW - 2)) {
                    return new int[]{0, side, scroll[side] + row};
                }
            }
        }
        for (int row = 0; row < deal.size() && row < visible(); row++) {
            if (inside(mouseX, y, tableX(width), rowTop(height, row), COL_W, ROW - 2)) {
                return new int[]{1, 0, row};
            }
        }
        return new int[]{-1, 0, 0};
    }

    void click(int mouseX, int mouseY, int width, int height) {
        int[] hit = at(mouseX, mouseY, width, height);
        switch (hit[0]) {
            case 3 -> close();
            case 0 -> {
                long item = offers[hit[1]][hit[2]];
                Kind kind = DealRules.kind(item);
                if (kind == Kind.GOLD || kind == Kind.GOLD_PER_TURN) {
                    int most = DealRules.amount(item);
                    int giver = DealRules.giver(item);
                    for (int i = 0; i < deal.size(); i++) {
                        long placed = deal.get(i);
                        if (DealRules.kind(placed) == kind && DealRules.giver(placed) == giver) {
                            int amount = Math.min(most, DealRules.amount(placed) + 10);
                            deal.set(i, DealRules.item(kind, giver, DealRules.NO_ARG, amount));
                            return;
                        }
                    }
                    deal.add(DealRules.item(kind, giver, DealRules.NO_ARG, Math.min(most, 10)));
                    return;
                }
                for (long placed : deal) {
                    if (DealRules.kind(placed) == kind && DealRules.arg(placed) == DealRules.arg(item)
                            && (kind.mutual() || DealRules.giver(placed) == DealRules.giver(item))) {
                        return;
                    }
                }
                deal.add(item);
            }
            case 1 -> deal.remove(hit[2]);
            case 2 -> button(hit[2]);
            default -> {
            }
        }
    }

    private void button(int index) {
        boolean war = world.atWar(me, other);
        switch (index) {
            case 0 -> propose(war);
            case 1 -> {
                long[] counter = DealAi.counter(world, other, me, items());
                if (counter.length == 0) {
                    reply = "I don't think any such trade is possible.";
                } else {
                    set(counter);
                    reply = "How about this?";
                }
            }
            case 2 -> {
                long[] bid = DealAi.bid(world, other, me, items());
                if (bid.length == 0) {
                    reply = "I don't think any such trade is possible.";
                } else {
                    set(bid);
                    reply = "How about this?";
                }
            }
            case 3 -> deal.clear();
            case 4 -> {
                if (war) {
                    deal.clear();
                    deal.add(DealRules.item(Kind.PEACE, me));
                    reply = "Let us talk about peace.";
                } else if (!confirmWar) {
                    confirmWar = DiplomacyRules.canDeclareWar(world, me, other) == DiplomacyRules.War.OK;
                    if (!confirmWar) {
                        reply = "War cannot be declared on them now.";
                    }
                } else if (DiplomacyRules.declareWar(world, me, other) == DiplomacyRules.War.OK) {
                    close();
                    changed.run();
                }
            }
            case 5 -> active = !active;
            default -> close();
        }
        if (index != 4) {
            confirmWar = false;
        }
    }

    private void set(long[] items) {
        deal.clear();
        for (long item : items) {
            deal.add(item);
        }
    }

    private void propose(boolean war) {
        if (deal.isEmpty()) {
            reply = "There is nothing on the table.";
            return;
        }
        long[] items = items();
        DealAi.Verdict verdict = DealAi.judge(world, other, me, items);
        if (verdict == DealAi.Verdict.ACCEPT && DealRules.sign(world, me, other, items) == DealRules.Offer.OK) {
            deal.clear();
            reply = war ? "Very well, there will be peace." : "We accept.";
            changed.run();
            refreshOffers();
            return;
        }
        reply = switch (verdict) {
            case CLOSE -> "We are very close, but you must come up with a little more.";
            case DOUBTFUL -> "I can not accept this deal as it is.";
            case INSULTED -> "This offer is an insult!";
            default -> "The answer is NO!";
        };
    }

    private String advice() {
        if (!deal.isEmpty()) {
            return switch (DealAi.judge(world, other, me, items())) {
                case ACCEPT -> "Advisor: they will accept this deal.";
                case CLOSE -> "Advisor: they are close to accepting.";
                case DOUBTFUL -> "Advisor: I doubt they would accept this.";
                case INSULTED -> "Advisor: they would be insulted by this offer.";
                case NEVER -> "Advisor: they will never agree to this.";
            };
        }
        return world.atWar(me, other) ? "We are at war with " + playerName(other) + "."
                : "We are at peace with " + playerName(other) + (world.hasEmbassy(me, other) ? ", with an embassy."
                : ", without an embassy.");
    }

    /** Строки действующих сделок пары: номер сделки, пункт. */
    private List<long[]> activeItems() {
        List<long[]> rows = new ArrayList<>();
        for (int number = 0; number < world.dealSlots(); number++) {
            if (!world.dealExists(number) || !DealRules.party(world, number, me)
                    || !DealRules.party(world, number, other)) {
                continue;
            }
            for (long item : world.dealItems(number)) {
                rows.add(new long[]{number, item});
            }
        }
        return rows;
    }

    void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, BitmapFont small, MapSnapshot map,
              Color[] colors, int width, int height, int mouseX, int mouseY) {
        int[] hit = at(mouseX, mouseY, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        float x0 = left(width);
        float y0 = bottom(height);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.55f);
        shapes.rect(0, 0, width, height);
        shapes.setColor(BACK);
        shapes.rect(x0, y0, W, H);
        shapes.setColor(colors[other % colors.length]);
        shapes.rect(x0, y0 + H - 44, W, 44);
        shapes.setColor(PANEL);
        for (int c = 0; c < 3; c++) {
            shapes.rect(x0 + 14 + c * (COL_W + 14), y0 + 64, COL_W, H - 64 - 230);
        }
        shapes.rect(x0 + 14, y0 + H - 160, W - 28, 100);
        shapes.setColor(hit[0] == 3 ? HIGHLIGHT : BUTTON);
        shapes.rect(x0 + W - 34, y0 + H - 34, 28, 28);
        for (int i = 0; i < BUTTONS.length; i++) {
            shapes.setColor(hit[0] == 2 && hit[2] == i ? HIGHLIGHT : BUTTON);
            shapes.rect(buttonX(width, i), y0 + 14, 130, 36);
        }
        for (int side = 0; side < 2; side++) {
            for (int row = 0; row < visible() && scroll[side] + row < offers[side].length; row++) {
                if (hit[0] == 0 && hit[1] == side && hit[2] == scroll[side] + row) {
                    shapes.setColor(BUTTON);
                    shapes.rect(listX(width, side), rowTop(height, row), COL_W, ROW - 2);
                }
            }
        }
        for (int row = 0; row < deal.size() && row < visible(); row++) {
            if (hit[0] == 1 && hit[2] == row) {
                shapes.setColor(BUTTON);
                shapes.rect(tableX(width), rowTop(height, row), COL_W, ROW - 2);
            }
        }
        shapes.end();
        batch.begin();
        font.setColor(Color.WHITE);
        font.draw(batch, playerName(other) + " (" + attitude(map) + ")", x0 + 20, y0 + H - 14, W - 80, Align.left,
                false);
        small.setColor(Color.WHITE);
        small.draw(batch, "X", x0 + W - 34, y0 + H - 14, 28, Align.center, false);
        font.setColor(GOLD);
        font.draw(batch, "\"" + reply + "\"", x0 + 24, y0 + H - 78, W - 48, Align.left, true);
        small.setColor(MUTED);
        small.draw(batch, advice(), x0 + 24, y0 + H - 134, W - 48, Align.left, false);
        font.setColor(GOLD);
        font.draw(batch, active ? "They give (active)" : "We want", listX(width, 0) + 6, y0 + H - 178, COL_W,
                Align.left, false);
        font.draw(batch, active ? "Active agreements" : "On the table", tableX(width) + 6, y0 + H - 178, COL_W,
                Align.left, false);
        font.draw(batch, active ? "We give (active)" : "We offer", listX(width, 1) + 6, y0 + H - 178, COL_W,
                Align.left, false);
        small.setColor(Color.WHITE);
        if (active) {
            int row = 0;
            for (long[] entry : activeItems()) {
                if (row >= visible()) {
                    break;
                }
                int turns = DealRules.turnsLeft(world, (int) entry[0]);
                small.draw(batch, (turns > 0 ? "(" + turns + ") " : "") + (DealRules.kind(entry[1]).mutual()
                        ? "Both: " : playerName(DealRules.giver(entry[1])) + ": ") + tableLabel(entry[1]),
                        tableX(width) + 6, rowTop(height, row) + 17, COL_W - 12, Align.left, false);
                row++;
            }
        } else {
            for (int side = 0; side < 2; side++) {
                for (int row = 0; row < visible() && scroll[side] + row < offers[side].length; row++) {
                    small.draw(batch, label(offers[side][scroll[side] + row]), listX(width, side) + 6,
                            rowTop(height, row) + 17, COL_W - 12, Align.left, false);
                }
            }
            for (int row = 0; row < deal.size() && row < visible(); row++) {
                long item = deal.get(row);
                small.draw(batch, (DealRules.giver(item) == me ? "We give: " : "They give: ") + tableLabel(item),
                        tableX(width) + 6, rowTop(height, row) + 17, COL_W - 12, Align.left, false);
            }
        }
        for (int i = 0; i < BUTTONS.length; i++) {
            small.setColor(Color.WHITE);
            small.draw(batch, buttonLabel(i), buttonX(width, i), y0 + 37, 130, Align.center, false);
        }
        small.setColor(MUTED);
        small.draw(batch, "Click a line to put it on the table (gold: each click adds 10), click the table to remove it",
                x0 + 14, y0 + 64, W - 28, Align.left, false);
        batch.end();
    }

    private String attitude(MapSnapshot map) {
        String level = map.attitudeLevel(other, me).name();
        return level.charAt(0) + level.substring(1).toLowerCase(Locale.ROOT);
    }
}
