package dev.game4x.core.data;

/** Работа, которую рабочий делает на клетке, и улучшение, которое после неё остаётся. */
public enum Job {
    ROAD,
    MINE,
    IRRIGATION;

    /** Бит улучшения в маске улучшений клетки. */
    public int bit() {
        return 1 << ordinal();
    }
}
