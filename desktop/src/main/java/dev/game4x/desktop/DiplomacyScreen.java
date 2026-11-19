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
import dev.game4x.assets.civ3.Civ3Diplomacy;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.ai.DealAi;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.PassageRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.TradeRules;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Locale;
import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Переговоры с другим игроком по снимкам оригинала, поверх карты: портрет правителя, под ним разговор
 * (лист {@code Art/Diplomacy/talk_offer.pcx}), а после «предложить сделку» — стол торга
 * ({@code counter.pcx}): слева то, что может дать собеседник, справа — что может дать игрок, посередине
 * сама сделка («We Want» слева, «We Offer» справа). Щелчок по разделу раскрывает его, по пункту — кладёт пункт на стол, по пункту на столе —
 * убирает его.
 *
 * <p>Что можно предложить, решает ядро ({@link DealRules#offerable}); согласится ли собеседник — заглушка
 * ИИ {@link DealAi}; принятая сделка подписывается сразу ({@link DealRules#sign}). Реплики обеих сторон и
 * названия разделов — из {@code Text/diplomacy.txt} оригинала ({@link Civ3Diplomacy}), без файла — свои.
 * Отношения к игроку в ядре нет: из трёх блоков реплик по отношению берётся средний, в войну — враждебный;
 * из блоков по соотношению сил — средний. Роликов правителя и обмена картами нет.
 */
final class DiplomacyScreen implements Disposable {

    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    /** Портрет правителя в рамке листа. */
    private static final int PORTRAIT_X = 411;
    private static final int PORTRAIT_Y = 60;
    /** Окно разговора: шапка, реплика правителя и ответы игрока, прижатые к низу. */
    private static final int TALK_X = 297;
    private static final int TALK_Y = 326;
    private static final int TALK_W = 438;
    private static final int TALK_BOTTOM = 566;
    private static final int LINE = 17;
    /** Стол торга: верхнее окно с репликой, сама сделка, окно ответов, полоса «New | Active». */
    private static final int DEAL_X = 311;
    private static final int DEAL_Y = 438;
    private static final int DEAL_W = 411;
    private static final int DEAL_H = 102;
    private static final int DEAL_ROW = 17;
    private static final int ANSWERS_BOTTOM = 702;
    private static final int BAR_Y = 722;
    private static final int CLEAR_X = 377;
    private static final int NEW_X = 480;
    private static final int ACTIVE_X = 570;
    /** Списки сторон: левый край каждого, первая строка, сколько строк входит, где значок раздела. */
    private static final int[] SIDE_X = {40, 790};
    private static final int SIDE_Y = 226;
    private static final int SIDE_W = 198;
    private static final int SIDE_ROWS = 22;
    /**
     * Значки разделов в листе {@code diplo_icons.pcx}: мелкие (у свёрнутого раздела) и крупные (у раскрытого,
     * высотой в две строки) — {@code {x листа, шаг, сторона, сдвиг от левого края списка}}.
     */
    private static final int[] SMALL_ICON = {231, 19, 19, 174};
    private static final int[] LARGE_ICON = {2, 39, 38, 164};
    /** Стрелки прокрутки списков ({@code uparrow.pcx}, {@code downarrow.pcx}) — у внутреннего края каждого. */
    private static final int[] ARROW_X = {262, 744};
    private static final int ARROW_UP_Y = 366;
    private static final int ARROW_DOWN_Y = 590;
    private static final int ARROW_W = 26;
    private static final int ARROW_H = 24;
    private static final int ARROW_ROWS = 5;
    /** Советник справа вверху — как на экранах советников. */
    private static final int ADVISOR_X = 850;
    private static final int ADVISOR_CELL = 150;
    private static final int ADVISOR_SHOWN = 108;
    private static final int SPEECH_X = 801;
    private static final int SPEECH_Y = 106;
    private static final int SPEECH_W = 207;
    private static final int SPEECH_H = 102;
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);
    private static final Color HOVER_INK = new Color(0.15f, 0.15f, 0.85f, 1);
    /** Шапка окна и реплика собеседника. */
    private static final Color SPEECH_INK = new Color(0.50f, 0.42f, 0.05f, 1);
    private static final Color NOTE_INK = new Color(0.85f, 0.10f, 0.10f, 1);

    /** Разделы списков в порядке значков листа; раздел без пунктов не показывается. */
    private static final String[] SECTIONS = {"Diplomatic Agreements", "Military Alliances", "Trade Embargos", "Maps",
            "Communications", "Strategic Resources", "Luxuries", "Gold", "Technologies", "Cities", "Workers"};
    private static final int SECTION_GOLD = 7;

    private static final int CLOSED = 0;
    private static final int TALK = 1;
    private static final int TABLE = 2;
    /** Стол показывает действующие сделки пары, а не новую. */
    private static final int ACTIVE = 3;
    /** Собеседник требует убрать войска из его границ ({@code PassageRules}): разговор с двумя ответами, как {@link #TALK}. */
    private static final int DEMAND = 4;

    /** Ответы игрока: что значит строка под курсором. */
    private static final int SAY_DEAL = 0;
    private static final int SAY_PEACE = 1;
    private static final int SAY_WAR = 2;
    private static final int SAY_FAREWELL = 3;
    private static final int SAY_ACCEPT = 4;
    private static final int SAY_WANT = 5;
    private static final int SAY_GIVE = 6;
    private static final int SAY_BACK = 8;
    private static final int SAY_WITHDRAW = 9;
    private static final int SAY_REFUSE = 10;

    private final LeaderArt leaders;
    private final PopupWindow popups;
    private final BitmapFont font;
    private final Optional<Texture> talkSheet;
    private final Optional<Texture> tableSheet;
    private final Optional<Texture> icons;
    private final Optional<Texture> advisor;
    private final Optional<Texture> speech;
    private final Optional<Texture> upArrow;
    private final Optional<Texture> downArrow;
    /** Зовётся, когда переговоры изменили мир: клиент берёт новый снимок. */
    private final Runnable changed;
    /** Включён ли отладочный слой: тогда в шапке рядом с ярлыком отношения — его очки. */
    private final BooleanSupplier debug;
    private final Civ3Diplomacy texts;
    /** По игроку: номер записи его цивилизации в правилах и название народа («Romans») — для реплик. */
    private int[] civNumbers = new int[0];
    private String[] peoples = new String[0];
    /** Какой из вариантов реплики скажет собеседник; не влияет ни на что, кроме слов. */
    private Random chance = new Random();

    private int mode = CLOSED;
    private World world;
    private int me;
    private int other;
    private String reply = "";
    /** Сделка на столе. */
    private final List<Long> deal = new ArrayList<>();
    /** Что может дать каждая сторона (своя, чужая) — пересчитывается, когда меняется мир. */
    private final long[][] offers = new long[2][0];
    /** Раскрытые разделы каждой стороны — бит на раздел; прокрутка списков. */
    private final int[] expanded = new int[2];
    private final int[] scroll = new int[2];
    /** Рабочее место под строки списка: раздел — {@code -1 - номер}, пункт — номер в {@link #offers}. */
    private final int[] rows = new int[256];
    /** Строки действующих сделок на столе: номер сделки, пункт и сторона (0 — собеседник, 1 — игрок). */
    private final int[] activeDeal = new int[16];
    private final long[] activeItem = new long[16];
    private final int[] activeSide = new int[16];
    private final int[] says = new int[5];
    private final String[] lines = new String[5];
    private float originX;
    private float originY;
    private float scale = 1;

    DiplomacyScreen(Optional<Civ3Install> civ3, LeaderArt leaders, PopupWindow popups, BitmapFont font,
                    Runnable changed, Civ3Diplomacy texts, BooleanSupplier debug) {
        this.leaders = leaders;
        this.debug = debug;
        this.popups = popups;
        this.font = font;
        this.changed = changed;
        this.texts = texts;
        talkSheet = load(civ3, "Art/Diplomacy/talk_offer.pcx");
        tableSheet = load(civ3, "Art/Diplomacy/counter.pcx");
        icons = load(civ3, "Art/Diplomacy/diplo_icons.pcx");
        advisor = load(civ3, "Art/SmallHeads/popupFOREIGN.pcx");
        speech = load(civ3, "Art/Advisors/diplowinbox.pcx");
        upArrow = load(civ3, "Art/Diplomacy/uparrow.pcx");
        downArrow = load(civ3, "Art/Diplomacy/downarrow.pcx");
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли листы переговоров; без них экран не открывается. */
    boolean available() {
        return talkSheet.isPresent() && tableSheet.isPresent();
    }

    boolean isOpen() {
        return mode != CLOSED;
    }

    /**
     * @param numbers номер записи цивилизации каждого игрока в правилах (запись RACE)
     * @param nouns   название народа каждого игрока во множественном числе или пустая строка
     */
    void setPlayers(int[] numbers, String[] nouns) {
        civNumbers = numbers.clone();
        peoples = nouns.clone();
    }

    /** Кто слышит вопросы игрока собеседнику на столе торга (запись партии). */
    interface Asked {
        /**
         * @param ask    {@code accept}, {@code counter} или {@code bid}
         * @param answer ступень {@code DealAi.Verdict} строчными, {@code reply} или {@code none}
         * @param reply  встречная сделка собеседника; пусто — её нет
         */
        void asked(int with, long[] items, String ask, String answer, long[] reply);
    }

    private Asked asked = (with, items, ask, answer, reply) -> {
    };

    void onAsked(Asked listener) {
        asked = listener;
    }

    /** Игрок {@code player} начинает переговоры с {@code with}. */
    void open(World inWorld, int player, int with) {
        world = inWorld;
        me = player;
        other = with;
        mode = TALK;
        deal.clear();
        expanded[0] = expanded[1] = 0;
        scroll[0] = scroll[1] = 0;
        chance = new Random(world.turn() * 31L + with);
        reply = speak(world.atWar(me, other) ? "AIWARGREETINGS" : "AIPEACEGREETINGS", "Greetings.");
    }

    /**
     * {@code with} сам пришёл к игроку {@code player} со сделкой {@code items} ({@code DealAi.proposal}): сразу стол
     * торга с ней и реплика. Обмен — запись оригинала об обмене технологиями; мир, за который ИИ просит плату, —
     * {@code AIGIVEPEACETREATY} («мир в обмен на $GET3»); мир даром или с доплатой от ИИ — своя строка: такой записи
     * в оригинале нет.
     */
    void offer(World inWorld, int player, int with, long[] items) {
        open(inWorld, player, with);
        mode = TABLE;
        refreshOffers();
        setDeal(items);
        boolean peace = false;
        for (long item : items) {
            peace |= DealRules.kind(item) == DealRules.Kind.PEACE;
        }
        String asked = payment(me);
        String given = payment(other);
        if (!peace) {
            reply = line("AITECHTRADE", chance.nextInt(1 << 16), asked, "We wish to trade knowledge with you. "
                    + "Will you accept this deal?");
        } else if (!asked.isEmpty()) {
            reply = line("AIGIVEPEACETREATY", chance.nextInt(1 << 16), asked, "This war should end. Give us "
                    + asked + " and we will make peace.");
        } else {
            reply = "\"" + (given.isEmpty() ? "This war serves neither of us. Let us make peace."
                    : "This war serves neither of us. Let us make peace, and we will give you " + given + ".") + "\"";
        }
    }

    /**
     * {@code with} требует от игрока {@code player} убрать войска из его границ, куда они вошли без права прохода
     * ({@code PassageRules.demands}). Со второй жалобы «да» выдворяет войска сразу — собеседник говорит об этом прямо.
     */
    void demand(World inWorld, int player, int with) {
        open(inWorld, player, with);
        mode = DEMAND;
        reply = "\"" + (PassageRules.forces(world, other, me)
                ? "Your soldiers are on our land again! Withdraw them now, or we will see them out ourselves."
                : "Your soldiers have entered our borders without permission. Withdraw them.") + "\"";
    }

    // ---- Реплики из Text/diplomacy.txt

    private String leaderOf(int player) {
        String leader = world.playerCiv(player) == null ? "" : world.playerCiv(player).leader();
        return leader.isEmpty() ? playerName(player) : leader;
    }

    private String adjective(int player) {
        return world.playerCiv(player) == null ? playerName(player) : world.playerCiv(player).adjective();
    }

    private String people(int player) {
        return player < peoples.length && !peoples[player].isEmpty() ? peoples[player] : playerName(player);
    }

    /**
     * Реплика записи файла с подставленными именами, в кавычках.
     *
     * @param variant  какой из вариантов блока взять
     * @param items    о каких пунктах сделки речь ({@code $GIVE0}) или пусто
     * @param fallback что сказать, если записи в файле нет
     */
    private String line(String section, int variant, String items, String fallback) {
        Map<String, String> values = new HashMap<>();
        values.put(Civ3Diplomacy.OUR_LEADER, leaderOf(me));
        values.put(Civ3Diplomacy.OUR_CIV, playerName(me));
        values.put(Civ3Diplomacy.OUR_ADJECTIVE, adjective(me));
        values.put(Civ3Diplomacy.OUR_NOUN, people(me));
        values.put(Civ3Diplomacy.THEIR_LEADER, leaderOf(other));
        values.put(Civ3Diplomacy.THEIR_CIV, playerName(other));
        values.put(Civ3Diplomacy.THEIR_ADJECTIVE, adjective(other));
        values.put(Civ3Diplomacy.THEIR_NOUN, people(other));
        values.put(Civ3Diplomacy.ITEMS, items);
        values.put(Civ3Diplomacy.OFFERED, named(other));
        // Отношения к игроку в ядре нет: в мире — средний блок реплик, в войну — враждебный; сила — средняя.
        int mood = world.atWar(me, other) ? Civ3Diplomacy.HOSTILE : Civ3Diplomacy.NEUTRAL;
        int civ = other < civNumbers.length ? civNumbers[other] : 0;
        String text = texts.section(section).flatMap(found -> found.line(civ, Civ3Diplomacy.NEUTRAL, mood, variant)
                .map(chosen -> Civ3Diplomacy.fill(found, chosen, values))).filter(said -> !said.isBlank())
                .orElse(fallback);
        return "\"" + text + "\"";
    }

    /** Реплика собеседника: случайный вариант записи. */
    private String speak(String section, String fallback) {
        return line(section, chance.nextInt(1 << 16), "", fallback);
    }

    /** Пункты сделки, которые даёт игрок {@code giver}, через запятую: для реплик о них. */
    private String named(int giver) {
        StringBuilder out = new StringBuilder();
        for (long item : deal) {
            if (DealRules.giver(item) == giver) {
                out.append(out.length() == 0 ? "" : ", ").append(tableLabel(item));
            }
        }
        return out.toString();
    }

    /** Что игрок {@code giver} платит по сделке: её пункты без соглашений (мир «даёт» тот, кто его предложил). */
    private String payment(int giver) {
        StringBuilder out = new StringBuilder();
        for (long item : deal) {
            if (DealRules.giver(item) == giver && !DealRules.kind(item).mutual()) {
                out.append(out.length() == 0 ? "" : ", ").append(tableLabel(item));
            }
        }
        return out.toString();
    }

    /** Строка записи-списка файла ({@code HEADINGS}, {@code AGREEMENTS}, {@code GOLD}) или своя, если список не тот. */
    private String listed(String section, int size, int index, String fallback) {
        List<String> names = texts.list(section);
        return names.size() == size ? names.get(index) : fallback;
    }

    /** Чьи пункты в списке стороны: слева — собеседника, справа — игрока. */
    private int giverOf(int side) {
        return side == 0 ? other : me;
    }

    void close() {
        mode = CLOSED;
        world = null;
    }

    /** Сразу за стол торга: как первый ответ в разговоре. */
    void openTable() {
        if (mode != CLOSED) {
            say(world.atWar(me, other) ? SAY_PEACE : SAY_DEAL);
        }
    }

    /** Со стола торга — к действующим сделкам пары, как щелчок по «Active»: для проверки по кадру. */
    void showActive() {
        if (mode == TABLE) {
            mode = ACTIVE;
        }
    }

    /** Раскрывает раздел списка стороны (0 — своя, 1 — чужая): для проверки по кадру. */
    void expand(int side, int section) {
        expanded[side] |= 1 << section;
    }

    /** Кладёт на стол пункт списка стороны по его номеру среди предлагаемого: для проверки по кадру. */
    void placeOffer(int side, int index) {
        if (mode == TABLE && index >= 0 && index < offers[side].length) {
            place(offers[side][index]);
        }
    }

    /** Выбирает ответ игрока по счёту сверху: для проверки по кадру. */
    void choose(int index) {
        if (mode != CLOSED && index >= 0 && index < answers()) {
            say(says[index]);
        }
    }

    void layout(int screenWidth, int screenHeight) {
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

    // ---- Что лежит в списках и на столе

    private static int section(World world, long item) {
        return switch (DealRules.kind(item)) {
            case PEACE, ROP, MPP -> 0;
            case ALLIANCE -> 1;
            case EMBARGO -> 2;
            case WORLD_MAP, TERRITORY_MAP -> 3;
            case CONTACT -> 4;
            case RESOURCE -> world.map().resourceTypes().get(DealRules.arg(item)).kind() == ResourceDef.Kind.LUXURY
                    ? 6 : 5;
            case GOLD, GOLD_PER_TURN -> SECTION_GOLD;
            case TECH -> 8;
            case CITY -> 9;
            case WORKER -> 10;
        };
    }

    /** Как пункт называется в списке стороны (раздел над ним уже сказал, что это). */
    private String label(long item) {
        int arg = DealRules.arg(item);
        return switch (DealRules.kind(item)) {
            case PEACE -> listed("AGREEMENTS", 3, 0, "Peace Treaty");
            case ROP -> listed("AGREEMENTS", 3, 2, "Right of Passage");
            case MPP -> listed("AGREEMENTS", 3, 1, "Mutual Protection Pact");
            case ALLIANCE, EMBARGO -> "vs. " + playerName(arg);
            case CONTACT -> playerName(arg);
            case WORLD_MAP -> "World Map";
            case TERRITORY_MAP -> "Territory Map";
            // Как в оригинале: сколько источников останется у дающего сверх одного.
            case RESOURCE -> world.map().resourceTypes().get(arg).name() + " ("
                    + Math.max(0, TradeRules.exportable(world, DealRules.giver(item), arg) - 1) + " extra)";
            case GOLD -> listed("GOLD", 2, 1, "Lump Sum");
            case GOLD_PER_TURN -> listed("GOLD", 2, 0, "Per Turn");
            case TECH -> world.techs().get(arg).name();
            case CITY -> world.cityName(arg);
            case WORKER -> Civ3UnitRenderer.displayName(world.unitDef(arg).id());
        };
    }

    /** Как пункт называется на столе. */
    private String tableLabel(long item) {
        return switch (DealRules.kind(item)) {
            case ALLIANCE -> "Alliance " + label(item);
            case EMBARGO -> "Embargo " + label(item);
            case CONTACT -> "Contact with " + label(item);
            case GOLD -> DealRules.amount(item) + " Gold";
            case GOLD_PER_TURN -> DealRules.amount(item) + " Gold per turn";
            case RESOURCE -> world.map().resourceTypes().get(DealRules.arg(item)).name();
            default -> label(item);
        };
    }

    private String playerName(int player) {
        return world.playerCiv(player) == null ? "Player " + (player + 1) : world.playerCiv(player).name();
    }

    /**
     * Шапка разговора, как в оригинале: держава и отношение её правителя к игроку — «China (Polite)». Очки
     * отношения игроку не показываются; в отладке они рядом с ярлыком — «China (Annoyed, -8)».
     */
    private String title(MapSnapshot map) {
        String level = map.attitudeLevel(other, me).name();
        String label = level.charAt(0) + level.substring(1).toLowerCase(Locale.ROOT);
        if (debug.getAsBoolean()) {
            int points = map.attitude(other, me);
            label += ", " + (points > 0 ? "+" : "") + points;
        }
        return playerName(other) + " (" + label + ")";
    }

    private String leaderName() {
        String leader = world.playerCiv(other) == null ? "" : world.playerCiv(other).leader();
        return leader.isEmpty() ? playerName(other) : leader;
    }

    private void refreshOffers() {
        offers[0] = DealRules.offerable(world, other, me);
        offers[1] = DealRules.offerable(world, me, other);
    }

    /**
     * Строки списка стороны в {@link #rows}: разделы, в которых есть пункты, и под раскрытыми — их пункты.
     *
     * @return сколько строк
     */
    private int listRows(int side) {
        int count = 0;
        for (int section = 0; section < SECTIONS.length; section++) {
            boolean header = false;
            for (int i = 0; i < offers[side].length && count < rows.length - 1; i++) {
                if (section(world, offers[side][i]) != section) {
                    continue;
                }
                if (!header) {
                    rows[count++] = -1 - section;
                    header = true;
                }
                if ((expanded[side] >>> section & 1) != 0) {
                    rows[count++] = i;
                }
            }
        }
        return count;
    }

    /** Строка списка стороны под точкой фона или -1; сами строки — в {@link #rows} после вызова. */
    private int listRowAt(int side, float fx, float fy) {
        int count = listRows(side);
        int row = (int) Math.floor((fy - SIDE_Y) / LINE) + scroll[side];
        return fx >= SIDE_X[side] && fx < SIDE_X[side] + SIDE_W && fy >= SIDE_Y && row < count
                && row - scroll[side] < SIDE_ROWS ? row : -1;
    }

    private long[] dealItems() {
        long[] items = new long[deal.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = deal.get(i);
        }
        return items;
    }

    private void setDeal(long[] items) {
        deal.clear();
        for (long item : items) {
            deal.add(item);
        }
    }

    /** Лежит ли уже на столе такой же пункт: обоюдное соглашение — с любой стороны. */
    private boolean onTable(long item) {
        Kind kind = DealRules.kind(item);
        for (long placed : deal) {
            if (DealRules.kind(placed) == kind && DealRules.arg(placed) == DealRules.arg(item)
                    && (kind.mutual() || DealRules.giver(placed) == DealRules.giver(item))) {
                return true;
            }
        }
        return false;
    }

    private int sideCount(int giver) {
        int count = 0;
        for (long item : deal) {
            count += DealRules.giver(item) == giver ? 1 : 0;
        }
        return count;
    }

    /** Пункт на столе под точкой фона (номер в {@link #deal}) или -1. */
    private int dealItemAt(float fx, float fy) {
        if (mode != TABLE || fy < DEAL_Y + 5 || fx < DEAL_X || fx >= DEAL_X + DEAL_W) {
            return -1;
        }
        int giver = fx < DEAL_X + DEAL_W / 2f ? other : me;
        // Первая строка стола — подписи «We Want» и «We Offer».
        int row = (int) Math.floor((fy - DEAL_Y - 5) / DEAL_ROW) - 1;
        if (row < 0) {
            return -1;
        }
        for (int i = 0; i < deal.size(); i++) {
            if (DealRules.giver(deal.get(i)) == giver && row-- == 0) {
                return i;
            }
        }
        return -1;
    }

    /** Кладёт пункт на стол; о золоте сначала спрашивает, сколько. */
    private void place(long item) {
        if (onTable(item)) {
            return;
        }
        Kind kind = DealRules.kind(item);
        if (kind != Kind.GOLD && kind != Kind.GOLD_PER_TURN) {
            deal.add(item);
            return;
        }
        askGold(kind, DealRules.giver(item), DealRules.amount(item), "", -1);
    }

    /**
     * Правый щелчок по золоту на столе: то же окно суммы, в поле — сумма на столе; новая заменяет её, пустое поле или
     * отказ оставляют как было.
     */
    private void editGold(int placed) {
        long item = deal.get(placed);
        Kind kind = DealRules.kind(item);
        int giver = DealRules.giver(item);
        int most = DealRules.amount(item);
        for (long offered : offers[giver == me ? 1 : 0]) {
            if (DealRules.kind(offered) == kind) {
                most = DealRules.amount(offered);
            }
        }
        askGold(kind, giver, most, String.valueOf(DealRules.amount(item)), placed);
    }

    /**
     * Окно «сколько золота»: сумма до {@code most}; {@code replace} — номер пункта на столе, который она заменит, или -1
     * — положить новый.
     */
    private void askGold(Kind kind, int giver, int most, String amountNow, int replace) {
        String whose = giver == me ? "We can offer" : playerName(other) + " can offer";
        Popup ask = Popup.text(whose + " up to " + most + (kind == Kind.GOLD ? " gold." : " gold per turn."))
                .title(kind == Kind.GOLD ? "Lump Sum" : "Gold Per Turn").cancellable().width(420)
                .row("Amount").field(amountNow, 6);
        long before = replace >= 0 ? deal.get(replace) : 0;
        popups.show(ask, (closed, ok) -> {
            int amount = 0;
            try {
                amount = Integer.parseInt(closed.field(0).strip());
            } catch (NumberFormatException notNumber) {
                // Пустое или не число — пункт не кладётся.
            }
            if (!ok || amount <= 0 || mode != TABLE) {
                return;
            }
            long item = DealRules.item(kind, giver, DealRules.NO_ARG, Math.min(most, amount));
            // Пока окно было открыто, стол мог смениться: заменяется только тот же пункт.
            int at = deal.indexOf(before);
            if (replace < 0) {
                deal.add(item);
            } else if (at >= 0) {
                deal.set(at, item);
            }
        });
        popups.focus(0);
    }

    // ---- Ответы игрока

    /** Ответы игрока сейчас: тексты в {@link #lines}, смысл в {@link #says}. */
    private int answers() {
        int count = 0;
        if (mode == DEMAND) {
            count = answer(count, SAY_WITHDRAW, "Very well, we will withdraw our troops.");
            return answer(count, SAY_REFUSE, "No. Our army goes where it pleases.");
        }
        if (mode == TALK) {
            if (world.atWar(me, other)) {
                if (DealRules.canOffer(world, me, other, DealRules.item(Kind.PEACE, me)) == DealRules.Offer.OK) {
                    count = answer(count, SAY_PEACE, line("USERPEACETREATY", 0, "", "We would like to discuss peace..."));
                }
            } else {
                count = answer(count, SAY_DEAL, line("USERPROPOSAL", 0, "", "We would like to propose a deal..."));
                if (DiplomacyRules.canDeclareWar(world, me, other) == DiplomacyRules.War.OK) {
                    count = answer(count, SAY_WAR, line("USERWAR", 0, "", "That's it! Prepare for WAR!"));
                }
            }
            return answer(count, SAY_FAREWELL, line("USEREXIT", 0, "", "That's it. Goodbye, " + leaderName() + "."));
        }
        if (mode == TABLE && !deal.isEmpty()) {
            int mine = sideCount(me);
            int theirs = deal.size() - mine;
            count = answer(count, SAY_ACCEPT, line("USEROFFER", 0, "", "Will you accept this deal?"));
            if (mine == 0) {
                count = answer(count, SAY_WANT, line("USERASKFORCOUNTER", 0, named(other), "What do you want for this?"));
            } else if (theirs == 0) {
                count = answer(count, SAY_GIVE, line("USERASKFOREXCHANGE", 0, named(me),
                        "Would you care to offer something in exchange?"));
            }
        }
        return answer(count, SAY_BACK, line("USERNEVERMIND", 0, "", "Never mind..."));
    }

    private int answer(int count, int meaning, String text) {
        says[count] = meaning;
        lines[count] = text;
        return count + 1;
    }

    /** Низ окна ответов в текущем режиме. */
    private int answersBottom() {
        return mode == TALK || mode == DEMAND ? TALK_BOTTOM : ANSWERS_BOTTOM;
    }

    private int answerAt(float fx, float fy, int count) {
        int top = answersBottom() - 12 - count * LINE;
        int row = (int) Math.floor((fy - top) / LINE);
        return fx >= TALK_X && fx < TALK_X + TALK_W && fy >= top && row < count ? row : -1;
    }

    private void say(int meaning) {
        boolean war = world.atWar(me, other);
        switch (meaning) {
            case SAY_DEAL, SAY_PEACE -> {
                mode = TABLE;
                deal.clear();
                refreshOffers();
                if (meaning == SAY_PEACE) {
                    deal.add(DealRules.item(Kind.PEACE, me));
                }
                reply = speak("AIPROPOSALRESPONSE", "I'm listening...");
            }
            case SAY_WAR -> popups.show(Popup.text("Shall we declare war on " + playerName(other) + "?")
                    .advisor(Popup.FOREIGN, Popup.SURPRISED).cancellable(), (closed, ok) -> {
                if (ok && mode != CLOSED && DiplomacyRules.declareWar(world, me, other) == DiplomacyRules.War.OK) {
                    close();
                    changed.run();
                }
            });
            case SAY_FAREWELL -> close();
            case SAY_WITHDRAW -> {
                int moved = PassageRules.agree(world, other, me);
                String host = playerName(other);
                close();
                if (moved > 0) {
                    changed.run();
                    popups.show(Popup.text(moved + (moved == 1 ? " unit was" : " units were") + " escorted out of "
                            + host + " territory.").advisor(Popup.FOREIGN, Popup.SURPRISED), (closed, ok) -> { });
                }
            }
            case SAY_REFUSE -> {
                PassageRules.refuse(world, other, me);
                close();
            }
            case SAY_ACCEPT -> propose();
            case SAY_WANT -> {
                long[] asking = dealItems();
                long[] counter = DealAi.counter(world, other, me, asking);
                asked.asked(other, asking, "counter", counter.length == 0 ? "none" : "reply", counter);
                if (counter.length == 0) {
                    reply = speak(war ? "AINOCOUNTERWAR" : "AINOCOUNTERPEACE", "I don't think any such trade is possible.");
                } else {
                    setDeal(counter);
                    reply = speak(war ? "AICOUNTERWAR" : "AICOUNTERPEACE", "How about this?");
                }
            }
            case SAY_GIVE -> {
                long[] asking = dealItems();
                long[] bid = DealAi.bid(world, other, me, asking);
                asked.asked(other, asking, "bid", bid.length == 0 ? "none" : "reply", bid);
                if (bid.length == 0) {
                    reply = speak(war ? "AINOCOUNTERWAR" : "AINOCOUNTERPEACE", "I don't think any such trade is possible.");
                } else {
                    setDeal(bid);
                    reply = speak(war ? "AICOUNTERWAR" : "AICOUNTERPEACE", "How about this?");
                }
            }
            default -> {
                mode = TALK;
                deal.clear();
                reply = speak("AIWHATEVER", "Is there anything more?");
            }
        }
    }

    /** Игрок предлагает сделку со стола: принятая подписывается сразу. */
    private void propose() {
        long[] items = dealItems();
        DealAi.Verdict verdict = DealAi.judge(world, other, me, items);
        asked.asked(other, items, "accept", verdict.name().toLowerCase(java.util.Locale.ROOT), new long[0]);
        boolean peace = world.atWar(me, other);
        if (verdict == DealAi.Verdict.ACCEPT && DealRules.sign(world, me, other, items) == DealRules.Offer.OK) {
            deal.clear();
            reply = speak(peace ? "AIACCEPTPEACE" : "AIWILLACCEPT", "We accept.");
            changed.run();
            refreshOffers();
            return;
        }
        reply = switch (verdict) {
            case CLOSE -> speak("AIWEAKREJECT", "We are very close, but you must come up with a little more.");
            case DOUBTFUL -> speak("AINEUTRALREJECT", "I can not accept this deal as is.");
            case INSULTED -> speak("AISTRONGREJECT", "This offer is an insult!");
            default -> speak("AITOTALREJECT", "The answer is NO!");
        };
    }

    /** Что советник думает о сделке на столе, а в разговоре — о собеседнике. */
    private String advice() {
        if (mode == TABLE && !deal.isEmpty()) {
            return switch (DealAi.judge(world, other, me, dealItems())) {
                case ACCEPT -> "They will accept this deal.";
                case CLOSE -> "They are close to accepting this deal.";
                case DOUBTFUL -> "I doubt they would accept this.";
                case INSULTED -> "They would be insulted by this offer.";
                case NEVER -> "They will never agree to this.";
            };
        }
        String name = playerName(other);
        return world.atWar(me, other) ? "We are at war with " + name + "."
                : world.hasEmbassy(me, other) ? "We are at peace with " + name + " and have an embassy there."
                : "We are at peace with " + name + ". We have no embassy there.";
    }

    // ---- Ввод

    /** Колесо мыши листает список стороны под курсором. */
    void scroll(int amount, int x) {
        if (mode != TABLE) {
            return;
        }
        scrollBy((x - originX) / scale < WIDTH / 2f ? 0 : 1, amount);
    }

    private void scrollBy(int side, int amount) {
        scroll[side] = Math.max(0, Math.min(Math.max(0, listRows(side) - SIDE_ROWS), scroll[side] + amount));
    }

    /** Стрелка прокрутки под точкой фона: сторона и направление в {@code {side, direction}} или {@code null}. */
    private int[] arrowAt(float fx, float fy) {
        for (int side = 0; side < 2; side++) {
            if (fx >= ARROW_X[side] && fx < ARROW_X[side] + ARROW_W) {
                if (fy >= ARROW_UP_Y && fy < ARROW_UP_Y + ARROW_H && scroll[side] > 0) {
                    return new int[] {side, -1};
                }
                if (fy >= ARROW_DOWN_Y && fy < ARROW_DOWN_Y + ARROW_H && listRows(side) - scroll[side] > SIDE_ROWS) {
                    return new int[] {side, 1};
                }
            }
        }
        return null;
    }

    /** Esc: со стола — назад к разговору, из разговора — прочь. */
    void back() {
        if (mode == DEMAND) {
            say(SAY_REFUSE);
        } else if (mode == TALK) {
            close();
        } else {
            say(SAY_BACK);
        }
    }

    /** Правый щелчок: по золоту на столе — исправить сумму. */
    void rightClick(int x, int yDown, int screenHeight) {
        float fx = (x - originX) / scale;
        float fy = HEIGHT - (screenHeight - yDown - originY) / scale;
        int placed = dealItemAt(fx, fy);
        if (placed >= 0) {
            Kind kind = DealRules.kind(deal.get(placed));
            if (kind == Kind.GOLD || kind == Kind.GOLD_PER_TURN) {
                editGold(placed);
            }
        }
    }

    void click(int x, int yDown, int screenHeight) {
        float fx = (x - originX) / scale;
        float fy = HEIGHT - (screenHeight - yDown - originY) / scale;
        int count = answers();
        int said = answerAt(fx, fy, count);
        if (said >= 0) {
            say(says[said]);
            return;
        }
        if (mode == TALK || mode == DEMAND) {
            return;
        }
        if (fy >= BAR_Y - 6 && fy < BAR_Y + 22) {
            if (mode == TABLE && fx >= CLEAR_X - 8 && fx < CLEAR_X + 84) {
                deal.clear();
                reply = speak("AIPROPOSALRESPONSE", "I'm listening...");
            } else if (fx >= NEW_X - 8 && fx < NEW_X + 44) {
                mode = TABLE;
            } else if (fx >= ACTIVE_X - 8 && fx < ACTIVE_X + 56) {
                mode = ACTIVE;
            }
            return;
        }
        if (mode == ACTIVE) {
            int row = activeRowAt(fx, fy);
            if (row >= 0 && DealRules.turnsLeft(world, activeDeal[row]) == 0) {
                renegotiate(activeDeal[row]);
            }
            return;
        }
        if (mode != TABLE) {
            return;
        }
        int[] arrow = arrowAt(fx, fy);
        if (arrow != null) {
            scrollBy(arrow[0], arrow[1] * ARROW_ROWS);
            return;
        }
        int placed = dealItemAt(fx, fy);
        if (placed >= 0) {
            deal.remove(placed);
            return;
        }
        for (int side = 0; side < 2; side++) {
            int row = listRowAt(side, fx, fy);
            if (row < 0) {
                continue;
            }
            if (rows[row] < 0) {
                expanded[side] ^= 1 << (-1 - rows[row]);
                scroll[side] = Math.min(scroll[side], Math.max(0, listRows(side) - SIDE_ROWS));
            } else {
                place(offers[side][rows[row]]);
            }
            return;
        }
    }

    // ---- Отрисовка

    /**
     * @param map    снимок мира: эпохи и имена
     * @param colors цвета игроков: заглушка портрета
     */
    void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, MapSnapshot map,
              Color[] colors, int mouseX, int mouseYDown) {
        layout(screenWidth, screenHeight);
        float fx = (mouseX - originX) / scale;
        float fy = HEIGHT - (screenHeight - mouseYDown - originY) / scale;
        boolean table = mode != TALK && mode != DEMAND;
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Optional<Texture> portrait = leaders.portrait(other);
        if (portrait.isEmpty()) {
            // Без портрета в рамке — цвет державы.
            Gdx.gl.glDisable(GL20.GL_BLEND);
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(colors[other % colors.length]);
            shapes.rect(sx(PORTRAIT_X), sy(PORTRAIT_Y + LeaderArt.PORTRAIT_H), LeaderArt.PORTRAIT_W * scale,
                    LeaderArt.PORTRAIT_H * scale);
            shapes.end();
        }
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.begin();
        batch.setColor(Color.WHITE);
        portrait.ifPresent(texture -> batch.draw(texture, sx(PORTRAIT_X), sy(PORTRAIT_Y + LeaderArt.PORTRAIT_H),
                LeaderArt.PORTRAIT_W * scale, LeaderArt.PORTRAIT_H * scale));
        (table ? tableSheet : talkSheet).ifPresent(texture -> batch.draw(texture, originX, originY, WIDTH * scale,
                HEIGHT * scale));
        if (portrait.isEmpty()) {
            font.getData().setScale(2);
            text(font, batch, playerName(other), PORTRAIT_X, PORTRAIT_Y + 100, LeaderArt.PORTRAIT_W, Align.center,
                    Color.WHITE);
            font.getData().setScale(1);
        }
        // Советник с репликой.
        int era = Math.min(3, map.playerEra(me));
        advisor.ifPresent(texture -> batch.draw(texture, sx(ADVISOR_X), sy(6 + ADVISOR_SHOWN), ADVISOR_CELL * scale,
                ADVISOR_SHOWN * scale, 0, 40 + era * ADVISOR_CELL + 2, ADVISOR_CELL, ADVISOR_SHOWN, false, false));
        speech.ifPresent(texture -> batch.draw(texture, sx(SPEECH_X), sy(SPEECH_Y + SPEECH_H), SPEECH_W * scale,
                SPEECH_H * scale));
        font.setColor(Color.BLACK);
        font.draw(batch, advice(), sx(SPEECH_X + 12), sy(SPEECH_Y + 12), (SPEECH_W - 24) * scale, Align.left, true);

        text(font, batch, title(map), TALK_X, TALK_Y + 6, TALK_W, Align.center, SPEECH_INK);
        font.setColor(SPEECH_INK);
        font.draw(batch, reply, sx(TALK_X + 6), sy(TALK_Y + 22), (TALK_W - 12) * scale, Align.left, true);
        int count = answers();
        int hover = popups.isOpen() ? -1 : answerAt(fx, fy, count);
        int top = answersBottom() - 12 - count * LINE;
        for (int i = 0; i < count; i++) {
            text(font, batch, lines[i], TALK_X + 6, top + i * LINE + 2, TALK_W - 12, Align.left,
                    i == hover ? HOVER_INK : Color.BLACK);
        }
        if (table) {
            drawTable(batch, fx, fy);
        }
        font.setColor(Color.WHITE);
        batch.end();
    }

    private void drawTable(SpriteBatch batch, float fx, float fy) {
        boolean overBar = fy >= BAR_Y - 6 && fy < BAR_Y + 22;
        text(font, batch, "New", NEW_X, BAR_Y, 40, Align.left, mode == TABLE ? HOVER_INK
                : overBar && fx >= NEW_X - 8 && fx < NEW_X + 44 ? INK : Color.BLACK);
        text(font, batch, "Active", ACTIVE_X, BAR_Y, 50, Align.left, mode == ACTIVE ? HOVER_INK
                : overBar && fx >= ACTIVE_X - 8 && fx < ACTIVE_X + 56 ? INK : Color.BLACK);
        // Что игрок получает — слева, что отдаёт — справа: подписи стоят всегда; у действующих сделок они другие.
        boolean active = mode == ACTIVE;
        text(font, batch, active ? leaderName() + " Gives" : "We Want", DEAL_X + 6, DEAL_Y + 5, DEAL_W / 2f - 12,
                Align.left, HOVER_INK);
        text(font, batch, active ? "We Give" : "We Offer", DEAL_X + DEAL_W / 2f + 6, DEAL_Y + 5, DEAL_W / 2f - 12,
                Align.right, HOVER_INK);
        boolean lasting = false;
        for (long item : deal) {
            lasting |= DealRules.kind(item).lasting();
        }
        if (active) {
            drawActive(batch, fx, fy);
        } else {
            text(font, batch, "Clear Table", CLEAR_X, BAR_Y, 90, Align.left,
                    overBar && fx >= CLEAR_X - 8 && fx < CLEAR_X + 84 ? INK : Color.BLACK);
        }
        if (lasting && !active) {
            text(font, batch, "This deal may be canceled peacefully after " + world.rules().diplomacy().dealTurns()
                    + " turns.", TALK_X, DEAL_Y + DEAL_H + 22, TALK_W, Align.center, NOTE_INK);
        }
        for (int side = 0; side < 2; side++) {
            // При действующих сделках списки сторон серые: класть на стол нечего.
            int hover = active || popups.isOpen() ? -1 : listRowAt(side, fx, fy);
            int count = listRows(side);
            for (int shown = 0; shown < SIDE_ROWS && shown + scroll[side] < count; shown++) {
                int row = shown + scroll[side];
                float y = SIDE_Y + shown * LINE;
                Color ink = active ? FAINT_INK : row == hover ? HOVER_INK : Color.BLACK;
                if (rows[row] < 0) {
                    int section = -1 - rows[row];
                    String heading = listed("HEADINGS", SECTIONS.length, section, SECTIONS[section]);
                    String name = section != SECTION_GOLD ? heading
                            : heading + " (" + world.playerGold(giverOf(side)) + " in treasury)";
                    // Раздел, из которого всё уже на столе, — бледный.
                    boolean spent = true;
                    for (long item : offers[side]) {
                        spent &= section(world, item) != section || onTable(item);
                    }
                    ink = spent && row != hover ? FAINT_INK : ink;
                    // Раскрытый раздел — с крупным значком, он занимает и строку первого пункта.
                    int[] icon = (expanded[side] >>> section & 1) != 0 ? LARGE_ICON : SMALL_ICON;
                    text(font, batch, name, SIDE_X[side] + 4, y + 1, SMALL_ICON[3] - 6, Align.left, ink);
                    float iconX = SIDE_X[side] + icon[3];
                    icons.ifPresent(texture -> batch.draw(texture, sx(iconX), sy(y + icon[2] - 1), icon[2] * scale,
                            icon[2] * scale, icon[0], section * icon[1], icon[2], icon[2], false, false));
                } else {
                    long item = offers[side][rows[row]];
                    text(font, batch, label(item), SIDE_X[side] + 14, y + 1, SMALL_ICON[3] - 26, Align.left,
                            onTable(item) ? FAINT_INK : ink);
                }
            }
            int at = side;
            if (scroll[side] > 0) {
                upArrow.ifPresent(texture -> batch.draw(texture, sx(ARROW_X[at]), sy(ARROW_UP_Y + ARROW_H),
                        ARROW_W * scale, ARROW_H * scale));
            }
            if (count - scroll[side] > SIDE_ROWS) {
                downArrow.ifPresent(texture -> batch.draw(texture, sx(ARROW_X[at]), sy(ARROW_DOWN_Y + ARROW_H),
                        ARROW_W * scale, ARROW_H * scale));
            }
        }
        if (active) {
            return;
        }
        int hover = popups.isOpen() ? -1 : dealItemAt(fx, fy);
        int[] row = new int[2];
        for (int i = 0; i < deal.size(); i++) {
            int side = DealRules.giver(deal.get(i)) == me ? 1 : 0;
            text(font, batch, tableLabel(deal.get(i)), DEAL_X + 6 + side * DEAL_W / 2f,
                    DEAL_Y + 5 + ++row[side] * DEAL_ROW, DEAL_W / 2f - 12, side == 0 ? Align.left : Align.right,
                    i == hover ? HOVER_INK : Color.BLACK);
        }
    }

    /**
     * Строки действующих сделок пары в {@link #activeDeal}, {@link #activeItem}, {@link #activeSide}: слева то,
     * что даёт собеседник, справа — игрок; обоюдное соглашение стоит с обеих сторон.
     *
     * @return сколько строк
     */
    private int activeRows() {
        int count = 0;
        int[] used = new int[2];
        int fits = (DEAL_H - 5) / DEAL_ROW - 1;
        for (int number = 0; number < world.dealSlots(); number++) {
            if (!world.dealExists(number) || !DealRules.party(world, number, me)
                    || !DealRules.party(world, number, other)) {
                continue;
            }
            for (long item : world.dealItems(number)) {
                for (int side = 0; side < 2; side++) {
                    if ((DealRules.kind(item).mutual() || DealRules.giver(item) == giverOf(side)) && used[side] < fits
                            && count < activeDeal.length) {
                        used[side]++;
                        activeDeal[count] = number;
                        activeItem[count] = item;
                        activeSide[count++] = side;
                    }
                }
            }
        }
        return count;
    }

    /** Строка действующих сделок под точкой фона (номер в {@link #activeDeal}) или -1. */
    private int activeRowAt(float fx, float fy) {
        int row = (int) Math.floor((fy - DEAL_Y - 5) / DEAL_ROW) - 1;
        if (row < 0 || fx < DEAL_X || fx >= DEAL_X + DEAL_W) {
            return -1;
        }
        int side = fx < DEAL_X + DEAL_W / 2f ? 0 : 1;
        int count = activeRows();
        for (int i = 0; i < count; i++) {
            if (activeSide[i] == side && row-- == 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Действующие сделки пары. Пока сделка обязательна, перед пунктом в скобках — сколько ходов осталось, и
     * он серый; отслужившую срок можно щёлкнуть — отменить и перезаключить.
     */
    private void drawActive(SpriteBatch batch, float fx, float fy) {
        int count = activeRows();
        int hover = popups.isOpen() ? -1 : activeRowAt(fx, fy);
        int[] row = new int[2];
        for (int i = 0; i < count; i++) {
            int left = DealRules.turnsLeft(world, activeDeal[i]);
            int side = activeSide[i];
            text(font, batch, (left > 0 ? "(" + left + ") " : "") + tableLabel(activeItem[i]),
                    DEAL_X + 6 + side * DEAL_W / 2f, DEAL_Y + 5 + ++row[side] * DEAL_ROW, DEAL_W / 2f - 12,
                    side == 0 ? Align.left : Align.right, left > 0 ? FAINT_INK : i == hover ? HOVER_INK : Color.BLACK);
        }
    }

    /**
     * Игрок перезаключает отслужившую срок сделку: после подтверждения она отменяется (мирно), а её пункты,
     * которые ещё можно предложить, ложатся на стол новой.
     */
    private void renegotiate(int number) {
        popups.show(Popup.text("Shall we end this agreement with " + playerName(other) + " and renegotiate it?")
                .advisor(Popup.FOREIGN, Popup.HAPPY).cancellable(), (closed, ok) -> {
            if (!ok || mode != ACTIVE || !world.dealExists(number)) {
                return;
            }
            long[] items = world.dealItems(number).clone();
            if (DealRules.cancel(world, number, me) != DealRules.Cancel.OK) {
                return;
            }
            changed.run();
            mode = TABLE;
            deal.clear();
            refreshOffers();
            for (long item : items) {
                int giver = DealRules.giver(item);
                if (!onTable(item) && DealRules.canOffer(world, giver, giver == me ? other : me, item)
                        == DealRules.Offer.OK) {
                    deal.add(item);
                }
            }
            reply = speak("AICOUNTERRESPONSE", "Do you have a better idea?");
        });
    }

    private void text(BitmapFont with, SpriteBatch batch, String value, float x, float yFromTop, float width, int align,
                      Color color) {
        with.setColor(color);
        with.draw(batch, value, sx(x), sy(yFromTop), 0, value.length(), width * scale, align, false, "...");
        with.setColor(Color.WHITE);
    }

    @Override
    public void dispose() {
        for (Optional<Texture> texture : Arrays.asList(talkSheet, tableSheet, icons, advisor, speech, upArrow,
                downArrow)) {
            texture.ifPresent(Texture::dispose);
        }
    }
}
