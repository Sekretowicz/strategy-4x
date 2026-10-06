package dev.game4x.core.path;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.util.LongKeyHeap;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A* поверх произвольной GridTopology, на номерах клеток и массивах.
 *
 * <p>Сам без состояния и потокобезопасен. Рабочая память поиска — {@link Scratch}: её заводят
 * один раз на поток и передают в каждый вызов, тогда поиск ничего не выделяет, кроме самого пути.
 */
public final class Pathfinder {

    private static final int[] NO_PATH = new int[0];
    /** Ключ очереди: старшие биты — оценка полной длины пути, младшие 31 — «недобор» пройденного. */
    private static final int G_BITS = 31;
    private static final long G_MASK = (1L << G_BITS) - 1;

    /**
     * Рабочая память поиска. Один экземпляр — на один поток; между вызовами очищать не нужно:
     * записи прошлого поиска отличаются по номеру поиска.
     */
    public static final class Scratch {

        private final int[] bestG;
        private final int[] cameFrom;
        /** Номер поиска, в котором запись клетки была заполнена. */
        private final int[] stamp;
        private int search;
        private final LongKeyHeap open = new LongKeyHeap(256);

        public Scratch(GridTopology grid) {
            int tiles = grid.tileCount();
            bestG = new int[tiles];
            cameFrom = new int[tiles];
            stamp = new int[tiles];
        }
    }

    private final GridTopology grid;
    private final int[] neighbors;
    private final int directions;

    public Pathfinder(GridTopology grid) {
        this.grid = grid;
        this.neighbors = grid.neighborTable();
        this.directions = grid.directions();
    }

    public Scratch newScratch() {
        return new Scratch(grid);
    }

    /**
     * @param minStepCost минимально возможная стоимость шага (нужна для допустимой эвристики)
     * @param scratch     рабочая память этого потока, см. {@link #newScratch()}
     * @return номера клеток от start до goal включительно; пустой массив, если пути нет
     */
    public int[] findPath(int start, int goal, MoveCost moveCost, int minStepCost, Scratch scratch) {
        if (start == goal) {
            return new int[] {start};
        }
        int[] bestG = scratch.bestG;
        int[] cameFrom = scratch.cameFrom;
        int[] stamp = scratch.stamp;
        LongKeyHeap open = scratch.open;
        if (++scratch.search == 0) {
            // Счётчик поисков обернулся: старые отметки могли бы совпасть с новыми.
            java.util.Arrays.fill(stamp, 0);
            scratch.search = 1;
        }
        int search = scratch.search;
        open.clear();

        stamp[start] = search;
        bestG[start] = 0;
        cameFrom[start] = GridTopology.NO_TILE;
        open.add(key(grid.distance(start, goal) * minStepCost, 0), start);

        while (!open.isEmpty()) {
            int g = (int) (G_MASK - (open.minKey() & G_MASK));
            int current = open.poll();
            if (g > bestG[current]) {
                continue; // устаревшая запись в очереди
            }
            if (current == goal) {
                return reconstruct(cameFrom, goal);
            }
            for (int d = current * directions, end = d + directions; d < end; d++) {
                int next = neighbors[d];
                if (next == GridTopology.NO_TILE) {
                    continue;
                }
                int step = moveCost.cost(current, next);
                if (step == MoveCost.IMPASSABLE) {
                    continue;
                }
                int nextG = g + step;
                if (stamp[next] != search || nextG < bestG[next]) {
                    stamp[next] = search;
                    bestG[next] = nextG;
                    cameFrom[next] = current;
                    open.add(key(nextG + grid.distance(next, goal) * minStepCost, nextG), next);
                }
            }
        }
        return NO_PATH;
    }

    /** То же с разовой рабочей памятью: удобно для одиночного вызова, в цикле — заводить {@link Scratch}. */
    public int[] findPath(int start, int goal, MoveCost moveCost, int minStepCost) {
        return findPath(start, goal, moveCost, minStepCost, new Scratch(grid));
    }

    /**
     * Обёртка для границы с клиентом: позиции вместо номеров.
     *
     * @return путь от start до goal включительно или empty, если пути нет
     */
    public Optional<List<TilePos>> findPath(TilePos start, TilePos goal, MoveCost moveCost, int minStepCost) {
        int[] tiles = findPath(grid.indexOf(start), grid.indexOf(goal), moveCost, minStepCost);
        if (tiles.length == 0) {
            return Optional.empty();
        }
        List<TilePos> path = new ArrayList<>(tiles.length);
        for (int tile : tiles) {
            path.add(grid.posAt(tile));
        }
        return Optional.of(path);
    }

    /**
     * Порядок выдачи из очереди: меньшая оценка полной длины; при равной — тот, кто прошёл больше
     * (он ближе к цели); при полном равенстве очередь сама берёт меньший номер клетки — порядок
     * однозначен, а значит, и путь.
     */
    private static long key(int f, int g) {
        return ((long) f << G_BITS) | (G_MASK - g);
    }

    private static int[] reconstruct(int[] cameFrom, int goal) {
        int length = 0;
        for (int tile = goal; tile != GridTopology.NO_TILE; tile = cameFrom[tile]) {
            length++;
        }
        int[] path = new int[length];
        for (int tile = goal; tile != GridTopology.NO_TILE; tile = cameFrom[tile]) {
            path[--length] = tile;
        }
        return path;
    }
}
