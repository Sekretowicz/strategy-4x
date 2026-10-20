package dev.game4x.core.ai;

import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.rules.TradeRules;
import dev.game4x.core.world.World;

import java.util.Arrays;

/**
 * Заглушка ИИ на столе торга: чистые функции без состояния и случайности. Каждый пункт стоит сколько-то
 * золота ({@link #worth}); ИИ сравнивает то, что получает, с тем, что отдаёт ({@link #judge}), и может
 * сказать, чего не хватает ({@link #counter}) или что он даст сверху ({@link #bid}). Числа — в
 * {@link DiplomacyParams}. Отношений, репутации, дани и угроз нет.
 *
 * <p>Кому выгодно соглашение: право прохода и пакт — обоим; мир — слабейшему (по {@link MilitaryPower}),
 * сильнейший за него хочет плату; союз и эмбарго против того, с кем ИИ уже воюет, — выгода, против
 * прочих — цена.
 */
public final class DealAi {

    /** Ответ ИИ на предложение, от лучшего к худшему. */
    public enum Verdict {
        /** Принимаю. */
        ACCEPT,
        /** Почти: получаю не меньше {@link DiplomacyParams#closePercent()} процентов от того, что отдаю. */
        CLOSE,
        /** Отказ. */
        DOUBTFUL,
        /** Оскорбление: получаю меньше {@link DiplomacyParams#doubtfulPercent()} процентов. */
        INSULTED,
        /** Никогда: город, последний источник ресурса или сделка, которую нельзя подписать. */
        NEVER
    }

    private DealAi() {
    }

    /** Цена пункта в золоте для ИИ {@code ai}, торгующего с {@code other}; знак не важен — см. {@link #receives}. */
    public static long worth(World world, int ai, int other, long item) {
        DiplomacyParams params = world.rules().diplomacy();
        int giver = DealRules.giver(item);
        int taker = giver == ai ? other : ai;
        return switch (DealRules.kind(item)) {
            case PEACE -> params.peaceWorth();
            case ROP -> params.passageWorth();
            case MPP -> params.protectionWorth();
            case ALLIANCE -> params.allianceWorth();
            case EMBARGO -> params.embargoWorth();
            case CONTACT -> params.contactWorth();
            case WORKER -> params.workerWorth();
            case GOLD -> DealRules.amount(item);
            case GOLD_PER_TURN -> (long) DealRules.amount(item) * params.perTurnWorth();
            case TECH -> techWorth(world, ai, DealRules.arg(item));
            case RESOURCE -> world.map().resourceTypes().get(DealRules.arg(item)).kind() == ResourceDef.Kind.LUXURY
                    ? (long) world.cityCountOf(taker) * params.luxuryPerCity() : params.resourceWorth();
            case WORLD_MAP, TERRITORY_MAP, CITY -> 0;
        };
    }

    /**
     * Цена технологии: её цена в колбах, умноженная на долю тех, кто её не знает, среди ИИ и знакомых ему
     * живых игроков: чем реже технология, тем дороже.
     */
    private static long techWorth(World world, int ai, int tech) {
        int known = 0;
        int lacking = 0;
        for (int player = 0; player < world.playerCount(); player++) {
            if (player == ai || DiplomacyRules.hasContact(world, ai, player) && world.playerAlive(player)) {
                known++;
                lacking += world.knows(player, tech) ? 0 : 1;
            }
        }
        return (long) ResearchRules.cost(world, tech) * lacking / Math.max(1, known);
    }

    /** Получает ли ИИ этот пункт (иначе — отдаёт). */
    static boolean receives(World world, int ai, int other, long item, MilitaryPower power) {
        return switch (DealRules.kind(item)) {
            case ROP, MPP -> true;
            case PEACE -> power.strength(ai) <= power.strength(other);
            case ALLIANCE, EMBARGO -> DiplomacyRules.atWar(world, ai, DealRules.arg(item));
            default -> DealRules.giver(item) != ai;
        };
    }

    /** Ответ ИИ {@code ai} на сделку с {@code other}. */
    public static Verdict judge(World world, int ai, int other, long[] items) {
        if (DealRules.canSign(world, ai, other, items) != Offer.OK) {
            return Verdict.NEVER;
        }
        MilitaryPower power = power(world, items);
        long get = 0;
        long give = 0;
        for (long item : items) {
            if (never(world, ai, item)) {
                return Verdict.NEVER;
            }
            if (receives(world, ai, other, item, power)) {
                get += worth(world, ai, other, item);
            } else {
                give += worth(world, ai, other, item);
            }
        }
        if (get >= give) {
            return Verdict.ACCEPT;
        }
        DiplomacyParams params = world.rules().diplomacy();
        long percent = get * 100 / give;
        return percent >= params.closePercent() ? Verdict.CLOSE
                : percent >= params.doubtfulPercent() ? Verdict.DOUBTFUL : Verdict.INSULTED;
    }

    /** Чего ИИ не отдаст ни за что: свой город и свой последний источник ресурса. */
    private static boolean never(World world, int ai, long item) {
        if (DealRules.giver(item) != ai) {
            return false;
        }
        Kind kind = DealRules.kind(item);
        return kind == Kind.CITY || kind == Kind.RESOURCE && TradeRules.exportable(world, ai, DealRules.arg(item)) <= 1;
    }

    /** Оценка армий нужна только миру: без мира в сделке её не считаем. */
    private static MilitaryPower power(World world, long[] items) {
        for (long item : items) {
            if (DealRules.kind(item) == Kind.PEACE) {
                return new MilitaryPower(world, 100, 100);
            }
        }
        return null;
    }

    /**
     * «Что хочешь за это»: сделка, дополненная золотом от {@code other} так, чтобы ИИ согласился, — сначала
     * разовым золотом, потом, когда казны не хватает, частью за ход. Пусто — дополнить нечем (или ИИ не
     * согласится ни на что, как с городом).
     */
    public static long[] counter(World world, int ai, int other, long[] items) {
        Verdict verdict = judge(world, ai, other, items);
        if (verdict == Verdict.ACCEPT) {
            return items.clone();
        }
        if (verdict == Verdict.NEVER) {
            return new long[0];
        }
        MilitaryPower power = power(world, items);
        long deficit = 0;
        int lump = 0;
        int perTurn = 0;
        long[] rest = new long[items.length];
        int count = 0;
        for (long item : items) {
            long value = worth(world, ai, other, item);
            deficit += receives(world, ai, other, item, power) ? -value : value;
            Kind kind = DealRules.kind(item);
            if (DealRules.giver(item) == other && kind == Kind.GOLD) {
                lump += DealRules.amount(item);
            } else if (DealRules.giver(item) == other && kind == Kind.GOLD_PER_TURN) {
                perTurn += DealRules.amount(item);
            } else {
                rest[count++] = item;
            }
        }
        long gold = world.playerGold(other) - lump - perTurn;
        int factor = world.rules().diplomacy().perTurnWorth();
        if (deficit <= gold) {
            lump += (int) deficit;
        } else if (factor > 1) {
            // Казны не хватает: часть золота — за ход; разовое и первый платёж вместе — не больше казны.
            long extra = (deficit - gold + factor - 2) / (factor - 1);
            if (extra > gold) {
                return new long[0];
            }
            lump += (int) (gold - extra);
            perTurn += (int) extra;
        } else {
            return new long[0];
        }
        long[] out = Arrays.copyOf(rest, count + 2);
        if (lump > 0) {
            out[count++] = DealRules.item(Kind.GOLD, other, DealRules.NO_ARG, lump);
        }
        if (perTurn > 0) {
            out[count++] = DealRules.item(Kind.GOLD_PER_TURN, other, DealRules.NO_ARG, perTurn);
        }
        out = Arrays.copyOf(out, count);
        return judge(world, ai, other, out) == Verdict.ACCEPT ? out : new long[0];
    }

    /**
     * «Что дашь за это»: сделка, дополненная золотом ИИ на весь его выигрыш по ней (сколько казна
     * позволяет). Пусто — выигрыша нет, и добавить ИИ нечего.
     */
    public static long[] bid(World world, int ai, int other, long[] items) {
        if (judge(world, ai, other, items) != Verdict.ACCEPT) {
            return new long[0];
        }
        MilitaryPower power = power(world, items);
        long surplus = 0;
        long promised = 0;
        for (long item : items) {
            long value = worth(world, ai, other, item);
            surplus += receives(world, ai, other, item, power) ? value : -value;
            Kind kind = DealRules.kind(item);
            promised += DealRules.giver(item) == ai && (kind == Kind.GOLD || kind == Kind.GOLD_PER_TURN)
                    ? DealRules.amount(item) : 0;
        }
        long gold = Math.min(surplus, world.playerGold(ai) - promised);
        if (gold <= 0) {
            return new long[0];
        }
        long[] out = new long[items.length + 1];
        int count = 0;
        for (long item : items) {
            if (DealRules.giver(item) == ai && DealRules.kind(item) == Kind.GOLD) {
                gold += DealRules.amount(item);
            } else {
                out[count++] = item;
            }
        }
        out[count++] = DealRules.item(Kind.GOLD, ai, DealRules.NO_ARG, (int) Math.min(Integer.MAX_VALUE, gold));
        return Arrays.copyOf(out, count);
    }

    // ---- ИИ с ИИ

    /**
     * Переговоры ИИ {@code ai} с другими компьютерными игроками: мир, когда обе стороны на него согласны
     * (сильнейший — за плату золотом) и обмен излишком роскоши — вид за вид, с доплатой, если надо.
     * Обмена технологиями ({@link #tradeTechs}) здесь пока нет.
     * С людьми ({@link World#playerHuman}) ИИ сам не договаривается.
     */
    public static void negotiate(World world, int ai) {
        if (!world.rules().diplomacy().active() || world.playerHuman(ai)) {
            return;
        }
        for (int other = 0; other < world.playerCount(); other++) {
            if (other == ai || world.playerHuman(other) || !DiplomacyRules.hasContact(world, ai, other)) {
                continue;
            }
            if (world.atWar(ai, other)) {
                agree(world, ai, other, new long[] {DealRules.item(Kind.PEACE, ai)});
            }
            if (!world.atWar(ai, other)) {
                // Обмен технологиями между ИИ (tradeTechs) пока выключен: технологии всех ИИ выравниваются, и
                // варвары, берущие тип по большинству, получают сильные типы на 40–70 ходов раньше.
                swapLuxuries(world, ai, other);
            }
        }
    }

    /** Обмен излишком роскоши: каждая сторона отдаёт вид, которого у другой нет, сама не оставаясь без него. */
    private static void swapLuxuries(World world, int ai, int other) {
        int types = world.map().resourceTypes().size();
        for (int mine = 0; mine < types; mine++) {
            long give = DealRules.item(Kind.RESOURCE, ai, mine, 0);
            if (!luxury(world, mine) || TradeRules.exportable(world, ai, mine) < 2
                    || DealRules.canOffer(world, ai, other, give) != Offer.OK) {
                continue;
            }
            for (int theirs = 0; theirs < types; theirs++) {
                long take = DealRules.item(Kind.RESOURCE, other, theirs, 0);
                if (luxury(world, theirs) && TradeRules.exportable(world, other, theirs) >= 2
                        && DealRules.canOffer(world, other, ai, take) == Offer.OK
                        && agree(world, ai, other, new long[] {give, take})) {
                    break;
                }
            }
        }
    }

    /**
     * Обмен технологиями: ИИ берёт у другого каждую технологию, которую тот может ему дать, — сначала в
     * обмен на свою, которой нет у другого, а если такой обмен не сладился — за золото. Разницу в цене
     * доплачивает золотом тот, кому мало. Из {@link #negotiate} пока не зовётся (см. там); обе стороны должны быть ИИ.
     */
    public static void tradeTechs(World world, int ai, int other) {
        int[] wanted = techsOffered(world, other, ai);
        int[] mine = techsOffered(world, ai, other);
        for (int tech : wanted) {
            long take = DealRules.item(Kind.TECH, other, tech, 0);
            if (DealRules.canOffer(world, other, ai, take) != Offer.OK) {
                continue;
            }
            boolean done = false;
            for (int i = 0; i < mine.length && !done; i++) {
                long give = DealRules.item(Kind.TECH, ai, mine[i], 0);
                done = DealRules.canOffer(world, ai, other, give) == Offer.OK
                        && agree(world, ai, other, new long[] {take, give});
            }
            if (!done) {
                agree(world, ai, other, new long[] {take});
            }
        }
    }

    /** Технологии, которые {@code giver} сейчас может дать {@code taker}, по порядку номеров. */
    private static int[] techsOffered(World world, int giver, int taker) {
        int[] out = new int[world.techs().size()];
        int count = 0;
        for (int tech = 0; tech < out.length; tech++) {
            if (DealRules.canOffer(world, giver, taker, DealRules.item(Kind.TECH, giver, tech, 0)) == Offer.OK) {
                out[count++] = tech;
            }
        }
        return Arrays.copyOf(out, count);
    }

    private static boolean luxury(World world, int resource) {
        return world.map().resourceTypes().get(resource).kind() == ResourceDef.Kind.LUXURY;
    }

    /**
     * Подписывает сделку, если обе стороны её принимают; не принимающую дополняет золотом другой стороны.
     *
     * @return подписана ли
     */
    private static boolean agree(World world, int ai, int other, long[] items) {
        long[] deal = items;
        if (judge(world, ai, other, deal) != Verdict.ACCEPT) {
            deal = counter(world, ai, other, deal);
        }
        if (deal.length > 0 && judge(world, other, ai, deal) != Verdict.ACCEPT) {
            deal = counter(world, other, ai, deal);
        }
        if (deal.length == 0 || judge(world, ai, other, deal) != Verdict.ACCEPT
                || judge(world, other, ai, deal) != Verdict.ACCEPT) {
            return false;
        }
        return DealRules.sign(world, ai, other, deal) == Offer.OK;
    }
}
