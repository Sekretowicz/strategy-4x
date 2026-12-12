package dev.game4x.core.ai;

import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.world.World;

/**
 * Что ИИ изучает: приоритеты технологий для игрока и выбор по ним. Мир не меняет, случайности нет:
 * тот же мир — те же приоритеты. Что можно изучать, цену и срок знает {@link ResearchRules}; здесь —
 * только оценка. Берётся ли игрок за выбранное, решает {@link AiPlayer}. Реализация по умолчанию —
 * {@link UnlockPlanner}.
 */
public interface ResearchPlanner {

    /**
     * Приоритеты технологий игрока.
     *
     * @return массив по номеру технологии в {@link World#techs()}: чем больше, тем нужнее; у тех, что
     *         изучать нельзя, — ноль (выбор их всё равно не берёт). Массив новый, его можно хранить
     */
    long[] priorities(World world, int player);

    /**
     * Что изучать: открытая для изучения технология с наибольшим приоритетом, при равенстве — с меньшим
     * номером. Открытая с нулевым приоритетом тоже годится: изучать что-то лучше, чем ничего.
     *
     * @return номер технологии или {@link World#NONE}, если изучать нечего
     */
    default int choose(World world, int player) {
        long[] priorities = priorities(world, player);
        int best = World.NONE;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (ResearchRules.canResearch(world, player, tech)
                    && (best == World.NONE || priorities[tech] > priorities[best])) {
                best = tech;
            }
        }
        return best;
    }
}
