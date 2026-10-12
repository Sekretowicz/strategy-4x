package dev.game4x.playtest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Запуск плейтеста: {@code ./playtest.cmd spec:ancient seeds:31,32 turns:300} или
 * {@code ./mvnw -q -pl playtest -am compile exec:java -Ds4x.spec=ancient}. Спека — имя файла из
 * {@code playtest/specs} или путь; остальные параметры ({@link PlaytestSpec#OVERRIDES}) подменяют её поля.
 * На каждый seed пишутся {@code <спека>-<seed>.json} (всё о партии), {@code .txt} (выжимка),
 * {@code .decisions.jsonl} (что построено и почему город взялся за это) и {@code .png} (карта в конце) в
 * {@code playtest/target/playtests} или в каталог {@code s4x.out}; выжимки печатаются. Код выхода 1, если
 * хоть одна партия не прошла критерии, упала или нарушила инварианты мира.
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
        boolean passed = true;
        for (long seed : spec.seeds()) {
            PlaytestRun run = PlaytestRun.play(spec, seed, biq);
            passed &= run.passed();
            String base = spec.name() + "-" + seed;
            Path json = dir.resolve(base + ".json");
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
            System.out.println(summary);
            System.out.println("full data: " + json);
            System.out.println("decisions: " + decisions + " (" + run.decisions().size() + " lines)");
            System.out.println("map: " + map);
            System.out.println();
        }
        System.exit(passed ? 0 : 1);
    }
}
