package dev.game4x.playtest;

import dev.game4x.playtest.LauncherGraphics.Choice;
import dev.game4x.playtest.LauncherGraphics.Mode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Выбор графики в окне запуска: проверка каталога Civ3, память выбора, переменные окружения для игры. */
class LauncherGraphicsTest {

    @TempDir
    Path dir;

    private Path install(String expansion) throws IOException {
        Path root = Files.createDirectories(dir.resolve("civ3-" + expansion.length()));
        Files.createDirectories(expansion.isEmpty() ? root.resolve("Art") : root.resolve(expansion).resolve("Art"));
        return root;
    }

    @Test
    void folderIsAcceptedOnlyWhenItLooksLikeAnInstall() throws IOException {
        assertThat(LauncherGraphics.problem("")).contains("Choose");
        assertThat(LauncherGraphics.problem(null)).contains("Choose");
        assertThat(LauncherGraphics.problem(dir.resolve("nowhere").toString())).contains("does not exist");
        assertThat(LauncherGraphics.problem(dir.toString())).contains("No Art folder");
        assertThat(LauncherGraphics.problem(install("Conquests").toString())).isNull();
        assertThat(LauncherGraphics.problem(install("").toString())).isNull();
    }

    @Test
    void withoutAnyFileTheGameDrawsItselfAndRemembersTheLocalPropertiesPath() throws IOException {
        assertThat(LauncherGraphics.load(dir.resolve("config.properties"), dir.resolve("local.properties")))
                .isEqualTo(new Choice(Mode.BUILT_IN, ""));
        Path local = dir.resolve("local.properties");
        Files.writeString(local, "civ3.path=" + install("Conquests").toString().replace("\\", "\\\\") + "\n");
        Choice fromLocal = LauncherGraphics.load(dir.resolve("config.properties"), local);
        assertThat(fromLocal.mode()).isEqualTo(Mode.CIV3);
        assertThat(LauncherGraphics.problem(fromLocal.civ3Path())).isNull();
        Files.writeString(local, "civ3.path=" + dir.resolve("gone").toString().replace("\\", "\\\\") + "\n");
        assertThat(LauncherGraphics.load(dir.resolve("config.properties"), local).mode()).isEqualTo(Mode.BUILT_IN);
    }

    @Test
    void savedChoiceBeatsLocalPropertiesAndKeepsThePathEvenForBuiltIn() throws IOException {
        Path config = dir.resolve("config").resolve("local.launcher.properties");
        Path local = dir.resolve("local.properties");
        Files.writeString(local, "civ3.path=" + install("Conquests").toString().replace("\\", "\\\\") + "\n");
        String path = "C:\\Games\\Civilization III Complete";
        LauncherGraphics.save(config, new Choice(Mode.BUILT_IN, path));
        assertThat(LauncherGraphics.load(config, local)).isEqualTo(new Choice(Mode.BUILT_IN, path));
        LauncherGraphics.save(config, new Choice(Mode.CIV3, path));
        assertThat(LauncherGraphics.load(config, local)).isEqualTo(new Choice(Mode.CIV3, path));
    }

    @Test
    void gameGetsExactlyOneOfTheTwoVariables() {
        Map<String, String> builtIn = LauncherGraphics.environment(new Choice(Mode.BUILT_IN, "C:/civ3"));
        assertThat(builtIn).containsEntry("S4X_ART", "proc").containsEntry("S4X_CIV3", null);
        Map<String, String> civ3 = LauncherGraphics.environment(new Choice(Mode.CIV3, "C:/Games/Civ III"));
        assertThat(civ3).containsEntry("S4X_CIV3", "C:/Games/Civ III").containsEntry("S4X_ART", null);
    }
}
