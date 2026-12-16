package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.UnitOrders;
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
        CityFounding.place(world, 0, home, 3, null, true);
        for (int i = 0; i < 2; i++) {
            UnitOrders.fortify(world, world.addUnit(SPEARMAN, 0, home));
        }
        for (int i = 0; i < 3; i++) {
            UnitOrders.fortify(world, world.addUnit(ARCHER, 0, home));
        }
        CityFounding.place(world, 1, fixture.at(50, 30), 3, null, true);
        UnitOrders.fortify(world, world.addUnit(SPEARMAN, 1, fixture.at(50, 30)));
        world.barbarians().addCamp(camp);
        UnitOrders.fortify(world, world.addUnit(WARRIOR, world.barbarianPlayer(), camp));
        return world;
    }

    @Test
    void spareTroopsClearANearbyCamp() {
        Log log = new Log();
        World world = world(log);

        fixture.play(world, 15, new SplittableRandom(3), log);

        assertThat(log.planned).isPositive();
        assertThat(world.barbarians().campAt(camp)).isEqualTo(World.NONE);
        assertThat(log.cleared).isPositive();
        // Город без гарнизона не остался: копейщики в поход не ходят.
        int guards = 0;
        for (int unit = world.units().firstAt(home); unit != World.NONE; unit = world.units().next(unit)) {
            guards += world.units().type(unit) == SPEARMAN ? 1 : 0;
        }
        assertThat(guards).isEqualTo(2);
    }

    @Test
    void noHuntDuringAWar() {
        Log log = new Log();
        World world = world(log);
        world.diplomacy().setWar(0, 1, true);

        fixture.play(world, 6, new SplittableRandom(3), log);

        assertThat(log.planned).isZero();
        assertThat(world.barbarians().campAt(camp)).isNotEqualTo(World.NONE);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            assertThat(world.units().exists(unit) && world.units().order(unit) == UnitOrder.HUNT.ordinal()).isFalse();
        }
    }

    @Test
    void campAtTheBordersIsHuntedEvenDuringAWar() {
        Log log = new Log();
        World world = world(log);
        world.diplomacy().setWar(0, 1, true);
        // Второй лагерь — у самых границ: угроза своей земле, на него идут и в войну.
        int near = fixture.at(15, 31);
        world.barbarians().addCamp(near);
        UnitOrders.fortify(world, world.addUnit(WARRIOR, world.barbarianPlayer(), near));

        fixture.play(world, 15, new SplittableRandom(3), log);

        assertThat(log.planned).isPositive();
        assertThat(world.barbarians().campAt(near)).isEqualTo(World.NONE);
        assertThat(world.barbarians().campAt(camp)).isNotEqualTo(World.NONE);
    }

    @Test
    void cityStrikesBarbariansAtItsWalls() {
        Log log = new Log();
        World world = world(log);
        world.diplomacy().setWar(0, 1, true);
        // Варвар вплотную к городу: вылазка не ждёт ни мира, ни похода.
        int raider = world.addUnit(WARRIOR, world.barbarianPlayer(), fixture.at(11, 31));

        fixture.play(world, 1, new SplittableRandom(3), log);

        assertThat(log.barbarianBattles).isPositive();
        assertThat(world.units().exists(raider) && world.units().hitPoints(raider) == world.units().maxHitPoints(raider)).isFalse();
    }

    /**
     * Варвар в двух шагах — на земле города, но не вплотную. Лучник с одним ходом дойдёт до него по дороге и ещё
     * ударит — и бьёт; без дороги не дотянется в этот ход и из города не выходит.
     */
    @Test
    void cityStrikesBarbariansOnItsLandWhenItCanReachThem() {
        int near = fixture.at(11, 31);
        int raiderTile = fixture.at(12, 32);

        Log idle = new Log();
        World world = world(idle);
        world.diplomacy().setWar(0, 1, true);
        assertThat(world.map().grid().distance(home, raiderTile)).isEqualTo(2)
                .isLessThanOrEqualTo(world.rules().workRadius());
        int raider = world.addUnit(WARRIOR, world.barbarianPlayer(), raiderTile);
        fixture.play(world, 1, new SplittableRandom(3), idle);
        assertThat(idle.barbarianBattles).isZero();
        assertThat(world.units().hitPoints(raider)).isEqualTo(world.units().maxHitPoints(raider));

        Log log = new Log();
        World roads = world(log);
        roads.diplomacy().setWar(0, 1, true);
        roads.setTileImprovements(home, Job.ROAD.addTo(roads.tileImprovements(home)));
        roads.setTileImprovements(near, Job.ROAD.addTo(0));
        int target = roads.addUnit(WARRIOR, roads.barbarianPlayer(), raiderTile);
        fixture.play(roads, 1, new SplittableRandom(3), log);
        assertThat(log.barbarianBattles).isPositive();
        assertThat(roads.units().exists(target) && roads.units().hitPoints(target) == roads.units().maxHitPoints(target)).isFalse();
    }
}
