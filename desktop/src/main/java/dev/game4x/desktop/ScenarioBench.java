package dev.game4x.desktop;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Сценарий как бенчмарк ИИ: серия партий {@link ScenarioTrace} с разными seed боя и сводка по державам — по строке на
 * метрику, у каждой державы медиана и разброс по seed. Сценарий с картой один и тот же, меняются только кубики, поэтому
 * разброс — это шум, а сдвиг медианы после правки ИИ — её действие.
 *
 * <p>Параметры (к {@code -Dt.biq}, {@code -Dt.turns} и прочим {@link ScenarioTrace}): {@code -Dt.seeds=1-5} или
 * {@code 1,2,7}; {@code -Dt.out=каталог} (по умолчанию {@code desktop/target/scenarios}); {@code -Dt.compare=каталог} —
 * сравнить с серией, лежащей там (прогон «до правки» писать вне {@code target}). В каталог пишутся отчёт каждой партии
 * {@code <имя>-<seed>.txt}, сводка {@code <имя>-series.txt}, сырые числа {@code <имя>-series.tsv} (их читает
 * сравнение) и, если сравнивали, {@code <имя>-diff.txt}.
 */
final class ScenarioBench {

    private static final String DEFAULT_OUT = "desktop/target/scenarios";
    /** Сколько сдвинувшихся метрик показывает сравнение: самые заметные против разброса. */
    private static final int MAX_DIFF_ROWS = 25;

    /** Серия одного сценария: итоги партий по seed. */
    private record Series(List<Long> seeds, List<String> winners, List<Long> prints, List<String> civs,
                          Map<String, Map<String, int[]>> values) {
    }

    private ScenarioBench() {
    }

    static void run(Path file) {
        long[] seeds = seeds(System.getProperty("t.seeds"));
        Path dir = Path.of(System.getProperty("t.out", DEFAULT_OUT));
        String name = name(file);
        // Ход прохода и вывод военного журнала — только в отчёт партии, не в сводку.
        if (System.getProperty("t.report") == null) {
            System.setProperty("t.report", "1000000");
        }
        List<ScenarioTrace.Outcome> outcomes = new ArrayList<>();
        try {
            Files.createDirectories(dir);
            for (long seed : seeds) {
                Path report = dir.resolve(name + "-" + seed + ".txt");
                ScenarioTrace.Outcome outcome;
                try (PrintStream out = new PrintStream(Files.newOutputStream(report), false, StandardCharsets.UTF_8)) {
                    outcome = ScenarioTrace.play(file, seed, out);
                }
                outcomes.add(outcome);
                System.out.println(line(seed, outcome));
            }
            Series series = series(seeds, outcomes);
            String summary = summary(name, series);
            System.out.print(summary);
            Files.writeString(dir.resolve(name + "-series.txt"), summary, StandardCharsets.UTF_8);
            Files.writeString(dir.resolve(name + "-series.tsv"), tsv(series), StandardCharsets.UTF_8);
            String compare = System.getProperty("t.compare");
            if (compare != null) {
                Path before = Path.of(compare).resolve(name + "-series.tsv");
                String diff = diff(read(before), series);
                System.out.print(diff);
                Files.writeString(dir.resolve(name + "-diff.txt"), diff, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@code 1-5} или {@code 1,2,7}; можно вперемешку: {@code 1-3,9}. */
    static long[] seeds(String text) {
        List<Long> result = new ArrayList<>();
        for (String part : text.split(",")) {
            String[] range = part.trim().split("-");
            long from = Long.parseLong(range[0].trim());
            long to = range.length > 1 ? Long.parseLong(range[1].trim()) : from;
            for (long seed = from; seed <= to; seed++) {
                result.add(seed);
            }
        }
        return result.stream().mapToLong(Long::longValue).toArray();
    }

    /** Имя файлов: имя сценария без расширения, строчными, пробелы — дефисы. */
    static String name(Path file) {
        String base = file.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        return base.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "-");
    }

    private static String line(long seed, ScenarioTrace.Outcome outcome) {
        StringBuilder points = new StringBuilder();
        int[] values = outcome.metrics().get("points");
        int[] cities = outcome.metrics().get("cities");
        for (int player = 0; player < outcome.civs().size(); player++) {
            points.append(String.format(" %s %d/%d", outcome.civs().get(player), cities[player], values[player]));
        }
        return String.format("seed %d: %s wins (%s) on turn %d | cities/points:%s | fingerprint %016x", seed,
                outcome.winner(), outcome.victory(), outcome.turn(), points, outcome.fingerprint());
    }

    private static Series series(long[] seeds, List<ScenarioTrace.Outcome> outcomes) {
        List<Long> seedList = new ArrayList<>();
        List<String> winners = new ArrayList<>();
        List<Long> prints = new ArrayList<>();
        List<String> civs = outcomes.get(0).civs();
        Map<String, Map<String, int[]>> values = new LinkedHashMap<>();
        for (int i = 0; i < outcomes.size(); i++) {
            ScenarioTrace.Outcome outcome = outcomes.get(i);
            seedList.add(seeds[i]);
            winners.add(outcome.winner());
            prints.add(outcome.fingerprint());
            for (Map.Entry<String, int[]> metric : outcome.metrics().entrySet()) {
                Map<String, int[]> byCiv = values.computeIfAbsent(metric.getKey(), k -> new LinkedHashMap<>());
                for (int player = 0; player < civs.size(); player++) {
                    byCiv.computeIfAbsent(civs.get(player), k -> new int[outcomes.size()])[i] = metric.getValue()[player];
                }
            }
        }
        return new Series(seedList, winners, prints, civs, values);
    }

    private static String summary(String name, Series series) {
        StringBuilder text = new StringBuilder();
        Map<String, Integer> wins = new TreeMap<>();
        for (String winner : series.winners()) {
            wins.merge(winner, 1, Integer::sum);
        }
        text.append(String.format("%n=== %s: %d seeds %s | winners %s%n", name, series.seeds().size(), series.seeds(),
                wins));
        text.append(String.format("%-18s", "median [min-max]"));
        for (String civ : series.civs()) {
            text.append(String.format(" %18s", civ));
        }
        text.append('\n');
        for (Map.Entry<String, Map<String, int[]>> metric : series.values().entrySet()) {
            text.append(String.format("%-18s", metric.getKey()));
            for (String civ : series.civs()) {
                int[] values = metric.getValue().get(civ);
                text.append(String.format(" %18s", fmt(median(values)) + " [" + min(values) + "-" + max(values) + "]"));
            }
            text.append('\n');
        }
        return text.toString();
    }

    // ---- Сырые числа: строка «seed» на партию, дальше «метрика, держава, числа по seed».

    private static String tsv(Series series) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < series.seeds().size(); i++) {
            text.append(String.format("seed\t%d\t%s\t%016x%n", series.seeds().get(i), series.winners().get(i),
                    series.prints().get(i)));
        }
        for (Map.Entry<String, Map<String, int[]>> metric : series.values().entrySet()) {
            for (Map.Entry<String, int[]> civ : metric.getValue().entrySet()) {
                text.append(metric.getKey()).append('\t').append(civ.getKey());
                for (int value : civ.getValue()) {
                    text.append('\t').append(value);
                }
                text.append('\n');
            }
        }
        return text.toString();
    }

    private static Series read(Path file) throws IOException {
        List<Long> seeds = new ArrayList<>();
        List<String> winners = new ArrayList<>();
        List<Long> prints = new ArrayList<>();
        List<String> civs = new ArrayList<>();
        Map<String, Map<String, int[]>> values = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String[] cells = line.split("\t");
            if (cells[0].equals("seed")) {
                seeds.add(Long.parseLong(cells[1]));
                winners.add(cells[2]);
                prints.add(Long.parseUnsignedLong(cells[3], 16));
                continue;
            }
            int[] numbers = new int[cells.length - 2];
            for (int i = 0; i < numbers.length; i++) {
                numbers[i] = Integer.parseInt(cells[i + 2]);
            }
            values.computeIfAbsent(cells[0], k -> new LinkedHashMap<>()).put(cells[1], numbers);
            if (!civs.contains(cells[1])) {
                civs.add(cells[1]);
            }
        }
        return new Series(seeds, winners, prints, civs, values);
    }

    // ---- Сравнение «до и после»

    private static String diff(Series before, Series after) {
        StringBuilder text = new StringBuilder();
        text.append(String.format("%n=== compare with the earlier series%n"));
        for (int i = 0; i < after.seeds().size(); i++) {
            long seed = after.seeds().get(i);
            int old = before.seeds().indexOf(seed);
            if (old < 0) {
                text.append(String.format("seed %d: not in the earlier series%n", seed));
                continue;
            }
            boolean same = before.prints().get(old).equals(after.prints().get(i));
            text.append(String.format("seed %d: %s; winner %s -> %s%n", seed, same ? "the same game" : "differs",
                    before.winners().get(old), after.winners().get(i)));
        }
        // Метрики, у которых сдвинулась медиана, — сначала те, где сдвиг больше разброса до правки.
        List<String[]> rows = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        for (Map.Entry<String, Map<String, int[]>> metric : after.values().entrySet()) {
            Map<String, int[]> old = before.values().get(metric.getKey());
            for (Map.Entry<String, int[]> civ : metric.getValue().entrySet()) {
                int[] was = old == null ? null : old.get(civ.getKey());
                if (was == null || was.length == 0) {
                    continue;
                }
                int[] now = civ.getValue();
                double shift = median(now) - median(was);
                if (shift == 0) {
                    continue;
                }
                int spread = Math.max(1, max(was) - min(was));
                rows.add(new String[] {metric.getKey(), civ.getKey(), fmt(median(was)), fmt(median(now)),
                        (shift > 0 ? "+" : "") + fmt(shift), String.format("%.1f", Math.abs(shift) / spread),
                        min(was) + "-" + max(was), min(now) + "-" + max(now)});
                weights.add(Math.abs(shift) / spread);
            }
        }
        Integer[] order = new Integer[rows.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Double.compare(weights.get(b), weights.get(a)));
        text.append(String.format("%-18s %-16s %9s %9s %9s %7s %12s %12s%n", "metric", "civ", "before", "after",
                "shift", "/spread", "range before", "range after"));
        for (int i = 0; i < Math.min(MAX_DIFF_ROWS, order.length); i++) {
            text.append(String.format("%-18s %-16s %9s %9s %9s %7s %12s %12s%n", (Object[]) rows.get(order[i])));
        }
        if (order.length > MAX_DIFF_ROWS) {
            text.append(String.format("... and %d smaller shifts%n", order.length - MAX_DIFF_ROWS));
        }
        return text.toString();
    }

    private static String fmt(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format("%.1f", value);
    }

    private static double median(int[] values) {
        int[] sorted = values.clone();
        Arrays.sort(sorted);
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0;
    }

    private static int min(int[] values) {
        return Arrays.stream(values).min().orElse(0);
    }

    private static int max(int[] values) {
        return Arrays.stream(values).max().orElse(0);
    }
}
