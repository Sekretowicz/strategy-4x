package dev.game4x.core.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.ToIntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BarbarianScaleTest {

    private static final BarbarianScale SCALE = BarbarianScale.standard();

    @Test
    void standardScaleIsTheBundledFile() {
        assertThat(SCALE).isEqualTo(BarbarianScale.load(Path.of("../data/rules/barbarians.json")));
        assertThat(DataRegistry.load(List.of(Path.of("../data"))).barbarianScale()).contains(SCALE);
    }

    @Test
    void roamingGivesThePreviousImporterNumbers() {
        // Числа, которые импортёр отдавал до шкалы, и прежние константы BarbarianAi.
        assertThat(SCALE.params(BarbarianScale.ROAMING, "warrior", "horseman", "galley")).isEqualTo(
                new BarbarianParams("warrior", "horseman", 150, 25, 6, 10, 8, 5, 3, 12, 35, 35, 6, 8, 10, "galley",
                        12, 100, 6, 50, 40, 50));
    }

    @Test
    void zeroAndBelowMeanNoBarbarians() {
        assertThat(SCALE.params(BarbarianScale.NONE, "warrior", null, null)).isSameAs(BarbarianParams.NONE);
        assertThat(SCALE.params(-5, "warrior", null, null).active()).isFalse();
        // Сколь угодно малая агрессивность — уже варвары, но почти без лагерей: перехода скачком нет.
        BarbarianParams faint = SCALE.params(1, "warrior", null, null);
        assertThat(faint.active()).isTrue();
        assertThat(faint.campsPercent()).isLessThanOrEqualTo(2);
        assertThat(faint.campTurns()).isGreaterThan(100 * SCALE.params(BarbarianScale.ROAMING, "warrior", null,
                null).campTurns() / 2);
    }

    @Test
    void stockLevelsAreEvenlySpacedPointsOfTheScale() {
        int[] levels = {BarbarianScale.SEDENTARY, BarbarianScale.ROAMING, BarbarianScale.RESTLESS,
                BarbarianScale.RAGING};
        assertThat(BarbarianScale.NONE).isZero();
        for (int i = 0; i < levels.length; i++) {
            assertThat(levels[i]).isEqualTo((i + 1) * BarbarianScale.SEDENTARY);
        }
    }

    @Test
    void everyNumberFollowsAggressionMonotonically() {
        List<ToIntFunction<BarbarianParams>> fields = List.of(BarbarianParams::campsPercent,
                BarbarianParams::campGold, BarbarianParams::campSpacing, BarbarianParams::firstCampTurn,
                BarbarianParams::campTurns, BarbarianParams::unitTurns, BarbarianParams::raidSize,
                BarbarianParams::raidRange, BarbarianParams::advancedPercent, BarbarianParams::uprisingPercent,
                BarbarianParams::uprisingSize, BarbarianParams::uprisingDelay, BarbarianParams::sackGoldPercent,
                BarbarianParams::shipTurns, BarbarianParams::shipsPercent, BarbarianParams::unitsPerPlayer,
                BarbarianParams::landTilesPerUnit, BarbarianParams::attackPercent, BarbarianParams::targetJitter);
        List<BarbarianScale.Curve> curves = SCALE.curves();
        assertThat(fields).hasSameSizeAs(curves);
        for (int f = 0; f < fields.size(); f++) {
            int sign = (int) Math.signum(curves.get(f).exponent());
            int previous = fields.get(f).applyAsInt(SCALE.params(1, "warrior", null, null));
            for (int a = 2; a <= 1000; a++) {
                int value = fields.get(f).applyAsInt(SCALE.params(a, "warrior", null, null));
                // Растущее не убывает, убывающее не растёт, постоянное не меняется.
                if (sign == 0) {
                    assertThat(value).as("field %d at %d", f, a).isEqualTo(previous);
                } else {
                    assertThat(Integer.signum(value - previous) * sign).as("field %d at %d", f, a)
                            .isGreaterThanOrEqualTo(0);
                }
                previous = value;
            }
        }
    }

    @Test
    void ragingIsFiercerThanSedentary() {
        BarbarianParams calm = SCALE.params(BarbarianScale.SEDENTARY, "warrior", "horseman", "galley");
        BarbarianParams wild = SCALE.params(BarbarianScale.RAGING, "warrior", "horseman", "galley");
        assertThat(wild.campsPercent()).isGreaterThan(calm.campsPercent());
        assertThat(wild.campTurns()).isLessThan(calm.campTurns());
        assertThat(wild.unitTurns()).isLessThan(calm.unitTurns());
        assertThat(wild.raidSize()).isGreaterThan(calm.raidSize());
        assertThat(wild.uprisingPercent()).isGreaterThan(calm.uprisingPercent());
        assertThat(wild.uprisingSize()).isGreaterThan(calm.uprisingSize());
        assertThat(wild.shipsPercent()).isGreaterThan(calm.shipsPercent());
        assertThat(wild.shipTurns()).isLessThan(calm.shipTurns());
        assertThat(wild.attackPercent()).isLessThan(calm.attackPercent());
        assertThat(wild.unitsPerPlayer()).isGreaterThan(calm.unitsPerPlayer());
        assertThat(wild.landTilesPerUnit()).isLessThan(calm.landTilesPerUnit());
        // Постоянные числа: награда за лагерь от агрессивности не зависит.
        assertThat(wild.campGold()).isEqualTo(calm.campGold());
    }

    @Test
    void extremeAggressionStaysWithinBounds() {
        BarbarianParams hell = SCALE.params(100_000, "warrior", null, null);
        assertThat(hell.campTurns()).isEqualTo(1);
        assertThat(hell.unitTurns()).isEqualTo(1);
        assertThat(hell.shipTurns()).isEqualTo(1);
        assertThat(hell.advancedPercent()).isEqualTo(100);
        assertThat(hell.uprisingPercent()).isEqualTo(100);
        assertThat(hell.attackPercent()).isPositive();
        // Ноль значил бы «суша не в счёт»: предел бы упал, а не вырос.
        assertThat(hell.landTilesPerUnit()).isEqualTo(1);
    }

    @Test
    void modOverridesTheScale(@TempDir Path tmp) throws IOException {
        Files.createDirectories(tmp.resolve("mod/rules"));
        String bundled = Files.readString(Path.of("../data/rules/barbarians.json"));
        Files.writeString(tmp.resolve("mod/rules/barbarians.json"),
                bundled.replace("\"campGold\":        { \"base\": 25", "\"campGold\":        { \"base\": 40"));

        BarbarianScale scale = DataRegistry.load(List.of(Path.of("../data"), tmp.resolve("mod")))
                .barbarianScale().orElseThrow();
        assertThat(scale.params(BarbarianScale.RAGING, "warrior", null, null).campGold()).isEqualTo(40);
    }

    @Test
    void rejectsMissingOrMisspelledCurves(@TempDir Path tmp) throws IOException {
        Path file = tmp.resolve("barbarians.json");
        Files.writeString(file, "{\"campsPercent\": {\"base\": 150, \"exponent\": 1}}");
        assertThatThrownBy(() -> BarbarianScale.load(file)).isInstanceOf(DataRegistry.DataLoadException.class);
        Files.writeString(file, Files.readString(Path.of("../data/rules/barbarians.json"))
                .replace("\"exponent\": 1.0 }", "\"exponant\": 1.0 }"));
        assertThatThrownBy(() -> BarbarianScale.load(file)).isInstanceOf(DataRegistry.DataLoadException.class);
    }
}
