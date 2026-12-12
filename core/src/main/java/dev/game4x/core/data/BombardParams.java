package dev.game4x.core.data;

/**
 * Числа обстрела и противовоздушной обороны. Что из них следует, решают {@code core.mechanics.BombardRules} и
 * {@code core.mechanics.AirRules}.
 *
 * @param buildingDefense         защита постройки города и улучшения клетки от выстрела; в Civ3 — 16
 * @param citizenDefense          защита жителя города от выстрела; в Civ3 — 16
 * @param interceptPercent        шанс, что дежурный истребитель или зенитная батарея города вступят в дело
 *                                против обычного самолёта; в Civ3 — 50
 * @param stealthInterceptPercent то же против самолёта-невидимки; в Civ3 — 5
 * @param flakDivisor             во сколько раз сила ПВО юнита в формуле меньше числа его типа; в Civ3 — 10
 * @param flakUnits               сколько юнитов ПВО клетки стреляют по одному самолёту; в Civ3 — 4
 */
public record BombardParams(int buildingDefense, int citizenDefense, int interceptPercent,
                            int stealthInterceptPercent, int flakDivisor, int flakUnits) {

    /** Обстрел бьёт только по юнитам: жители, постройки и улучшения клеток ему не цель; ПВО нет. */
    public static final BombardParams NONE = new BombardParams(0, 0);

    /** Правила без противовоздушной обороны: самолёты никто не перехватывает и не сбивает. */
    public BombardParams(int buildingDefense, int citizenDefense) {
        this(buildingDefense, citizenDefense, 0, 0, 1, 0);
    }

    public BombardParams {
        if (buildingDefense < 0 || citizenDefense < 0) {
            throw new IllegalArgumentException("BombardParams: defense must not be negative");
        }
        if (interceptPercent < 0 || interceptPercent > 100 || stealthInterceptPercent < 0
                || stealthInterceptPercent > 100) {
            throw new IllegalArgumentException("BombardParams: intercept chances are percents");
        }
        if (flakDivisor < 1 || flakUnits < 0) {
            throw new IllegalArgumentException("BombardParams: flakDivisor must be positive, flakUnits not negative");
        }
    }

    /** Могут ли постройки и улучшения клеток пострадать от обстрела. */
    public boolean buildings() {
        return buildingDefense > 0;
    }

    /** Могут ли жители города пострадать от обстрела. */
    public boolean citizens() {
        return citizenDefense > 0;
    }
}
