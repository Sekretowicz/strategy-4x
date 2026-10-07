package dev.game4x.assets.civ3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * {@code Text/PediaIcons.txt}: какая картинка стоит за записью цивилопедии. Запись — строка
 * {@code #КЛЮЧ} и строки с путями под ней, например {@code #TECH_Alphabet} и
 * {@code Art\tech chooser\Icons\01-alphabet-small.pcx}; крупная картинка технологии лежит под
 * ключом с окончанием {@code _LARGE}.
 *
 * <p>Файл берётся один — первый найденный по порядку поиска: у сценария он свой и полный.
 */
public final class Civ3PediaIcons {

    private final Map<String, List<String>> entries = new TreeMap<>();

    private Civ3PediaIcons() {
    }

    /**
     * @param roots каталоги поиска по порядку, см. {@code Civ3Install.searchRoots()}
     * @return записи первого найденного файла; без файла — пустой набор
     */
    public static Civ3PediaIcons read(List<Path> roots) {
        Civ3PediaIcons icons = new Civ3PediaIcons();
        for (Path from : roots) {
            Optional<Path> file = child(from, "Text").flatMap(text -> child(text, "PediaIcons.txt"));
            if (file.isPresent()) {
                icons.parse(file.get());
                break;
            }
        }
        return icons;
    }

    private void parse(Path file) {
        List<String> lines = null;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.ISO_8859_1)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("#")) {
                    // Строки из одних решёток и «# текст» — пояснения; у ключа пробела после решётки нет.
                    String key = trimmed.substring(1);
                    boolean isKey = !key.isEmpty() && !key.startsWith("#") && !key.startsWith(" ");
                    lines = isKey ? entries.computeIfAbsent(key.toUpperCase(Locale.ROOT), k -> new ArrayList<>()) : null;
                } else if (lines != null && !trimmed.isEmpty()) {
                    lines.add(trimmed.replace('\\', '/'));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    /** Имя на диске и в коде расходится регистром ({@code Pediaicons.txt}, {@code text}). */
    private static Optional<Path> child(Path directory, String name) {
        if (!Files.isDirectory(directory)) {
            return Optional.empty();
        }
        try (Stream<Path> children = Files.list(directory)) {
            return children.filter(path -> path.getFileName().toString().equalsIgnoreCase(name)).sorted().findFirst();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + directory, e);
        }
    }

    /**
     * Все строки записи по порядку; пусто, если записи нет. У постройки ({@code ICON_BLDG_Granary})
     * это слово {@code SINGLE}, {@code ERA} или {@code CULTURE}, номер строки в листе
     * {@code buildings-small.pcx}, пути крупных картинок и за ними столько же мелких; у юнита
     * ({@code ICON_PRTO_Warrior}) — крупная картинка и мелкая.
     */
    public List<String> lines(String key) {
        List<String> lines = entries.get(key.toUpperCase(Locale.ROOT));
        return lines == null ? List.of() : List.copyOf(lines);
    }

    /**
     * Первая картинка записи: путь от корня установки с прямой чертой, годный для {@code Civ3Install.art}.
     *
     * @param key ключ записи без решётки, регистр не важен, например {@code TECH_Alphabet}
     */
    public Optional<String> first(String key) {
        List<String> lines = entries.get(key.toUpperCase(Locale.ROOT));
        return lines == null || lines.isEmpty() ? Optional.empty() : Optional.of(lines.get(0));
    }
}
