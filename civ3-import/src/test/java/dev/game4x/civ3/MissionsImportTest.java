package dev.game4x.civ3;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.diplomacy.EspionageRules;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Миссии дипломатов и шпионов и разведуправление из стандартных правил ({@code biq/conquests.biq} в репозитории). */
class MissionsImportTest {

    private static final BiqFile RULES = BiqFile.read(Path.of("../biq/conquests.biq"));

    @Test
    void missionsComeFromEspnInOrder() {
        List<MissionDef> missions = Civ3Scenario.gameRules(RULES).diplomacy().missions();

        assertThat(missions).hasSize(9);
        MissionDef embassy = missions.get(0);
        assertThat(embassy.id()).isEqualTo(EspionageRules.MISSION_EMBASSY);
        assertThat(embassy.name()).isEqualTo("Build an Embassy");
        assertThat(embassy.diplomats()).isTrue();
        assertThat(embassy.spies()).isFalse();
        MissionDef steal = missions.get(2);
        assertThat(steal.id()).isEqualTo(EspionageRules.MISSION_STEAL_TECH);
        assertThat(steal.description()).isEqualTo("Steal a technology from this civilization");
        assertThat(steal.baseCost()).isEqualTo(10);
        assertThat(steal.diplomats()).isTrue();
        assertThat(steal.spies()).isTrue();
        MissionDef plant = missions.get(4);
        assertThat(plant.id()).isEqualTo(EspionageRules.MISSION_PLANT_SPY);
        assertThat(plant.baseCost()).isEqualTo(60);
        assertThat(plant.diplomats()).isFalse();
        assertThat(missions.get(8).id()).isEqualTo(EspionageRules.MISSION_EXPOSE_SPY);
    }

    @Test
    void intelligenceAgencyAllowsSpyMissions() {
        List<String> spyCenters = Civ3Buildings.defs(RULES).stream()
                .filter(building -> building.tags().contains(BuildingDef.TAG_SPY_MISSIONS))
                .map(BuildingDef::name).toList();

        assertThat(spyCenters).containsExactly("Intelligence Agency");
    }
}
