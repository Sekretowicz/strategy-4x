package dev.game4x.playtest;

import dev.game4x.civ3.Civ3Ruleset;
import com.fasterxml.jackson.databind.JsonNode;
import dev.game4x.core.mapgen.Unsatisfiable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Запуск плейтеста: {@code ./playtest.cmd spec:ancient seeds:31,32 turns:300} или
 * {@code ./mvnw -q -pl playtest -am compile exec:java -Dplaytest.skip=false -Ds4x.spec=ancient}. Спека — имя файла из
 * {@code playtest/specs} или путь; остальные параметры ({@link PlaytestSpec#OVERRIDES}) подменяют её поля.
 * На каждый seed пишутся {@code <спека>-<seed>.json} (всё о партии), {@code .txt} (выжимка),
 * {@code .decisions.jsonl} (что построено и почему город взялся за это) и {@code .png} (карта в конце) в
 * {@code playtest/target/playtests} или в каталог {@code s4x.out}; выжимки печатаются. Код выхода 1, если
 * хоть одна партия не прошла критерии, упала или нарушила инварианты мира.
 * <p>
 * Несколько seed: на экран — первая строка выжимки каждой партии и её провалы, затем разброс метрик по seed
 * ({@code <спека>-series.txt}). {@code s4x.compare=каталог} — сравнить с прогоном «до» из этого каталога
 * ({@code <спека>-diff.txt}); {@code s4x.play=off} — не играть, а взять готовые JSON из каталога вывода.
 * <p>
 * {@code s4x.versus=файл.json} — партия человека из прототипа ({@code ./run.cmd spec:settle seed:31}): ИИ играет тот же
 * мир (спека и seed — из файла) столько же ходов, без остановки по расселению, а на экран и в
 * {@code <спека>-<seed>-versus.txt} рядом с файлом человека идёт {@link Compare#versus}; партия ИИ — там же,
 * {@code <спека>-<seed>-ai.*}.
 * <p>
 * {@code s4x.load=файл.save} — сохранённая партия (из прототипа или {@link PlaytestRun#save}): ИИ доигрывает её за
 * всех до конца спеки, отчёт — рядом, {@code <имя сохранения>-ai-from<ход>.*}. С ним можно сменить предел ходов и
 * условия конца ({@link PlaytestSpec#AFTER_LOAD}: {@code turns:200 full:off}).
 * <p>
 * {@code s4x.threads=N} — партии серии в N потоков (итог тот же). {@code s4x.saves=N} и {@code s4x.maps=N} —
 * сохранение и картинка карты каждые N ходов ({@code <спека>-<seed>-t<ход>.*}). {@code s4x.ui=on} — окно запуска
 * ({@link Launcher}).
 * <p>
 * {@code s4x.save=on} — сохранить каждую партию на последнем ходу ({@code <спека>-<seed>.save} рядом с отчётом):
 * так снимается точка, от которой потом гоняются партии ({@code untilFull} — конец расселения).
 */
public final class Playtest {

    private Playtest() {
    }

    public static void main(String[] args) throws IOException {
        if ("on".equals(System.getProperty("s4x.ui"))) {
            Launcher.main(args);
            return;
        }
        // ui:game — окно запуска игры для человека (GameLauncher, EXE Game.exe).
        if ("game".equals(System.getProperty("s4x.ui"))) {
            GameLauncher.main(args);
            return;
        }
        // Правила грузятся первыми: без файла правил плейтест не начинается вовсе.
        Civ3Ruleset biq = Civ3Ruleset.conquests();
        Path root = biq.file().getParent().getParent();
        String versus = System.getProperty("s4x.versus");
        if (versus != null) {
            versus(Path.of(versus), biq);
            return;
        }
        String load = System.getProperty("s4x.load");
        if (load != null) {
            load(Path.of(load), biq);
            return;
        }
        String name = System.getProperty("s4x.spec");
        if (name == null) {
            System.err.println("Name a spec: -Ds4x.spec=<name from playtest/specs or a path>");
            System.exit(2);
        }
        Path file = Files.isRegularFile(Path.of(name)) ? Path.of(name)
                : root.resolve("playtest").resolve("specs").resolve(name + ".json");
        PlaytestSpec spec = PlaytestSpec.load(file);
        for (String key : PlaytestSpec.OVERRIDES) {
            String value = System.getProperty("s4x." + key);
            if (value != null) {
                spec = spec.with(key, value);
            }
        }
        String out = System.getProperty("s4x.out");
        Path dir = out != null ? Path.of(out) : root.resolve("playtest").resolve("target").resolve("playtests");
        Files.createDirectories(dir);
        String compare = System.getProperty("s4x.compare");
        boolean play = !"off".equals(System.getProperty("s4x.play"));
        boolean save = "on".equals(System.getProperty("s4x.save"));
        boolean passed = true;
        boolean several = spec.seeds().length > 1;
        int skipped = 0;
        List<JsonNode> results = new ArrayList<>();
        int threads = Integer.parseInt(System.getProperty("s4x.threads", "1"));
        List<Finished> games = play ? playAll(spec, biq, dir, save, threads, seed -> run -> true) : List.of();
        for (int index = 0; index < spec.seeds().length; index++) {
            long seed = spec.seeds()[index];
            String base = spec.name() + "-" + seed;
            Path json = dir.resolve(base + ".json");
            if (!play) {
                Path text = dir.resolve(base + ".txt");
                if (!Files.isRegularFile(json) && Files.isRegularFile(text)
                        && Files.readString(text, StandardCharsets.UTF_8).contains(": " + SKIPPED + ", ")) {
                    skipped++;
                    continue;
                }
                if (!Files.isRegularFile(json)) {
                    System.err.println("No result to compare: " + json);
                    System.exit(2);
                }
                JsonNode result = PlaytestRun.JSON.readTree(json.toFile());
                passed &= result.get("passed").asBoolean();
                results.add(result);
                continue;
            }
            PlaytestRun run = games.get(index).run();
            if (run == null) {
                skipped++;
                System.out.println(games.get(index).summary());
                continue;
            }
            passed &= run.passed();
            results.add(run.result());
            String summary = games.get(index).summary();
            Path decisions = dir.resolve(base + ".decisions.jsonl");
            Path map = dir.resolve(base + ".png");
            if (several) {
                // Несколько seed: выжимки — в файлах, на экран — их первая строка и провалы, ниже — разброс.
                summary.lines().filter(line -> line.startsWith("==") || line.startsWith("FAIL")
                        || line.startsWith("CRASH") || line.startsWith("INVARIANTS")).forEach(System.out::println);
                continue;
            }
            System.out.println(summary);
            System.out.println("full data: " + json);
            System.out.println("decisions: " + decisions + " (" + run.decisions().size() + " lines)");
            System.out.println("map: " + map);
            System.out.println();
        }
        if (skipped > 0) {
            System.out.println(skipped + " of " + spec.seeds().length + " seeds skipped: the map generator could not"
                    + " build the map (reasons in <spec>-<seed>.txt)");
        }
        if (results.isEmpty()) {
            System.exit(1);
        }
        if (several) {
            String series = Compare.series(results);
            Files.writeString(dir.resolve(spec.name() + "-series.txt"), series, StandardCharsets.UTF_8);
            System.out.println(series);
            System.out.println("summaries: " + dir + File.separator + spec.name() + "-<seed>.txt");
        }
        if (compare != null) {
            List<JsonNode> before = new ArrayList<>();
            for (long seed : spec.seeds()) {
                Path json = Path.of(compare).resolve(spec.name() + "-" + seed + ".json");
                if (Files.isRegularFile(json)) {
                    before.add(PlaytestRun.JSON.readTree(json.toFile()));
                }
            }
            String diff = Compare.diff(before, results);
            Files.writeString(dir.resolve(spec.name() + "-diff.txt"), diff, StandardCharsets.UTF_8);
            System.out.println();
            System.out.println(diff);
        }
        System.exit(passed ? 0 : 1);
    }

    /** Слово выжимки партии, которую генератор не смог начать. */
    static final String SKIPPED = "skipped";

    /**
     * Сыгранная и записанная партия серии: её прогон и выжимка; {@code run} — {@code null}, если карту на этом seed
     * не построить ({@link Unsatisfiable}), тогда выжимка — причина.
     */
    record Finished(long seed, PlaytestRun run, String summary) {
    }

    /**
     * Играет партии спеки по всем её seed и пишет их файлы в {@code dir} ({@code <спека>-<seed>.*}, сохранения и
     * картинки по ходу — {@link PlaytestRun#snapshots}); {@code save} — ещё и сохранение на последнем ходу. Партии
     * независимы, поэтому идут в {@code threads} потоков: у каждой свой мир и свои кубики, общие только неизменяемые
     * правила файла, и итог от числа потоков не зависит. Результат — по порядку seed'ов спеки.
     *
     * @param watch наблюдатель партии по seed (окно запуска: прогресс и остановка)
     */
    static List<Finished> playAll(PlaytestSpec spec, Civ3Ruleset biq, Path dir, boolean save, int threads,
                                  java.util.function.LongFunction<PlaytestRun.Watch> watch) throws IOException {
        Files.createDirectories(dir);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(
                Math.max(1, Math.min(threads, spec.seeds().length)));
        try {
            List<java.util.concurrent.Future<Finished>> futures = new ArrayList<>();
            for (long seed : spec.seeds()) {
                futures.add(pool.submit(() -> {
                    String base = spec.name() + "-" + seed;
                    PlaytestRun run;
                    try {
                        run = PlaytestRun.play(spec, seed, biq,
                                PlaytestRun.snapshots(dir, base).then(watch.apply(seed)));
                    } catch (Unsatisfiable e) {
                        // Генератор не построил карту на этом seed (суше не вырасти, игрокам нет места): серия
                        // идёт дальше, вместо выжимки — причина.
                        String summary = "== " + spec.name() + " seed " + seed + ": " + SKIPPED + ", " + e.getMessage();
                        Files.writeString(dir.resolve(base + ".txt"), summary + System.lineSeparator(),
                                StandardCharsets.UTF_8);
                        return new Finished(seed, null, summary);
                    }
                    String summary = run.write(dir, base);
                    if (save) {
                        // Сохранение — как у прототипа: следующий ход уже начат, загрузка продолжит с него.
                        run.turnStarting();
                        run.save(dir.resolve(base + ".save"));
                    }
                    return new Finished(seed, run, summary);
                }));
            }
            List<Finished> finished = new ArrayList<>();
            for (java.util.concurrent.Future<Finished> future : futures) {
                try {
                    finished.add(future.get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted", e);
                } catch (java.util.concurrent.ExecutionException e) {
                    if (e.getCause() instanceof IOException io) {
                        throw io;
                    }
                    if (e.getCause() instanceof RuntimeException runtime) {
                        throw runtime;
                    }
                    throw new IllegalStateException(e.getCause());
                }
            }
            return finished;
        } finally {
            pool.shutdownNow();
        }
    }

    /** Сохранённая партия, которую доигрывает ИИ за всех; отчёт — рядом с сохранением. */
    private static void load(Path file, Civ3Ruleset biq) throws IOException {
        java.util.Map<String, String> change = new java.util.TreeMap<>();
        for (String key : PlaytestSpec.AFTER_LOAD) {
            String value = System.getProperty("s4x." + key);
            if (value != null) {
                change.put(key, value);
            }
        }
        PlaytestRun run = PlaytestRun.resume(file, biq, change);
        if (!run.loaded().missing().isEmpty()) {
            System.out.println("the save is older than the code; kept as in a new game: " + run.loaded().missing());
        }
        int from = run.turn();
        run.playOn();
        Path dir = file.toAbsolutePath().getParent();
        String base = file.getFileName().toString().replaceFirst("\\.save$", "") + "-ai-from" + from;
        System.out.println(run.write(dir, base));
        System.out.println("full data: " + dir.resolve(base + ".json"));
        System.exit(run.passed() ? 0 : 1);
    }

    /** ИИ на мире партии человека и сравнение двух партий. */
    private static void versus(Path file, Civ3Ruleset biq) throws IOException {
        JsonNode human = PlaytestRun.JSON.readTree(file.toFile());
        if (!human.has("human")) {
            System.err.println("Not a game played by a human: " + file);
            System.exit(2);
        }
        PlaytestSpec spec = PlaytestRun.JSON.treeToValue(human.get("specification"), PlaytestSpec.class)
                .with("seeds", human.get("seed").asText())
                .with("turns", String.valueOf(Math.max(1, human.get("turnsPlayed").asInt())))
                .with("settled", "off").with("claimed", "off");
        long seed = human.get("seed").asLong();
        PlaytestRun run = PlaytestRun.play(spec, seed, biq);
        Path dir = file.toAbsolutePath().getParent();
        String base = spec.name() + "-" + seed;
        run.write(dir, base + "-ai");
        String report = Compare.versus(human, run.result());
        Files.writeString(dir.resolve(base + "-versus.txt"), report, StandardCharsets.UTF_8);
        System.out.println(report);
        System.out.println("AI game: " + dir.resolve(base + "-ai.json"));
        System.exit(run.passed() ? 0 : 1);
    }
}
