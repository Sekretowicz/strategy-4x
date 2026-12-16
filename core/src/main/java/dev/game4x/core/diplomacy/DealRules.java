package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.mechanics.CityTransfer;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.world.World;

import java.util.Arrays;

/**
 * Сделки между игроками, как стол торга Civ3. Пункт сделки — одно число {@code long} (см. {@link #item}):
 * вид ({@link Kind}), кто даёт, аргумент (ресурс, технология, третья сторона, юнит) и количество.
 * Предложение — массив пунктов; подписывают его обе стороны разом ({@link #sign}). Согласие второй
 * стороны здесь не спрашивают — его решает тот, кто зовёт (ИИ — {@code core.ai.DealAi}, человек —
 * интерфейс).
 *
 * <p>Разовые пункты (золото, технология, контакт, рабочий) исполняются при подписании и не хранятся.
 * Длящиеся ({@link Kind#lasting()}) хранит {@link World} как действующую сделку. Первые
 * {@link DiplomacyParams#dealTurns()} ходов сделка обязательна: отменивший её раньше её срывает, и это
 * обижает партнёра ({@link AttitudeRules}, {@link World#brokeDeal}); потом её можно отменить мирно, а сделка, где
 * каждый ход даёт только одна сторона, кончается сама ({@link #expired}). Объявление войны рвёт все сделки пары.
 * Платежи за ход и проверки — в {@link #endTurn}.
 */
public final class DealRules {

    /** Вид пункта сделки. */
    public enum Kind {
        /** Мирный договор: подписание снимает войну. */
        PEACE,
        /** Право прохода. */
        ROP,
        /** Пакт о взаимной защите. */
        MPP,
        /** Военный союз против третьей стороны (аргумент). */
        ALLIANCE,
        /** Торговое эмбарго третьей стороне (аргумент). */
        EMBARGO,
        WORLD_MAP,
        TERRITORY_MAP,
        /** Контакт с третьей стороной (аргумент). */
        CONTACT,
        /** Ресурс (аргумент — номер в списке ресурсов карты), пока сделка жива. */
        RESOURCE,
        /** Золото каждый ход (количество). */
        GOLD_PER_TURN,
        /** Золото разом (количество). */
        GOLD,
        /** Технология (аргумент). */
        TECH,
        /** Город (аргумент). */
        CITY,
        /** Рабочий (аргумент — номер юнита). */
        WORKER;

        private static final Kind[] VALUES = values();

        /** Хранится ли пункт в действующей сделке, а не исполняется разом при подписании. */
        public boolean lasting() {
            return switch (this) {
                case PEACE, ROP, MPP, ALLIANCE, EMBARGO, RESOURCE, GOLD_PER_TURN -> true;
                default -> false;
            };
        }

        /** Соглашение обеих сторон: всё равно, кто из двоих его «даёт». */
        public boolean mutual() {
            return switch (this) {
                case PEACE, ROP, MPP, ALLIANCE, EMBARGO -> true;
                default -> false;
            };
        }
    }

    /** Можно ли предложить пункт или подписать сделку; всё, кроме {@link #OK}, — причина отказа. */
    public enum Offer {
        OK,
        SELF,
        /** Такого игрока нет, это варвары или он выбыл из партии ({@code World.playerDefeated}). */
        NO_PLAYER,
        /** В правилах нет дипломатии. */
        NO_DIPLOMACY,
        NO_CONTACT,
        /** Стороны воюют: можно только мир и разовые пункты к нему; сделка без мира не подписывается. */
        AT_WAR,
        /** Мир предлагают тем, кто и так не воюет. */
        NOT_AT_WAR,
        /** Война или мир с этим игроком заданы сценарием навсегда. */
        LOCKED,
        /** Для соглашений и контактов нужно посольство одной из сторон у другой. */
        NO_EMBASSY,
        /** Не открыта технология, нужная этому виду пункта. */
        NO_TECH,
        /** Между столицами нет торгового пути. */
        NO_ROUTE,
        /** Торговле ресурсами мешает эмбарго. */
        EMBARGO,
        NO_GOLD,
        /** Дающему нечего дать: не знает технологии, нет ресурса, не его юнит. */
        NOT_OWNED,
        /** У получателя это уже есть или такое соглашение уже действует. */
        ALREADY,
        /** Получатель не может изучать эту технологию: не хватает предпосылок. */
        CANNOT_LEARN,
        /** Третья сторона не годится: сам участник, варвары, незнакомец, мёртвый. */
        BAD_TARGET,
        /** У получателя нет столицы, куда прийти рабочему или ресурсу. */
        NO_CAPITAL,
        /** Рабочего отдают только из своей столицы, как в Civ3. */
        NOT_IN_CAPITAL,
        /** Столицу не отдают. */
        CAPITAL,
        /** Такого вида пункта в игре пока нет (карты — тумана войны нет). */
        UNSUPPORTED,
        /** Пункт собран неправильно: дающий не тот, количество не положительное, аргумента нет. */
        BAD_ITEM,
        /** Сделка без пунктов. */
        EMPTY,
        /** Один и тот же пункт дважды. */
        DUPLICATE
    }

    /** Можно ли отменить сделку; всё, кроме {@link #OK}, — причина отказа. */
    public enum Cancel {
        OK,
        NO_DEAL,
        /** Отменяющий — не сторона сделки. */
        NOT_PARTY
    }

    /** Аргумента нет. */
    public static final int NO_ARG = World.NONE;
    private static final int ARG_MASK = 0xFFFFFF;
    private static final int AMOUNT_MAX = 0xFFFFFF;

    private DealRules() {
    }

    // ---- Пункт сделки

    /**
     * Пункт сделки одним числом: биты 0–7 — вид, 8–15 — кто даёт, 16–39 — аргумент, 40–63 — количество.
     *
     * @param arg    ресурс, технология, третья сторона или юнит; {@link #NO_ARG} — без аргумента
     * @param amount золото; у прочих видов ноль; больше 16 777 215 не бывает
     */
    public static long item(Kind kind, int giver, int arg, int amount) {
        return kind.ordinal() | (long) (giver & 0xFF) << 8 | (long) (arg & ARG_MASK) << 16
                | (long) Math.max(0, Math.min(AMOUNT_MAX, amount)) << 40;
    }

    /** Пункт без аргумента и количества. */
    public static long item(Kind kind, int giver) {
        return item(kind, giver, NO_ARG, 0);
    }

    public static Kind kind(long item) {
        return Kind.VALUES[(int) (item & 0xFF)];
    }

    public static int giver(long item) {
        return (int) (item >>> 8 & 0xFF);
    }

    /** Аргумент пункта или {@link #NO_ARG}. */
    public static int arg(long item) {
        int arg = (int) (item >>> 16 & ARG_MASK);
        return arg == ARG_MASK ? NO_ARG : arg;
    }

    public static int amount(long item) {
        return (int) (item >>> 40 & AMOUNT_MAX);
    }

    // ---- Что можно предложить

    /** Может ли {@code giver} предложить пункт {@code taker}. */
    public static Offer canOffer(World world, int giver, int taker, long item) {
        Offer common = parties(world, giver, taker);
        if (common != Offer.OK) {
            return common;
        }
        if (giver(item) != giver) {
            return Offer.BAD_ITEM;
        }
        Kind kind = kind(item);
        boolean war = world.diplomacy().atWar(giver, taker);
        // В войну — только мир и то, что идёт к нему платой: сделка без мира не подписывается (canSign).
        if (war && kind != Kind.PEACE && kind != Kind.GOLD && kind != Kind.GOLD_PER_TURN && kind != Kind.TECH
                && kind != Kind.WORKER && kind != Kind.RESOURCE && kind != Kind.CITY) {
            return Offer.AT_WAR;
        }
        int arg = arg(item);
        return switch (kind) {
            case PEACE -> !war ? Offer.NOT_AT_WAR : world.diplomacy().relationLocked(giver, taker) ? Offer.LOCKED : Offer.OK;
            case ROP -> canOfferPact(world, giver, taker, Kind.ROP, TechDef.TAG_PASSAGE);
            case MPP -> canOfferPact(world, giver, taker, Kind.MPP, TechDef.TAG_PROTECTION);
            case ALLIANCE -> canOfferAlliance(world, giver, taker, arg);
            case EMBARGO -> canOfferEmbargo(world, giver, taker, arg);
            case RESOURCE -> canOfferResource(world, giver, taker, arg);
            case WORLD_MAP, TERRITORY_MAP -> Offer.UNSUPPORTED;
            case CITY -> canOfferCity(world, giver, arg, war);
            case CONTACT -> canOfferContact(world, giver, taker, arg);
            case GOLD, GOLD_PER_TURN -> amount(item) <= 0 ? Offer.BAD_ITEM
                    : world.players().playerGold(giver) < amount(item) ? Offer.NO_GOLD : Offer.OK;
            case TECH -> canOfferTech(world, giver, taker, arg);
            case WORKER -> canOfferWorker(world, giver, taker, arg);
        };
    }

    /**
     * Общие условия любого пункта: двое разных игроков в партии, дипломатия в правилах, знакомство. С выбывшим не
     * торгуют: иначе ИИ дарил и продавал технологии державе без городов (плейтест {@code rivals4} до 540 ходов).
     */
    private static Offer parties(World world, int giver, int taker) {
        if (giver == taker) {
            return Offer.SELF;
        }
        if (!player(world, giver) || !player(world, taker) || world.victory().playerDefeated(giver)
                || world.victory().playerDefeated(taker)) {
            return Offer.NO_PLAYER;
        }
        if (!world.rules().diplomacy().active()) {
            return Offer.NO_DIPLOMACY;
        }
        return world.diplomacy().hasContact(giver, taker) ? Offer.OK : Offer.NO_CONTACT;
    }

    private static boolean player(World world, int player) {
        return player >= 0 && player < world.playerCount();
    }

    /** Технология с меткой открыта обеим сторонам. */
    private static boolean bothKnow(World world, int giver, int taker, String tag) {
        return DiplomacyRules.knowsTag(world, giver, tag) && DiplomacyRules.knowsTag(world, taker, tag);
    }

    /** Годится ли третья сторона: живой игрок, не участник сделки. */
    private static boolean target(World world, int giver, int taker, int target) {
        return player(world, target) && target != giver && target != taker && world.playerAlive(target);
    }

    private static Offer canOfferContact(World world, int giver, int taker, int target) {
        if (!target(world, giver, taker, target) || !world.diplomacy().hasContact(giver, target)) {
            return Offer.BAD_TARGET;
        }
        if (world.diplomacy().hasContact(taker, target)) {
            return Offer.ALREADY;
        }
        if (!bothKnow(world, giver, taker, TechDef.TAG_CONTACT_TRADE)) {
            return Offer.NO_TECH;
        }
        return DiplomacyRules.embassyBetween(world, giver, taker) ? Offer.OK : Offer.NO_EMBASSY;
    }

    /** Город — свой, не столица и только при мирном договоре: в мирное время городами не торгуют. */
    private static Offer canOfferCity(World world, int giver, int city, boolean war) {
        if (city < 0 || city >= world.cities().count()) {
            return Offer.BAD_ITEM;
        }
        if (world.cities().owner(city) != giver) {
            return Offer.NOT_OWNED;
        }
        return world.cities().isCapital(city) ? Offer.CAPITAL : war ? Offer.OK : Offer.NOT_AT_WAR;
    }

    private static Offer canOfferResource(World world, int giver, int taker, int resource) {
        if (resource < 0 || resource >= world.map().resourceTypes().size()
                || world.map().resourceTypes().get(resource).kind() == ResourceDef.Kind.BONUS) {
            return Offer.BAD_ITEM;
        }
        if (TradeRules.exportable(world, giver, resource) <= 0) {
            return Offer.NOT_OWNED;
        }
        int capital = DiplomacyRules.capital(world, taker);
        if (capital == World.NONE) {
            return Offer.NO_CAPITAL;
        }
        if (TradeRules.has(world, capital, resource)) {
            return Offer.ALREADY;
        }
        if (embargoed(world, giver, taker) || embargoed(world, taker, giver)) {
            return Offer.EMBARGO;
        }
        return TradeRules.linked(world, giver, taker) ? Offer.OK : Offer.NO_ROUTE;
    }

    /** Соглашение двоих без третьей стороны: нужна технология обоим и посольство. */
    private static Offer canOfferPact(World world, int giver, int taker, Kind kind, String tag) {
        if (joint(world, giver, taker, kind, NO_ARG)) {
            return Offer.ALREADY;
        }
        if (!bothKnow(world, giver, taker, tag)) {
            return Offer.NO_TECH;
        }
        return DiplomacyRules.embassyBetween(world, giver, taker) ? Offer.OK : Offer.NO_EMBASSY;
    }

    /**
     * Союз против третьей стороны. Цель — знакомый обоим живой игрок, с которым ни у кого из двоих нет
     * пакта о взаимной защите: союз против своего защитника не заключают. Не годится и тот, с кем у
     * одного из двоих мир зафиксирован сценарием.
     */
    private static Offer canOfferAlliance(World world, int giver, int taker, int target) {
        if (!target(world, giver, taker, target) || !world.diplomacy().hasContact(giver, target)
                || !world.diplomacy().hasContact(taker, target) || joint(world, giver, target, Kind.MPP, NO_ARG)
                || joint(world, taker, target, Kind.MPP, NO_ARG)
                || DiplomacyRules.lockedPeace(world, giver, target)
                || DiplomacyRules.lockedPeace(world, taker, target)) {
            return Offer.BAD_TARGET;
        }
        if (joint(world, giver, taker, Kind.ALLIANCE, target)) {
            return Offer.ALREADY;
        }
        if (!bothKnow(world, giver, taker, TechDef.TAG_ALLIANCE)) {
            return Offer.NO_TECH;
        }
        return DiplomacyRules.embassyBetween(world, giver, taker) ? Offer.OK : Offer.NO_EMBASSY;
    }

    private static Offer canOfferEmbargo(World world, int giver, int taker, int target) {
        if (!target(world, giver, taker, target) || !world.diplomacy().hasContact(giver, target)
                || !world.diplomacy().hasContact(taker, target)) {
            return Offer.BAD_TARGET;
        }
        if (joint(world, giver, taker, Kind.EMBARGO, target)) {
            return Offer.ALREADY;
        }
        if (!bothKnow(world, giver, taker, TechDef.TAG_EMBARGO)) {
            return Offer.NO_TECH;
        }
        return DiplomacyRules.embassyBetween(world, giver, taker) ? Offer.OK : Offer.NO_EMBASSY;
    }

    /** Действует ли у двоих общее соглашение этого вида (против этой третьей стороны). */
    private static boolean joint(World world, int player, int other, Kind kind, int arg) {
        return find(world, player, other, kind, arg) != World.NONE;
    }

    /** Объявил ли игрок (вместе с кем-то) эмбарго цели: тогда ресурсами он с ней не торгует. */
    public static boolean embargoed(World world, int player, int target) {
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && party(world, deal, player)) {
                for (long item : world.diplomacy().dealItems(deal)) {
                    if (kind(item) == Kind.EMBARGO && arg(item) == target) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Сколько источников ресурса игрок получает по действующим сделкам. */
    public static int received(World world, int player, int resource) {
        int count = 0;
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && party(world, deal, player)) {
                for (long item : world.diplomacy().dealItems(deal)) {
                    count += kind(item) == Kind.RESOURCE && arg(item) == resource && giver(item) != player ? 1 : 0;
                }
            }
        }
        return count;
    }

    private static Offer canOfferTech(World world, int giver, int taker, int tech) {
        if (tech < 0 || tech >= world.techs().size()) {
            return Offer.BAD_ITEM;
        }
        if (!world.players().knows(giver, tech)) {
            return Offer.NOT_OWNED;
        }
        if (world.players().knows(taker, tech)) {
            return Offer.ALREADY;
        }
        return ResearchRules.canResearch(world, taker, tech) ? Offer.OK : Offer.CANNOT_LEARN;
    }

    private static Offer canOfferWorker(World world, int giver, int taker, int unit) {
        if (!world.units().exists(unit) || world.units().owner(unit) != giver || world.units().carrier(unit) != World.NONE
                || !worker(world, unit)) {
            return Offer.NOT_OWNED;
        }
        int home = DiplomacyRules.capital(world, giver);
        if (home == World.NONE || world.units().tile(unit) != world.cities().tile(home)) {
            return Offer.NOT_IN_CAPITAL;
        }
        return DiplomacyRules.capital(world, taker) == World.NONE ? Offer.NO_CAPITAL : Offer.OK;
    }

    /** Рабочий ли юнит: умеет хоть одну работу. */
    private static boolean worker(World world, int unit) {
        for (Job job : Job.values()) {
            if (world.units().def(unit).tags().contains(job.tag())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Чем {@code giver} может заполнить свою сторону стола торга с {@code taker}: все пункты, которые
     * сейчас можно предложить, по порядку видов и аргументов. У золота количество — вся казна, у золота
     * за ход — весь доход за ход (меньше можно, больше нельзя).
     */
    public static long[] offerable(World world, int giver, int taker) {
        if (parties(world, giver, taker) != Offer.OK) {
            return new long[0];
        }
        long[] out = new long[16];
        int count = 0;
        for (Kind kind : Kind.VALUES) {
            int args = switch (kind) {
                case ALLIANCE, EMBARGO, CONTACT -> world.playerCount();
                case RESOURCE -> world.map().resourceTypes().size();
                case TECH -> world.techs().size();
                case WORKER -> world.units().slots();
                case CITY -> world.cities().count();
                default -> 1;
            };
            int amount = switch (kind) {
                case GOLD -> world.players().playerGold(giver);
                case GOLD_PER_TURN -> Math.min(world.players().playerGold(giver), ResearchRules.income(world, giver));
                default -> 0;
            };
            boolean single = args == 1 && kind != Kind.RESOURCE && kind != Kind.TECH && kind != Kind.WORKER
                    && kind != Kind.CITY;
            for (int arg = 0; arg < args; arg++) {
                long item = item(kind, giver, single ? NO_ARG : arg, amount);
                if (canOffer(world, giver, taker, item) == Offer.OK) {
                    if (count == out.length) {
                        out = Arrays.copyOf(out, count * 2);
                    }
                    out[count++] = item;
                }
            }
        }
        return Arrays.copyOf(out, count);
    }

    // ---- Подписание

    /** Могут ли двое подписать сделку из этих пунктов. */
    public static Offer canSign(World world, int first, int second, long[] items) {
        if (items.length == 0) {
            return Offer.EMPTY;
        }
        boolean peace = false;
        long firstGold = 0;
        long secondGold = 0;
        for (int i = 0; i < items.length; i++) {
            long item = items[i];
            int giver = giver(item);
            if (giver != first && giver != second) {
                return Offer.BAD_ITEM;
            }
            Offer verdict = canOffer(world, giver, giver == first ? second : first, item);
            if (verdict != Offer.OK) {
                return verdict;
            }
            for (int j = 0; j < i; j++) {
                if (same(items[j], item)) {
                    return Offer.DUPLICATE;
                }
            }
            Kind kind = kind(item);
            peace |= kind == Kind.PEACE;
            if (kind == Kind.GOLD || kind == Kind.GOLD_PER_TURN) {
                if (giver == first) {
                    firstGold += amount(item);
                } else {
                    secondGold += amount(item);
                }
            }
        }
        if (firstGold > world.players().playerGold(first) || secondGold > world.players().playerGold(second)) {
            return Offer.NO_GOLD;
        }
        return world.diplomacy().atWar(first, second) && !peace ? Offer.AT_WAR : Offer.OK;
    }

    /** Один ли это пункт: тот же вид и аргумент, а у неравноправных — ещё и тот же дающий. */
    private static boolean same(long a, long b) {
        Kind kind = kind(a);
        return kind == kind(b) && arg(a) == arg(b) && (kind.mutual() || giver(a) == giver(b));
    }

    /**
     * Двое подписывают сделку: разовые пункты исполняются сразу, длящиеся становятся действующей сделкой.
     * Мир снимает войну и кончает союзы сторон друг против друга; союз объявляет цели войну от каждой
     * стороны, что была с ней в мире; эмбарго отменяет сделки сторон с целью о ресурсах.
     *
     * @return {@link Offer#OK}, если подписана; иначе причина отказа, и ничего не меняется
     */
    public static Offer sign(World world, int first, int second, long[] items) {
        Offer verdict = canSign(world, first, second, items);
        if (verdict != Offer.OK) {
            return verdict;
        }
        long[] lasting = new long[items.length];
        int count = 0;
        for (long item : items) {
            int giver = giver(item);
            int taker = giver == first ? second : first;
            switch (kind(item)) {
                case GOLD -> pay(world, giver, taker, amount(item));
                case TECH -> {
                    world.players().learn(taker, arg(item));
                    if (world.players().playerResearch(taker) == arg(item)) {
                        ResearchRules.researchNext(world, taker);
                    }
                }
                case CONTACT -> world.diplomacy().setContact(taker, arg(item));
                case WORKER -> giveUnit(world, arg(item), taker);
                case CITY -> CityTransfer.cede(world, arg(item), taker);
                case PEACE -> {
                    world.diplomacy().setWar(first, second, false);
                    peaceMade(world, first, second);
                    world.diplomacy().addPeaceRecord(first, second);
                }
                case ALLIANCE -> {
                    // Кто из союзников ещё в мире с целью, объявляет ей войну.
                    DiplomacyRules.declareWar(world, first, arg(item));
                    DiplomacyRules.declareWar(world, second, arg(item));
                    world.diplomacy().addAllianceRecord(first, second);
                }
                case EMBARGO -> {
                    // Идущие сделки с ресурсами между сторонами и целью отменяют стороны, подписавшие эмбарго.
                    endResourceDeals(world, first, arg(item));
                    endResourceDeals(world, second, arg(item));
                }
                default -> {
                }
            }
            if (kind(item).lasting()) {
                lasting[count++] = item;
            }
        }
        if (count > 0) {
            world.diplomacy().addDeal(first, second, Arrays.copyOf(lasting, count));
        }
        for (long item : items) {
            if (kind(item) == Kind.PEACE) {
                // Предложивший мир — первый: его обида на принявшего тает тем больше, чем меньше тот взял.
                AttitudeRules.peaceSigned(world, first, second, tribute(world, first, second, items));
            }
        }
        if (exchange(items, first, second)) {
            world.diplomacy().addTradeRecord(first, second);
        }
        AttitudeRules.dealSigned(world, first, second, items);
        world.events().dealSigned(first, second, items.clone());
        return Offer.OK;
    }

    /**
     * Сколько {@code giver} отдаёт по сделке, в золоте — мерка правил, а не оценка ИИ: золото как есть, золото за ход
     * — за весь срок ({@code DiplomacyParams.perTurnWorth}), технология — по её цене в колбах, ресурс — по ценам
     * {@code DiplomacyParams} (роскошь — за каждый город получателя), город — по {@link CityTransfer#worth}, рабочий —
     * {@code workerWorth}; соглашения — ничего.
     */
    public static long tribute(World world, int giver, int taker, long[] items) {
        DiplomacyParams params = world.rules().diplomacy();
        long sum = 0;
        for (long item : items) {
            if (giver(item) != giver) {
                continue;
            }
            sum += switch (kind(item)) {
                case GOLD -> amount(item);
                case GOLD_PER_TURN -> (long) amount(item) * params.perTurnWorth();
                case TECH -> ResearchRules.cost(world, arg(item));
                case RESOURCE -> world.map().resourceTypes().get(arg(item)).kind() == ResourceDef.Kind.LUXURY
                        ? (long) world.cityCountOf(taker) * params.luxuryPerCity() : params.resourceWorth();
                case CITY -> CityTransfer.worth(world, arg(item));
                case WORKER -> params.workerWorth();
                default -> 0;
            };
        }
        return sum;
    }

    /**
     * Двое помирились: союзы каждого против другого кончаются. Не отслуживший срок союз сорван тем, кто
     * помирился с его целью.
     */
    static void peaceMade(World world, int player, int other) {
        WarRules.ended(world, player, other);
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (!world.diplomacy().dealExists(deal)) {
                continue;
            }
            for (long item : world.diplomacy().dealItems(deal)) {
                if (kind(item) != Kind.ALLIANCE) {
                    continue;
                }
                int maker = party(world, deal, player) && arg(item) == other ? player
                        : party(world, deal, other) && arg(item) == player ? other : World.NONE;
                if (maker != World.NONE) {
                    end(world, deal, maker);
                    break;
                }
            }
        }
    }

    /**
     * Обмен ли сделка: дали обе стороны (соглашение обеих — за обе), и в ней нет мира и союза — их память своя
     * ({@link WarRules#peacesEver}, {@link WarRules#alliancesEver}).
     */
    static boolean exchange(long[] items, int first, int second) {
        boolean firstGives = false;
        boolean secondGives = false;
        for (long item : items) {
            Kind kind = kind(item);
            if (kind == Kind.PEACE || kind == Kind.ALLIANCE) {
                return false;
            }
            firstGives |= kind.mutual() || giver(item) == first;
            secondGives |= kind.mutual() || giver(item) == second;
        }
        return firstGives && secondGives;
    }

    /** Игрок отменяет свои сделки с ресурсами с другим; раньше срока — срыв. */
    private static void endResourceDeals(World world, int player, int other) {
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && party(world, deal, player) && party(world, deal, other)) {
                for (long item : world.diplomacy().dealItems(deal)) {
                    if (kind(item) == Kind.RESOURCE) {
                        end(world, deal, player);
                        break;
                    }
                }
            }
        }
    }

    private static void pay(World world, int giver, int taker, int gold) {
        world.players().setPlayerGold(giver, world.players().playerGold(giver) - gold);
        world.players().setPlayerGold(taker, world.players().playerGold(taker) + gold);
    }

    /** Юнит переходит к новому хозяину и оказывается в его столице, без очков движения и без приказа. */
    private static void giveUnit(World world, int unit, int owner) {
        world.setUnitOwner(unit, owner);
        world.setUnitTile(unit, world.cities().tile(DiplomacyRules.capital(world, owner)));
        world.units().setMoves(unit, 0);
        world.units().setJob(unit, 0);
        world.units().setOrder(unit, UnitOrder.NONE.ordinal(), World.NONE, 0);
    }

    // ---- Действующие сделки

    /** Сколько ходов сделка ещё обязательна; ноль — её можно отменить мирно. */
    public static int turnsLeft(World world, int deal) {
        return Math.max(0, world.diplomacy().dealSigned(deal) + world.rules().diplomacy().dealTurns() - world.turn());
    }

    /** Другая сторона сделки. */
    public static int partner(World world, int deal, int player) {
        return world.diplomacy().dealFirst(deal) == player ? world.diplomacy().dealSecond(deal) : world.diplomacy().dealFirst(deal);
    }

    /** Сторона ли игрок сделки. */
    public static boolean party(World world, int deal, int player) {
        return world.diplomacy().dealFirst(deal) == player || world.diplomacy().dealSecond(deal) == player;
    }

    /**
     * Действующая сделка двоих с пунктом этого вида и аргумента или {@link World#NONE}.
     *
     * @param arg аргумент пункта; {@link #NO_ARG} — у пунктов без аргумента
     */
    public static int find(World world, int player, int other, Kind kind, int arg) {
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && party(world, deal, player) && party(world, deal, other)) {
                for (long item : world.diplomacy().dealItems(deal)) {
                    if (kind(item) == kind && arg(item) == arg) {
                        return deal;
                    }
                }
            }
        }
        return World.NONE;
    }

    /** Сколько сделок, не отслуживших срок, связывают двоих: столько сорвёт война между ними. */
    public static int boundDeals(World world, int player, int other) {
        int count = 0;
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && party(world, deal, player) && party(world, deal, other)
                    && turnsLeft(world, deal) > 0) {
                count++;
            }
        }
        return count;
    }

    /** Связаны ли двое сделкой, не отслужившей срок: отмена или война её сорвут. */
    public static boolean bound(World world, int player, int other) {
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && party(world, deal, player) && party(world, deal, other)
                    && turnsLeft(world, deal) > 0) {
                return true;
            }
        }
        return false;
    }

    public static Cancel canCancel(World world, int deal, int by) {
        if (!world.diplomacy().dealExists(deal)) {
            return Cancel.NO_DEAL;
        }
        return party(world, deal, by) ? Cancel.OK : Cancel.NOT_PARTY;
    }

    /**
     * Сторона отменяет сделку. Раньше срока это срыв: он запоминается за отменившим. Мир, бывший в
     * сделке, при этом остаётся — войну объявляют отдельно.
     *
     * @return {@link Cancel#OK}, если отменена; иначе причина отказа, и ничего не меняется
     */
    public static Cancel cancel(World world, int deal, int by) {
        Cancel verdict = canCancel(world, deal, by);
        if (verdict == Cancel.OK) {
            end(world, deal, by);
        }
        return verdict;
    }

    /** Убирает сделку; если её отменил кто-то раньше срока, это срыв. {@code by} — {@link World#NONE}: никто не виноват. */
    private static void end(World world, int deal, int by) {
        boolean broken = by != World.NONE && turnsLeft(world, deal) > 0;
        if (broken) {
            AttitudeRules.offend(world, partner(world, deal, by), by, AttitudeParams.Grievance.BROKEN_DEAL);
        }
        world.events().dealEnded(world.diplomacy().dealFirst(deal), world.diplomacy().dealSecond(deal), by, broken);
        world.diplomacy().removeDeal(deal);
    }

    /**
     * Рвёт все сделки двоих — так кончается мир. Виноват {@code by} (срыв, если сделка ещё не отслужила
     * срок); {@link World#NONE} — никто.
     */
    public static void endAll(World world, int player, int other, int by) {
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && party(world, deal, player) && party(world, deal, other)) {
                end(world, deal, by);
            }
        }
    }

    /**
     * Конец хода для сделок: по порядку номеров каждая сделка платит золото за ход. Если плательщику
     * нечем платить, путь между столицами оборвался, отдавший ресурс потерял источник или срок вышел у
     * сделки, где каждый ход даёт одна сторона ({@link #expired}), сделка обрывается без платежа и без
     * чьей-либо вины.
     */
    public static void endTurn(World world) {
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (!world.diplomacy().dealExists(deal)) {
                continue;
            }
            if (!holds(world, deal) || expired(world, deal)) {
                world.events().dealEnded(world.diplomacy().dealFirst(deal), world.diplomacy().dealSecond(deal), World.NONE, false);
                world.diplomacy().removeDeal(deal);
                continue;
            }
            int first = world.diplomacy().dealFirst(deal);
            for (long item : world.diplomacy().dealItems(deal)) {
                if (kind(item) == Kind.GOLD_PER_TURN) {
                    int giver = giver(item);
                    pay(world, giver, giver == first ? world.diplomacy().dealSecond(deal) : first, amount(item));
                }
            }
        }
    }

    /**
     * Отслужила ли срок сделка, где каждый ход что-то даёт только одна сторона: другая заплатила разово, и договорились
     * они на срок поставок. Соглашения, кроме мира, дают обе стороны; мир сам по себе ходов не считает и останется
     * и без сделки, а плата за него кончится.
     */
    private static boolean expired(World world, int deal) {
        if (turnsLeft(world, deal) > 0) {
            return false;
        }
        int first = world.diplomacy().dealFirst(deal);
        boolean firstGives = false;
        boolean secondGives = false;
        for (long item : world.diplomacy().dealItems(deal)) {
            Kind kind = kind(item);
            if (kind == Kind.PEACE) {
                continue;
            }
            firstGives |= kind.mutual() || giver(item) == first;
            secondGives |= kind.mutual() || giver(item) != first;
        }
        return firstGives != secondGives;
    }

    /**
     * Держится ли сделка: стороны живы, каждому плательщику хватает на все его платежи за ход, у отдавших
     * ресурс хватает своих источников, и, если в ней есть ресурсы, столицы связаны торговым путём.
     */
    private static boolean holds(World world, int deal) {
        int first = world.diplomacy().dealFirst(deal);
        int second = world.diplomacy().dealSecond(deal);
        if (!world.playerAlive(first) || !world.playerAlive(second)) {
            return false;
        }
        long firstPays = 0;
        long secondPays = 0;
        for (long item : world.diplomacy().dealItems(deal)) {
            if (kind(item) == Kind.GOLD_PER_TURN) {
                if (giver(item) == first) {
                    firstPays += amount(item);
                } else {
                    secondPays += amount(item);
                }
            }
        }
        if (firstPays > world.players().playerGold(first) || secondPays > world.players().playerGold(second)) {
            return false;
        }
        boolean resources = false;
        for (long item : world.diplomacy().dealItems(deal)) {
            if (kind(item) == Kind.RESOURCE) {
                resources = true;
                // Отдавший должен по-прежнему иметь свои источники на все отданные.
                if (TradeRules.exportable(world, giver(item), arg(item)) < 0) {
                    return false;
                }
            }
        }
        return !resources || TradeRules.linked(world, first, second);
    }
}
