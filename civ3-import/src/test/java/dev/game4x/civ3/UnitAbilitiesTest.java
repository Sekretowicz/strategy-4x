package dev.game4x.civ3;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BombardRules;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Метки типа юнита из битов умений PRTO и числа обзора: проверка без файлов игры. Бит радара на сценариях не
 * сверен — в облаке файлов нет.
 */
class UnitAbilitiesTest {

    @Test
    void radarBitBecomesTag() {
        assertThat(Civ3Scenario.abilityTags(1 << 5)).containsExactly(UnitDef.TAG_RADAR);
        assertThat(Civ3Scenario.abilityTags(1 << 5 | 1 << 21))
                .containsExactlyInAnyOrder(UnitDef.TAG_RADAR, AirRules.TAG_STEALTH);
        assertThat(Civ3Scenario.abilityTags(1 << 3)).containsExactly(BombardRules.TAG_ONE_SHOT);
        // Бит 4 — «все клетки как дорога», бит 6 — морская пехота (читается отдельно): меток здесь не дают.
        assertThat(Civ3Scenario.abilityTags(1 << 4 | 1 << 6)).isEmpty();
    }

    @Test
    void visionNumbersFollowCiv3() {
        assertThat(Civ3Scenario.VISION.fog()).isTrue();
        assertThat(Civ3Scenario.VISION.radius()).isEqualTo(1);
        assertThat(Civ3Scenario.VISION.radarRadius()).isEqualTo(2);
        assertThat(Civ3Scenario.VISION.heights()).containsEntry("hills", 1).containsEntry("mountains", 2);
    }
}
