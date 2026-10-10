package dev.game4x.core.ai;

import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Оценка армий, по которой ИИ решает, сколько войск ему нужно. */
class MilitaryPowerTest {

    private final AiFixture fixture = new AiFixture();

    @Test
    void eliteCountsTwiceAsMuchAsConscript() {
        fixture.levels = List.of(new ExperienceLevel("Conscript", 2, 0, 0), new ExperienceLevel("Regular", 3, 0, 0),
                new ExperienceLevel("Veteran", 4, 0, 0), new ExperienceLevel("Elite", 5, 0, 0));
        fixture.startLevel = 1;
        World world = fixture.world();
        int conscript = world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        int regular = world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        int elite = world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        world.setUnitLevel(conscript, 0);
        world.setUnitLevel(elite, 3);

        assertThat(MilitaryPower.factor(world, conscript)).isEqualTo(MilitaryPower.SCALE);
        assertThat(MilitaryPower.factor(world, regular)).isEqualTo(MilitaryPower.SCALE * 4 / 3);
        assertThat(MilitaryPower.factor(world, elite)).isEqualTo(2 * MilitaryPower.SCALE);
        // Гражданский юнит в армию не идёт.
        assertThat(MilitaryPower.factor(world, world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20)))).isZero();
    }

    @Test
    void armyIsSumOfAttackAndDefenseOfItsUnits() {
        World world = fixture.world();
        world.addUnit(AiFixture.SPEARMAN, 1, fixture.at(40, 40));
        world.addUnit(AiFixture.ARCHER, 1, fixture.at(40, 40));
        world.addUnit(AiFixture.ARCHER, 1, fixture.at(40, 40));

        MilitaryPower forces = new MilitaryPower(world, 25, 300);

        assertThat(forces.attack(1)).isEqualTo(5 * MilitaryPower.SCALE);
        assertThat(forces.defense(1)).isEqualTo(4 * MilitaryPower.SCALE);
        assertThat(forces.strength(1)).isEqualTo(forces.attack(1) * 3 / 2 + forces.defense(1));
        assertThat(forces.attack(0)).isZero();
    }

    @Test
    void rivalWithoutCityOnSameContinentIsDistantThreat() {
        World world = fixture.world();
        CityRules.place(world, 0, fixture.at(20, 20), 3, "Home", true);
        world.addUnit(AiFixture.ARCHER, 1, fixture.at(40, 40));

        // У соперника нет города на материке игрока: его армия считается долей.
        assertThat(new MilitaryPower(world, 25, 300).threat(0)).isEqualTo(2 * MilitaryPower.SCALE * 25 / 100);
        assertThat(new MilitaryPower(world, 25, 300).resistance(0)).isEqualTo(MilitaryPower.SCALE * 25 / 100);

        CityRules.place(world, 1, fixture.at(40, 40), 3, "Rival", true);

        assertThat(new MilitaryPower(world, 25, 300).threat(0)).isEqualTo(2 * MilitaryPower.SCALE);
        // Своя армия себе не угроза.
        assertThat(new MilitaryPower(world, 25, 300).threat(1)).isZero();
    }
}
