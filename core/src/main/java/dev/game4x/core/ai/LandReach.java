package dev.game4x.core.ai;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

/**
 * Куда игрок дойдёт посуху от клетки и за сколько шагов: разлив по проходимой суше в обход чужих городов (сквозь них
 * не ходят). Один материк — ещё не дорога: чужой город на перешейке не обойти. Чужие юниты не в счёт — к приходу
 * группы они уйдут или будут разбиты (заслон пробивает {@link StackAssault}); рельеф и дороги тоже: шаги — мерка пути, а не точная цена.
 * Снимок: после изменения мира брать новый.
 */
final class LandReach {

    /** Шагов до клетки, до которой не дойти. */
    static final int UNREACHED = Integer.MAX_VALUE;

    private final GridTopology grid;
    /** Шагов от начала до клетки; {@link #UNREACHED} — не дойти. */
    private final int[] steps;

    LandReach(World world, int player, int from) {
        grid = world.map().grid();
        steps = new int[grid.tileCount()];
        java.util.Arrays.fill(steps, UNREACHED);
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int[] queue = new int[grid.tileCount()];
        int head = 0;
        int tail = 0;
        queue[tail++] = from;
        steps[from] = 0;
        while (head < tail) {
            int tile = queue[head++];
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next == GridTopology.NO_TILE || steps[next] != UNREACHED || world.map().isWater(next)
                        || world.map().impassable(next)) {
                    continue;
                }
                int city = world.cityAt(next);
                if (city != World.NONE && world.cityOwner(city) != player) {
                    continue;
                }
                steps[next] = steps[tile] + 1;
                queue[tail++] = next;
            }
        }
    }

    /** Шагов до клетки; {@link #UNREACHED} — не дойти. */
    int steps(int tile) {
        return steps[tile];
    }

    /** Дойдёт ли игрок до самой клетки. */
    boolean covers(int tile) {
        return steps[tile] != UNREACHED;
    }

    /** Дойдёт ли игрок до клетки по соседству с этой — так подходят к чужому городу. */
    boolean nextTo(int target) {
        return stepsNextTo(target) != UNREACHED;
    }

    /** Шагов до ближайшей соседки клетки (и шаг в неё самой); {@link #UNREACHED} — не подойти. */
    int stepsNextTo(int target) {
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int best = UNREACHED;
        for (int d = 0; d < directions; d++) {
            int next = neighbors[target * directions + d];
            if (next != GridTopology.NO_TILE) {
                best = Math.min(best, steps[next]);
            }
        }
        return best == UNREACHED ? UNREACHED : best + 1;
    }
}
