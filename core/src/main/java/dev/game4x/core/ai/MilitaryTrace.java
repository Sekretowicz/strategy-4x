package dev.game4x.core.ai;

/**
 * Кому военный ИИ рассказывает, что он делает: трасса решений ({@code AiTrace}) и тесты. На решения
 * не влияет. Все методы по умолчанию ничего не делают.
 */
public interface MilitaryTrace {

    /** Ничего не слушает. */
    MilitaryTrace NONE = new MilitaryTrace() {
    };

    /** Игрок выбрал новую цель. */
    default void planned(Campaign campaign) {
    }

    /** Группа выступила (посуху — из места сбора; морем — отплыла из порта), война объявлена. */
    default void launched(Campaign campaign, int units) {
    }

    /**
     * Конвой выходит из порта.
     *
     * @param transports    сколько гружёных транспортов
     * @param escorts       сколько боевых кораблей с ними
     * @param selfEscorting все транспорты ходят без охраны сами (обе морские роли)
     */
    default void departed(Campaign campaign, int transports, int escorts, boolean selfEscorting) {
    }

    /**
     * Транспорт сделал ход с грузом.
     *
     * @param escorts сколько боевых кораблей идёт с ним на одной клетке
     * @param alone   транспорт без охраны — разрешено только кораблю с обеими морскими ролями
     */
    default void sailed(Campaign campaign, int transport, int cargo, int escorts, boolean alone) {
    }

    /** Юнит сошёл с корабля на сушу. */
    default void landed(Campaign campaign, int unit, int tile) {
    }

    /**
     * Юнит напал на клетку; {@code fromShip} — с борта, {@code won} — уцелел и победил. Проигравшего уже нет
     * в мире: его номер можно сравнивать, но не спрашивать о нём мир.
     */
    default void attacked(Campaign campaign, int unit, int tile, boolean fromShip, boolean won) {
    }

    /** Корабль береговой охраны ({@link Fleet}) напал на вражеский корабль; {@code won} — уцелел и победил. */
    default void hunted(int player, int ship, int tile, boolean won) {
    }

    /** Город-цель взят. */
    default void captured(Campaign campaign) {
    }

    /** Замысел брошен: цель пропала или сил не осталось. */
    default void abandoned(Campaign campaign) {
    }
}
