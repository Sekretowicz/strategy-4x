package dev.game4x.core.ai;

import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Ведёт юнитов замысла в этом ходу: один командир — сухопутную группу ({@link StackAssault}), другой —
 * перевозку морем ({@link Convoy}). Меняет мир командами {@code core.mechanics}; бой бросает кубики
 * переданным генератором.
 */
public interface Commander {

    void command(World world, Campaign campaign, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                 RandomGenerator random, MilitaryTrace trace);
}
