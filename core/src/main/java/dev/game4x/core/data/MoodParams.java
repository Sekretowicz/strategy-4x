package dev.game4x.core.data;

/**
 * Числа правил о настроении жителей. Пока приходят из импорта Civ3, позже — из data/rules/*.json.
 *
 * @param contentCitizens   сколько жителей города рождаются довольными; остальные — недовольными.
 *                          Отрицательное — настроения в игре нет: все довольны, беспорядков не бывает
 * @param militaryPolice    скольких недовольных, самое большее, делают довольными войска в городе
 *                          (по одному на юнита)
 * @param entertainerLuxury сколько торговли на развлечения даёт житель, не занятый на клетке
 * @param celebrationSize   с какого размера город празднует, когда в нём нет недовольных и счастливых
 *                          больше, чем довольных; ноль — праздников нет
 */
public record MoodParams(int contentCitizens, int militaryPolice, int entertainerLuxury, int celebrationSize) {

    /** Правила без настроения. */
    public static final MoodParams NONE = new MoodParams(-1, 0, 0, 0);

    public MoodParams {
        if (militaryPolice < 0 || entertainerLuxury < 0 || celebrationSize < 0) {
            throw new IllegalArgumentException("Mood numbers must not be negative");
        }
    }

    /** Есть ли в игре настроение жителей. */
    public boolean active() {
        return contentCitizens >= 0;
    }
}
