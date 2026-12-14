package dev.game4x.core.ai;

import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Военный ИИ игрока: до {@code maxCampaigns} замыслов разом — взять чужой город посуху или морем, — береговая охрана
 * ({@link Fleet}) и, когда воевать не с кем, походы на лагеря варваров ({@link BarbarianHunt}). Состоит из сменных
 * частей за узкими интерфейсами: {@link WarPlanner} выбирает цель, {@link Recruiter} набирает войска
 * и говорит, чего не хватает (это строит {@link ProductionPlanner}), командиры ведут перевозку морем
 * ({@link Convoy}) и сухопутную группу ({@link StackAssault}). Своего состояния нет: замысел помнят
 * приказы юнитов, всё остальное каждый ход читается из мира.
 *
 * <p>Замысел бросается, когда цель пропала или своя; когда у выступившей группы осталось меньше
 * {@code abortPercent} нужной атаки. Окрепшая цель замысел сразу не обрывает: группа ждёт бойцов посильнее, а
 * застрявший замысел уступает цели получше по просрочке ({@link WarPlanner#instead}); не выступивший застрявший, чья
 * цель уже не по силам полной группе ({@link Forces#groupCapacity}), бросается и без замены.
 *
 * <p>Порядок в ходе игрока: {@link #prepare} — до выбора производства, {@link #command} — после.
 */
public final class MilitaryAi {

    /**
     * Числа военного ИИ.
     *
     * @param startWars     начинает ли ИИ войну сам; {@code false} — воюет только с теми, кто уже враг
     * @param minCities     с каким числом городов ИИ задумывается о походе
     * @param siegePercent  во сколько процентов от защиты города ({@code CombatRules.defensePower}) нужна атака группы
     * @param launchPercent какая доля нужной атаки должна собраться, чтобы выступить
     * @param abortPercent  поход бросается, когда у выступившей группы осталось меньше этой доли нужной атаки
     * @param attackPermille нападать, когда шанс победы не меньше этого (в тысячных)
     * @param wearPermille  при перевесе группы нападать и с таким шансом: измотать защитников для следующих
     * @param overseasPercent во сколько процентов дороже кажется цель за морем
     * @param warPercent    во сколько процентов ценнее город того, с кем уже война
     * @param distanceCost  сколько атаки «стоит» каждая клетка пути до лагеря при выборе похода на варваров
     * @param maxGroup      больше стольких юнитов в группе не бывает
     * @param coverEvery    на столько нападающих — один защитник, прикрывающий стопку
     * @param escorts       сколько боевых кораблей идёт с транспортами
     * @param adjacentDrop  на сколько клеток пути дешевле кажется вода у самого города-цели, чем вода только у
     *                      места высадки: оттуда морская пехота бьёт с борта
     * @param huntRange     на сколько клеток корабль береговой охраны ищет добычу
     * @param huntPercent   корабль охраны идёт на добычу, когда его атака не меньше этой доли её защиты
     * @param coastPerShip  на столько своих городов у общей с врагом воды — один корабль охраны
     * @param maxPatrols    больше стольких кораблей береговой охраны не строится
     * @param reliefRadius  в скольких клетках от города-цели его юниты считаются подмогой гарнизону
     * @param reliefPercent какой долей подмога прибавляется к защите города при расчёте нужной атаки
     * @param beachheadCities со скольких своих городов на чужом материке поход туда идёт посуху от них, а не морем
     *                      из дома
     * @param maxCampaigns  сколько замыслов игрок ведёт разом; каждый сверх первого набирается только из войск,
     *                      свободных уже сейчас, и только против того, с кем уже война
     * @param occupationGarrison больше стольких бойцов город не держит ради усмирения сопротивления и против
     *                      перехода к сопернику ({@link Garrison})
     * @param patience      терпение в ходах: ценность цели делится на {@code ходы пути + терпение}; столько ходов
     *                      замысел может стоять без продвижения (сверх пути выступившей группы), а дальше его ценность
     *                      умножается на {@code терпение / (терпение + просрочка)}
     */
    public record Weights(boolean startWars, int minCities, int siegePercent, int launchPercent,
                          int abortPercent, int attackPermille, int wearPermille, int overseasPercent, int warPercent,
                          int distanceCost, int maxGroup, int coverEvery, int escorts, int adjacentDrop,
                          int huntRange, int huntPercent, int coastPerShip, int maxPatrols, int reliefRadius,
                          int reliefPercent, int beachheadCities, int occupationGarrison, int maxCampaigns,
                          int patience) {

        /** Сколько мест в полной группе достаётся нападающим: остальные — прикрытию (по одному на {@link #coverEvery}). */
        public int attackerSlots() {
            return maxGroup - maxGroup / (coverEvery + 1);
        }

        public static final Weights DEFAULT = new Weights(true, 3, 250, 100, 35, 550, 250, 200, 200,
                3, 10, 4, 1, 2, 12, 100, 3, 4, 3, 50, 2, 6, 3, 10);
    }

    /** Военный ИИ с частями по умолчанию и числами {@link Weights#DEFAULT}. */
    public static final MilitaryAi DEFAULT = standard(Weights.DEFAULT);

    private final Weights weights;
    private final WarPlanner planner;
    private final Recruiter recruiter;
    private final Commander sea;
    private final Commander land;
    private final Fleet fleet;
    private final BarbarianHunt hunt;

    /** @param weights числа, по которым бросается поход ({@link Weights#abortPercent}) */
    public MilitaryAi(Weights weights, WarPlanner planner, Recruiter recruiter, Commander sea, Commander land,
                      Fleet fleet) {
        this.weights = weights;
        this.fleet = fleet;
        this.planner = planner;
        this.recruiter = recruiter;
        this.sea = sea;
        this.land = land;
        this.hunt = new BarbarianHunt(weights, BarbarianHunt.Weights.DEFAULT);
    }

    /** Части по умолчанию с этими числами. */
    public static MilitaryAi standard(Weights weights) {
        return new MilitaryAi(weights, new TargetPlanner(weights), new ForceRecruiter(weights), new Convoy(weights),
                new StackAssault(weights), new CoastGuard(weights));
    }

    /**
     * Замысел на этот ход: конченый (цель взята или пропала, группа разбита) снимается, новый выбирается,
     * свободные войска получают приказы.
     *
     * @param rival с кем можно начать новую войну ({@link WarDecision#rival}; {@link WarPlanner#ANY_RIVAL} — с любым)
     * @return что замыслу и береговой охране нужно построить
     */
    public MilitaryDemand prepare(World world, int player, int rival, MilitaryTrace trace) {
        MilitaryDemand demand = campaignDemand(world, player, rival, trace);
        // Поход на варваров — только когда важнее дел нет: ни войны, ни выступившего замысла. Собирающийся
        // замысел набирает войска раньше, поэтому походу достаются лишь те, кто ему не понадобился.
        hunt.prepare(world, player, BarbarianHunt.peaceful(world, player) && !underWay(world, player), trace);
        return demand.withPatrols(missingPatrols(world, player));
    }

    /** {@link #prepare(World, int, int, MilitaryTrace)} с новой войной против любого: для тестов замыслов. */
    public MilitaryDemand prepare(World world, int player, MilitaryTrace trace) {
        return prepare(world, player, WarPlanner.ANY_RIVAL, trace);
    }

    /** Выступил ли хоть один военный замысел игрока: его группа идёт к цели или плывёт. */
    private static boolean underWay(World world, int player) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().orderJob(unit) == Forces.UNDER_WAY
                    && (world.units().order(unit) == UnitOrder.ASSAULT.ordinal()
                    || world.units().order(unit) == UnitOrder.FERRY.ordinal())) {
                return true;
            }
        }
        return false;
    }

    /** Сколько боевых кораблей не хватает береговой охране: нужные минус свободные. */
    private int missingPatrols(World world, int player) {
        int wanted = fleet.wanted(world, player);
        for (int unit = 0; unit < world.units().slots() && wanted > 0; unit++) {
            wanted -= CoastGuard.patrol(world, player, unit) ? 1 : 0;
        }
        return Math.max(0, wanted);
    }

    private static final int[] NO_THEATRES = new int[0];

    // Исходы take.
    private static final int READY = 0;
    private static final int WAITS = 1;
    private static final int BUSY = 2;
    private static final int WEAK = 3;

    /**
     * Набирает войска ещё одному замыслу: {@link #READY} — нужды нет, сил хватает; {@link #WAITS} — ждёт постройки на
     * театре, где замыслов ещё нет; {@link #BUSY} — ждал бы там, где замысел уже есть; {@link #WEAK} — сил не
     * хватает. Не принятый отпускает набранных.
     *
     * @param occupied места сбора идущих замыслов (первые {@code count})
     */
    private int take(World world, int player, Campaign campaign, int[] occupied, int count) {
        recruiter.recruit(world, campaign);
        // Ждущий постройки замысел на театре, где уже есть замысел, не годится: производство строит только для
        // первого, и поход морем без кораблей ждал бы в порту, пока его не снимут как застрявший, а потом
        // задумывался снова (США под Коми в «WWII in the Pacific»: до 40 ходов); а за набранным целиком первым
        // второй, ждущий постройки, вдвое поднимал стройку войск на материке (rivals: культура −20 %).
        int verdict;
        if (recruiter.demand(world, campaign).any()) {
            verdict = overlaps(world, occupied, count, campaign.muster()) ? BUSY : WAITS;
        } else {
            verdict = Forces.power(world, player, campaign.targetTile()) * 100
                    < campaign.need() * weights.launchPercent() ? WEAK : READY;
        }
        if (verdict == BUSY || verdict == WEAK) {
            recruiter.release(world, campaign);
        }
        return verdict;
    }

    /** Помнит ли замысел приказ хоть одного юнита игрока. */
    private static boolean remembered(World world, int player, Campaign campaign) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, campaign.targetTile())
                    || Forces.member(world, player, unit, UnitOrder.FERRY, campaign.targetTile())
                    || Forces.member(world, player, unit, UnitOrder.ESCORT, campaign.targetTile())) {
                return true;
            }
        }
        return false;
    }

    /** На одном ли театре место сбора с каким-нибудь из первых {@code count} мест сбора. */
    private static boolean overlaps(World world, int[] musters, int count, int muster) {
        for (int i = 0; i < count; i++) {
            if (Forces.sameTheatre(world, musters[i], muster)) {
                return true;
            }
        }
        return false;
    }

    private MilitaryDemand campaignDemand(World world, int player, int rival, MilitaryTrace trace) {
        Campaign[] running = planner.running(world, player);
        int alive = 0;
        for (Campaign campaign : running) {
            if (alive(world, campaign, rival != WarPlanner.ANY_RIVAL)) {
                running[alive++] = campaign;
                continue;
            }
            recruiter.release(world, campaign);
            int city = Forces.target(world, campaign);
            if (city != World.NONE && world.cities().owner(city) != player) {
                trace.abandoned(campaign);
            }
        }
        running = java.util.Arrays.copyOf(running, alive);
        // Застрявший замысел уступает цели, которая ценнее его с поправкой на просрочку: иначе войска ждали в порту
        // транспорт или стояли у стен по 30–40 ходов (США и Китай в «WWII in the Pacific»).
        // Не выступивший застрявший замысел, чья цель уже не по силам полной группе (Forces.groupCapacity), бросается и
        // без замены: иначе малая держава стояла у недостижимого города всю партию (Неаполь у Милана, «Napoleonic
        // Europe»: 85 ходов). До конца терпения окрепшая цель замысел не обрывает: подмога вокруг города то подходит, то
        // уходит, и замыслы у границы сил бросались и задумывались по кругу.
        long capacity = Forces.groupCapacity(world, player, weights.maxGroup());
        int kept = 0;
        for (int i = 0; i < running.length; i++) {
            int overdue = overdue(world, running[i]);
            Campaign instead = overdue > 0 ? planner.instead(world, player, running, running[i], overdue, rival) : null;
            if (instead != null) {
                trace.abandoned(running[i]);
                recruiter.release(world, running[i]);
                running[i] = instead;
                trace.planned(instead);
            } else if (overdue > 0 && running[i].need() > capacity && !launched(world, running[i])) {
                trace.abandoned(running[i]);
                recruiter.release(world, running[i]);
                continue;
            }
            running[kept++] = running[i];
        }
        running = java.util.Arrays.copyOf(running, kept);
        MilitaryDemand demand = MilitaryDemand.NONE;
        // Идущие замыслы добирают войска; просит у производства первый на своём театре (материке места сбора или
        // порта, Forces.sameTheatre), кому чего-то не хватает: города строят для похода, которому могут помочь
        // (MilitaryDemand.serving). В occupied — места сбора всех идущих, в asked — тех, кто уже просит.
        int[] occupied = new int[running.length + weights.maxCampaigns()];
        int[] asked = new int[occupied.length];
        int count = 0;
        int asking = 0;
        for (Campaign campaign : running) {
            recruiter.recruit(world, campaign);
            occupied[count++] = campaign.muster();
            MilitaryDemand own = recruiter.demand(world, campaign);
            if (own.any() && !overlaps(world, asked, asking, campaign.muster())) {
                asked[asking++] = campaign.muster();
                demand = demand.and(own);
            }
        }
        if (running.length == 0) {
            Campaign campaign = planner.plan(world, player, rival);
            if (campaign == null) {
                return demand;
            }
            recruiter.recruit(world, campaign);
            // Замысел, под который не нашлось ни одного юнита, завтра выбирается заново: о нём не рассказываем,
            // пока его не помнят приказы.
            if (planner.current(world, player) != null) {
                trace.planned(campaign);
            }
            return recruiter.demand(world, campaign);
        }
        // Ещё один замысел — из войск, что свободны уже сейчас, или ждущий постройки на театре, где замыслов ещё
        // нет: на одном театре ждать может лишь один, иначе держава распыляла бы и войска, и производство. Сначала —
        // лучшая цель вообще; если она ждала бы постройки там, где замысел уже есть, — лучшая на театрах без
        // замыслов (иначе Австралия не воевала: лучшей целью Содружества всегда был город в Бирме).
        while (running.length < weights.maxCampaigns()) {
            Campaign campaign = planner.another(world, player, running, NO_THEATRES);
            if (campaign == null) {
                break;
            }
            int verdict = take(world, player, campaign, occupied, count);
            if (verdict == BUSY) {
                campaign = planner.another(world, player, running, java.util.Arrays.copyOf(occupied, count));
                verdict = campaign == null ? WEAK : take(world, player, campaign, occupied, count);
            }
            if (verdict == WEAK || verdict == BUSY) {
                break;
            }
            occupied[count++] = campaign.muster();
            if (verdict == WAITS) {
                demand = demand.and(recruiter.demand(world, campaign));
            }
            // Как и у первого: замысел, под который не нашлось ни одного юнита, завтра выбирается заново — о нём не
            // рассказываем, пока его не помнят приказы.
            if (remembered(world, player, campaign)) {
                trace.planned(campaign);
            }
            running = java.util.Arrays.copyOf(running, running.length + 1);
            running[running.length - 1] = campaign;
        }
        return demand;
    }

    /**
     * Сколько ходов замысел стоит без продвижения сверх терпения: с последней смены приказа или стадии у его юнитов
     * (новый боец, выход, посадка, высадка, удар — бой снимает приказ, и его возвращают) прошло больше ходов, чем
     * терпение и, у выступившей группы, её путь. Без терпения собирающийся замысел уступал бы равной цели уже через ход,
     * а та через ход — ему (замыслы Японии в «WWII in the Pacific» сменялись каждый ход). Замысел, чьи бойцы на борту,
     * не застревает: их не бросить посреди моря.
     */
    private int overdue(World world, Campaign campaign) {
        int player = campaign.player();
        int target = campaign.targetTile();
        int latest = Integer.MIN_VALUE;
        boolean launched = false;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.ASSAULT, target)
                    && !Forces.member(world, player, unit, UnitOrder.FERRY, target)
                    && !Forces.member(world, player, unit, UnitOrder.ESCORT, target)) {
                continue;
            }
            if (world.units().carrier(unit) != World.NONE) {
                return 0;
            }
            latest = Math.max(latest, world.units().orderTurn(unit));
            launched |= world.units().orderJob(unit) == Forces.UNDER_WAY;
        }
        if (latest == Integer.MIN_VALUE) {
            return 0;
        }
        return Math.max(0, world.turn() - latest - weights.patience() - (launched ? campaign.turns() : 0));
    }

    /** Войска замысла делают ход: сначала перевозка, потом сухопутная группа; потом свободный флот. */
    public void command(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        // Авиация, сухопутные стрелки и ракеты бьют до штурма, корабли — когда все уже отходили.
        Barrage.fly(world, player, random, trace);
        Barrage.fire(world, player, false, random, trace);
        commandCampaign(world, player, pathfinder, scratch, random, trace);
        hunt.command(world, player, pathfinder, scratch, random, trace);
        hunt.sally(world, player, pathfinder, scratch, random, trace);
        fleet.command(world, player, pathfinder, scratch, random, trace);
        Garrison.reinforce(world, player, weights.occupationGarrison(), pathfinder, scratch);
        Barrage.fire(world, player, true, random, trace);
    }

    private void commandCampaign(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                 RandomGenerator random, MilitaryTrace trace) {
        for (Campaign campaign : planner.running(world, player)) {
            if (!alive(world, campaign, false)) {
                continue;
            }
            if (campaign.overseas()) {
                sea.command(world, campaign, pathfinder, scratch, random, trace);
                // Морская пехота могла взять город с борта: тогда сухопутной группе делать нечего.
                if (Forces.done(world, campaign)) {
                    continue;
                }
            }
            land.command(world, campaign, pathfinder, scratch, random, trace);
        }
    }

    /** Стоит ли продолжать: цель — всё ещё чужой город, путь к ней есть, выступившей группе хватает сил. */
    /** Выступил ли замысел: хоть один его боец или транспорт уже в пути. */
    private static boolean launched(World world, Campaign campaign) {
        int player = campaign.player();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player
                    && world.units().goal(unit) == campaign.targetTile() && world.units().orderJob(unit) == Forces.UNDER_WAY
                    && (Forces.member(world, player, unit, UnitOrder.ASSAULT, campaign.targetTile())
                    || Forces.member(world, player, unit, UnitOrder.FERRY, campaign.targetTile()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param settleFirst решает ли войну кубик ({@link WarDecision}): тогда и не выступивший замысел против того, с кем
     *                    мир, бросается, если кубик войны сейчас не дал бы вовсе ({@link WarDecision#ready}: ворота
     *                    закрыты — например, городов стало мало). Свободная земля замысел больше не бросает: она лишь
     *                    снижала шанс, когда он выпал
     */
    private boolean alive(World world, Campaign campaign, boolean settleFirst) {
        int player = campaign.player();
        if (campaign.muster() == World.NONE || Forces.done(world, campaign)) {
            return false;
        }
        boolean launched = launched(world, campaign);
        // Город у того, с кем мир, а напасть на него нельзя или незачем: союзник по сценарию, выбывший, партнёр по
        // сделке; выступившая группа — а войну она объявила при выходе — застала у цели того, с кем мир (город перешёл
        // к соседу); игрок уже воюет с другим — второй войны разом не начинают (WarDecision). Новую войну замысел сам
        // не начинает — её решает WarDecision: иначе союзник, взявший город из-под носа, получал войну («Napoleonic
        // Europe»: Австрия и Турция), а в rivals4 так начиналась часть войн при свободной земле.
        int owner = world.cities().owner(Forces.target(world, campaign));
        if (!DiplomacyRules.atWar(world, player, owner) && (launched
                || DiplomacyRules.canDeclareWar(world, player, owner) != DiplomacyRules.War.OK
                || DealRules.bound(world, player, owner) || DiplomacyRules.atWar(world, player)
                || settleFirst && !WarDecision.ready(world, player))) {
            return false;
        }
        long power = Forces.power(world, player, campaign.targetTile());
        if (launched && power * 100 < campaign.need() * weights.abortPercent()) {
            return false;
        }
        // Замысел за то, что цель окрепла, не бросается — ни до выступления, ни после. Не выступившая группа ждёт, пока
        // слабейших сменят бойцы посильнее (ForceRecruiter) или цель ослабнет; застрявший уступает цели получше по
        // просрочке, а не по силам полной группе — бросается (campaignDemand). Выступившую держат потери (abortPercent
        // выше) и безнадёжная осада (StackAssault).
        // Раньше полная группа бросала цель, набрав 85–97 % нужной атаки, и задумывала новую у той же границы: подмога
        // вокруг города то подходила, то уходила («Napoleonic Europe»: две трети брошенных походов).
        return true;
    }
}
