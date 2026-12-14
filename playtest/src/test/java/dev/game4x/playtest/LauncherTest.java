package dev.game4x.playtest;

import dev.game4x.civ3.Civ3Ruleset;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Что окно запуска добавило к плейтесту: подмены спеки и диапазоны seed'ов, фильтр отчёта, сохранения и картинки по
 * ходу партии, партии серии в несколько потоков. Окно само ничего не считает, поэтому проверяется то, на чём оно
 * стоит.
 */
class LauncherTest {

    private final Civ3Ruleset biq = Civ3Ruleset.conquests();

    private static PlaytestSpec pair(int turns, PlaytestSpec.LogSpec log, Integer saveEvery, Integer mapEvery) {
        return new PlaytestSpec("pair", new long[] {1, 2}, 50, List.of("Rome", "Greece"),
                List.of("Settler", "Worker", "Warrior"), turns, 5, 0, false, false, null, null, null, null,
                List.of(), null, log, saveEvery, mapEvery);
    }

    @Test
    void seedsTakeListsAndRanges() {
        assertThat(PlaytestSpec.seeds("3")).containsExactly(3);
        assertThat(PlaytestSpec.seeds("1-4, 9,2")).containsExactly(1, 2, 3, 4, 9);
        assertThatThrownBy(() -> PlaytestSpec.seeds("5-2")).hasMessageContaining("5-2");
        assertThatThrownBy(() -> PlaytestSpec.seeds(" ")).hasMessageContaining("No seeds");
    }

    /** Подмены из командной строки — те же, что были до переписки {@code with} на дерево JSON. */
    @Test
    void overridesChangeOneFieldEach() {
        PlaytestSpec spec = pair(10, null, null, null);
        assertThat(spec.with("seeds", "4-6").seeds()).containsExactly(4, 5, 6);
        assertThat(spec.with("civs", "Rome, Persia").civs()).containsExactly("Rome", "Persia");
        assertThat(spec.with("turns", "77").turns()).isEqualTo(77);
        assertThat(spec.with("barbarians", "150").barbarians()).isEqualTo(150);
        assertThat(spec.with("peace", "on").peace()).isTrue();
        assertThat(spec.with("settled", "12").untilSettled()).isEqualTo(12);
        assertThat(spec.with("settled", "12").with("settled", "off").untilSettled()).isNull();
        assertThat(spec.with("full", "on").untilFull()).isTrue();
        assertThat(spec.with("wins", "conquest").wins()).containsExactly("conquest");
        assertThat(spec.with("wins", "conquest").with("wins", "all").wins()).isNull();
        assertThat(spec.with("saves", "25").saveEvery()).isEqualTo(25);
        assertThat(spec.with("maps", "50").mapEvery()).isEqualTo(50);
        PlaytestSpec changed = spec.with("size", "60");
        assertThat(changed.size()).isEqualTo(60);
        assertThat(changed.civs()).isEqualTo(spec.civs());
        assertThat(changed.map()).isEqualTo(spec.map());
        assertThatThrownBy(() -> spec.with("colour", "red")).hasMessageContaining("colour");
    }

    /**
     * Победы выбираются, как при начале партии в оригинале: в {@code conquests.biq} режимы не включены, есть только
     * предел ходов. Отмеченные режимы включаются с порогами файла, время — с его пределом, без «time» предела нет;
     * окно показывает условия файла как одно «time».
     */
    @Test
    void victoriesAreChosenLikeAtGameStart() {
        dev.game4x.core.data.VictoryParams file = biq.rules().victory();
        assertThat(file.modes()).isZero();
        assertThat(file.turnLimit()).isEqualTo(540);

        PlaytestSpec base = pair(10, null, null, null).with("victory", "on");
        assertThat(pair(10, null, null, null).with("wins", "conquest").victory()).isTrue();
        assertThat(base.with("wins", "off").victory()).isFalse();
        dev.game4x.core.data.VictoryParams chosen = PlaytestRun.preview(base.with("wins", "conquest,space_race"), 1,
                biq).rules().victory();
        assertThat(chosen.has(dev.game4x.core.data.VictoryParams.Mode.CONQUEST)).isTrue();
        assertThat(chosen.has(dev.game4x.core.data.VictoryParams.Mode.SPACE_RACE)).isTrue();
        assertThat(chosen.has(dev.game4x.core.data.VictoryParams.Mode.DOMINATION)).isFalse();
        assertThat(chosen.turnLimit()).isZero();
        assertThat(chosen.dominationLandPercent()).isEqualTo(file.dominationLandPercent());
        dev.game4x.core.data.VictoryParams time = PlaytestRun.preview(base.with("wins", "time"), 1, biq).rules()
                .victory();
        assertThat(time.modes()).isZero();
        assertThat(time.turnLimit()).isEqualTo(540);

        assertThat(Launcher.chosenWins(base, file)).containsExactly("time");
        assertThat(Launcher.chosenWins(base.with("victory", "off"), file)).isEmpty();
        assertThat(Launcher.chosenWins(base.with("wins", "culture"), file)).containsExactly("culture");
        assertThatThrownBy(() -> base.with("wins", "diplomatic")).hasMessageContaining("diplomatic");
    }

    @Test
    void specWrittenByTheWindowReadsBack(@TempDir Path dir) throws IOException {
        PlaytestSpec spec = pair(10, Launcher.logPreset("Military"), 5, null);
        spec.save(dir.resolve("pair.json"));
        PlaytestSpec read = PlaytestSpec.load(dir.resolve("pair.json"));
        assertThat(read.log()).isEqualTo(spec.log());
        assertThat(read.saveEvery()).isEqualTo(5);
        assertThat(read.seeds()).containsExactly(1, 2);
    }

    @Test
    void everyMetricIsInOneGroup() {
        Set<Metric> seen = EnumSet.noneOf(Metric.class);
        for (List<Metric> group : Metric.GROUPS.values()) {
            for (Metric metric : group) {
                assertThat(seen.add(metric)).as(metric + " is in two groups").isTrue();
            }
        }
        assertThat(seen).containsExactlyInAnyOrder(Metric.values());
        for (Metric metric : Summary.TABLE) {
            assertThat(Metric.REQUIRED).contains(metric);
        }
    }

    /** Списки событий и решений для фильтра — ровно те, что пишет {@code Recorder}. */
    @Test
    void eventListsMatchWhatTheRecorderWrites() throws IOException {
        String source = Files.readString(Path.of("../playtest-core/src/main/java/dev/game4x/playtest/Recorder.java"),
                StandardCharsets.UTF_8);
        Set<String> written = new TreeSet<>();
        Matcher event = Pattern.compile("event\\(\"([a-z_]+)\"").matcher(source);
        while (event.find()) {
            written.add(event.group(1));
        }
        Matcher pair = Pattern.compile("event\\([a-z]+ \\? \"([a-z_]+)\" : \"([a-z_]+)\"").matcher(source);
        while (pair.find()) {
            written.add(pair.group(1));
            written.add(pair.group(2));
        }
        Matcher campaign = Pattern.compile("\"(campaign_[a-z]+)\"").matcher(source);
        while (campaign.find()) {
            written.add(campaign.group(1));
        }
        written.add("convoy_departed");
        assertThat(Recorder.EVENT_TYPES).containsAll(written);
        Set<String> kinds = new TreeSet<>();
        Matcher decision = Pattern.compile("decision\\(\"([a-z_]+)\"").matcher(source);
        while (decision.find()) {
            kinds.add(decision.group(1));
        }
        assertThat(Recorder.DECISION_KINDS).containsExactlyInAnyOrderElementsOf(kinds);
        assertThat(source).contains("\"convoy_departed\"");
    }

    @Test
    void bootstrapNamesTheSameFileAndSignal() {
        assertThat(Bootstrap.RULES).isEqualTo(Civ3Ruleset.FILE);
        assertThat(Bootstrap.READY).isEqualTo(Launcher.READY);
    }

    @Test
    void unknownNamesInTheLogFilterFail() {
        assertThatThrownBy(() -> new PlaytestSpec.LogSpec(List.of("citiez"), null, null, null, null, null, null,
                null)).hasMessageContaining("citiez");
        assertThatThrownBy(() -> new PlaytestSpec.LogSpec(null, List.of("battle"), null, null, null, null, null,
                null)).hasMessageContaining("battle");
    }

    /**
     * Фильтр действует только на отчёт: партия та же (отпечаток), выжимка читается, в отчёте — только названное.
     * Партии серии в два потока дают те же отчёты, что одна за другой; сохранения и картинки по ходу партии
     * пишутся, и сохранение с середины продолжается.
     */
    @Test
    void filterSnapshotsAndThreadsKeepTheSameGames(@TempDir Path dir) throws IOException {
        PlaytestSpec.LogSpec log = new PlaytestSpec.LogSpec(List.of("shields"), List.of("city_founded"),
                List.of("built"), List.of("Rome"), 2, 9, false, false);
        PlaytestSpec filtered = pair(12, log, 5, 6);
        PlaytestSpec whole = pair(12, null, null, null);

        List<Playtest.Finished> one = Playtest.playAll(whole, biq, dir.resolve("one"), false, 1, seed -> run -> true);
        List<Playtest.Finished> two = Playtest.playAll(filtered, biq, dir.resolve("two"), false, 2,
                seed -> run -> true);
        for (int game = 0; game < 2; game++) {
            JsonNode all = one.get(game).run().result();
            JsonNode some = two.get(game).run().result();
            assertThat(some.get("fingerprint")).isEqualTo(all.get("fingerprint"));
            JsonNode rome = some.get("series").get("rome");
            assertThat(rome.has("shields")).isTrue();
            assertThat(rome.has("cities")).as("summary metric stays").isTrue();
            assertThat(rome.has("score")).as("filtered out").isFalse();
            assertThat(all.get("series").get("rome").has("score")).isTrue();
            for (JsonNode event : some.get("events")) {
                assertThat(event.get("type").asText()).isEqualTo("city_founded");
                assertThat(event.get("player").asText()).isEqualTo("rome");
                assertThat(event.get("turn").asInt()).isBetween(2, 9);
            }
            assertThat(some.get("cities").get(0).has("series")).isFalse();
            assertThat(Summary.of(some)).contains("== pair seed");
            assertThat(two.get(game).summary()).isNotBlank();
        }
        Path two1 = dir.resolve("two");
        assertThat(two1.resolve("pair-1-t5.save")).exists();
        assertThat(two1.resolve("pair-1-t10.save")).exists();
        assertThat(two1.resolve("pair-2-t6.png")).exists();
        assertThat(two1.resolve("pair-1-t12.png")).doesNotExist();
        List<String> lines = new ArrayList<>(Files.readAllLines(two1.resolve("pair-1.decisions.jsonl")));
        assertThat(lines).allSatisfy(line -> assertThat(line).contains("\"kind\":\"built\"")
                .contains("\"player\":\"rome\""));

        PlaytestRun resumed = PlaytestRun.resume(two1.resolve("pair-1-t5.save"), biq);
        assertThat(resumed.played()).isEqualTo(5);
        resumed.playOn();
        assertThat(resumed.result().get("fingerprint")).isEqualTo(one.get(0).run().result().get("fingerprint"));
    }

    /** Без {@code startUnits} в спеке — как в оригинале: Start Unit 1/2 файла всем, разведчик экспансионистам. */
    @Test
    void startUnitsComeFromTheFile() {
        dev.game4x.core.data.CivDef expansionist = biq.playableCivs().stream()
                .filter(civ -> civ.traits().contains(dev.game4x.core.data.CivDef.EXPANSIONIST)).findFirst().orElseThrow();
        dev.game4x.core.data.CivDef other = biq.playableCivs().stream()
                .filter(civ -> !civ.traits().contains(dev.game4x.core.data.CivDef.EXPANSIONIST)).findFirst()
                .orElseThrow();
        PlaytestSpec spec = new PlaytestSpec("file", new long[] {1}, 50, List.of(expansionist.id(), other.id()), null,
                3, 1, 0, false, false, null, null, null, null, List.of(), null, null, null, null);
        assertThat(spec.startUnits()).isNull();
        dev.game4x.core.world.World world = PlaytestRun.preview(spec, 1, biq);
        assertThat(types(world, 0)).containsExactlyInAnyOrder("settler", "worker", "scout");
        assertThat(types(world, 1)).containsExactlyInAnyOrder("settler", "worker");
        assertThat(PlaytestRun.play(spec, 1, biq).result().get("startUnitsFrom").asText()).startsWith("file");
    }

    private static List<String> types(dev.game4x.core.world.World world, int player) {
        List<String> types = new ArrayList<>();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player) {
                types.add(world.units().def(unit).id());
            }
        }
        return types;
    }

    /** Пресеты мира окна: только поля генератора, и на умолчаниях каждый даёт допустимые параметры. */
    @Test
    void worldPresetsAreValidGeneratorSettings() throws IOException {
        com.fasterxml.jackson.databind.ObjectMapper reader = com.fasterxml.jackson.databind.json.JsonMapper.builder()
                .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_JAVA_COMMENTS).build();
        List<Path> files;
        try (java.util.stream.Stream<Path> list = Files.list(Path.of("worlds"))) {
            files = list.filter(file -> file.toString().endsWith(".json")).sorted().toList();
        }
        assertThat(files).isNotEmpty();
        for (Path file : files) {
            JsonNode preset = reader.readTree(file.toFile());
            assertThat(preset.path("description").asText()).as(file.toString()).isNotBlank();
            com.fasterxml.jackson.databind.node.ObjectNode map = reader.valueToTree(PlaytestSpec.MapSpec.DEFAULT);
            map.setAll((com.fasterxml.jackson.databind.node.ObjectNode) preset.path("map"));
            PlaytestSpec.MapSpec spec = reader.treeToValue(map, PlaytestSpec.MapSpec.class);
            dev.game4x.core.mapgen.MapGenParams.builder(1).continents(spec.continents()).landPercent(spec.land())
                    .islandsPercent(spec.islands()).waterBodiesPercent(spec.waters()).hillsPercent(spec.hills())
                    .mountainsPercent(spec.mountains()).wetness(spec.wetness()).temperature(spec.temperature())
                    .bonusResourcesPercent(spec.bonus()).players(4).build();
        }
    }

    @Test
    void watchStopsTheGame() {
        PlaytestRun run = PlaytestRun.play(pair(30, null, null, null), 1, biq, game -> game.played() < 4);
        assertThat(run.played()).isEqualTo(4);
        assertThat(run.result().get("end").asText()).isEqualTo("stopped");
    }

    @Test
    void previewIsTheWorldOfTheGame() {
        PlaytestSpec spec = pair(3, null, null, null);
        assertThat(PlaytestRun.preview(spec, 2, biq).fingerprint())
                .isEqualTo(PlaytestRun.preview(spec, 2, biq).fingerprint());
        assertThat(MapImage.image(PlaytestRun.preview(spec, 2, biq)).getWidth()).isPositive();
    }
}
