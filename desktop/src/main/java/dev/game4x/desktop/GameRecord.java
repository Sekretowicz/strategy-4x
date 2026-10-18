package dev.game4x.desktop;

import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.view.WorldEvents;
import dev.game4x.core.world.World;
import dev.game4x.playtest.BiqRules;
import dev.game4x.playtest.PlaytestRun;
import dev.game4x.playtest.PlaytestSpec;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Партия человека по спеке плейтеста ({@code -Ds4x.spec=settle}, {@code s4x.seed} — иначе первый seed спеки): мир
 * строит {@link PlaytestRun} из {@code biq/conquests.biq} так же, как для партии ИИ с тем же seed, а после каждого
 * хода отчёт пишется в {@code playtest/recorded/<спека>-<seed>-<время>.*} (каталог — {@code s4x.recorded}; запуск ради
 * кадра — в {@code playtest/target/recorded}) — тот же JSON, выжимка, журнал решений и
 * карта, что у плейтеста. Человек — игрок 0, за остальных ходит ИИ; комментарий к ходу — {@link #note}. Партию ИИ на
 * том же мире и сравнение с ней даёт {@code ./playtest.cmd versus:<файл .json>}.
 */
final class GameRecord {

    private final PlaytestRun run;
    private final Path dir;
    private final String base;

    private GameRecord(PlaytestRun run, Path dir, String base) {
        this.run = run;
        this.dir = dir;
        this.base = base;
    }

    /** Запись, если её просили ({@code s4x.spec}); спеку ищет так же, как {@code playtest.cmd}. */
    static Optional<GameRecord> fromProperties() {
        String name = System.getProperty("s4x.spec");
        if (name == null) {
            return Optional.empty();
        }
        BiqRules biq = BiqRules.conquests();
        Path root = biq.file().getParent().getParent();
        Path file = Files.isRegularFile(Path.of(name)) ? Path.of(name)
                : root.resolve("playtest").resolve("specs").resolve(name + ".json");
        PlaytestSpec spec = PlaytestSpec.load(file);
        long seed = Long.getLong("s4x.seed", spec.seeds()[0]);
        PlaytestRun run = PlaytestRun.start(spec, seed, biq, 0);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        // Запуск ради кадра пишет в target: проверки не засоряют записанные партии.
        Path dir = System.getProperty("s4x.recorded") != null ? Path.of(System.getProperty("s4x.recorded"))
                : System.getProperty("s4x.screenshot") != null ? root.resolve("playtest").resolve("target").resolve("recorded")
                : root.resolve("playtest").resolve("recorded");
        GameRecord record = new GameRecord(run, dir, spec.name() + "-" + seed + "-" + stamp);
        record.save();
        return Optional.of(record);
    }

    World world() {
        return run.world();
    }

    long seed() {
        return run.result().get("seed").asLong();
    }

    String specName() {
        return run.spec().name();
    }

    /** Ход, который сейчас играется (с единицы). */
    int turn() {
        return run.turn();
    }

    /** Слушатель мира для записи; прототип ставит его вместе со своим ({@link WorldEvents#both}). */
    WorldEvents events() {
        return run.events();
    }

    MilitaryTrace trace() {
        return run.trace();
    }

    /** Отчёт партии: {@code .json}; рядом — {@code .txt}, {@code .decisions.jsonl}, {@code .png}. */
    Path file() {
        return dir.resolve(base + ".json");
    }

    /** Комментарий к ходу, который сейчас играется; файлы переписываются сразу. */
    void note(String text) {
        if (!text.isBlank()) {
            run.note(text.strip());
            save();
        }
    }

    /**
     * Конец хода доигран: запись хода, начало следующего, файлы.
     *
     * @return партия ИИ кончилась бы на этом ходу — причина ({@code settled}, {@code claimed}...), иначе пусто
     */
    Optional<String> turnPlayed() {
        boolean over = run.turnPlayed();
        run.turnStarting();
        save();
        return over ? Optional.of(run.end()) : Optional.empty();
    }

    private void save() {
        try {
            run.write(dir, base);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the game record to " + dir, e);
        }
    }
}
