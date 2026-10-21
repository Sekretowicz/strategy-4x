package dev.game4x.core.data;

/**
 * Числа шпионажа: во что обходится осторожность и каковы шансы миссий. Пока приходят из импорта Civ3 (числа
 * оригинала по статье «A Study of Espionage Missions», {@code docs/REFERENCE_CIV3_MECHANICS.md}, «Шпионаж»).
 * Массивы — по режиму риска: «Immediately», «Carefully», «Safely».
 *
 * @param riskCostPercent    сколько процентов цены рискованной миссии платят в каждом режиме
 * @param diplomatEscapePercent шанс дипломата не попасться (миссия через посольство) в каждом режиме
 * @param spyEscapePercent   шанс внедрённого шпиона не попасться в каждом режиме
 * @param successPercent     шанс, что непойманный исполнитель рискованной миссии добьётся своего
 * @param plantPercent       шанс внедрить шпиона; провал — шпиона поймали
 * @param plantRetryOneIn    после провала внедрения новая попытка закрыта; запрет снимается в конце хода с шансом
 *                           один из стольких; ноль — не снимается никогда
 */
public record EspionageParams(int[] riskCostPercent, int[] diplomatEscapePercent, int[] spyEscapePercent,
                              int successPercent, int plantPercent, int plantRetryOneIn) {

    /** Сколько режимов риска. */
    public static final int RISKS = 3;

    /** Шпионажа нет: миссии без наценки за осторожность и без шансов. */
    public static final EspionageParams NONE = new EspionageParams(new int[] {100, 100, 100}, new int[RISKS],
            new int[RISKS], 0, 0, 0);

    public EspionageParams {
        riskCostPercent = copy(riskCostPercent, Integer.MAX_VALUE, "risk cost");
        diplomatEscapePercent = copy(diplomatEscapePercent, 100, "diplomat escape");
        spyEscapePercent = copy(spyEscapePercent, 100, "spy escape");
        if (successPercent < 0 || successPercent > 100 || plantPercent < 0 || plantPercent > 100
                || plantRetryOneIn < 0) {
            throw new IllegalArgumentException("Espionage chances must be percents: " + successPercent + ", "
                    + plantPercent + ", " + plantRetryOneIn);
        }
    }

    private static int[] copy(int[] values, int max, String what) {
        if (values == null || values.length != RISKS) {
            throw new IllegalArgumentException("Espionage " + what + " needs one number per risk level");
        }
        for (int value : values) {
            if (value < 0 || value > max) {
                throw new IllegalArgumentException("Espionage " + what + " out of range: " + value);
            }
        }
        return values.clone();
    }

    /** Наценка режима риска в процентах цены. */
    public int costPercent(int risk) {
        return riskCostPercent[risk];
    }

    /** Шанс не попасться в режиме риска: у шпиона свой, у дипломата — свой. */
    public int escapePercent(boolean spy, int risk) {
        return spy ? spyEscapePercent[risk] : diplomatEscapePercent[risk];
    }
}
