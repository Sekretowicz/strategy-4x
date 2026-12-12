package dev.game4x.civ3;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.mechanics.WorkRules;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Вырубка леса и расчистка джунглей и болот из стандартных правил ({@code biq/conquests.biq} лежит в репозитории). */
class ClearingImportTest {

    private static final BiqFile RULES = BiqFile.read(Path.of("../biq/conquests.biq"));

    @Test
    void clearingJobsComeFromTfrmAndForestShieldsFromRule() {
        GameRules rules = Civ3Scenario.gameRules(RULES);

        assertThat(rules.job(Job.CLEAR_FOREST).turns()).isEqualTo(4);
        assertThat(rules.job(Job.CLEAR_FOREST).shields()).isEqualTo(10);
        assertThat(rules.job(Job.CLEAR_WETLANDS).turns()).isEqualTo(16);
        assertThat(rules.job(Job.CLEAR_WETLANDS).shields()).isZero();
        assertThat(rules.job(Job.ROAD).shields()).isZero();
    }

    @Test
    void eachCoverKnowsWhichJobClearsIt() {
        List<TerrainDef> terrains = Civ3Scenario.terrainTypes(RULES);

        assertThat(clearedBy(terrains, "forest")).isEqualTo(Job.CLEAR_FOREST);
        assertThat(clearedBy(terrains, "jungle")).isEqualTo(Job.CLEAR_WETLANDS);
        assertThat(clearedBy(terrains, "marsh")).isEqualTo(Job.CLEAR_WETLANDS);
        // У лугов своя работа — посадка леса; её у нас нет, и грунт не снимается.
        assertThat(clearedBy(terrains, "grassland")).isNull();
        assertThat(clearedBy(terrains, "hills")).isNull();
    }

    @Test
    void workersCanClear() {
        UnitDef worker = Civ3Scenario.unitTypes(RULES).stream().filter(type -> type.id().equals("worker"))
                .findFirst().orElseThrow();

        assertThat(worker.tags()).contains(WorkRules.TAG_CLEAR_FOREST, WorkRules.TAG_CLEAR_WETLANDS);
    }

    private static Job clearedBy(List<TerrainDef> terrains, String id) {
        return terrains.stream().filter(terrain -> terrain.id().equals(id)).findFirst().orElseThrow().clearedBy();
    }
}
