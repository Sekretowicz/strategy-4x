package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Право прохода: боевой юнит в чужих границах без разрешения обижает хозяина (AttitudeRules.trespass). */
class TrespassTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    private World neighbour() {
        // Город соседа — на (30, 8); клетки с чётной суммой координат лежат в его границах.
        return fixture.acquainted();
    }

    @Test
    void armedUnitInForeignBordersAngersTheHost() {
        World world = neighbour();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(29, 9));
        assertThat(world.tileOwner(fixture.at(29, 9))).isEqualTo(1);

        AttitudeRules.trespass(world);

        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isEqualTo(100);
        assertThat(AttitudeRules.attitude(world, 1, 0)).isEqualTo(-1);
        // Нарушитель на хозяина не в обиде.
        assertThat(AttitudeRules.attitude(world, 0, 1)).isZero();
    }

    @Test
    void severalUnitsCountOncePerTurnAndTheGrudgeIsCapped() {
        World world = neighbour();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(29, 9));
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(31, 9));
        AttitudeRules.trespass(world);
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isEqualTo(100);
        for (int turn = 0; turn < 20; turn++) {
            AttitudeRules.trespass(world);
        }
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isEqualTo(800);
    }

    @Test
    void rightOfPassageWarAndUnarmedUnitsDoNotAnger() {
        World world = neighbour();
        world.addUnit(DiplomacyFixture.WORKER, 0, fixture.at(29, 9));
        AttitudeRules.trespass(world);
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isZero();

        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(31, 9));
        world.learn(0, DiplomacyFixture.MAP_MAKING);
        world.learn(1, DiplomacyFixture.MAP_MAKING);
        world.setEmbassy(0, 1);
        world.setEmbassy(1, 0);
        assertThat(DealRules.sign(world, 0, 1, new long[] {DealRules.item(DealRules.Kind.ROP, 0)}))
                .isEqualTo(DealRules.Offer.OK);
        AttitudeRules.trespass(world);
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isZero();

        DealRules.cancel(world, DealRules.find(world, 0, 1, DealRules.Kind.ROP, DealRules.NO_ARG), 0);
        DiplomacyRules.declareWar(world, 0, 1);
        AttitudeRules.trespass(world);
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isZero();
    }

    @Test
    void theGrudgeFadesAfterTheUnitLeaves() {
        World world = neighbour();
        AttitudeRules.offend(world, 1, 0, Grievance.TRESPASS);
        for (int turn = 0; turn < 10; turn++) {
            AttitudeRules.endTurn(world);
        }
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.TRESPASS)).isZero();
    }
}
