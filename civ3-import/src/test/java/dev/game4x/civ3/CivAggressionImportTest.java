package dev.game4x.civ3;

import dev.game4x.core.data.CivDef;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Агрессивность цивилизаций из стандартных правил ({@code biq/conquests.biq}): поле RACE, от −2 до +2. */
class CivAggressionImportTest {

    @Test
    void aggressionComesFromTheRaceRecord() {
        List<CivDef> civs = Civ3Scenario.civs(BiqFile.read(Path.of("../biq/conquests.biq")));
        Map<String, Integer> byName = new TreeMap<>();
        for (CivDef civ : civs) {
            byName.put(civ.name(), civ.aggression());
        }

        assertThat(byName).containsEntry("Germany", 2).containsEntry("Zululand", 2).containsEntry("Mongols", 2)
                .containsEntry("Rome", 1).containsEntry("America", 0).containsEntry("China", -1)
                .containsEntry("France", -2).containsEntry("India", -2);
        assertThat(byName.values()).allMatch(level -> level >= CivDef.MIN_AGGRESSION && level <= CivDef.MAX_AGGRESSION);
    }
}
