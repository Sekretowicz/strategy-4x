package dev.game4x.desktop;

import com.badlogic.gdx.graphics.Color;
import dev.game4x.assets.civ3.Civ3Diplomacy;
import dev.game4x.gui.Popup;
import dev.game4x.core.ai.DealAi;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;
import dev.game4x.gui.DiplomacyScreen;
import dev.game4x.gui.DiplomacyScreen.Answer;
import dev.game4x.gui.DiplomacyScreen.Mode;
import dev.game4x.gui.DiplomacyScreen.Offer;
import dev.game4x.gui.FrameInput;
import dev.game4x.gui.Render;
import dev.game4x.gui.UiAction;
import dev.game4x.rendercommon.UnitNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Переговоры с другим игроком: ведущий экран {@link DiplomacyScreen} (раскладка, наведение, список и стол — общий слой {@code gui},
 * рисуют рендеры). Здесь игра: что можно предложить решает ядро ({@link DealRules#offerable}); согласится ли собеседник —
 * заглушка ИИ {@link DealAi}; принятая сделка подписывается сразу ({@link DealRules#sign}). Реплики обеих сторон и названия
 * разделов — из {@code Text/diplomacy.txt} оригинала ({@link Civ3Diplomacy}), без файла — свои. Отношения к игроку в ядре
 * нет: из трёх блоков реплик по отношению берётся средний, в войну — враждебный; из блоков по соотношению сил — средний.
 * Роликов правителя и обмена картами нет.
 */
final class DiplomacyDialog {

    /** Разделы списков в порядке значков листа; раздел без пунктов не показывается. */
    private static final String[] SECTIONS = {"Diplomatic Agreements", "Military Alliances", "Trade Embargos", "Maps",
            "Communications", "Strategic Resources", "Luxuries", "Gold", "Technologies", "Cities", "Workers"};
    private static final int SECTION_GOLD = 7;
    /** Строк действующих сделок на сторону: столько вмещает стол. */
    private static final int ACTIVE_FITS = 4;
    private static final int ACTIVE_ROWS = 16;

    /** Ответы игрока: что значит строка. */
    private static final int SAY_DEAL = 0;
    private static final int SAY_PEACE = 1;
    private static final int SAY_WAR = 2;
    private static final int SAY_FAREWELL = 3;
    private static final int SAY_ACCEPT = 4;
    private static final int SAY_WANT = 5;
    private static final int SAY_GIVE = 6;
    private static final int SAY_BACK = 8;

    /** Кто слышит вопросы игрока собеседнику на столе торга (запись партии). */
    @FunctionalInterface
    interface Asked {
        /**
         * @param ask    {@code accept}, {@code counter} или {@code bid}
         * @param answer ступень {@code DealAi.Verdict} строчными, {@code reply} или {@code none}
         * @param reply  встречная сделка собеседника; пусто — её нет
         */
        void asked(int with, long[] items, String ask, String answer, long[] reply);
    }

    private final DiplomacyScreen screen = new DiplomacyScreen();
    private final PopupDialog popups;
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
    private Asked asked = (with, items, ask, answer, reply) -> {
    };
    private World world;
    private int me;
    private int other;
    private String reply = "";

    DiplomacyDialog(PopupDialog popups, Runnable changed, Civ3Diplomacy texts, BooleanSupplier debug) {
        this.popups = popups;
        this.changed = changed;
        this.texts = texts;
        this.debug = debug;
    }

    /**
     * @param numbers номер записи цивилизации каждого игрока в правилах (запись RACE)
     * @param nouns   название народа каждого игрока во множественном числе или пустая строка
     */
    void setPlayers(int[] numbers, String[] nouns) {
        civNumbers = numbers.clone();
        peoples = nouns.clone();
    }

    void onAsked(Asked listener) {
        asked = listener;
    }

    boolean isOpen() {
        return screen.isOpen();
    }

    /** Игрок {@code player} начинает переговоры с {@code with}. */
    void open(World inWorld, int player, int with) {
        world = inWorld;
        me = player;
        other = with;
        screen.open(me, other);
        screen.setTableLabel(this::tableLabel);
        chance = new Random(world.turn() * 31L + with);
        reply = speak(world.diplomacy().atWar(me, other) ? "AIWARGREETINGS" : "AIPEACEGREETINGS", "Greetings.");
    }

    /**
     * {@code with} сам пришёл к игроку {@code player} со сделкой {@code items} ({@code DealAi.proposal}): сразу стол
     * торга с ней и реплика. Обмен — запись оригинала об обмене технологиями; мир, за который ИИ просит плату, —
     * {@code AIGIVEPEACETREATY} («мир в обмен на $GET3»); мир даром или с доплатой от ИИ — своя строка: такой записи
     * в оригинале нет.
     */
    void offer(World inWorld, int player, int with, long[] items) {
        open(inWorld, player, with);
        screen.setMode(Mode.TABLE);
        refreshOffers();
        screen.setDeal(items);
        boolean peace = false;
        for (long item : items) {
            peace |= DealRules.kind(item) == DealRules.Kind.PEACE;
        }
        String asking = payment(me);
        String given = payment(other);
        if (!peace) {
            reply = line("AITECHTRADE", chance.nextInt(1 << 16), asking, "We wish to trade knowledge with you. "
                    + "Will you accept this deal?");
        } else if (!asking.isEmpty()) {
            reply = line("AIGIVEPEACETREATY", chance.nextInt(1 << 16), asking, "This war should end. Give us "
                    + asking + " and we will make peace.");
        } else {
            reply = "\"" + (given.isEmpty() ? "This war serves neither of us. Let us make peace."
                    : "This war serves neither of us. Let us make peace, and we will give you " + given + ".") + "\"";
        }
    }

    // ---- Реплики из Text/diplomacy.txt

    private String leaderOf(int player) {
        String leader = world.players().playerCiv(player) == null ? "" : world.players().playerCiv(player).leader();
        return leader.isEmpty() ? playerName(player) : leader;
    }

    private String adjective(int player) {
        return world.players().playerCiv(player) == null ? playerName(player) : world.players().playerCiv(player).adjective();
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
        int mood = world.diplomacy().atWar(me, other) ? Civ3Diplomacy.HOSTILE : Civ3Diplomacy.NEUTRAL;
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
        for (long item : screen.deal()) {
            if (DealRules.giver(item) == giver) {
                out.append(out.length() == 0 ? "" : ", ").append(tableLabel(item));
            }
        }
        return out.toString();
    }

    /** Что игрок {@code giver} платит по сделке: её пункты без соглашений (мир «даёт» тот, кто его предложил). */
    private String payment(int giver) {
        StringBuilder out = new StringBuilder();
        for (long item : screen.deal()) {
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
        screen.close();
        world = null;
    }

    /** Сразу за стол торга: как первый ответ в разговоре. */
    void openTable() {
        if (screen.isOpen()) {
            say(world.diplomacy().atWar(me, other) ? SAY_PEACE : SAY_DEAL);
        }
    }

    /** Со стола торга — к действующим сделкам пары, как щелчок по «Active»: для проверки по кадру. */
    void showActive() {
        if (screen.mode() == Mode.TABLE) {
            screen.setMode(Mode.ACTIVE);
        }
    }

    /** Раскрывает раздел списка стороны (0 — собеседника, 1 — своя): для проверки по кадру. */
    void expand(int side, int section) {
        screen.expand(side, section);
    }

    /** Кладёт на стол пункт списка стороны по его номеру среди предлагаемого: для проверки по кадру. */
    void placeOffer(int side, int index) {
        if (screen.mode() == Mode.TABLE && index >= 0 && index < screen.offerCount(side)) {
            place(screen.offer(side, index).item());
        }
    }

    /** Выбирает ответ игрока по счёту сверху: для проверки по кадру. */
    void choose(int index) {
        List<Answer> answers = answers();
        if (screen.isOpen() && index >= 0 && index < answers.size()) {
            say(answers.get(index).meaning());
        }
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
            case CITY -> world.cities().name(arg);
            case WORKER -> UnitNames.display(world.units().def(arg).id());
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
        return world.players().playerCiv(player) == null ? "Player " + (player + 1) : world.players().playerCiv(player).name();
    }

    /**
     * Шапка разговора, как в оригинале: держава и отношение её правителя к игроку — «China (Polite)». Очки
     * отношения игроку не показываются; в отладке они рядом с ярлыком — «China (Annoyed, -8)».
     */
    private String title(MapSnapshot map) {
        String level = map.diplomacy().attitudeLevel(other, me).name();
        String label = level.charAt(0) + level.substring(1).toLowerCase(Locale.ROOT);
        if (debug.getAsBoolean()) {
            int points = map.diplomacy().attitude(other, me);
            label += ", " + (points > 0 ? "+" : "") + points;
        }
        return playerName(other) + " (" + label + ")";
    }

    private String leaderName() {
        String leader = world.players().playerCiv(other) == null ? "" : world.players().playerCiv(other).leader();
        return leader.isEmpty() ? playerName(other) : leader;
    }

    private void refreshOffers() {
        screen.setOffers(0, offers(other, me));
        screen.setOffers(1, offers(me, other));
    }

    private List<Offer> offers(int giver, int taker) {
        List<Offer> list = new ArrayList<>();
        for (long item : DealRules.offerable(world, giver, taker)) {
            list.add(new Offer(item, section(world, item), label(item)));
        }
        return list;
    }

    /** Кладёт пункт на стол; о золоте сначала спрашивает, сколько. */
    private void place(long item) {
        if (screen.onTable(item)) {
            return;
        }
        Kind kind = DealRules.kind(item);
        if (kind != Kind.GOLD && kind != Kind.GOLD_PER_TURN) {
            screen.addDeal(item);
            return;
        }
        askGold(kind, DealRules.giver(item), DealRules.amount(item), "", -1);
    }

    /**
     * Правый щелчок по золоту на столе: то же окно суммы, в поле — сумма на столе; новая заменяет её, пустое поле или
     * отказ оставляют как было.
     */
    private void editGold(int placed) {
        long item = screen.dealItem(placed);
        Kind kind = DealRules.kind(item);
        int giver = DealRules.giver(item);
        int most = DealRules.amount(item);
        for (long offered : DealRules.offerable(world, giver, giver == me ? other : me)) {
            if (DealRules.kind(offered) == kind) {
                most = DealRules.amount(offered);
            }
        }
        askGold(kind, giver, most, String.valueOf(DealRules.amount(item)), placed);
    }

    private int dealIndexOf(long item) {
        for (int i = 0; i < screen.dealSize(); i++) {
            if (screen.dealItem(i) == item) {
                return i;
            }
        }
        return -1;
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
        long before = replace >= 0 ? screen.dealItem(replace) : 0;
        popups.show(ask, (closed, ok) -> {
            int amount = 0;
            try {
                amount = Integer.parseInt(closed.field(0).strip());
            } catch (NumberFormatException notNumber) {
                // Пустое или не число — пункт не кладётся.
            }
            if (!ok || amount <= 0 || screen.mode() != Mode.TABLE) {
                return;
            }
            long item = DealRules.item(kind, giver, DealRules.NO_ARG, Math.min(most, amount));
            // Пока окно было открыто, стол мог смениться: заменяется только тот же пункт.
            int at = dealIndexOf(before);
            if (replace < 0) {
                screen.addDeal(item);
            } else if (at >= 0) {
                screen.replaceDeal(at, item);
            }
        });
        popups.focus(0);
    }

    // ---- Ответы игрока

    /** Ответы игрока сейчас: текст и смысл каждого. */
    private List<Answer> answers() {
        List<Answer> list = new ArrayList<>();
        Mode mode = screen.mode();
        if (mode == Mode.TALK) {
            if (world.diplomacy().atWar(me, other)) {
                if (DealRules.canOffer(world, me, other, DealRules.item(Kind.PEACE, me)) == DealRules.Offer.OK) {
                    list.add(new Answer(SAY_PEACE, line("USERPEACETREATY", 0, "", "We would like to discuss peace...")));
                }
            } else {
                list.add(new Answer(SAY_DEAL, line("USERPROPOSAL", 0, "", "We would like to propose a deal...")));
                if (DiplomacyRules.canDeclareWar(world, me, other) == DiplomacyRules.War.OK) {
                    list.add(new Answer(SAY_WAR, line("USERWAR", 0, "", "That's it! Prepare for WAR!")));
                }
            }
            list.add(new Answer(SAY_FAREWELL, line("USEREXIT", 0, "", "That's it. Goodbye, " + leaderName() + ".")));
            return list;
        }
        if (mode == Mode.TABLE && screen.dealSize() > 0) {
            int mine = 0;
            for (long item : screen.deal()) {
                mine += DealRules.giver(item) == me ? 1 : 0;
            }
            int theirs = screen.dealSize() - mine;
            list.add(new Answer(SAY_ACCEPT, line("USEROFFER", 0, "", "Will you accept this deal?")));
            if (mine == 0) {
                list.add(new Answer(SAY_WANT, line("USERASKFORCOUNTER", 0, named(other), "What do you want for this?")));
            } else if (theirs == 0) {
                list.add(new Answer(SAY_GIVE, line("USERASKFOREXCHANGE", 0, named(me),
                        "Would you care to offer something in exchange?")));
            }
        }
        list.add(new Answer(SAY_BACK, line("USERNEVERMIND", 0, "", "Never mind...")));
        return list;
    }

    private void say(int meaning) {
        boolean war = world.diplomacy().atWar(me, other);
        switch (meaning) {
            case SAY_DEAL, SAY_PEACE -> {
                screen.setMode(Mode.TABLE);
                screen.clearDeal();
                refreshOffers();
                if (meaning == SAY_PEACE) {
                    screen.addDeal(DealRules.item(Kind.PEACE, me));
                }
                reply = speak("AIPROPOSALRESPONSE", "I'm listening...");
            }
            case SAY_WAR -> popups.show(Popup.text("Shall we declare war on " + playerName(other) + "?")
                    .advisor(Popup.FOREIGN, Popup.SURPRISED).cancellable(), (closed, ok) -> {
                if (ok && screen.isOpen() && DiplomacyRules.declareWar(world, me, other) == DiplomacyRules.War.OK) {
                    close();
                    changed.run();
                }
            });
            case SAY_FAREWELL -> close();
            case SAY_ACCEPT -> propose();
            case SAY_WANT -> {
                long[] asking = screen.deal();
                long[] counter = DealAi.counter(world, other, me, asking);
                asked.asked(other, asking, "counter", counter.length == 0 ? "none" : "reply", counter);
                if (counter.length == 0) {
                    reply = speak(war ? "AINOCOUNTERWAR" : "AINOCOUNTERPEACE", "I don't think any such trade is possible.");
                } else {
                    screen.setDeal(counter);
                    reply = speak(war ? "AICOUNTERWAR" : "AICOUNTERPEACE", "How about this?");
                }
            }
            case SAY_GIVE -> {
                long[] asking = screen.deal();
                long[] bid = DealAi.bid(world, other, me, asking);
                asked.asked(other, asking, "bid", bid.length == 0 ? "none" : "reply", bid);
                if (bid.length == 0) {
                    reply = speak(war ? "AINOCOUNTERWAR" : "AINOCOUNTERPEACE", "I don't think any such trade is possible.");
                } else {
                    screen.setDeal(bid);
                    reply = speak(war ? "AICOUNTERWAR" : "AICOUNTERPEACE", "How about this?");
                }
            }
            default -> {
                screen.setMode(Mode.TALK);
                screen.clearDeal();
                reply = speak("AIWHATEVER", "Is there anything more?");
            }
        }
    }

    /** Игрок предлагает сделку со стола: принятая подписывается сразу. */
    private void propose() {
        long[] items = screen.deal();
        DealAi.Verdict verdict = DealAi.judge(world, other, me, items);
        asked.asked(other, items, "accept", verdict.name().toLowerCase(Locale.ROOT), new long[0]);
        boolean peace = world.diplomacy().atWar(me, other);
        if (verdict == DealAi.Verdict.ACCEPT && DealRules.sign(world, me, other, items) == DealRules.Offer.OK) {
            screen.clearDeal();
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
        if (screen.mode() == Mode.TABLE && screen.dealSize() > 0) {
            return switch (DealAi.judge(world, other, me, screen.deal())) {
                case ACCEPT -> "They will accept this deal.";
                case CLOSE -> "They are close to accepting this deal.";
                case DOUBTFUL -> "I doubt they would accept this.";
                case INSULTED -> "They would be insulted by this offer.";
                case NEVER -> "They will never agree to this.";
            };
        }
        String name = playerName(other);
        return world.diplomacy().atWar(me, other) ? "We are at war with " + name + "."
                : world.diplomacy().hasEmbassy(me, other) ? "We are at peace with " + name + " and have an embassy there."
                : "We are at peace with " + name + ". We have no embassy there.";
    }

    /** Esc: со стола — назад к разговору, из разговора — прочь. */
    private void back() {
        if (screen.mode() == Mode.TALK) {
            close();
        } else {
            say(SAY_BACK);
        }
    }

    /**
     * Игрок перезаключает отслужившую срок сделку: после подтверждения она отменяется (мирно), а её пункты,
     * которые ещё можно предложить, ложатся на стол новой.
     */
    private void renegotiate(int number) {
        popups.show(Popup.text("Shall we end this agreement with " + playerName(other) + " and renegotiate it?")
                .advisor(Popup.FOREIGN, Popup.HAPPY).cancellable(), (closed, ok) -> {
            if (!ok || screen.mode() != Mode.ACTIVE || !world.diplomacy().dealExists(number)) {
                return;
            }
            long[] items = world.diplomacy().dealItems(number).clone();
            if (DealRules.cancel(world, number, me) != DealRules.Cancel.OK) {
                return;
            }
            changed.run();
            screen.setMode(Mode.TABLE);
            screen.clearDeal();
            refreshOffers();
            for (long item : items) {
                int giver = DealRules.giver(item);
                if (!screen.onTable(item) && DealRules.canOffer(world, giver, giver == me ? other : me, item)
                        == DealRules.Offer.OK) {
                    screen.addDeal(item);
                }
            }
            reply = speak("AICOUNTERRESPONSE", "Do you have a better idea?");
        });
    }

    // ---- Ввод и рисование

    /** Колесо мыши листает список стороны под курсором. */
    void scroll(int amount, int mouseX, int screenWidth, int screenHeight) {
        screen.scroll(amount, mouseX, screenWidth, screenHeight);
    }

    /** Ввод кадра: общий слой разбирает его, ведущий исполняет то, что касается игры. */
    void update(FrameInput input, int screenWidth, int screenHeight) {
        for (UiAction action : screen.update(input, screenWidth, screenHeight)) {
            if (action instanceof UiAction.DialogAnswer answer) {
                say(answer.meaning());
            } else if (action instanceof UiAction.DialogClearTable) {
                reply = speak("AIPROPOSALRESPONSE", "I'm listening...");
            } else if (action instanceof UiAction.DialogGoldOffer gold) {
                place(gold.item());
            } else if (action instanceof UiAction.DialogGoldEdit edit) {
                editGold(edit.index());
            } else if (action instanceof UiAction.DialogRenegotiate renegotiate) {
                renegotiate(renegotiate.deal());
            } else if (action instanceof UiAction.DialogBack) {
                back();
            }
        }
    }

    /**
     * Рисует переговоры рендером: тексты и списки собираются по текущему состоянию игры, раскладка и наведение — у {@code gui}.
     *
     * @param map    снимок мира: эпоха игрока, отношение собеседника
     * @param colors цвета игроков: заглушка портрета
     */
    void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown, MapSnapshot map, Color[] colors) {
        if (!screen.isOpen()) {
            return;
        }
        Color tint = colors[other % colors.length];
        String[][] headings = new String[2][DiplomacyScreen.SECTIONS];
        for (int side = 0; side < 2; side++) {
            for (int section = 0; section < DiplomacyScreen.SECTIONS; section++) {
                String heading = listed("HEADINGS", SECTIONS.length, section, SECTIONS[section]);
                headings[side][section] = section != SECTION_GOLD ? heading
                        : heading + " (" + world.players().playerGold(giverOf(side)) + " in treasury)";
            }
        }
        screen.setView(new DiplomacyScreen.View(title(map), reply, advice(), leaderName(), playerName(other),
                new float[] {tint.r, tint.g, tint.b}, Math.min(3, map.players().playerEra(me)), other,
                "This deal may be canceled peacefully after " + world.rules().diplomacy().dealTurns() + " turns.",
                answers(), activeRows(), headings));
        render.begin(screenWidth, screenHeight);
        screen.paint(render, screenWidth, screenHeight, mouseX, mouseYDown, popups.isOpen());
        render.end();
    }

    /**
     * Строки действующих сделок пары: слева то, что даёт собеседник, справа — игрок; обоюдное соглашение стоит с обеих
     * сторон.
     */
    private List<DiplomacyScreen.ActiveRow> activeRows() {
        List<DiplomacyScreen.ActiveRow> rows = new ArrayList<>();
        int[] used = new int[2];
        for (int number = 0; number < world.diplomacy().dealSlots(); number++) {
            if (!world.diplomacy().dealExists(number) || !DealRules.party(world, number, me)
                    || !DealRules.party(world, number, other)) {
                continue;
            }
            for (long item : world.diplomacy().dealItems(number)) {
                for (int side = 0; side < 2; side++) {
                    if ((DealRules.kind(item).mutual() || DealRules.giver(item) == giverOf(side)) && used[side] < ACTIVE_FITS
                            && rows.size() < ACTIVE_ROWS) {
                        used[side]++;
                        int left = DealRules.turnsLeft(world, number);
                        rows.add(new DiplomacyScreen.ActiveRow(number, item, side, left,
                                (left > 0 ? "(" + left + ") " : "") + tableLabel(item)));
                    }
                }
            }
        }
        return rows;
    }
}
