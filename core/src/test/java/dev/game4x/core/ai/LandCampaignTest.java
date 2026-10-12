package dev.game4x.core.ai;

import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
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
            CityRules.place(world, 0, own[i], 3, null, i == 0);
            UnitRules.fortify(world, world.addUnit(SPEARMAN, 0, own[i]));
        }
        for (int i = 0; i < 4; i++) {
            UnitRules.fortify(world, world.addUnit(ARCHER, 0, own[0]));
        }
        CityRules.place(world, 1, fixture.at(24, 10), 2, null, true);
        UnitRules.fortify(world, world.addUnit(WARRIOR, 1, fixture.at(24, 10)));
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
        CityRules.place(world, 1, fixture.at(24, 18), 2, null, false);
        UnitRules.fortify(world, world.addUnit(WARRIOR, 1, fixture.at(24, 18)));
        assertThat(planner.plan(world, 0).targetTile()).isEqualTo(fixture.at(24, 10));

        // Лучники рядом с ближним городом: нужно больше атаки, но столица вдвое ближе всё ещё выгоднее.
        for (int i = 0; i < 3; i++) {
            world.addUnit(ARCHER, 1, fixture.at(26, 10));
        }
        assertThat(planner.describe(world, 0, target).need()).isGreaterThan(alone);
        assertThat(planner.plan(world, 0).targetTile()).isEqualTo(fixture.at(24, 10));
        // Ещё три — и полной группой лучших нападающих город не взять: он не цель, идут на дальний.
        for (int i = 0; i < 3; i++) {
            world.addUnit(ARCHER, 1, fixture.at(26, 10));
        }
        assertThat(planner.describe(world, 0, target)).isNull();
        assertThat(planner.plan(world, 0).targetTile()).isEqualTo(fixture.at(24, 18));
    }

    @Test
    void peacefulPlannerOnlyFightsExistingWars() {
        World world = world();
        MilitaryAi.Weights calm = new MilitaryAi.Weights(false, 3, 250, 100, 35, 550, 250, 200, 200, 3, 10, 4, 1, 2, 8, 100, 3, 4, 3, 50, 2, 6, 3);
        assertThat(new TargetPlanner(calm).plan(world, 0)).isNull();
        DiplomacyRules.declareWar(world, 1, 0);
        assertThat(new TargetPlanner(calm).plan(world, 0)).isNotNull();
    }

    @Test
    void plannerDoesNotBreakDealsWithinTheirTerm() {
        fixture.diplomacy = new DiplomacyParams(20, 0, 100, 20, 30, 150, 200, 100, 150, 50, 50, 60, 75, 40);
        World world = world();
        world.addDeal(0, 1, new long[] {DealRules.item(DealRules.Kind.ROP, 0)});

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
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOrder(unit) == UnitOrder.ASSAULT.ordinal()) {
                assault++;
                assertThat(world.unitGoal(unit)).isEqualTo(fixture.at(24, 10));
            }
        }
        assertThat(assault).isPositive();
        // В каждом городе игрока 0 остался хотя бы один боец без приказа похода.
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != 0) {
                continue;
            }
            int home = 0;
            for (int unit = world.firstUnitAt(world.cityTile(city)); unit != World.NONE; unit = world.nextUnit(unit)) {
                home += world.unitOrder(unit) != UnitOrder.ASSAULT.ordinal() ? 1 : 0;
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
        assertThat(world.cityOwner(world.cityAt(fixture.at(24, 10)))).isZero();
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }

    @Test
    void withoutRandomTheAiStaysPeaceful() {
        World world = world();
        fixture.play(world, 10);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(world.cityOwner(world.cityAt(fixture.at(24, 10)))).isEqualTo(1);
    }
}
