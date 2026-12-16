package dev.game4x.core.ai;

import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.world.World;

/**
 * Пути, найденные один раз на стопку: юниты одного игрока и одного рода (сухопутный, корабль, самолёт; умеет ли
 * занять пустой город), стоящие на одной клетке и идущие к одной цели, получают один и тот же путь. Живёт одну
 * раздачу приказов одного игрока: пока ходят только его юниты, путь, найденный для первого, годен и остальным —
 * свои юниты дорогу своим не загораживают. Пути не меняются: их массивы общие.
 */
final class SharedPaths {

    private int count;
    private int[] from = new int[8];
    private int[] goal = new int[8];
    private int[] kind = new int[8];
    private int[][] paths = new int[8][];

    /** Путь юнита к цели: готовый, если такой уже искали из его клетки для юнита того же рода, иначе новый. */
    int[] path(World world, int unit, int target, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        int[] known = known(world, unit, target);
        return known != null ? known : remember(world, unit, target,
                UnitMovement.path(world, unit, target, pathfinder, scratch));
    }

    /**
     * Готовый путь из клетки юнита для юнита того же рода; {@code null} — такого ещё не искали.
     *
     * @param target цель, к которой путь искали: клетка или иной ключ, понятный вызывающему (у варваров — город)
     */
    int[] known(World world, int unit, int target) {
        int tile = world.units().tile(unit);
        int sort = kind(world, unit);
        for (int i = 0; i < count; i++) {
            if (from[i] == tile && goal[i] == target && kind[i] == sort) {
                return paths[i];
            }
        }
        return null;
    }

    /** Запоминает путь, найденный из клетки юнита к цели, и возвращает его же. */
    int[] remember(World world, int unit, int target, int[] found) {
        int tile = world.units().tile(unit);
        int sort = kind(world, unit);
        if (count == from.length) {
            from = java.util.Arrays.copyOf(from, count * 2);
            goal = java.util.Arrays.copyOf(goal, count * 2);
            kind = java.util.Arrays.copyOf(kind, count * 2);
            paths = java.util.Arrays.copyOf(paths, count * 2);
        }
        from[count] = tile;
        goal[count] = target;
        kind[count] = sort;
        paths[count++] = found;
        return found;
    }

    /** Юнит идёт к цели по общему пути, пока хватает хода. @return сколько шагов сделано */
    int moveToward(World world, int unit, int target, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit) || world.units().tile(unit) == target) {
            return 0;
        }
        int[] found = path(world, unit, target, pathfinder, scratch);
        return UnitMovement.moveAlong(world, unit, found, found.length - 1);
    }

    /** Род юнита для поиска пути: от него зависит, куда он может встать. */
    private static int kind(World world, int unit) {
        int sort = world.units().owner(unit) << 4;
        sort |= world.units().air(unit) ? 1 : world.units().sea(unit) ? 2 : 0;
        return sort | (world.units().def(unit).attack() > 0 ? 4 : 0);
    }
}
