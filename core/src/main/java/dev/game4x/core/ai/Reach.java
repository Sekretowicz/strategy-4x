package dev.game4x.core.ai;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.util.LongKeyHeap;
import dev.game4x.core.world.World;

import java.util.Arrays;

/**
 * Куда юнит может дойти и во сколько очков движения это обойдётся: разлив от его клетки по ценам
 * шага ({@link UnitMovement#stepCost}). В отличие от поиска пути, отвечает сразу про все клетки
 * в пределах бюджета — планировщикам ИИ нужно сравнить много целей разом.
 *
 * <p>Рабочая память одного потока: между разливами очищать не нужно.
 */
public final class Reach {

    /** Цена клетки, до которой юнит не дошёл. */
    public static final int UNREACHED = Integer.MAX_VALUE;

    private final int[] neighbors;
    private final int directions;
    private final int[] cost;
    /** Номер разлива, в котором запись клетки была заполнена. */
    private final int[] stamp;
    private int search;
    private int[] tiles = new int[64];
    private int count;
    private final LongKeyHeap open = new LongKeyHeap(256);

    public Reach(GridTopology grid) {
        neighbors = grid.neighborTable();
        directions = grid.directions();
        cost = new int[grid.tileCount()];
        stamp = new int[grid.tileCount()];
    }

    /**
     * Считает цены пути юнита от его клетки до всех, куда он дойдёт, потратив не больше бюджета.
     *
     * @param maxCost бюджет в мелких очках движения ({@link World#moveScale()} в одном обычном)
     */
    public void flood(World world, int unit, int maxCost) {
        search++;
        count = 0;
        open.clear();
        int start = world.units().tile(unit);
        stamp[start] = search;
        cost[start] = 0;
        open.add(0, start);
        while (!open.isEmpty()) {
            int reached = (int) open.minKey();
            int tile = open.poll();
            if (reached > cost[tile]) {
                continue;
            }
            if (count == tiles.length) {
                tiles = Arrays.copyOf(tiles, count * 2);
            }
            tiles[count++] = tile;
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next == GridTopology.NO_TILE || UnitMovement.canStand(world, unit, next) != UnitMovement.Move.OK) {
                    continue;
                }
                int total = reached + UnitMovement.stepCost(world, unit, tile, next);
                if (total <= maxCost && (stamp[next] != search || total < cost[next])) {
                    stamp[next] = search;
                    cost[next] = total;
                    open.add(total, next);
                }
            }
        }
    }

    /** Сколько клеток достигнуто последним разливом, считая клетку самого юнита. */
    public int count() {
        return count;
    }

    /** Достигнутая клетка по счёту: от ближних к дальним, при равной цене — по номеру клетки. */
    public int tile(int i) {
        return tiles[i];
    }

    /** Цена пути до клетки в мелких очках движения или {@link #UNREACHED}. */
    public int cost(int tile) {
        return stamp[tile] == search ? cost[tile] : UNREACHED;
    }

    /**
     * Сколько ходов юнит потратит на путь такой цены, если каждый ход начинает с полным запасом
     * очков; ноль — он уже на месте. Оценка сверху: по правилам шаг делается и на остаток очков.
     */
    public static int turns(World world, int unit, int cost) {
        int full = world.units().def(unit).moves() * world.moveScale();
        return (cost + full - 1) / full;
    }
}
