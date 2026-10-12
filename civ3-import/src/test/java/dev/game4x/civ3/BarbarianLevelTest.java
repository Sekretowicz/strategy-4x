package dev.game4x.civ3;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.BarbarianScale;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Ступень активности варваров из WCHR: проверка без файлов игры. */
class BarbarianLevelTest {

    @Test
    void activityBecomesAggression() {
        assertThat(Civ3Scenario.barbarianAggression(-1)).isEqualTo(BarbarianScale.NONE);
        assertThat(Civ3Scenario.barbarianAggression(0)).isEqualTo(BarbarianScale.SEDENTARY);
        assertThat(Civ3Scenario.barbarianAggression(1)).isEqualTo(BarbarianScale.ROAMING);
        assertThat(Civ3Scenario.barbarianAggression(2)).isEqualTo(BarbarianScale.RESTLESS);
        assertThat(Civ3Scenario.barbarianAggression(3)).isEqualTo(BarbarianScale.RAGING);
        assertThat(Civ3Scenario.barbarianAggression(9)).isEqualTo(BarbarianScale.RAGING);
    }

    @Test
    @SuppressWarnings("deprecation")
    void roamingKeepsThePreviousImporterConstants() {
        BarbarianParams roaming = BarbarianScale.standard().params(
                Civ3Scenario.barbarianAggression(1), "warrior", "horseman", "curragh");
        assertThat(roaming).isEqualTo(new BarbarianParams("warrior", "horseman", Civ3Scenario.CAMPS_PERCENT,
                Civ3Scenario.CAMP_GOLD, Civ3Scenario.CAMP_SPACING, Civ3Scenario.FIRST_CAMP_TURN,
                Civ3Scenario.CAMP_TURNS, Civ3Scenario.CAMP_UNIT_TURNS, Civ3Scenario.RAID_SIZE, Civ3Scenario.RAID_RANGE,
                Civ3Scenario.ADVANCED_PERCENT, Civ3Scenario.UPRISING_PERCENT, Civ3Scenario.UPRISING_SIZE,
                Civ3Scenario.UPRISING_DELAY, Civ3Scenario.SACK_GOLD_PERCENT, "curragh", Civ3Scenario.SHIP_TURNS,
                Civ3Scenario.SHIPS_PERCENT, Civ3Scenario.UNITS_PER_PLAYER, Civ3Scenario.LAND_TILES_PER_UNIT));
    }
}
