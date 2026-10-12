package dev.game4x.core.data;

/**
 * Числа правил о варварах в «развёрнутом» виде. Обычно их выводит из одного числа — агрессивности
 * варваров — {@link BarbarianScale#params}; явные числа задают тесты.
 *
 * @param basicUnit       id типа, с которого начинается пешая линия варваров; {@code null} — варваров в игре нет
 * @param advancedUnit    id типа, с которого начинается их вторая линия (конная); {@code null} — второй линии нет
 * @param campsPercent    предел числа лагерей в процентах от числа игроков партии (150 — три лагеря на
 *                        двух игроков); ноль — лагерей нет
 * @param campGold        сколько золота получает игрок, разоривший лагерь
 * @param campSpacing     лагеря не ближе стольких шагов друг к другу
 * @param firstCampTurn   раньше этого хода лагеря сами не появляются
 * @param campTurns       пока лагерей меньше предела, новый появляется в среднем раз во столько ходов;
 *                        ноль — сами не появляются
 * @param unitTurns       раз во столько ходов лагерь получает юнита; ноль — не получает
 * @param raidSize        сколько юнитов сверх сторожа лагерь копит перед набегом; больше в нём не появляется
 * @param raidRange       на сколько шагов от лагеря варвары ищут цель
 * @param advancedPercent какая доля новых юнитов — второй линии, когда она варварам уже доступна
 * @param uprisingPercent какая доля лагерей восстаёт, когда варвары получают новый тип юнита; ноль —
 *                        восстаний нет
 * @param uprisingSize    сколько юнитов разом получает восставший лагерь
 * @param uprisingDelay   через сколько ходов, самое большее, лагерь восстаёт после повода
 * @param sackGoldPercent какую долю казны уносит варвар, ограбивший город
 * @param navalUnit       id типа, с которого начинаются корабли варваров; {@code null} — на море их нет
 * @param shipTurns       раз во столько ходов лагерь у моря спускает на воду корабль; ноль — не спускает
 * @param shipsPercent    предел числа кораблей варваров в мире в процентах от числа игроков партии
 * @param unitsPerPlayer  предел числа юнитов варваров в мире (лагерные, бродячие и корабли вместе) — столько на
 *                        игрока партии плюс {@code landTilesPerUnit}; оба нуля — предела нет
 * @param landTilesPerUnit к пределу прибавляется по юниту на столько клеток суши карты; ноль — суша не в счёт
 * @param attackPercent   варвар нападает, если шанс победить не меньше стольких процентов; восставшие
 *                        шансов не считают
 * @param targetJitter    на сколько процентов, самое большее, случайность завышает оценку защиты города при
 *                        выборе цели набега
 */
public record BarbarianParams(String basicUnit, String advancedUnit, int campsPercent, int campGold, int campSpacing,
                              int firstCampTurn, int campTurns, int unitTurns, int raidSize, int raidRange,
                              int advancedPercent, int uprisingPercent, int uprisingSize, int uprisingDelay,
                              int sackGoldPercent, String navalUnit, int shipTurns, int shipsPercent,
                              int unitsPerPlayer, int landTilesPerUnit, int attackPercent, int targetJitter) {

    /** Порог нападения для конструкторов без чисел ИИ: прежняя константа {@code BarbarianAi} (40 %). */
    public static final int ATTACK_PERCENT = 40;
    /** Разброс оценки цели для конструкторов без чисел ИИ: прежняя константа {@code BarbarianAi} (50 %). */
    public static final int TARGET_JITTER = 50;

    /** Правила без варваров. */
    public static final BarbarianParams NONE = new BarbarianParams(null, null, 0, 0, 0);

    /** Варвары, у которых лагеря сами не появляются, отрядов не копят и не восстают. */
    public BarbarianParams(String basicUnit, String advancedUnit, int campsPercent, int campGold, int campSpacing) {
        this(basicUnit, advancedUnit, campsPercent, campGold, campSpacing, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    /** Варвары без кораблей. */
    public BarbarianParams(String basicUnit, String advancedUnit, int campsPercent, int campGold, int campSpacing,
                           int firstCampTurn, int campTurns, int unitTurns, int raidSize, int raidRange,
                           int advancedPercent, int uprisingPercent, int uprisingSize, int uprisingDelay,
                           int sackGoldPercent) {
        this(basicUnit, advancedUnit, campsPercent, campGold, campSpacing, firstCampTurn, campTurns, unitTurns,
                raidSize, raidRange, advancedPercent, uprisingPercent, uprisingSize, uprisingDelay, sackGoldPercent,
                null, 0, 0);
    }

    /** Варвары без предела числа юнитов, с прежними числами ИИ. */
    public BarbarianParams(String basicUnit, String advancedUnit, int campsPercent, int campGold, int campSpacing,
                           int firstCampTurn, int campTurns, int unitTurns, int raidSize, int raidRange,
                           int advancedPercent, int uprisingPercent, int uprisingSize, int uprisingDelay,
                           int sackGoldPercent, String navalUnit, int shipTurns, int shipsPercent) {
        this(basicUnit, advancedUnit, campsPercent, campGold, campSpacing, firstCampTurn, campTurns, unitTurns,
                raidSize, raidRange, advancedPercent, uprisingPercent, uprisingSize, uprisingDelay, sackGoldPercent,
                navalUnit, shipTurns, shipsPercent, 0, 0);
    }

    /** Варвары с прежними числами ИИ ({@link #ATTACK_PERCENT}, {@link #TARGET_JITTER}). */
    public BarbarianParams(String basicUnit, String advancedUnit, int campsPercent, int campGold, int campSpacing,
                           int firstCampTurn, int campTurns, int unitTurns, int raidSize, int raidRange,
                           int advancedPercent, int uprisingPercent, int uprisingSize, int uprisingDelay,
                           int sackGoldPercent, String navalUnit, int shipTurns, int shipsPercent,
                           int unitsPerPlayer, int landTilesPerUnit) {
        this(basicUnit, advancedUnit, campsPercent, campGold, campSpacing, firstCampTurn, campTurns, unitTurns,
                raidSize, raidRange, advancedPercent, uprisingPercent, uprisingSize, uprisingDelay, sackGoldPercent,
                navalUnit, shipTurns, shipsPercent, unitsPerPlayer, landTilesPerUnit, ATTACK_PERCENT, TARGET_JITTER);
    }

    public BarbarianParams {
        if (unitsPerPlayer < 0 || landTilesPerUnit < 0 || shipTurns < 0 || shipsPercent < 0 || targetJitter < 0 || campsPercent < 0 || campGold < 0 || campSpacing < 0 || firstCampTurn < 0 || campTurns < 0 || unitTurns < 0
                || raidSize < 0 || raidRange < 0 || uprisingSize < 0 || uprisingDelay < 0) {
            throw new IllegalArgumentException("Barbarian numbers must not be negative");
        }
        if (advancedPercent < 0 || advancedPercent > 100 || uprisingPercent < 0 || uprisingPercent > 100
                || sackGoldPercent < 0 || sackGoldPercent > 100 || attackPercent < 0 || attackPercent > 100) {
            throw new IllegalArgumentException("Barbarian shares must be percents: advanced " + advancedPercent
                    + ", uprising " + uprisingPercent + ", sack " + sackGoldPercent + ", attack " + attackPercent);
        }
    }

    /** Есть ли в игре варвары: задан их тип юнита и разрешён хотя бы один лагерь. */
    public boolean active() {
        return basicUnit != null && campsPercent > 0;
    }
}
