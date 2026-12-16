package dev.game4x.core.ai;

import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.mechanics.UnitTurn;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static dev.game4x.core.ai.AiFixture.ARCHER;
import static dev.game4x.core.ai.AiFixture.SPEARMAN;
import static dev.game4x.core.ai.AiFixture.WARRIOR;
import static org.assertj.core.api.Assertions.assertThat;

/** Сухопутный поход ИИ: выбор цели, сбор, выступление, штурм и захват. */
class LandCampaignTest {

    /** Записывает, что делал военный ИИ. */
    static class Log implements MilitaryTrace {
        final List<Campaign> planned = new ArrayList<>();
        int launched;
        int captured;
        int attacks;
        int fromShip;
        int landed;
        int sailedAlone;
        int sailed;
        int departed;
        /** Выходы из порта транспортов, которые сами себя не защищают, без охраны. */
        int departedUnguarded;
        int abandoned;
        int hunts;
        int huntsWon;

        @Override
        public void planned(Campaign campaign) {
            planned.add(campaign);
        }

        @Override
        public void launched(Campaign campaign, int units) {
            launched++;
        }

        @Override
        public void departed(Campaign campaign, int transports, int escorts, boolean selfEscorting) {
            departed++;
            departedUnguarded += escorts == 0 && !selfEscorting ? 1 : 0;
        }

        @Override
        public void sailed(Campaign campaign, int transport, int cargo, int escorts, boolean alone) {
            sailed++;
            sailedAlone += alone ? 1 : 0;
        }

        @Override
        public void landed(Campaign campaign, int unit, int tile) {
            landed++;
        }

        @Override
        public void attacked(Campaign campaign, int unit, int tile, boolean ship, boolean won) {
            attacks++;
            fromShip += ship ? 1 : 0;
        }

        @Override
        public void hunted(int player, int ship, int tile, boolean won) {
            hunts++;
            huntsWon += won ? 1 : 0;
        }

        @Override
        public void captured(Campaign campaign) {
            captured++;
        }

        @Override
        public void abandoned(Campaign campaign) {
            abandoned++;
        }
    }

    private final AiFixture fixture = new AiFixture();

    /** Три города игрока 0 с копейщиками и лучниками; у игрока 1 один город с воином в десяти клетках. */
    private World world() {
        World world = fixture.world();
        int[] own = {fixture.at(10, 10), fixture.at(14, 10), fixture.at(10, 14)};
        for (int i = 0; i < own.length; i++) {
            CityFounding.place(world, 0, own[i], 3, null, i == 0);
            UnitOrders.fortify(world, world.addUnit(SPEARMAN, 0, own[i]));
        }
        for (int i = 0; i < 4; i++) {
            UnitOrders.fortify(world, world.addUnit(ARCHER, 0, own[0]));
        }
        CityFounding.place(world, 1, fixture.at(24, 10), 2, null, true);
        UnitOrders.fortify(world, world.addUnit(WARRIOR, 1, fixture.at(24, 10)));
        return world;
    }

    @Test
    void plannerPicksReachableEnemyCityAndMustersNearest() {
        World world = world();
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0);

        assertThat(campaign).isNotNull();
        assertThat(campaign.targetTile()).isEqualTo(fixture.at(24, 10));
        assertThat(campaign.enemy()).isEqualTo(1);
        assertThat(campaign.overseas()).isFalse();
        assertThat(campaign.muster()).isEqualTo(fixture.at(14, 10));
        assertThat(campaign.need()).isPositive();
        // У игрока 1 один город — в поход он не собирается.
        assertThat(new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 1)).isNull();
    }

    @Test
    void armyAroundTheCityRaisesTheNeedAndTurnsThePlannerAway() {
        World world = world();
        TargetPlanner planner = new TargetPlanner(MilitaryAi.Weights.DEFAULT);
        int target = world.cityAt(fixture.at(24, 10));
        long alone = planner.describe(world, 0, target).need();
        // Второй город того же размера и с тем же стражем, чуть дальше.
        CityFounding.place(world, 1, fixture.at(24, 18), 2, null, false);
        UnitOrders.fortify(world, world.addUnit(WARRIOR, 1, fixture.at(24, 18)));
        assertThat(planner.plan(world, 0).targetTile()).isEqualTo(fixture.at(24, 10));

        // Лучники рядом с ближним городом: нужно больше атаки, но столица вдвое ближе всё ещё выгоднее.
        for (int i = 0; i < 3; i++) {
            world.addUnit(ARCHER, 1, fixture.at(26, 10));
        }
        assertThat(planner.describe(world, 0, target).need()).isGreaterThan(alone);
        assertThat(planner.plan(world, 0).targetTile()).isEqualTo(fixture.at(24, 10));
        // Ещё шесть — и полной группой лучших нападающих город не взять: он не цель, идут на дальний.
        for (int i = 0; i < 6; i++) {
            world.addUnit(ARCHER, 1, fixture.at(26, 10));
        }
        assertThat(planner.describe(world, 0, target).need())
                .isGreaterThan(Forces.groupCapacity(world, 0, MilitaryAi.Weights.DEFAULT.maxGroup()));
        assertThat(planner.plan(world, 0).targetTile()).isEqualTo(fixture.at(24, 18));
    }

    @Test
    void enemyFortressIsBesiegedInWavesButNoWarIsStartedForIt() {
        World world = world();
        TargetPlanner planner = new TargetPlanner(MilitaryAi.Weights.DEFAULT);
        int target = fixture.at(24, 10);
        int city = world.cityAt(target);
        for (int i = 0; i < 12; i++) {
            UnitOrders.fortify(world, world.addUnit(SPEARMAN, 1, target));
        }
        long capacity = Forces.groupCapacity(world, 0, MilitaryAi.Weights.DEFAULT.maxGroup());
        assertThat(planner.need(world, city)).isGreaterThan(capacity);

        // В мире полной группой не взять — не цель: ради неприступного города войну не начинают.
        Campaign peace = planner.plan(world, 0);
        assertThat(peace == null || peace.targetTile() != target).isTrue();

        // В войне — осада волнами: полная группа идёт на крепость, нужная атака похода — полная группа.
        DiplomacyRules.declareWar(world, 0, 1);
        Campaign war = planner.plan(world, 0);
        assertThat(war.targetTile()).isEqualTo(target);
        assertThat(war.need()).isEqualTo(capacity);
    }

    @Test
    void peacefulPlannerOnlyFightsExistingWars() {
        World world = world();
        MilitaryAi.Weights calm = new MilitaryAi.Weights(false, 3, 250, 100, 35, 550, 250, 200, 200, 3, 10, 4, 1, 2, 8, 100, 3, 4, 3, 50, 2, 6, 3, 10);
        assertThat(new TargetPlanner(calm).plan(world, 0)).isNull();
        DiplomacyRules.declareWar(world, 1, 0);
        assertThat(new TargetPlanner(calm).plan(world, 0)).isNotNull();
    }

    @Test
    void plannerDoesNotBreakDealsWithinTheirTerm() {
        fixture.diplomacy = new DiplomacyParams(20, 0, 100, 20, 30, 150, 200, 100, 150, 50, 50, 60, 75, 40);
        World world = world();
        world.diplomacy().addDeal(0, 1, new long[] {DealRules.item(DealRules.Kind.ROP, 0)});

        assertThat(new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0)).isNull();
        for (int turn = 0; turn < 20; turn++) {
            world.advanceTurn();
        }
        assertThat(new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0)).isNotNull();
    }

    @Test
    void recruiterTakesAttackersButLeavesGarrisons() {
        World world = world();
        MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE);
        int assault = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().order(unit) == UnitOrder.ASSAULT.ordinal()) {
                assault++;
                assertThat(world.units().goal(unit)).isEqualTo(fixture.at(24, 10));
            }
        }
        assertThat(assault).isPositive();
        // В каждом городе игрока 0 остался хотя бы один боец без приказа похода.
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != 0) {
                continue;
            }
            int home = 0;
            for (int unit = world.units().firstAt(world.cities().tile(city)); unit != World.NONE; unit = world.units().next(unit)) {
                home += world.units().order(unit) != UnitOrder.ASSAULT.ordinal() ? 1 : 0;
            }
            assertThat(home).isPositive();
        }
    }

    @Test
    void aiMarchesDeclaresWarAndTakesTheCity() {
        World world = world();
        Log log = new Log();
        fixture.play(world, 25, new SplittableRandom(7), log);

        assertThat(log.planned).isNotEmpty();
        assertThat(log.launched).isPositive();
        assertThat(log.attacks).isPositive();
        assertThat(log.captured).isEqualTo(1);
        assertThat(world.cities().owner(world.cityAt(fixture.at(24, 10)))).isZero();
        // Город был у игрока 1 единственным: он выбыл, и война с ним кончилась вместе с ним (VictoryRules.defeat).
        assertThat(world.victory().playerDefeated(1)).isTrue();
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
    }

    @Test
    void stuckCampaignGivesWayToABetterTarget() {
        World world = world();
        CityFounding.place(world, 1, fixture.at(24, 18), 2, null, false);
        UnitOrders.fortify(world, world.addUnit(WARRIOR, 1, fixture.at(24, 18)));
        Log log = new Log();
        MilitaryAi.DEFAULT.prepare(world, 0, log);
        TargetPlanner planner = new TargetPlanner(MilitaryAi.Weights.DEFAULT);
        assertThat(planner.current(world, 0).targetTile()).isEqualTo(fixture.at(24, 10));

        // Пара ходов без продвижения — столица всё ещё ценнее: замысел держится.
        world.advanceTurn();
        world.advanceTurn();
        MilitaryAi.DEFAULT.prepare(world, 0, log);
        assertThat(log.abandoned).isZero();
        assertThat(planner.current(world, 0).targetTile()).isEqualTo(fixture.at(24, 10));

        // Тридцать ходов никто не пришёл и не выступил: ценность замысла погасла, и войска идут на другой город.
        for (int i = 0; i < 30; i++) {
            world.advanceTurn();
        }
        MilitaryAi.DEFAULT.prepare(world, 0, log);
        assertThat(log.abandoned).isEqualTo(1);
        assertThat(log.planned.get(log.planned.size() - 1).targetTile()).isEqualTo(fixture.at(24, 18));
        assertThat(planner.current(world, 0).targetTile()).isEqualTo(fixture.at(24, 18));
    }

    @Test
    void groupCapacityFillsEachSlotWithOwnFighterOrTheBestBuildable() {
        // Герой сильнее всего, что строят города; остальные места — лучшим строящимся типом (лучник, 2 × 3).
        List<UnitDef> units = new ArrayList<>(AiFixture.UNITS);
        int hero = units.size();
        units.add(new UnitDef("hero", 0, 10, 1, 1, 3, Set.of(), List.of(), List.of()));
        fixture.units = units;
        World world = world();
        world.addUnit(hero, 0, fixture.at(10, 10));
        world.addUnit(WARRIOR, 0, fixture.at(10, 10));

        assertThat(Forces.groupCapacity(world, 0, 3)).isEqualTo(30 + 6 + 6);
    }

    @Test
    void groupKeepsItsTargetWhenItGrowsStronger() {
        assertThat(outgrownCampaign(true, 0)).isZero();
        assertThat(outgrownCampaign(true, 40)).isZero();
        // Не выступившая тоже ждёт — до конца терпения; потом цель, которую полной группой не взять, бросается и без
        // замены, а не держит войска всю партию.
        assertThat(outgrownCampaign(false, 0)).isZero();
        assertThat(outgrownCampaign(false, 40)).isEqualTo(1);
    }

    /**
     * Полная группа лучников идёт на столицу игрока 1, а в той — пятеро копейщиков: нужная атака больше, чем соберёт
     * любая полная группа, но группа не обескровлена (сил больше {@code abortPercent}). Сколько замыслов брошено за ход
     * через {@code idle} ходов без смены приказов.
     */
    private int outgrownCampaign(boolean launched, int idle) {
        World world = world();
        int target = fixture.at(24, 10);
        for (int i = 0; i < 5; i++) {
            UnitOrders.fortify(world, world.addUnit(SPEARMAN, 1, target));
        }
        int at = fixture.at(18, 10);
        for (int i = 0; i < MilitaryAi.Weights.DEFAULT.maxGroup(); i++) {
            Forces.enlist(world, world.addUnit(ARCHER, 0, at), UnitOrder.ASSAULT, target,
                    launched ? Forces.UNDER_WAY : Forces.GATHERING);
        }
        if (launched) {
            // Выступая, группа объявляет войну; выступившая в мире бросается (город перешёл к тому, с кем мир).
            DiplomacyRules.declareWar(world, 0, 1);
        }
        TargetPlanner planner = new TargetPlanner(MilitaryAi.Weights.DEFAULT);
        Campaign campaign = planner.describe(world, 0, world.cityAt(target));
        long capacity = Forces.groupCapacity(world, 0, MilitaryAi.Weights.DEFAULT.maxGroup());
        assertThat(planner.need(world, world.cityAt(target))).isGreaterThan(capacity);
        // В войне поход — волна осады: нужная атака не больше полной группы; в мире — вся.
        assertThat(campaign.need()).isEqualTo(launched ? capacity : planner.need(world, world.cityAt(target)));
        assertThat(Forces.power(world, 0, target) * 100)
                .isGreaterThanOrEqualTo(campaign.need() * MilitaryAi.Weights.DEFAULT.abortPercent());
        for (int i = 0; i < idle; i++) {
            world.advanceTurn();
        }
        Log log = new Log();
        MilitaryAi.DEFAULT.prepare(world, 0, log);
        return log.abandoned;
    }

    @Test
    void groupThatCannotWearTheDefendersWaitsForAStrongerFighter() {
        // Пикинёр держит секироносца без шансов, рыцарь его бьёт.
        List<UnitDef> units = new ArrayList<>(AiFixture.UNITS);
        int axeman = units.size();
        units.add(new UnitDef("axeman", 30, 3, 1, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of(), List.of()));
        int pikeman = units.size();
        units.add(new UnitDef("pikeman", 30, 1, 5, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of(), List.of()));
        int knight = units.size();
        units.add(new UnitDef("knight", 40, 12, 2, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of(), List.of()));
        fixture.units = units;
        World world = world();
        int target = fixture.at(24, 10);
        UnitOrders.fortify(world, world.addUnit(pikeman, 1, target));
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).describe(world, 0, world.cityAt(target));
        int wear = MilitaryAi.Weights.DEFAULT.wearPermille();
        assertThat(Forces.wears(world, world.unitTypes().get(axeman), target, wear)).isFalse();
        assertThat(Forces.wears(world, world.unitTypes().get(knight), target, wear)).isTrue();
        // Секироносцев в месте сбора по сумме сил хватает, но ни у одного нет шанса даже измотать пикинёров.
        int[] axemen = new int[8];
        for (int i = 0; i < axemen.length; i++) {
            axemen[i] = world.addUnit(axeman, 0, campaign.muster());
            UnitOrders.fortify(world, axemen[i]);
        }
        long ready = 0;
        for (int unit : axemen) {
            ready += CombatRules.attackPower(world, unit);
        }
        assertThat(ready).isGreaterThanOrEqualTo(campaign.need());
        ForceRecruiter recruiter = new ForceRecruiter(MilitaryAi.Weights.DEFAULT);
        recruiter.recruit(world, campaign);
        assertThat(Forces.power(world, 0, target)).isGreaterThanOrEqualTo(campaign.need());
        assertThat(Forces.groupWears(world, 0, target, wear)).isFalse();
        // Производство просит бойца посильнее, а группа не выступает.
        assertThat(recruiter.demand(world, campaign).attackers()).isPositive();
        Log log = new Log();
        new StackAssault(MilitaryAi.Weights.DEFAULT).command(world, campaign, new Pathfinder(fixture.grid),
                new Pathfinder(fixture.grid).newScratch(), new SplittableRandom(1), log);
        assertThat(log.launched).isZero();
        // Появился рыцарь, который может: он идёт в группу.
        int fighter = world.addUnit(knight, 0, fixture.at(14, 10));
        recruiter.recruit(world, campaign);
        assertThat(world.units().goal(fighter)).isEqualTo(target);
        assertThat(Forces.groupWears(world, 0, target, wear)).isTrue();
    }

    @Test
    void groupAtTheWallsWaitsForHelpButWearsTheDefendersWithoutIt() {
        // Со свежей подмогой в месте сбора лучники у стен ждут её.
        Log waiting = new Log();
        siegeOfSpearmen(waiting, true);
        assertThat(waiting.attacks).isZero();
        assertThat(waiting.abandoned).isZero();
        // Подмоги нет: шанс ниже штурмового, перевеса нет, но ждать нечего — бьют, чтобы измотать защитников.
        Log alone = new Log();
        siegeOfSpearmen(alone, false);
        assertThat(alone.attacks).isPositive();
    }

    /** Два лучника у стен города с копейщиком; война объявлена; ход группы. */
    private void siegeOfSpearmen(Log log, boolean help) {
        World world = world();
        int target = fixture.at(24, 10);
        UnitOrders.fortify(world, world.addUnit(SPEARMAN, 1, target));
        DiplomacyRules.declareWar(world, 0, 1);
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).describe(world, 0, world.cityAt(target));
        for (int i = 0; i < 2; i++) {
            int archer = world.addUnit(ARCHER, 0, fixture.at(23, 11));
            Forces.enlist(world, archer, UnitOrder.ASSAULT, target, Forces.UNDER_WAY);
        }
        double chance = CombatRules.odds(world, world.unitTypes().get(ARCHER), target) * 1000;
        assertThat(chance).isBetween((double) MilitaryAi.Weights.DEFAULT.wearPermille(),
                (double) MilitaryAi.Weights.DEFAULT.attackPermille());
        if (help) {
            int fresh = world.addUnit(ARCHER, 0, campaign.muster());
            Forces.enlist(world, fresh, UnitOrder.ASSAULT, target, Forces.GATHERING);
        }
        Pathfinder pathfinder = new Pathfinder(fixture.grid);
        new StackAssault(MilitaryAi.Weights.DEFAULT).command(world, campaign, pathfinder, pathfinder.newScratch(),
                new SplittableRandom(3), log);
    }

    /** Вражеские рабочие стоят стеной поперёк перешейка: выступившая группа берёт одного в плен и проходит. */
    @Test
    void marchingGroupBreaksThroughAChainOfWorkers() {
        World world = fixture.world();
        int wall = 16;
        for (int y = 0; y < world.map().grid().height(); y += 1) {
            int tile = world.map().grid().indexOf(wall + (y & 1), y);
            if (tile != dev.game4x.core.grid.GridTopology.NO_TILE) {
                world.addUnit(AiFixture.WORKER, 1, tile);
            }
        }
        CityFounding.place(world, 0, fixture.at(10, 10), 3, null, true);
        CityFounding.place(world, 1, fixture.at(22, 10), 1, null, true);
        DiplomacyRules.declareWar(world, 0, 1);
        int group = world.addUnit(ARCHER, 0, fixture.at(14, 10));
        Forces.enlist(world, group, UnitOrder.ASSAULT, fixture.at(22, 10), Forces.UNDER_WAY);
        MilitaryAi ai = MilitaryAi.DEFAULT;
        Pathfinder pathfinder = new Pathfinder(world.map().grid());
        Pathfinder.Scratch scratch = pathfinder.newScratch();
        for (int turn = 0; turn < 12 && world.units().exists(group) && world.units().tile(group) != fixture.at(22, 10); turn++) {
            ai.command(world, 0, pathfinder, scratch, new SplittableRandom(1), MilitaryTrace.NONE);
            UnitTurn.endTurn(world, pathfinder, scratch);
            if (world.units().order(group) != UnitOrder.ASSAULT.ordinal()) {
                break;
            }
        }
        assertThat(world.map().grid().x(world.units().tile(group))).isGreaterThan(wall + 1);
    }

    @Test
    void campaignTurnsFollowTheRealPath() {
        World world = world();
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0);
        // От места сбора (14,10) до соседки города (24,10) и в него — шагами лучника (одно очко движения).
        int steps = fixture.grid.distance(fixture.at(14, 10), fixture.at(24, 10));
        assertThat(campaign.steps()).isEqualTo(steps);
        assertThat(campaign.turns()).isEqualTo(steps);
    }

    @Test
    void withoutRandomTheAiStaysPeaceful() {
        World world = world();
        fixture.play(world, 10);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(world.cities().owner(world.cityAt(fixture.at(24, 10)))).isEqualTo(1);
    }
}
