package dev.game4x.desktop;

import dev.game4x.civ3.Civ3Ruleset;

import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.world.WorldEvents;
import dev.game4x.core.world.World;
import dev.game4x.civ3.Civ3Ruleset;
import dev.game4x.playtest.PlaytestRun;
import dev.game4x.playtest.PlaytestSpec;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Партия человека по спеке плейтеста ({@code -Ds4x.spec=settle}, {@code s4x.seed} — иначе первый seed спеки): мир
 * строит {@link PlaytestRun} из {@code biq/conquests.biq} так же, как для партии ИИ с тем же seed, а после каждого
 * хода отчёт пишется в {@code playtest/recorded/<спека>-<seed>-<время>.*} (каталог — {@code s4x.recorded}; запуск ради
 * кадра — в {@code playtest/target/recorded}) — тот же JSON, выжимка, журнал решений и
 * карта, что у плейтеста. Человек — игрок 0, за остальных ходит ИИ; комментарий к ходу — {@link #note}. Партию ИИ на
 * том же мире и сравнение с ней даёт {@code ./playtest.cmd versus:<файл .json>}.
 * <p>
 * Вместе с отчётом пишется сохранение {@code <имя>.save} — после каждого хода и каждой записи в журнал; Ctrl+S
 * ({@link #saveTurn}) — ещё и {@code <имя>-turn<ход>.save}, его не перепишет следующий ход. {@code -Ds4x.load=файл.save}
 * ({@code ./run.cmd load:<файл>}) продолжает партию с того места тем же миром, записью и кубиками; отчёт и сохранение
 * идут дальше под именем файла сохранения (у {@code <имя>.save} — в тот же отчёт). ИИ доигрывает сохранение
 * {@code ./playtest.cmd load:<файл>}.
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

    /**
     * Запись, если её просили: новая партия ({@code s4x.spec}; спеку ищет так же, как {@code playtest.cmd}) или
     * продолжение сохранённой ({@code s4x.load}).
     */
    static Optional<GameRecord> fromProperties() {
        String load = System.getProperty("s4x.load");
        if (load != null) {
            return Optional.of(load(Path.of(load)));
        }
        String name = System.getProperty("s4x.spec");
        if (name == null) {
            return Optional.empty();
        }
        Civ3Ruleset biq = Civ3Ruleset.conquests();
        Path root = biq.file().getParent().getParent();
        Path file = Files.isRegularFile(Path.of(name)) ? Path.of(name)
                : root.resolve("playtest").resolve("specs").resolve(name + ".json");
        PlaytestSpec spec = PlaytestSpec.load(file);
        // Условия победы — как у playtest.cmd (wins:space_race); прочие подмены спеки не берутся: s4x.size, turns и
        // barbarians у прототипа значат своё.
        for (String key : List.of("victory", "wins")) {
            String value = System.getProperty("s4x." + key);
            if (value != null) {
                spec = spec.with(key, value);
            }
        }
        long seed = Long.getLong("s4x.seed", spec.seeds()[0]);
        PlaytestRun run = PlaytestRun.start(spec, seed, biq, 0);
        String stamp = stamp();
        // Запуск ради кадра пишет в target: проверки не засоряют записанные партии.
        Path dir = System.getProperty("s4x.recorded") != null ? Path.of(System.getProperty("s4x.recorded"))
                : System.getProperty("s4x.screenshot") != null ? root.resolve("playtest").resolve("target").resolve("recorded")
                : root.resolve("playtest").resolve("recorded");
        GameRecord record = new GameRecord(run, dir, spec.name() + "-" + seed + "-" + stamp);
        record.save();
        return Optional.of(record);
    }

    /**
     * Продолжение сохранённой партии. Автосохранение партии ({@code <имя>.save} с отчётом {@code <имя>.json} рядом)
     * продолжает тот же отчёт и то же сохранение. Любое другое (снимок хода, «Save as…», копия) — ветка: отчёт и
     * автосохранение идут под новым именем {@code <имя файла>-<время>}, а сам файл остаётся как был — следующий ход
     * его не перепишет.
     */
    static GameRecord load(Path file) {
        Path save = file.toAbsolutePath();
        try {
            PlaytestRun run = PlaytestRun.resume(save, Civ3Ruleset.conquests());
            GameRecord record = new GameRecord(run, save.getParent(), PlaytestRun.continuedName(save, stamp()));
            record.save();
            return record;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load the game from " + save, e);
        }
    }

    private static String stamp() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
    }

    /** Каталог отчёта и сохранений этой партии. */
    Path dir() {
        return dir;
    }

    /** Каталог записанных партий по умолчанию: {@code playtest/recorded}. */
    static Path defaultDir() {
        return Civ3Ruleset.conquests().file().toAbsolutePath().getParent().getParent().resolve("playtest")
                .resolve("recorded");
    }

    /**
     * Сохранения в каталоге, новые первыми: автосохранения партий, снимки ходов и сохранённые «Save as…».
     */
    static List<Path> saves(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (java.util.stream.Stream<Path> files = Files.list(dir)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".save"))
                    .sorted(java.util.Comparator.comparing((Path file) -> {
                        try {
                            return Files.getLastModifiedTime(file).toMillis();
                        } catch (IOException e) {
                            return 0L;
                        }
                    }).reversed().thenComparing(Path::toString))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /**
     * Сохранение под своим именем ({@code <имя>.save} в каталоге партии): как Ctrl+S, следующий ход его не перепишет.
     * Имя чистится от символов, которых не бывает в именах файлов.
     */
    Path saveAs(String name) {
        String clean = name.strip().replaceAll("[\\\\/:*?\"<>|]", "_").replaceFirst("\\.save$", "");
        if (clean.isEmpty() || clean.equals(base)) {
            clean = base + "-turn" + run.turn();
        }
        Path file = dir.resolve(clean + ".save");
        try {
            run.save(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save the game to " + file, e);
        }
        return file;
    }

    /**
     * Ряды метрик для экрана статистики: {@code series.<цивилизация>.<метрика>} — число на каждый замер, ходы замеров —
     * {@link #sampleTurns()}; замер «0» — до первого хода.
     */
    com.fasterxml.jackson.databind.JsonNode series() {
        return run.result().path("series");
    }

    com.fasterxml.jackson.databind.JsonNode sampleTurns() {
        return run.result().path("sampleTurns");
    }

    /** Комментарии к ходам, по порядку: «ход: текст». */
    List<String> notes() {
        java.util.ArrayList<String> notes = new java.util.ArrayList<>();
        for (com.fasterxml.jackson.databind.JsonNode event : run.result().path("events")) {
            if ("note".equals(event.path("type").asText())) {
                notes.add(event.path("turn").asText() + ": " + event.path("text").asText());
            }
        }
        return notes;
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

    /** ИИ {@code ai} пришёл к игроку со сделкой; файлы переписываются сразу. */
    void proposal(int ai, long[] items) {
        run.proposal(ai, items);
        save();
    }

    /** Игрок спросил ИИ {@code ai} о сделке на столе ({@code PlaytestRun.offer}); файлы переписываются сразу. */
    void offer(int ai, long[] items, String ask, String answer, long[] reply) {
        run.offer(ai, items, ask, answer, reply);
        save();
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

    /** Кубики партии: ими бросает прототип, чтобы сохранение продолжило их же. */
    RandomGenerator random() {
        return run.random();
    }

    /** Поля мира, которых не было в сохранении (оно старше кода); у новой партии пусто. */
    List<String> missing() {
        return run.loaded().missing();
    }

    /** Сохранение этого хода, которое не перепишется дальше: {@code <имя>-turn<ход>.save}. */
    Path saveTurn() {
        Path file = dir.resolve(base + "-turn" + run.turn() + ".save");
        try {
            run.save(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save the game to " + file, e);
        }
        return file;
    }

    /** Отчёт и сохранение {@code <имя>.save}. */
    private void save() {
        try {
            run.write(dir, base);
            run.save(dir.resolve(base + ".save"));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the game record to " + dir, e);
        }
    }
}
