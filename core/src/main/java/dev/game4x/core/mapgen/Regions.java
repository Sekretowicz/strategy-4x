package dev.game4x.core.mapgen;

import dev.game4x.core.grid.GridTopology;

import java.util.Arrays;
import java.util.function.IntPredicate;

/**
 * Связные области карты: массивы суши, водоёмы. Клетки связаны, если они соседи по
 * {@link GridTopology#neighbors}, то есть между ними можно сделать шаг.
 */
public final class Regions {

    /** Метка клетки, не входящей ни в одну область. */
    public static final int NONE = -1;

    private final int[] label;
    private final int[] size;

    private Regions(int[] label, int[] size) {
        this.label = label;
        this.size = size;
    }

    /**
     * Размечает области из клеток, для которых {@code member} истинен.
     * Области нумеруются с нуля в порядке первой встреченной клетки, поэтому нумерация стабильна.
     *
     * @param member принимает номер клетки
     */
    public static Regions label(GridTopology grid, IntPredicate member) {
        int[] label = new int[grid.tileCount()];
        Arrays.fill(label, NONE);
        int[] sizes = new int[16];
        int count = 0;
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        // Каждая клетка попадает в очередь не больше одного раза.
        int[] queue = new int[label.length];
        for (int start = 0; start < label.length; start++) {
            if (label[start] != NONE || !member.test(start)) {
                continue;
            }
            if (count == sizes.length) {
                sizes = Arrays.copyOf(sizes, count * 2);
            }
            label[start] = count;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            while (head < tail) {
                int tile = queue[head++];
                sizes[count]++;
                for (int d = tile * directions, end = d + directions; d < end; d++) {
                    int neighbor = neighbors[d];
                    if (neighbor != GridTopology.NO_TILE && label[neighbor] == NONE && member.test(neighbor)) {
                        label[neighbor] = count;
                        queue[tail++] = neighbor;
                    }
                }
            }
            count++;
        }
        return new Regions(label, Arrays.copyOf(sizes, count));
    }

    public int count() {
        return size.length;
    }

    /** Номер области клетки или {@link #NONE}. */
    public int regionOf(int tile) {
        return label[tile];
    }

    public int sizeOf(int region) {
        return size[region];
    }

    /** Номер самой большой области; при равенстве — с меньшим номером. {@link #NONE}, если областей нет. */
    public int largest() {
        int best = NONE;
        for (int i = 0; i < size.length; i++) {
            if (best == NONE || size[i] > size[best]) {
                best = i;
            }
        }
        return best;
    }

    /**
     * Какие из областей «открытые» — мировой океан, а не замкнутый водоём. Открытая область касается
     * края карты (суша к краю не подходит). На карте без краёв (тор) открытой считается самая
     * большая область и все сравнимые с ней по размеру.
     */
    public boolean[] openToWorld(GridTopology grid) {
        boolean[] open = new boolean[size.length];
        int largest = largest();
        for (int region = 0; region < size.length; region++) {
            open[region] = size[region] * 4L >= size[largest];
        }
        for (int tile = 0; tile < label.length; tile++) {
            if (label[tile] != NONE && atMapEdge(grid, tile)) {
                open[label[tile]] = true;
            }
        }
        return open;
    }

    /** Стоит ли клетка у края карты: в какую-то сторону от неё клеток нет. */
    public static boolean atMapEdge(GridTopology grid, int tile) {
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = tile * directions, end = d + directions; d < end; d++) {
            if (neighbors[d] == GridTopology.NO_TILE) {
                return true;
            }
        }
        return false;
    }

    /**
     * Расстояние в шагах от каждой клетки до ближайшей клетки-источника. У источников — 0;
     * если источников нет, везде {@link Integer#MAX_VALUE}.
     */
    public static int[] distanceFrom(GridTopology grid, IntPredicate source) {
        int[] distance = new int[grid.tileCount()];
        Arrays.fill(distance, Integer.MAX_VALUE);
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        // Поиск в ширину: расстояние клетки назначается один раз, и в очередь она попадает один раз.
        int[] queue = new int[distance.length];
        int head = 0;
        int tail = 0;
        for (int i = 0; i < distance.length; i++) {
            if (source.test(i)) {
                distance[i] = 0;
                queue[tail++] = i;
            }
        }
        while (head < tail) {
            int tile = queue[head++];
            for (int d = tile * directions, end = d + directions; d < end; d++) {
                int neighbor = neighbors[d];
                if (neighbor != GridTopology.NO_TILE && distance[neighbor] > distance[tile] + 1) {
                    distance[neighbor] = distance[tile] + 1;
                    queue[tail++] = neighbor;
                }
            }
        }
        return distance;
    }
}
