package dev.game4x.civ3;

import dev.game4x.core.data.BarbarianParams;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Варвары из настоящих файлов игры. Без local.properties пропускается. */
class LocalBarbariansTest {

    @Test
    void picksTheStartingTypesOfTheThreeLines() {
        Path root = LocalCiv3.root().orElse(null);
        assumeTrue(root != null, "Civ3 is not installed locally");
        BiqFile rules = BiqFile.read(root.resolve("Conquests").resolve("conquests.biq"));

        BarbarianParams barbarians = Civ3Scenario.gameRules(rules).barbarians();

        assertThat(barbarians.basicUnit()).isEqualTo("warrior");
        assertThat(barbarians.advancedUnit()).isEqualTo("horseman");
        // Бит «доступен варварам» в стандартных правилах стоит только у сухопутных: берётся самый дешёвый корабль.
        assertThat(barbarians.navalUnit()).isEqualTo("curragh");
        assertThat(barbarians.shipTurns()).isPositive();
    }
}
