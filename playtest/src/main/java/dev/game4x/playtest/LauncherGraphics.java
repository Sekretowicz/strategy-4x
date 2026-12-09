package dev.game4x.playtest;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Выбор графики в окне запуска игры: своя встроенная или установка Civ3 в указанном каталоге. Выбор помнится в
 * {@code config/local.launcher.properties} (не коммитится), а до игры доходит переменными окружения:
 * {@code S4X_ART=proc} или {@code S4X_CIV3=<каталог>} (аргументом путь с пробелами в {@code run.cmd} не пройдёт).
 *
 * <p>Окно не зависит от модуля {@code assets}, поэтому «похож ли каталог на установку» проверяется здесь так же,
 * как в {@code Civ3Install.looksLikeInstall}.
 */
final class LauncherGraphics {

    enum Mode { BUILT_IN, CIV3 }

    /** Выбор окна; {@code civ3Path} помнится, даже когда выбрана встроенная графика. */
    record Choice(Mode mode, String civ3Path) {
        Choice {
            civ3Path = civ3Path == null ? "" : civ3Path.trim();
        }
    }

    private static final String[] EXPANSION_DIRS = {"Conquests", "civ3PTW", ""};
    private static final String MODE_KEY = "graphics";
    private static final String PATH_KEY = "civ3.path";

    private LauncherGraphics() {
    }

    /**
     * Что выбрано в прошлый раз; без файла выбора — установка из {@code local.properties} (раньше игра всегда
     * брала её), а если и её нет — встроенная графика.
     */
    static Choice load(Path config, Path localProperties) {
        Properties saved = read(config);
        if (saved.getProperty(MODE_KEY) != null) {
            Mode mode = "civ3".equals(saved.getProperty(MODE_KEY)) ? Mode.CIV3 : Mode.BUILT_IN;
            return new Choice(mode, saved.getProperty(PATH_KEY));
        }
        String known = read(localProperties).getProperty(PATH_KEY, "");
        return problem(known) == null ? new Choice(Mode.CIV3, known) : new Choice(Mode.BUILT_IN, known);
    }

    static void save(Path config, Choice choice) {
        Properties props = new Properties();
        props.setProperty(MODE_KEY, choice.mode() == Mode.CIV3 ? "civ3" : "builtin");
        props.setProperty(PATH_KEY, choice.civ3Path());
        try {
            Files.createDirectories(config.toAbsolutePath().getParent());
            try (OutputStream out = Files.newOutputStream(config)) {
                props.store(out, "Game launcher: graphics choice (not committed)");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write " + config, e);
        }
    }

    /** Почему каталог не годится под Civ3, или {@code null}, если годится. */
    static String problem(String path) {
        if (path == null || path.isBlank()) {
            return "Choose the folder where Civilization III is installed";
        }
        Path root;
        try {
            root = Path.of(path.trim());
        } catch (RuntimeException e) {
            return "This is not a folder path";
        }
        if (!Files.isDirectory(root)) {
            return "The folder does not exist";
        }
        for (String expansion : EXPANSION_DIRS) {
            if (Files.isDirectory(root.resolve(expansion).resolve("Art"))) {
                return null;
            }
        }
        return "No Art folder inside (also not in Conquests or civ3PTW): this does not look like a Civ3 install";
    }

    /**
     * Переменные окружения для игры: значение {@code null} — переменную убрать (иначе унаследованная перебила бы
     * выбор окна).
     */
    static Map<String, String> environment(Choice choice) {
        Map<String, String> env = new LinkedHashMap<>();
        if (choice.mode() == Mode.CIV3) {
            env.put("S4X_ART", null);
            env.put("S4X_CIV3", choice.civ3Path());
        } else {
            env.put("S4X_ART", "proc");
            env.put("S4X_CIV3", null);
        }
        return env;
    }

    private static Properties read(Path file) {
        Properties props = new Properties();
        if (file != null && Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + file, e);
            }
        }
        return props;
    }
}
