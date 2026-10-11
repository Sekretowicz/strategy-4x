package dev.game4x.civ3;

import dev.game4x.core.data.TechDef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Метки технологии из флагов TECH: проверка без файлов игры. */
class TechFlagsTest {

    @Test
    void diplomacyBitsBecomeTags() {
        assertThat(Civ3Scenario.techTags(1)).containsExactly(TechDef.TAG_EMBASSY);
        assertThat(Civ3Scenario.techTags(1 << 8 | 1 << 11))
                .containsExactlyInAnyOrder(TechDef.TAG_PROTECTION, TechDef.TAG_EMBARGO);
        assertThat(Civ3Scenario.techTags(1 << 9)).containsExactly(TechDef.TAG_PASSAGE);
        assertThat(Civ3Scenario.techTags(1 << 10)).containsExactly(TechDef.TAG_ALLIANCE);
        assertThat(Civ3Scenario.techTags(1 << 15)).containsExactly(TechDef.TAG_MAP_TRADE);
        assertThat(Civ3Scenario.techTags(1 << 16)).containsExactly(TechDef.TAG_CONTACT_TRADE);
        assertThat(Civ3Scenario.techTags(1 << 13 | 1 << 14))
                .containsExactlyInAnyOrder(TechDef.TAG_SEA_TRADE, TechDef.TAG_OCEAN_TRADE);
        // Прочие биты (например, 1 — «не даёт бонус первому») меток не дают.
        assertThat(Civ3Scenario.techTags(1 << 1 | 1 << 2 | 1 << 12)).isEmpty();
    }
}
