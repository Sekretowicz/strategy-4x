package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Право прохода: боевой юнит в границах того, с кем мир, без {@link DiplomacyRules#rightOfPassage} — вторжение.
 * Запрета входить нет; хозяин обижается ({@link AttitudeRules#trespass}), а ИИ ещё и приходит к человеку с требованием
 * убрать войска ({@link #demands}, бросок кубика за ход). Первое требование — только слово: «да» ничего не двигает,
 * человек уводит войска сам. Если ИИ жалуется во второй раз, «да» выдворяет войска за границу сразу ({@link #agree});
 * «нет» — новая обида ({@link #refuse}). Пока вторжения нет, память о требованиях стирается. Безоружные юниты, самолёты,
 * война и мир, зафиксированный сценарием, вторжением не считаются. Груз корабля с чужим перевозчиком в расчёт не идёт.
 */
public final class PassageRules {

    /** С какого по счёту требования «да» выдворяет войска само. */
    public static final int FORCED_FROM = 2;

    private PassageRules() {
    }

    /**
     * Чьи границы нарушает юнит: номер хозяина границ или {@link World#NONE}, если юнит никого не нарушает.
     */
    public static int intrusion(World world, int unit) {
        if (!world.unitExists(unit) || world.unitDef(unit).attack() <= 0 || world.unitAir(unit)) {
            return World.NONE;
        }
        int owner = world.unitOwner(unit);
        int host = world.tileOwner(world.unitTile(unit));
        if (owner >= world.playerCount() || host < 0 || host >= world.playerCount() || host == owner
                || world.atWar(host, owner) || DiplomacyRules.lockedPeace(world, host, owner)
                || DiplomacyRules.rightOfPassage(world, owner, host)) {
            return World.NONE;
        }
        return host;
    }

    /** Сколько боевых юнитов {@code intruder} стоит в границах {@code host} без права прохода. */
    public static int trespassers(World world, int host, int intruder) {
        int count = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == intruder && intrusion(world, unit) == host) {
                count++;
            }
        }
        return count;
    }

    /** Сколько раз подряд {@code host} уже требовал от {@code intruder} убрать войска. */
    public static int complaints(World world, int host, int intruder) {
        return world.withdrawDemands(host, intruder);
    }

    /**
     * Требует ли {@code host} в этот ход от {@code intruder} убрать войска: ИИ (не человек), знакомый с ним, при
     * вторжении, не раньше {@code BargainParams.withdrawTurns} ходов после прошлого требования и если выпал кубик
     * ({@code withdrawPercent}). Требование записывается (счётчик растёт); пока вторжения нет, счётчик сбрасывается.
     *
     * @param random кубик; {@code null} — требует без кубика
     */
    public static boolean demands(World world, int host, int intruder, RandomGenerator random) {
        if (host == intruder || host < 0 || intruder < 0 || host >= world.playerCount()
                || intruder >= world.playerCount() || !world.rules().diplomacy().active()) {
            return false;
        }
        if (trespassers(world, host, intruder) == 0) {
            world.setWithdrawDemands(host, intruder, 0);
            return false;
        }
        var bargain = world.rules().diplomacy().bargain();
        int last = world.withdrawDemands(host, intruder);
        if (world.playerHuman(host) || !world.playerAlive(host) || !DiplomacyRules.hasContact(world, host, intruder)
                || bargain.withdrawPercent() == 0
                || last > 0 && world.turn() - world.withdrawTurn(host, intruder) < bargain.withdrawTurns()
                || random != null && random.nextInt(100) >= bargain.withdrawPercent()) {
            return false;
        }
        world.setWithdrawDemands(host, intruder, last + 1);
        return true;
    }

    /** Будет ли «да» на нынешнее требование {@code host} выдворением войск: жалоба не первая. */
    public static boolean forces(World world, int host, int intruder) {
        return complaints(world, host, intruder) >= FORCED_FROM;
    }

    /**
     * Игрок согласился убрать войска. С {@link #FORCED_FROM}-й жалобы каждый нарушающий юнит переносится на ближайшую
     * клетку вне границ {@code host}, где может стоять (приказы и работа отменяются, очки движения целы); раньше —
     * только слово.
     *
     * @return сколько юнитов перенесено
     */
    public static int agree(World world, int host, int intruder) {
        if (!forces(world, host, intruder)) {
            return 0;
        }
        int moved = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == intruder && intrusion(world, unit) == host) {
                int tile = nearestOutside(world, unit, host);
                if (tile != World.NONE) {
                    UnitRules.teleport(world, unit, tile);
                    moved++;
                }
            }
        }
        return moved;
    }

    /** Игрок отказал: хозяин обижается ещё раз ({@link Grievance#TRESPASS}). */
    public static void refuse(World world, int host, int intruder) {
        AttitudeRules.offend(world, host, intruder, Grievance.TRESPASS);
    }

    /** Ближайшая (по числу шагов, соседи — в порядке сетки) клетка вне границ {@code host}, где юнит может стоять. */
    private static int nearestOutside(World world, int unit, int host) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int start = world.unitTile(unit);
        boolean[] seen = new boolean[grid.tileCount()];
        int[] queue = new int[grid.tileCount()];
        int head = 0;
        int tail = 0;
        queue[tail++] = start;
        seen[start] = true;
        while (head < tail) {
            int tile = queue[head++];
            if (tile != start && world.tileOwner(tile) != host && UnitRules.canStand(world, unit, tile) == UnitRules.Move.OK
                    && (world.unitSea(unit) || !world.map().isWater(tile))) {
                return tile;
            }
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next != GridTopology.NO_TILE && !seen[next]) {
                    seen[next] = true;
                    queue[tail++] = next;
                }
            }
        }
        return World.NONE;
    }
}
