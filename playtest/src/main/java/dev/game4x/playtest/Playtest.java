package dev.game4x.playtest;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Запуск плейтеста: {@code ./playtest.cmd spec:ancient seeds:31,32 turns:300} или
 * {@code ./mvnw -q -pl playtest -am compile exec:java -Ds4x.spec=ancient}. Спека — имя файла из
 * {@code playtest/specs} или путь; остальные параметры ({@link PlaytestSpec#OVERRIDES}) подменяют её поля.
 * На каждый seed пишутся {@code <спека>-<seed>.json} (всё о партии), {@code .txt} (выжимка),
 * {@code .decisions.jsonl} (что построено и почему город взялся за это) и {@code .png} (карта в конце) в
 * {@code playtest/target/playtests} или в каталог {@code s4x.out}; выжимки печатаются. Код выхода 1, если
 * хоть одна партия не прошла критерии, упала или нарушила инварианты мира.
 * <p>
 * Несколько seed: на экран — первая строка выжимки каждой партии и её провалы, затем разброс метрик по seed
 * ({@code <спека>-series.txt}). {@code s4x.compare=каталог} — сравнить с прогоном «до» из этого каталога
 * ({@code <спека>-diff.txt}); {@code s4x.play=off} — не играть, а взять готовые JSON из каталога вывода.
 */
public final class Playtest {

    private Playtest() {
    }

    public static void main(String[] args) throws IOException {
        // Правила грузятся первыми: без файла правил плейтест не начинается вовсе.
        BiqRules biq = BiqRules.conquests();
        Path root = biq.file().getParent().getParent();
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
        boolean passed = true;
        boolean several = spec.seeds().length > 1;
        List<JsonNode> results = new ArrayList<>();
        for (long seed : spec.seeds()) {
            String base = spec.name() + "-" + seed;
            Path json = dir.resolve(base + ".json");
            if (!play) {
                if (!Files.isRegularFile(json)) {
                    System.err.println("No result to compare: " + json);
                    System.exit(2);
                }
                JsonNode result = PlaytestRun.JSON.readTree(json.toFile());
                passed &= result.get("passed").asBoolean();
                results.add(result);
                continue;
            }
            PlaytestRun run = PlaytestRun.play(spec, seed, biq);
            passed &= run.passed();
            results.add(run.result());
            PlaytestRun.JSON.writerWithDefaultPrettyPrinter().writeValue(json.toFile(), run.result());
            String summary = Summary.of(run.result());
            Files.writeString(dir.resolve(base + ".txt"), summary, StandardCharsets.UTF_8);
            // Журнал решений — по строке JSON на запись: его ищут grep'ом по городу, игроку или ходу.
            StringBuilder lines = new StringBuilder();
            for (Map<String, Object> decision : run.decisions()) {
                lines.append(PlaytestRun.JSON.writeValueAsString(decision)).append('\n');
            }
            Path decisions = dir.resolve(base + ".decisions.jsonl");
            Files.writeString(decisions, lines, StandardCharsets.UTF_8);
            Path map = dir.resolve(base + ".png");
            MapImage.write(run.world(), map);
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
}
