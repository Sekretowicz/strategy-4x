package dev.game4x.playtest;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Выжимки по нескольким партиям одной спеки — чтобы вывод о правке делать по таблице в пару десятков строк,
 * а не читать N выжимок или два JSON. {@link #series} — разброс метрик по seed; {@link #diff} — что изменилось
 * между прогоном «до» и «после» (партии сопоставляются по seed); {@link #versus} — партия человека против партии
 * ИИ на том же seed. Работают на дереве {@link PlaytestRun#result()} и на том же дереве, прочитанном из файла.
 */
final class Compare {

    /** Сколько строк изменившихся метрик печатает {@link #diff}; остальные — одним числом. */
    static final int DIFF_ROWS = 25;
    /** До стольких seed в строке перечисляются значения каждого. */
    private static final int LIST_SEEDS = 10;
    /** Столбцов ходов в {@link #versus}. */
    private static final int VERSUS_COLUMNS = 8;

    private Compare() {
    }

    /** Разброс по seed: исходы партий и по строке на метрику таблицы выжимки (все игроки вместе) и на метрику мира — медиана, min..max на последнем замере. */
    static String series(List<JsonNode> results) {
        StringBuilder out = new StringBuilder();
        int passed = 0;
        List<String> ends = new ArrayList<>();
        for (JsonNode result : results) {
            passed += result.get("passed").asBoolean() ? 1 : 0;
            ends.add(result.get("seed").asLong() + ":" + result.get("turnsPlayed").asInt()
                    + (result.has("crash") ? " CRASH" : ""));
        }
        out.append(String.format("== %s, %d seeds: %d passed; seed:turns %s%n", results.get(0).get("spec").asText(),
                results.size(), passed, String.join(" ", ends)));
        for (JsonNode result : results) {
            for (JsonNode criterion : result.get("criteria")) {
                if (!criterion.get("pass").asBoolean()) {
                    out.append(String.format("FAIL seed %d: %s%n", result.get("seed").asLong(),
                            criterion.get("metric").asText()));
                }
            }
        }
        out.append(String.format("%-32s%7s%7s%7s", "last sample", "median", "min", "max"));
        out.append(results.size() <= LIST_SEEDS ? "   by seed\n" : "\n");
        // Игроки одной строкой на метрику: медиана и края — по всем игрокам всех партий, по seed — сумма игроков.
        Map<String, long[]> rows = finals(results);
        for (Metric metric : Summary.TABLE) {
            List<Long> all = new ArrayList<>();
            long[] sums = new long[results.size()];
            for (Map.Entry<String, long[]> row : rows.entrySet()) {
                if (!row.getKey().startsWith("world ") && row.getKey().endsWith(" " + metric.key())) {
                    for (int game = 0; game < sums.length; game++) {
                        all.add(row.getValue()[game]);
                        sums[game] += row.getValue()[game];
                    }
                }
            }
            if (metric.key().endsWith("_percent")) {
                int players = all.size() / Math.max(1, sums.length);
                for (int game = 0; game < sums.length; game++) {
                    sums[game] = Math.round(sums[game] / (double) Math.max(1, players));
                }
            }
            row(out, "player " + metric.key(), all.stream().mapToLong(Long::longValue).toArray(), sums);
        }
        for (Map.Entry<String, long[]> row : rows.entrySet()) {
            if (row.getKey().startsWith("world ")) {
                row(out, row.getKey(), row.getValue(), row.getValue());
            }
        }
        out.append("player rows: median, min and max over every player of every seed; by seed - sum of players (mean for percents)\n");
        return out.toString();
    }

    /**
     * Что изменилось между прогонами: по каждому общему seed — та же ли партия (отпечаток мира), с какого замера
     * разошлись ряды, сменились ли конец и вердикты; затем метрики последнего замера (игроки сложены), у которых
     * сдвинулась медиана по seed, — сначала те, где сдвиг велик против разброса между seed и согласован по seed.
     */
    static String diff(List<JsonNode> before, List<JsonNode> after) {
        Map<Long, JsonNode> old = new LinkedHashMap<>();
        for (JsonNode result : before) {
            old.put(result.get("seed").asLong(), result);
        }
        List<JsonNode> was = new ArrayList<>();
        List<JsonNode> now = new ArrayList<>();
        StringBuilder out = new StringBuilder();
        StringBuilder seeds = new StringBuilder();
        int same = 0;
        for (JsonNode result : after) {
            JsonNode prior = old.get(result.get("seed").asLong());
            if (prior == null) {
                continue;
            }
            was.add(prior);
            now.add(result);
            if (prior.get("fingerprint").asText().equals(result.get("fingerprint").asText())
                    && prior.get("turnsPlayed").asInt() == result.get("turnsPlayed").asInt()) {
                same++;
                continue;
            }
            seeds.append(String.format("seed %d: diverged by turn %s; %s %d turns -> %s %d turns; %s -> %s%n",
                    result.get("seed").asLong(), divergence(prior, result), prior.get("end").asText(),
                    prior.get("turnsPlayed").asInt(), result.get("end").asText(), result.get("turnsPlayed").asInt(),
                    verdict(prior), verdict(result)));
        }
        if (now.isEmpty()) {
            return "== diff: no common seeds\n";
        }
        out.append(String.format("== diff %s: %d common seeds, %d identical games (commit %s -> %s)%n",
                now.get(0).get("spec").asText(), now.size(), same, was.get(0).get("commit").asText(),
                now.get(0).get("commit").asText()));
        out.append(seeds);
        if (same == now.size()) {
            return out.toString();
        }
        Map<String, long[]> a = totals(was);
        Map<String, long[]> b = totals(now);
        List<String> rows = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        for (Map.Entry<String, long[]> row : b.entrySet()) {
            long[] prior = a.get(row.getKey());
            if (prior == null) {
                continue;
            }
            long[] next = row.getValue();
            long[] x = prior.clone();
            long[] y = next.clone();
            Arrays.sort(x);
            Arrays.sort(y);
            double from = medianValue(x);
            double to = medianValue(y);
            if (from == to) {
                continue;
            }
            int agree = 0;
            StringBuilder perSeed = new StringBuilder();
            for (int i = 0; i < prior.length; i++) {
                agree += Long.signum(next[i] - prior[i]) == (int) Math.signum(to - from) ? 1 : 0;
                if (prior.length <= LIST_SEEDS) {
                    perSeed.append(' ').append(prior[i]).append('>').append(next[i]);
                }
            }
            rows.add(String.format(Locale.ROOT, "%-32s%7s%7s%+8.0f%%%6s   %s", row.getKey(), median(x), median(y),
                    100 * (to - from) / Math.max(1, Math.abs(from)), agree + "/" + prior.length,
                    perSeed.toString().trim()));
            // Сдвиг против шума: разброс между seed и малые числа (1 -> 3) не должны всплывать наверх.
            double spread = ((x[x.length - 1] - x[0]) + (y[y.length - 1] - y[0])) / 2.0;
            scores.add(Math.abs(to - from) / (spread + 0.05 * Math.max(Math.abs(from), Math.abs(to)) + 1)
                    * agree / prior.length);
        }
        Integer[] order = new Integer[rows.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator.comparingDouble(i -> -scores.get(i)));
        out.append(String.format("%-32s%7s%7s%9s%6s   per seed%n", "last sample, median", "before", "after", "change",
                "same"));
        for (int i = 0; i < Math.min(DIFF_ROWS, order.length); i++) {
            out.append(rows.get(order[i])).append('\n');
        }
        if (order.length > DIFF_ROWS) {
            out.append(String.format("... %d more changed metrics%n", order.length - DIFF_ROWS));
        }
        if (order.length == 0) {
            out.append("medians of the last sample did not change\n");
        }
        out.append("players rows: sum over players (mean for percents); same - seeds that moved like the median;"
                + " sorted by shift against seed spread; per player - the JSON series\n");
        return out.toString();
    }

    /**
     * Партия человека против партии ИИ того же мира: метрики таблицы выжимки у игрока человека на общих ходах замера
     * («человек/ИИ»), вехи расселения, решения рядом с выбором ИИ, города человека с оценкой места и комментарии.
     */
    static String versus(JsonNode human, JsonNode ai) {
        StringBuilder out = new StringBuilder();
        String player = human.get("human").asText();
        out.append(String.format("== versus %s seed %d: human %s %d turns (commit %s) vs AI %d turns (commit %s)%n",
                human.get("spec").asText(), human.get("seed").asLong(), player, human.get("turnsPlayed").asInt(),
                human.get("commit").asText(), ai.get("turnsPlayed").asInt(), ai.get("commit").asText()));
        if (human.get("seed").asLong() != ai.get("seed").asLong()) {
            out.append("WARNING: different seeds, different worlds\n");
        } else if (human.get("fingerprint").asText().equals(ai.get("fingerprint").asText())) {
            out.append("the same game: the worlds are identical at the end\n");
        }
        List<Integer> turns = new ArrayList<>();
        List<int[]> at = new ArrayList<>();
        JsonNode aiTurns = ai.get("sampleTurns");
        JsonNode humanTurns = human.get("sampleTurns");
        for (int a = 0; a < aiTurns.size(); a++) {
            for (int h = 0; h < humanTurns.size(); h++) {
                if (humanTurns.get(h).asInt() == aiTurns.get(a).asInt()) {
                    turns.add(aiTurns.get(a).asInt());
                    at.add(new int[] {h, a});
                }
            }
        }
        int count = Math.min(VERSUS_COLUMNS, turns.size());
        int[] columns = new int[count];
        for (int i = 0; i < count; i++) {
            columns[i] = count == 1 ? 0 : (int) Math.round(i * (turns.size() - 1) / (double) (count - 1));
        }
        out.append(String.format("%-20s", "turn (human/ai)"));
        for (int column : columns) {
            out.append(String.format("%10d", turns.get(column)));
        }
        out.append('\n');
        JsonNode humanSeries = human.get("series").get(player);
        JsonNode aiSeries = ai.get("series").path(player);
        for (Metric metric : Summary.TABLE) {
            JsonNode h = humanSeries.get(metric.key());
            JsonNode a = aiSeries.path(metric.key());
            boolean any = false;
            StringBuilder row = new StringBuilder(String.format("%-20s", metric.key()));
            for (int column : columns) {
                int hv = h.path(at.get(column)[0]).asInt();
                int av = a.path(at.get(column)[1]).asInt();
                any |= hv != 0 || av != 0;
                row.append(String.format("%10s", hv + "/" + av));
            }
            if (any) {
                out.append(row).append('\n');
            }
        }
        JsonNode hm = human.get("milestones");
        JsonNode am = ai.get("milestones");
        out.append(String.format("last city: human turn %d, AI turn %d; land claimed %% on turn: human %s, AI %s%n",
                hm.get("lastCityFoundedBy").path(player).asInt(), am.get("lastCityFoundedBy").path(player).asInt(),
                hm.get("landClaimedPercentOnTurn"), am.get("landClaimedPercentOnTurn")));
        out.append(choices("human", human.get("choices").get(player)));
        out.append(choices("AI", ai.get("choices").path(player)));
        out.append("human cities (site score now; rank by AI's measure, score minus the walk, among sites the settler"
                + " could reach on its first turn; the site AI offered it then):\n");
        for (JsonNode event : human.get("events")) {
            if (!"city_founded".equals(event.get("type").asText()) || !player.equals(event.get("player").asText())) {
                continue;
            }
            out.append(String.format("  turn %3d %-14s %3d,%-3d", event.get("turn").asInt(), event.get("city").asText(),
                    event.get("x").asInt(), event.get("y").asInt()));
            if (event.has("siteScore")) {
                out.append(String.format(" score %4d", event.get("siteScore").asInt()));
            }
            if (event.has("siteRank")) {
                out.append(String.format(" rank %d/%d", event.get("siteRank").asInt(), event.get("sitesInReach").asInt()));
            }
            if (event.has("aiSiteX")) {
                out.append(String.format("; AI on turn %d: %d,%d %s, %d away", event.get("settlerTurn").asInt(),
                        event.get("aiSiteX").asInt(), event.get("aiSiteY").asInt(), event.has("aiSiteScore")
                                ? "score " + event.get("aiSiteScore").asInt() : "taken since",
                        event.get("aiSiteDistance").asInt()));
            } else if (event.has("aiSite")) {
                out.append("; AI: no site");
            }
            out.append('\n');
        }
        boolean notes = false;
        for (JsonNode event : human.get("events")) {
            if ("note".equals(event.get("type").asText())) {
                if (!notes) {
                    out.append("notes:\n");
                    notes = true;
                }
                out.append(String.format("  turn %3d: %s%n", event.get("turn").asInt(), event.get("text").asText()));
            }
        }
        boolean trades = false;
        for (JsonNode event : human.get("events")) {
            if (Summary.involves(event, player)) {
                out.append(trades ? "" : "trades:\n").append("  ").append(Summary.trade(event));
                trades = true;
            }
        }
        return out.toString();
    }

    /** Строка решений игрока рядом с выбором ИИ (раздел {@code choices} отчёта). */
    static String choices(String who, JsonNode choices) {
        if (choices.isMissingNode()) {
            return who + " choices: no such player\n";
        }
        String line = String.format("%s choices: production %d (AI's top pick %d, median rank %d, unranked %d);"
                        + " cities %d (%d at AI's site, site score %d%% of AI's)", who,
                choices.get("production").asInt(), choices.get("productionTopPick").asInt(),
                choices.get("productionMedianRank").asInt(), choices.get("productionUnranked").asInt(),
                choices.get("citiesFounded").asInt(), choices.get("sitesAsAi").asInt(),
                choices.get("siteScorePercentOfAi").asInt());
        if (choices.has("work")) {
            line += String.format("; workers %d (%d as AI)", choices.get("work").asInt(), choices.get("workAsAi").asInt());
        }
        return line + "\n";
    }

    /** Строка разброса; метрика, которая во всех партиях была нулём, строки не получает. */
    private static void row(StringBuilder out, String name, long[] values, long[] bySeed) {
        if (values.length == 0 || Arrays.stream(values).allMatch(value -> value == 0)) {
            return;
        }
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        out.append(String.format("%-32s%7s%7d%7d", name, median(sorted), sorted[0], sorted[sorted.length - 1]));
        if (bySeed.length <= LIST_SEEDS) {
            out.append("   ");
            for (long value : bySeed) {
                out.append(' ').append(value);
            }
        }
        out.append('\n');
    }

    /** Последний замер, игроки сложены: «players метрика» (у процентов — среднее) и «world метрика» → по числу на партию. */
    private static Map<String, long[]> totals(List<JsonNode> results) {
        Map<String, long[]> rows = new LinkedHashMap<>();
        Map<String, Integer> players = new LinkedHashMap<>();
        for (Map.Entry<String, long[]> row : finals(results).entrySet()) {
            String key = row.getKey();
            String total = key.startsWith("world ") ? key : "players " + key.substring(key.indexOf(' ') + 1);
            long[] sum = rows.computeIfAbsent(total, k -> new long[results.size()]);
            for (int game = 0; game < sum.length; game++) {
                sum[game] += row.getValue()[game];
            }
            players.merge(total, 1, Integer::sum);
        }
        rows.forEach((key, sum) -> {
            if (key.endsWith("_percent")) {
                for (int game = 0; game < sum.length; game++) {
                    sum[game] = Math.round(sum[game] / (double) players.get(key));
                }
            }
        });
        return rows;
    }

    /** Значения последнего замера: «игрок метрика» и «world метрика» → по числу на партию, в порядке партий. */
    private static Map<String, long[]> finals(List<JsonNode> results) {
        Map<String, long[]> rows = new LinkedHashMap<>();
        for (int game = 0; game < results.size(); game++) {
            JsonNode result = results.get(game);
            int g = game;
            result.get("series").fields().forEachRemaining(player -> player.getValue().fields().forEachRemaining(
                    metric -> put(rows, player.getKey() + " " + metric.getKey(), results.size(), g, metric.getValue())));
            result.get("world").fields().forEachRemaining(
                    metric -> put(rows, "world " + metric.getKey(), results.size(), g, metric.getValue()));
        }
        return rows;
    }

    private static void put(Map<String, long[]> rows, String key, int games, int game, JsonNode values) {
        if (values.isArray() && !values.isEmpty()) {
            rows.computeIfAbsent(key, k -> new long[games])[game] = values.get(values.size() - 1).asLong();
        }
    }

    /** Первый замер, на котором разошёлся хоть один ряд; «end», если ряды совпали до конца общей части. */
    private static String divergence(JsonNode before, JsonNode after) {
        JsonNode turns = after.get("sampleTurns");
        int samples = Math.min(before.get("sampleTurns").size(), turns.size());
        for (int sample = 0; sample < samples; sample++) {
            if (differs(before.get("series"), after.get("series"), sample, true)
                    || differs(before.get("world"), after.get("world"), sample, false)) {
                return String.valueOf(turns.get(sample).asInt());
            }
        }
        return "end";
    }

    private static boolean differs(JsonNode before, JsonNode after, int sample, boolean nested) {
        var fields = after.fields();
        while (fields.hasNext()) {
            var field = fields.next();
            JsonNode prior = before.get(field.getKey());
            if (prior == null) {
                return true;
            }
            if (nested ? differs(prior, field.getValue(), sample, false)
                    : !prior.path(sample).equals(field.getValue().path(sample))) {
                return true;
            }
        }
        return false;
    }

    private static String verdict(JsonNode result) {
        return result.has("crash") ? "CRASH" : result.get("passed").asBoolean() ? "passed" : "FAILED";
    }

    private static double medianValue(long[] sorted) {
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0;
    }

    private static String median(long[] sorted) {
        double value = medianValue(sorted);
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }
}
