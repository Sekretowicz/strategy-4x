package dev.game4x.core.util;

import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

class SeededRandomTest {

    /** Та же последовательность, что у {@code SplittableRandom}: партии с переходом на него не сдвинулись. */
    @Test
    void matchesSplittableRandom() {
        for (long seed : new long[] {0, 1, 31, -7, Long.MAX_VALUE}) {
            SplittableRandom stock = new SplittableRandom(seed);
            SeededRandom own = new SeededRandom(seed);
            for (int i = 0; i < 2000; i++) {
                switch (i % 7) {
                    case 0 -> assertThat(own.nextInt(100)).isEqualTo(stock.nextInt(100));
                    case 1 -> assertThat(own.nextInt(5, 17)).isEqualTo(stock.nextInt(5, 17));
                    case 2 -> assertThat(own.nextLong()).isEqualTo(stock.nextLong());
                    case 3 -> assertThat(own.nextDouble()).isEqualTo(stock.nextDouble());
                    case 4 -> assertThat(own.nextBoolean()).isEqualTo(stock.nextBoolean());
                    case 5 -> assertThat(own.nextInt()).isEqualTo(stock.nextInt());
                    default -> assertThat(own.nextLong(1000)).isEqualTo(stock.nextLong(1000));
                }
            }
        }
    }

    @Test
    void continuesFromState() {
        SeededRandom whole = new SeededRandom(42);
        SeededRandom first = new SeededRandom(42);
        for (int i = 0; i < 100; i++) {
            assertThat(first.nextInt(6)).isEqualTo(whole.nextInt(6));
        }
        SeededRandom resumed = new SeededRandom(first.state());
        for (int i = 0; i < 100; i++) {
            assertThat(resumed.nextInt(6)).isEqualTo(whole.nextInt(6));
        }
    }
}
