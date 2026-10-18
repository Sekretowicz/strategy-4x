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
 * Каталог юнита в установке Civ3 ({@code Art/Units/<имя>}) и его описание — файл INI: какой FLC
 * показывает какое действие и какой звук его сопровождает.
 *
 * <p>Действия называются, как в INI: {@link #DEFAULT}, {@link #RUN}, {@link #ATTACK}, {@link #DEATH},
 * {@link #VICTORY}, {@link #BUILD} и прочие. Звук действия — либо один WAV, либо сценарий AMB из
 * нескольких WAV с задержками; {@link #sound} отдаёт и то, и другое списком.
 */
public final class Civ3UnitArt {

    public static final String DEFAULT = "DEFAULT";
    public static final String RUN = "RUN";
    public static final String ATTACK = "ATTACK1";
    public static final String DEATH = "DEATH";
    public static final String VICTORY = "VICTORY";
    public static final String FORTIFY = "FORTIFY";
    public static final String BUILD = "BUILD";
    public static final String ROAD = "ROAD";
    public static final String MINE = "MINE";
    public static final String IRRIGATE = "IRRIGATE";
    public static final String FORTRESS = "FORTRESS";
    public static final String FOREST = "FOREST";
    public static final String JUNGLE = "JUNGLE";

    /** Один звук действия: файл и через сколько секунд после начала действия он звучит. */
    public record Cue(Path file, float delaySeconds) {
    }

    /**
     * Каталоги {@code Art/Units} всех частей установки, по порядку поиска. Дополнения часто кладут
     * один исправленный INI, а ролики и звуки остаются в каталоге базовой игры.
     */
    private final List<Path> unitRoots;
    private final String name;
    private final Map<String, String> animations = new TreeMap<>();
    private final Map<String, String> sounds = new TreeMap<>();

    private Civ3UnitArt(List<Path> unitRoots, String name, Path ini) {
        this.unitRoots = List.copyOf(unitRoots);
        this.name = name;
        Map<String, String> section = null;
        try {
            for (String line : Files.readAllLines(ini, StandardCharsets.ISO_8859_1)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("[")) {
                    String header = trimmed.toLowerCase(Locale.ROOT);
                    section = header.equals("[animations]") ? animations : header.equals("[sound effects]") ? sounds : null;
                    continue;
                }
                int equals = trimmed.indexOf('=');
                if (section != null && equals > 0 && equals < trimmed.length() - 1) {
                    section.put(trimmed.substring(0, equals).trim().toUpperCase(Locale.ROOT),
                            trimmed.substring(equals + 1).trim());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + ini, e);
        }
    }

    /**
     * Ищет каталог юнита по имени без учёта регистра — сначала в Conquests, затем в Play the World,
     * затем в базовой игре, как сама игра.
     *
     * @param root корень установки
     * @param name имя каталога, например {@code Warrior} или {@code War Elephant}
     */
    public static Optional<Civ3UnitArt> find(Path root, String name) {
        return find(java.util.List.of(root.resolve("Conquests"), root.resolve("civ3PTW"), root), name);
    }

    /** То же по готовому списку каталогов поиска, см. {@code Civ3Install.searchRoots()}: так находятся юниты сценария. */
    public static Optional<Civ3UnitArt> find(java.util.List<Path> roots, String name) {
        List<Path> unitRoots = new ArrayList<>();
        for (Path from : roots) {
            unitRoots.add(from.resolve("Art").resolve("Units"));
        }
        for (Path units : unitRoots) {
            Optional<Path> ini = child(units, name, true).flatMap(found -> child(found, name + ".ini", false));
            if (ini.isPresent()) {
                return Optional.of(new Civ3UnitArt(unitRoots, name, ini.get()));
            }
        }
        return Optional.empty();
    }

    /**
     * Файл из INI: имя или путь от каталога юнита ({@code ../Leader Ancient Times/X.flc}, в INI —
     * с обратной чертой). Ищется во всех частях установки по порядку — так файл, которого нет
     * в дополнении, находится в базовой игре.
     */
    private Optional<Path> file(String reference) {
        List<String> parts = new ArrayList<>();
        parts.add(name);
        for (String part : reference.split("[\\\\/]+")) {
            if (part.equals("..")) {
                if (parts.isEmpty()) {
                    return Optional.empty();
                }
                parts.remove(parts.size() - 1);
            } else if (!part.isEmpty() && !part.equals(".")) {
                parts.add(part);
            }
        }
        for (Path units : unitRoots) {
            Optional<Path> found = Optional.of(units);
            for (int i = 0; i < parts.size() && found.isPresent(); i++) {
                found = child(found.get(), parts.get(i), i < parts.size() - 1);
            }
            if (found.isPresent() && !parts.isEmpty()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /** Файл или каталог с таким именем без учёта регистра: в INI и на диске регистр расходится. */
    private static Optional<Path> child(Path directory, String name, boolean wantDirectory) {
        if (!Files.isDirectory(directory)) {
            return Optional.empty();
        }
        try (Stream<Path> children = Files.list(directory)) {
            return children.filter(path -> path.getFileName().toString().equalsIgnoreCase(name))
                    .filter(path -> wantDirectory ? Files.isDirectory(path) : Files.isRegularFile(path))
                    .sorted()
                    .findFirst();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + directory, e);
        }
    }

    /** Файл анимации действия; пусто, если у юнита такого действия нет. */
    public Optional<Path> animation(String action) {
        String file = animations.get(action);
        return file == null ? Optional.empty() : file(file);
    }

    /**
     * Звуки действия по порядку задержек; пустой список — действие беззвучное. Битый или
     * непонятный сценарий AMB тоже даёт пустой список: без звука жить можно.
     */
    public List<Cue> sound(String action) {
        String file = sounds.get(action);
        Optional<Path> path = file == null ? Optional.empty() : file(file);
        if (path.isEmpty()) {
            return List.of();
        }
        if (!file.toLowerCase(Locale.ROOT).endsWith(".amb")) {
            return List.of(new Cue(path.get(), 0));
        }
        List<Cue> cues = new ArrayList<>();
        try {
            for (Civ3Amb.Entry entry : Civ3Amb.decode(Files.readAllBytes(path.get()))) {
                // WAV лежит рядом со сценарием, а если сценарий переложен в дополнение — у юнита в базовой игре.
                child(path.get().getParent(), entry.wavName(), false).or(() -> file(entry.wavName()))
                        .ifPresent(wav -> cues.add(new Cue(wav, entry.delaySeconds())));
            }
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
        return cues;
    }
}
