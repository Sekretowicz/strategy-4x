package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyFixture;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Национальность юнитов: плен её не меняет, а в город она уходит вместе с юнитом. */
class UnitNationalityTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void unitIsBornWithTheOwnersNationality() {
        World world = fixture.world();

        int worker = world.addUnit(DiplomacyFixture.WORKER, 1, fixture.at(10, 10));

        assertThat(world.units().nation(worker)).isEqualTo(1);
    }

    @Test
    void capturedWorkerChangesOwnerButKeepsNationality() {
        World world = fixture.world();
        int worker = world.addUnit(DiplomacyFixture.WORKER, 1, fixture.at(12, 12));
        int warrior = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(11, 11));
        CombatRules.Rounds rounds = new CombatRules.Rounds();

        assertThat(CombatRules.attack(world, warrior, fixture.at(12, 12), new SplittableRandom(1), rounds))
                .isEqualTo(CombatRules.Attack.OK);

        assertThat(rounds.captured()).isEqualTo(1);
        assertThat(rounds.count()).isZero();
        assertThat(world.units().exists(worker)).isTrue();
        assertThat(world.units().owner(worker)).isZero();
        assertThat(world.units().nation(worker)).isEqualTo(1);
        assertThat(world.units().moves(worker)).isZero();
        // Нападение — объявление войны; победитель входит на клетку.
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
        assertThat(world.units().tile(warrior)).isEqualTo(fixture.at(12, 12));
    }

    @Test
    void capturingWorkersInAnUndefendedCityTakesTheCity() {
        World world = fixture.world();
        int city = CityFounding.place(world, 1, fixture.at(20, 20), 3, "Outpost", false);
        int worker = world.addUnit(DiplomacyFixture.WORKER, 1, fixture.at(20, 20));
        int warrior = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(19, 19));
        CombatRules.Rounds rounds = new CombatRules.Rounds();

        assertThat(CombatRules.attack(world, warrior, fixture.at(20, 20), new SplittableRandom(1), rounds))
                .isEqualTo(CombatRules.Attack.OK);

        // Пленный не остаётся внутри чужого города: город без защитников взят вместе с ним.
        assertThat(rounds.captured()).isEqualTo(1);
        assertThat(world.units().owner(worker)).isZero();
        assertThat(world.cities().owner(city)).isZero();
        assertThat(world.units().tile(warrior)).isEqualTo(fixture.at(20, 20));
    }

    @Test
    void guardedWorkerIsNotCapturedWithoutAFight() {
        World world = fixture.world();
        world.addUnit(DiplomacyFixture.WORKER, 1, fixture.at(12, 12));
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(12, 12));
        int warrior = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(11, 11));
        CombatRules.Rounds rounds = new CombatRules.Rounds();

        CombatRules.attack(world, warrior, fixture.at(12, 12), new SplittableRandom(1), rounds);

        assertThat(rounds.captured()).isZero();
        assertThat(rounds.count()).isPositive();
    }
}
