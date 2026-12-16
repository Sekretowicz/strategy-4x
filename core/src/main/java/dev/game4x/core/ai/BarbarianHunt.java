package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Поход на лагерь варваров — дело на время, когда важнее нет: игрок ни с кем не воюет, ни один его военный
 * замысел не выступил, а свободных бойцов, которых города могут отпустить ({@link ForceRecruiter#spare}) и
 * которых не взял собирающийся замысел (он набирает раньше), хватает на лагерь уже сейчас. Строить войска под поход ИИ не станет: нехватку атаки против варваров и так
 * восполняет производство ({@link MilitaryPower} считает их соперником).
 *
 * <p>Цель — лагерь на материке своего города, не дальше {@link Weights#range} клеток от ближайшего своего
 * города, до которого можно дойти посуху ({@link LandReach}); лучший — ближний к своим границам, ближний к
 * месту сбора и слабый. Лагерь у самых границ ({@link Weights#urgentBorder}) — угроза своей земле: на него идут и
 * во время войны и замыслов, если есть кем. Отряд собирается в
 * ближайшем к лагерю своём городе, выступает, набрав {@code launchPercent} нужной атаки, идёт стопкой
 * ({@link StackAssault#march}) и бьёт по лагерю, пока шансы хорошие; опустевший лагерь занимает первый,
 * кто может войти, — лагерь разорён, игрок получает золото. Поход бросается, когда началась война, когда
 * у выступившего отряда осталось меньше {@code abortPercent} нужной атаки (у собирающегося — {@link Weights#holdPercent})
 * и когда у стен ни у кого нет шанса. Замысел помнят приказы {@link UnitOrder#HUNT} с клеткой лагеря; своего состояния нет. Варваров,
 * подошедших к самому городу, бьют и без похода — вылазкой ({@link #sally}).
 */
final class BarbarianHunt {

    /**
     * Числа походов на варваров.
     *
     * @param range      лагерь не дальше стольких клеток от своего города
     * @param campValue  во сколько атаки ценится разорённый лагерь при выборе цели: чем больше, тем меньше
     *                   значат путь и сила лагеря
     * @param borderReach  лагерь ближе стольких шагов к своим границам ценится выше — тем выше, чем ближе:
     *                   вплотную к границам — в {@code borderReach + 1} раз
     * @param urgentBorder лагерь не дальше стольких шагов от своих границ — угроза своей земле: поход на него не
     *                   ждёт ни мира, ни конца военных замыслов
     * @param holdPercent  задуманный, но не выступивший отряд не распускается, пока у него не меньше такой доли
     *                   нужной атаки (выступает он всё равно с {@code launchPercent}): лагерь крепнет, бойцов забирают,
     *                   и без запаса поход бросался бы и задумывался снова каждые несколько ходов
     */
    record Weights(int range, int campValue, int borderReach, int urgentBorder, int holdPercent) {
        static final Weights DEFAULT = new Weights(10, 40, 6, 2, 60);
    }

    private final MilitaryAi.Weights military;
    private final Weights weights;

    BarbarianHunt(MilitaryAi.Weights military, Weights weights) {
        this.military = military;
        this.weights = weights;
    }

    /** Лагерь, на который игрок идёт сейчас: клетка из приказа первого его юнита в походе; {@link World#NONE} — похода нет. */
    static int current(World world, int player) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player
                    && world.units().order(unit) == UnitOrder.HUNT.ordinal()) {
                return world.units().goal(unit);
            }
        }
        return World.NONE;
    }

    /**
     * Ведёт замысел до приказов производства: конченый снимается, идущий добирает бойцов, новый выбирается.
     *
     * @param allowed нет дел важнее: ни войны, ни выступившего военного замысла; иначе поход идёт только на лагерь у
     *                самых границ ({@link Weights#urgentBorder}), а ещё не выступивший отряд на другой лагерь распускается
     */
    void prepare(World world, int player, boolean allowed, MilitaryTrace trace) {
        int target = current(world, player);
        if (target != World.NONE) {
            if (world.barbarians().campAt(target) == World.NONE) {
                release(world, player, target);
                trace.huntEnded(player, target, true);
                target = World.NONE;
            } else {
                // Ещё не выступивший отряд сначала добирает бойцов, потом сверяется с силой лагеря: лагерь
                // крепнет, пока отряд собирается, и иначе поход бросался бы и тут же задумывался снова.
                int muster = muster(world, player, target);
                boolean allowedHere = allowed || urgent(world, player, target);
                if (allowedHere && !launched(world, player, target) && muster != World.NONE) {
                    recruit(world, player, target, muster, need(world, target));
                }
                if (alive(world, player, target, allowedHere)) {
                    return;
                }
                release(world, player, target);
                trace.huntEnded(player, target, false);
                target = World.NONE;
            }
        }
        int camp = choose(world, player, allowed);
        if (camp == World.NONE) {
            return;
        }
        long need = need(world, camp);
        recruit(world, player, camp, muster(world, player, camp), need);
        // Набрали меньше, чем нужно для выступления, — на поход сейчас не хватает: ждать постройки ради
        // варваров ИИ не станет.
        if (Forces.power(world, player, UnitOrder.HUNT, camp) * 100 < need * military.launchPercent()) {
            release(world, player, camp);
            return;
        }
        trace.huntPlanned(player, camp, members(world, player, camp));
    }

    /** Отряд делает ход: сбор, марш стопкой, удары по лагерю. */
    void command(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                 RandomGenerator random, MilitaryTrace trace) {
        int target = current(world, player);
        if (target == World.NONE || world.barbarians().campAt(target) == World.NONE) {
            return;
        }
        int muster = muster(world, player, target);
        if (muster != World.NONE) {
            gather(world, player, target, muster, pathfinder, scratch);
        }
        StackAssault.march(world, player, UnitOrder.HUNT, target, pathfinder, scratch);
        strike(world, player, target, random, trace);
    }

    /**
     * Вылазка: варваров на земле своего города (не дальше {@code workRadius} от него) бьют бойцы этого города,
     * которых он может отпустить ({@link ForceRecruiter#spare}) и которые дойдут до них и ударят в этот же ход, —
     * по одному, пока шанс не ниже {@code attackPermille}; из пар «боец — цель» берётся лучший шанс, при равном —
     * ближний путь. Не ждёт ни мира, ни конца замыслов: это защита своего города, а не поход. Раньше били только
     * стоящих вплотную, и отряд в двух шагах от города держал опасной для рабочих всю его землю (плейтест
     * ancient-31). Вышедший боец возвращается в город следующим ходом, как всякий свободный боец вне города.
     */
    void sally(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch, RandomGenerator random,
               MilitaryTrace trace) {
        int barbarians = world.barbarianPlayer();
        if (world.units().countOf(barbarians) == 0) {
            return;
        }
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int radius = world.rules().workRadius();
        Reach reach = null;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != player || !barbarianNear(world, world.cities().tile(city), radius)) {
                continue;
            }
            int home = world.cities().tile(city);
            while (true) {
                int best = World.NONE;
                int bestTarget = GridTopology.NO_TILE;
                int bestStand = GridTopology.NO_TILE;
                int bestCost = Integer.MAX_VALUE;
                double bestChance = 0;
                for (int unit = world.units().firstAt(home); unit != World.NONE; unit = world.units().next(unit)) {
                    if (!Forces.free(world, player, unit) || !Forces.attacker(world.units().def(unit))
                            || world.units().moves(unit) <= 0
                            || !ForceRecruiter.spare(world, player, unit, military.occupationGarrison())) {
                        continue;
                    }
                    if (reach == null) {
                        reach = new Reach(grid);
                    }
                    // Где боец встанет и ещё сможет ударить: на удар нужно хоть одно очко движения.
                    reach.flood(world, unit, world.units().moves(unit) - 1);
                    for (int i = 0; i < reach.count(); i++) {
                        int stand = reach.tile(i);
                        for (int d = 0; d < directions; d++) {
                            int next = neighbors[stand * directions + d];
                            if (next == GridTopology.NO_TILE || grid.distance(home, next) > radius
                                    || world.map().isWater(next) || world.units().firstAt(next) == World.NONE
                                    || world.units().owner(world.units().firstAt(next)) != barbarians) {
                                continue;
                            }
                            double chance = CombatRules.winChanceFrom(world, unit, stand, next);
                            int cost = reach.cost(stand);
                            if (chance * 1000 >= military.attackPermille()
                                    && (chance > bestChance || chance == bestChance && cost < bestCost)) {
                                best = unit;
                                bestTarget = next;
                                bestStand = stand;
                                bestCost = cost;
                                bestChance = chance;
                            }
                        }
                    }
                }
                if (best == World.NONE) {
                    break;
                }
                if (bestStand != home) {
                    int[] path = UnitMovement.path(world, best, bestStand, pathfinder, scratch);
                    for (int i = 1; i < path.length && UnitMovement.move(world, best, path[i]) == UnitMovement.Move.OK; i++) {
                        // Шаги до места удара; разлив обещал, что очки на удар останутся.
                    }
                    if (world.units().tile(best) != bestStand || world.units().moves(best) <= 0) {
                        // Не дошёл (путь перекрыли): до следующего хода город других вылазок не делает.
                        break;
                    }
                }
                Forces.fight(world, best, bestTarget, random, new CombatRules.Rounds(), trace);
            }
        }
    }

    /** Есть ли сухопутный юнит варваров не дальше {@code radius} шагов от клетки. */
    private static boolean barbarianNear(World world, int tile, int radius) {
        GridTopology grid = world.map().grid();
        int barbarians = world.barbarianPlayer();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == barbarians && world.units().land(unit)
                    && grid.distance(tile, world.units().tile(unit)) <= radius) {
                return true;
            }
        }
        return false;
    }

    // ---- Выбор цели

    /** Лучший лагерь: ценность разорения делится на нужную атаку плюс путь. */
    private int choose(World world, int player, boolean calm) {
        GridTopology grid = world.map().grid();
        long bestAttacker = Forces.bestAttacker(world, player);
        int best = World.NONE;
        long bestScore = 0;
        for (int camp = 0; camp < world.barbarians().campCount(); camp++) {
            int tile = world.barbarians().campTile(camp);
            int muster = muster(world, player, tile);
            if (muster == World.NONE || grid.distance(muster, tile) > weights.range()) {
                continue;
            }
            int border = borderDistance(world, player, tile);
            if (!calm && border > weights.urgentBorder()) {
                continue;
            }
            long need = need(world, tile);
            if (need > bestAttacker * military.attackerSlots()) {
                continue;
            }
            // Чем ближе лагерь к своим границам, тем он опаснее и тем выше его цена.
            long score = weights.campValue() * 1_000_000L * (weights.borderReach() + 1 - Math.min(border,
                    weights.borderReach())) / (need + (long) grid.distance(muster, tile) * military.distanceCost() + 1);
            if (score > bestScore && new LandReach(world, player, muster).nextTo(tile)) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /**
     * Сколько шагов от лагеря до ближайшей клетки в границах игрока; дальше {@code borderReach} не ищется —
     * тогда {@code borderReach + 1}.
     */
    private int borderDistance(World world, int player, int camp) {
        GridTopology grid = world.map().grid();
        int reach = weights.borderReach();
        int[] around = new int[(2 * reach + 1) * (2 * reach + 1)];
        int count = grid.area(camp, reach, around);
        int best = reach + 1;
        for (int i = 0; i < count; i++) {
            if (world.tileOwner(around[i]) == player) {
                best = Math.min(best, grid.distance(camp, around[i]));
            }
        }
        return best;
    }

    /** Угрожает ли лагерь своей земле: стоит не дальше {@code urgentBorder} шагов от границ. */
    private boolean urgent(World world, int player, int camp) {
        return borderDistance(world, player, camp) <= weights.urgentBorder();
    }

    /** Сколько атаки нужно отряду: доля от обороны лагеря, как у штурма города. */
    private long need(World world, int camp) {
        return Math.max(1, (long) CombatRules.defensePower(world, camp) * military.siegePercent() / 100);
    }

    /** Место сбора: ближайший к лагерю свой город на его материке; {@link World#NONE} — такого нет. */
    private static int muster(World world, int player, int camp) {
        GridTopology grid = world.map().grid();
        int continent = world.continentOf(camp);
        int muster = World.NONE;
        for (int city = 0; city < world.cities().count(); city++) {
            int tile = world.cities().tile(city);
            if (world.cities().owner(city) == player && world.continentOf(tile) == continent
                    && (muster == World.NONE || grid.distance(tile, camp) < grid.distance(muster, camp))) {
                muster = tile;
            }
        }
        return muster;
    }

    // ---- Набор

    /** Свободные нападающие (сильные раньше), пока атака не покроет нужную, и защитник на каждые {@code coverEvery}. */
    private void recruit(World world, int player, int camp, int muster, long need) {
        if (muster == World.NONE) {
            return;
        }
        LandReach reach = new LandReach(world, player, muster);
        long power = Forces.power(world, player, UnitOrder.HUNT, camp);
        int attackers = 0;
        int covers = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.HUNT, camp)) {
                attackers += Forces.attacker(world.units().def(unit)) ? 1 : 0;
                covers += Forces.cover(world.units().def(unit)) ? 1 : 0;
            }
        }
        while (power < need && attackers + covers < military.maxGroup()) {
            int unit = bestFree(world, player, muster, reach, true);
            if (unit == World.NONE) {
                break;
            }
            Forces.enlist(world, unit, UnitOrder.HUNT, camp, Forces.GATHERING);
            power += CombatRules.attackPower(world, unit);
            attackers++;
        }
        int wantedCovers = attackers == 0 ? 0 : (attackers + military.coverEvery() - 1) / military.coverEvery();
        while (covers < wantedCovers && attackers + covers < military.maxGroup()) {
            int unit = bestFree(world, player, muster, reach, false);
            if (unit == World.NONE) {
                break;
            }
            Forces.enlist(world, unit, UnitOrder.HUNT, camp, Forces.GATHERING);
            covers++;
        }
    }

    /** Лучший свободный боец, которого можно отпустить и который дойдёт до места сбора: как в {@link ForceRecruiter}. */
    private int bestFree(World world, int player, int muster, LandReach reach, boolean attacker) {
        GridTopology grid = world.map().grid();
        int best = World.NONE;
        int bestPower = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.free(world, player, unit)) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            int tile = world.units().tile(unit);
            if ((attacker ? !Forces.attacker(def) : !Forces.cover(def)) || !reach.covers(tile)) {
                continue;
            }
            int power = attacker ? CombatRules.attackPower(world, unit) : 0;
            if (best != World.NONE && (power < bestPower || power == bestPower
                    && grid.distance(tile, muster) >= grid.distance(world.units().tile(best), muster))) {
                continue;
            }
            if (!ForceRecruiter.spare(world, player, unit, military.occupationGarrison())) {
                continue;
            }
            best = unit;
            bestPower = power;
        }
        return best;
    }

    // ---- Ход отряда

    /** Бойцы идут к месту сбора; набрав нужную атаку, отряд выступает. Опоздавшие идут следом сами. */
    private void gather(World world, int player, int camp, int muster, Pathfinder pathfinder,
                        Pathfinder.Scratch scratch) {
        boolean launched = false;
        long ready = 0;
        int present = 0;
        SharedPaths paths = new SharedPaths();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.HUNT, camp)) {
                continue;
            }
            if (world.units().orderJob(unit) == Forces.UNDER_WAY) {
                launched = true;
                continue;
            }
            if (world.units().tile(unit) != muster) {
                paths.moveToward(world, unit, muster, pathfinder, scratch);
            }
            if (world.units().tile(unit) == muster) {
                present++;
                ready += Forces.attacker(world.units().def(unit)) ? CombatRules.attackPower(world, unit) : 0;
            }
        }
        if (present == 0 || !launched && ready * 100 < need(world, camp) * military.launchPercent()) {
            return;
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.HUNT, camp) && world.units().tile(unit) == muster) {
                Forces.enlist(world, unit, UnitOrder.HUNT, camp, Forces.UNDER_WAY);
            }
        }
    }

    /** Удары по лагерю теми, кто рядом: лучший шанс первым; пустой лагерь занимает первый, кто может войти. */
    private void strike(World world, int player, int camp, RandomGenerator random, MilitaryTrace trace) {
        GridTopology grid = world.map().grid();
        for (int guard = world.units().slots(); guard > 0 && world.barbarians().campAt(camp) != World.NONE; guard--) {
            if (!CombatRules.hasEnemy(world, player, camp)) {
                for (int unit = 0; unit < world.units().slots(); unit++) {
                    if (StackAssault.marching(world, player, UnitOrder.HUNT, unit, camp)
                            && UnitMovement.canMove(world, unit, camp) == UnitMovement.Move.OK) {
                        UnitMovement.move(world, unit, camp);
                        break;
                    }
                }
                return;
            }
            int best = World.NONE;
            double bestChance = -1;
            long stack = 0;
            for (int unit = 0; unit < world.units().slots(); unit++) {
                if (!StackAssault.marching(world, player, UnitOrder.HUNT, unit, camp)
                        || grid.distance(world.units().tile(unit), camp) != 1) {
                    continue;
                }
                UnitDef def = world.units().def(unit);
                stack += Forces.attacker(def) ? CombatRules.attackPower(world, unit) : 0;
                double chance = CombatRules.winChance(world, unit, camp);
                if (chance < 0 || !Forces.attacker(def) && chance * 1000 < military.attackPermille()) {
                    continue;
                }
                if (chance > bestChance) {
                    bestChance = chance;
                    best = unit;
                }
            }
            boolean ahead = stack * 100 >= (long) CombatRules.defensePower(world, camp) * military.siegePercent();
            if (best == World.NONE || bestChance * 1000 < military.attackPermille()
                    && !(ahead && bestChance * 1000 >= military.wearPermille())) {
                return;
            }
            CombatRules.Rounds rounds = new CombatRules.Rounds();
            Forces.fight(world, best, camp, random, rounds, trace);
            // Бой снимает приказ — уцелевшему его надо вернуть; вошедший в лагерь его уже разорил.
            if (world.units().exists(best) && world.barbarians().campAt(camp) != World.NONE) {
                Forces.enlist(world, best, UnitOrder.HUNT, camp, Forces.UNDER_WAY);
            }
        }
    }

    // ---- Состояние похода

    /**
     * Стоит ли продолжать: дела поважнее не появились (выступивший отряд доводит дело до конца), место сбора есть,
     * сил хватает, а у стен есть шанс.
     */
    private boolean alive(World world, int player, int camp, boolean allowed) {
        boolean launched = launched(world, player, camp);
        if (!allowed && !launched || muster(world, player, camp) == World.NONE) {
            return false;
        }
        long need = need(world, camp);
        long power = Forces.power(world, player, UnitOrder.HUNT, camp);
        if (power * 100 < need * (launched ? military.abortPercent() : weights.holdPercent())) {
            return false;
        }
        // Весь отряд у лагеря, цел, с ходом — и ни у кого нет шанса даже измотать сторожей: стоять незачем.
        GridTopology grid = world.map().grid();
        boolean settled = launched;
        double bestChance = -1;
        for (int unit = 0; unit < world.units().slots() && settled; unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.HUNT, camp)) {
                continue;
            }
            settled = world.units().orderJob(unit) == Forces.UNDER_WAY && grid.distance(world.units().tile(unit), camp) == 1
                    && world.units().hitPoints(unit) >= world.units().maxHitPoints(unit);
            bestChance = Math.max(bestChance, CombatRules.winChance(world, unit, camp));
        }
        return !settled || bestChance * 1000 >= military.wearPermille();
    }

    private static boolean launched(World world, int player, int camp) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.HUNT, camp)
                    && world.units().orderJob(unit) == Forces.UNDER_WAY) {
                return true;
            }
        }
        return false;
    }

    private static int members(World world, int player, int camp) {
        int count = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            count += Forces.member(world, player, unit, UnitOrder.HUNT, camp) ? 1 : 0;
        }
        return count;
    }

    /** Поход окончен: бойцы свободны и вернутся гарнизоном в ближайший свой город. */
    private static void release(World world, int player, int camp) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.HUNT, camp)) {
                UnitOrders.wake(world, unit);
            }
        }
    }

    /** Нет ли у игрока дел важнее похода: войны с другим игроком. Замыслы проверяет {@link MilitaryAi}. */
    static boolean peaceful(World world, int player) {
        return !DiplomacyRules.atWar(world, player);
    }
}
