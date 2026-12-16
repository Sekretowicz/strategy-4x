package dev.game4x.core.ai;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BarbarianRules;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.UnitCommands;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Ход варваров: лагерь, накопивший отряд, отправляет его в набег, а вышедшие в набег идут к цели,
 * нападают, грабят города и разоряют улучшения. Сторож — тот, кто встал в лагерь первым, — из
 * лагеря не уходит. Корабли варваров охотятся на корабли игроков.
 *
 * <p>Цель набега — слабейший город в досягаемости лагеря; случайность сдвигает оценки, чтобы города
 * были разные. Размер отряда под защиту цели не подстраивается: если город отряду не по силам,
 * отряд идёт разорять округу. Восставший лагерь сил не считает.
 *
 * <p>Своего состояния нет: намерение юнита — его приказ {@link UnitOrder#RAID} (клетка-цель — город;
 * без цели — разорять). Случайность — только из переданного генератора: выбор цели и бои. Мир
 * меняется, поэтому вызывать последовательно: после ходов игроков, перед концом хода.
 */
public final class BarbarianAi {

    /**
     * Прежний порог нападения.
     *
     * @deprecated число переехало в правила: {@link BarbarianParams#attackPercent()}, выводится из агрессивности
     */
    @Deprecated
    private static final double ATTACK_CHANCE = 0.4;
    /**
     * Прежний разброс оценки цели.
     *
     * @deprecated число переехало в правила: {@link BarbarianParams#targetJitter()}
     */
    @Deprecated
    private static final int TARGET_JITTER = 50;
    /** Метка приказа «набег»: юнит из восставшего лагеря нападает, не считая шансов. */
    private static final int RECKLESS = 1;
    /** Больше стольких действий за ход юнит не делает: защита от зацикливания. */
    private static final int MAX_ACTIONS = 32;

    private BarbarianAi() {
    }

    /**
     * Варвары делают всё, что собирались в этом ходу.
     *
     * @param scratch рабочая память поиска пути этого потока
     */
    public static void playTurn(World world, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                RandomGenerator random) {
        playTurn(world, pathfinder, scratch, random, MilitaryTrace.NONE);
    }

    /**
     * То же, но о боях варваров узнаёт трасса ({@link MilitaryTrace#battle}).
     */
    public static void playTurn(World world, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                RandomGenerator random, MilitaryTrace trace) {
        if (!world.rules().barbarians().active()) {
            return;
        }
        for (int camp = 0; camp < world.barbarians().campCount(); camp++) {
            launch(world, camp, pathfinder, scratch, random);
        }
        int barbarians = world.barbarianPlayer();
        // Отряд из лагеря идёт к одной цели: путь ищется раз на клетку, остальные берут готовый.
        SharedPaths paths = new SharedPaths();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != barbarians) {
                continue;
            }
            if (world.units().def(unit).tags().contains(UnitTags.TAG_SEA)) {
                cruise(world, unit, pathfinder, scratch, random, trace);
            } else if (world.units().order(unit) == UnitOrder.RAID.ordinal()) {
                raid(world, unit, paths, pathfinder, scratch, random, trace);
            }
        }
    }

    /**
     * Корабль варваров охотится на корабли игроков: нападает на соседний, если шансы не хуже
     * {@link BarbarianParams#attackPercent()}, иначе идёт к ближайшему в досягаемости набега, а когда никого нет (или
     * ближайший не по зубам) — плывёт куда придётся. К лагерю не привязан, приказа у него нет.
     */
    private static void cruise(World world, int unit, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                               RandomGenerator random, MilitaryTrace trace) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int range = world.rules().barbarians().raidRange();
        for (int action = 0; action < MAX_ACTIONS && world.units().exists(unit) && world.units().moves(unit) > 0; action++) {
            int tile = world.units().tile(unit);
            int prey = GridTopology.NO_TILE;
            double chance = -1;
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                double odds = next == GridTopology.NO_TILE ? -1 : CombatRules.winChance(world, unit, next);
                if (odds > chance) {
                    chance = odds;
                    prey = next;
                }
            }
            if (chance >= world.rules().barbarians().attackPercent() / 100.0) {
                Forces.fight(world, unit, prey, random, new CombatRules.Rounds(), trace);
                continue;
            }
            // Ближайший корабль игрока на воде; стоящий вплотную уже оценён и оказался не по зубам.
            int target = World.NONE;
            int distance = range + 1;
            for (int other = 0; other < world.units().slots(); other++) {
                if (world.units().exists(other) && world.units().owner(other) != world.barbarianPlayer()
                        && world.map().isWater(world.units().tile(other))) {
                    int far = grid.distance(tile, world.units().tile(other));
                    if (far > 1 && far < distance) {
                        distance = far;
                        target = world.units().tile(other);
                    }
                }
            }
            if (target != World.NONE) {
                int[] path = approach(world, unit, target, pathfinder, scratch);
                if (path.length >= 2 && UnitMovement.move(world, unit, path[1]) == UnitMovement.Move.OK) {
                    continue;
                }
            }
            // Некого догонять: шаг в случайную сторону, первую подходящую по кругу от выпавшей.
            int start = random.nextInt(directions);
            boolean moved = false;
            for (int n = 0; n < directions && !moved; n++) {
                int next = neighbors[tile * directions + (start + n) % directions];
                moved = next != GridTopology.NO_TILE && UnitMovement.move(world, unit, next) == UnitMovement.Move.OK;
            }
            if (!moved) {
                return;
            }
        }
    }

    /**
     * Лагерь с полным отрядом (или восставший) выбирает цель и отправляет в набег всех, кроме сторожа.
     * Пока цели нет, отряд ждёт в лагере.
     */
    private static void launch(World world, int camp, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                               RandomGenerator random) {
        BarbarianParams params = world.rules().barbarians();
        int tile = world.barbarians().campTile(camp);
        boolean risen = world.barbarians().campUprising(camp) == World.CAMP_RISEN;
        int guard = world.units().firstAt(tile);
        if (guard == World.NONE || world.units().next(guard) == World.NONE
                || !risen && BarbarianRules.squad(world, tile) <= params.raidSize()) {
            return;
        }
        int power = 0;
        for (int unit = world.units().next(guard); unit != World.NONE; unit = world.units().next(unit)) {
            power += CombatRules.attackPower(world, unit);
        }
        // Слабейший город, до которого отряд может дойти; оценка каждого завышена на случайную долю.
        int target = World.NONE;
        long best = Long.MAX_VALUE;
        GridTopology grid = world.map().grid();
        for (int city = 0; city < world.cities().count(); city++) {
            int at = world.cities().tile(city);
            if (world.cities().owner(city) == world.barbarianPlayer() || grid.distance(tile, at) > params.raidRange()) {
                continue;
            }
            long score = (CombatRules.defensePower(world, at) + 1L)
                    * (100 + random.nextInt(params.targetJitter() + 1));
            if (score < best && approach(world, world.units().next(guard), at, pathfinder, scratch).length > 0) {
                best = score;
                target = at;
            }
        }
        if (target == World.NONE) {
            return;
        }
        int goal = risen || power >= CombatRules.defensePower(world, target) ? target : World.NONE;
        // Город не по силам, а разорять в досягаемости нечего: отряд ждёт в лагере. Вышедший без дела кончил бы
        // набег сразу (см. raid).
        if (goal == World.NONE && pathToSpoils(world, world.units().next(guard), pathfinder, scratch).length < 2) {
            return;
        }
        for (int unit = world.units().next(guard); unit != World.NONE; unit = world.units().next(unit)) {
            world.units().setOrder(unit, UnitOrder.RAID.ordinal(), goal, risen ? RECKLESS : 0);
        }
        world.barbarians().setCampUprising(camp, risen ? 0 : world.barbarians().campUprising(camp));
    }

    /**
     * Юнит в набеге действует, пока есть чем ходить: грабит, нападает, идёт к цели, разоряет. Без цели и без
     * добычи в досягаемости набег кончен — юнит уходит (исчезает).
     */
    private static void raid(World world, int unit, SharedPaths paths, Pathfinder pathfinder,
                             Pathfinder.Scratch scratch, RandomGenerator random, MilitaryTrace trace) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int goal = world.units().goal(unit);
        int flags = world.units().orderJob(unit);
        // Путь, по которому юнит идёт в этом ходу, и номер клетки в нём, где он стоит: ищется заново, только
        // когда юнит с него сошёл (бой, грабёж) или очередной шаг не удался.
        int[] route = null;
        int at = 0;
        for (int action = 0; action < MAX_ACTIONS && world.units().exists(unit) && world.units().moves(unit) > 0; action++) {
            int tile = world.units().tile(unit);
            // Беззащитный город рядом — грабим и уходим; иначе ищем, на кого рядом выгоднее напасть.
            int prey = GridTopology.NO_TILE;
            double chance = -1;
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next == GridTopology.NO_TILE) {
                    continue;
                }
                if (BarbarianRules.canSack(world, unit, next)) {
                    BarbarianRules.sack(world, unit, next);
                    return;
                }
                double odds = CombatRules.winChance(world, unit, next);
                if (odds > chance) {
                    chance = odds;
                    prey = next;
                }
            }
            if (prey != GridTopology.NO_TILE && ((flags & RECKLESS) != 0
                    || chance >= world.rules().barbarians().attackPercent() / 100.0)) {
                Forces.fight(world, unit, prey, random, new CombatRules.Rounds(), trace);
                // Нападение снимает приказ: набег продолжается.
                if (world.units().exists(unit)) {
                    world.units().setOrder(unit, UnitOrder.RAID.ordinal(), goal, flags);
                }
                continue;
            }
            if (goal != World.NONE && (world.cityAt(goal) == World.NONE || grid.distance(tile, goal) == 1)) {
                // Города больше нет, или дошли, а нападать не стали: не по силам. Дальше — разорять.
                goal = World.NONE;
                world.units().setOrder(unit, UnitOrder.RAID.ordinal(), goal, flags);
            }
            if (goal != World.NONE) {
                if (route == null || at + 1 >= route.length || route[at] != tile) {
                    route = paths.known(world, unit, goal);
                    if (route == null) {
                        route = paths.remember(world, unit, goal, approach(world, unit, goal, pathfinder, scratch));
                    }
                    at = 0;
                }
                if (route.length < 2 || UnitMovement.move(world, unit, route[at + 1]) != UnitMovement.Move.OK) {
                    goal = World.NONE;
                    world.units().setOrder(unit, UnitOrder.RAID.ordinal(), goal, flags);
                    route = null;
                } else {
                    at++;
                }
                continue;
            }
            if (UnitCommands.pillage(world, unit) == UnitCommands.Pillage.OK) {
                world.units().setOrder(unit, UnitOrder.RAID.ordinal(), goal, flags);
                continue;
            }
            // К ближайшей добыче — по пути, пока она там есть: искать её заново значит обойти всю округу.
            if (route == null || at + 1 >= route.length || route[at] != tile
                    || world.tileImprovements(route[route.length - 1]) == 0) {
                route = pathToSpoils(world, unit, pathfinder, scratch);
                at = 0;
                if (route.length < 2) {
                    // Разорять в досягаемости нечего: набег кончился, варвар уходит, как с добычей. Иначе он
                    // стоял бы у города без дела сколько угодно, а вся земля вокруг была бы опасной для рабочих
                    // (плейтест ancient-31: Персия 150 ходов с одним городом и без улучшений).
                    world.removeUnit(unit);
                    return;
                }
            }
            if (route.length < 2 || UnitMovement.move(world, unit, route[at + 1]) != UnitMovement.Move.OK) {
                return;
            }
            at++;
        }
    }

    /**
     * Путь юнита к городу (или к клетке с чужим кораблём): до ближайшей соседней с ним клетки, где юнит
     * может встать (на саму клетку не войти). Пустой — подойти нельзя; из одной клетки — юнит уже рядом.
     */
    private static int[] approach(World world, int unit, int cityTile, Pathfinder pathfinder,
                                  Pathfinder.Scratch scratch) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.units().tile(unit);
        long tried = 0;
        for (int n = 0; n < directions; n++) {
            // Соседние клетки — от ближней к юниту; при равенстве — по порядку направлений.
            int nearest = -1;
            for (int d = 0; d < directions; d++) {
                int next = neighbors[cityTile * directions + d];
                if ((tried >>> d & 1) == 0 && next != GridTopology.NO_TILE && (nearest < 0 || grid.distance(from, next)
                        < grid.distance(from, neighbors[cityTile * directions + nearest]))) {
                    nearest = d;
                }
            }
            if (nearest < 0) {
                break;
            }
            tried |= 1L << nearest;
            int next = neighbors[cityTile * directions + nearest];
            if (next == from) {
                return new int[] {from};
            }
            if (UnitMovement.canStand(world, unit, next) == UnitMovement.Move.OK) {
                int[] path = UnitMovement.path(world, unit, next, pathfinder, scratch);
                if (path.length > 0) {
                    return path;
                }
            }
        }
        return new int[0];
    }

    /**
     * Путь юнита к ближайшей клетке, которую можно разорить: с улучшениями, не под городом, в
     * досягаемости набега. Пустой — разорять нечего или юнит этого не умеет.
     */
    private static int[] pathToSpoils(World world, int unit, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (!world.units().def(unit).tags().contains(UnitTags.TAG_PILLAGE)) {
            return new int[0];
        }
        GridTopology grid = world.map().grid();
        int from = world.units().tile(unit);
        int range = world.rules().barbarians().raidRange();
        int nearest = World.NONE;
        int distance = range + 1;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (world.tileImprovements(tile) != 0 && world.cityAt(tile) == World.NONE && tile != from
                    && grid.distance(from, tile) < distance
                    && UnitMovement.canStand(world, unit, tile) == UnitMovement.Move.OK) {
                nearest = tile;
                distance = grid.distance(from, tile);
            }
        }
        return nearest == World.NONE ? new int[0] : UnitMovement.path(world, unit, nearest, pathfinder, scratch);
    }
}
