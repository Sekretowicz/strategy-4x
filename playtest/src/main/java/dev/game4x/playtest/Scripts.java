package dev.game4x.playtest;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Команда запуска скрипта репозитория ({@code run}, {@code playtest}) в дочернем процессе: на Windows это
 * {@code cmd /c <имя>.cmd}, на Linux и macOS — {@code sh <имя>.sh}. Скрипты принимают одни и те же аргументы
 * «имя:значение».
 */
final class Scripts {

    private Scripts() {
    }

    static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    /** @param script имя скрипта с любым расширением или без: {@code run.cmd}, {@code run} */
    static List<String> command(Path root, String script, List<String> args) {
        String base = script.endsWith(".cmd") || script.endsWith(".sh")
                ? script.substring(0, script.lastIndexOf('.')) : script;
        List<String> command = new ArrayList<>();
        if (windows()) {
            command.addAll(List.of("cmd", "/c", root.resolve(base + ".cmd").toString()));
        } else {
            command.addAll(List.of("sh", root.resolve(base + ".sh").toString()));
        }
        command.addAll(args);
        return command;
    }
}
