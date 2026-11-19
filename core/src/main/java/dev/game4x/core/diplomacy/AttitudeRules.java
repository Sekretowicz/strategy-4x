package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.AttitudeParams.Favor;
import dev.game4x.core.data.AttitudeParams.Gift;
import dev.game4x.core.data.AttitudeParams.Goodwill;
import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.data.AttitudeParams.Grudge;
import dev.game4x.core.world.World;

/**
 * Отношение одного игрока к другому — направленное: у каждого своё к каждому, одни правила для человека и ИИ.
 * Шкала прямая: выше нуля хорошее отношение, ниже плохое. Отношение — расположение минус обиды. Расположение
 * ({@link Goodwill}): недавний обмен ({@link Favor#TRADE}, не копится), подарок ({@link Favor#GIFT}: золото весит
 * меньше, технология больше) и ресурс, который получатель берёт у другого по действующей сделке; всё вместе — не выше
 * предела. Обиды ({@link Grievance}): война — у жертвы к агрессору, сорванная до срока сделка, пойманный шпион или дипломат,
 * разрушенный город. Обида сходит к нулю линейно за свой срок ({@code DiplomacyParams.attitude}); за разрушенный
 * город — вечная (срок ноль); обида за войну держится полной, пока война идёт, а мир снимает её часть сразу
 * ({@link #peaceSigned}). Повтор складывается с остатком до предела вида.
 *
 * <p>Обиды хранятся в сотых долях очка, чтобы спад был ровным; наружу — целые очки ({@link #attitude}) и ярлык
 * ({@link #level}), точное значение — {@link #score}.
 */
public final class AttitudeRules {

    /** Сколько долей в очке отношения. */
    public static final int SCALE = 100;

    /** Ярлык отношения, от худшего к лучшему; границы — {@code AttitudeParams.Levels}. */
    public enum Level {
        FURIOUS,
        ANNOYED,
        CAUTIOUS,
        POLITE,
        GRACIOUS
    }

    private AttitudeRules() {
    }

    /**
     * {@code offender} обидел {@code holder}: обида вида {@code kind} растёт на его размер, но не выше предела.
     * Самого себя, варваров и чужих номеров не касается.
     */
    public static void offend(World world, int holder, int offender, Grievance kind) {
        if (holder == offender || holder < 0 || offender < 0 || holder >= world.playerCount()
                || offender >= world.playerCount()) {
            return;
        }
        Grudge grudge = world.rules().diplomacy().attitude().grudge(kind);
        if (grudge.points() == 0) {
            return;
        }
        int now = world.grievance(kind.ordinal(), holder, offender);
        world.setGrievance(kind.ordinal(), holder, offender, Math.min(grudge.max() * SCALE, now + grudge.points() * SCALE));
    }

    /**
     * Вторжение без спроса: боевой юнит стоит в границах того, с кем мир и нет права прохода
     * ({@link DiplomacyRules#rightOfPassage}), — хозяин границ обижается ({@link Grievance#TRESPASS}). Один раз
     * за пару за ход, сколько бы юнитов ни стояло; на войне, при мире, зафиксированном сценарием, и у варваров
     * не бывает. Рабочие, поселенцы и прочие безоружные не в счёт. Зовётся в конце хода, после {@link #endTurn}:
     * обида за ход, проведённый в чужих землях, остаётся полной.
     */
    public static void trespass(World world) {
        int players = world.playerCount();
        if (world.rules().diplomacy().attitude().trespass().points() == 0) {
            return;
        }
        boolean[] done = new boolean[players * players];
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitDef(unit).attack() <= 0) {
                continue;
            }
            int owner = world.unitOwner(unit);
            int host = world.tileOwner(world.unitTile(unit));
            if (owner >= players || host < 0 || host >= players || host == owner || done[host * players + owner]) {
                continue;
            }
            if (!world.atWar(host, owner) && !DiplomacyRules.lockedPeace(world, host, owner)
                    && !DiplomacyRules.rightOfPassage(world, owner, host)) {
                done[host * players + owner] = true;
                offend(world, host, owner, Grievance.TRESPASS);
            }
        }
    }

    /** Обида {@code holder} на {@code offender} вида {@code kind} в сотых очка. */
    public static int grievance(World world, int holder, int offender, Grievance kind) {
        if (holder == offender || holder < 0 || offender < 0 || holder >= world.playerCount()
                || offender >= world.playerCount()) {
            return 0;
        }
        return world.grievance(kind.ordinal(), holder, offender);
    }

    /**
     * Точное отношение {@code holder} к {@code subject} в сотых очка; к себе — ноль. У союзников сценария
     * ({@link DiplomacyRules#scenarioAllies}) оно всегда наивысшее: верх шкалы, ярлык — лучший. Просто
     * зафиксированный мир (партия без войн) отношение не трогает.
     */
    public static int score(World world, int holder, int subject) {
        if (DiplomacyRules.scenarioAllies(world, holder, subject)) {
            AttitudeParams params = world.rules().diplomacy().attitude();
            return Math.max(params.goodwill().max(), params.levels().gracious()) * SCALE;
        }
        int score = goodwill(world, holder, subject);
        for (Grievance kind : GRIEVANCES) {
            score -= grievance(world, holder, subject, kind);
        }
        return score;
    }

    /** Расположение {@code holder} к {@code subject} вида {@code kind} в сотых очка. */
    public static int favor(World world, int holder, int subject, Favor kind) {
        if (holder == subject || holder < 0 || subject < 0 || holder >= world.playerCount()
                || subject >= world.playerCount()) {
            return 0;
        }
        return world.favor(kind.ordinal(), holder, subject);
    }

    /** Всё расположение {@code holder} к {@code subject} в сотых очка, не выше предела {@link Goodwill#max}. */
    public static int goodwill(World world, int holder, int subject) {
        Goodwill goodwill = world.rules().diplomacy().attitude().goodwill();
        if (goodwill.max() == 0) {
            return 0;
        }
        int sum = favor(world, holder, subject, Favor.TRADE) + favor(world, holder, subject, Favor.GIFT);
        if (goodwill.resourceDeal() > 0 && receivesResource(world, holder, subject)) {
            sum += goodwill.resourceDeal() * SCALE;
        }
        return Math.min(goodwill.max() * SCALE, sum);
    }

    /** Берёт ли {@code holder} у {@code giver} хотя бы один ресурс по действующей сделке. */
    private static boolean receivesResource(World world, int holder, int giver) {
        for (int deal = 0; deal < world.dealSlots(); deal++) {
            if (!world.dealExists(deal) || !DealRules.party(world, deal, holder) || !DealRules.party(world, deal, giver)) {
                continue;
            }
            for (long item : world.dealItems(deal)) {
                if (DealRules.kind(item) == DealRules.Kind.RESOURCE && DealRules.giver(item) == giver) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Сделка подписана: если дали обе стороны (или в ней обоюдное соглашение), каждая получает расположение за обмен —
     * полное, без накопления; если дала одна — другой это подарок: очко за каждые {@link Gift#gold} золотых его
     * взвешенной цены, до предела. Мир сюда не идёт: его считает {@link #peaceSigned}.
     */
    static void dealSigned(World world, int first, int second, long[] items) {
        Goodwill goodwill = world.rules().diplomacy().attitude().goodwill();
        boolean firstGives = false;
        boolean secondGives = false;
        for (long item : items) {
            DealRules.Kind kind = DealRules.kind(item);
            if (kind == DealRules.Kind.PEACE) {
                return;
            }
            firstGives |= kind.mutual() || DealRules.giver(item) == first;
            secondGives |= kind.mutual() || DealRules.giver(item) == second;
        }
        if (firstGives && secondGives) {
            traded(world, first, second, goodwill.trade());
            traded(world, second, first, goodwill.trade());
        } else if (firstGives || secondGives) {
            int giver = firstGives ? first : second;
            gifted(world, giver == first ? second : first, giver, items, goodwill.gift());
        }
    }

    /** {@code holder} больше не расположен к {@code subject}: хранимое расположение обнуляется. */
    static void forfeit(World world, int holder, int subject) {
        if (holder < 0 || subject < 0 || holder >= world.playerCount() || subject >= world.playerCount()) {
            return;
        }
        for (Favor kind : Favor.values()) {
            world.setFavor(kind.ordinal(), holder, subject, 0);
        }
    }

    private static void traded(World world, int holder, int subject, Grudge trade) {
        if (trade.points() == 0 || holder >= world.playerCount() || subject >= world.playerCount()) {
            return;
        }
        int now = world.favor(Favor.TRADE.ordinal(), holder, subject);
        world.setFavor(Favor.TRADE.ordinal(), holder, subject,
                Math.min(trade.max() * SCALE, now + trade.points() * SCALE));
    }

    private static void gifted(World world, int holder, int giver, long[] items, Gift gift) {
        if (gift.max() == 0 || holder >= world.playerCount() || giver >= world.playerCount()) {
            return;
        }
        long worth = 0;
        for (long item : items) {
            long nominal = DealRules.tribute(world, giver, holder, new long[]{item});
            worth += switch (DealRules.kind(item)) {
                case GOLD, GOLD_PER_TURN -> nominal * gift.goldPercent() / 100;
                case TECH -> nominal * gift.techPercent() / 100;
                default -> nominal;
            };
        }
        long now = world.favor(Favor.GIFT.ordinal(), holder, giver);
        world.setFavor(Favor.GIFT.ordinal(), holder, giver,
                (int) Math.min((long) gift.max() * SCALE, now + worth * SCALE / gift.gold()));
    }

    /** Отношение {@code holder} к {@code subject} в целых очках (доли отбрасываются к нулю). */
    public static int attitude(World world, int holder, int subject) {
        return score(world, holder, subject) / SCALE;
    }

    /** Ярлык отношения {@code holder} к {@code subject}. */
    public static Level level(World world, int holder, int subject) {
        AttitudeParams.Levels levels = world.rules().diplomacy().attitude().levels();
        int attitude = attitude(world, holder, subject);
        if (attitude >= levels.gracious()) {
            return Level.GRACIOUS;
        }
        if (attitude >= levels.polite()) {
            return Level.POLITE;
        }
        if (attitude <= levels.furious()) {
            return Level.FURIOUS;
        }
        return attitude <= levels.annoyed() ? Level.ANNOYED : Level.CAUTIOUS;
    }

    /**
     * Конец хода: каждая обида убывает на долю, при которой один случай сходит за срок вида; вечная (срок ноль —
     * за разрушенный город) не убывает. Обида жертвы на агрессора не убывает, пока они воюют. Порядок обхода на итог не влияет: пары независимы.
     */
    public static void endTurn(World world) {
        AttitudeParams params = world.rules().diplomacy().attitude();
        int players = world.playerCount();
        // Расположение тает так же: обмен — за свой срок, подарок — весь предел за срок подарка.
        Goodwill goodwill = params.goodwill();
        int tradeStep = goodwill.trade().fades()
                ? Math.max(1, (goodwill.trade().points() * SCALE + goodwill.trade().turns() - 1) / goodwill.trade().turns())
                : 0;
        int giftStep = Math.max(1, (goodwill.gift().max() * SCALE + goodwill.gift().turns() - 1) / goodwill.gift().turns());
        for (int holder = 0; holder < players; holder++) {
            for (int subject = 0; subject < players; subject++) {
                int trade = world.favor(Favor.TRADE.ordinal(), holder, subject);
                if (trade > 0) {
                    world.setFavor(Favor.TRADE.ordinal(), holder, subject, trade - tradeStep);
                }
                int gift = world.favor(Favor.GIFT.ordinal(), holder, subject);
                if (gift > 0) {
                    world.setFavor(Favor.GIFT.ordinal(), holder, subject, gift - giftStep);
                }
            }
        }
        for (Grievance kind : GRIEVANCES) {
            Grudge grudge = params.grudge(kind);
            if (!grudge.fades()) {
                continue;
            }
            int step = Math.max(1, (grudge.points() * SCALE + grudge.turns() - 1) / grudge.turns());
            for (int holder = 0; holder < players; holder++) {
                for (int offender = 0; offender < players; offender++) {
                    int now = world.grievance(kind.ordinal(), holder, offender);
                    if (now > 0 && !(kind == Grievance.WAR && world.atWar(holder, offender))) {
                        world.setGrievance(kind.ordinal(), holder, offender, now - step);
                    }
                }
            }
        }
    }

    /**
     * Мир подписан: обида предложившего на принявшего за войну тает разом — тем больше, чем меньше принявший за мир
     * взял: доля {@link AttitudeParams#peaceReliefPercent} × {@code мерка / (мерка + дань)}, мерка — цена мира
     * ({@code DiplomacyParams.peaceWorth}) за каждый город предложившего. Мир даром — полная доля, дань в мерку —
     * половина. Прочие обиды мир не трогает.
     *
     * @param tribute сколько предложивший отдал за мир, в золоте ({@link DealRules#tribute})
     */
    public static void peaceSigned(World world, int proposer, int acceptor, long tribute) {
        int relief = world.rules().diplomacy().attitude().peaceReliefPercent();
        int now = grievance(world, proposer, acceptor, Grievance.WAR);
        if (relief == 0 || now == 0) {
            return;
        }
        long scale = (long) world.rules().diplomacy().peaceWorth() * Math.max(1, world.cityCountOf(proposer));
        long cut = now * relief / 100 * scale / Math.max(1, scale + Math.max(0, tribute));
        world.setGrievance(Grievance.WAR.ordinal(), proposer, acceptor, (int) (now - cut));
    }

    private static final Grievance[] GRIEVANCES = Grievance.values();
}
