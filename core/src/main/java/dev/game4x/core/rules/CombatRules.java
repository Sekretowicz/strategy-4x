package dev.game4x.core.rules;

import dev.game4x.core.combat.CombatCalculator;
import dev.game4x.core.combat.CombatContext;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.random.RandomGenerator;

/**
 * Бой на карте по правилам Civ3: юнит нападает на соседнюю клетку с чужими юнитами, ему отвечает
 * лучший защитник стопки, и они бьются раундами, пока у одного не кончится здоровье. Дипломатии
 * ещё нет, поэтому чужой — значит враг.
 *
 * <p>Шансы и выбор защитника — чистые функции; мир меняет только {@link #attack}, и случайность
 * в него приходит явно переданным генератором.
 */
public final class CombatRules {

    /** Почему юнит не может напасть на клетку; {@link #OK} — может. */
    public enum Attack {
        OK,
        /** Такого юнита нет. */
        NO_UNIT,
        /** Клетка не соседняя. */
        NOT_ADJACENT,
        /** В этом ходу очков движения не осталось. */
        NO_MOVES,
        /** На клетке нет чужих юнитов. */
        NO_ENEMY,
        /** Юнит не умеет нападать: сила атаки ноль или он летает (бомбардировок пока нет). */
        CANNOT_ATTACK,
        /** Сухопутный не нападает на воду, корабль — на сушу. */
        TERRAIN
    }

    /**
     * Ход боя для того, кто хочет его показать: кто выиграл каждый раунд. Заполняется в
     * {@link #attack(World, int, int, RandomGenerator, Rounds)}; на исход не влияет.
     */
    public static final class Rounds {
        /** Больше раундов не запоминается; столько не наберётся и у армии. */
        public static final int MAX = 64;
        private long attackerWon;
        private int count;

        /** Сколько раундов длился бой. */
        public int count() {
            return count;
        }

        /** Выиграл ли нападающий раунд с этим номером (с нуля). */
        public boolean attackerWon(int round) {
            return (attackerWon >>> round & 1) != 0;
        }
    }

    private CombatRules() {
    }

    /** Может ли юнит прямо сейчас напасть на клетку. */
    public static Attack canAttack(World world, int unit, int tile) {
        if (!world.unitExists(unit)) {
            return Attack.NO_UNIT;
        }
        if (world.map().grid().distance(world.unitTile(unit), tile) != 1) {
            return Attack.NOT_ADJACENT;
        }
        if (!hasEnemy(world, world.unitOwner(unit), tile)) {
            return Attack.NO_ENEMY;
        }
        UnitDef def = world.unitDef(unit);
        if (def.attack() <= 0 || def.tags().contains(UnitRules.TAG_AIR)) {
            return Attack.CANNOT_ATTACK;
        }
        if (world.map().isWater(tile) != def.tags().contains(UnitRules.TAG_SEA)) {
            return Attack.TERRAIN;
        }
        if (world.unitMoves(unit) <= 0) {
            return Attack.NO_MOVES;
        }
        return Attack.OK;
    }

    /** Стоят ли на клетке юниты не этого игрока. В стопке все юниты одного владельца. */
    public static boolean hasEnemy(World world, int player, int tile) {
        int first = world.firstUnitAt(tile);
        return first != World.NONE && world.unitOwner(first) != player;
    }

    /**
     * Кто из стопки на клетке ответит на нападение: тот, против кого у нападающего меньше всего
     * шансов; при равных — тот, кто встал на клетку раньше.
     *
     * @return номер юнита или {@link World#NONE}, если клетка пуста
     */
    public static int defender(World world, int attacker, int tile) {
        int best = World.NONE;
        double bestChance = 2;
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            double chance = CombatCalculator.attackerWinProbability(context(world, attacker, unit));
            if (chance < bestChance) {
                bestChance = chance;
                best = unit;
            }
        }
        return best;
    }

    /**
     * Прибавка к защите в процентах от того, где стоит защитник и откуда на него нападают: рельеф
     * клетки, размер города на ней, река между клетками. Кораблю и самолёту суша не помогает.
     */
    public static int defenseBonusPercent(World world, int from, int tile, int defender) {
        UnitDef def = world.unitDef(defender);
        if (def.tags().contains(UnitRules.TAG_SEA) || def.tags().contains(UnitRules.TAG_AIR)) {
            return 0;
        }
        WorldMap map = world.map();
        GameRules rules = world.rules();
        int percent = map.defenseBonusPercent(tile);
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            int population = world.cityPopulation(city);
            percent += population <= rules.townMaxSize() ? rules.townDefensePercent()
                    : population <= rules.cityMaxSize() ? rules.cityDefensePercent() : rules.metropolisDefensePercent();
        }
        if (map.rivers().between(from, tile)) {
            percent += rules.riverDefensePercent();
        }
        return percent;
    }

    private static CombatContext context(World world, int attacker, int defender) {
        return new CombatContext(world.unitDef(attacker), world.unitHitPoints(attacker), 0,
                world.unitDef(defender), world.unitHitPoints(defender),
                defenseBonusPercent(world, world.unitTile(attacker), world.unitTile(defender), defender));
    }

    /**
     * Шанс нападающего победить, если он нападёт на клетку сейчас: против того, кто ему ответит.
     *
     * @return вероятность от 0 до 1; -1, если напасть нельзя (почему — {@link #canAttack})
     */
    public static double winChance(World world, int unit, int tile) {
        if (canAttack(world, unit, tile) != Attack.OK) {
            return -1;
        }
        return CombatCalculator.attackerWinProbability(context(world, unit, defender(world, unit, tile)));
    }

    /**
     * Нападение. Раунд за раундом один из двоих теряет очко здоровья: нападающий выигрывает раунд
     * с вероятностью A / (A + D). Проигравший бой исчезает, победитель остаётся с тем здоровьем,
     * что уцелело. Нападение стоит одно очко движения. Если нападающий победил и клетка опустела,
     * он тут же занимает её (а с нею и город, если тот там стоит); когда в стопке остались другие
     * защитники или стоять на клетке он не может — остаётся на месте.
     *
     * @param random источник случайности; при одном и том же состоянии генератора исход тот же
     * @return {@link Attack#OK}, если бой состоялся (кто уцелел — видно по {@link World#unitExists});
     *         иначе причина отказа, и ничего не меняется
     */
    public static Attack attack(World world, int unit, int tile, RandomGenerator random) {
        return attack(world, unit, tile, random, null);
    }

    /**
     * То же нападение, но ход боя по раундам записывается в {@code rounds}.
     *
     * @param rounds куда записать раунды; {@code null} — не записывать
     */
    public static Attack attack(World world, int unit, int tile, RandomGenerator random, Rounds rounds) {
        if (rounds != null) {
            rounds.count = 0;
            rounds.attackerWon = 0;
        }
        Attack verdict = canAttack(world, unit, tile);
        if (verdict != Attack.OK) {
            return verdict;
        }
        int defender = defender(world, unit, tile);
        CombatContext context = context(world, unit, defender);
        double attack = CombatCalculator.attackStrength(context);
        double defense = CombatCalculator.defenseStrength(context);
        int attackerHp = world.unitHitPoints(unit);
        int defenderHp = world.unitHitPoints(defender);
        while (attackerHp > 0 && defenderHp > 0) {
            // Беззащитный проигрывает каждый раунд, не тратя случайных чисел.
            boolean won = defense <= 0 || random.nextDouble() * (attack + defense) < attack;
            if (won) {
                defenderHp--;
            } else {
                attackerHp--;
            }
            if (rounds != null && rounds.count < Rounds.MAX) {
                rounds.attackerWon |= (won ? 1L : 0L) << rounds.count;
                rounds.count++;
            }
        }
        if (attackerHp > 0) {
            world.removeUnit(defender);
            world.setUnitHitPoints(unit, attackerHp);
            world.setUnitMoves(unit, world.unitMoves(unit) - 1);
            if (world.firstUnitAt(tile) == World.NONE && UnitRules.canStand(world, unit, tile) == UnitRules.Move.OK) {
                if (UnitRules.canCapture(world, unit, tile)) {
                    CityRules.capture(world, world.cityAt(tile), world.unitOwner(unit));
                }
                world.setUnitTile(unit, tile);
            }
        } else {
            world.removeUnit(unit);
            world.setUnitHitPoints(defender, defenderHp);
        }
        return Attack.OK;
    }
}
