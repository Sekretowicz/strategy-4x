package dev.game4x.core.ai;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

/**
 * Куда игрок дойдёт посуху от клетки: разлив по проходимой суше в обход чужих городов (сквозь них не
 * ходят). Один материк — ещё не дорога: чужой город на перешейке не обойти. Чужие юниты не в счёт — к
 * приходу группы они уйдут или будут разбиты. Снимок: после изменения мира брать новый.
 */
final class LandReach {

    private final GridTopology grid;
    private final long[] reached;

    LandReach(World world, int player, int from) {
        grid = world.map().grid();
        reached = Bits.create(grid.tileCount());
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int[] queue = new int[grid.tileCount()];
        int head = 0;
        int tail = 0;
        queue[tail++] = from;
        Bits.set(reached, from);
        while (head < tail) {
            int tile = queue[head++];
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next == GridTopology.NO_TILE || Bits.get(reached, next) || world.map().isWater(next)
                        || world.map().impassable(next)) {
                    continue;
                }
                int city = world.cityAt(next);
                if (city != World.NONE && world.cityOwner(city) != player) {
                    continue;
                }
                Bits.set(reached, next);
                queue[tail++] = next;
            }
        }
    }

    /** Дойдёт ли игрок до самой клетки. */
    boolean covers(int tile) {
        return Bits.get(reached, tile);
    }

    /** Дойдёт ли игрок до клетки по соседству с этой — так подходят к чужому городу. */
    boolean nextTo(int target) {
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[target * directions + d];
            if (next != GridTopology.NO_TILE && Bits.get(reached, next)) {
                return true;
            }
        }
        return false;
    }
}
