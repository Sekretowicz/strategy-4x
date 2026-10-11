package dev.game4x.core.ai;

import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Флот игрока вне замыслов: боевые корабли, которые не везут и не охраняют поход. Сколько их нужно —
 * {@link #wanted}, что они делают в ходу — {@link #command}. Реализация по умолчанию — {@link CoastGuard}.
 */
public interface Fleet {

    /** Сколько боевых кораблей вне замыслов игроку нужно сейчас. Мир не меняет. */
    int wanted(World world, int player);

    /** Свободные боевые корабли игрока делают ход: охотятся или возвращаются в порт. */
    void command(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch, RandomGenerator random,
                 MilitaryTrace trace);
}
