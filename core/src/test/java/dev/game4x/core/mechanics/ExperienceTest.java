package dev.game4x.core.mechanics;

import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.CombatRules.Rounds;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

class ExperienceTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of()));
    private static final int WARRIOR = 0;
    private static final int HORSEMAN = 1;
    private static final int SWORDSMAN = 2;
    private static final int WORKER = 3;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("horseman", 30, 2, 1, 2, 3, Set.of(), List.of(), List.of()),
            new UnitDef("swordsman", 30, 3, 2, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(), List.of(), List.of()));
    /** Уровни Civ3: здоровье 2, 3, 4, 5; обычный отступает в половине случаев. */
    private static final List<ExperienceLevel> LEVELS = List.of(
            new ExperienceLevel("Conscript", 2, 34, 500),
            new ExperienceLevel("Regular", 3, 50, 250),
            new ExperienceLevel("Veteran", 4, 58, 125),
            new ExperienceLevel("Elite", 5, 66, 0));

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(List<ExperienceLevel> levels) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none,
                new byte[grid.tileCount()], Rivers.none(grid));
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1, levels, 1);
        return new World(map, rules, UNITS, 2);
    }

    @Test
    void levelSetsFullHealth() {
        World world = world(LEVELS);
        int unit = world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(world.units().level(unit)).isEqualTo(1);
        assertThat(world.units().maxHitPoints(unit)).isEqualTo(3);
        assertThat(world.units().hitPoints(unit)).isEqualTo(3);

        world.units().setLevel(unit, 3);
        assertThat(world.units().maxHitPoints(unit)).isEqualTo(5);
        world.units().setLevel(unit, 0);
        assertThat(world.units().maxHitPoints(unit)).isEqualTo(2);

        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.units().unitMaxHitPoints(unit)).isEqualTo(2);
        assertThat(snapshot.units().unitLevelName(unit)).isEqualTo("Conscript");
    }

    @Test
    void woundedVeteranHealsToItsOwnFullHealth() {
        World world = world(LEVELS);
        int unit = world.addUnit(WARRIOR, 0, at(20, 20));
        world.units().setLevel(unit, 2);

        UnitRules.endTurn(world);

        assertThat(world.units().hitPoints(unit)).isEqualTo(4);
    }

    @Test
    void winnerIsPromotedAboutAsOftenAsItsLevelSays() {
        int promoted = 0;
        for (long seed = 0; seed < 800; seed++) {
            World world = world(LEVELS);
            int attacker = world.addUnit(SWORDSMAN, 0, at(20, 20));
            world.addUnit(WORKER, 1, at(21, 21));
            Rounds rounds = new Rounds();

            CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(seed), rounds);

            if (rounds.promoted()) {
                promoted++;
                assertThat(world.units().level(attacker)).isEqualTo(2);
                assertThat(world.units().maxHitPoints(attacker)).isEqualTo(4);
                // Очко здоровья прибавляется вместе с уровнем.
                assertThat(world.units().hitPoints(attacker)).isEqualTo(4);
            } else {
                assertThat(world.units().level(attacker)).isEqualTo(1);
            }
        }
        // Обычный юнит поднимается в четверти побед.
        assertThat(promoted).isBetween(160, 240);
    }

    @Test
    void eliteHasNowhereToRise() {
        World world = world(LEVELS);
        int attacker = world.addUnit(SWORDSMAN, 0, at(20, 20));
        world.units().setLevel(attacker, 3);
        world.addUnit(WORKER, 1, at(21, 21));

        for (long seed = 0; seed < 20; seed++) {
            world.addUnit(WORKER, 1, at(21, 21));
            world.units().setMoves(attacker, 1);
            world.setUnitTile(attacker, at(20, 20));
            CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(seed));
        }

        assertThat(world.units().level(attacker)).isEqualTo(3);
    }

    @Test
    void barbariansStartAtTheLowestLevelAndNeverRise() {
        for (long seed = 0; seed < 200; seed++) {
            World world = world(LEVELS);
            int barbarian = world.addUnit(SWORDSMAN, world.barbarianPlayer(), at(20, 20));
            assertThat(world.units().level(barbarian)).isZero();
            assertThat(world.units().hitPoints(barbarian)).isEqualTo(2);
            world.addUnit(WORKER, 1, at(21, 21));
            Rounds rounds = new Rounds();

            CombatRules.attack(world, barbarian, at(21, 21), new SplittableRandom(seed), rounds);

            assertThat(rounds.promoted()).isFalse();
            assertThat(world.units().level(barbarian)).isZero();
        }
    }

    @Test
    void barbarianDefenderIsNotPromotedEither() {
        for (long seed = 0; seed < 200; seed++) {
            World world = world(LEVELS);
            int attacker = world.addUnit(WARRIOR, 0, at(20, 20));
            int barbarian = world.addUnit(SWORDSMAN, world.barbarianPlayer(), at(21, 21));
            Rounds rounds = new Rounds();

            CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(seed), rounds);

            if (world.units().exists(barbarian)) {
                assertThat(rounds.promoted()).isFalse();
                assertThat(world.units().level(barbarian)).isZero();
            }
        }
    }

    @Test
    void fastAttackerMayRetreatFromSlowDefender() {
        int retreats = 0;
        int deaths = 0;
        for (long seed = 0; seed < 600; seed++) {
            World world = world(LEVELS);
            int horseman = world.addUnit(HORSEMAN, 0, at(20, 20));
            int defender = world.addUnit(SWORDSMAN, 1, at(21, 21));
            Rounds rounds = new Rounds();

            CombatRules.attack(world, horseman, at(21, 21), new SplittableRandom(seed), rounds);

            if (rounds.retreated() == Rounds.ATTACKER) {
                retreats++;
                assertThat(world.units().exists(horseman)).isTrue();
                assertThat(world.units().exists(defender)).isTrue();
                assertThat(world.units().hitPoints(horseman)).isEqualTo(1);
                assertThat(world.units().tile(horseman)).isEqualTo(at(20, 20));
                assertThat(world.units().moves(horseman)).isEqualTo(1);
                assertThat(rounds.promoted()).isFalse();
            } else if (!world.units().exists(horseman)) {
                deaths++;
            }
        }
        // Всадник с одним очком отступает в половине случаев: отступлений и гибелей примерно поровну.
        assertThat(retreats).isGreaterThan(100);
        assertThat(Math.abs(retreats - deaths)).isLessThan(Math.max(retreats, deaths) / 3);
    }

    @Test
    void fastDefenderMayRetreatToTheTileBehind() {
        int retreats = 0;
        for (long seed = 0; seed < 300; seed++) {
            World world = world(LEVELS);
            int attacker = world.addUnit(SWORDSMAN, 0, at(20, 20));
            int horseman = world.addUnit(HORSEMAN, 1, at(21, 21));
            Rounds rounds = new Rounds();

            CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(seed), rounds);

            if (rounds.retreated() == Rounds.DEFENDER) {
                retreats++;
                assertThat(world.units().tile(horseman)).isEqualTo(at(22, 22));
                assertThat(world.units().hitPoints(horseman)).isEqualTo(1);
                // Клетка опустела — нападающий занял её.
                assertThat(world.units().tile(attacker)).isEqualTo(at(21, 21));
            }
        }
        assertThat(retreats).isGreaterThan(50);
    }

    @Test
    void slowUnitsNeverRetreatAndRulesWithoutLevelsWork() {
        for (long seed = 0; seed < 100; seed++) {
            World world = world(LEVELS);
            int attacker = world.addUnit(WARRIOR, 0, at(20, 20));
            world.addUnit(WARRIOR, 1, at(21, 21));
            Rounds rounds = new Rounds();
            CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(seed), rounds);
            assertThat(rounds.retreated()).isEqualTo(Rounds.NOBODY);
        }
        World plain = world(List.of());
        int horseman = plain.addUnit(HORSEMAN, 0, at(20, 20));
        plain.addUnit(SWORDSMAN, 1, at(21, 21));
        Rounds rounds = new Rounds();
        CombatRules.attack(plain, horseman, at(21, 21), new SplittableRandom(5), rounds);
        assertThat(rounds.retreated()).isEqualTo(Rounds.NOBODY);
        assertThat(rounds.promoted()).isFalse();
        assertThat(MapSnapshot.of(plain).units().unitLevelName(plain.units().firstAt(at(21, 21)) == World.NONE
                ? horseman : plain.units().firstAt(at(21, 21)))).isEmpty();
    }
}
