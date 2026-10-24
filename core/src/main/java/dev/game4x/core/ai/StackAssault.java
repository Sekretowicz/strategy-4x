package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.UnitRules;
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
 * кто может войти.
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
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                continue;
            }
            if (world.unitOrderJob(unit) == Forces.UNDER_WAY) {
                launched = true;
                continue;
            }
            if (world.unitTile(unit) != campaign.muster()) {
                paths.moveToward(world, unit, campaign.muster(), pathfinder, scratch);
            }
            if (world.unitTile(unit) == campaign.muster()) {
                present++;
                ready += Forces.attacker(world.unitDef(unit)) ? CombatRules.attackPower(world, unit) : 0;
            }
        }
        // Опоздавшие к выступлению идут следом сами.
        // Выступают, когда сил хватает по сумме и хоть один может измотать защитников: иначе у стен сняли бы осаду.
        if (present == 0 || !launched && (ready * 100 < campaign.need() * weights.launchPercent()
                || !Forces.groupWears(world, player, target, weights.wearPermille()))) {
            return;
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)
                    && world.unitTile(unit) == campaign.muster()) {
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
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!marching(world, player, order, unit, target) || grid.distance(world.unitTile(unit), target) <= 1) {
                continue;
            }
            // Вожак стопки — самый медленный из выступивших на этой клетке; при равенстве — меньший номер.
            int tile = world.unitTile(unit);
            int leader = unit;
            for (int other = world.firstUnitAt(tile); other != World.NONE; other = world.nextUnit(other)) {
                if (marching(world, player, order, other, target)
                        && (world.unitDef(other).moves() < world.unitDef(leader).moves()
                        || world.unitDef(other).moves() == world.unitDef(leader).moves() && other < leader)) {
                    leader = other;
                }
            }
            if (leader != unit) {
                continue;
            }
            int stage = stage(world, leader, target);
            if (stage == World.NONE) {
                continue;
            }
            // Путь ищется один раз — для вожака; остальные идут за ним по тем же клеткам до того места, где он
            // остановился: вожак самый медленный, так что дойдут все.
            int[] path = UnitRules.path(world, leader, stage, pathfinder, scratch);
            int steps = UnitRules.moveAlong(world, leader, path, path.length - 1);
            int reached = world.unitTile(leader);
            if (reached == tile) {
                continue;
            }
            for (int other = world.firstUnitAt(tile); other != World.NONE; ) {
                int next = world.nextUnit(other);
                if (marching(world, player, order, other, target)) {
                    UnitRules.moveAlong(world, other, path, steps);
                    if (world.unitExists(other) && world.unitTile(other) != reached) {
                        UnitRules.moveToward(world, other, reached, pathfinder, scratch);
                    }
                }
                other = next;
            }
        }
    }

    private static boolean marching(World world, int player, int unit, int target) {
        return marching(world, player, UnitOrder.ASSAULT, unit, target);
    }

    static boolean marching(World world, int player, UnitOrder order, int unit, int target) {
        return Forces.member(world, player, unit, order, target)
                && world.unitOrderJob(unit) == Forces.UNDER_WAY && world.unitCarrier(unit) == World.NONE;
    }

    /**
     * Клетка стоянки у города: соседняя с ним, куда юнит может встать, с наибольшей прибавкой к защите;
     * при равной — ближайшая к юниту.
     */
    static int stage(World world, int unit, int target) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int from = world.unitTile(unit);
        int best = World.NONE;
        int bestScore = Integer.MIN_VALUE;
        for (int d = 0; d < directions; d++) {
            int tile = neighbors[target * directions + d];
            if (tile == GridTopology.NO_TILE || UnitRules.canStand(world, unit, tile) != UnitRules.Move.OK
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
        for (int guard = world.unitSlots(); guard > 0; guard--) {
            if (Forces.done(world, campaign)) {
                trace.captured(campaign);
                // Группа входит во взятый город: гарнизон усмиряет сопротивление и не даёт городу уйти обратно.
                for (int unit = 0; unit < world.unitSlots(); unit++) {
                    if (marching(world, player, unit, target) && grid.distance(world.unitTile(unit), target) == 1) {
                        UnitRules.move(world, unit, target);
                    }
                }
                Forces.release(world, player, target);
                return;
            }
            // Город пуст — его занимает первый, кто может войти.
            if (!CombatRules.hasEnemy(world, player, target)) {
                int walker = World.NONE;
                for (int unit = 0; unit < world.unitSlots() && walker == World.NONE; unit++) {
                    if (marching(world, player, unit, target) && UnitRules.canMove(world, unit, target) == UnitRules.Move.OK
                            && UnitRules.canCapture(world, unit, target)) {
                        walker = unit;
                    }
                }
                if (walker == World.NONE || UnitRules.move(world, walker, target) != UnitRules.Move.OK) {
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
            for (int unit = 0; unit < world.unitSlots(); unit++) {
                if (!marching(world, player, unit, target)) {
                    continue;
                }
                if (grid.distance(world.unitTile(unit), target) != 1) {
                    settled = false;
                    continue;
                }
                near++;
                // Без очков хода юнит только что подошёл: его шанс ещё не известен.
                settled &= world.unitHitPoints(unit) >= world.unitMaxHitPoints(unit) && world.unitMoves(unit) > 0;
                UnitDef def = world.unitDef(unit);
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
            boolean alone = settled && near > 0 && !reinforced(world, campaign);
            if (best == World.NONE || bestChance * 1000 < weights.attackPermille()
                    && !((ahead || alone) && bestChance * 1000 >= weights.wearPermille())) {
                // Оценка сил обещала успех, а у стен ни у кого нет шанса даже измотать защитников: целая группа
                // в сборе лучше не станет — осаду снять, а не стоять без конца. Пока по городу бьют свои стрелки,
                // защитники слабеют: тогда группа ждёт.
                if (settled && near > 0 && bestChance * 1000 < weights.wearPermille()
                        && !Barrage.supports(world, player, target)) {
                    trace.abandoned(campaign);
                    Forces.release(world, player, target);
                }
                return;
            }
            strike(world, campaign, best, false, random, trace);
        }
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
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                continue;
            }
            boolean aboard = world.unitCarrier(unit) != World.NONE;
            boolean underWay = world.unitOrderJob(unit) == Forces.UNDER_WAY;
            if (aboard || underWay && grid.distance(world.unitTile(unit), target) > 1
                    || !underWay && world.turn() - world.unitOrderTurn(unit) <= weights.patience()) {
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
        int target = campaign.targetTile();
        CombatRules.Rounds rounds = new CombatRules.Rounds();
        Forces.fight(world, unit, target, random, rounds, trace);
        boolean won = world.unitExists(unit) && rounds.retreated() != CombatRules.Rounds.ATTACKER;
        trace.attacked(campaign, unit, target, fromShip, won);
        if (world.unitExists(unit)) {
            Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.UNDER_WAY);
        }
    }
}
