package dev.game4x.core.util;

import java.util.random.RandomGenerator;

/**
 * Генератор партии: тот же SplitMix64, что у {@code new SplittableRandom(seed)}, и выдаёт ту же
 * последовательность, но его состояние — одно число ({@link #state()}), и с него генератор можно продолжить
 * ({@code new SeededRandom(state)}). Так сохранённая партия бросает кубики дальше так же, как непрерванная.
 *
 * <p>Методы, кроме {@link #nextLong()} и {@link #nextInt()}, — умолчания {@link RandomGenerator}, как и у
 * {@code SplittableRandom}; совпадение проверяет тест.
 */
public final class SeededRandom implements RandomGenerator {

    private static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;

    private long seed;

    /** @param state seed партии или {@link #state()} генератора, который продолжается */
    public SeededRandom(long state) {
        this.seed = state;
    }

    /** Состояние генератора: с него {@code new SeededRandom(state)} продолжит ту же последовательность. */
    public long state() {
        return seed;
    }

    @Override
    public long nextLong() {
        long z = seed += GOLDEN_GAMMA;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    @Override
    public int nextInt() {
        long z = seed += GOLDEN_GAMMA;
        z = (z ^ (z >>> 33)) * 0x62a9d9ed799705f5L;
        return (int) (((z ^ (z >>> 28)) * 0xcb24d0a5c88c35b3L) >>> 32);
    }
}
