package dev.game4x.core.ai;

import dev.game4x.core.world.World;

/**
 * Какую войну вести: находит идущий замысел игрока по приказам его юнитов или выбирает новую цель.
 * Мир не меняет. Реализация по умолчанию — {@link TargetPlanner}.
 */
public interface WarPlanner {

    /** Новой войны можно начать с кем угодно: так решают тесты планировщика, где кубика войны нет. */
    int ANY_RIVAL = -2;

    /**
     * @param rival с кем игроку можно начать новую войну ({@link WarDecision#rival}): {@link World#NONE} — ни с кем,
     *              цели только у тех, с кем война уже идёт; {@link #ANY_RIVAL} — с любым
     * @return замысел игрока на этот ход или {@code null} — воевать не с кем или незачем
     */
    Campaign plan(World world, int player, int rival);

    /** {@link #plan(World, int, int)} с новой войной против любого. */
    default Campaign plan(World world, int player) {
        return plan(world, player, ANY_RIVAL);
    }

    /** Идущий замысел игрока — по приказам его юнитов; {@code null} — такого нет. Мир не меняет. */
    Campaign current(World world, int player);

    /**
     * Все идущие замыслы игрока — по приказам его юнитов, в порядке номеров юнитов, что их помнят.
     * По умолчанию замысел один.
     */
    default Campaign[] running(World world, int player) {
        Campaign current = current(world, player);
        return current == null ? new Campaign[0] : new Campaign[] {current};
    }

    /**
     * Ещё один замысел в придачу к идущим: другая цель у того, с кем игрок уже воюет. По умолчанию
     * второго замысла не бывает.
     *
     * @param busy места сбора замыслов, ждущих постройки: цели на их театрах ({@link Forces#sameTheatre}) не
     *             предлагать
     * @return {@code null} — больше воевать не с кем или незачем
     */
    default Campaign another(World world, int player, Campaign[] running, int[] busy) {
        return null;
    }

    /**
     * Цель, ради которой стоит бросить застрявший замысел. По умолчанию — никакой: держаться своего.
     *
     * @param running все идущие замыслы игрока, {@code stuck} среди них
     * @param overdue сколько ходов замысел стоит без продвижения сверх того, что занимает его путь
     * @param rival   с кем можно начать новую войну, как в {@link #plan(World, int, int)}
     * @return {@code null} — держаться своего
     */
    default Campaign instead(World world, int player, Campaign[] running, Campaign stuck, int overdue, int rival) {
        return null;
    }
}
