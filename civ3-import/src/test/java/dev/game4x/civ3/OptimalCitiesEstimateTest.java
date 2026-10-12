package dev.game4x.civ3;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OptimalCitiesEstimateTest {

    /** Оценка обязана совпадать с числами стандартных правил на всех пяти размерах мира. */
    @Test
    void matchesStandardWorldSizes() {
        assertThat(Civ3Scenario.estimateOptimalCities(60, 60)).isEqualTo(14);
        assertThat(Civ3Scenario.estimateOptimalCities(80, 80)).isEqualTo(17);
        assertThat(Civ3Scenario.estimateOptimalCities(100, 100)).isEqualTo(20);
        assertThat(Civ3Scenario.estimateOptimalCities(130, 130)).isEqualTo(28);
        assertThat(Civ3Scenario.estimateOptimalCities(160, 160)).isEqualTo(36);
    }

    @Test
    void growsWithAreaBetweenAndBeyondStandardSizes() {
        assertThat(Civ3Scenario.estimateOptimalCities(40, 40)).isEqualTo(12);
        assertThat(Civ3Scenario.estimateOptimalCities(100, 160)).isEqualTo(27);
        assertThat(Civ3Scenario.estimateOptimalCities(200, 200)).isEqualTo(51);
    }
}
