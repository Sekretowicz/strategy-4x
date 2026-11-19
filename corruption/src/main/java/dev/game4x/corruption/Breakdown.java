package dev.game4x.corruption;

/**
 * Разбивка потерь города для экрана и подсказок: слагаемые, потолок и итог, в десятитысячных. У каждого скрытого числа
 * осознанный статус (принцип {@code docs/TODO_MECHANICS.md}): игрок видит, из чего сложились потери.
 *
 * @param level уровень словом, выведенный из итога
 */
public record Breakdown(int base, int distance, int size, int army, int reduction, int cap, int total, String level) {

    /** Собирает разбивку теми же функциями, что считают итог. */
    public static Breakdown of(Weights w, Table table, int distance, int maxDistance, boolean inNetwork, int cities,
                               int nopt, long armyUnits, long armyFree, int reductionBp, int capReductionBp) {
        return of(w, table, distance, maxDistance, inNetwork, cities, nopt, armyUnits, armyFree, reductionBp,
                capReductionBp, 100);
    }

    /** То же с поправкой платы за расстояние в процентах ({@link Model#totalBp}). */
    public static Breakdown of(Weights w, Table table, int distance, int maxDistance, boolean inNetwork, int cities,
                               int nopt, long armyUnits, long armyFree, int reductionBp, int capReductionBp,
                               int distancePercent) {
        int total = Model.totalBp(w, distance, maxDistance, inNetwork, cities, nopt, armyUnits, armyFree,
                reductionBp, capReductionBp, distancePercent);
        return new Breakdown(w.baseBp(), Model.distanceBp(w, distance, maxDistance, inNetwork) * distancePercent / 100,
                Model.sizeBp(w, cities, nopt), Model.armyBp(w, armyUnits, armyFree, nopt), Math.max(0, reductionBp),
                Model.cap(w, capReductionBp), total, table.levelOf(total));
    }
}
