package dev.game4x.core.diplomacy;

import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Соглашения: мирный договор, право прохода, пакт о взаимной защите, военный союз. */
class AgreementTest {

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

    @Test
    void agreementsNeedEmbassyAndTech() {
        World world = fixture.acquainted();
        long passage = DealRules.item(Kind.ROP, 0);
        long protection = DealRules.item(Kind.MPP, 0);

        assertThat(DealRules.canOffer(world, 0, 1, passage)).isEqualTo(Offer.NO_TECH);
        world.players().learn(0, DiplomacyFixture.MAP_MAKING);
        assertThat(DealRules.canOffer(world, 0, 1, passage)).isEqualTo(Offer.NO_TECH);
        world.players().learn(1, DiplomacyFixture.MAP_MAKING);
        assertThat(DealRules.canOffer(world, 0, 1, passage)).isEqualTo(Offer.NO_EMBASSY);
        world.diplomacy().setEmbassy(1, 0);
        assertThat(DealRules.canOffer(world, 0, 1, passage)).isEqualTo(Offer.OK);
        assertThat(DealRules.canOffer(world, 0, 1, protection)).isEqualTo(Offer.NO_TECH);
        // Письменность у всех: союз доступен.
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.ALLIANCE, 0, 2, 0))).isEqualTo(Offer.OK);
    }

    @Test
    void rightOfPassageIsAFlag() {
        World world = diplomats();
        assertThat(DiplomacyRules.rightOfPassage(world, 0, 1)).isFalse();

        assertThat(DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.ROP, 0)})).isEqualTo(Offer.OK);

        assertThat(DiplomacyRules.rightOfPassage(world, 1, 0)).isTrue();
        assertThat(DiplomacyRules.rightOfPassage(world, 0, 2)).isFalse();
        // Соглашение общее: кто бы из двоих его ни «давал», второе такое же — уже есть.
        assertThat(DealRules.canOffer(world, 1, 0, DealRules.item(Kind.ROP, 1))).isEqualTo(Offer.ALREADY);
        assertThat(DealRules.canSign(world, 0, 1, new long[] {DealRules.item(Kind.MPP, 0),
                DealRules.item(Kind.MPP, 1)})).isEqualTo(Offer.DUPLICATE);
    }

    @Test
    void peaceTreatyEndsWarAndBreakingItEarlyIsRemembered() {
        World world = diplomats();
        DiplomacyRules.declareWar(world, 0, 1);

        assertThat(DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.PEACE, 0)})).isEqualTo(Offer.OK);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.PEACE, 0))).isEqualTo(Offer.NOT_AT_WAR);

        DiplomacyRules.declareWar(world, 1, 0);

        assertThat(DealRules.find(world, 0, 1, Kind.PEACE, DealRules.NO_ARG)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(1, 0)).isTrue();
    }

    @Test
    void mutualProtectionBringsPartnerIntoWar() {
        World world = diplomats();
        DealRules.sign(world, 1, 2, new long[] {DealRules.item(Kind.MPP, 1)});
        DealRules.sign(world, 0, 2, new long[] {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)});
        assertThat(DiplomacyRules.mutualProtection(world, 2, 1)).isTrue();

        DiplomacyRules.declareWar(world, 0, 1);

        assertThat(DiplomacyRules.atWar(world, 2, 0)).isTrue();
        // Партнёр не виноват в порванных этим сделках с напавшим.
        assertThat(DealRules.find(world, 0, 2, Kind.GOLD_PER_TURN, DealRules.NO_ARG)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(2, 0)).isFalse();
        // Объявление партнёра дальше по цепочке не идёт.
        assertThat(DiplomacyRules.atWar(world, 3, 0)).isFalse();
        assertThat(DiplomacyRules.atWar(world, 3, 2)).isFalse();
    }

    @Test
    void attackOnProtectedPlayerTriggersThePact() {
        World world = diplomats();
        DealRules.sign(world, 1, 2, new long[] {DealRules.item(Kind.MPP, 1)});
        int archer = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(21, 21));

        assertThat(CombatRules.attack(world, archer, fixture.at(21, 21), new SplittableRandom(3)))
                .isEqualTo(CombatRules.Attack.OK);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
        assertThat(DiplomacyRules.atWar(world, 0, 2)).isTrue();
    }

    @Test
    void allianceDeclaresWarOnTheTarget() {
        World world = diplomats();
        DiplomacyRules.declareWar(world, 1, 2);
        long alliance = DealRules.item(Kind.ALLIANCE, 0, 2, 0);

        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.ALLIANCE, 0, 1, 0)))
                .isEqualTo(Offer.BAD_TARGET);
        assertThat(DealRules.sign(world, 0, 1, new long[] {alliance})).isEqualTo(Offer.OK);

        assertThat(DiplomacyRules.atWar(world, 0, 2)).isTrue();
        assertThat(DiplomacyRules.allied(world, 1, 0, 2)).isTrue();
        assertThat(DealRules.canOffer(world, 1, 0, DealRules.item(Kind.ALLIANCE, 1, 2, 0))).isEqualTo(Offer.ALREADY);
    }

    @Test
    void noAllianceAgainstOwnProtector() {
        World world = diplomats();
        DealRules.sign(world, 1, 2, new long[] {DealRules.item(Kind.MPP, 1)});

        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.ALLIANCE, 0, 2, 0)))
                .isEqualTo(Offer.BAD_TARGET);
    }

    @Test
    void earlyPeaceWithTheTargetBreaksTheAlliance() {
        World world = diplomats();
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.ALLIANCE, 0, 2, 0)});
        int alliance = DealRules.find(world, 0, 1, Kind.ALLIANCE, 2);
        assertThat(alliance).isNotEqualTo(World.NONE);

        assertThat(DealRules.sign(world, 2, 1, new long[] {DealRules.item(Kind.PEACE, 2)})).isEqualTo(Offer.OK);

        assertThat(DealRules.find(world, 0, 1, Kind.ALLIANCE, 2)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(1, 0)).isTrue();
        assertThat(DiplomacyRules.atWar(world, 0, 2)).isTrue();
    }

    @Test
    void peaceAfterTheTermEndsTheAllianceQuietly() {
        World world = diplomats();
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.ALLIANCE, 0, 2, 0)});
        for (int turn = 0; turn < 20; turn++) {
            world.advanceTurn();
        }

        DiplomacyRules.makePeace(world, 0, 2);

        assertThat(DealRules.find(world, 0, 1, Kind.ALLIANCE, 2)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();
    }
}
