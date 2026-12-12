package dev.game4x.core.ai;

/**
 * Кому военный ИИ рассказывает, что он делает: трасса решений ({@code AiTrace}) и тесты. На решения
 * не влияет. Все методы по умолчанию ничего не делают.
 */
public interface MilitaryTrace {

    /** Ничего не слушает. */
    MilitaryTrace NONE = new MilitaryTrace() {
    };

    /** Трасса, которая пересказывает всё двум слушателям по порядку: сначала первому, потом второму. */
    static MilitaryTrace both(MilitaryTrace first, MilitaryTrace second) {
        return new MilitaryTrace() {
            @Override
            public void planned(Campaign campaign) {
                first.planned(campaign);
                second.planned(campaign);
            }

            @Override
            public void launched(Campaign campaign, int units) {
                first.launched(campaign, units);
                second.launched(campaign, units);
            }

            @Override
            public void departed(Campaign campaign, int transports, int escorts, boolean selfEscorting) {
                first.departed(campaign, transports, escorts, selfEscorting);
                second.departed(campaign, transports, escorts, selfEscorting);
            }

            @Override
            public void sailed(Campaign campaign, int transport, int cargo, int escorts, boolean alone) {
                first.sailed(campaign, transport, cargo, escorts, alone);
                second.sailed(campaign, transport, cargo, escorts, alone);
            }

            @Override
            public void landed(Campaign campaign, int unit, int tile) {
                first.landed(campaign, unit, tile);
                second.landed(campaign, unit, tile);
            }

            @Override
            public void attacked(Campaign campaign, int unit, int tile, boolean fromShip, boolean won) {
                first.attacked(campaign, unit, tile, fromShip, won);
                second.attacked(campaign, unit, tile, fromShip, won);
            }

            @Override
            public void hunted(int player, int ship, int tile, boolean won) {
                first.hunted(player, ship, tile, won);
                second.hunted(player, ship, tile, won);
            }

            @Override
            public void bombarded(int player, int type, int tile, int hits, int kills) {
                first.bombarded(player, type, tile, hits, kills);
                second.bombarded(player, type, tile, hits, kills);
            }

            @Override
            public void bombed(int player, int type, int tile, int stopped, boolean shotDown,
                               boolean interceptorLost, int hits, int kills) {
                first.bombed(player, type, tile, stopped, shotDown, interceptorLost, hits, kills);
                second.bombed(player, type, tile, stopped, shotDown, interceptorLost, hits, kills);
            }

            @Override
            public void battle(int attacker, int attackerType, int attackerOwner, int from, int attackerHp,
                               int attackerFullHp, int defender, int defenderType, int defenderOwner, int tile,
                               int defenderHp, int defenderFullHp, dev.game4x.core.mechanics.CombatRules.Rounds rounds,
                               boolean won, boolean advanced) {
                first.battle(attacker, attackerType, attackerOwner, from, attackerHp, attackerFullHp, defender,
                        defenderType, defenderOwner, tile, defenderHp, defenderFullHp, rounds, won, advanced);
                second.battle(attacker, attackerType, attackerOwner, from, attackerHp, attackerFullHp, defender,
                        defenderType, defenderOwner, tile, defenderHp, defenderFullHp, rounds, won, advanced);
            }

            @Override
            public void sortie(int plane, int type, int owner, int base, int target, int fullHp,
                               dev.game4x.core.mechanics.AirRules.Sortie sortie, boolean returns, int fighterType,
                               int fighterOwner, int fighterFullHp) {
                first.sortie(plane, type, owner, base, target, fullHp, sortie, returns, fighterType, fighterOwner,
                        fighterFullHp);
                second.sortie(plane, type, owner, base, target, fullHp, sortie, returns, fighterType, fighterOwner,
                        fighterFullHp);
            }

            @Override
            public void volley(int unit, int type, int owner, int from, int tile, boolean survives) {
                first.volley(unit, type, owner, from, tile, survives);
                second.volley(unit, type, owner, from, tile, survives);
            }

            @Override
            public void huntPlanned(int player, int camp, int units) {
                first.huntPlanned(player, camp, units);
                second.huntPlanned(player, camp, units);
            }

            @Override
            public void huntEnded(int player, int camp, boolean cleared) {
                first.huntEnded(player, camp, cleared);
                second.huntEnded(player, camp, cleared);
            }

            @Override
            public void captured(Campaign campaign) {
                first.captured(campaign);
                second.captured(campaign);
            }

            @Override
            public void abandoned(Campaign campaign) {
                first.abandoned(campaign);
                second.abandoned(campaign);
            }

            @Override
            public void colonistsSailed(int player, int ship, int settlers, int site) {
                first.colonistsSailed(player, ship, settlers, site);
                second.colonistsSailed(player, ship, settlers, site);
            }

            @Override
            public void settlerJoined(int player, int city) {
                first.settlerJoined(player, city);
                second.settlerJoined(player, city);
            }
        };
    }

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
                        int defenderHp, int defenderFullHp, dev.game4x.core.mechanics.CombatRules.Rounds rounds,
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
                        dev.game4x.core.mechanics.AirRules.Sortie sortie, boolean returns, int fighterType,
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

    /**
     * Транспорт игрока взял поселенцев к месту под город за морем ({@link Colonists}).
     *
     * @param site клетка места
     */
    default void colonistsSailed(int player, int ship, int settlers, int site) {
    }

    /** Поселенцу некуда селиться ни на своём материке, ни за морем: он влился жителем в город ({@link Colonists}). */
    default void settlerJoined(int player, int city) {
    }
}
