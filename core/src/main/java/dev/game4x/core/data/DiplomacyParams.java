package dev.game4x.core.data;

/**
 * Числа правил о дипломатии: сделки, посольства и цены-заглушки, по которым ИИ судит о сделке. Пока
 * приходят из импорта Civ3 (там их нет — числа импортёра наши), позже — из data/rules/*.json.
 *
 * @param dealTurns        сколько ходов сделка обязательна: отменивший её раньше её срывает; ноль —
 *                         сделок и посольств в игре нет
 * @param embassyCost      сколько золота стоит посольство
 * @param peaceWorth       во сколько золота ИИ ценит мир
 * @param perTurnWorth     во сколько раз золото за ход дороже разового (за весь срок сделки)
 * @param luxuryPerCity    цена вида роскоши за каждый город получателя
 * @param resourceWorth    цена стратегического ресурса
 * @param allianceWorth    цена военного союза
 * @param embargoWorth     цена эмбарго
 * @param protectionWorth  цена пакта о взаимной защите
 * @param passageWorth     цена права прохода
 * @param contactWorth     цена контакта с третьей стороной
 * @param workerWorth      цена рабочего
 * @param closePercent     получаю не меньше стольких процентов от отдаю — «почти» (отказ, но близко)
 * @param doubtfulPercent  не меньше стольких — просто отказ; меньше — «оскорбление»
 */
public record DiplomacyParams(int dealTurns, int embassyCost, int peaceWorth, int perTurnWorth, int luxuryPerCity,
                              int resourceWorth, int allianceWorth, int embargoWorth, int protectionWorth,
                              int passageWorth, int contactWorth, int workerWorth, int closePercent,
                              int doubtfulPercent) {

    /** Правила без дипломатии: ни сделок, ни посольств. */
    public static final DiplomacyParams NONE = new DiplomacyParams(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    public DiplomacyParams {
        if (dealTurns < 0 || embassyCost < 0 || peaceWorth < 0 || perTurnWorth < 0 || luxuryPerCity < 0
                || resourceWorth < 0 || allianceWorth < 0 || embargoWorth < 0 || protectionWorth < 0
                || passageWorth < 0 || contactWorth < 0 || workerWorth < 0) {
            throw new IllegalArgumentException("Diplomacy numbers must not be negative");
        }
        if (doubtfulPercent < 0 || closePercent < doubtfulPercent || closePercent > 100) {
            throw new IllegalArgumentException("Deal judgement thresholds must be 0 <= doubtful <= close <= 100: "
                    + doubtfulPercent + ", " + closePercent);
        }
    }

    /** Есть ли в игре сделки и посольства. */
    public boolean active() {
        return dealTurns > 0;
    }
}
