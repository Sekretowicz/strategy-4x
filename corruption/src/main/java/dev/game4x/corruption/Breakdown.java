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
                               int nopt, long armyPower, long armyFree, int reductionBp, int capReductionBp) {
        int total = Model.totalBp(w, distance, maxDistance, inNetwork, cities, nopt, armyPower, armyFree,
                reductionBp, capReductionBp);
        return new Breakdown(w.baseBp(), Model.distanceBp(w, distance, maxDistance, inNetwork),
                Model.sizeBp(w, cities, nopt), Model.armyBp(w, armyPower, armyFree, nopt), Math.max(0, reductionBp),
                Model.cap(w, capReductionBp), total, table.levelOf(total));
    }
}
