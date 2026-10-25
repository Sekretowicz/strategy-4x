package dev.game4x.civ3;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Имена учёных эпох из стандартных правил Conquests (файл лежит в репозитории). */
class EraResearchersTest {

    @Test
    void everyEraNamesItsResearchers() {
        BiqFile rules = BiqFile.read(Path.of("../biq/conquests.biq"));

        List<List<String>> names = Civ3Scenario.eraResearchers(rules);

        assertThat(names).hasSize(Civ3Scenario.eraPediaKeys(rules).size());
        assertThat(names).allMatch(era -> !era.isEmpty());
        assertThat(names.get(0)).containsExactly("Mystics", "Sages", "Prophets");
    }
}
