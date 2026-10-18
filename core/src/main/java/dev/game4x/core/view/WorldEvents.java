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
        };
    }

    /**
     * Юнит переставлен с клетки на клетку: шаг, вход победителя на клетку побеждённого, отступление,
     * перелёт на базу, груз вместе с кораблём (у груза в этот момент {@code World.unitCarrier} — его корабль).
     * Клетки не обязательно соседние.
     */
    default void unitMoved(int unit, int from, int to) {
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
}
