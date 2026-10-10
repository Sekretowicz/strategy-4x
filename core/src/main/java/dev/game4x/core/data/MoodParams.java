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
 * @param hurryShields      сколько щитов даёт стройке житель, отданный принудительному труду; ноль —
 *                          ускорять производство нельзя
 * @param resentmentTurns   сколько ходов город помнит каждого такого жителя: пока помнит, один
 *                          довольный в нём недоволен
 * @param hurryGold         сколько золота стоит недостающий щит, когда производство ускоряют за
 *                          деньги; с пустым ящиком щитов — вдвое больше. Ноль — за деньги не ускоряют
 */
public record MoodParams(int contentCitizens, int militaryPolice, int entertainerLuxury, int celebrationSize,
                         int hurryShields, int resentmentTurns, int hurryGold) {

    /** Настроение с принудительным трудом, без ускорения за золото. */
    public MoodParams(int contentCitizens, int militaryPolice, int entertainerLuxury, int celebrationSize,
                      int hurryShields, int resentmentTurns) {
        this(contentCitizens, militaryPolice, entertainerLuxury, celebrationSize, hurryShields, resentmentTurns, 0);
    }

    /** Правила без настроения. */
    public static final MoodParams NONE = new MoodParams(-1, 0, 0, 0);

    /** Настроение без принудительного труда. */
    public MoodParams(int contentCitizens, int militaryPolice, int entertainerLuxury, int celebrationSize) {
        this(contentCitizens, militaryPolice, entertainerLuxury, celebrationSize, 0, 0, 0);
    }

    public MoodParams {
        if (hurryShields < 0 || resentmentTurns < 0 || hurryGold < 0) {
            throw new IllegalArgumentException("Hurry numbers must not be negative");
        }
        if (militaryPolice < 0 || entertainerLuxury < 0 || celebrationSize < 0) {
            throw new IllegalArgumentException("Mood numbers must not be negative");
        }
    }

    /** Есть ли в игре настроение жителей. */
    public boolean active() {
        return contentCitizens >= 0;
    }
}
