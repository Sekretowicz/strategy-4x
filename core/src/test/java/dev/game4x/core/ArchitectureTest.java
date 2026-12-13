package dev.game4x.core;


import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Границы модулей по исходникам (соседние модули читаются как текст, зависимости от них у {@code core} нет):
 * ядро ничего не знает о клиенте и графике; общий слой GUI ({@code gui}) — чистая Java без LibGDX и рендеров; собственный рендер ({@code render-proc}, {@code assets.proc})
 * ничего не знает о Civ3 и о самом {@code desktop}; рендеры не читают {@code core.world} — только снимок.
 */
class ArchitectureTest {

    private static final Path CORE = Path.of("src/main/java");
    private static final Path RENDER_PROC = Path.of("../render-proc/src/main/java");
    private static final Path RENDER_CIV3 = Path.of("../render-civ3/src/main/java");
    private static final Path RENDER_COMMON = Path.of("../render-common/src/main/java");
    private static final Path GUI = Path.of("../gui/src/main/java");
    private static final Path DESKTOP = Path.of("../desktop/src/main/java");
    private static final Path PLAYTEST = Path.of("../playtest/src/main/java");
    private static final Path PLAYTEST_CORE = Path.of("..", "playtest-core", "src", "main", "java");
    private static final Path CIV3_IMPORT = Path.of("../civ3-import/src/main/java");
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

    // ---- Храповик: известные нарушения перечислены, новые запрещены, исправленные надо убрать из списка.
    // Списки по плану docs/PLAN_MODULARITY.md; цель каждого — пустое множество.

    /** Файлы {@code render-civ3}, которые ещё читают живой мир; уйдут с переходом на общий слой GUI (Фаза 2). */
    private static final Set<String> CIV3_RENDER_TOUCHING_WORLD = Set.of();

    /** Файлы клиентов, которые читают формат Civ3 мимо импортёра ({@code dev.game4x.civ3.*}); Фаза 3. */
    private static final Set<String> DESKTOP_USING_BIQ = Set.of("GeneratedMap.java", "PrototypeGame.java", "ScenarioTrace.java");
    private static final Set<String> PLAYTEST_USING_BIQ = Set.of("Launcher.java", "GameLauncher.java");

    /** Пары пакетов {@code core}, зависящие друг от друга в обе стороны; цель — пустое множество. */
    private static final Set<String> PACKAGE_CYCLES = Set.of("diplomacy<->mechanics");

    /**
     * Вызовов изменяющих методов {@code world.set..., add..., remove..., learn...} вне {@code core.mechanics}, {@code core.diplomacy} и {@code core.world}:
     * мир должны менять правила (жёсткое правило 7). Потолок только падает; грубый подсчёт по имени переменной
     * {@code world}.
     */
    private static final Map<String, Integer> WORLD_MUTATIONS_CEILING = Map.of(
            "core/ai", 16, "core/headless", 1, "desktop", 25, "playtest", 6, "playtest-core", 3, "civ3-import", 12);

    @Test
    void civ3RendererReadsTheLiveWorldOnlyInKnownPlaces() throws IOException {
        Pattern world = Pattern.compile("import\\s+dev\\.game4x\\.core\\.world\\.(?!TileFeature)");
        ratchet(filesWith(RENDER_CIV3, world), CIV3_RENDER_TOUCHING_WORLD, "render-civ3 importing core.world");
    }

    @Test
    void desktopDoesNotDependOnThePlaytestLauncherModule() throws IOException {
        // Партия с записью нужна и окну, и плейтесту: она в playtest-core; сам плейтест (запуск, окно запуска) — отдельный модуль.
        String pom = Files.readString(Path.of("..", "desktop", "pom.xml"));
        assertThat(pom).as("desktop must depend on playtest-core, not on playtest")
                .doesNotContain("<artifactId>playtest</artifactId>");
    }

    @Test
    void clientsReadTheCiv3FormatOnlyInKnownPlaces() throws IOException {
        // Набор правил Civ3Ruleset — часть импортёра и клиентам доступен; формат файла (BiqFile и разбор записей) — нет.
        Pattern civ3 = Pattern.compile("dev\\.game4x\\.civ3\\.(?!Civ3Ruleset)");
        ratchet(filesWith(DESKTOP, civ3), DESKTOP_USING_BIQ, "desktop using civ3-import classes");
        ratchet(filesWith(PLAYTEST, civ3), PLAYTEST_USING_BIQ, "playtest using civ3-import classes");
        assertThat(filesWith(RENDER_CIV3, civ3)).as("render-civ3 must not read the Civ3 file format").isEmpty();
        assertThat(filesWith(RENDER_PROC, civ3)).as("render-proc must not read the Civ3 file format").isEmpty();
    }

    @Test
    void corePackagesHaveNoNewCycles() throws IOException {
        Pattern importPattern = Pattern.compile("^import\\s+(?:static\\s+)?dev\\.game4x\\.core\\.(\\w+)\\.");
        Map<String, Set<String>> uses = new TreeMap<>();
        try (Stream<Path> files = Files.walk(CORE)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                Path relative = CORE.resolve("dev/game4x/core").relativize(file);
                if (relative.getNameCount() < 2) {
                    continue;
                }
                String pkg = relative.getName(0).toString();
                for (String line : Files.readAllLines(file)) {
                    Matcher match = importPattern.matcher(line.trim());
                    if (match.find() && !match.group(1).equals(pkg)) {
                        uses.computeIfAbsent(pkg, key -> new TreeSet<>()).add(match.group(1));
                    }
                }
            }
        }
        Set<String> cycles = new TreeSet<>();
        for (Map.Entry<String, Set<String>> entry : uses.entrySet()) {
            for (String other : entry.getValue()) {
                if (entry.getKey().compareTo(other) < 0 && uses.getOrDefault(other, Set.of()).contains(entry.getKey())) {
                    cycles.add(entry.getKey() + "<->" + other);
                }
            }
        }
        ratchet(cycles, PACKAGE_CYCLES, "core package cycles");
    }

    @Test
    void worldIsMutatedOutsideRulesNoMoreThanBefore() throws IOException {
        Pattern call = Pattern.compile("\\bworld\\.(set|add|remove|learn)[A-Za-z]*\\(");
        Map<String, Path> areas = Map.of("core/ai", CORE.resolve("dev/game4x/core/ai"),
                "core/headless", CORE.resolve("dev/game4x/core/headless"), "desktop", DESKTOP,
                "playtest", PLAYTEST, "playtest-core", PLAYTEST_CORE, "civ3-import", CIV3_IMPORT);
        for (Map.Entry<String, Path> area : areas.entrySet()) {
            int count = 0;
            if (Files.isDirectory(area.getValue())) {
                try (Stream<Path> files = Files.walk(area.getValue())) {
                    for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                        for (String line : Files.readAllLines(file)) {
                            String text = line.trim();
                            if (!text.startsWith("//") && !text.startsWith("*") && !text.startsWith("/*")) {
                                Matcher match = call.matcher(text);
                                while (match.find()) {
                                    count++;
                                }
                            }
                        }
                    }
                }
            }
            assertThat(count).as("direct World mutations in " + area.getKey() + " (ceiling "
                    + WORLD_MUTATIONS_CEILING.get(area.getKey()) + "; lower the ceiling when it drops)")
                    .isEqualTo(WORLD_MUTATIONS_CEILING.get(area.getKey()));
        }
    }

    /** Новых нарушений нет, а исправленные убраны из списка: так список только сжимается. */
    private static void ratchet(Set<String> found, Set<String> known, String what) {
        assertThat(found).as("new violations: " + what).isSubsetOf(known);
        assertThat(known).as("fixed — remove from the whitelist: " + what).isSubsetOf(found);
    }

    private static Set<String> filesWith(Path root, Pattern pattern) throws IOException {
        Set<String> found = new TreeSet<>();
        if (!Files.isDirectory(root)) {
            return found;
        }
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                for (String line : Files.readAllLines(file)) {
                    String text = line.trim();
                    if (!text.startsWith("//") && !text.startsWith("*") && !text.startsWith("/*")
                            && pattern.matcher(text).find()) {
                        found.add(file.getFileName().toString());
                        break;
                    }
                }
            }
        }
        return found;
    }

    @Test
    void guiLayerKnowsNoLibraryRendererOrLiveWorld() throws IOException {
        Pattern forbidden = Pattern.compile("import\\s+(com\\.badlogic|java\\.awt|javax\\.|dev\\.game4x\\.(desktop|assets|civ3import|civ3|"
                + "renderproc|rendercommon|civ3render|playtest)|dev\\.game4x\\.core\\.(ai|mapgen|headless))");
        assertThat(imports(GUI, forbidden)).as("gui is plain Java: no LibGDX, no renderer, no AI").isEmpty();
        Pattern world = Pattern.compile("import\\s+dev\\.game4x\\.core\\.world\\.(?!TileFeature)");
        assertThat(imports(GUI, world)).as("gui reads only the snapshot, not the live world").isEmpty();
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
