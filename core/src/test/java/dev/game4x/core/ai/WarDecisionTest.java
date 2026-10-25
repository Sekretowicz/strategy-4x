package dev.game4x.core.ai;

import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyFixture;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Решение о новой войне: сначала расселение, потом кубик по тесноте, силам и обидам. */
class WarDecisionTest {

    /** Кубик выпадает всегда: шанс — миллион миллионных на цель, без тесноты и сил. */
    private static final WarDecision.Weights CERTAIN = new WarDecision.Weights(true, 1_000_000, 0, 0, 100, 100, 0);

    @Test
    void noWarWhileThereIsLandToSettle() {
        AiFixture fixture = new AiFixture();
        World world = fixture.world();
        CityRules.place(world, 0, fixture.at(10, 10), 1, "Home", true);
        CityRules.place(world, 1, fixture.at(30, 10), 1, "Neighbour", true);
        world.setContact(0, 1);

        assertThat(WarDecision.freeLand(world, 0)).isTrue();
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(World.NONE);
        // Без кубика (так ходят тесты замыслов) — война с любым.
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), WarDecision.Weights.NO_DICE))
                .isEqualTo(WarPlanner.ANY_RIVAL);
    }

    @Test
    void landIsNotFreeForThoseWhoCannotFoundCities() {
        // В правилах заготовки дипломатии поселенца нет, как в сценарии «Napoleonic Europe».
        World world = new DiplomacyFixture().acquainted();

        assertThat(WarDecision.freeLand(world, 0)).isFalse();
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(1);
    }

    @Test
    void landTooCloseOrAcrossTheWaterIsNotFree() {
        AiFixture fixture = new AiFixture();
        // Море, а в нём островок города (клетка и соседи — к ним город не поставить) и большой остров неподалёку.
        java.util.Arrays.fill(fixture.ground, AiFixture.COAST);
        int home = fixture.at(20, 20);
        fixture.ground[home] = AiFixture.GRASSLAND;
        int[] near = new int[9];
        int count = fixture.grid.area(home, 1, near);
        for (int i = 0; i < count; i++) {
            fixture.ground[near[i]] = AiFixture.GRASSLAND;
        }
        int[] island = new int[25];
        count = fixture.grid.area(fixture.at(30, 20), 2, island);
        for (int i = 0; i < count; i++) {
            fixture.ground[island[i]] = AiFixture.GRASSLAND;
        }
        World world = fixture.world();
        CityRules.place(world, 0, home, 1, "Home", true);
        assertThat(fixture.grid.distance(home, fixture.at(30, 20)))
                .isLessThanOrEqualTo(ProductionPlanner.Weights.DEFAULT.settleRadius());

        assertThat(WarDecision.freeSites(world, 0, Integer.MAX_VALUE)).isZero();
        assertThat(WarDecision.freeLand(world, 0)).isFalse();
    }

    @Test
    void noSecondWarAndNoWarAgainstPartners() {
        World world = new DiplomacyFixture().acquainted();
        DiplomacyRules.declareWar(world, 0, 2);

        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(World.NONE);
        DiplomacyRules.makePeace(world, 0, 2);
        assertThat(DealRules.sign(world, 0, 1,
                new long[] {DealRules.item(DealRules.Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)}))
                .isEqualTo(DealRules.Offer.OK);
        // С партнёром по сделке, не отслужившей срок, войны не начинают.
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(2);
    }

    @Test
    void strongerTargetIsLessLikelyAndCrampedPlayerMoreLikely() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        World world = fixture.acquainted();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(8, 30));
        for (int i = 0; i < 4; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        }
        MilitaryPower power = new MilitaryPower(world, 100, 100);
        WarDecision.Weights weights = WarDecision.Weights.DEFAULT;

        long weak = WarDecision.chance(world, 0, 2, power, 1000, weights);
        long strong = WarDecision.chance(world, 0, 1, power, 1000, weights);
        assertThat(strong).isPositive().isLessThan(weak);
        // Вдвое против вдвое сильнейшего: квадрат отношения сил — четверть шанса против равного.
        assertThat(strong).isEqualTo(weights.chancePerMillion() / 4);
        // Тесноты нет — нет и войны; половина тесноты — четверть шанса.
        assertThat(WarDecision.chance(world, 0, 2, power, 0, weights)).isZero();
        assertThat(WarDecision.chance(world, 0, 2, power, 500, weights)).isEqualTo(weak / 4);
    }
}
