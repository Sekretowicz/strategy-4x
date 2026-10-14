package dev.game4x.playtest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Разброс по seed и сравнение прогонов — на маленьких деревьях отчёта, без партий. */
class CompareTest {

    private static JsonNode result(long seed, String fingerprint, boolean passed, int[] cities, int[] camps) {
        ObjectNode result = PlaytestRun.JSON.createObjectNode();
        result.put("spec", "smoke").put("seed", seed).put("commit", "abc").put("end", "turn limit")
                .put("turnsPlayed", 20).put("fingerprint", fingerprint).put("passed", passed);
        result.putArray("criteria");
        result.putArray("sampleTurns").add(0).add(10).add(20);
        ObjectNode series = result.putObject("series");
        series.putObject("rome").putArray("cities").add(cities[0]).add(cities[1]).add(cities[2]);
        series.putObject("greece").putArray("cities").add(0).add(1).add(1);
        result.putObject("world").putArray("camps").add(camps[0]).add(camps[1]).add(camps[2]);
        return result;
    }

    @Test
    void seriesFoldsPlayersAndListsEverySeed() {
        String series = Compare.series(List.of(result(1, "a", true, new int[] {0, 1, 3}, new int[] {0, 2, 4}),
                result(2, "b", false, new int[] {0, 1, 5}, new int[] {0, 1, 2})));

        assertThat(series).contains("2 seeds: 1 passed");
        // Игроки обеих партий: 3, 1, 5, 1 — медиана 2; по seed — сумма игроков.
        assertThat(series).containsPattern("player cities\\s+2\\s+1\\s+5\\s+4 6");
        assertThat(series).containsPattern("world camps\\s+3\\s+2\\s+4\\s+4 2");
    }

    @Test
    void identicalGamesAreReportedAsSuch() {
        List<JsonNode> runs = List.of(result(1, "a", true, new int[] {0, 1, 3}, new int[] {0, 2, 4}));

        assertThat(Compare.diff(runs, runs)).contains("1 identical games").doesNotContain("last sample");
    }

    @Test
    void diffShowsWhereGamesDivergedAndWhatMoved() {
        List<JsonNode> before = List.of(result(1, "a", true, new int[] {0, 1, 3}, new int[] {0, 2, 4}),
                result(2, "b", true, new int[] {0, 1, 3}, new int[] {0, 2, 4}));
        List<JsonNode> after = List.of(result(1, "c", true, new int[] {0, 2, 6}, new int[] {0, 2, 4}),
                result(2, "d", false, new int[] {0, 1, 7}, new int[] {0, 2, 4}), result(3, "e", true,
                        new int[] {0, 0, 0}, new int[] {0, 0, 0}));

        String diff = Compare.diff(before, after);

        assertThat(diff).contains("2 common seeds, 0 identical games");
        assertThat(diff).contains("seed 1: diverged by turn 10").contains("seed 2: diverged by turn 20")
                .contains("passed -> FAILED");
        // Города сложены по игрокам: 4 -> 7 и 4 -> 8, оба seed вверх; лагеря не сдвинулись и строки не получают.
        assertThat(diff).containsPattern("players cities\\s+4\\s+7.5\\s+\\+88%\\s+2/2\\s+4>7 4>8");
        assertThat(diff).doesNotContain("world camps");
    }
}
