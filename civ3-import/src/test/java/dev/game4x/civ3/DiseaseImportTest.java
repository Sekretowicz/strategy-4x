package dev.game4x.civ3;

import dev.game4x.core.data.DiseaseParams;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Болезни из стандартных правил ({@code biq/conquests.biq} лежит в репозитории): флаги TERR и TECH. */
class DiseaseImportTest {

    private static final BiqFile RULES = BiqFile.read(Path.of("../biq/conquests.biq"));

    @Test
    void jungleMarshAndFloodPlainCarryDiseaseAndOnlyFloodPlainIsCurable() {
        List<TerrainDef> terrains = Civ3Scenario.terrainTypes(RULES);

        for (String id : List.of("jungle", "marsh", "flood_plain")) {
            assertThat(terrain(terrains, id).diseasePercent()).as(id).isEqualTo(50);
        }
        // Сила 50 записана у всех типов, но без флага болезни не действует.
        for (String id : List.of("grassland", "forest", "hills", "desert", "coast", "ocean")) {
            assertThat(terrain(terrains, id).diseasePercent()).as(id).isZero();
        }
        assertThat(terrain(terrains, "flood_plain").tags()).contains(TerrainDef.TAG_CURABLE_DISEASE);
        assertThat(terrain(terrains, "jungle").tags()).doesNotContain(TerrainDef.TAG_CURABLE_DISEASE);
        assertThat(terrain(terrains, "marsh").tags()).doesNotContain(TerrainDef.TAG_CURABLE_DISEASE);
    }

    @Test
    void sanitationCuresAndScenarioRulesHaveDisease() {
        List<String> curing = Civ3Scenario.techs(RULES).stream()
                .filter(tech -> tech.tags().contains(TechDef.TAG_CURES_DISEASE)).map(TechDef::id).toList();

        assertThat(curing).containsExactly("sanitation");
        assertThat(Civ3Scenario.gameRules(RULES).disease()).isEqualTo(DiseaseParams.standard());
        assertThat(Civ3Scenario.techTags(1 << 3)).containsExactly(TechDef.TAG_CURES_DISEASE);
    }

    private static TerrainDef terrain(List<TerrainDef> terrains, String id) {
        return terrains.stream().filter(terrain -> terrain.id().equals(id)).findFirst().orElseThrow();
    }
}
