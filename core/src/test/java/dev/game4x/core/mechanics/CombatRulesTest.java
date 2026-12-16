package dev.game4x.core.mechanics;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.mechanics.CombatRules.Attack;
import dev.game4x.core.mechanics.UnitMovement.Move;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CombatRulesTest {

    private static final byte COAST = 1;
    private static final byte HILLS = 2;
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of()));
    private static final int WARRIOR = 0;
    private static final int SPEARMAN = 1;
    private static final int WORKER = 2;
    private static final int GALLEY = 3;
    private static final int SWORDSMAN = 4;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitTags.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("galley", 30, 1, 1, 3, 3, Set.of(UnitTags.TAG_SEA), List.of(), List.of()),
            new UnitDef("swordsman", 30, 3, 2, 1, 3, Set.of(), List.of(), List.of()));
    /** Правила Civ3: через реку +25%, в городе крупнее шести +50%, лечение по очку за ход. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final byte[] relief = new byte[grid.tileCount()];

    CombatRulesTest() {
        Arrays.fill(relief, WorldMap.NONE);
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(Edge... rivers) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, none, new byte[grid.tileCount()],
                Rivers.of(grid, List.of(rivers)));
        return new World(map, RULES, UNITS, 2);
    }

    @Test
    void attackNeedsAdjacentEnemyAndAnAbleUnit() {
        ground[at(24, 20)] = COAST;
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int worker = world.addUnit(WORKER, 0, at(20, 20));
        int friend = world.addUnit(WARRIOR, 0, at(19, 21));
        world.addUnit(WARRIOR, 1, at(21, 21));
        world.addUnit(WARRIOR, 1, at(24, 24));
        int galley = world.addUnit(GALLEY, 0, at(24, 20));
        world.addUnit(WARRIOR, 1, at(23, 21));

        assertThat(CombatRules.canAttack(world, warrior, at(21, 21))).isEqualTo(Attack.OK);
        assertThat(CombatRules.canAttack(world, warrior, at(24, 24))).isEqualTo(Attack.NOT_ADJACENT);
        assertThat(CombatRules.canAttack(world, warrior, world.units().tile(friend))).isEqualTo(Attack.NO_ENEMY);
        assertThat(CombatRules.canAttack(world, warrior, at(21, 19))).isEqualTo(Attack.NO_ENEMY);
        assertThat(CombatRules.canAttack(world, worker, at(21, 21))).isEqualTo(Attack.CANNOT_ATTACK);
        assertThat(CombatRules.canAttack(world, galley, at(23, 21))).isEqualTo(Attack.TERRAIN);
        assertThat(CombatRules.canAttack(world, 99, at(21, 21))).isEqualTo(Attack.NO_UNIT);
        world.units().setMoves(warrior, 0);
        assertThat(CombatRules.canAttack(world, warrior, at(21, 21))).isEqualTo(Attack.NO_MOVES);
        assertThat(CombatRules.winChance(world, warrior, at(21, 21))).isEqualTo(-1);
        // Просто зайти на клетку с врагом по-прежнему нельзя.
        assertThat(UnitMovement.canStand(world, warrior, at(21, 21))).isEqualTo(Move.FOREIGN);
    }

    /** Шанс с клетки, куда юнит ещё дойдёт, — тот же, что у юнита, уже стоящего там; не рядом с целью — нельзя. */
    @Test
    void chanceFromAnotherTileIsTheChanceOfStandingThere() {
        World world = world();
        int attacker = world.addUnit(WARRIOR, 0, at(18, 18));
        world.addUnit(SPEARMAN, 1, at(21, 21));
        double from = CombatRules.winChanceFrom(world, attacker, at(20, 20), at(21, 21));

        assertThat(CombatRules.winChance(world, attacker, at(21, 21))).isEqualTo(-1);
        assertThat(CombatRules.winChanceFrom(world, attacker, at(18, 18), at(21, 21))).isEqualTo(-1);
        assertThat(CombatRules.winChanceFrom(world, attacker, at(20, 20), at(19, 19))).isEqualTo(-1);
        world.setUnitTile(attacker, at(20, 20));
        assertThat(from).isPositive().isEqualTo(CombatRules.winChance(world, attacker, at(21, 21)));
    }

    @Test
    void bestDefenderOfTheStackAnswers() {
        World world = world();
        int attacker = world.addUnit(WARRIOR, 0, at(20, 20));
        world.addUnit(WORKER, 1, at(21, 21));
        world.addUnit(WARRIOR, 1, at(21, 21));
        int spearman = world.addUnit(SPEARMAN, 1, at(21, 21));

        assertThat(CombatRules.defender(world, attacker, at(21, 21))).isEqualTo(spearman);

        // Израненный копейщик защищается хуже здорового воина.
        world.units().setHitPoints(spearman, 1);
        assertThat(world.units().type(CombatRules.defender(world, attacker, at(21, 21)))).isEqualTo(WARRIOR);
    }

    @Test
    void terrainCityAndRiverHelpTheDefender() {
        relief[at(21, 21)] = HILLS;
        World world = world(new Edge(new TilePos(20, 20), new TilePos(21, 19)));
        int attacker = world.addUnit(WARRIOR, 0, at(20, 20));
        int onHills = world.addUnit(WARRIOR, 1, at(21, 21));
        int acrossRiver = world.addUnit(WARRIOR, 1, at(21, 19));
        int city = CityFounding.place(world, 1, at(19, 19), 7, "City", false);
        int inCity = world.addUnit(WARRIOR, 1, at(19, 19));
        int inTown = world.addUnit(WARRIOR, 1, at(19, 21));
        CityFounding.place(world, 1, at(19, 21), 2, "Town", false);

        assertThat(CombatRules.defenseBonusPercent(world, at(20, 20), at(21, 21), onHills)).isEqualTo(50);
        assertThat(CombatRules.defenseBonusPercent(world, at(20, 20), at(21, 19), acrossRiver)).isEqualTo(10 + 25);
        assertThat(CombatRules.defenseBonusPercent(world, at(20, 20), at(19, 19), inCity)).isEqualTo(10 + 50);
        assertThat(CombatRules.defenseBonusPercent(world, at(20, 20), at(19, 21), inTown)).isEqualTo(10);
        assertThat(world.cities().population(city)).isEqualTo(7);

        // Воин против воина на лугу (+10%): раунд выигрывается с шансом 1 / 2.1, бой — до трёх побед.
        double p = 1 / 2.1;
        double win = p * p * p * (1 + 3 * (1 - p) + 6 * (1 - p) * (1 - p));
        relief[at(21, 21)] = WorldMap.NONE;
        World plain = world();
        int first = plain.addUnit(WARRIOR, 0, at(20, 20));
        plain.addUnit(WARRIOR, 1, at(21, 21));
        assertThat(CombatRules.winChance(plain, first, at(21, 21))).isCloseTo(win, within(1e-9));
        assertThat(CombatRules.winChance(world, attacker, at(21, 21))).isLessThan(win);
    }

    @Test
    void fightLeavesOneAliveAndCostsAMove() {
        int attackerWins = 0;
        for (long seed = 0; seed < 400; seed++) {
            World world = world();
            int attacker = world.addUnit(SWORDSMAN, 0, at(20, 20));
            int defender = world.addUnit(WARRIOR, 1, at(21, 21));

            assertThat(CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(seed))).isEqualTo(Attack.OK);

            assertThat(world.units().exists(attacker)).isNotEqualTo(world.units().exists(defender));
            if (world.units().exists(attacker)) {
                attackerWins++;
                // Клетка побеждённого опустела — победитель занял её.
                assertThat(world.units().tile(attacker)).isEqualTo(at(21, 21));
                assertThat(world.units().moves(attacker)).isZero();
                assertThat(world.units().hitPoints(attacker)).isBetween(1, 3);
                assertThat(world.units().firstAt(at(20, 20))).isEqualTo(World.NONE);
            } else {
                assertThat(world.units().hitPoints(defender)).isBetween(1, 3);
                assertThat(world.units().firstAt(at(20, 20))).isEqualTo(World.NONE);
            }
        }
        // Мечник (3) против воина (1.1) побеждает примерно в 9 боях из 10: частота сходится с расчётом.
        World world = world();
        int attacker = world.addUnit(SWORDSMAN, 0, at(20, 20));
        world.addUnit(WARRIOR, 1, at(21, 21));
        assertThat(attackerWins / 400.0).isCloseTo(CombatRules.winChance(world, attacker, at(21, 21)), within(0.05));
    }

    @Test
    void winnerStaysWhenOthersStillHoldTheTile() {
        World world = world();
        int attacker = world.addUnit(SWORDSMAN, 0, at(20, 20));
        world.addUnit(WORKER, 1, at(21, 21));
        int second = world.addUnit(WORKER, 1, at(21, 21));

        CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(1));

        assertThat(world.units().tile(attacker)).isEqualTo(at(20, 20));
        assertThat(world.units().firstAt(at(21, 21))).isEqualTo(second);
    }

    @Test
    void winnerOfTheLastDefenderTakesTheCity() {
        World world = world();
        int city = CityFounding.found(world, 1, at(21, 21), "Town");
        world.addUnit(WORKER, 1, at(21, 21));
        int attacker = world.addUnit(WARRIOR, 0, at(20, 20));

        CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(1));

        assertThat(world.units().tile(attacker)).isEqualTo(at(21, 21));
        assertThat(world.cities().owner(city)).isZero();
    }

    @Test
    void roundsTellHowTheFightWent() {
        for (long seed = 0; seed < 50; seed++) {
            World world = world();
            int attacker = world.addUnit(WARRIOR, 0, at(20, 20));
            int defender = world.addUnit(WARRIOR, 1, at(21, 21));
            CombatRules.Rounds rounds = new CombatRules.Rounds();

            CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(seed), rounds);

            int won = 0;
            for (int round = 0; round < rounds.count(); round++) {
                won += rounds.attackerWon(round) ? 1 : 0;
            }
            int lost = rounds.count() - won;
            boolean attackerAlive = world.units().exists(attacker);
            // Бой идёт до трёх потерь одного из двоих, и последний раунд — за победителем.
            assertThat(attackerAlive ? won : lost).isEqualTo(3);
            assertThat(attackerAlive ? lost : won).isEqualTo(3 - world.units().hitPoints(attackerAlive ? attacker : defender));
            assertThat(rounds.attackerWon(rounds.count() - 1)).isEqualTo(attackerAlive);
        }
    }

    @Test
    void sameSeedGivesSameFight() {
        int[] hitPoints = new int[2];
        for (int run = 0; run < 2; run++) {
            World world = world();
            int attacker = world.addUnit(WARRIOR, 0, at(20, 20));
            int defender = world.addUnit(WARRIOR, 1, at(21, 21));
            CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(42));
            hitPoints[run] = world.units().exists(attacker) ? world.units().hitPoints(attacker) : -world.units().hitPoints(defender);
        }
        assertThat(hitPoints[0]).isEqualTo(hitPoints[1]);
    }

    @Test
    void defencelessUnitFallsWithoutAFight() {
        World world = world();
        int attacker = world.addUnit(WARRIOR, 0, at(20, 20));
        int worker = world.addUnit(WORKER, 1, at(21, 21));

        assertThat(CombatRules.winChance(world, attacker, at(21, 21))).isEqualTo(1);
        CombatRules.attack(world, attacker, at(21, 21), new SplittableRandom(1));

        assertThat(world.units().exists(worker)).isFalse();
        // У гражданского юнита здоровья нет, и бой с ним обходится без раундов.
        int other = world.addUnit(WORKER, 1, at(25, 25));
        assertThat(world.units().maxHitPoints(other)).isZero();
        assertThat(world.units().hitPoints(other)).isZero();
        assertThat(world.units().hitPoints(attacker)).isEqualTo(3);
    }

    @Test
    void woundedUnitHealsWhileItRests() {
        World world = world();
        int resting = world.addUnit(WARRIOR, 0, at(20, 20));
        int walking = world.addUnit(WARRIOR, 0, at(10, 10));
        world.units().setHitPoints(resting, 1);
        world.units().setHitPoints(walking, 1);
        UnitMovement.move(world, walking, at(11, 11));

        UnitTurn.endTurn(world);
        assertThat(world.units().hitPoints(resting)).isEqualTo(2);
        assertThat(world.units().hitPoints(walking)).isEqualTo(1);

        UnitTurn.endTurn(world);
        UnitTurn.endTurn(world);
        assertThat(world.units().hitPoints(resting)).isEqualTo(3);
    }

    @Test
    void emptyEnemyCityFallsToACombatUnitThatWalksIn() {
        World world = world();
        int capital = CityFounding.found(world, 1, at(20, 20), "Capital");
        int second = CityFounding.found(world, 1, at(26, 20), "Second");
        world.cities().setShieldStock(capital, 7);
        int guard = world.addUnit(WARRIOR, 1, at(20, 20));
        int worker = world.addUnit(WORKER, 0, at(19, 21));
        int warrior = world.addUnit(WARRIOR, 0, at(21, 21));

        // Пока в городе стоит защитник, войти нельзя; безоружному — никогда.
        assertThat(UnitMovement.canMove(world, warrior, at(20, 20))).isEqualTo(Move.FOREIGN);
        world.removeUnit(guard);
        assertThat(UnitMovement.canMove(world, worker, at(20, 20))).isEqualTo(Move.FOREIGN);

        assertThat(UnitMovement.move(world, warrior, at(20, 20))).isEqualTo(Move.OK);

        assertThat(world.cities().owner(capital)).isZero();
        assertThat(world.units().tile(warrior)).isEqualTo(at(20, 20));
        assertThat(world.tileOwner(at(21, 21))).isZero();
        assertThat(world.cities().isCapital(capital)).isFalse();
        assertThat(world.cities().isCapital(second)).isTrue();
        assertThat(world.cities().shieldStock(capital)).isZero();
        assertThat(world.cities().build(capital)).isEqualTo(WARRIOR);
        assertThat(CityWorkers.workingCitizens(world, capital)).isEqualTo(1);
        assertThat(world.cities().owner(second)).isEqualTo(1);
    }
}
