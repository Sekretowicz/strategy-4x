package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Сухопутная ударная группа. В сухопутном походе бойцы сходятся в место сбора; когда там набралась
 * нужная атака ({@code launchPercent}), игрок объявляет войну, и группа выступает. Высаженные с моря
 * выступают сразу. Выступившие идут стопкой: вожак — самый медленный, остальные идут за ним на его
 * клетку, так что защитник прикрывает всех. Цель стоянки — клетка рядом с городом, где защищаться
 * легче всего. Рядом с городом группа бьёт по нему: лучший шанс первым, пока шанс не ниже
 * {@code attackPermille}, а при перевесе группы — и пониже ({@code wearPermille}), чтобы измотать
 * защитников. Защитник прикрытия нападает только при хорошем шансе. Опустевший город занимает тот,
 * кто может войти. Заслон на пути, который не обойти, группа пробивает ({@link #breach}).
 */
public final class StackAssault implements Commander {

    private final MilitaryAi.Weights weights;

    public StackAssault(MilitaryAi.Weights weights) {
        this.weights = weights;
    }

    @Override
    public void command(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        if (!campaign.overseas()) {
            gather(world, campaign, pathfinder, scratch, trace);
        }
        march(world, campaign, pathfinder, scratch);
        breach(world, campaign, pathfinder, scratch, random, trace);
        assault(world, campaign, random, trace);
    }

    /** Сбор в месте сбора и выступление, когда сил хватает. */
    private void gather(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        MilitaryTrace trace) {
        int player = campaign.player();
        int target = campaign.targetTile();
        boolean launched = false;
        long ready = 0;
        int present = 0;
        // Бойцы с одной клетки идут к месту сбора по одному пути: он ищется раз на клетку.
        SharedPaths paths = new SharedPaths();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                continue;
            }
            if (world.units().orderJob(unit) == Forces.UNDER_WAY) {
                launched = true;
                continue;
            }
            if (world.units().tile(unit) != campaign.muster()) {
                paths.moveToward(world, unit, campaign.muster(), pathfinder, scratch);
            }
            if (world.units().tile(unit) == campaign.muster()) {
                present++;
                ready += Forces.attacker(world.units().def(unit)) ? CombatRules.attackPower(world, unit) : 0;
            }
        }
        // Опоздавшие к выступлению идут следом сами.
        // Выступают, когда сил хватает по сумме и хоть один может измотать защитников: иначе у стен сняли бы осаду.
        if (present == 0 || !launched && (ready * 100 < campaign.need() * weights.launchPercent()
                || !Forces.groupWears(world, player, target, weights.wearPermille()))) {
            return;
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)
                    && world.units().tile(unit) == campaign.muster()) {
                Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.UNDER_WAY);
            }
        }
        if (!launched) {
            DiplomacyRules.declareWar(world, player, campaign.enemy());
            trace.launched(campaign, present);
        }
    }

    /** Выступившие идут к городу стопками. */
    private void march(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        march(world, campaign.player(), UnitOrder.ASSAULT, campaign.targetTile(), pathfinder, scratch);
    }

    /**
     * Выступившие с этим приказом и этой целью идут к ней стопками и встают на соседнюю клетку. Общий для
     * штурма города и похода на лагерь варваров ({@link BarbarianHunt}).
     */
    static void march(World world, int player, UnitOrder order, int target, Pathfinder pathfinder,
                      Pathfinder.Scratch scratch) {
        GridTopology grid = world.map().grid();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!marching(world, player, order, unit, target) || grid.distance(world.units().tile(unit), target) <= 1) {
                continue;
            }
            int tile = world.units().tile(unit);
            int leader = leader(world, player, order, unit, target);
            if (leader != unit) {
                continue;
            }
            int stage = stage(world, leader, target);
            if (stage == World.NONE) {
                continue;
            }
            // Путь ищется один раз — для вожака; остальные идут за ним по тем же клеткам до того места, где он
            // остановился: вожак самый медленный, так что дойдут все.
            int[] path = UnitMovement.path(world, leader, stage, pathfinder, scratch);
            if (path.length == 0) {
                path = toBarrier(world, leader, stage, pathfinder, scratch);
            }
            int steps = UnitMovement.moveAlong(world, leader, path, path.length - 1);
            int reached = world.units().tile(leader);
            if (reached == tile) {
                continue;
            }
            for (int other = world.units().firstAt(tile); other != World.NONE; ) {
                int next = world.units().next(other);
                if (marching(world, player, order, other, target)) {
                    UnitMovement.moveAlong(world, other, path, steps);
                    if (world.units().exists(other) && world.units().tile(other) != reached) {
                        UnitMovement.moveToward(world, other, reached, pathfinder, scratch);
                    }
                }
                other = next;
            }
        }
    }

    /** Вожак стопки: самый медленный из выступивших на клетке этого юнита; при равенстве — меньший номер. */
    private static int leader(World world, int player, UnitOrder order, int unit, int target) {
        int leader = unit;
        for (int other = world.units().firstAt(world.units().tile(unit)); other != World.NONE; other = world.units().next(other)) {
            if (marching(world, player, order, other, target)
                    && (world.units().def(other).moves() < world.units().def(leader).moves()
                    || world.units().def(other).moves() == world.units().def(leader).moves() && other < leader)) {
                leader = other;
            }
        }
        return leader;
    }

    /** Начало пути сквозь врагов — до последней свободной клетки перед первым из них. */
    private static int[] toBarrier(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        int[] path = UnitMovement.pathThroughEnemies(world, unit, goal, pathfinder, scratch);
        int free = 0;
        while (free < path.length && !UnitMovement.enemyInTheField(world, unit, path[free])) {
            free++;
        }
        return java.util.Arrays.copyOf(path, free);
    }

    /**
     * Стопка, чей путь к городу перекрыт врагом в поле, бьёт по первому в заслоне: {@link LandReach} их не считает, а
     * путь сквозь них не идёт. Цепочка рабочих поперёк полуострова держала японцев у Сингапура до конца партии
     * («WWII in the Pacific»: до 29 ходов). Рабочих бьющий берёт в плен; заслон, у которого не выиграть и с шансом лишь
     * измотать, не трогают.
     */
    private void breach(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                        RandomGenerator random, MilitaryTrace trace) {
        int player = campaign.player();
        int target = campaign.targetTile();
        GridTopology grid = world.map().grid();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!marching(world, player, unit, target) || grid.distance(world.units().tile(unit), target) <= 1
                    || world.units().moves(unit) <= 0 || leader(world, player, UnitOrder.ASSAULT, unit, target) != unit) {
                continue;
            }
            int stage = stage(world, unit, target);
            if (stage == World.NONE || UnitMovement.path(world, unit, stage, pathfinder, scratch).length > 0) {
                continue;
            }
            int[] path = UnitMovement.pathThroughEnemies(world, unit, stage, pathfinder, scratch);
            if (path.length < 2 || !UnitMovement.enemyInTheField(world, unit, path[1])) {
                continue;
            }
            int tile = world.units().tile(unit);
            int barrier = path[1];
            for (int guard = world.units().slots(); guard > 0 && CombatRules.hasEnemy(world, player, barrier); guard--) {
                int best = World.NONE;
                double bestChance = weights.wearPermille() / 1000.0;
                for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
                    double chance = marching(world, player, other, target) ? CombatRules.winChance(world, other, barrier) : -1;
                    if (chance >= bestChance) {
                        bestChance = chance;
                        best = other;
                    }
                }
                if (best == World.NONE) {
                    break;
                }
                strike(world, campaign, best, barrier, false, random, trace);
            }
        }
    }

    private static boolean marching(World world, int player, int unit, int target) {
        return marching(world, player, UnitOrder.ASSAULT, unit, target);
    }

    static boolean marching(World world, int player, UnitOrder order, int unit, int target) {
        return Forces.member(world, player, unit, order, target)
                && world.units().orderJob(unit) == Forces.UNDER_WAY && world.units().carrier(unit) == World.NONE;
    }

    /**
     * Клетка стоянки у города: соседняя с ним, куда юнит может встать, с наибольшей прибавкой к защите;
     * при равной — ближайшая к юниту.
     */
    static int stage(World world, int unit, int target) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.units().tile(unit);
        int best = World.NONE;
        int bestScore = Integer.MIN_VALUE;
        for (int d = 0; d < directions; d++) {
            int tile = neighbors[target * directions + d];
            if (tile == GridTopology.NO_TILE || UnitMovement.canStand(world, unit, tile) != UnitMovement.Move.OK
                    || world.map().isWater(tile)) {
                continue;
            }
            int score = world.map().defenseBonusPercent(tile) * 4 - grid.distance(from, tile);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /** Удары по городу теми, кто рядом с ним. */
    private void assault(World world, Campaign campaign, RandomGenerator random, MilitaryTrace trace) {
        int player = campaign.player();
        int target = campaign.targetTile();
        GridTopology grid = world.map().grid();
        for (int guard = world.units().slots(); guard > 0; guard--) {
            if (Forces.done(world, campaign)) {
                trace.captured(campaign);
                // Группа входит во взятый город: гарнизон усмиряет сопротивление и не даёт городу уйти обратно.
                for (int unit = 0; unit < world.units().slots(); unit++) {
                    if (marching(world, player, unit, target) && grid.distance(world.units().tile(unit), target) == 1) {
                        UnitMovement.move(world, unit, target);
                    }
                }
                Forces.release(world, player, target);
                return;
            }
            // Город пуст — его занимает первый, кто может войти.
            if (!CombatRules.hasEnemy(world, player, target)) {
                int walker = World.NONE;
                for (int unit = 0; unit < world.units().slots() && walker == World.NONE; unit++) {
                    if (marching(world, player, unit, target) && UnitMovement.canMove(world, unit, target) == UnitMovement.Move.OK
                            && UnitMovement.canCapture(world, unit, target)) {
                        walker = unit;
                    }
                }
                if (walker == World.NONE || UnitMovement.move(world, walker, target) != UnitMovement.Move.OK) {
                    return;
                }
                continue;
            }
            long stack = 0;
            int best = World.NONE;
            double bestChance = -1;
            // Вся ли группа у стен и цела ли: тогда ждать ей нечего — ни отставших, ни выздоровления.
            boolean settled = true;
            int near = 0;
            for (int unit = 0; unit < world.units().slots(); unit++) {
                if (!marching(world, player, unit, target)) {
                    continue;
                }
                if (grid.distance(world.units().tile(unit), target) != 1) {
                    settled = false;
                    continue;
                }
                near++;
                // Без очков хода юнит только что подошёл: его шанс ещё не известен.
                settled &= world.units().hitPoints(unit) >= world.units().maxHitPoints(unit) && world.units().moves(unit) > 0;
                UnitDef def = world.units().def(unit);
                stack += Forces.attacker(def) ? CombatRules.attackPower(world, unit) : 0;
                double chance = CombatRules.winChance(world, unit, target);
                if (chance < 0 || !Forces.attacker(def) && chance * 1000 < weights.attackPermille()) {
                    continue;
                }
                if (chance > bestChance) {
                    bestChance = chance;
                    best = unit;
                }
            }
            boolean ahead = stack * 100 >= (long) CombatRules.defensePower(world, target) * weights.siegePercent();
            // Группа в сборе, а подмоги нет: ждать нечего — бить и с шансом лишь измотать защитников. Иначе высаженная
            // группа стояла у стен без конца (США у Саппоро в «WWII in the Pacific»: 23–26 ходов).
            // Подмога ждётся не дольше терпения: иначе группа стояла вплотную к городу, пока её бойцы где-то ждали
            // транспорт, а сами стены не слабели (Содружество у Нагасаки: 18 ходов).
            boolean waited = waited(world, campaign);
            boolean alone = settled && near > 0 && (waited || !reinforced(world, campaign));
            if (best == World.NONE || bestChance * 1000 < weights.attackPermille()
                    && !((ahead || alone) && bestChance * 1000 >= weights.wearPermille())) {
                // Оценка сил обещала успех, а у стен ни у кого нет шанса даже измотать защитников: целая группа
                // в сборе лучше не станет — осаду снять, а не стоять без конца. Пока по городу бьют свои стрелки,
                // защитники слабеют: тогда группа ждёт.
                if (settled && near > 0 && bestChance * 1000 < weights.wearPermille()
                        && (waited || !Barrage.supports(world, player, target))) {
                    trace.abandoned(campaign);
                    Forces.release(world, player, target);
                }
                return;
            }
            strike(world, campaign, best, false, random, trace);
        }
    }

    /** Стоит ли группа у стен без дела дольше терпения и своего пути: с последней смены приказа у её бойцов там. */
    private boolean waited(World world, Campaign campaign) {
        int player = campaign.player();
        int target = campaign.targetTile();
        GridTopology grid = world.map().grid();
        int latest = Integer.MIN_VALUE;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (marching(world, player, unit, target) && grid.distance(world.units().tile(unit), target) == 1) {
                latest = Math.max(latest, world.units().orderTurn(unit));
            }
        }
        return latest != Integer.MIN_VALUE && world.turn() - latest > weights.patience() + campaign.turns();
    }

    /**
     * Идёт ли группе у стен подмога: боец похода на борту, в пути к городу или набран в месте сбора не дольше
     * терпения назад. Набранные давно и так и не выступившие — не подмога: их держит что-то другое (нет кораблей,
     * сил на выход), и ждать их можно без конца.
     */
    private boolean reinforced(World world, Campaign campaign) {
        int player = campaign.player();
        int target = campaign.targetTile();
        GridTopology grid = world.map().grid();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                continue;
            }
            boolean aboard = world.units().carrier(unit) != World.NONE;
            boolean underWay = world.units().orderJob(unit) == Forces.UNDER_WAY;
            if (aboard || underWay && grid.distance(world.units().tile(unit), target) > 1
                    || !underWay && world.turn() - world.units().orderTurn(unit) <= weights.patience()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Юнит бьёт по городу; уцелевший остаётся в группе (бой снимает приказ — его надо вернуть).
     * Общий для сухопутных и для морской пехоты с борта.
     */
    static void strike(World world, Campaign campaign, int unit, boolean fromShip, RandomGenerator random,
                       MilitaryTrace trace) {
        strike(world, campaign, unit, campaign.targetTile(), fromShip, random, trace);
    }

    /** Юнит похода бьёт по этой клетке: по городу или заслону на пути к нему. */
    private static void strike(World world, Campaign campaign, int unit, int tile, boolean fromShip,
                               RandomGenerator random, MilitaryTrace trace) {
        CombatRules.Rounds rounds = new CombatRules.Rounds();
        Forces.fight(world, unit, tile, random, rounds, trace);
        boolean won = world.units().exists(unit) && rounds.retreated() != CombatRules.Rounds.ATTACKER;
        trace.attacked(campaign, unit, tile, fromShip, won);
        if (world.units().exists(unit)) {
            Forces.enlist(world, unit, UnitOrder.ASSAULT, campaign.targetTile(), Forces.UNDER_WAY);
        }
    }
}
