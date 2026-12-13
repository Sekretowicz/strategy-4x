package dev.game4x.civ3;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Ключи цивилопедии цивилизаций из стандартных правил Conquests (файл лежит в репозитории). */
class CivPediaKeysTest {

    @Test
    void everyCivHasItsRaceKey() {
        BiqFile rules = BiqFile.read(Path.of("../biq/conquests.biq"));

        Map<String, String> keys = Civ3Meta.civPediaKeys(rules);

        assertThat(keys).hasSameSizeAs(Civ3Rules.civs(rules));
        assertThat(keys.get("rome")).isEqualToIgnoringCase("RACE_Romans");
        assertThat(keys.get("america")).isEqualToIgnoringCase("RACE_American");
        assertThat(keys.values()).allMatch(key -> key.toUpperCase().startsWith("RACE_"));
        // Номера записей RACE: нулевая — варвары, Рим — первая.
        assertThat(Civ3Meta.civNumbers(rules).get("rome")).isEqualTo(1);
    }
}
