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

    private Civ3Install(Path root) {
        this.root = root;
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

    public Optional<RgbaImage> terrainSheet(Civ3TerrainSheet sheet) {
        return art("Art/Terrain/" + sheet.fileName());
    }

    /**
     * Картинка по пути внутри установки, например {@code Art/Terrain/xhills.pcx}. Как и сама игра,
     * ищет сначала в Conquests, затем в Play the World, затем в базовой игре.
     */
    public Optional<RgbaImage> art(String relativePath) {
        for (String expansion : EXPANSION_DIRS) {
            Path file = root.resolve(expansion).resolve(relativePath);
            if (Files.isRegularFile(file)) {
                return Optional.of(Civ3Palette.toRgba(PcxReader.read(file)));
            }
        }
        return Optional.empty();
    }
}
