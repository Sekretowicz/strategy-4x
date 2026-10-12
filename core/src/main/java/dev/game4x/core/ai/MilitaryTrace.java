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

    /**
     * Стрелок игрока ({@link Barrage}) обстрелял клетку.
     *
     * @param type  тип стрелка: номер в {@code World.unitTypes()} (ракеты после обстрела уже нет)
     * @param hits  сколько очков здоровья снято с юнитов
     * @param kills сколько юнитов убито
     */
    default void bombarded(int player, int type, int tile, int hits, int kills) {
    }

    /**
     * Самолёт игрока ({@link Barrage}) летал бомбить клетку.
     *
     * @param type            тип самолёта: номер в {@code World.unitTypes()} (самолёта может уже не быть)
     * @param stopped         что сорвало вылет: константы {@code AirRules.Sortie}; ноль — долетел
     * @param shotDown        самолёт сбит
     * @param interceptorLost перехватчик погиб в бою с ним
     * @param hits            сколько очков здоровья снято с юнитов
     * @param kills           сколько юнитов убито
     */
    default void bombed(int player, int type, int tile, int stopped, boolean shotDown, boolean interceptorLost,
                        int hits, int kills) {
    }

    /**
     * Бой юнита ИИ состоялся — со всем, что нужно клиенту для сцены: проигравшего в мире уже нет. Типы — номера
     * в {@code World.unitTypes()}, здоровье — до боя.
     *
     * @param won      нападающий уцелел и не отступил
     * @param advanced победив, нападающий занял клетку защитника
     */
    default void battle(int attacker, int attackerType, int attackerOwner, int from, int attackerHp,
                        int attackerFullHp, int defender, int defenderType, int defenderOwner, int tile,
                        int defenderHp, int defenderFullHp, dev.game4x.core.rules.CombatRules.Rounds rounds,
                        boolean won, boolean advanced) {
    }

    /**
     * Вылет самолёта ИИ на бомбёжку — для сцены клиента.
     *
     * @param sortie      чем кончился вылет; объект общий, после возврата его перепишут
     * @param returns     самолёт уцелел и остался на базе
     * @param fighterType тип перехватчика (номер) или {@code World.NONE}, его владелец и полное здоровье
     */
    default void sortie(int plane, int type, int owner, int base, int target, int fullHp,
                        dev.game4x.core.rules.AirRules.Sortie sortie, boolean returns, int fighterType,
                        int fighterOwner, int fighterFullHp) {
    }

    /**
     * Залп стрелка ИИ — для сцены клиента; зовётся перед {@link #bombarded}.
     *
     * @param type     тип стрелка: номер в {@code World.unitTypes()}
     * @param from     клетка стрелка
     * @param survives стрелок остался в мире (ракета — нет)
     */
    default void volley(int unit, int type, int owner, int from, int tile, boolean survives) {
    }

    /** Город-цель взят. */
    /** Игрок задумал поход на лагерь варваров на клетке и набрал в него столько юнитов. */
    default void huntPlanned(int player, int camp, int units) {
    }

    /** Поход на лагерь окончен: лагерь разорён ({@code cleared}) или поход брошен. */
    default void huntEnded(int player, int camp, boolean cleared) {
    }

    default void captured(Campaign campaign) {
    }

    /** Замысел брошен: цель пропала или сил не осталось. */
    default void abandoned(Campaign campaign) {
    }
}
