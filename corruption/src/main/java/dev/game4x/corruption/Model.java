package dev.game4x.corruption;

/**
 * Расчёт потерь города: чистые функции на числах (правила 5–7 корневого {@code CLAUDE.md}). Мира тут нет: расстояние,
 * число городов, силу армии и действие построек собирает {@code core}.
 *
 * <pre>
 * итог = clamp(base + distance + size + army − reduction, 0, max(cap − capReduction, 0))
 * </pre>
 *
 * Здания СКЛАДЫВАЮТСЯ в процентах (правило 4), а не перемножаются, как {@code 0.5^Ni} в оригинале. Все слагаемые
 * гладкие: ни порогов, ни обрывов.
 */
public final class Model {

    private static final long FULL = 10_000;
    private static final long PM = 1_000;

    private Model() {
    }

    /**
     * Оптимальное число городов державы с поправками уровня: {@code OCN·L% · (1 + c + Gr + Gp·Nwe)}, не меньше 1.
     *
     * @param optimalCities  OCN с учётом процента сложности: оптимум для мира и уровня (целое)
     * @param bonusPm        прибавки державы, в тысячных: торговая цивилизация (+250 в оригинале) и т. п.
     * @param wonderCount    сколько у державы действующих чудес против коррупции (Forbidden Palace, Secret Police HQ)
     */
    public static int nopt(Weights w, int optimalCities, int bonusPm, int wonderCount) {
        long scale = PM + bonusPm + w.noptGrPm() + (long) w.noptGpPm() * Math.max(0, wonderCount);
        return (int) Math.max(1, Math.max(0, optimalCities) * Math.max(0, scale) / PM);
    }

    /** Доля от расстояния: {@code min(d, MaxD) / MaxD × distanceBp}; вне торговой сети расстояние больше. */
    public static int distanceBp(Weights w, int distance, int maxDistance, boolean inNetwork) {
        if (maxDistance <= 0 || distance <= 0) {
            return 0;
        }
        long d = inNetwork ? distance : (long) distance * w.offNetworkPercent() / 100;
        return (int) (Math.min(d, maxDistance) * w.distanceBp() / maxDistance);
    }

    /**
     * Плата за размер державы: {@code r² / (1 + r²) × sizeBp}, где {@code r = города / Nopt}. Почти нуль у малой
     * державы, половина предела на оптимуме, стремится к пределу у сверхдержавы; без изломов.
     */
    public static int sizeBp(Weights w, int cities, int nopt) {
        return saturating(w.sizeBp(), (long) Math.max(0, cities) * PM / Math.max(1, nopt));
    }

    /** Численность армии, которая не крадёт: {@code armyFreePerCity} на каждый город (гарнизоны). */
    public static long armyFree(Weights w, int cities) {
        return (long) w.armyFreePerCity() * Math.max(0, cities);
    }

    /**
     * Плата за армию, той же формы, что за размер: {@code r = (юниты − бесплатные) / (Nopt × armyPerOptCity)}.
     * Действует при любой форме правления; нулевой {@code armyBp} только у набора {@code none}.
     */
    public static int armyBp(Weights w, long armyUnits, long armyFree, int nopt) {
        if (w.armyBp() == 0 || armyUnits <= armyFree) {
            return 0;
        }
        long scale = (long) Math.max(1, nopt) * w.armyPerOptCity();
        return saturating(w.armyBp(), (armyUnits - armyFree) * PM / scale);
    }

    private static int saturating(int limitBp, long ratioPm) {
        long square = ratioPm * ratioPm;
        return (int) (limitBp * square / (PM * PM + square));
    }

    /** Потолок потерь города: {@code max(cap − capReduction, 0)}. */
    public static int cap(Weights w, int capReductionBp) {
        return Math.max(0, w.capBp() - Math.max(0, capReductionBp));
    }

    /** Итоговая доля потерь города в десятитысячных. */
    public static int totalBp(Weights w, int distance, int maxDistance, boolean inNetwork, int cities, int nopt,
                              long armyUnits, long armyFree, int reductionBp, int capReductionBp) {
        return totalBp(w, distance, maxDistance, inNetwork, cities, nopt, armyUnits, armyFree, reductionBp,
                capReductionBp, 100);
    }

    /**
     * То же с поправкой платы за расстояние: {@code distancePercent} — сколько процентов её остаётся (праздник у waste —
     * {@link Weights#celebrationDistancePercent()}).
     */
    public static int totalBp(Weights w, int distance, int maxDistance, boolean inNetwork, int cities, int nopt,
                              long armyUnits, long armyFree, int reductionBp, int capReductionBp,
                              int distancePercent) {
        long sum = (long) w.baseBp() + (long) distanceBp(w, distance, maxDistance, inNetwork) * distancePercent / 100
                + sizeBp(w, cities, nopt)
                + armyBp(w, armyUnits, armyFree, nopt) - Math.max(0, reductionBp);
        return (int) Math.max(0, Math.min(sum, cap(w, capReductionBp)));
    }

    /** Сколько потеряно из сырого урожая города: доля × урожай, округление к ближайшему целому. */
    public static int lost(int raw, int bp) {
        if (raw <= 0 || bp <= 0) {
            return 0;
        }
        return (int) Math.min(raw, ((long) raw * Math.min(bp, (int) FULL) + FULL / 2) / FULL);
    }
}
