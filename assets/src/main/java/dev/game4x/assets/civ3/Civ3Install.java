package dev.game4x.assets.civ3;

import dev.game4x.assets.RgbaImage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/**
 * ЛОКАЛЬНАЯ установка Civ3 пользователя. Файлы оттуда только читаются и никогда не копируются
 * в репозиторий. Нет установки или файла — не ошибка: вызывающий рисует заглушку.
 */
public final class Civ3Install {

    private static final String[] EXPANSION_DIRS = {"Conquests", "civ3PTW", ""};

    private final Path root;
    /** Каталог графики сценария: в нём ищут прежде всего остального. {@code null} — сценария нет. */
    private Path scenario;

    private Civ3Install(Path root) {
        this.root = root;
    }

    /**
     * Похож ли каталог на установку Civ3: в нём или в каталоге дополнения ({@code Conquests}, {@code civ3PTW}) есть
     * {@code Art}. Окно запуска игры проверяет так же (оно не зависит от этого модуля — правило продублировано).
     */
    public static boolean looksLikeInstall(Path root) {
        if (root == null || !Files.isDirectory(root)) {
            return false;
        }
        for (String expansion : EXPANSION_DIRS) {
            if (Files.isDirectory(root.resolve(expansion).resolve("Art"))) {
                return true;
            }
        }
        return false;
    }

    /** Установка в заданном каталоге; пусто, если каталог на неё не похож ({@link #looksLikeInstall}). */
    public static Optional<Civ3Install> fromDirectory(Path root) {
        return looksLikeInstall(root) ? Optional.of(new Civ3Install(root)) : Optional.empty();
    }

    /** Читает {@code civ3.path} из local.properties; пусто, если файла, ключа или каталога нет. */
    public static Optional<Civ3Install> fromLocalProperties(Path localProperties) {
        if (!Files.isRegularFile(localProperties)) {
            return Optional.empty();
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(localProperties)) {
            props.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + localProperties, e);
        }
        String path = props.getProperty("civ3.path");
        if (path == null || path.isBlank()) {
            return Optional.empty();
        }
        Path root = Path.of(path.trim());
        return Files.isDirectory(root) ? Optional.of(new Civ3Install(root)) : Optional.empty();
    }

    public Path root() {
        return root;
    }

    /**
     * Подключает графику сценария: у сценариев Conquests свой каталог (например
     * {@code Conquests/Conquests/WWII in the Pacific}), и его файлы перекрывают общие. Каталог
     * ищется по имени файла сценария без номера и пометки «MP» в начале; не нашёлся — ничего не меняется.
     */
    public void useScenario(Path biqFile) {
        String name = biqFile.getFileName().toString().replaceFirst("(?i)[.]biq$", "")
                .replaceFirst("^[0-9]+ +", "").replaceFirst("^MP +", "");
        for (String parent : new String[] {"Conquests/Conquests", "Conquests/Scenarios"}) {
            Path folder = root.resolve(parent).resolve(name);
            if (Files.isDirectory(folder)) {
                scenario = folder;
                return;
            }
        }
    }

    /** Каталоги, в которых игра ищет файл, по порядку: сценарий, Conquests, Play the World, базовая игра. */
    public java.util.List<Path> searchRoots() {
        java.util.List<Path> roots = new java.util.ArrayList<>();
        if (scenario != null) {
            roots.add(scenario);
        }
        for (String expansion : EXPANSION_DIRS) {
            roots.add(root.resolve(expansion));
        }
        return roots;
    }

    public Optional<RgbaImage> terrainSheet(Civ3TerrainSheet sheet) {
        return art("Art/Terrain/" + sheet.fileName());
    }

    /**
     * Картинка по пути внутри установки, например {@code Art/Terrain/xhills.pcx}. Как и сама игра,
     * ищет сначала в каталоге сценария, затем в Conquests, в Play the World и в базовой игре.
     */
    public Optional<RgbaImage> art(String relativePath) {
        return pcx(relativePath).map(Civ3Palette::toRgba);
    }

    /** То же, что {@link #art}, но номерами палитры: для картинок, где номер цвета что-то значит. */
    public Optional<PcxImage> pcx(String relativePath) {
        for (Path from : searchRoots()) {
            Path file = from.resolve(relativePath);
            if (Files.isRegularFile(file)) {
                return Optional.of(PcxReader.read(file));
            }
        }
        return Optional.empty();
    }
}
