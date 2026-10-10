package dev.game4x.core.data;

/**
 * Поручения наместнику города — что он делает за игрока. Биты одного числа, по числу на город
 * ({@code World.cityGovernor}).
 */
public final class CityGovernor {

    /** Следить за настроением: снимать жителей с клеток в развлекатели, пока в городе беспорядки, и возвращать, когда можно. */
    public static final int MOODS = 1;
    /** Расставляя жителей, налегать на еду; так же на щиты и на торговлю. */
    public static final int FOOD = 1 << 1;
    public static final int SHIELDS = 1 << 2;
    public static final int COMMERCE = 1 << 3;
    /** Самому выбирать, что городу строить. */
    public static final int PRODUCTION = 1 << 4;
    /** Выбирая производство, не браться за великие чудеса; так же за малые. */
    public static final int NO_WONDERS = 1 << 5;
    public static final int NO_SMALL_WONDERS = 1 << 6;

    /** С чем появляется город, пока игрок не решил иначе: наместник следит за настроением. */
    public static final int DEFAULT = MOODS;

    private CityGovernor() {
    }
}
