package dev.game4x.core.ai;

import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.mechanics.CityFounding;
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
        world.units().setLevel(conscript, 0);
        world.units().setLevel(elite, 3);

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
        CityFounding.place(world, 0, fixture.at(20, 20), 3, "Home", true);
        world.addUnit(AiFixture.ARCHER, 1, fixture.at(40, 40));

        // У соперника нет города на материке игрока: его армия считается долей.
        assertThat(new MilitaryPower(world, 25, 300).threat(0)).isEqualTo(2 * MilitaryPower.SCALE * 25 / 100);
        assertThat(new MilitaryPower(world, 25, 300).resistance(0)).isEqualTo(MilitaryPower.SCALE * 25 / 100);

        CityFounding.place(world, 1, fixture.at(40, 40), 3, "Rival", true);

        assertThat(new MilitaryPower(world, 25, 300).threat(0)).isEqualTo(2 * MilitaryPower.SCALE);
        // Своя армия себе не угроза.
        assertThat(new MilitaryPower(world, 25, 300).threat(1)).isZero();
    }

    @Test
    void nearbyAttackCountsWhatCanReachTheCity() {
        fixture.units = SeaCampaignTest.UNITS;
        // Пролив: столбцы 24..27 — вода.
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            int x = fixture.grid.x(tile);
            fixture.ground[tile] = x >= 24 && x < 28 ? AiFixture.COAST : AiFixture.GRASSLAND;
        }
        World world = fixture.world();
        int home = fixture.at(20, 20);
        int archer = world.addUnit(AiFixture.ARCHER, 1, fixture.at(22, 20));
        long one = dev.game4x.core.mechanics.CombatRules.attackPower(world, archer);
        // Рядом и на том же материке; с кем мир — вполовину, враг — целиком; далеко — не в счёт.
        assertThat(MilitaryPower.attackNear(world, 0, home, 6, 50)).isEqualTo(one / 2);
        world.diplomacy().setWar(0, 1, true);
        assertThat(MilitaryPower.attackNear(world, 0, home, 6, 50)).isEqualTo(one);
        assertThat(MilitaryPower.attackNear(world, 0, fixture.at(10, 40), 6, 50)).isZero();

        // Войско за проливом не угрожает, пока его не везут.
        int across = world.addUnit(AiFixture.ARCHER, 1, fixture.at(28, 20));
        assertThat(MilitaryPower.attackNear(world, 0, home, 6, 50)).isEqualTo(one);
        int galley = world.addUnit(SeaCampaignTest.GALLEY, 1, fixture.at(24, 20));
        world.setUnitTile(across, fixture.at(24, 20));
        world.units().setCarrier(across, galley);
        assertThat(MilitaryPower.attackNear(world, 0, home, 6, 50)).isEqualTo(2 * one);
    }

    @Test
    void lockedPeaceIsNoThreat() {
        fixture.units = SeaCampaignTest.UNITS;
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            fixture.ground[tile] = fixture.grid.x(tile) >= 24 && fixture.grid.x(tile) < 28
                    ? AiFixture.COAST : AiFixture.GRASSLAND;
        }
        World world = fixture.world();
        int home = fixture.at(20, 20);
        CityFounding.place(world, 0, home, 3, "Home", true);
        CityFounding.place(world, 1, fixture.at(16, 20), 3, "Rival", true);
        world.addUnit(AiFixture.ARCHER, 1, fixture.at(22, 20));
        world.addUnit(SeaCampaignTest.FRIGATE, 1, fixture.at(24, 20));
        MilitaryPower before = new MilitaryPower(world, 25, 300);
        assertThat(before.threat(0)).isPositive();
        assertThat(before.resistance(0)).isPositive();
        assertThat(before.rivalFleet(0, 50)).isPositive();
        assertThat(before.navalThreat(0)).isPositive();
        assertThat(MilitaryPower.attackNear(world, 0, home, 6, 50)).isPositive();

        // Мир навсегда: сосед не нападёт и на него не напасть — ни армия, ни флот его не в счёт.
        dev.game4x.core.diplomacy.DiplomacyRules.lock(world, 0, 1, false);
        MilitaryPower locked = new MilitaryPower(world, 25, 300);
        assertThat(locked.threat(0)).isZero();
        assertThat(locked.resistance(0)).isZero();
        assertThat(locked.rivalFleet(0, 50)).isZero();
        assertThat(locked.navalThreat(0)).isZero();
        assertThat(MilitaryPower.attackNear(world, 0, home, 6, 50)).isZero();
    }
}
