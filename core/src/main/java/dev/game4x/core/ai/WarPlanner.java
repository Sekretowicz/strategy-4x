package dev.game4x.core.ai;

import dev.game4x.core.world.World;

/**
 * Какую войну вести: находит идущий замысел игрока по приказам его юнитов или выбирает новую цель.
 * Мир не меняет. Реализация по умолчанию — {@link TargetPlanner}.
 */
public interface WarPlanner {

    /** @return замысел игрока на этот ход или {@code null} — воевать не с кем или незачем */
    Campaign plan(World world, int player);

    /** Идущий замысел игрока — по приказам его юнитов; {@code null} — такого нет. Мир не меняет. */
    Campaign current(World world, int player);
}
