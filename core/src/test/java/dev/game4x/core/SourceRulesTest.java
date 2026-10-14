package dev.game4x.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Жёсткие правила из корневого {@code CLAUDE.md}, которые можно проверить по исходникам: так они держатся
 * сами, а не текстом. Тест только читает файлы; {@code desktop} он смотрит как текст, зависимости от него нет.
 */
class SourceRulesTest {

    private static final Path CORE = Path.of("src/main/java");
    private static final Path DESKTOP = Path.of("../desktop/src/main/java");

    /** Правило 2: расстояние и соседи — только через {@code GridTopology}; сама сетка — пакет {@code grid}. */
    @Test
    void gridGeometryOnlyInsideGrid() throws IOException {
        Pattern shortcut = Pattern.compile("Math\\.max\\(\\s*(Math\\.abs|d[xXyY]\\b)|for\\s*\\(int\\s+d[xXyY]\\s*=\\s*-1");
        List<String> found = matches(CORE, shortcut, file -> !file.toString().replace('\\', '/').contains("/core/grid/"));
        assertThat(found).as("map geometry goes through GridTopology (CLAUDE.md, rule 2)").isEmpty();
    }

    /**
     * Правило 6: в ядре нет {@code HashMap}/{@code HashSet}, порядок обхода которых зависит от хешей. Где коллекция
     * только для проверки членства, строку помечает комментарий {@code // order-free}.
     */
    @Test
    void noHashOrderInCore() throws IOException {
        Pattern hashed = Pattern.compile("(?<!Linked)Hash(Map|Set)\\s*<");
        List<String> found = matches(CORE, hashed, file -> true);
        found.removeIf(line -> line.contains("// order-free"));
        assertThat(found).as("use LinkedHashMap/TreeMap or mark membership-only use with // order-free (rule 6)")
                .isEmpty();
    }

    /**
     * Подписи интерфейса только английские: старые ветки {@code russian ? ... : ...} в {@code desktop} подлежат
     * удалению, новых быть не должно. Число на файл может только убывать — убрав ветки, уменьши его здесь.
     */
    @Test
    void noNewRussianBranches() throws IOException {
        Map<String, Integer> allowed = Map.of("Civ3Hud.java", 3, "GeneratorPanel.java", 6, "Hud.java", 4,
                "PrototypeGame.java", 42);
        Map<String, Integer> counts = new TreeMap<>();
        for (String line : matches(DESKTOP, Pattern.compile("russian\\s*\\?"), file -> true)) {
            counts.merge(Path.of(line.substring(0, line.indexOf(':'))).getFileName().toString(), 1, Integer::sum);
        }
        List<String> over = new ArrayList<>();
        counts.forEach((file, count) -> {
            if (count > allowed.getOrDefault(file, 0)) {
                over.add(file + ": " + count + " > " + allowed.getOrDefault(file, 0));
            }
        });
        assertThat(over).as("interface text is English only; do not add russian ? branches").isEmpty();
    }

    private static List<String> matches(Path root, Pattern pattern, java.util.function.Predicate<Path> include)
            throws IOException {
        List<String> found = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return found;
        }
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).filter(include).sorted().toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int line = 0; line < lines.size(); line++) {
                    if (pattern.matcher(lines.get(line)).find()) {
                        found.add(file + ":" + (line + 1) + " " + lines.get(line).trim());
                    }
                }
            }
        }
        return found;
    }
}
