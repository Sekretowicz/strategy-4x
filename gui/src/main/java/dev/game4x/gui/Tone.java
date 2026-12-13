package dev.game4x.gui;

/** Чернила строки на экране советника (цвета Civ3 снимает рендер). */
public enum Tone {
    NORMAL, BLACK, GOOD, BAD, FAINT, LINK, PURPLE, GOLD, ALERT, TECH, QUEUE, ORANGE,
    /** Цвета линий соглашений внешнего советника. */
    RED, BLUE, TEAL, GREEN, GREY, YELLOW,
    /** Цвет державы {@link Label#player()}, приглушённый; у подсвеченной подписи — яркий. */
    PLAYER
}
