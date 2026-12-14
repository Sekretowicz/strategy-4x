package dev.game4x.core.ai;

import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.AirMissionsTest;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Авиация ИИ: кто дежурит, кто бомбит и куда не летит. */
class AirCommandTest {

    private final DiamondGrid grid = new DiamondGrid(60, 60, false);
    private final int home = grid.indexOf(10, 10);
    private final int rival = grid.indexOf(20, 10);
    private final int field = grid.indexOf(16, 10);

    @Test
    void bombersBombAndFightersSplitBetweenPatrolAndBombing() {
        World world = AirMissionsTest.world(grid);
        int first = world.addUnit(AirMissionsTest.FIGHTER, 0, home);
        int second = world.addUnit(AirMissionsTest.FIGHTER, 0, home);
        int bomber = world.addUnit(AirMissionsTest.BOMBER, 0, home);
        int target = world.addUnit(AirMissionsTest.SPEARMAN, 1, field);
        // У врага есть чем бомбить — половина истребителей остаётся дежурить.
        int enemy = world.addUnit(AirMissionsTest.BOMBER, 1, rival);

        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);

        // Кто из двоих дежурит, решает порядок в стопке; важно, что один остался, а другой улетел.
        int onPatrol = AirRules.patrolling(world, first) ? first : second;
        int flown = onPatrol == first ? second : first;
        assertThat(AirRules.patrolling(world, onPatrol)).isTrue();
        assertThat(world.units().moves(onPatrol)).isPositive();
        assertThat(AirRules.patrolling(world, flown)).isFalse();
        assertThat(world.units().moves(flown)).isZero();
        assertThat(world.units().moves(bomber)).isZero();
        // Город — цель важнее поля: бомбы достались самолёту на чужой базе, а не копейщику.
        assertThat(world.units().exists(enemy)).isFalse();
        assertThat(world.units().hitPoints(target)).isEqualTo(3);
    }

    @Test
    void withoutEnemyBombersEveryFighterBombsAndIdleOnesPatrol() {
        World world = AirMissionsTest.world(grid);
        int first = world.addUnit(AirMissionsTest.FIGHTER, 0, home);
        int second = world.addUnit(AirMissionsTest.FIGHTER, 0, home);
        int target = world.addUnit(AirMissionsTest.SPEARMAN, 1, field);

        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);

        // Обстрел истребителя не убивает: первый ранил, второй ранил, третьему очку ничего не грозит.
        assertThat(world.units().moves(first)).isZero();
        assertThat(world.units().moves(second)).isZero();
        assertThat(world.units().hitPoints(target)).isEqualTo(1);

        // Раненного до последнего очка истребителю не добить — целей нет, третий встаёт на дежурство.
        int third = world.addUnit(AirMissionsTest.FIGHTER, 0, home);
        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
        assertThat(AirRules.patrolling(world, third)).isTrue();
        assertThat(world.units().moves(third)).isPositive();
    }

    @Test
    void aiNeverBombsThoseItIsAtPeaceWith() {
        World world = AirMissionsTest.world(grid);
        int bomber = world.addUnit(AirMissionsTest.BOMBER, 0, home);
        world.addUnit(AirMissionsTest.SPEARMAN, 1, field);
        dev.game4x.core.diplomacy.DiplomacyRules.makePeace(world, 0, 1);

        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);

        assertThat(world.units().moves(bomber)).isPositive();
        assertThat(dev.game4x.core.diplomacy.DiplomacyRules.atWar(world, 0, 1)).isFalse();
    }
}
