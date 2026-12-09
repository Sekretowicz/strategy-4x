package dev.game4x.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Границы модулей по исходникам (соседние модули читаются как текст, зависимости от них у {@code core} нет):
 * ядро ничего не знает о клиенте и графике; собственный рендер ({@code render-proc}, {@code assets.proc})
 * ничего не знает о Civ3 и о самом {@code desktop}; рендеры не читают {@code core.world} — только снимок.
 */
class ArchitectureTest {

    private static final Path CORE = Path.of("src/main/java");
    private static final Path RENDER_PROC = Path.of("../render-proc/src/main/java");
    private static final Path RENDER_CIV3 = Path.of("../render-civ3/src/main/java");
    private static final Path RENDER_COMMON = Path.of("../render-common/src/main/java");
    private static final Path ASSETS_PROC = Path.of("../assets/src/main/java/dev/game4x/assets/proc");

    @Test
    void coreKnowsNothingAboutClients() throws IOException {
        Pattern forbidden = Pattern.compile("import\\s+(dev\\.game4x\\.(desktop|assets|civ3import|renderproc|rendercommon|civ3render|playtest)|"
                + "com\\.badlogic|java\\.awt|javax\\.swing|javax\\.imageio)");
        assertThat(imports(CORE, forbidden)).as("core must not depend on clients or graphics").isEmpty();
    }

    @Test
    void ownRendererKnowsNothingAboutCiv3OrDesktop() throws IOException {
        Pattern forbidden = Pattern.compile("(dev\\.game4x\\.(desktop|civ3import|civ3render|playtest)|dev\\.game4x\\.assets\\.civ3|"
                + "Civ3[A-Z]\\w*)");
        assertThat(imports(RENDER_PROC, forbidden)).as("render-proc is independent of Civ3 and desktop").isEmpty();
        assertThat(imports(ASSETS_PROC, forbidden)).as("assets.proc is independent of Civ3").isEmpty();
    }

    @Test
    void civ3RendererKnowsNothingAboutOwnRendererOrDesktop() throws IOException {
        Pattern forbidden = Pattern.compile("dev\\.game4x\\.(desktop|renderproc|playtest|assets\\.proc)");
        assertThat(imports(RENDER_CIV3, forbidden)).as("render-civ3 is independent of render-proc and desktop").isEmpty();
    }

    @Test
    void commonRenderCodeKnowsNeitherRenderer() throws IOException {
        Pattern forbidden = Pattern.compile("dev\\.game4x\\.(desktop|renderproc|civ3render|civ3import|playtest|assets)|Civ3[A-Z]\\w*");
        assertThat(imports(RENDER_COMMON, forbidden)).as("render-common knows neither renderer").isEmpty();
    }

    @Test
    void ownRendererReadsOnlyTheSnapshot() throws IOException {
        // Снимок (MapSnapshot) и правила — можно; живой мир (World) — нет. Исключение — TileFeature (данные, не состояние).
        Pattern world = Pattern.compile("import\\s+dev\\.game4x\\.core\\.world\\.(?!TileFeature)");
        assertThat(imports(RENDER_PROC, world)).as("render-proc must not touch the live world").isEmpty();
    }

    private static List<String> imports(Path root, Pattern pattern) throws IOException {
        List<String> found = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return found;
        }
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int line = 0; line < lines.size(); line++) {
                    String text = lines.get(line).trim();
                    if (!text.startsWith("//") && !text.startsWith("*") && !text.startsWith("/*")
                            && pattern.matcher(text).find()) {
                        found.add(file + ":" + (line + 1) + " " + text);
                    }
                }
            }
        }
        return found;
    }
}
