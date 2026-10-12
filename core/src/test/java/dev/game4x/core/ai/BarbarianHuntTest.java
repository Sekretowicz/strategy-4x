package dev.game4x.core.ai;

import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static dev.game4x.core.ai.AiFixture.ARCHER;
import static dev.game4x.core.ai.AiFixture.SPEARMAN;
import static dev.game4x.core.ai.AiFixture.WARRIOR;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Походы на варваров: город игрока 0 на западе, лишние лучники в нём, лагерь варваров в четырёх шагах.
 * Игрок 1 далеко на востоке, с одним городом.
 */
class BarbarianHuntTest {

    final AiFixture fixture = new AiFixture();
    final int home = fixture.at(10, 30);
    final int camp = fixture.at(18, 30);

    /** Что рассказал военный ИИ: задуманные и оконченные походы, бои с варварами. */
    static final class Log implements MilitaryTrace {
        int planned;
        int cleared;
        int dropped;
        int barbarianBattles;
        World world;

        @Override
        public void huntPlanned(int player, int camp, int units) {
            planned++;
        }

        @Override
        public void huntEnded(int player, int camp, boolean wasCleared) {
            if (wasCleared) {
                cleared++;
            } else {
                dropped++;
            }
        }

        @Override
        public void battle(int attacker, int attackerType, int attackerOwner, int from, int attackerHp,
                           int attackerFullHp, int defender, int defenderType, int defenderOwner, int tile,
                           int defenderHp, int defenderFullHp, CombatRules.Rounds rounds, boolean won,
                           boolean advanced) {
            barbarianBattles += defenderOwner == world.barbarianPlayer() ? 1 : 0;
        }
    }

    /** Город с двумя копейщиками и тремя лучниками; лагерь со сторожем-воином. */
    World world(Log log) {
        World world = fixture.world();
        log.world = world;
        CityRules.place(world, 0, home, 3, null, true);
        for (int i = 0; i < 2; i++) {
            UnitRules.fortify(world, world.addUnit(SPEARMAN, 0, home));
        }
        for (int i = 0; i < 3; i++) {
            UnitRules.fortify(world, world.addUnit(ARCHER, 0, home));
        }
        CityRules.place(world, 1, fixture.at(50, 30), 3, null, true);
        UnitRules.fortify(world, world.addUnit(SPEARMAN, 1, fixture.at(50, 30)));
        world.addCamp(camp);
        UnitRules.fortify(world, world.addUnit(WARRIOR, world.barbarianPlayer(), camp));
        return world;
    }

    @Test
    void spareTroopsClearANearbyCamp() {
        Log log = new Log();
        World world = world(log);

        fixture.play(world, 15, new SplittableRandom(3), log);

        assertThat(log.planned).isPositive();
        assertThat(world.campAt(camp)).isEqualTo(World.NONE);
        assertThat(log.cleared).isPositive();
        // Город без гарнизона не остался: копейщики в поход не ходят.
        int guards = 0;
        for (int unit = world.firstUnitAt(home); unit != World.NONE; unit = world.nextUnit(unit)) {
            guards += world.unitTypeIndex(unit) == SPEARMAN ? 1 : 0;
        }
        assertThat(guards).isEqualTo(2);
    }

    @Test
    void noHuntDuringAWar() {
        Log log = new Log();
        World world = world(log);
        world.setWar(0, 1, true);

        fixture.play(world, 6, new SplittableRandom(3), log);

        assertThat(log.planned).isZero();
        assertThat(world.campAt(camp)).isNotEqualTo(World.NONE);
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            assertThat(world.unitExists(unit) && world.unitOrder(unit) == UnitOrder.HUNT.ordinal()).isFalse();
        }
    }

    @Test
    void campAtTheBordersIsHuntedEvenDuringAWar() {
        Log log = new Log();
        World world = world(log);
        world.setWar(0, 1, true);
        // Второй лагерь — у самых границ: угроза своей земле, на него идут и в войну.
        int near = fixture.at(15, 31);
        world.addCamp(near);
        UnitRules.fortify(world, world.addUnit(WARRIOR, world.barbarianPlayer(), near));

        fixture.play(world, 15, new SplittableRandom(3), log);

        assertThat(log.planned).isPositive();
        assertThat(world.campAt(near)).isEqualTo(World.NONE);
        assertThat(world.campAt(camp)).isNotEqualTo(World.NONE);
    }

    @Test
    void cityStrikesBarbariansAtItsWalls() {
        Log log = new Log();
        World world = world(log);
        world.setWar(0, 1, true);
        // Варвар вплотную к городу: вылазка не ждёт ни мира, ни похода.
        int raider = world.addUnit(WARRIOR, world.barbarianPlayer(), fixture.at(11, 31));

        fixture.play(world, 1, new SplittableRandom(3), log);

        assertThat(log.barbarianBattles).isPositive();
        assertThat(world.unitExists(raider) && world.unitHitPoints(raider) == world.unitMaxHitPoints(raider)).isFalse();
    }
}
