package dev.game4x.civ3;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.BarbarianScale;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Ступень активности варваров из WCHR: проверка без файлов игры. */
class BarbarianLevelTest {

    @Test
    void activityBecomesAggression() {
        assertThat(Civ3Rules.barbarianAggression(-1)).isEqualTo(BarbarianScale.NONE);
        assertThat(Civ3Rules.barbarianAggression(0)).isEqualTo(BarbarianScale.SEDENTARY);
        assertThat(Civ3Rules.barbarianAggression(1)).isEqualTo(BarbarianScale.ROAMING);
        assertThat(Civ3Rules.barbarianAggression(2)).isEqualTo(BarbarianScale.RESTLESS);
        assertThat(Civ3Rules.barbarianAggression(3)).isEqualTo(BarbarianScale.RAGING);
        assertThat(Civ3Rules.barbarianAggression(9)).isEqualTo(BarbarianScale.RAGING);
    }

    @Test
    @SuppressWarnings("deprecation")
    void roamingKeepsThePreviousImporterConstants() {
        BarbarianParams roaming = BarbarianScale.standard().params(
                Civ3Rules.barbarianAggression(1), "warrior", "horseman", "curragh");
        assertThat(roaming).isEqualTo(new BarbarianParams("warrior", "horseman", Civ3Rules.CAMPS_PERCENT,
                Civ3Rules.CAMP_GOLD, Civ3Rules.CAMP_SPACING, Civ3Rules.FIRST_CAMP_TURN,
                Civ3Rules.CAMP_TURNS, Civ3Rules.CAMP_UNIT_TURNS, Civ3Rules.RAID_SIZE, Civ3Rules.RAID_RANGE,
                Civ3Rules.ADVANCED_PERCENT, Civ3Rules.UPRISING_PERCENT, Civ3Rules.UPRISING_SIZE,
                Civ3Rules.UPRISING_DELAY, Civ3Rules.SACK_GOLD_PERCENT, "curragh", Civ3Rules.SHIP_TURNS,
                Civ3Rules.SHIPS_PERCENT, Civ3Rules.UNITS_PER_PLAYER, Civ3Rules.LAND_TILES_PER_UNIT));
    }
}
