package dev.game4x.playtest;

import dev.game4x.civ3.Civ3Ruleset;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import java.awt.Font;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Запуск окна плейтестов из EXE ({@code playtest/package-launcher.cmd}). Сам EXE кода игры не несёт: он находит
 * репозиторий (каталог с {@code biq/conquests.biq} и {@code playtest.cmd} — выше себя или выше текущего каталога),
 * собирает свежий код и открывает окно запуска ({@code Launcher}, {@code playtest.cmd ui:on}). Так окно никогда не играет на
 * устаревшей сборке. Пока идёт сборка — заставка; не собралось — окно с концом лога
 * ({@code playtest/target/launcher.log}). Только JDK: зависимостей проекта у EXE нет.
 * <p>
 * Аргумент {@code game} ({@code Game.exe}) — окно запуска игры ({@code GameLauncher}, {@code playtest.cmd ui:game})
 * вместо окна плейтестов; остальное то же.
 */
public final class Bootstrap {

    private static final int TAIL = 40;
    /**
     * Те же строки, что {@code Civ3Ruleset.FILE} и {@code Launcher.READY} (сверяет {@code LauncherTest}): EXE собирается
     * из одного этого файла, без классов проекта.
     */
    static final String RULES = "biq/conquests.biq";
    static final String READY = "launcher ready";

    private Bootstrap() {
    }

    public static void main(String[] args) throws Exception {
        // Аргумент game зашит в Game.exe (jpackage --arguments game): окно запуска игры вместо окна плейтестов.
        boolean game = args.length > 0 && "game".equals(args[0]);
        String title = game ? "strategy-4x" : "Playtest launcher";
        Path root = root();
        if (root == null) {
            JOptionPane.showMessageDialog(null, "Cannot find the strategy-4x folder (with biq/conquests.biq and "
                    + "playtest.cmd) above " + here() + ".\nPut the launcher folder inside the repository.",
                    title, JOptionPane.ERROR_MESSAGE);
            System.exit(2);
        }
        JWindow splash = new JWindow();
        SwingUtilities.invokeAndWait(() -> {
            JLabel label = new JLabel((game ? "Building the game from " : "Building the playtest from ") + root + "…");
            label.setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));
            label.setFont(label.getFont().deriveFont(Font.PLAIN, 14f));
            splash.add(label);
            splash.pack();
            splash.setLocationRelativeTo(null);
            splash.setVisible(true);
        });
        Path log = root.resolve("playtest").resolve("target").resolve(game ? "game-launcher.log" : "launcher.log");
        Files.createDirectories(log.getParent());
        ProcessBuilder builder = new ProcessBuilder("cmd", "/c", root.resolve("playtest.cmd").toString(),
                game ? "ui:game" : "ui:on");
        builder.directory(root.toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        Deque<String> tail = new ArrayDeque<>();
        boolean ready = false;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(),
                java.nio.charset.Charset.forName(System.getProperty("native.encoding", "UTF-8"))));
             PrintWriter out = new PrintWriter(Files.newBufferedWriter(log, StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                out.println(line);
                out.flush();
                if (!ready && line.contains(READY)) {
                    ready = true;
                    SwingUtilities.invokeLater(splash::dispose);
                }
                tail.addLast(line);
                if (tail.size() > TAIL) {
                    tail.removeFirst();
                }
            }
        }
        int code = process.waitFor();
        SwingUtilities.invokeLater(splash::dispose);
        if (!ready || code != 0 && code != 1) {
            JTextArea text = new JTextArea(String.join("\n", tail), 24, 100);
            text.setEditable(false);
            text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            JOptionPane.showMessageDialog(null, new JScrollPane(text), title + " stopped (exit " + code
                    + "); full log: " + log, JOptionPane.ERROR_MESSAGE);
        }
        System.exit(0);
    }

    /** Репозиторий: выше каталога EXE или выше текущего каталога. */
    private static Path root() {
        for (Path start : new Path[] {here(), Path.of("").toAbsolutePath()}) {
            for (Path at = start; at != null; at = at.getParent()) {
                if (Files.isRegularFile(at.resolve(RULES)) && Files.isRegularFile(at.resolve("playtest.cmd"))) {
                    return at;
                }
            }
        }
        return null;
    }

    private static Path here() {
        return ProcessHandle.current().info().command().map(Path::of).map(Path::getParent)
                .orElse(Path.of("").toAbsolutePath());
    }

    /** Чтобы {@code IOException} из {@code main} не терялось без окна. */
    static {
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> JOptionPane.showMessageDialog(null, e.toString(),
                "Playtest launcher", JOptionPane.ERROR_MESSAGE));
    }
}
