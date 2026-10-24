package dev.game4x.core.ai;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

/**
 * За сколько шагов корабль доплывёт от порта до клеток воды: разлив по воде от соседних с портом клеток (выход из
 * порта — шаг). Мерка пути морем в обход островов и материков; течений, льда и чужих кораблей не знает.
 * Снимок: после изменения мира брать новый.
 */
final class SeaReach {

    /** Шагов до клетки, до которой не доплыть. */
    static final int UNREACHED = Integer.MAX_VALUE;

    private final int port;
    private final int[] steps;

    SeaReach(World world, int port) {
        this.port = port;
        GridTopology grid = world.map().grid();
        steps = new int[grid.tileCount()];
        java.util.Arrays.fill(steps, UNREACHED);
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int[] queue = new int[grid.tileCount()];
        int head = 0;
        int tail = 0;
        for (int d = 0; d < directions; d++) {
            int next = neighbors[port * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next) && steps[next] == UNREACHED) {
                steps[next] = 1;
                queue[tail++] = next;
            }
        }
        while (head < tail) {
            int tile = queue[head++];
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next == GridTopology.NO_TILE || steps[next] != UNREACHED || !world.map().isWater(next)) {
                    continue;
                }
                steps[next] = steps[tile] + 1;
                queue[tail++] = next;
            }
        }
    }

    int port() {
        return port;
    }

    /** Шагов от порта до клетки воды; {@link #UNREACHED} — не доплыть. */
    int steps(int water) {
        return steps[water];
    }
}
