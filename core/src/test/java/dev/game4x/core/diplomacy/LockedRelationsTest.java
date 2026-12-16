package dev.game4x.core.diplomacy;

import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Фиксированные союзы сценария: отношения пары, которые нельзя изменить. */
class LockedRelationsTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void lockedWarCannotEndInPeace() {
        World world = fixture.acquainted();
        DiplomacyRules.lock(world, 0, 1, true);

        assertThat(DiplomacyRules.atWar(world, 1, 0)).isTrue();
        assertThat(DiplomacyRules.canMakePeace(world, 0, 1)).isEqualTo(DiplomacyRules.Peace.LOCKED);
        assertThat(DiplomacyRules.makePeace(world, 1, 0)).isEqualTo(DiplomacyRules.Peace.LOCKED);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.PEACE, 0))).isEqualTo(Offer.LOCKED);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
        // Третьего игрока запрет не касается.
        assertThat(DiplomacyRules.declareWar(world, 0, 2)).isEqualTo(DiplomacyRules.War.OK);
        assertThat(DiplomacyRules.makePeace(world, 0, 2)).isEqualTo(DiplomacyRules.Peace.OK);
    }

    @Test
    void lockedPeaceCannotTurnIntoWar() {
        World world = fixture.acquainted();
        DiplomacyRules.lock(world, 0, 1, false);

        assertThat(DiplomacyRules.canDeclareWar(world, 1, 0)).isEqualTo(DiplomacyRules.War.LOCKED);
        assertThat(DiplomacyRules.declareWar(world, 0, 1)).isEqualTo(DiplomacyRules.War.LOCKED);
        assertThat(DiplomacyRules.provoke(world, 0, 1)).isFalse();
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(DiplomacyRules.lockedPeace(world, 1, 0)).isTrue();
        assertThat(DiplomacyRules.lockedPeace(world, 0, 2)).isFalse();
    }

    @Test
    void alliesNeitherAttackNorCaptureEachOther() {
        World world = fixture.world();
        DiplomacyRules.lock(world, 0, 1, false);
        int city = CityFounding.place(world, 1, fixture.at(12, 12), 3, "Ally", true);
        int attacker = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(11, 11));

        // Пустой город союзника шагом не занять.
        assertThat(UnitMovement.canCapture(world, attacker, fixture.at(12, 12))).isFalse();
        assertThat(UnitMovement.move(world, attacker, fixture.at(12, 12))).isEqualTo(UnitMovement.Move.FOREIGN);
        assertThat(world.cities().owner(city)).isEqualTo(1);

        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(12, 12));
        assertThat(CombatRules.canAttack(world, attacker, fixture.at(12, 12))).isEqualTo(CombatRules.Attack.ALLY);
        // Чужого без запрета бить можно: удар сам объявит войну.
        world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(10, 10));
        assertThat(CombatRules.canAttack(world, attacker, fixture.at(10, 10))).isEqualTo(CombatRules.Attack.OK);
        CombatRules.attack(world, attacker, fixture.at(10, 10), new SplittableRandom(1));
        assertThat(DiplomacyRules.atWar(world, 0, 2)).isTrue();
    }

    @Test
    void protectionPactDoesNotDragAnAllyIntoWar() {
        fixture.players = 4;
        World world = fixture.acquainted();
        for (int player = 0; player < 4; player++) {
            world.players().learn(player, DiplomacyFixture.NATIONALISM);
        }
        DiplomacyRules.establishEmbassy(world, 1, 2);
        assertThat(DealRules.sign(world, 1, 2, new long[] {DealRules.item(Kind.MPP, 1)})).isEqualTo(Offer.OK);
        // Нулевой и первый — союзники навсегда; нулевой нападает на второго, которого первый обещал защищать.
        DiplomacyRules.lock(world, 0, 1, false);

        assertThat(DiplomacyRules.declareWar(world, 0, 2)).isEqualTo(DiplomacyRules.War.OK);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
    }

    @Test
    void noAllianceAgainstALockedFriend() {
        World world = fixture.acquainted();
        DiplomacyRules.establishEmbassy(world, 0, 1);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.ALLIANCE, 0, 2, 0))).isEqualTo(Offer.OK);

        DiplomacyRules.lock(world, 1, 2, false);

        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.ALLIANCE, 0, 2, 0)))
                .isEqualTo(Offer.BAD_TARGET);
    }
}
