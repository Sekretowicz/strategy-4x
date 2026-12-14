package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.diplomacy.AttitudeRules.Level;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Отношение: обиды за войну, срыв сделки и шпионаж, их спад и ярлыки. Числа — {@link DiplomacyFixture#ATTITUDE}. */
class AttitudeRulesTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    /** Все знакомы, у всех посольства друг у друга и технологии всех соглашений. */
    private World diplomats() {
        fixture.players = 4;
        World world = fixture.acquainted();
        for (int player = 0; player < 4; player++) {
            world.players().learn(player, DiplomacyFixture.NATIONALISM);
            world.players().learn(player, DiplomacyFixture.MAP_MAKING);
            for (int other = 0; other < 4; other++) {
                if (other != player) {
                    world.diplomacy().setEmbassy(player, other);
                }
            }
        }
        return world;
    }

    private static void turns(World world, int count) {
        for (int turn = 0; turn < count; turn++) {
            AttitudeRules.endTurn(world);
        }
    }

    @Test
    void aggressorIsResentedWhileTheWarLastsAndForgivenAfterPeace() {
        World world = fixture.acquainted();
        assertThat(AttitudeRules.level(world, 1, 0)).isEqualTo(Level.CAUTIOUS);

        DiplomacyRules.declareWar(world, 0, 1);

        assertThat(AttitudeRules.attitude(world, 1, 0)).isEqualTo(-8);
        assertThat(AttitudeRules.level(world, 1, 0)).isEqualTo(Level.ANNOYED);
        // Агрессор на жертву не в обиде.
        assertThat(AttitudeRules.attitude(world, 0, 1)).isZero();
        turns(world, 50);
        assertThat(AttitudeRules.attitude(world, 1, 0)).isEqualTo(-8);

        DiplomacyRules.makePeace(world, 0, 1);
        turns(world, 10);
        assertThat(AttitudeRules.score(world, 1, 0)).isEqualTo(-400);
        turns(world, 10);
        assertThat(AttitudeRules.score(world, 1, 0)).isZero();
        assertThat(AttitudeRules.level(world, 1, 0)).isEqualTo(Level.CAUTIOUS);
    }

    @Test
    void breakingPeaceEarlyAddsUpToFurious() {
        World world = fixture.acquainted();
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)});

        DiplomacyRules.declareWar(world, 0, 1);

        // Война и срыв сделки до срока: 8 + 4.
        assertThat(AttitudeRules.attitude(world, 1, 0)).isEqualTo(-12);
        assertThat(AttitudeRules.level(world, 1, 0)).isEqualTo(Level.FURIOUS);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isTrue();
    }

    @Test
    void protectorJoiningTheWarIsNoAggressor() {
        World world = diplomats();
        DealRules.sign(world, 1, 2, new long[] {DealRules.item(Kind.MPP, 1)});

        DiplomacyRules.declareWar(world, 0, 1);

        assertThat(DiplomacyRules.atWar(world, 2, 0)).isTrue();
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.WAR)).isEqualTo(800);
        // Партнёр, вступившийся за жертву, — не агрессор; на напавшего он тоже не в обиде: войну объявил он сам.
        assertThat(AttitudeRules.grievance(world, 0, 2, Grievance.WAR)).isZero();
        assertThat(AttitudeRules.grievance(world, 2, 0, Grievance.WAR)).isZero();
    }

    @Test
    void alliesDeclaringWarAtSigningAreAggressors() {
        World world = diplomats();
        DiplomacyRules.declareWar(world, 1, 2);

        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.ALLIANCE, 0, 2, 0)});

        assertThat(AttitudeRules.grievance(world, 2, 0, Grievance.WAR)).isEqualTo(800);
        // Второй союзник уже воевал: новой обиды нет.
        assertThat(AttitudeRules.grievance(world, 2, 1, Grievance.WAR)).isEqualTo(800);
    }

    @Test
    void brokenDealFadesAndRepeatsStackUpToTheCap() {
        World world = fixture.acquainted();
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)});
        DealRules.cancel(world, DealRules.find(world, 0, 1, Kind.GOLD_PER_TURN, DealRules.NO_ARG), 0);

        assertThat(world.diplomacy().brokeDeal(0, 1)).isTrue();
        assertThat(AttitudeRules.attitude(world, 1, 0)).isEqualTo(-4);
        turns(world, 19);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isTrue();
        assertThat(AttitudeRules.attitude(world, 1, 0)).isZero();
        turns(world, 1);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();

        for (int time = 0; time < 5; time++) {
            AttitudeRules.offend(world, 1, 0, Grievance.BROKEN_DEAL);
        }
        assertThat(AttitudeRules.attitude(world, 1, 0)).isEqualTo(-12);
        // Повтор продлевает обиду: предел в три случая сходит за три срока.
        turns(world, 59);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isTrue();
        turns(world, 1);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();
    }

    @Test
    void caughtSpyFades() {
        World world = fixture.acquainted();

        AttitudeRules.offend(world, 1, 0, Grievance.CAUGHT_SPYING);

        assertThat(world.diplomacy().caughtSpying(0, 1)).isTrue();
        assertThat(world.diplomacy().caughtSpying(1, 0)).isFalse();
        turns(world, 20);
        assertThat(world.diplomacy().caughtSpying(0, 1)).isFalse();
    }

    @Test
    void endOfTurnDecaysGrievances() {
        World world = fixture.acquainted();
        AttitudeRules.offend(world, 1, 0, Grievance.CAUGHT_SPYING);

        UnitRules.endTurn(world);

        assertThat(AttitudeRules.score(world, 1, 0)).isEqualTo(-380);
    }

    @Test
    void withoutAttitudeNumbersNobodyTakesOffence() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withAttitude(AttitudeParams.NONE);
        World world = fixture.acquainted();

        DiplomacyRules.declareWar(world, 0, 1);
        AttitudeRules.offend(world, 1, 0, Grievance.CAUGHT_SPYING);

        assertThat(AttitudeRules.score(world, 1, 0)).isZero();
        // Себя и варваров обида не касается.
        AttitudeRules.offend(world, 1, 1, Grievance.WAR);
        AttitudeRules.offend(world, world.barbarianPlayer(), 1, Grievance.WAR);
        assertThat(AttitudeRules.score(world, 1, 1)).isZero();
    }

    @Test
    void snapshotShowsAttitudeAndLevel() {
        World world = fixture.acquainted();
        DiplomacyRules.declareWar(world, 0, 1);

        MapSnapshot snapshot = MapSnapshot.of(world);

        assertThat(snapshot.diplomacy().attitude(1, 0)).isEqualTo(-8);
        assertThat(snapshot.diplomacy().attitudeLevel(1, 0)).isEqualTo(Level.ANNOYED);
        assertThat(snapshot.diplomacy().attitude(0, 1)).isZero();
        assertThat(snapshot.diplomacy().attitudeLevel(0, 0)).isEqualTo(Level.CAUTIOUS);
    }

    @Test
    void standardNumbersLoad() {
        AttitudeParams standard = AttitudeParams.standard();
        assertThat(standard.war().points()).isPositive();
        assertThat(standard.grudge(Grievance.BROKEN_DEAL)).isSameAs(standard.brokenDeal());
    }
}
