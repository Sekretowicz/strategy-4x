package dev.game4x.core.ai;

import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Война и мир между игроками и то, как война меняет планы ИИ. */
class DiplomacyTest {

    private final AiFixture fixture = new AiFixture();

    /** Мир, где у обоих игроков есть по городу: объявлять войну можно только живому. */
    private World twoCities() {
        World world = fixture.world();
        CityRules.place(world, 0, fixture.at(20, 20), 3, "Home", true);
        CityRules.place(world, 1, fixture.at(40, 40), 3, "Rival", true);
        return world;
    }

    @Test
    void gameStartsAtPeaceAndWarIsMutual() {
        World world = twoCities();

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(DiplomacyRules.declareWar(world, 0, 1)).isEqualTo(DiplomacyRules.War.OK);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
        assertThat(DiplomacyRules.atWar(world, 1, 0)).isTrue();
        assertThat(DiplomacyRules.atWar(world, 1)).isTrue();
        assertThat(DiplomacyRules.declareWar(world, 1, 0)).isEqualTo(DiplomacyRules.War.ALREADY_AT_WAR);

        assertThat(DiplomacyRules.makePeace(world, 1, 0)).isEqualTo(DiplomacyRules.Peace.OK);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(DiplomacyRules.atWar(world, 0)).isFalse();
        assertThat(DiplomacyRules.makePeace(world, 0, 1)).isEqualTo(DiplomacyRules.Peace.ALREADY_AT_PEACE);
    }

    @Test
    void warIsRefusedWithReason() {
        World world = fixture.world();
        CityRules.place(world, 0, fixture.at(20, 20), 3, "Home", true);

        assertThat(DiplomacyRules.canDeclareWar(world, 0, 0)).isEqualTo(DiplomacyRules.War.SELF);
        assertThat(DiplomacyRules.canDeclareWar(world, 0, 7)).isEqualTo(DiplomacyRules.War.NO_PLAYER);
        // У второго игрока нет ни города, ни юнита.
        assertThat(DiplomacyRules.canDeclareWar(world, 0, 1)).isEqualTo(DiplomacyRules.War.DEAD);
        assertThat(DiplomacyRules.declareWar(world, 0, 1)).isEqualTo(DiplomacyRules.War.DEAD);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
    }

    @Test
    void barbariansAreAlwaysAtWarWithEveryone() {
        World world = twoCities();
        int barbarians = world.barbarianPlayer();

        assertThat(DiplomacyRules.atWar(world, 0, barbarians)).isTrue();
        assertThat(DiplomacyRules.canDeclareWar(world, 0, barbarians)).isEqualTo(DiplomacyRules.War.BARBARIANS);
        assertThat(DiplomacyRules.canMakePeace(world, 0, barbarians)).isEqualTo(DiplomacyRules.Peace.BARBARIANS);
        // Война с варварами — не война с игроком.
        assertThat(DiplomacyRules.atWar(world, 0)).isFalse();
    }

    @Test
    void attackOnPeacefulNeighborDeclaresWar() {
        World world = twoCities();
        int archer = world.addUnit(AiFixture.ARCHER, 0, fixture.at(30, 30));
        world.addUnit(AiFixture.WARRIOR, 1, fixture.at(31, 31));

        assertThat(CombatRules.attack(world, archer, fixture.at(31, 31), new SplittableRandom(1)))
                .isEqualTo(CombatRules.Attack.OK);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }

    @Test
    void takingUndefendedCityDeclaresWar() {
        World world = twoCities();
        int archer = world.addUnit(AiFixture.ARCHER, 0, fixture.at(39, 39));

        assertThat(UnitRules.move(world, archer, fixture.at(40, 40))).isEqualTo(UnitRules.Move.OK);

        assertThat(world.cityOwner(world.cityAt(fixture.at(40, 40)))).isZero();
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }

    @Test
    void enemyArmyWeighsMoreThanNeighborsArmy() {
        World world = twoCities();
        world.addUnit(AiFixture.ARCHER, 1, fixture.at(40, 40));
        long peace = new MilitaryPower(world, 25, 300).threat(0);

        DiplomacyRules.declareWar(world, 1, 0);

        assertThat(new MilitaryPower(world, 25, 300).threat(0)).isEqualTo(peace * 3);
        assertThat(new MilitaryPower(world, 25, 300).resistance(0))
                .isEqualTo(3 * MilitaryPower.SCALE);
    }

    @Test
    void warMakesCityWantTroops() {
        World world = twoCities();
        int city = world.cityAt(fixture.at(20, 20));
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.SPEARMAN, 1, fixture.at(40, 40));
        // Лучники соседа у самого города: в мире их атака считается вполовину, на войне — целиком.
        for (int i = 0; i < 6; i++) {
            world.addUnit(AiFixture.ARCHER, 1, fixture.at(24, 20));
        }
        long[] peace = terms(world, city, AiFixture.ARCHER);

        DiplomacyRules.declareWar(world, 0, 1);
        long[] war = terms(world, city, AiFixture.ARCHER);

        int offense = ProductionPlanner.Term.OFFENSE.ordinal();
        int defense = ProductionPlanner.Term.DEFENSE.ordinal();
        assertThat(war[offense]).isGreaterThan(peace[offense]);
        assertThat(war[defense]).isGreaterThan(peace[defense]);
    }

    private static long[] terms(World world, int city, int unitType) {
        ProductionPlanner.Weights weights = ProductionPlanner.Weights.DEFAULT;
        long[] found = new long[ProductionPlanner.Term.COUNT];
        ProductionPlanner.choose(world, city, new CitySites(world, 0), weights.forces(world), weights,
                (building, option, turns, terms, score) -> {
                    if (!building && option == unitType) {
                        System.arraycopy(terms, 0, found, 0, terms.length);
                    }
                });
        return found;
    }
}
