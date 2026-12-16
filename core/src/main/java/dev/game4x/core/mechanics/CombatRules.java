package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.combat.CombatCalculator;
import dev.game4x.core.combat.CombatContext;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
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
        TERRAIN,
        /** С борта корабля в море нападает только морская пехота ({@link UnitTags#TAG_AMPHIBIOUS}). */
        FROM_SHIP,
        /** Мир с хозяином юнитов задан сценарием навсегда ({@link DiplomacyRules#lockedPeace}). */
        ALLY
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
        private int retreated;
        private boolean promoted;
        private int captured;

        /** Никто не отступал: бой шёл до гибели одного из двоих. */
        public static final int NOBODY = 0;
        public static final int ATTACKER = 1;
        public static final int DEFENDER = 2;

        /** Кто вышел из боя живым, отступив: {@link #NOBODY}, {@link #ATTACKER} или {@link #DEFENDER}. */
        public int retreated() {
            return retreated;
        }

        /** Поднялся ли победитель на следующий уровень опыта. */
        public boolean promoted() {
            return promoted;
        }

        /** Сколько юнитов взято в плен без боя; тогда раундов не было. */
        public int captured() {
            return captured;
        }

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
        if (!world.units().exists(unit)) {
            return Attack.NO_UNIT;
        }
        if (world.map().grid().distance(world.units().tile(unit), tile) != 1) {
            return Attack.NOT_ADJACENT;
        }
        if (!hasEnemy(world, world.units().owner(unit), tile)) {
            return Attack.NO_ENEMY;
        }
        if (DiplomacyRules.lockedPeace(world, world.units().owner(unit), world.units().owner(world.units().firstAt(tile)))) {
            return Attack.ALLY;
        }
        UnitDef def = world.units().def(unit);
        if (def.attack() <= 0 || def.tags().contains(UnitTags.TAG_AIR)) {
            return Attack.CANNOT_ATTACK;
        }
        if (world.map().isWater(tile) != def.tags().contains(UnitTags.TAG_SEA)) {
            return Attack.TERRAIN;
        }
        if (TransportRules.atSea(world, unit) && !def.tags().contains(UnitTags.TAG_AMPHIBIOUS)) {
            return Attack.FROM_SHIP;
        }
        if (world.units().moves(unit) <= 0) {
            return Attack.NO_MOVES;
        }
        return Attack.OK;
    }

    /** Берётся ли юнит в плен: это рабочий — умеет хоть одну работу на клетке. */
    public static boolean capturable(UnitDef def) {
        for (String tag : def.tags()) {
            if (tag.startsWith(WorkRules.TAG_PREFIX)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Кончится ли нападение пленом, а не боем: лучший защитник клетки беззащитен (значит, беззащитны
     * все), среди стоящих там есть рабочий, а нападает сухопутный юнит игрока. Варвары пленных не берут.
     */
    private static boolean capturing(World world, int unit, int defender) {
        UnitDef def = world.units().def(unit);
        if (world.units().def(defender).defense() > 0 || world.units().owner(unit) == world.barbarianPlayer()
                || def.tags().contains(UnitTags.TAG_SEA) || def.tags().contains(UnitTags.TAG_AIR)) {
            return false;
        }
        for (int other = world.units().firstAt(world.units().tile(defender)); other != World.NONE; other = world.units().next(other)) {
            if (capturable(world.units().def(other)) && !TransportRules.atSea(world, other)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Беззащитная стопка достаётся нападающему: рабочие переходят к нему — без приказа, работы и очков
     * движения, но со своей национальностью, — остальные гибнут. Нападающий тратит очко и входит на клетку.
     *
     * @return сколько юнитов взято в плен
     */
    private static int capture(World world, int unit, int tile) {
        int owner = world.units().owner(unit);
        int loser = world.units().owner(world.units().firstAt(tile));
        int taken = 0;
        UnitOrders.wake(world, unit);
        for (int other = world.units().firstAt(tile), next; other != World.NONE; other = next) {
            next = world.units().next(other);
            if (!world.units().exists(other)) {
                // Пропал вместе с кораблём, убранным шагом раньше.
                continue;
            }
            if (capturable(world.units().def(other)) && !TransportRules.atSea(world, other)) {
                world.setUnitOwner(other, owner);
                world.units().setMoves(other, 0);
                world.units().setJob(other, 0);
                world.units().setOrder(other, UnitOrder.NONE.ordinal(), World.NONE, 0);
                taken++;
            } else {
                world.removeUnit(other);
            }
        }
        world.units().setMoves(unit, Math.max(0, world.units().moves(unit) - world.moveScale()));
        // Защитников на клетке не было, а пленные уже свои: чужой город под ними взят. Спрашивать
        // UnitMovement.canCapture нельзя — он ждёт пустой клетки, а на ней стоят пленные.
        int city = world.cityAt(tile);
        if (city != World.NONE && world.cities().owner(city) != owner) {
            CityTransfer.capture(world, city, owner);
        }
        if (UnitMovement.canStand(world, unit, tile) == UnitMovement.Move.OK) {
            TransportRules.relocate(world, unit, tile);
            BarbarianRules.disperse(world, unit);
            WorkRules.overrun(world, unit);
        }
        // Среди погибших мог быть король.
        VictoryRules.settle(world, loser);
        return taken;
    }

    /** Стоят ли на клетке юниты не этого игрока. В стопке все юниты одного владельца. */
    public static boolean hasEnemy(World world, int player, int tile) {
        int first = world.units().firstAt(tile);
        return first != World.NONE && world.units().owner(first) != player;
    }

    /**
     * Кто из стопки на клетке ответит на нападение: тот, против кого у нападающего меньше всего
     * шансов; при равных — тот, кто встал на клетку раньше. Груз корабля в море не защищается.
     *
     * @return номер юнита или {@link World#NONE}, если клетка пуста
     */
    public static int defender(World world, int attacker, int tile) {
        int best = World.NONE;
        double bestChance = 2;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (TransportRules.atSea(world, unit)) {
                continue;
            }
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
     * клетки, размер города на ней и его постройки (стены), крепость на клетке без города, река
     * между клетками и то, что защитник укрепился. Кораблю и самолёту суша не помогает.
     */
    public static int defenseBonusPercent(World world, int from, int tile, int defender) {
        UnitDef def = world.units().def(defender);
        if (def.tags().contains(UnitTags.TAG_SEA) || def.tags().contains(UnitTags.TAG_AIR)) {
            return 0;
        }
        WorldMap map = world.map();
        GameRules rules = world.rules();
        int percent = map.defenseBonusPercent(tile);
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            int population = world.cities().population(city);
            percent += population <= rules.townMaxSize() ? rules.townDefensePercent()
                    : population <= rules.cityMaxSize() ? rules.cityDefensePercent() : rules.metropolisDefensePercent();
            percent += BuildingRules.percent(world, city, Stat.DEFENSE);
        } else if (WorkRules.has(world, tile, Job.FORTRESS)) {
            percent += rules.fortressDefensePercent();
        }
        if (world.units().order(defender) == UnitOrder.FORTIFY.ordinal()) {
            percent += rules.fortifyDefensePercent();
        }
        if (map.rivers().between(from, tile)) {
            percent += rules.riverDefensePercent();
        }
        return percent;
    }

    /**
     * Шанс свежего юнита такого типа победить того, кто ответит ему на клетке, — где бы тот юнит ни стоял
     * (река не в счёт). Для оценок ИИ: суммы сил обещают успех и там, где каждый бой по отдельности безнадёжен.
     *
     * @return вероятность от 0 до 1; единица, если защищаться на клетке некому
     */
    public static double odds(World world, UnitDef type, int tile) {
        double worst = 1;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (TransportRules.atSea(world, unit)) {
                continue;
            }
            worst = Math.min(worst, CombatCalculator.attackerWinProbability(new CombatContext(type, type.hitPoints(),
                    0, world.units().def(unit), world.units().hitPoints(unit),
                    defenseBonusPercent(world, tile, tile, unit))));
        }
        return worst;
    }

    /** Грубая сила юнита в нападении: здоровье на атаку. Для оценок, не для боя. */
    public static int attackPower(World world, int unit) {
        return world.units().hitPoints(unit) * world.units().def(unit).attack();
    }

    /**
     * Грубая сила обороны клетки: по всем юнитам на ней, кроме груза кораблей в море, здоровье на защиту с прибавками клетки
     * (рельеф, город, стены, крепость, укрепление; без реки — она зависит от того, откуда нападают).
     * Для оценок, не для боя: сравнивать с суммой {@link #attackPower} нападающих.
     */
    public static int defensePower(World world, int tile) {
        int power = 0;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (TransportRules.atSea(world, unit)) {
                continue;
            }
            power += world.units().hitPoints(unit) * world.units().def(unit).defense()
                    * (100 + defenseBonusPercent(world, tile, tile, unit)) / 100;
        }
        return power;
    }

    /** Шанс юнита отступить из боя с этим противником: он есть только у быстрого против медленного. */
    private static int retreatPercent(World world, int unit, int opponent) {
        GameRules rules = world.rules();
        if (rules.experience().isEmpty() || world.units().def(unit).moves() <= 1 || world.units().def(opponent).moves() > 1) {
            return 0;
        }
        return rules.experience().get(world.units().level(unit)).retreatPercent();
    }

    /** Клетка за защитником, если смотреть от нападающего: туда он отступает. */
    private static int tileBehind(World world, int from, int tile) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            if (neighbors[from * directions + d] == tile) {
                return neighbors[tile * directions + d];
            }
        }
        return GridTopology.NO_TILE;
    }

    /**
     * Победитель боя с шансом своего уровня поднимается на следующий и получает очко здоровья.
     * Варвары опыта не набирают.
     *
     * @return поднялся ли
     */
    static boolean promote(World world, int unit, RandomGenerator random) {
        GameRules rules = world.rules();
        int level = world.units().level(unit);
        if (level + 1 >= rules.experience().size() || world.units().owner(unit) == world.barbarianPlayer()) {
            return false;
        }
        CivDef civ = world.players().playerCiv(world.units().owner(unit));
        int chance = rules.experience().get(level).promotionPermille()
                * (civ != null && civ.traits().contains(CivDef.MILITARISTIC) ? 2 : 1);
        if (random.nextInt(1000) >= chance) {
            return false;
        }
        world.units().setLevel(unit, level + 1);
        world.units().setHitPoints(unit, Math.min(world.units().maxHitPoints(unit), world.units().hitPoints(unit) + 1));
        return true;
    }

    private static CombatContext context(World world, int attacker, int defender) {
        return context(world, attacker, world.units().tile(attacker), defender);
    }

    /** Бой нападающего, бьющего с клетки {@code from}: от неё зависит прибавка защитнику (река между клетками). */
    private static CombatContext context(World world, int attacker, int from, int defender) {
        return new CombatContext(world.units().def(attacker), world.units().hitPoints(attacker),
                barbarianBanePercent(world, attacker, defender), world.units().def(defender), world.units().hitPoints(defender),
                defenseBonusPercent(world, from, world.units().tile(defender), defender)
                        + barbarianBanePercent(world, defender, attacker));
    }

    /** Прибавка к силе юнита в бою с варваром от чудес владельца ({@link Stat#VS_BARBARIANS}: Великая стена). */
    private static int barbarianBanePercent(World world, int unit, int opponent) {
        int owner = world.units().owner(unit);
        return world.units().owner(opponent) == world.barbarianPlayer() && owner < world.playerCount()
                ? BuildingRules.empirePercent(world, owner, Stat.VS_BARBARIANS) : 0;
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
     * Шанс нападающего победить, если он дойдёт до клетки {@code from} рядом с целью и нападёт оттуда с тем
     * здоровьем, что у него сейчас: для ИИ, который выбирает, куда выйти и кого бить. Дошёл ли бы он и останутся ли
     * очки на удар — не проверяется.
     *
     * @return вероятность от 0 до 1; -1, если оттуда напасть нельзя (не рядом, нет врага, мир, не тот род войск)
     */
    public static double winChanceFrom(World world, int unit, int from, int tile) {
        if (!world.units().exists(unit) || world.map().grid().distance(from, tile) != 1
                || !hasEnemy(world, world.units().owner(unit), tile)
                || DiplomacyRules.lockedPeace(world, world.units().owner(unit), world.units().owner(world.units().firstAt(tile)))) {
            return -1;
        }
        UnitDef def = world.units().def(unit);
        if (def.attack() <= 0 || def.tags().contains(UnitTags.TAG_AIR)
                || world.map().isWater(tile) != def.tags().contains(UnitTags.TAG_SEA)) {
            return -1;
        }
        int best = World.NONE;
        double chance = 2;
        for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
            if (TransportRules.atSea(world, other)) {
                continue;
            }
            // Ответит тот, против кого шансов меньше всего, — как в defender.
            double odds = CombatCalculator.attackerWinProbability(context(world, unit, from, other));
            if (odds < chance) {
                chance = odds;
                best = other;
            }
        }
        return best == World.NONE ? -1 : chance;
    }

    /**
     * Нападение. Быстрый юнит (ход больше одного) в бою с медленным может отступить, когда
     * у него осталось одно очко здоровья: тогда оба остаются живы. Победитель, убивший противника,
     * может подняться на уровень опыта. Раунд за раундом один из двоих теряет очко здоровья: нападающий выигрывает раунд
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
            rounds.retreated = Rounds.NOBODY;
            rounds.promoted = false;
            rounds.captured = 0;
        }
        Attack verdict = canAttack(world, unit, tile);
        if (verdict != Attack.OK) {
            return verdict;
        }
        int defender = defender(world, unit, tile);
        // Удар по тому, с кем мир, — объявление войны.
        DiplomacyRules.provoke(world, world.units().owner(unit), world.units().owner(defender));
        if (capturing(world, unit, defender)) {
            int taken = capture(world, unit, tile);
            if (rounds != null) {
                rounds.captured = taken;
            }
            return Attack.OK;
        }
        CombatContext context = context(world, unit, defender);
        double attack = CombatCalculator.attackStrength(context);
        double defense = CombatCalculator.defenseStrength(context);
        int attackerHp = world.units().hitPoints(unit);
        int defenderHp = world.units().hitPoints(defender);
        int from = world.units().tile(unit);
        int attackerOwner = world.units().owner(unit);
        int attackerType = world.units().type(unit);
        int defenderOwner = world.units().owner(defender);
        int defenderType = world.units().type(defender);
        // Нападающий выходит из укрытия: его приказ отменён.
        UnitOrders.wake(world, unit);
        // Быстрый юнит в бою с медленным может отступить вместо того, чтобы потерять последнее очко.
        // Защитник отступает на клетку позади себя, если начал бой не с одним очком и стоит не в городе.
        int attackerRetreat = retreatPercent(world, unit, defender);
        int defenderRetreat = defenderHp > 1 && world.cityAt(tile) == World.NONE
                ? retreatPercent(world, defender, unit) : 0;
        int behind = defenderRetreat > 0 ? tileBehind(world, from, tile) : GridTopology.NO_TILE;
        if (behind == GridTopology.NO_TILE || UnitMovement.canStand(world, defender, behind) != UnitMovement.Move.OK) {
            defenderRetreat = 0;
        }
        int retreated = Rounds.NOBODY;
        while (attackerHp > 0 && defenderHp > 0 && retreated == Rounds.NOBODY) {
            // Беззащитный проигрывает каждый раунд, не тратя случайных чисел.
            boolean won = defense <= 0 || random.nextDouble() * (attack + defense) < attack;
            if (won && defenderHp == 1 && defenderRetreat > 0 && random.nextInt(100) < defenderRetreat) {
                retreated = Rounds.DEFENDER;
            } else if (!won && attackerHp == 1 && attackerRetreat > 0 && random.nextInt(100) < attackerRetreat) {
                retreated = Rounds.ATTACKER;
            } else if (won) {
                defenderHp--;
            } else {
                attackerHp--;
            }
            if (rounds != null && rounds.count < Rounds.MAX) {
                rounds.attackerWon |= (won ? 1L : 0L) << rounds.count;
                rounds.count++;
            }
        }
        if (rounds != null) {
            rounds.retreated = retreated;
        }
        if (retreated == Rounds.ATTACKER) {
            world.units().setHitPoints(unit, attackerHp);
            world.units().setHitPoints(defender, defenderHp);
            world.units().setMoves(unit, Math.max(0, world.units().moves(unit) - world.moveScale()));
            return Attack.OK;
        }
        if (attackerHp > 0) {
            if (retreated == Rounds.DEFENDER) {
                world.units().setHitPoints(defender, defenderHp);
                TransportRules.relocate(world, defender, behind);
                UnitOrders.wake(world, defender);
            } else {
                world.removeUnit(defender);
            }
            world.units().setHitPoints(unit, attackerHp);
            if (retreated == Rounds.NOBODY && promote(world, unit, random) && rounds != null) {
                rounds.promoted = true;
            }
            world.units().setMoves(unit, Math.max(0, world.units().moves(unit) - world.moveScale()));
            if (world.units().firstAt(tile) == World.NONE && UnitMovement.canStand(world, unit, tile) == UnitMovement.Move.OK) {
                if (UnitMovement.canCapture(world, unit, tile)) {
                    CityTransfer.capture(world, world.cityAt(tile), world.units().owner(unit));
                }
                TransportRules.relocate(world, unit, tile);
                BarbarianRules.disperse(world, unit);
                WorkRules.overrun(world, unit);
            }
            if (retreated == Rounds.NOBODY) {
                VictoryRules.unitDefeated(world, attackerOwner, defenderOwner, defenderType);
            }
        } else {
            world.removeUnit(unit);
            world.units().setHitPoints(defender, defenderHp);
            if (promote(world, defender, random) && rounds != null) {
                rounds.promoted = true;
            }
            VictoryRules.unitDefeated(world, defenderOwner, attackerOwner, attackerType);
        }
        return Attack.OK;
    }
}
