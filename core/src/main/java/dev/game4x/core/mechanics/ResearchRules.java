package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

/**
 * Наука по правилам Civ3: часть торговли городов идёт в колбы, колбы копятся на выбранную
 * технологию; остальная торговля — в казну. Технология открыта для изучения, когда известны все,
 * что она требует, и все обязательные технологии прошлых эпох.
 *
 * <p>Как в оригинале: технология изучается не быстрее {@code minResearchTurns} и не дольше
 * {@code maxResearchTurns} ходов; лишние колбы пропадают; смена технологии обнуляет накопленное.
 * Скидки за то, что технологию уже знают соседи, пока нет.
 */
public final class ResearchRules {

    private ResearchRules() {
    }

    /** Может ли игрок сейчас изучать технологию. */
    public static boolean canResearch(World world, int player, int tech) {
        return tech >= 0 && tech < world.techs().size() && researchable(world, player, tech, null);
    }

    /**
     * Открыта ли технология игроку, который знает свои технологии и ещё {@code extra} (бит на технологию;
     * {@code null} — ничего сверх своих).
     */
    private static boolean researchable(World world, int player, int tech, long[] extra) {
        if (known(world, player, tech, extra)) {
            return false;
        }
        TechDef def = world.techs().get(tech);
        for (String required : def.requires()) {
            int index = world.techIndex(required);
            if (index != World.NONE && !known(world, player, index, extra)) {
                return false;
            }
        }
        for (int other = 0; other < world.techs().size(); other++) {
            TechDef earlier = world.techs().get(other);
            if (earlier.era() < def.era() && !earlier.optional() && !known(world, player, other, extra)) {
                return false;
            }
        }
        return true;
    }

    private static boolean known(World world, int player, int tech, long[] extra) {
        return world.players().knows(player, tech) || extra != null && Bits.get(extra, tech);
    }

    /**
     * Путь к технологии: все неизвестные игроку технологии, без которых её не изучить (то, что она требует,
     * и обязательные технологии прошлых эпох — вглубь), и она сама последней, в порядке, в каком их можно
     * изучать. Из открытых на каждом шаге первой идёт самая дешёвая, при равенстве — с меньшим номером.
     *
     * @return номера технологий; пусто, если цель уже известна или её не достичь
     */
    public static int[] path(World world, int player, int goal) {
        int techs = world.techs().size();
        if (goal < 0 || goal >= techs || world.players().knows(player, goal)) {
            return new int[0];
        }
        long[] needed = Bits.create(techs);
        int[] stack = new int[techs];
        Bits.set(needed, goal);
        stack[0] = goal;
        int top = 1;
        int count = 1;
        while (top > 0) {
            TechDef def = world.techs().get(stack[--top]);
            for (String required : def.requires()) {
                int index = world.techIndex(required);
                if (index != World.NONE && !world.players().knows(player, index) && !Bits.get(needed, index)) {
                    Bits.set(needed, index);
                    stack[top++] = index;
                    count++;
                }
            }
            for (int other = 0; other < techs; other++) {
                TechDef earlier = world.techs().get(other);
                if (earlier.era() < def.era() && !earlier.optional() && !world.players().knows(player, other)
                        && !Bits.get(needed, other)) {
                    Bits.set(needed, other);
                    stack[top++] = other;
                    count++;
                }
            }
        }
        long[] learned = Bits.create(techs);
        int[] path = new int[count];
        for (int step = 0; step < count; step++) {
            int best = World.NONE;
            for (int tech = 0; tech < techs; tech++) {
                if (Bits.get(needed, tech) && researchable(world, player, tech, learned)
                        && (best == World.NONE || world.techs().get(tech).cost() < world.techs().get(best).cost())) {
                    best = tech;
                }
            }
            if (best == World.NONE) {
                return new int[0];
            }
            Bits.set(learned, best);
            path[step] = best;
        }
        return path;
    }

    /**
     * Игрок ставит цель: все технологии пути к ней ({@link #path}) встают в очередь исследований вместо
     * прежней. Изучаемое не бросается: если оно на пути, из очереди оно выпадает, если нет — очередь
     * начнётся после него. Кто ничего не изучает, сразу берётся за первую.
     *
     * @return {@code false}, если цель уже известна или недостижима; тогда ничего не меняется
     */
    public static boolean setGoal(World world, int player, int goal) {
        int[] path = path(world, player, goal);
        if (path.length == 0) {
            return false;
        }
        int current = world.players().playerResearch(player);
        int count = 0;
        for (int tech : path) {
            if (tech != current) {
                path[count++] = tech;
            }
        }
        world.players().setResearchQueue(player, path, count);
        if (!canResearch(world, player, current)) {
            researchNext(world, player);
        }
        return true;
    }

    /**
     * Игрок берётся за первую технологию очереди, которую можно изучать; известные уже выпадают из очереди.
     * Очередь пуста — не изучает ничего ({@link World#NONE}). Колбы начинаются с нуля.
     */
    public static void researchNext(World world, int player) {
        int length = world.players().researchQueueLength(player);
        int[] rest = new int[length];
        int count = 0;
        int next = World.NONE;
        for (int i = 0; i < length; i++) {
            int tech = world.players().researchQueued(player, i);
            if (next == World.NONE && canResearch(world, player, tech)) {
                next = tech;
            } else if (!world.players().knows(player, tech)) {
                rest[count++] = tech;
            }
        }
        world.players().setResearchQueue(player, rest, count);
        world.players().setPlayerResearch(player, next);
        world.players().setPlayerBeakers(player, 0);
        world.players().setPlayerResearchTurns(player, 0);
    }

    /**
     * Эпоха игрока: первая, в которой ему ещё осталось изучить что-то обязательное. Когда изучено
     * всё, — последняя из эпох. По эпохе игрока выглядят его города и жители.
     */
    public static int era(World world, int player) {
        int last = 0;
        int era = Integer.MAX_VALUE;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            TechDef def = world.techs().get(tech);
            last = Math.max(last, def.era());
            if (!def.optional() && !world.players().knows(player, tech)) {
                era = Math.min(era, def.era());
            }
        }
        return Math.min(era, last);
    }

    /** Сколько колб стоит технология. */
    public static int cost(World world, int tech) {
        return Math.max(1, world.techs().get(tech).cost() * world.rules().techRate() / 10);
    }

    /** Сколько колб за ход дают города игрока. */
    public static int science(World world, int player) {
        int sum = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            sum += world.cities().owner(city) == player ? CityYield.cityScience(world, city) : 0;
        }
        return sum;
    }

    /**
     * Сколько золота за ход казна игрока получает: налоги его городов за вычетом содержания построек и юнитов сверх
     * бесплатных ({@link GovernmentRules#unitSupport}).
     */
    public static int income(World world, int player) {
        int sum = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            sum += world.cities().owner(city) == player ? CityYield.cityTaxes(world, city) : 0;
        }
        return sum - maintenance(world, player) - GovernmentRules.unitSupport(world, player);
    }

    /** Сколько золота за ход игрок платит за содержание построек во всех своих городах. */
    public static int maintenance(World world, int player) {
        int sum = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            sum += world.cities().owner(city) == player ? BuildingRules.maintenance(world, city) : 0;
        }
        return sum;
    }

    /**
     * Через сколько ходов игрок изучил бы технологию при нынешней науке: если это та, что он уже
     * изучает, — с учётом накопленного, иначе с нуля.
     */
    public static int turnsLeft(World world, int player, int tech) {
        GameRules rules = world.rules();
        boolean current = world.players().playerResearch(player) == tech;
        int beakers = current ? world.players().playerBeakers(player) : 0;
        int spent = current ? world.players().playerResearchTurns(player) : 0;
        int science = science(world, player);
        int byScience = science <= 0 ? Integer.MAX_VALUE : (Math.max(0, cost(world, tech) - beakers) + science - 1) / science;
        int turns = Math.min(Math.max(byScience, rules.minResearchTurns() - spent), rules.maxResearchTurns() - spent);
        return Math.max(1, turns);
    }

    /**
     * Игрок берётся за технологию, очередь исследований пустеет. Если он бросает другую, начатую,
     * накопленные колбы пропадают.
     *
     * @return {@code false}, если изучать её сейчас нельзя; тогда ничего не меняется
     */
    public static boolean setResearch(World world, int player, int tech) {
        if (!canResearch(world, player, tech)) {
            return false;
        }
        world.players().setResearchQueue(player, new int[0], 0);
        if (world.players().playerResearch(player) != tech) {
            world.players().setPlayerResearch(player, tech);
            world.players().setPlayerBeakers(player, 0);
            world.players().setPlayerResearchTurns(player, 0);
        }
        return true;
    }

    /** Шаг долей торговли в процентах: наука и развлечения выставляются кратно ему. */
    public static final int RATE_STEP = 5;

    /** Доля, уложенная в 0..100 и округлённая до {@link #RATE_STEP}. */
    private static int rate(int percent) {
        return Math.max(0, Math.min(100, (percent + RATE_STEP / 2) / RATE_STEP * RATE_STEP));
    }

    /**
     * Игрок меняет долю торговли, идущую в науку. Наука и развлечения вместе не больше всей
     * торговли: если новая доля не помещается, уступают развлечения.
     */
    public static void setScienceRate(World world, int player, int percent) {
        int science = rate(percent);
        world.players().setPlayerScienceRate(player, science);
        world.players().setPlayerLuxuryRate(player, Math.min(world.players().playerLuxuryRate(player), 100 - science));
    }

    /** Игрок меняет долю торговли, идущую на развлечения; если новая доля не помещается, уступает наука. */
    public static void setLuxuryRate(World world, int player, int percent) {
        int luxury = rate(percent);
        world.players().setPlayerLuxuryRate(player, luxury);
        world.players().setPlayerScienceRate(player, Math.min(world.players().playerScienceRate(player), 100 - luxury));
    }

    /**
     * Что изучать, пока игрок не выбрал сам: самую дешёвую из открытых.
     *
     * @return номер технологии или {@link World#NONE}, если изучать нечего
     */
    public static int defaultResearch(World world, int player) {
        int best = World.NONE;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (canResearch(world, player, tech)
                    && (best == World.NONE || world.techs().get(tech).cost() < world.techs().get(best).cost())) {
                best = tech;
            }
        }
        return best;
    }

    /**
     * Конец хода игрока: налоги за вычетом содержания построек идут в казну, колбы — на технологию; готовая технология становится
     * известной, и игрок берётся за следующую из очереди ({@link #researchNext}). Кто ничего не изучает,
     * начинает следующую из очереди, а без очереди — {@link #defaultResearch}. Выбывший ({@link World#playerDefeated})
     * не изучает ничего: иначе предел срока ({@code GameRules.maxResearchTurns}) давал ему технологию раз в 50 ходов
     * без городов и колб (плейтест {@code rivals4} до 540 ходов).
     *
     * @return номер технологии, изученной в этот ход, или {@link World#NONE}
     */
    public static int endTurn(World world, int player) {
        disbandUnpaid(world, player);
        // В долг казна не уходит: продажи построек за неуплату, как в Civ3, пока нет.
        world.players().setPlayerGold(player, Math.max(0, world.players().playerGold(player) + income(world, player)));
        if (world.victory().playerDefeated(player)) {
            return World.NONE;
        }
        if (BuildingRules.empireHas(world, player, BuildingDef.TAG_SHARED_KNOWLEDGE)) {
            shareKnowledge(world, player);
        }
        pickResearch(world, player);
        int tech = world.players().playerResearch(player);
        if (tech == World.NONE) {
            return World.NONE;
        }
        GameRules rules = world.rules();
        int beakers = world.players().playerBeakers(player) + science(world, player);
        int turns = world.players().playerResearchTurns(player) + 1;
        if (beakers >= cost(world, tech) && turns >= rules.minResearchTurns() || turns >= rules.maxResearchTurns()) {
            world.players().learn(player, tech);
            VictoryRules.techLearned(world, player, tech);
            researchNext(world, player);
            return tech;
        }
        world.players().setPlayerBeakers(player, beakers);
        world.players().setPlayerResearchTurns(player, turns);
        return World.NONE;
    }

    /**
     * Казне не хватает на содержание юнитов: распускаются юниты, пока хватит или пока платить не за кого. Хватает —
     * значит, казна и доход до платы за юнитов (налоги без содержания построек, не меньше нуля: долг за постройки
     * казна пока прощает) покрывают плату за юнитов. Первым —
     * самый дешёвый в щитах (при равной цене — последний по номеру, то есть новее); корабль с грузом — последним из
     * равных: с ним пропал бы и груз. Порядок роспуска — наш.
     *
     * <p>TODO(неуплата): сверить с оригиналом. По памяти пользователя, Civ3 за неуплату продаёт постройки; тогда
     * так же решался бы и долг за постройки, который казна сейчас прощает.
     *
     * @return сколько юнитов распущено
     */
    static int disbandUnpaid(World world, int player) {
        int disbanded = 0;
        while (true) {
            int support = GovernmentRules.unitSupport(world, player);
            long beforeUnits = Math.max(0, (long) income(world, player) + support);
            if (support == 0 || world.players().playerGold(player) + beforeUnits >= support) {
                break;
            }
            int worst = World.NONE;
            for (int unit = 0; unit < world.units().slots(); unit++) {
                if (!world.units().exists(unit) || world.units().owner(unit) != player) {
                    continue;
                }
                if (worst == World.NONE || cheaperToLose(world, unit, worst)) {
                    worst = unit;
                }
            }
            if (worst == World.NONE) {
                break;
            }
            world.removeUnit(worst);
            disbanded++;
        }
        return disbanded;
    }

    /** Распустить ли {@code unit} раньше, чем {@code other}: без груза, дешевле, новее. */
    private static boolean cheaperToLose(World world, int unit, int other) {
        boolean loaded = world.units().cargoCount(unit) > 0;
        boolean otherLoaded = world.units().cargoCount(other) > 0;
        if (loaded != otherLoaded) {
            return !loaded;
        }
        int cost = world.units().def(unit).cost();
        int otherCost = world.units().def(other).cost();
        return cost < otherCost || cost == otherCost && unit > other;
    }

    /** Игрок, который ничего не изучает, берётся за следующую из очереди, а без очереди — за {@link #defaultResearch}. */
    private static void pickResearch(World world, int player) {
        if (world.players().playerResearch(player) == World.NONE) {
            researchNext(world, player);
        }
        if (world.players().playerResearch(player) == World.NONE) {
            world.players().setPlayerResearch(player, defaultResearch(world, player));
            world.players().setPlayerBeakers(player, 0);
            world.players().setPlayerResearchTurns(player, 0);
        }
    }

    /**
     * Дар чуда (теория эволюции): игрок сразу получает технологию, которую изучает, а если не изучает ничего — ту,
     * за которую взялся бы сам; накопленные колбы уходят на следующую. Очков победы такая технология не даёт.
     */
    public static void grantCurrent(World world, int player) {
        if (player >= world.playerCount() || world.victory().playerDefeated(player)) {
            return;
        }
        pickResearch(world, player);
        int tech = world.players().playerResearch(player);
        if (tech != World.NONE) {
            world.players().learn(player, tech);
            researchNext(world, player);
        }
    }

    /**
     * Великая библиотека: игрок получает каждую технологию, которую знают хотя бы две другие державы в партии, с
     * которыми он знаком, если её можно изучать (предшественники известны). Изучаемую при этом бросает и берётся за следующую.
     */
    private static void shareKnowledge(World world, int player) {
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (!canResearch(world, player, tech)) {
                continue;
            }
            int knowers = 0;
            for (int other = 0; other < world.playerCount() && knowers < 2; other++) {
                knowers += other != player && VictoryRules.inGame(world, other) && world.diplomacy().hasContact(player, other)
                        && world.players().knows(other, tech) ? 1 : 0;
            }
            if (knowers >= 2) {
                world.players().learn(player, tech);
                if (world.players().playerResearch(player) == tech) {
                    researchNext(world, player);
                }
            }
        }
    }
}
