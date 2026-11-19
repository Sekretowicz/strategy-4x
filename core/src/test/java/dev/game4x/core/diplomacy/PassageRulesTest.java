package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.data.BargainParams;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Требование убрать войска: кубик, повтор, «да» с выдворением со второй жалобы, «нет», сброс памяти. */
class PassageRulesTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    /** Игрок 0 держит боевой юнит в границах игрока 1 (город на (30, 8)). */
    private World intrusion() {
        // Требует всегда (100 %), повтор через 3 хода.
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(100, 0, 0, 0, 100, 3));
        World world = fixture.acquainted();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(29, 9));
        assertThat(world.tileOwner(fixture.at(29, 9))).isEqualTo(1);
        return world;
    }

    @Test
    void theHostDemandsOnlyWhileTheIntruderStandsAndRepeatsAfterTheCooldown() {
        World world = intrusion();
        assertThat(DiplomacyRules.rightOfPassage(world, 0, 1)).isFalse();
        assertThat(PassageRules.demands(world, 1, 0, null)).isTrue();
        assertThat(PassageRules.complaints(world, 1, 0)).isEqualTo(1);
        // Сразу снова — нет: срок повтора 3 хода.
        assertThat(PassageRules.demands(world, 1, 0, null)).isFalse();
        world.advanceTurn();
        world.advanceTurn();
        assertThat(PassageRules.demands(world, 1, 0, null)).isFalse();
        world.advanceTurn();
        assertThat(PassageRules.demands(world, 1, 0, null)).isTrue();
        assertThat(PassageRules.complaints(world, 1, 0)).isEqualTo(2);
    }

    @Test
    void nobodyDemandsWithoutIntrusionOrFromAHuman() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(100, 0, 0, 0, 100, 3));
        World world = fixture.acquainted();
        assertThat(PassageRules.demands(world, 1, 0, null)).isFalse();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(29, 9));
        world.setPlayerHuman(1, true);
        assertThat(PassageRules.demands(world, 1, 0, null)).isFalse();
    }

    @Test
    void firstYesIsOnlyAWordSecondYesThrowsTheTroopsOut() {
        World world = intrusion();
        int unit = world.firstUnitAt(fixture.at(29, 9));
        PassageRules.demands(world, 1, 0, null);
        assertThat(PassageRules.forces(world, 1, 0)).isFalse();
        assertThat(PassageRules.agree(world, 1, 0)).isZero();
        assertThat(world.unitTile(unit)).isEqualTo(fixture.at(29, 9));

        for (int turn = 0; turn < 3; turn++) {
            world.advanceTurn();
        }
        assertThat(PassageRules.demands(world, 1, 0, null)).isTrue();
        assertThat(PassageRules.forces(world, 1, 0)).isTrue();
        assertThat(PassageRules.agree(world, 1, 0)).isEqualTo(1);
        assertThat(world.tileOwner(world.unitTile(unit))).isNotEqualTo(1);
        assertThat(world.unitOwner(unit)).isZero();
        assertThat(PassageRules.trespassers(world, 1, 0)).isZero();
    }

    @Test
    void refusalAngersAndLeavingResetsTheCount() {
        World world = intrusion();
        PassageRules.demands(world, 1, 0, null);
        PassageRules.refuse(world, 1, 0);
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isEqualTo(100);

        world.removeUnit(world.firstUnitAt(fixture.at(29, 9)));
        assertThat(PassageRules.demands(world, 1, 0, null)).isFalse();
        assertThat(PassageRules.complaints(world, 1, 0)).isZero();
    }
}
