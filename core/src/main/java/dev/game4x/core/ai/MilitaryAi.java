package dev.game4x.core.ai;

import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Военный ИИ игрока: один замысел за раз — взять чужой город посуху или морем — и береговая охрана
 * ({@link Fleet}). Состоит из сменных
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
     */
    public record Weights(boolean startWars, int minCities, int siegePercent, int launchPercent,
                          int abortPercent, int attackPermille, int wearPermille, int overseasPercent, int warPercent,
                          int distanceCost, int maxGroup, int coverEvery, int escorts, int adjacentDrop,
                          int huntRange, int huntPercent, int coastPerShip, int maxPatrols, int reliefRadius,
                          int reliefPercent, int beachheadCities) {

        /** Сколько мест в полной группе достаётся нападающим: остальные — прикрытию (по одному на {@link #coverEvery}). */
        public int attackerSlots() {
            return maxGroup - maxGroup / (coverEvery + 1);
        }

        public static final Weights DEFAULT = new Weights(true, 3, 250, 100, 35, 550, 250, 200, 200,
                3, 10, 4, 1, 2, 8, 100, 3, 4, 3, 50, 2);
    }

    /** Военный ИИ с частями по умолчанию и числами {@link Weights#DEFAULT}. */
    public static final MilitaryAi DEFAULT = standard(Weights.DEFAULT);

    private final Weights weights;
    private final WarPlanner planner;
    private final Recruiter recruiter;
    private final Commander sea;
    private final Commander land;
    private final Fleet fleet;

    /** @param weights числа, по которым бросается поход ({@link Weights#abortPercent}) */
    public MilitaryAi(Weights weights, WarPlanner planner, Recruiter recruiter, Commander sea, Commander land,
                      Fleet fleet) {
        this.weights = weights;
        this.fleet = fleet;
        this.planner = planner;
        this.recruiter = recruiter;
        this.sea = sea;
        this.land = land;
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
        return campaignDemand(world, player, trace).withPatrols(missingPatrols(world, player));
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
        Campaign campaign = planner.current(world, player);
        if (campaign != null && !alive(world, campaign)) {
            recruiter.release(world, campaign);
            if (campaign.city() == World.NONE || world.cityOwner(campaign.city()) != player) {
                trace.abandoned(campaign);
            }
            campaign = null;
        }
        boolean fresh = campaign == null;
        if (fresh) {
            campaign = planner.plan(world, player);
            if (campaign == null) {
                return MilitaryDemand.NONE;
            }
        }
        recruiter.recruit(world, campaign);
        // Замысел, под который не нашлось ни одного юнита, завтра выбирается заново: о нём не рассказываем,
        // пока его не помнят приказы.
        if (fresh && planner.current(world, player) != null) {
            trace.planned(campaign);
        }
        return recruiter.demand(world, campaign);
    }

    /** Войска замысла делают ход: сначала перевозка, потом сухопутная группа; потом свободный флот. */
    public void command(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        commandCampaign(world, player, pathfinder, scratch, random, trace);
        fleet.command(world, player, pathfinder, scratch, random, trace);
    }

    private void commandCampaign(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                 RandomGenerator random, MilitaryTrace trace) {
        Campaign campaign = planner.current(world, player);
        if (campaign == null || !alive(world, campaign)) {
            return;
        }
        if (campaign.overseas()) {
            sea.command(world, campaign, pathfinder, scratch, random, trace);
            // Морская пехота могла взять город с борта: тогда сухопутной группе делать нечего.
            if (world.cityOwner(campaign.city()) == player) {
                return;
            }
        }
        land.command(world, campaign, pathfinder, scratch, random, trace);
    }

    /** Стоит ли продолжать: цель — всё ещё чужой город, путь к ней есть, выступившей группе хватает сил. */
    private boolean alive(World world, Campaign campaign) {
        int player = campaign.player();
        if (campaign.city() == World.NONE || campaign.muster() == World.NONE
                || world.cityOwner(campaign.city()) == player) {
            return false;
        }
        boolean launched = false;
        for (int unit = 0; unit < world.unitSlots() && !launched; unit++) {
            launched = world.unitExists(unit) && world.unitOwner(unit) == player
                    && world.unitGoal(unit) == campaign.targetTile() && world.unitOrderJob(unit) == Forces.UNDER_WAY
                    && (Forces.member(world, player, unit, UnitOrder.ASSAULT, campaign.targetTile())
                    || Forces.member(world, player, unit, UnitOrder.FERRY, campaign.targetTile()));
        }
        long power = Forces.power(world, player, campaign.targetTile());
        if (launched) {
            return power * 100 >= campaign.need() * weights.abortPercent();
        }
        // Группа набрана целиком, а сил не хватает: цель окрепла, пока собирались, — искать другую.
        int members = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            members += Forces.member(world, player, unit, UnitOrder.ASSAULT, campaign.targetTile()) ? 1 : 0;
        }
        return members < weights.maxGroup() || power * 100 >= campaign.need() * weights.launchPercent();
    }
}
