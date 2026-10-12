package dev.game4x.core.ai;

import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.path.Pathfinder;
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
 * {@code abortPercent} нужной атаки; и когда группа набрана до предела, а нужной атаки нет — цель окрепла,
 * пока собирались, и выбирается другая.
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
     * @param distanceCost  сколько атаки «стоит» каждая клетка пути до цели при выборе цели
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
     */
    public record Weights(boolean startWars, int minCities, int siegePercent, int launchPercent,
                          int abortPercent, int attackPermille, int wearPermille, int overseasPercent, int warPercent,
                          int distanceCost, int maxGroup, int coverEvery, int escorts, int adjacentDrop,
                          int huntRange, int huntPercent, int coastPerShip, int maxPatrols, int reliefRadius,
                          int reliefPercent, int beachheadCities, int occupationGarrison, int maxCampaigns) {

        /** Сколько мест в полной группе достаётся нападающим: остальные — прикрытию (по одному на {@link #coverEvery}). */
        public int attackerSlots() {
            return maxGroup - maxGroup / (coverEvery + 1);
        }

        public static final Weights DEFAULT = new Weights(true, 3, 250, 100, 35, 550, 250, 200, 200,
                3, 10, 4, 1, 2, 8, 100, 3, 4, 3, 50, 2, 6, 3);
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
     * @return что замыслу и береговой охране нужно построить
     */
    public MilitaryDemand prepare(World world, int player, MilitaryTrace trace) {
        MilitaryDemand demand = campaignDemand(world, player, trace);
        // Поход на варваров — только когда важнее дел нет: ни войны, ни выступившего замысла. Собирающийся
        // замысел набирает войска раньше, поэтому походу достаются лишь те, кто ему не понадобился.
        hunt.prepare(world, player, BarbarianHunt.peaceful(world, player) && !underWay(world, player), trace);
        return demand.withPatrols(missingPatrols(world, player));
    }

    /** Выступил ли хоть один военный замысел игрока: его группа идёт к цели или плывёт. */
    private static boolean underWay(World world, int player) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == player && world.unitOrderJob(unit) == Forces.UNDER_WAY
                    && (world.unitOrder(unit) == UnitOrder.ASSAULT.ordinal()
                    || world.unitOrder(unit) == UnitOrder.FERRY.ordinal())) {
                return true;
            }
        }
        return false;
    }

    /** Сколько боевых кораблей не хватает береговой охране: нужные минус свободные. */
    private int missingPatrols(World world, int player) {
        int wanted = fleet.wanted(world, player);
        for (int unit = 0; unit < world.unitSlots() && wanted > 0; unit++) {
            wanted -= CoastGuard.patrol(world, player, unit) ? 1 : 0;
        }
        return Math.max(0, wanted);
    }

    private MilitaryDemand campaignDemand(World world, int player, MilitaryTrace trace) {
        Campaign[] running = planner.running(world, player);
        int alive = 0;
        for (Campaign campaign : running) {
            if (alive(world, campaign)) {
                running[alive++] = campaign;
                continue;
            }
            recruiter.release(world, campaign);
            int city = Forces.target(world, campaign);
            if (city != World.NONE && world.cityOwner(city) != player) {
                trace.abandoned(campaign);
            }
        }
        running = java.util.Arrays.copyOf(running, alive);
        MilitaryDemand demand = MilitaryDemand.NONE;
        // Идущие замыслы добирают войска; просит у производства первый, кому чего-то не хватает.
        for (Campaign campaign : running) {
            recruiter.recruit(world, campaign);
            demand = demand.any() ? demand : recruiter.demand(world, campaign);
        }
        if (running.length == 0) {
            Campaign campaign = planner.plan(world, player);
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
        // Ещё один замысел — только из войск, что свободны уже сейчас: ждать постройки может лишь один,
        // иначе державы распыляли бы и войска, и производство.
        for (int count = running.length; count < weights.maxCampaigns(); count++) {
            Campaign campaign = planner.another(world, player, running);
            if (campaign == null) {
                break;
            }
            recruiter.recruit(world, campaign);
            if (Forces.power(world, player, campaign.targetTile()) * 100 < campaign.need() * weights.launchPercent()) {
                recruiter.release(world, campaign);
                break;
            }
            trace.planned(campaign);
            running = java.util.Arrays.copyOf(running, running.length + 1);
            running[running.length - 1] = campaign;
        }
        return demand;
    }

    /** Войска замысла делают ход: сначала перевозка, потом сухопутная группа; потом свободный флот. */
    public void command(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        // Авиация, сухопутные стрелки и ракеты бьют до штурма, корабли — когда все уже отходили.
        Barrage.fly(world, player, random, trace);
        Barrage.fire(world, player, false, random, trace);
        commandCampaign(world, player, pathfinder, scratch, random, trace);
        hunt.command(world, player, pathfinder, scratch, random, trace);
        hunt.sally(world, player, random, trace);
        fleet.command(world, player, pathfinder, scratch, random, trace);
        Garrison.reinforce(world, player, weights.occupationGarrison(), pathfinder, scratch);
        Barrage.fire(world, player, true, random, trace);
    }

    private void commandCampaign(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                 RandomGenerator random, MilitaryTrace trace) {
        for (Campaign campaign : planner.running(world, player)) {
            if (!alive(world, campaign)) {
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
    private boolean alive(World world, Campaign campaign) {
        int player = campaign.player();
        if (campaign.muster() == World.NONE || Forces.done(world, campaign)) {
            return false;
        }
        boolean launched = false;
        for (int unit = 0; unit < world.unitSlots() && !launched; unit++) {
            launched = world.unitExists(unit) && world.unitOwner(unit) == player
                    && world.unitGoal(unit) == campaign.targetTile() && world.unitOrderJob(unit) == Forces.UNDER_WAY
                    && (Forces.member(world, player, unit, UnitOrder.ASSAULT, campaign.targetTile())
                    || Forces.member(world, player, unit, UnitOrder.FERRY, campaign.targetTile()));
        }
        // Город достался тому, на кого не напасть: союзнику по сценарию или уже выбывшему.
        int owner = world.cityOwner(Forces.target(world, campaign));
        if (!DiplomacyRules.atWar(world, player, owner)
                && DiplomacyRules.canDeclareWar(world, player, owner) != DiplomacyRules.War.OK) {
            return false;
        }
        long power = Forces.power(world, player, campaign.targetTile());
        if (launched && power * 100 < campaign.need() * weights.abortPercent()) {
            return false;
        }
        // Группа набрана целиком, а сил не хватает: цель окрепла, пока собирались или шли, и подмоге встать
        // некуда — искать другую. Выступившая иначе стояла бы у стен без конца.
        int members = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            members += Forces.member(world, player, unit, UnitOrder.ASSAULT, campaign.targetTile()) ? 1 : 0;
        }
        return members < weights.maxGroup() || power * 100 >= campaign.need() * weights.launchPercent();
    }
}
