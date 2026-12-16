package dev.game4x.core.ai;

import dev.game4x.core.data.BargainParams;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.CityTransfer;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.world.World;

import java.util.Arrays;
import java.util.random.RandomGenerator;

/**
 * ИИ на столе торга: чистые функции без состояния. Каждый пункт стоит сколько-то золота
 * ({@link #worth}); ИИ сравнивает то, что получает, с тем, что отдаёт ({@link #judge}), и может сказать, чего не
 * хватает ({@link #counter}) или что он даст сверху ({@link #bid}). Числа — в {@link DiplomacyParams} и
 * {@link BargainParams}. Случайность — только кубик торга, переданным генератором. Репутации, дани и угроз нет.
 *
 * <p>Отдаваемое ИИ ценит дороже при плохом отношении к собеседнику и дешевле при хорошем
 * ({@link BargainParams#attitudePercent}). Свою технологию он охотнее меняет на технологию: золото за неё, когда
 * технологии взамен нет, стоит {@link BargainParams#goldPercent} процентов номинала. Технологию, которую из
 * знакомых ему держав знает он один ({@link #monopoly}), ИИ отдаёт только в обмен на технологию.
 *
 * <p>Ресурс ценится пользой получателю ({@link #resourceWorth}), технология — редкостью ({@link #techWorth}); отдающий
 * теряет эту цену в той доле, в какой получатель ему соперник ({@link #rivalryPercent}): с общим врагом усилить
 * партнёра выгодно, и цены покупателя и продавца сходятся.
 *
 * <p>Кому выгодно соглашение: право прохода и пакт — обоим; мир — слабейшему (по {@link MilitaryPower}),
 * сильнейший за него хочет плату; союз и эмбарго против того, с кем ИИ уже воюет, — выгода, против
 * прочих — цена; цена союза — по силам армий ({@link #allianceWorth}), и в союз, объявляющий войну, ИИ не вступает,
 * пока ему есть куда расселяться ({@link WarDecision#freeLand}).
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
        /** Никогда: город, последний источник ресурса, монополия без технологии взамен или неподписуемая сделка. */
        NEVER
    }

    private DealAi() {
    }

    /** Цена пункта в золоте для ИИ {@code ai}, торгующего с {@code other}; знак не важен — см. {@link #receives}. */
    public static long worth(World world, int ai, int other, long item) {
        Kind kind = DealRules.kind(item);
        return worth(world, ai, other, item, kind == Kind.ALLIANCE || kind == Kind.PEACE ? forces(world) : null);
    }

    /** @param power оценка армий; нужна только союзу ({@link #allianceWorth}) и миру ({@link WarScore#peaceGain}) */
    private static long worth(World world, int ai, int other, long item, MilitaryPower power) {
        DiplomacyParams params = world.rules().diplomacy();
        int giver = DealRules.giver(item);
        int taker = giver == ai ? other : ai;
        return switch (DealRules.kind(item)) {
            case PEACE -> Math.abs(WarScore.peaceGain(world, ai, other, power));
            case ROP -> params.passageWorth();
            case MPP -> params.protectionWorth();
            case ALLIANCE -> allianceWorth(world, ai, other, DealRules.arg(item), power);
            case EMBARGO -> params.embargoWorth();
            case CONTACT -> params.contactWorth();
            case WORKER -> params.workerWorth();
            case GOLD -> DealRules.amount(item);
            case GOLD_PER_TURN -> (long) DealRules.amount(item) * params.perTurnWorth();
            case TECH -> techWorth(world, ai, DealRules.arg(item));
            case RESOURCE -> resourceWorth(world, taker, DealRules.arg(item));
            case CITY -> cityWorth(world, ai, item);
            case WORLD_MAP, TERRITORY_MAP -> 0;
        };
    }

    /** Во сколько процентов ИИ ценит свой исконный город: втрое против чужого. */
    private static final int ORIGINAL_CITY_PERCENT = 300;
    /** Больше стольких исконных городов ИИ за одну сделку не отдаёт. */
    private static final int MAX_ORIGINAL_CITIES = 2;

    /**
     * Цена города ({@link CityTransfer#worth}: постройки и жители); свой исконный ({@link World#cityFounder}) ИИ ценит в
     * {@link #ORIGINAL_CITY_PERCENT} процентов — и отдавая, и получая обратно; чужой — в номинал.
     */
    private static long cityWorth(World world, int ai, long item) {
        int city = DealRules.arg(item);
        long worth = CityTransfer.worth(world, city);
        return world.cities().founder(city) == ai ? worth * ORIGINAL_CITY_PERCENT / 100 : worth;
    }

    /**
     * Цена союза против {@code target}, без знака: выгода это или плата — {@link #allianceGain}.
     */
    static long allianceWorth(World world, int ai, int other, int target, MilitaryPower power) {
        return Math.abs(allianceGain(world, ai, other, target, power));
    }

    /**
     * Выгода союза против {@code target} со знаком: плюс — ИИ союза хочет, минус — за него нужна плата. Мерка —
     * {@link DiplomacyParams#allianceWorth()} за каждый свой город, по силам армий ({@link MilitaryPower#strength};
     * отношения сил — не дальше {@link #MAX_RATIO} раз в обе стороны):
     * <ul>
     *   <li>тому, кто уже воюет с целью, — выгода: тем больше, чем сильнее враг против него самого и чем больше
     *       прибавит к войне союзник — {@code мерка × враг / свой × 2 × союзник / (союзник + враг)};</li>
     *   <li>тому, кто союзом вступает в войну, — {@code мерка × log₂ W}, где W — его желание
     *       ({@link WarDecision#willingness}: те же множители, что решают о нападении, — силы вместе с теми, кто уже
     *       воюет с целью, обида, ущерб и реванш, свободная земля, сорванные сделки, чужая ссора, баланс сил). Вдвое
     *       охотнее безразличия — плюс мерка, вдвое неохотнее — минус мерка: столько он и попросит. W ноль (уже
     *       воюет) — союз отвергается раньше ({@link #blocked}).</li>
     * </ul>
     * Равные силы и размер, ни обид, ни войн между вступающим и целью — минус мерка: чужая ссора
     * ({@link StandardWarFactor#STRANGER}) стоит платы. Сильного союзника слабый зовёт охотно. За город — потому что
     * война стоит державе тем больше, чем она больше, и плата должна быть заметна рядом с её казной.
     */
    static long allianceGain(World world, int ai, int other, int target, MilitaryPower power) {
        long base = (long) world.rules().diplomacy().allianceWorth() * Math.max(1, world.cityCountOf(ai));
        long enemy = Math.max(1, power.strength(target));
        long mine = Math.max(1, power.strength(ai));
        if (DiplomacyRules.atWar(world, ai, target)) {
            long ally = Math.max(1, power.strength(other));
            return Math.max(0, base * ratio(enemy, mine) / 100 * 2 * ally / (ally + enemy));
        }
        double willing = WarDecision.willingness(world, ai, target, power);
        if (willing <= 0) {
            // Не вступит ни за что: цена — сколько угодно; сделку раньше отвергнет blocked.
            return -base * REFUSED_BASES;
        }
        return Math.round(base * StrictMath.log(willing) / StrictMath.log(2));
    }

    /** Отношение сил в процентах, не дальше {@link #MAX_RATIO} раз в обе стороны. */
    private static long ratio(long part, long whole) {
        return Math.max(100 / MAX_RATIO, Math.min(100L * MAX_RATIO, part * 100 / whole));
    }

    /** Во сколько раз, не больше, отношение сил меняет цену союза. */
    private static final int MAX_RATIO = 4;
    /** Цена союза, на который ИИ не пойдёт ни за что, в мерках: заведомо больше любой казны рядом с меркой. */
    private static final int REFUSED_BASES = 1000;

    /** Оценка армий для торга: без доли «за морем» и надбавки войны. */
    private static MilitaryPower forces(World world) {
        return new MilitaryPower(world, 100, 100);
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
                lacking += world.players().knows(player, tech) ? 0 : 1;
            }
        }
        return (long) ResearchRules.cost(world, tech) * lacking / Math.max(1, known);
    }

    /**
     * Знает ли технологию из знакомых ИИ живых держав, кроме {@code other}, только сам ИИ. Тогда он отдаёт её
     * {@code other} лишь в обмен на технологию. От союзника сценария и от того, с кем враг общий, монополию не берегут.
     */
    public static boolean monopoly(World world, int ai, int other, int tech) {
        if (!world.players().knows(ai, tech) || commonEnemyCities(world, ai, other) > 0
                || DiplomacyRules.scenarioAllies(world, ai, other)) {
            return false;
        }
        for (int player = 0; player < world.playerCount(); player++) {
            if (player != ai && player != other && world.playerAlive(player)
                    && DiplomacyRules.hasContact(world, ai, player) && world.players().knows(player, tech)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Цена ресурса — польза получателю. Роскошь — за каждый его город. Стратегический — чего он стоит войскам за срок
     * сделки: щиты державы за ход × {@link DiplomacyParams#dealTurns} × на какую долю ресурс усиливает лучшего юнита
     * ({@link #lift}), и {@link DiplomacyParams#resourceWorth} за каждую работу, которую он откроет (железная дорога).
     * Ресурс, который получателю нечем применить, не стоит ничего.
     */
    static long resourceWorth(World world, int taker, int resource) {
        DiplomacyParams params = world.rules().diplomacy();
        if (luxury(world, resource)) {
            return (long) world.cityCountOf(taker) * params.luxuryPerCity();
        }
        long works = 0;
        for (Job job : Job.values()) {
            JobDef def = world.rules().job(job);
            for (int needed : world.jobResources(job)) {
                works += needed == resource && knows(world, taker, def.requiresTech()) ? 1 : 0;
            }
        }
        long lift = lift(world, taker, resource);
        long shields = 0;
        for (int city = 0; lift > 0 && city < world.cities().count(); city++) {
            shields += world.cities().owner(city) == taker ? CityYield.cityShields(world, city) : 0;
        }
        return works * params.resourceWorth() + shields * params.dealTurns() * lift / 100;
    }

    /** Знает ли игрок технологию с этим id; {@code null} — технология не нужна. */
    private static boolean knows(World world, int player, String tech) {
        for (int i = 0; tech != null && i < world.techs().size(); i++) {
            if (world.techs().get(i).id().equals(tech)) {
                return world.players().knows(player, i);
            }
        }
        return tech == null;
    }

    /**
     * На сколько процентов ресурс усилит лучшего юнита игрока в той роли, где прибавка больше всего: сравниваются
     * известные ему типы с этим ресурсом и без него ({@link UnlockPlanner#bestStrengthWithout}); ноль — войскам он пока
     * ни к чему.
     */
    private static long lift(World world, int player, int resource) {
        int[] without = UnlockPlanner.bestStrengthWithout(world, player, resource);
        int[] with = UnlockPlanner.bestStrengthWithout(world, player, World.NONE);
        long best = 0;
        for (int role = 0; role < with.length; role++) {
            best = Math.max(best, with[role] == 0 ? 0 : 100L * (with[role] - without[role]) / with[role]);
        }
        return best;
    }

    /**
     * Во сколько процентов пользы {@code other} ИИ ставит свою потерю, отдавая ему технологию или ресурс: чем сильнее
     * их общие враги против самого ИИ, тем выгоднее усилить союзника — {@code свои города / (свои + города общих
     * врагов)}; общих врагов нет — 100. Союзнику сценария — тоже 100: его скидка уже предельная ({@link #givePercent}).
     */
    static long rivalryPercent(World world, int ai, int other) {
        long enemies = DiplomacyRules.scenarioAllies(world, ai, other) ? 0 : commonEnemyCities(world, ai, other);
        long mine = world.cityCountOf(ai);
        return enemies == 0 ? 100 : Math.max(1, 100 * mine / (mine + enemies));
    }

    /** Сколько городов у тех, с кем воюют оба. */
    private static long commonEnemyCities(World world, int ai, int other) {
        long cities = 0;
        for (int enemy = 0; enemy < world.playerCount(); enemy++) {
            if (enemy != ai && enemy != other && world.playerAlive(enemy) && world.diplomacy().atWar(ai, enemy)
                    && world.diplomacy().atWar(other, enemy)) {
                cities += world.cityCountOf(enemy);
            }
        }
        return cities;
    }

    /** Получает ли ИИ этот пункт (иначе — отдаёт). */
    static boolean receives(World world, int ai, int other, long item, MilitaryPower power) {
        return switch (DealRules.kind(item)) {
            case ROP, MPP -> true;
            case PEACE -> WarScore.peaceGain(world, ai, other, power) > 0;
            case ALLIANCE -> allianceGain(world, ai, other, DealRules.arg(item), power) > 0;
            case EMBARGO -> DiplomacyRules.atWar(world, ai, DealRules.arg(item));
            default -> DealRules.giver(item) != ai;
        };
    }

    /**
     * Во сколько процентов цены ИИ {@code ai} ставит то, что отдаёт {@code other}: дороже при плохом отношении,
     * дешевле при хорошем, не ниже {@link #MIN_GIVE_PERCENT}; союзнику сценария — сразу по нижней границе.
     */
    static long givePercent(World world, int ai, int other) {
        if (DiplomacyRules.scenarioAllies(world, ai, other)) {
            return MIN_GIVE_PERCENT;
        }
        long per = world.rules().diplomacy().bargain().attitudePercent();
        return Math.max(MIN_GIVE_PERCENT, 100 - per * AttitudeRules.score(world, ai, other) / AttitudeRules.SCALE);
    }

    /** Нижняя граница процентных модификаторов: 10% базы. */
    private static final long MIN_GIVE_PERCENT = 10;

    /**
     * Во сколько процентов номинала ИИ ценит получаемое золото: дешевле ({@link BargainParams#goldPercent}), если
     * он отдаёт технологию и не получает ни одной; от союзника сценария — по номиналу.
     */
    static long goldPercent(World world, int ai, int other, long[] items) {
        return gives(ai, items, Kind.TECH) && !gives(other, items, Kind.TECH)
                && !DiplomacyRules.scenarioAllies(world, ai, other)
                ? world.rules().diplomacy().bargain().goldPercent() : 100;
    }

    /** Отдаёт ли {@code player} в сделке пункт этого вида. */
    private static boolean gives(int player, long[] items, Kind kind) {
        for (long item : items) {
            if (DealRules.giver(item) == player && DealRules.kind(item) == kind) {
                return true;
            }
        }
        return false;
    }

    /**
     * Выгода ИИ от пункта со знаком, в сотых золота: получаемое — плюс (золото — по {@code goldPercent}),
     * отдаваемое — минус (по {@code givePercent}).
     */
    private static long gain(World world, int ai, int other, long item, MilitaryPower power, long goldPercent,
                             long givePercent) {
        long value = worth(world, ai, other, item, power);
        Kind kind = DealRules.kind(item);
        if (!receives(world, ai, other, item, power)) {
            return kind == Kind.TECH || kind == Kind.RESOURCE
                    ? -value * givePercent * rivalryPercent(world, ai, other) / 100 : -value * givePercent;
        }
        return value * (kind == Kind.GOLD || kind == Kind.GOLD_PER_TURN ? goldPercent : 100);
    }

    /** Ответ ИИ {@code ai} на сделку с {@code other}. */
    public static Verdict judge(World world, int ai, int other, long[] items) {
        if (blocked(world, ai, other, items) || soldMonopoly(world, ai, other, items)) {
            return Verdict.NEVER;
        }
        MilitaryPower power = power(world, items);
        long goldPercent = goldPercent(world, ai, other, items);
        long givePercent = givePercent(world, ai, other);
        long get = 0;
        long give = 0;
        for (long item : items) {
            long gain = gain(world, ai, other, item, power, goldPercent, givePercent);
            get += Math.max(0, gain);
            give -= Math.min(0, gain);
        }
        if (get >= give) {
            return Verdict.ACCEPT;
        }
        DiplomacyParams params = world.rules().diplomacy();
        long percent = get * 100 / give;
        return percent >= params.closePercent() ? Verdict.CLOSE
                : percent >= params.doubtfulPercent() ? Verdict.DOUBTFUL : Verdict.INSULTED;
    }

    /**
     * Сделку не подписать, или в ней то, чего ИИ не отдаст ни за что, или союз против того, с кем ИИ подписал мир
     * в этот же ход, или союз, который втянул бы в войну ИИ, уже воюющего (свободная земля и сделки с целью — не
     * запрет, а цена, {@link #allianceGain}), или сепаратный мир с тем, против кого у ИИ союз в его сроке.
     */
    private static boolean blocked(World world, int ai, int other, long[] items) {
        if (DealRules.canSign(world, ai, other, items) != Offer.OK) {
            return true;
        }
        if (has(items, Kind.PEACE) && alliedAgainst(world, ai, other)) {
            // Сепаратный мир сорвал бы союз в его сроке: союзник за него, может, и заплатил.
            return true;
        }
                if (gives(ai, items, Kind.CITY) && (!has(items, Kind.PEACE) || originals(world, ai, items) > MAX_ORIGINAL_CITIES)) {
            // Город ИИ отдаёт только за мир, и своих исконных — не больше двух.
            return true;
        }
        for (long item : items) {
            if (DealRules.kind(item) == Kind.ALLIANCE && !DiplomacyRules.atWar(world, ai, DealRules.arg(item))
                    && peaceThisTurn(world, ai, DealRules.arg(item))) {
                // Мир, подписанный в этот же ход, союзом не рвут: иначе в один ход подписывали мир с целью и союз против
                // неё, и союз тут же рвал мир, не дав ему и хода (standard3 v4: seed 100, ходы 280 и 311; seed 85, 250;
                // seed 86, 381). Мир постарше сорвать можно, но дорого (allianceGain) — решение от 2026-11-03.
                return true;
            }
            if (never(world, ai, item) || DealRules.kind(item) == Kind.ALLIANCE
                    && !DiplomacyRules.atWar(world, ai, DealRules.arg(item))
                    && WarDecision.willingness(world, ai, DealRules.arg(item), forces(world)) <= 0) {
                // Союз объявляет цели войну: закрыты ворота набора союза (WarDecision) — уже воюет с другим. Свободная
                // земля и сделки с целью не запрещают, а поднимают цену (allianceGain): недавний мир ИИ обычно не
                // срывает, но не запрещено и это.
                return true;
            }
        }
        return false;
    }

    /** Чего ИИ не отдаст ни за что: свой последний источник ресурса. Города — см. {@link #blocked}. */
    private static boolean never(World world, int ai, long item) {
        return DealRules.giver(item) == ai && DealRules.kind(item) == Kind.RESOURCE
                && TradeRules.exportable(world, ai, DealRules.arg(item)) <= 1;
    }

    /** Подписал ли ИИ мир с {@code other} в этот ход. */
    private static boolean peaceThisTurn(World world, int ai, int other) {
        int deal = DealRules.find(world, ai, other, Kind.PEACE, DealRules.NO_ARG);
        return deal != World.NONE && world.diplomacy().dealSigned(deal) == world.turn();
    }

    /** Связан ли ИИ союзом против {@code enemy}, не отслужившим срок. */
    private static boolean alliedAgainst(World world, int ai, int enemy) {
        for (int ally = 0; ally < world.playerCount(); ally++) {
            int deal = ally == ai || ally == enemy ? World.NONE : DealRules.find(world, ai, ally, Kind.ALLIANCE, enemy);
            if (deal != World.NONE && DealRules.turnsLeft(world, deal) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Есть ли в сделке пункт этого вида. */
    private static boolean has(long[] items, Kind kind) {
        for (long item : items) {
            if (DealRules.kind(item) == kind) {
                return true;
            }
        }
        return false;
    }

    /** Сколько своих исконных городов ИИ отдаёт по сделке. */
    private static int originals(World world, int ai, long[] items) {
        int count = 0;
        for (long item : items) {
            count += DealRules.giver(item) == ai && DealRules.kind(item) == Kind.CITY
                    && world.cities().founder(DealRules.arg(item)) == ai ? 1 : 0;
        }
        return count;
    }

    /** ИИ отдаёт свою монополию ({@link #monopoly}), не получая взамен ни одной технологии. */
    private static boolean soldMonopoly(World world, int ai, int other, long[] items) {
        if (gives(other, items, Kind.TECH)) {
            return false;
        }
        for (long item : items) {
            if (DealRules.giver(item) == ai && DealRules.kind(item) == Kind.TECH
                    && monopoly(world, ai, other, DealRules.arg(item))) {
                return true;
            }
        }
        return false;
    }

    /** Оценка армий нужна только миру и союзу: без них в сделке её не считаем. */
    private static MilitaryPower power(World world, long[] items) {
        for (long item : items) {
            if (DealRules.kind(item) == Kind.PEACE || DealRules.kind(item) == Kind.ALLIANCE) {
                return forces(world);
            }
        }
        return null;
    }

    /** Сколько ИИ теряет на сделке, в сотых золота; не больше нуля — не теряет. */
    private static long deficit(World world, int ai, int other, long[] items) {
        MilitaryPower power = power(world, items);
        long goldPercent = goldPercent(world, ai, other, items);
        long givePercent = givePercent(world, ai, other);
        long sum = 0;
        for (long item : items) {
            sum -= gain(world, ai, other, item, power, goldPercent, givePercent);
        }
        return sum;
    }

    /**
     * «Что хочешь за это»: сделка, дополненная так, чтобы ИИ согласился. Если ИИ отдаёт технологию и не получает
     * ни одной, он сначала просит технологию {@code other}: самую дешёвую из тех, что покрывают его потерю, а
     * если таких нет — самую дорогую, потом ресурс, которого у него нет ({@link #withResource}). За вступление в
     * союз-войну — тоже технологию, потом ресурс. Остаток — золотом ({@link #withGold}). Пусто — дополнить нечем (или ИИ не согласится ни на что, как с городом).
     */
    public static long[] counter(World world, int ai, int other, long[] items) {
        if (judge(world, ai, other, items) == Verdict.ACCEPT) {
            return items.clone();
        }
        if (blocked(world, ai, other, items)) {
            return new long[0];
        }
        long[] deal = items;
        if (gives(ai, items, Kind.TECH) && !gives(other, items, Kind.TECH)) {
            deal = withTech(world, ai, other, items, true);
            if (judge(world, ai, other, deal) == Verdict.ACCEPT) {
                return deal;
            }
        }
        boolean peace = has(items, Kind.PEACE);
        if (peace || has(items, Kind.ALLIANCE)) {
            // За вступление в войну — технологией (не монополией платящего: её он отдаёт только за технологию),
            // потом ресурсом, которого у ИИ нет; остаток — золотом.
            deal = withTech(world, ai, other, deal, false);
            if (judge(world, ai, other, deal) == Verdict.ACCEPT) {
                return deal;
            }
            deal = withResource(world, ai, other, deal);
            if (judge(world, ai, other, deal) == Verdict.ACCEPT) {
                return deal;
            }
        }
        if (soldMonopoly(world, ai, other, deal)) {
            return new long[0];
        }
        if (!peace && gives(ai, items, Kind.TECH) && !has(items, Kind.ALLIANCE)) {
            // Технология идёт и за ресурс, которого у ИИ нет; остаток — золотом.
            deal = withResource(world, ai, other, deal);
            if (judge(world, ai, other, deal) == Verdict.ACCEPT) {
                return deal;
            }
        }
        long[] paid = withGold(world, ai, other, deal);
        // За мир, на который не хватает казны, — городами: сначала взятыми у ИИ, потом исконными (не больше двух).
        for (int city = 0; peace && paid.length == 0 && city <= MAX_ORIGINAL_CITIES + 1; city++) {
            long[] more = withCity(world, ai, other, deal);
            if (more == deal) {
                break;
            }
            deal = more;
            paid = judge(world, ai, other, deal) == Verdict.ACCEPT ? deal : withGold(world, ai, other, deal);
        }
        return paid;
    }

    /**
     * Сделка с добавленным городом {@code other}: из взятых им не у себя (исконные — чужие) — самый дешёвый из
     * покрывающих потерю ИИ, иначе самый дорогой; таких нет — так же из его исконных. Нечего добавить — та же сделка.
     */
    private static long[] withCity(World world, int ai, int other, long[] items) {
        long[] deal = Arrays.copyOf(items, items.length + 1);
        for (int pass = 0; pass < 2; pass++) {
            long cheapest = 0;
            long cheapestWorth = Long.MAX_VALUE;
            long dearest = 0;
            long dearestWorth = -1;
            for (int city = 0; city < world.cities().count(); city++) {
                long item = DealRules.item(Kind.CITY, other, city, 0);
                if ((world.cities().founder(city) == other) != (pass == 1) || contains(items, item)
                        || DealRules.canOffer(world, other, ai, item) != Offer.OK) {
                    continue;
                }
                deal[items.length] = item;
                long worth = worth(world, ai, other, item);
                if (deficit(world, ai, other, deal) <= 0 && worth < cheapestWorth) {
                    cheapest = item;
                    cheapestWorth = worth;
                }
                if (worth > dearestWorth) {
                    dearest = item;
                    dearestWorth = worth;
                }
            }
            if (dearestWorth >= 0) {
                deal[items.length] = cheapestWorth < Long.MAX_VALUE ? cheapest : dearest;
                return deal;
            }
        }
        return items;
    }

    private static boolean contains(long[] items, long item) {
        for (long each : items) {
            if (each == item) {
                return true;
            }
        }
        return false;
    }

    /**
     * Сделка с добавленным ресурсом {@code other}, полезным ИИ, которого нет в его столице, а у {@code other} есть
     * лишний (сам он без него не останется): самым дешёвым из покрывающих потерю ИИ, иначе самым дорогим. Нечего добавить — та же
     * сделка.
     */
    private static long[] withResource(World world, int ai, int other, long[] items) {
        int capital = DiplomacyRules.capital(world, ai);
        if (capital == World.NONE) {
            return items;
        }
        long[] deal = Arrays.copyOf(items, items.length + 1);
        long cheapest = 0;
        long cheapestWorth = Long.MAX_VALUE;
        long dearest = 0;
        long dearestWorth = -1;
        for (int resource = 0; resource < world.map().resourceTypes().size(); resource++) {
            long item = DealRules.item(Kind.RESOURCE, other, resource, 0);
            if (TradeRules.has(world, capital, resource) || TradeRules.exportable(world, other, resource) < 2
                    || DealRules.canOffer(world, other, ai, item) != Offer.OK) {
                continue;
            }
            long worth = worth(world, ai, other, item);
            if (worth == 0) {
                continue;
            }
            deal[items.length] = item;
            if (deficit(world, ai, other, deal) <= 0 && worth < cheapestWorth) {
                cheapest = item;
                cheapestWorth = worth;
            }
            if (worth > dearestWorth) {
                dearest = item;
                dearestWorth = worth;
            }
        }
        if (dearestWorth < 0) {
            return items;
        }
        deal[items.length] = cheapestWorth < Long.MAX_VALUE ? cheapest : dearest;
        return deal;
    }

    /**
     * Сделка с добавленной технологией {@code other} (см. {@link #counter}); нечего добавить — та же сделка.
     *
     * @param monopolies можно ли просить технологию, которую из знакомых {@code other} держав знает он один
     *                   ({@link #monopoly}): он отдаёт её только в обмен на технологию
     */
    private static long[] withTech(World world, int ai, int other, long[] items, boolean monopolies) {
        long[] deal = Arrays.copyOf(items, items.length + 1);
        long cheapest = 0;
        long cheapestWorth = Long.MAX_VALUE;
        long dearest = 0;
        long dearestWorth = -1;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            long item = DealRules.item(Kind.TECH, other, tech, 0);
            if (DealRules.canOffer(world, other, ai, item) != Offer.OK
                    || !monopolies && monopoly(world, other, ai, tech)) {
                continue;
            }
            deal[items.length] = item;
            long worth = worth(world, ai, other, item);
            if (deficit(world, ai, other, deal) <= 0 && worth < cheapestWorth) {
                cheapest = item;
                cheapestWorth = worth;
            }
            if (worth > dearestWorth) {
                dearest = item;
                dearestWorth = worth;
            }
        }
        if (dearestWorth < 0) {
            return items;
        }
        deal[items.length] = cheapestWorth < Long.MAX_VALUE ? cheapest : dearest;
        return deal;
    }

    /**
     * Сделка, дополненная золотом {@code other} на потерю ИИ (см. {@link #counter}): за ресурс — золотом за ход, сколько
     * позволяет свободный доход {@code other} ({@link #spareIncome}), остальное — сначала разовым, потом, когда казны
     * не хватает, частью за ход. Пусто — не хватает казны.
     */
    private static long[] withGold(World world, int ai, int other, long[] items) {
        long goldPercent = goldPercent(world, ai, other, items);
        // Потеря в сотых — в номинал золота, которое ИИ ценит в goldPercent процентов.
        long deficit = (deficit(world, ai, other, items) + goldPercent - 1) / goldPercent;
        int lump = 0;
        int perTurn = 0;
        long[] rest = new long[items.length];
        int count = 0;
        for (long item : items) {
            Kind kind = DealRules.kind(item);
            if (DealRules.giver(item) == other && kind == Kind.GOLD) {
                lump += DealRules.amount(item);
            } else if (DealRules.giver(item) == other && kind == Kind.GOLD_PER_TURN) {
                perTurn += DealRules.amount(item);
            } else {
                rest[count++] = item;
            }
        }
        int factor = world.rules().diplomacy().perTurnWorth();
        if (factor > 1 && gives(ai, items, Kind.RESOURCE)) {
            long rent = Math.min(deficit / factor, Math.min(spareIncome(world, other) - perTurn,
                    world.players().playerGold(other) - lump - perTurn));
            if (rent > 0) {
                perTurn += (int) rent;
                deficit -= rent * factor;
            }
        }
        long gold = world.players().playerGold(other) - lump - perTurn;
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

    /** Доход игрока за ход без того, что он уже платит по сделкам; не меньше нуля. */
    private static long spareIncome(World world, int player) {
        long income = ResearchRules.income(world, player);
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && DealRules.party(world, deal, player)) {
                for (long item : world.diplomacy().dealItems(deal)) {
                    income -= DealRules.kind(item) == Kind.GOLD_PER_TURN && DealRules.giver(item) == player
                            ? DealRules.amount(item) : 0;
                }
            }
        }
        return Math.max(0, income);
    }

    /**
     * «Что дашь за это»: сделка, дополненная золотом ИИ на весь его выигрыш по ней (сколько казна
     * позволяет). Пусто — выигрыша нет, и добавить ИИ нечего.
     */
    public static long[] bid(World world, int ai, int other, long[] items) {
        if (judge(world, ai, other, items) != Verdict.ACCEPT) {
            return new long[0];
        }
        long promised = 0;
        for (long item : items) {
            Kind kind = DealRules.kind(item);
            promised += DealRules.giver(item) == ai && (kind == Kind.GOLD || kind == Kind.GOLD_PER_TURN)
                    ? DealRules.amount(item) : 0;
        }
        // Выигрыш в сотых — в золото, которое ИИ отдаёт по givePercent.
        long gold = Math.min(-deficit(world, ai, other, items) / givePercent(world, ai, other),
                world.players().playerGold(ai) - promised);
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

    /** Переговоры без кубика: торгует со всеми (так ходит ИИ без генератора боёв). */
    public static void negotiate(World world, int ai) {
        negotiate(world, ai, null);
    }

    /**
     * Переговоры ИИ {@code ai}: пересмотр отслуживших сделок ({@link #reviewDeals}), посольство у каждого знакомого, с
     * кем его ещё нет ({@link #openEmbassy}), мир, когда обе стороны на него согласны (сильнейший — за плату золотом;
     * кто из пары предлагает — случай, {@link #proposes}),
     * и союзы против тех, с кем ИИ воюет ({@link #seekAllies}). С теми, с кем мир, ИИ ищет сделку ({@link #trade}), если
     * выпал кубик ({@link #rolled}). С людьми ({@link World#playerHuman}) ИИ сам не подписывает: он приходит к ним с
     * предложением ({@link #proposal}).
     *
     * @param random кубик торга; {@code null} — торговать со всеми
     */
    public static void negotiate(World world, int ai, RandomGenerator random) {
        if (!world.rules().diplomacy().active() || world.players().playerHuman(ai)) {
            return;
        }
        reviewDeals(world, ai);
        for (int other = 0; other < world.playerCount(); other++) {
            if (other == ai || !DiplomacyRules.hasContact(world, ai, other)) {
                continue;
            }
            openEmbassy(world, ai, other);
            if (world.players().playerHuman(other)) {
                continue;
            }
            if (world.diplomacy().atWar(ai, other) && proposes(ai, other, random)) {
                agree(world, ai, other, new long[] {DealRules.item(Kind.PEACE, ai)});
            }
            if (!world.diplomacy().atWar(ai, other) && rolled(world, ai, other, random)) {
                trade(world, ai, other);
            }
        }
        seekAllies(world, ai);
    }

    /**
     * Предлагает ли ИИ {@code ai} мир {@code other} в этот ход. ИИ ходят по номеру, так что младший в паре первым
     * решает, а старший — уже после него: младший предлагает с вероятностью половина, старший — всегда (если младший
     * не предложил или мир не сложился). Кто предлагает — чистый случай: от этого зависят условия (с чего начинается
     * торг) и снятие обиды с предложившего. Без генератора предлагает каждый.
     */
    private static boolean proposes(int ai, int other, RandomGenerator random) {
        return random == null || other < ai || random.nextBoolean();
    }

    /**
     * Выпал ли кубик торга с {@code other}: {@link BargainParams#dealPercent} процентов, а с тем, с кем враг общий, —
     * во столько раз больше, во сколько общие враги с самим ИИ больше него одного.
     */
    private static boolean rolled(World world, int ai, int other, RandomGenerator random) {
        if (random == null) {
            return true;
        }
        long percent = world.rules().diplomacy().bargain().dealPercent();
        long mine = Math.max(1, world.cityCountOf(ai));
        return random.nextInt(100) < percent * (mine + commonEnemyCities(world, ai, other)) / mine;
    }

    /**
     * Пересмотр сделок, где каждый ход дают обе стороны (остальные кончаются сами, {@code DealRules.expired}):
     * отслужившую срок сделку с компьютерным игроком ИИ отменяет, если получает меньше, чем отдаёт ({@link #losing});
     * разовые пункты уже исполнены и в счёт не идут. Другая сторона придёт снова ({@link #trade}) — уже по нынешним
     * ценам. С человеком — так же.
     */
    private static void reviewDeals(World world, int ai) {
        for (int deal = 0; deal < world.diplomacy().dealSlots(); deal++) {
            if (world.diplomacy().dealExists(deal) && DealRules.party(world, deal, ai) && DealRules.turnsLeft(world, deal) == 0) {
                int other = DealRules.partner(world, deal, ai);
                if (losing(world, ai, other, world.diplomacy().dealItems(deal))) {
                    DealRules.cancel(world, deal, ai);
                }
            }
        }
    }

    /** Отдаёт ли ИИ по длящимся пунктам больше, чем получает; сделки с соглашениями (мир, союз) не пересматриваются. */
    private static boolean losing(World world, int ai, int other, long[] items) {
        long givePercent = givePercent(world, ai, other);
        long sum = 0;
        for (long item : items) {
            if (DealRules.kind(item).mutual()) {
                return false;
            }
            sum += gain(world, ai, other, item, null, 100, givePercent);
        }
        return sum < 0;
    }

    /** Во сколько посольств, не меньше, должна быть казна, чтобы ИИ его учредил: остальное — на ускорение строек. */
    private static final int EMBASSY_RESERVE = 3;

    /**
     * Посольство у знакомого, если между ними его ещё нет ни в одну сторону ({@link DiplomacyRules#embassyBetween}:
     * сделкам хватает одного) и казна не меньше {@link #EMBASSY_RESERVE} его цен. Без посольства не подписать ни
     * пакт, ни союз.
     */
    private static void openEmbassy(World world, int ai, int other) {
        if (!DiplomacyRules.embassyBetween(world, ai, other)
                && world.players().playerGold(ai) >= (long) EMBASSY_RESERVE * world.rules().diplomacy().embassyCost()
                && DiplomacyRules.canEstablishEmbassy(world, ai, other) == DiplomacyRules.Embassy.OK) {
            DiplomacyRules.establishEmbassy(world, ai, other);
        }
    }

    /**
     * Союзники в войну: ИИ зовёт каждого компьютерного игрока, с кем мир и кто сам с врагом не воюет, в союз против
     * каждого, с кем воюет, и доплачивает, сколько тот попросит и сколько союз стоит ему самому
     * ({@link #allianceWorth}). Зовёт по убыванию желания ({@link WarDecision#willingness}): сначала тех, кто вступит
     * дешевле или даром, — так казны хватает на самых охочих; равные — по порядку номеров.
     */
    private static void seekAllies(World world, int ai) {
        MilitaryPower power = forces(world);
        int[] invited = new int[world.playerCount()];
        double[] willing = new double[world.playerCount()];
        for (int enemy = 0; enemy < world.playerCount(); enemy++) {
            if (!world.diplomacy().atWar(ai, enemy) || !world.playerAlive(enemy)) {
                continue;
            }
            long item = DealRules.item(Kind.ALLIANCE, ai, enemy, 0);
            int count = 0;
            for (int other = 0; other < world.playerCount(); other++) {
                if (other != ai && other != enemy && !world.players().playerHuman(other) && world.playerAlive(other)
                        && !world.diplomacy().atWar(ai, other) && !world.diplomacy().atWar(other, enemy)
                        && DealRules.canOffer(world, ai, other, item) == Offer.OK) {
                    // Вставка по убыванию желания; равные остаются в порядке номеров.
                    double want = WarDecision.willingness(world, other, enemy, power);
                    int at = count++;
                    for (; at > 0 && willing[at - 1] < want; at--) {
                        invited[at] = invited[at - 1];
                        willing[at] = willing[at - 1];
                    }
                    invited[at] = other;
                    willing[at] = want;
                }
            }
            for (int i = 0; i < count; i++) {
                // Предыдущий союз мог изменить расклад: вступивший уже воюет с врагом.
                if (!world.diplomacy().atWar(invited[i], enemy)
                        && DealRules.canOffer(world, ai, invited[i], item) == Offer.OK) {
                    agree(world, ai, invited[i], new long[] {item});
                }
            }
        }
    }

    /** Поиск сделки: ИИ по очереди просит всё, чего хочет от другого ({@link #wishes}), дорогое вперёд. */
    private static void trade(World world, int ai, int other) {
        for (long want : wishes(world, ai, other)) {
            long[] deal = bargain(world, ai, other, want);
            if (deal.length > 0) {
                DealRules.sign(world, ai, other, deal);
            }
        }
    }

    /**
     * Чего ИИ хочет от {@code other}: технологии, которые тот может дать, и полезные ИИ ресурсы, которых у него нет, из
     * лишних источников {@code other}; дорогое вперёд, равное — по порядку номеров.
     */
    private static long[] wishes(World world, int ai, int other) {
        long[] items = goods(world, other, ai);
        for (int i = 1; i < items.length; i++) {
            long item = items[i];
            long worth = worth(world, ai, other, item);
            int at = i;
            for (; at > 0 && worth(world, ai, other, items[at - 1]) < worth; at--) {
                items[at] = items[at - 1];
            }
            items[at] = item;
        }
        return items;
    }

    /**
     * Что {@code giver} может предложить {@code taker} и что тому полезно: технологии и ресурсы из лишних источников,
     * которых у {@code taker} нет.
     */
    private static long[] goods(World world, int giver, int taker) {
        long[] out = new long[world.techs().size() + world.map().resourceTypes().size()];
        int count = 0;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            long item = DealRules.item(Kind.TECH, giver, tech, 0);
            if (DealRules.canOffer(world, giver, taker, item) == Offer.OK) {
                out[count++] = item;
            }
        }
        for (int resource = 0; resource < world.map().resourceTypes().size(); resource++) {
            long item = DealRules.item(Kind.RESOURCE, giver, resource, 0);
            if (TradeRules.exportable(world, giver, resource) >= 2 && resourceWorth(world, taker, resource) > 0
                    && DealRules.canOffer(world, giver, taker, item) == Offer.OK) {
                out[count++] = item;
            }
        }
        return Arrays.copyOf(out, count);
    }

    /**
     * Сделка за {@code want} из чего угодно, на которую согласны обе стороны: сначала {@code ai} платит своим товаром
     * ({@link #barter}), остаток называют стороны ({@link #settle}); не вышло — чистая цена продавца. Пусто — не сладилось.
     */
    private static long[] bargain(World world, int ai, int other, long want) {
        long[] deal = settle(world, ai, other, barter(world, ai, other, new long[] {want}));
        return deal.length > 0 ? deal : settle(world, ai, other, new long[] {want});
    }

    /**
     * Сделка, дополненная товаром {@code ai} на потерю {@code other}: за шаг — самый дешёвый для {@code ai} пункт из
     * покрывающих потерю, а если таких нет — пункт с лучшим отношением цены для {@code other} к цене для {@code ai}.
     * В убыток не меняет: пункт должен стоить для {@code other} не меньше, чем для {@code ai}.
     */
    private static long[] barter(World world, int ai, int other, long[] items) {
        long[] deal = items;
        long[] goods = goods(world, ai, other);
        for (int step = 0; step < goods.length && deficit(world, other, ai, deal) > 0; step++) {
            long loss = deficit(world, other, ai, deal);
            long pick = 0;
            long pickCost = 1;
            long pickValue = 0;
            boolean covers = false;
            for (long item : goods) {
                if (contains(deal, item) || DealRules.kind(item) == Kind.TECH
                        && !gives(other, deal, Kind.TECH) && monopoly(world, ai, other, DealRules.arg(item))) {
                    continue;
                }
                long value = worth(world, other, ai, item) * 100;
                long cost = worth(world, ai, other, item) * givePercent(world, ai, other)
                        * rivalryPercent(world, ai, other) / 100;
                boolean enough = value >= loss;
                boolean better = enough != covers ? enough
                        : enough ? cost < pickCost : value * pickCost > pickValue * cost;
                if (value >= cost && (pick == 0 || better)) {
                    pick = item;
                    pickCost = Math.max(1, cost);
                    pickValue = value;
                    covers = enough;
                }
            }
            if (pick == 0) {
                break;
            }
            deal = Arrays.copyOf(deal, deal.length + 1);
            deal[deal.length - 1] = pick;
        }
        return deal;
    }

    /**
     * С чем ИИ {@code ai} сам приходит к человеку {@code human} в начале его хода, если выпал кубик торга ({@link #rolled}):
     * в войну — мир (хочет мира — с доплатой от себя на всю выгоду, {@link #bid}; выигрывает — с платой, какую просит,
     * {@link #counter}), в мир — сделка из любых пунктов ({@link #bargain}), на которую ИИ согласен и которая по меркам ИИ
     * честна и для человека. Пусто — не приходит. Чем меньше человек возьмёт из предложенного, тем меньше у ИИ
     * останется обиды ({@code AttitudeRules.peaceSigned}).
     *
     * @param random кубик торга; {@code null} — приходит без кубика
     */
    public static long[] proposal(World world, int ai, int human, RandomGenerator random) {
        long[] deal = !mayApproach(world, ai, human) || !rolled(world, ai, human, random) ? new long[0]
                : offerTo(world, ai, human);
        if (deal.length > 0) {
            world.diplomacy().setProposal(ai, human, print(deal));
        }
        return deal;
    }

    /**
     * Приходил ли уже ИИ к человеку с этой сделкой за последние {@link BargainParams#repeatTurns} ходов. Принятая
     * сделка сама не повторится (технология уже у ИИ, ресурс идёт по сделке), так что повтор — значит, человек отказал
     * или не ответил: с ней ИИ не приходит, пока срок не выйдет, а ищет другую.
     */
    private static boolean repeated(World world, int ai, int human, long[] deal) {
        int turns = world.rules().diplomacy().bargain().repeatTurns();
        return turns > 0 && world.diplomacy().proposalPrint(ai, human) == print(deal)
                && world.turn() - world.diplomacy().proposalTurn(ai, human) < turns;
    }

    /** Отпечаток сделки, не зависящий от порядка пунктов; не ноль. */
    private static long print(long[] deal) {
        long print = 0;
        for (long item : deal) {
            long z = item + 0x9E3779B97F4A7C15L;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            print += z ^ (z >>> 31);
        }
        return print | 1;
    }

    /** Может ли ИИ прийти к человеку: дипломатия есть, ИИ жив и с ним знаком. */
    private static boolean mayApproach(World world, int ai, int human) {
        return world.rules().diplomacy().active() && !world.players().playerHuman(ai) && ai != human && world.playerAlive(ai)
                && DiplomacyRules.hasContact(world, ai, human);
    }

    /** С чем ИИ пришёл бы к человеку ({@link #proposal}), без кубика: сейчас. Пусто — не с чем. */
    public static long[] offerTo(World world, int ai, int human) {
        if (!mayApproach(world, ai, human)) {
            return new long[0];
        }
        if (world.diplomacy().atWar(ai, human)) {
            long[] peace = {DealRules.item(Kind.PEACE, ai)};
            if (DealRules.canOffer(world, ai, human, peace[0]) != Offer.OK) {
                return new long[0];
            }
            if (judge(world, ai, human, peace) == Verdict.ACCEPT) {
                long[] offer = bid(world, ai, human, peace);
                return offer.length > 0 ? offer : peace;
            }
            return counter(world, ai, human, peace);
        }
        for (long want : wishes(world, ai, human)) {
            long[] deal = bargain(world, ai, human, want);
            if (deal.length > 0 && !repeated(world, ai, human, deal)) {
                return deal;
            }
        }
        // ИИ от человека ничего не нужно — предлагает своё, что нужно человеку.
        for (long want : wishes(world, human, ai)) {
            long[] deal = bargain(world, human, ai, want);
            if (deal.length > 0 && !repeated(world, ai, human, deal)) {
                return deal;
            }
        }
        return new long[0];
    }

    private static boolean luxury(World world, int resource) {
        return world.map().resourceTypes().get(resource).kind() == ResourceDef.Kind.LUXURY;
    }

    /**
     * Сделка, на которую согласны обе стороны: не принимающую дополняет другая ({@link #counter}). Пусто — не
     * сладилось.
     */
    private static long[] settle(World world, int ai, int other, long[] items) {
        long[] deal = items;
        if (judge(world, ai, other, deal) != Verdict.ACCEPT) {
            deal = counter(world, ai, other, deal);
        }
        if (deal.length > 0 && judge(world, other, ai, deal) != Verdict.ACCEPT) {
            deal = counter(world, other, ai, deal);
        }
        if (deal.length == 0 || judge(world, ai, other, deal) != Verdict.ACCEPT
                || judge(world, other, ai, deal) != Verdict.ACCEPT) {
            return new long[0];
        }
        return deal;
    }

    /**
     * Подписывает сделку, на которую согласны обе стороны ({@link #settle}).
     *
     * @return подписана ли
     */
    private static boolean agree(World world, int ai, int other, long[] items) {
        long[] deal = settle(world, ai, other, items);
        return deal.length > 0 && DealRules.sign(world, ai, other, deal) == Offer.OK;
    }
}
