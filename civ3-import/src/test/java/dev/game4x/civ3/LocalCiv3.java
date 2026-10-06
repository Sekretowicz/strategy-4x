package dev.game4x.civ3;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/** Локальная установка Civ3 для тестов на настоящих файлах. Нет установки — тесты пропускаются. */
final class LocalCiv3 {

    private LocalCiv3() {
    }

    /** Тесты модуля запускаются из его каталога, local.properties лежит уровнем выше. */
    static Optional<Path> root() {
        Path localProperties = Path.of("..", "local.properties");
        if (!Files.isRegularFile(localProperties)) {
            return Optional.empty();
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(localProperties)) {
            props.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Optional.ofNullable(props.getProperty("civ3.path"))
                .map(String::trim)
                .map(Path::of)
                .filter(Files::isDirectory);
    }
}
