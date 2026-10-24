package dev.game4x.playtest;

import com.fasterxml.jackson.databind.JsonNode;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.mapgen.MapGenerator;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Короткая партия на правилах из файла: играется, повторяется, отчёт полон; чужие данные в мир не проходят. */
class PlaytestRunTest {

    private final BiqRules biq = BiqRules.conquests();

    private static PlaytestSpec spec(List<String> civs, List<String> startUnits, List<PlaytestSpec.Criterion> criteria) {
        return new PlaytestSpec("smoke", new long[] {7}, 60, civs, startUnits, 30, 10, 150, true, false, null, null, null,
                criteria);
    }

    @Test
    void shortGamePlaysAndReportsWhereItsDataCameFrom() {
        PlaytestSpec spec = spec(List.of("Rome", "Greece"), List.of("Settler", "Worker", "Warrior"),
                List.of(new PlaytestSpec.Criterion("cities", "*", null, 1, null),
                        new PlaytestSpec.Criterion("world.violations", null, null, null, 0)));
        PlaytestRun run = PlaytestRun.play(spec, 7, biq);
        JsonNode result = run.result();

        assertThat(run.passed()).as(Summary.of(result)).isTrue();
        assertThat(result.get("biq").get("sha256").asText()).isEqualTo(BiqRules.SHA256);
        assertThat(result.get("biq").get("verified").asBoolean()).isTrue();
        assertThat(result.get("players").get(0).get("civ").asText()).isEqualTo("rome");
        assertThat(result.get("players").get(0).get("uniqueUnits").get(0).get("id").asText()).isEqualTo("legionary");
        assertThat(result.get("turnsPlayed").asInt()).isEqualTo(30);
        assertThat(result.get("sampleTurns")).extracting(JsonNode::asInt).containsExactly(0, 10, 20, 30);
        JsonNode rome = result.get("series").get("rome");
        for (Metric metric : Metric.values()) {
            assertThat(rome.get(metric.key())).as(metric.key()).hasSize(4);
        }
        assertThat(rome.get("units").get(0).asInt()).isEqualTo(3);
        assertThat(rome.get("units_built").get(0).asInt()).isZero();
        // Сверка жителей идёт после каждого хода ИИ: к концу партии сверки есть, «хуже» — не больше, чем сверок.
        assertThat(rome.get("oracle_checks").get(3).asInt()).isPositive();
        assertThat(rome.get("oracle_worse").get(3).asInt()).isBetween(0, rome.get("oracle_checks").get(3).asInt());
        assertThat(result.get("unitsByType").get("rome").has("settler")).isTrue();
        assertThat(result.get("cities")).isNotEmpty();
        assertThat(result.get("events")).isNotEmpty();
        assertThat(Summary.of(result)).contains("biq/conquests.biq").contains("PASSED");
    }

    @Test
    void sameSeedGivesTheSameGame() {
        PlaytestSpec spec = spec(List.of("Rome", "Greece"), List.of("Settler", "Worker"), List.of());
        JsonNode first = PlaytestRun.play(spec, 7, biq).result();
        JsonNode second = PlaytestRun.play(spec, 7, biq).result();
        assertThat(second.get("fingerprint")).isEqualTo(first.get("fingerprint"));
        assertThat(second.get("series")).isEqualTo(first.get("series"));
    }

    /** Один игрок без варваров: партия идёт, а журнал решений объясняет каждый выбор производства. */
    @Test
    void singlePlayerGameExplainsItsProduction() {
        PlaytestSpec spec = new PlaytestSpec("alone", new long[] {1}, 50, List.of("Rome"), List.of("Settler", "Worker"),
                40, 10, 0, false, false, null, null, null, List.of());
        PlaytestRun run = PlaytestRun.play(spec, 1, biq);
        JsonNode result = run.result();

        assertThat(run.passed()).as(Summary.of(result)).isTrue();
        assertThat(result.get("barbarians").get("active").asBoolean()).isFalse();
        assertThat(result.get("milestones").get("lastCityFounded").asInt()).isPositive();
        assertThat(result.get("world").get("free_land").get(0).asInt())
                .isEqualTo(result.get("world").get("land").get(0).asInt());
        assertThat(result.get("cities").get(0).get("series").get("population")).hasSize(5);
        assertThat(run.decisions()).anySatisfy(decision -> {
            assertThat(decision.get("kind")).isEqualTo("production");
            assertThat(decision).containsKeys("city", "why", "alternatives", "turns");
        });
        assertThat(run.decisions()).anySatisfy(decision -> assertThat(decision.get("kind")).isEqualTo("built"));
        // Что построено по журналу, то и в счётчиках.
        long built = run.decisions().stream().filter(decision -> decision.get("kind").equals("built")
                && decision.containsKey("unit")).count();
        JsonNode series = result.get("series").get("rome").get("units_built");
        assertThat(series.get(series.size() - 1).asLong()).isEqualTo(built);
    }

    @Test
    void failedCriterionFailsTheRun() {
        PlaytestSpec spec = spec(List.of("Rome", "Greece"), List.of("Settler"),
                List.of(new PlaytestSpec.Criterion("cities", "Rome", 10, 50, null)));
        PlaytestRun run = PlaytestRun.play(spec, 7, biq);
        assertThat(run.passed()).isFalse();
        assertThat(run.result().get("criteria").get(0).get("pass").asBoolean()).isFalse();
    }

    @Test
    void specNamingWhatTheFileLacksDoesNotStart() {
        assertThatThrownBy(() -> PlaytestRun.play(spec(List.of("Rome", "Atlantis"), List.of("Settler"), List.of()),
                7, biq)).isInstanceOf(BiqRules.UnknownName.class);
        assertThatThrownBy(() -> PlaytestRun.play(spec(List.of("Rome", "Greece"), List.of("Mech Warrior"), List.of()),
                7, biq)).isInstanceOf(BiqRules.UnknownName.class);
        assertThatThrownBy(() -> PlaytestRun.play(spec(List.of("Rome", "Greece"), List.of("Settler"),
                List.of(new PlaytestSpec.Criterion("happiness_index", null, null, 1, null))), 7, biq))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("happiness_index");
    }

    /** Мир с цивилизацией не из файла (пусть и с тем же именем) проверку не проходит. */
    @Test
    void worldWithForeignDataIsRejected() {
        WorldMap map = MapGenerator.generate(new DiamondGrid(40, 40, true, false),
                MapGenParams.builder(1).players(2).build(), biq.terrains(), biq.resources(), false);
        GameRules rules = biq.rules();
        CivDef rome = biq.civ("Rome");
        List<CivDef> civs = new ArrayList<>(List.of(rome, biq.civ("Greece")));
        new World(map, rules, biq.units(), biq.techs(), civs, biq.buildings());
        biq.verify(new World(map, rules, biq.units(), biq.techs(), civs, biq.buildings()), rules);

        civs.set(0, copy(rome));
        World forged = new World(map, rules, biq.units(), biq.techs(), civs, biq.buildings());
        assertThatThrownBy(() -> biq.verify(forged, rules)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not from");

        World shortList = new World(map, rules, biq.units().subList(0, 5), biq.techs(),
                List.of(rome, biq.civ("Greece")), biq.buildings());
        assertThatThrownBy(() -> biq.verify(shortList, rules)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unit types");
    }

    /** Двойник цивилизации: равен по содержимому, но не взят из файла. */
    private static CivDef copy(CivDef civ) {
        try {
            Object[] parts = new Object[CivDef.class.getRecordComponents().length];
            Class<?>[] types = new Class<?>[parts.length];
            for (int i = 0; i < parts.length; i++) {
                parts[i] = CivDef.class.getRecordComponents()[i].getAccessor().invoke(civ);
                types[i] = CivDef.class.getRecordComponents()[i].getType();
            }
            return CivDef.class.getDeclaredConstructor(types).newInstance(parts);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
