package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.AttitudeParams.Favor;
import dev.game4x.core.data.AttitudeParams.Gift;
import dev.game4x.core.data.AttitudeParams.Goodwill;
import dev.game4x.core.data.AttitudeParams.Grudge;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Расположение: обмен, подарки (золото весит вдвое меньше, технология — в полтора раза больше), ресурс по
 * действующей сделке, общий предел, спад и потеря при нападении. Числа — как в {@code data/rules/attitude.json}.
 */
class GoodwillTest {

    private static final Goodwill GOODWILL = new Goodwill(new Grudge(1, 20, 1), new Gift(10, 10, 30, 50, 150), 5, 12);

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    private World world() {
        AttitudeParams base = DiplomacyFixture.ATTITUDE;
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withAttitude(new AttitudeParams(base.war(), base.brokenDeal(),
                base.caughtSpying(), base.razedCity(), base.levels(), base.peaceReliefPercent(), GOODWILL));
        return fixture.acquainted();
    }

    private static long gold(int giver, int amount) {
        return DealRules.item(Kind.GOLD, giver, DealRules.NO_ARG, amount);
    }

    @Test
    void goldGiftCountsHalfAndStopsAtTheCap() {
        World world = world();

        assertThat(DealRules.sign(world, 0, 1, new long[] {gold(0, 100)})).isEqualTo(Offer.OK);
        // 100 золотых весят 50: пять очков у получателя, у дарителя — ничего.
        assertThat(AttitudeRules.score(world, 1, 0)).isEqualTo(500);
        assertThat(AttitudeRules.score(world, 0, 1)).isZero();

        DealRules.sign(world, 0, 1, new long[] {gold(0, 400)});
        assertThat(AttitudeRules.favor(world, 1, 0, Favor.GIFT)).isEqualTo(1000);

        // Предел подарков сходит за 30 ходов.
        for (int turn = 0; turn < 30; turn++) {
            AttitudeRules.endTurn(world);
        }
        assertThat(AttitudeRules.score(world, 1, 0)).isZero();
    }

    @Test
    void techGiftWeighsMoreThanGoldOfTheSameWorth() {
        World world = world();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);
        world.players().learn(0, DiplomacyFixture.BRONZE);
        long worth = DealRules.tribute(world, 0, 1, new long[] {tech});

        assertThat(DealRules.sign(world, 0, 1, new long[] {tech})).isEqualTo(Offer.OK);
        assertThat(DealRules.sign(world, 0, 2, new long[] {gold(0, (int) worth)})).isEqualTo(Offer.OK);

        assertThat(AttitudeRules.favor(world, 1, 0, Favor.GIFT)).isEqualTo(Math.min(1000, worth * 150 / 100 * 10));
        assertThat(AttitudeRules.favor(world, 2, 0, Favor.GIFT)).isEqualTo(Math.min(1000, worth * 50 / 100 * 10));
        assertThat(AttitudeRules.favor(world, 1, 0, Favor.GIFT))
                .isGreaterThan(AttitudeRules.favor(world, 2, 0, Favor.GIFT));
    }

    @Test
    void exchangePleasesBothOnceAndFades() {
        World world = world();
        long[] exchange = {gold(0, 10), gold(1, 10)};

        DealRules.sign(world, 0, 1, exchange);
        DealRules.sign(world, 0, 1, exchange);

        // Обмен не копится и подарком не считается.
        assertThat(AttitudeRules.score(world, 0, 1)).isEqualTo(100);
        assertThat(AttitudeRules.score(world, 1, 0)).isEqualTo(100);
        assertThat(AttitudeRules.favor(world, 1, 0, Favor.GIFT)).isZero();
        for (int turn = 0; turn < 20; turn++) {
            AttitudeRules.endTurn(world);
        }
        assertThat(AttitudeRules.score(world, 1, 0)).isZero();
    }

    @Test
    void resourceDealPleasesTheTakerWhileItLasts() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        World world = world();
        for (int x = 10; x <= 28; x += 2) {
            DiplomacyFixture.road(world, fixture.at(x, 8));
        }
        long wine = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0);

        assertThat(DealRules.sign(world, 0, 1, new long[] {wine, gold(1, 10)})).isEqualTo(Offer.OK);
        for (int turn = 0; turn < 25; turn++) {
            AttitudeRules.endTurn(world);
        }
        // Обмен сошёл, ресурс держит расположение, пока сделка жива.
        assertThat(AttitudeRules.score(world, 1, 0)).isEqualTo(500);
        assertThat(AttitudeRules.score(world, 0, 1)).isZero();

        DealRules.cancel(world, DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.WINE), 0);
        assertThat(AttitudeRules.goodwill(world, 1, 0)).isZero();
    }

    @Test
    void goodwillIsCappedAndLostToTheAggressor() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        World world = world();
        for (int x = 10; x <= 28; x += 2) {
            DiplomacyFixture.road(world, fixture.at(x, 8));
        }
        DealRules.sign(world, 0, 1, new long[] {gold(0, 500)});
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0),
                gold(1, 10)});

        // 10 за подарок + 5 за ресурс + 1 за обмен — но не выше 12.
        assertThat(AttitudeRules.goodwill(world, 1, 0)).isEqualTo(1200);

        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(AttitudeRules.goodwill(world, 1, 0)).isZero();
    }
}
