package dev.game4x.core.view;

/**
 * События мира наружу: то, что клиент показывает сценой, не сравнивая снимки. Слушатель один
 * ({@code World.setEvents}; двоих складывает {@link #both}), на правила не влияет и мир менять не должен: его зовут посреди правила.
 * Все методы по умолчанию ничего не делают.
 */
public interface WorldEvents {

    /** Никто не слушает. */
    WorldEvents NONE = new WorldEvents() {
    };

    /**
     * Слушатель, который пересказывает всё двум по порядку: сначала первому, потом второму. Так клиент с
     * анимацией и запись партии слушают один мир.
     */
    static WorldEvents both(WorldEvents first, WorldEvents second) {
        return new WorldEvents() {
            @Override
            public void unitMoved(int unit, int from, int to) {
                first.unitMoved(unit, from, to);
                second.unitMoved(unit, from, to);
            }

            @Override
            public void unitAdded(int unit) {
                first.unitAdded(unit);
                second.unitAdded(unit);
            }

            @Override
            public void unitRemoved(int unit) {
                first.unitRemoved(unit);
                second.unitRemoved(unit);
            }

            @Override
            public void unitOwnerChanged(int unit, int from, int to) {
                first.unitOwnerChanged(unit, from, to);
                second.unitOwnerChanged(unit, from, to);
            }

            @Override
            public void coverCleared(int tile, int player, int city, int shields) {
                first.coverCleared(tile, player, city, shields);
                second.coverCleared(tile, player, city, shields);
            }

            @Override
            public void diseaseStruck(int city) {
                first.diseaseStruck(city);
                second.diseaseStruck(city);
            }

            @Override
            public void unitDiseased(int unit) {
                first.unitDiseased(unit);
                second.unitDiseased(unit);
            }

            @Override
            public void dealSigned(int firstPlayer, int secondPlayer, long[] items) {
                first.dealSigned(firstPlayer, secondPlayer, items);
                second.dealSigned(firstPlayer, secondPlayer, items);
            }

            @Override
            public void dealEnded(int firstPlayer, int secondPlayer, int by, boolean broken) {
                first.dealEnded(firstPlayer, secondPlayer, by, broken);
                second.dealEnded(firstPlayer, secondPlayer, by, broken);
            }

            @Override
            public void celebrationStarted(int city) {
                first.celebrationStarted(city);
                second.celebrationStarted(city);
            }

            @Override
            public void celebrationEnded(int city) {
                first.celebrationEnded(city);
                second.celebrationEnded(city);
            }
        };
    }

    /**
     * Юнит переставлен с клетки на клетку: шаг, вход победителя на клетку побеждённого, отступление,
     * перелёт на базу, груз вместе с кораблём (у груза в этот момент {@code World.unitCarrier} — его корабль).
     * Клетки не обязательно соседние.
     */
    default void unitMoved(int unit, int from, int to) {
    }

    /**
     * Действующая сделка кончилась ({@code DealRules}): отменена, порвана войной, оборвалась без платы, пути или
     * источника либо отслужила срок. Зовётся до того, как сделка убрана из мира.
     *
     * @param by     кто её кончил ({@code World.NONE} — никто: оборвалась или вышел срок)
     * @param broken кончил раньше срока — это срыв ({@code World.brokeDeal})
     */
    default void dealEnded(int firstPlayer, int secondPlayer, int by, boolean broken) {
    }

    /** Юнит заведён в мире (построен, появился у варваров, расставлен до партии); его уже можно читать. */
    default void unitAdded(int unit) {
    }

    /**
     * Юнит сейчас пропадёт (погиб, основал город, влился в него, ушёл в колонию или аэродром, распущен);
     * его ещё можно читать. Груз корабля, пропадающий вместе с ним, сообщается следом.
     */
    default void unitRemoved(int unit) {
    }

    /** Юнит сейчас сменит владельца (взят в плен); в мире владелец ещё прежний. */
    default void unitOwnerChanged(int unit, int from, int to) {
    }

    /**
     * Рабочие игрока {@code player} сняли покров клетки (вырубили лес, расчистили джунгли или болото); уже снят.
     * Город {@code city} получил за это {@code shields} щитов; {@code city} — {@code World.NONE}, если щитов не было
     * или отдать их некому.
     */
    default void coverCleared(int tile, int player, int city, int shields) {
    }

    /** Город начал праздновать («We Love the King Day»): с этого хода действуют эффекты праздника. */
    default void celebrationStarted(int city) {
    }

    /** Город перестал праздновать. */
    default void celebrationEnded(int city) {
    }

    /** От болезни в округе умер житель города {@code city}; размер уже меньше. */
    default void diseaseStruck(int city) {
    }

    /** Юнит сейчас умрёт от болезни на своей клетке (следом придёт {@link #unitRemoved}); его ещё можно читать. */
    default void unitDiseased(int unit) {
    }

    /**
     * Игроки {@code first} и {@code second} подписали сделку; разовые пункты уже исполнены. Пункты — как в
     * {@code DealRules} (вид, кто даёт, аргумент, количество в одном {@code long}); массив — копия.
     */
    default void dealSigned(int first, int second, long[] items) {
    }
}
