package dev.game4x.playtest;

import dev.game4x.civ3.Civ3Ruleset;
import com.fasterxml.jackson.databind.JsonNode;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.headless.Autoplay;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.mapgen.MapGenerator;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Короткая партия на правилах из файла: играется, повторяется, отчёт полон; чужие данные в мир не проходят. */
class PlaytestRunTest {

    private final Civ3Ruleset biq = Civ3Ruleset.conquests();

    private static PlaytestSpec spec(List<String> civs, List<String> startUnits, List<PlaytestSpec.Criterion> criteria) {
        return new PlaytestSpec("smoke", new long[] {7}, 60, civs, startUnits, 30, 10, 150, true, false, null, null, null, null,
                criteria, null, null, null, null);
    }

    @Test
    void shortGamePlaysAndReportsWhereItsDataCameFrom() {
        PlaytestSpec spec = spec(List.of("Rome", "Greece"), List.of("Settler", "Worker", "Warrior"),
                List.of(new PlaytestSpec.Criterion("cities", "*", null, 1, null),
                        new PlaytestSpec.Criterion("world.violations", null, null, null, 0)));
        PlaytestRun run = PlaytestRun.play(spec, 7, biq);
        JsonNode result = run.result();

        assertThat(run.passed()).as(Summary.of(result)).isTrue();
        assertThat(result.get("biq").get("sha256").asText()).isEqualTo(Civ3Ruleset.SHA256);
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
                40, 10, 0, false, false, null, null, null, null, List.of(), null, null, null, null);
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

    /**
     * Партия «человека» по шагам, как её пишет прототип; ходит за него тот же Autoplay. Мир тот же, что у партии ИИ
     * с этим seed, — до последнего бита; отчёт знает человека, его комментарии и сверяет решения с выбором ИИ.
     */
    @Test
    void humanGameIsTheSameWorldAndComparesWithAi() throws Exception {
        PlaytestSpec spec = new PlaytestSpec("alone", new long[] {1}, 50, List.of("Rome"), List.of("Settler", "Worker"),
                20, 10, 0, false, false, null, null, null, null, List.of(), null, null, null, null);
        PlaytestRun human = PlaytestRun.start(spec, 1, biq, 0);
        World world = human.world();
        world.setEvents(human.events());
        Autoplay autoplay = new Autoplay(world, new SplittableRandom(1), human.trace(), true);
        for (int turn = 1; turn <= 20; turn++) {
            if (turn == 3) {
                human.note("worker goes north");
            }
            autoplay.playTurn();
            human.turnPlayed();
            human.turnStarting();
        }
        JsonNode result = human.result();

        assertThat(human.passed()).as(Summary.of(result)).isTrue();
        assertThat(result.get("human").asText()).isEqualTo("rome");
        assertThat(result.get("sampleTurns")).hasSize(21);
        assertThat(result.get("events")).anySatisfy(event -> {
            assertThat(event.get("type").asText()).isEqualTo("note");
            assertThat(event.get("turn").asInt()).isEqualTo(3);
            assertThat(event.get("text").asText()).isEqualTo("worker goes north");
        });
        // Первый город — там, где его поставил бы ИИ: «человек» здесь и есть ИИ.
        JsonNode founded = null;
        for (JsonNode event : result.get("events")) {
            founded = founded == null && "city_founded".equals(event.get("type").asText()) ? event : founded;
        }
        assertThat(founded).isNotNull();
        assertThat(founded.get("aiSiteDistance").asInt()).isZero();
        assertThat(founded.get("siteRank").asInt()).isEqualTo(1);
        JsonNode choices = result.get("choices").get("rome");
        assertThat(choices.get("citiesFounded").asInt()).isPositive();
        assertThat(choices.get("work").asInt()).isPositive();
        assertThat(choices.get("workAsAi").asInt()).isPositive();
        assertThat(human.decisions()).anySatisfy(decision -> {
            assertThat(decision.get("kind")).isEqualTo("work");
            assertThat(decision).containsKeys("did", "ai", "same");
        });
        PlaytestSpec saved = PlaytestRun.JSON.treeToValue(result.get("specification"), PlaytestSpec.class);
        assertThat(saved.name()).isEqualTo("alone");
        assertThat(saved.every()).isEqualTo(1);

        PlaytestRun ai = PlaytestRun.play(saved.with("settled", "off"), 1, biq);
        assertThat(ai.result().get("fingerprint")).isEqualTo(result.get("fingerprint"));
        assertThat(ai.result().has("human")).isFalse();
        String versus = Compare.versus(result, ai.result());
        assertThat(versus).contains("== versus alone seed 1: human rome 20 turns").contains("human choices")
                .contains("AI choices").contains("turn   3: worker goes north");
        assertThat(Summary.of(result)).contains("played by a human: rome").contains("note on turn 3");
    }

    /**
     * Партия человека, сохранённая на середине и продолженная из файла, — та же партия: отчёт и журнал решений к
     * концу совпадают с партией без перерыва до последнего поля. Её же можно доиграть за ИИ ({@code playOn}).
     */
    @Test
    void savedGameGoesOnAsUninterrupted(@TempDir Path dir) throws Exception {
        PlaytestSpec spec = new PlaytestSpec("alone", new long[] {1}, 50, List.of("Rome", "Greece"),
                List.of("Settler", "Worker"), 30, 10, 0, false, false, null, null, null, null, List.of(), null, null, null, null);
        PlaytestRun whole = PlaytestRun.start(spec, 1, biq, 0);
        whole.world().setEvents(whole.events());
        Autoplay wholePlay = new Autoplay(whole.world(), whole.random(), whole.trace(), true);
        Path save = dir.resolve("alone.save");
        for (int turn = 1; turn <= 24; turn++) {
            if (turn == 12) {
                whole.note("saved here");
                whole.save(save);
            }
            wholePlay.playTurn();
            whole.turnPlayed();
            whole.turnStarting();
        }

        PlaytestRun resumed = PlaytestRun.resume(save, biq);
        assertThat(resumed.loaded().missing()).isEmpty();
        assertThat(resumed.turn()).isEqualTo(12);
        resumed.world().setEvents(resumed.events());
        Autoplay resumedPlay = new Autoplay(resumed.world(), resumed.random(), resumed.trace(), true);
        for (int turn = 12; turn <= 24; turn++) {
            resumedPlay.playTurn();
            resumed.turnPlayed();
            resumed.turnStarting();
        }
        assertThat(resumed.world().fingerprint()).isEqualTo(whole.world().fingerprint());
        assertThat(resumed.result()).isEqualTo(whole.result());
        // Текстом: число long из сохранения возвращается int, если влезает, — в файле журнала это то же самое.
        assertThat(PlaytestRun.JSON.writeValueAsString(resumed.decisions()))
                .isEqualTo(PlaytestRun.JSON.writeValueAsString(whole.decisions()));

        PlaytestRun byAi = PlaytestRun.resume(save, biq);
        byAi.playOn();
        assertThat(byAi.played()).isEqualTo(30);
        assertThat(byAi.passed()).as(Summary.of(byAi.result())).isTrue();
    }

    /**
     * Окно запуска читает из сохранения только заголовок (спека, seed, игрок, ход), а загрузка продолжает
     * автосохранение под его именем, снимок же — новой веткой, не трогая сам файл.
     */
    @Test
    void saveHeaderAndContinuedName(@TempDir Path dir) throws Exception {
        PlaytestSpec spec = new PlaytestSpec("alone", new long[] {7}, 50, List.of("Rome", "Greece"),
                List.of("Settler"), 30, 10, 0, false, false, null, null, null, null, List.of(), null, null, null, null);
        PlaytestRun run = PlaytestRun.start(spec, 7, biq, 0);
        Autoplay play = new Autoplay(run.world(), run.random(), run.trace(), true);
        for (int turn = 1; turn <= 3; turn++) {
            play.playTurn();
            run.turnPlayed();
            run.turnStarting();
        }
        run.write(dir, "game");
        Path autosave = dir.resolve("game.save");
        Path snapshot = dir.resolve("game-turn4.save");
        run.save(autosave);
        run.save(snapshot);

        JsonNode header = PlaytestRun.saveHeader(snapshot);
        assertThat(header.path("specification").path("name").asText()).isEqualTo("alone");
        assertThat(header.path("seed").asLong()).isEqualTo(7);
        assertThat(header.path("human").asInt()).isEqualTo(0);
        assertThat(header.path("played").asInt()).isEqualTo(3);
        assertThat(header.has("recorder")).isFalse();

        assertThat(PlaytestRun.continuedName(autosave, "now")).isEqualTo("game");
        assertThat(PlaytestRun.continuedName(snapshot, "now")).isEqualTo("game-turn4-now");
    }

    /**
     * Сохранение, снятое до того, как в {@code Recorder} появилось поле состояния городов, грузится и играется
     * дальше той же партией: недостающее снимается с мира (так падал {@code settled4-1.save} без {@code cityStock}).
     */
    @Test
    void saveWithoutNewRecorderFieldGoesOn(@TempDir Path dir) throws Exception {
        PlaytestSpec spec = new PlaytestSpec("old", new long[] {1}, 50, List.of("Rome", "Greece"),
                List.of("Settler", "Worker"), 40, 10, 0, false, false, null, null, null, null, List.of(), null, null,
                20, null);
        PlaytestRun whole = PlaytestRun.play(spec, 1, biq, PlaytestRun.snapshots(dir, "old"));
        Path save = dir.resolve("old-t20.save");
        dropRecorderField(save, "cityStock");

        PlaytestRun resumed = PlaytestRun.resume(save, biq);
        resumed.playOn();
        assertThat(resumed.played()).isEqualTo(40);
        assertThat(resumed.result().get("fingerprint")).isEqualTo(whole.result().get("fingerprint"));
    }

    /**
     * Город, основанный и перешедший к другой державе в тот же ход, записан основателю: у него основан и потерян,
     * у нового владельца — взят; поселенцев «пропало сверх основанных» ни у кого не меньше нуля.
     */
    @Test
    void cityFlippedOnItsFoundingTurnCountsForTheFounder() {
        PlaytestSpec spec = new PlaytestSpec("flip", new long[] {1}, 50, List.of("Rome", "Greece"),
                List.of("Settler"), 5, 1, 0, false, false, null, null, null, null, List.of(), null, null, null, null);
        PlaytestRun run = PlaytestRun.start(spec, 1, biq, 0);
        World world = run.world();
        world.setEvents(run.events());
        int settler = World.NONE;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            settler = world.units().exists(unit) && world.units().owner(unit) == 0 ? unit : settler;
        }
        int city = dev.game4x.core.mechanics.UnitCommands.foundCity(world, settler, null);
        assertThat(city).isNotEqualTo(World.NONE);
        dev.game4x.core.mechanics.CityTransfer.defect(world, city, 1);
        run.turnPlayed();

        JsonNode series = run.result().get("series");
        assertThat(last(series, "rome", "cities_founded")).isEqualTo(1);
        assertThat(last(series, "rome", "cities_lost")).isEqualTo(1);
        assertThat(last(series, "rome", "settlers_lost")).isZero();
        assertThat(last(series, "greece", "cities_founded")).isZero();
        assertThat(last(series, "greece", "cities_taken")).isEqualTo(1);
        assertThat(last(series, "greece", "settlers_lost")).isZero();
        assertThat(run.result().get("events")).anySatisfy(event -> {
            assertThat(event.get("type").asText()).isEqualTo("city_taken");
            assertThat(event.get("from").asText()).isEqualTo("rome");
            assertThat(event.get("sameTurn").asBoolean()).isTrue();
        });
    }

    private static int last(JsonNode series, String player, String metric) {
        JsonNode values = series.get(player).get(metric);
        return values.get(values.size() - 1).asInt();
    }

    /**
     * Серия не обрывается на seed, где генератор не строит карту ({@code Unsatisfiable}): такой seed пропущен с причиной,
     * остальные сыграны. Карта 32 × 32 почти без воды для двоих: на seed 12 им нет места, на 11 — есть.
     */
    @Test
    void seriesSkipsSeedWithoutMap(@TempDir Path dir) throws Exception {
        PlaytestSpec spec = new PlaytestSpec("tight", new long[] {11, 12}, 32, List.of("Rome", "Persia"),
                List.of("Settler"), 3, 1, 0, false, false, null, null, null,
                new PlaytestSpec.MapSpec(1, 60, 0, null, null, null, null, null, null), List.of(), null, null, null,
                null);
        List<Playtest.Finished> games = Playtest.playAll(spec, biq, dir, false, 2, seed -> run -> true);
        assertThat(games).extracting(Playtest.Finished::seed).containsExactly(11L, 12L);
        assertThat(games.get(0).run()).isNotNull();
        assertThat(games.get(1).run()).isNull();
        assertThat(games.get(1).summary()).contains("skipped").contains("no room for 2 players");
        assertThat(java.nio.file.Files.readString(dir.resolve("tight-12.txt"))).contains("skipped");
    }

    /** Снятые точки из {@code saves/} грузятся и играют ход: устаревшую точку надо снять заново. */
    @Test
    void checkedInSavesLoadAndPlay() throws Exception {
        List<Path> saves;
        try (java.util.stream.Stream<Path> files = java.nio.file.Files.list(Path.of("saves"))) {
            saves = files.filter(file -> file.toString().endsWith(".save")).sorted().toList();
        }
        assertThat(saves).isNotEmpty();
        for (Path save : saves) {
            int played = PlaytestRun.resume(save, biq).played();
            PlaytestRun run = PlaytestRun.resume(save, biq, java.util.Map.of("turns", String.valueOf(played + 1)));
            run.playOn();
            assertThat(run.played()).as(save.toString()).isEqualTo(played + 1);
            assertThat(run.result().has("crash")).as(save.toString()).isFalse();
        }
    }

    /** Образец сохранения каждой прежней версии формата ({@code saves/formats}) грузится и играет ход. */
    @Test
    void savesOfEarlierFormatVersionsLoadAndPlay() throws Exception {
        List<Path> saves;
        try (java.util.stream.Stream<Path> files = java.nio.file.Files.list(Path.of("saves", "formats"))) {
            saves = files.filter(file -> file.toString().endsWith(".save")).sorted().toList();
        }
        assertThat(saves).isNotEmpty();
        for (Path save : saves) {
            int played = PlaytestRun.resume(save, biq).played();
            PlaytestRun run = PlaytestRun.resume(save, biq, java.util.Map.of("turns", String.valueOf(played + 1)));
            run.playOn();
            assertThat(run.played()).as(save.toString()).isEqualTo(played + 1);
            assertThat(run.result().has("crash")).as(save.toString()).isFalse();
        }
    }

    /** Вырезает поле записи из сохранения — как будто оно снято кодом, где этого поля ещё не было. */
    private static void dropRecorderField(Path save, String field) throws java.io.IOException {
        byte[] json;
        byte[] world;
        int magic;
        int version;
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(
                java.nio.file.Files.newInputStream(save)))) {
            magic = in.readInt();
            version = in.readInt();
            json = new byte[in.readInt()];
            in.readFully(json);
            world = in.readAllBytes();
        }
        com.fasterxml.jackson.databind.node.ObjectNode state =
                (com.fasterxml.jackson.databind.node.ObjectNode) PlaytestRun.JSON.readTree(json);
        assertThat(((com.fasterxml.jackson.databind.node.ObjectNode) state.get("recorder")).remove(field)).isNotNull();
        json = PlaytestRun.JSON.writeValueAsBytes(state);
        try (java.io.DataOutputStream out = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(
                java.nio.file.Files.newOutputStream(save)))) {
            out.writeInt(magic);
            out.writeInt(version);
            out.writeInt(json.length);
            out.write(json);
            out.write(world);
        }
    }

    /** Торг в записи партии человека: подписанная сделка, предложение ИИ и вопрос человека на столе. */
    @Test
    void humanRecordShowsTrades() {
        PlaytestSpec spec = new PlaytestSpec("pair", new long[] {1}, 50, List.of("Rome", "Greece"),
                List.of("Settler"), 5, 1, 0, false, false, null, null, null, null, List.of(), null, null, null, null);
        PlaytestRun human = PlaytestRun.start(spec, 1, biq, 0);
        World world = human.world();
        world.setEvents(human.events());
        world.diplomacy().setContact(0, 1);
        int tech = 0;
        while (!ResearchRules.canResearch(world, 1, tech) || world.players().knows(0, tech)) {
            tech++;
        }
        world.players().learn(0, tech);
        String id = world.techs().get(tech).id();
        long[] deal = {DealRules.item(DealRules.Kind.TECH, 0, tech, 0)};

        human.proposal(1, deal);
        human.offer(1, deal, "counter", "none", new long[0]);
        assertThat(DealRules.sign(world, 0, 1, deal)).isEqualTo(DealRules.Offer.OK);
        // Счётчики попадают в ряды с замером конца хода.
        human.turnPlayed();
        JsonNode result = human.result();

        assertThat(result.get("events")).anySatisfy(event -> {
            assertThat(event.get("type").asText()).isEqualTo("deal");
            assertThat(event.get("player").asText()).isEqualTo("rome");
            assertThat(event.get("with").asText()).isEqualTo("greece");
            assertThat(event.get("items").get(0).asText()).isEqualTo("rome: tech " + id);
        });
        JsonNode series = result.get("series");
        assertThat(series.get("rome").get("techs_given").get(series.get("rome").get("techs_given").size() - 1).asInt())
                .isEqualTo(1);
        assertThat(Summary.of(result)).contains("proposal on turn 1, greece to rome: rome: tech " + id)
                .contains("offer on turn 1, rome asks greece to counter: rome: tech " + id + " -> none")
                .contains("deal on turn 1, rome with greece: rome: tech " + id)
                .contains("deals: rome 1 (techs got 0, given 1), greece 1 (techs got 1, given 0)");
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
                7, biq)).isInstanceOf(Civ3Ruleset.UnknownName.class);
        assertThatThrownBy(() -> PlaytestRun.play(spec(List.of("Rome", "Greece"), List.of("Mech Warrior"), List.of()),
                7, biq)).isInstanceOf(Civ3Ruleset.UnknownName.class);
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
