package dev.game4x.core.data;

import dev.game4x.core.effect.Stat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataRegistryTest {

    @Test
    void loadsBundledData() {
        // Тесты запускаются из каталога core/, данные лежат в корне репозитория
        var registry = DataRegistry.load(List.of(Path.of("../data")));
        var spearman = registry.unit("spearman").orElseThrow();
        assertThat(spearman.defense()).isEqualTo(2);
        assertThat(spearman.modifiers()).anyMatch(m -> m.stat() == Stat.DEFENSE && m.percent() == 100);
    }

    @Test
    void modOverridesBaseDefinition(@TempDir Path tmp) throws IOException {
        Path base = tmp.resolve("base/units");
        Path mod = tmp.resolve("mod/units");
        Files.createDirectories(base);
        Files.createDirectories(mod);
        Files.writeString(base.resolve("warrior.json"), "{\"id\":\"warrior\",\"cost\":10,\"attack\":1,\"defense\":1}");
        Files.writeString(mod.resolve("warrior.json"), "{\"id\":\"warrior\",\"cost\":10,\"attack\":2,\"defense\":1}");

        var registry = DataRegistry.load(List.of(tmp.resolve("base"), tmp.resolve("mod")));
        assertThat(registry.unit("warrior").orElseThrow().attack()).isEqualTo(2);
    }

    @Test
    void rejectsUnknownUpgradeTarget(@TempDir Path tmp) throws IOException {
        Path units = tmp.resolve("units");
        Files.createDirectories(units);
        Files.writeString(units.resolve("warrior.json"),
                "{\"id\":\"warrior\",\"cost\":10,\"attack\":1,\"defense\":1,\"upgradesTo\":[\"nope\"]}");

        assertThatThrownBy(() -> DataRegistry.load(List.of(tmp)))
                .isInstanceOf(DataRegistry.DataLoadException.class)
                .hasMessageContaining("nope");
    }

    @Test
    void rejectsTypoInFieldName(@TempDir Path tmp) throws IOException {
        Path units = tmp.resolve("units");
        Files.createDirectories(units);
        Files.writeString(units.resolve("warrior.json"), "{\"id\":\"warrior\",\"atack\":1}");

        assertThatThrownBy(() -> DataRegistry.load(List.of(tmp)))
                .isInstanceOf(DataRegistry.DataLoadException.class);
    }
}
