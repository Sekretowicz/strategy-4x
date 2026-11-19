package dev.game4x.playtest;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Короткая выжимка партии для чтения глазами и для контекста: вердикты и метрики на нескольких контрольных
 * ходах. Всё остальное — в JSON партии.
 */
final class Summary {

    /** Метрики таблицы: по строке на игрока и метрику, по столбцу на контрольный ход. */
    static final Metric[] TABLE = {Metric.CITIES, Metric.CITIZENS, Metric.WORKERS, Metric.RAW_PERCENT,
            Metric.UNITS, Metric.LUXURIES, Metric.STRATEGIC, Metric.TECHS, Metric.GOLD,
            Metric.UNITS_BUILT, Metric.UNITS_GONE, Metric.BARBARIAN_BATTLES, Metric.BARBARIAN_BATTLES_WON,
            Metric.PLAYER_BATTLES, Metric.PLAYER_BATTLES_WON, Metric.CITIES_TAKEN, Metric.CITIES_LOST,
            Metric.CORRUPTION, Metric.WASTE, Metric.ARMY_UNITS};
    private static final int COLUMNS = 8;

    private Summary() {
    }

    static String of(JsonNode result) {
        StringBuilder out = new StringBuilder();
        JsonNode biq = result.get("biq");
        out.append(String.format("== %s seed %d: %s after %d turns, %s%n", result.get("spec").asText(),
                result.get("seed").asLong(), result.get("end").asText(), result.get("turnsPlayed").asInt(),
                result.get("passed").asBoolean() ? "PASSED" : "FAILED"));
        out.append("commit: ").append(result.get("commit").asText()).append('\n');
        out.append(String.format("rules: %s sha256 %s... (%d unit types, %d techs, %d civs, %d buildings)%n",
                biq.get("file").asText(), biq.get("sha256").asText().substring(0, 12), biq.get("unitTypes").asInt(),
                biq.get("techs").asInt(), biq.get("civilizations").asInt(), biq.get("buildings").asInt()));
        if (!result.get("ruleOverrides").isEmpty()) {
            out.append("overrides: ").append(result.get("ruleOverrides")).append('\n');
        }
        for (JsonNode player : result.get("players")) {
            List<String> unique = new ArrayList<>();
            for (JsonNode unit : player.get("uniqueUnits")) {
                unique.add(String.format("%s %d.%d.%d", unit.get("id").asText(), unit.get("attack").asInt(),
                        unit.get("defense").asInt(), unit.get("moves").asInt()));
            }
            out.append(String.format("player %d: %s (%s), unique: %s%n", player.get("index").asInt(),
                    player.get("name").asText(), player.get("leader").asText(), String.join(", ", unique)));
        }
        if (result.has("human")) {
            out.append("played by a human: ").append(result.get("human").asText()).append('\n');
        }
        if (result.has("winner")) {
            out.append("winner: ").append(result.get("winner").asText()).append('\n');
        }
        if (result.has("crash")) {
            JsonNode crash = result.get("crash");
            out.append(String.format("CRASH on turn %d at %s: %s%n", crash.get("turn").asInt(),
                    crash.get("stage").asText(), crash.get("error").asText()));
        }
        JsonNode violations = result.get("violations");
        if (violations.get("count").asInt() > 0) {
            out.append(String.format("INVARIANTS BROKEN %d times, first: %s%n", violations.get("count").asInt(),
                    violations.get("first").get(0).asText()));
        }
        for (JsonNode criterion : result.get("criteria")) {
            String range = (criterion.has("min") ? ">= " + criterion.get("min").asInt() : "")
                    + (criterion.has("min") && criterion.has("max") ? " and " : "")
                    + (criterion.has("max") ? "<= " + criterion.get("max").asInt() : "");
            out.append(String.format("%s %s%s on turn %d %s: %s%n", criterion.get("pass").asBoolean() ? "pass" : "FAIL",
                    criterion.get("metric").asText(),
                    criterion.has("player") ? " [" + criterion.get("player").asText() + "]" : "",
                    criterion.get("turn").asInt(), range,
                    criterion.has("values") ? criterion.get("values").toString() : criterion.get("value").toString()));
        }
        JsonNode milestones = result.get("milestones");
        out.append(String.format("settling: last city on turn %d %s, land claimed %% on turn %s, free land at end"
                        + " %d of %d tiles%n", milestones.get("lastCityFounded").asInt(),
                milestones.get("lastCityFoundedBy"), milestones.get("landClaimedPercentOnTurn"),
                milestones.get("freeLandAtEnd").asInt(), milestones.get("landTiles").asInt()));
        out.append(String.format("left: %d camps, %d settlers, %d ruins%n", result.get("campsLeft").size(),
                result.get("settlersLeft").size(), result.get("ruins").size()));
        result.get("science").fields().forEachRemaining(player -> out.append(String.format(
                "science %s: %d techs learned, era %d, eras on turn %s%n", player.getKey(),
                player.getValue().get("learned").asInt(), player.getValue().get("era").asInt(),
                player.getValue().get("eraOnTurn"))));
        result.get("choices").fields().forEachRemaining(player -> out.append(Compare.choices(player.getKey(),
                player.getValue())));
        for (JsonNode event : result.get("events")) {
            if ("note".equals(event.get("type").asText())) {
                out.append(String.format("note on turn %d: %s%n", event.get("turn").asInt(), event.get("text").asText()));
            }
        }
        StringBuilder deals = new StringBuilder();
        result.get("series").fields().forEachRemaining(player -> {
            JsonNode trades = player.getValue().path(Metric.TRADES.key());
            if (trades.size() > 0 && trades.get(trades.size() - 1).asInt() > 0) {
                deals.append(String.format("%s%s %d (techs got %d, given %d)", deals.length() == 0 ? "deals: " : ", ",
                        player.getKey(), trades.get(trades.size() - 1).asInt(), last(player.getValue(), Metric.TECHS_GOT),
                        last(player.getValue(), Metric.TECHS_GIVEN)));
            }
        });
        if (deals.length() > 0) {
            out.append(deals).append('\n');
        }
        String human = result.path("human").asText("");
        for (JsonNode event : result.get("events")) {
            if (involves(event, human)) {
                out.append(trade(event));
            }
        }
        JsonNode turns = result.get("sampleTurns");
        int[] columns = columns(turns.size());
        out.append(String.format("%n%-32s", "turn"));
        for (int column : columns) {
            out.append(String.format("%7d", turns.get(column).asInt()));
        }
        out.append('\n');
        result.get("series").fields().forEachRemaining(player -> {
            for (Metric metric : TABLE) {
                row(out, player.getKey() + " " + metric.key(), player.getValue().get(metric.key()), columns);
            }
        });
        for (Metric.Global metric : Metric.Global.values()) {
            row(out, "world " + metric.key(), result.get("world").get(metric.key()), columns);
        }
        return out.toString();
    }

    /** Строка таблицы; метрика, которая всю партию была нулём, строки не получает. */
    /** Последнее значение ряда метрики игрока. */
    private static int last(JsonNode series, Metric metric) {
        JsonNode values = series.path(metric.key());
        return values.size() == 0 ? 0 : values.get(values.size() - 1).asInt();
    }

    /**
     * Торг человека: сделка с ним, предложение ИИ ему или его вопрос на столе (события {@code deal}, {@code proposal},
     * {@code offer}); без человека ({@code human} пуст) — ничего.
     */
    static boolean involves(JsonNode event, String human) {
        String type = event.get("type").asText();
        return !human.isEmpty() && (type.equals("proposal") || type.equals("offer")
                || type.equals("deal") && (human.equals(event.get("player").asText())
                || human.equals(event.get("with").asText())));
    }

    /** Строка о событии торга ({@code deal}, {@code proposal}, {@code offer}). */
    static String trade(JsonNode event) {
        List<String> items = new ArrayList<>();
        event.get("items").forEach(item -> items.add(item.asText()));
        String what = String.join(", ", items);
        int turn = event.get("turn").asInt();
        String player = event.get("player").asText();
        return switch (event.get("type").asText()) {
            case "deal" -> String.format("deal on turn %d, %s with %s: %s%n", turn, player, event.get("with").asText(), what);
            case "proposal" -> String.format("proposal on turn %d, %s to %s: %s%n", turn, player,
                    event.get("to").asText(), what);
            default -> {
                List<String> reply = new ArrayList<>();
                event.path("reply").forEach(item -> reply.add(item.asText()));
                yield String.format("offer on turn %d, %s asks %s to %s: %s -> %s%s%n", turn, player,
                        event.get("to").asText(), event.get("ask").asText(), what, event.get("answer").asText(),
                        reply.isEmpty() ? "" : ": " + String.join(", ", reply));
            }
        };
    }

    private static void row(StringBuilder out, String name, JsonNode values, int[] columns) {
        boolean any = false;
        for (JsonNode value : values) {
            any |= value.asInt() != 0;
        }
        if (!any) {
            return;
        }
        out.append(String.format("%-32s", name));
        for (int column : columns) {
            out.append(String.format("%7d", values.get(column).asInt()));
        }
        out.append('\n');
    }

    /** Номера замеров для столбцов: не больше {@link #COLUMNS}, равномерно, первый и последний — всегда. */
    private static int[] columns(int samples) {
        int count = Math.min(COLUMNS, samples);
        int[] columns = new int[count];
        for (int i = 0; i < count; i++) {
            columns[i] = count == 1 ? 0 : (int) Math.round(i * (samples - 1) / (double) (count - 1));
        }
        return columns;
    }
}
