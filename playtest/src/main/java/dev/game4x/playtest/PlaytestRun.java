package dev.game4x.playtest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.BarbarianScale;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.headless.Autoplay;
import dev.game4x.core.headless.WorldCheck;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.mapgen.MapGenerator;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Одна партия плейтеста: мир из {@link BiqRules} и генератора карты, ходы ИИ, замеры, вердикты по критериям.
 * Итог — дерево JSON ({@link #result()}): в нём всё, что нужно для разбора партии без повторного прогона.
 */
public final class PlaytestRun {

    static final ObjectMapper JSON = new ObjectMapper();

    private final PlaytestSpec spec;
    private final long seed;
    private final BiqRules biq;
    private final ObjectNode result = JSON.createObjectNode();
    private boolean passed = true;
    private World world;
    private Recorder recorder;

    private PlaytestRun(PlaytestSpec spec, long seed, BiqRules biq) {
        this.spec = spec;
        this.seed = seed;
        this.biq = biq;
    }

    /** Играет партию спеки с этим seed. */
    public static PlaytestRun play(PlaytestSpec spec, long seed, BiqRules biq) {
        PlaytestRun run = new PlaytestRun(spec, seed, biq);
        run.play();
        return run;
    }

    public ObjectNode result() {
        return result;
    }

    /** Критерии выполнены, партия не упала и инварианты мира держались. */
    public boolean passed() {
        return passed;
    }

    public long seed() {
        return seed;
    }

    /** Мир в конце партии — для картинки карты. */
    public World world() {
        return world;
    }

    /**
     * Журнал решений по порядку: каждый достроенный юнит и постройка и каждый выбор производства со слагаемыми
     * оценки. Он большой, поэтому в дерево {@link #result()} не входит и пишется отдельным файлом по строке на
     * запись.
     */
    public List<java.util.Map<String, Object>> decisions() {
        return recorder.decisions;
    }

    private void play() {
        // Все имена спеки — из файла правил: неизвестное имя здесь же и откажет.
        List<CivDef> civs = new ArrayList<>();
        for (String name : spec.civs()) {
            civs.add(biq.civ(name));
        }
        int[] startTypes = new int[spec.startUnits().size()];
        for (int i = 0; i < startTypes.length; i++) {
            startTypes[i] = biq.unitIndex(spec.startUnits().get(i));
        }
        for (PlaytestSpec.Criterion criterion : spec.criteria()) {
            boolean global = criterion.metric().startsWith("world.");
            if (global ? Metric.Global.of(criterion.metric().substring(6)) == null
                    : Metric.of(criterion.metric()) == null) {
                throw new IllegalArgumentException("Unknown metric " + criterion.metric() + " in a criterion");
            }
            if (!global && !List.of("*", "any", "sum").contains(criterion.player())) {
                biq.civ(criterion.player());
            }
        }
        GameRules rules = rules();
        world = world(civs, startTypes, rules);
        biq.verify(world, rules);
        header(world, civs, rules);

        recorder = new Recorder(world);
        world.setEvents(recorder);
        Autoplay autoplay = new Autoplay(world, new SplittableRandom(seed), recorder, true);
        autoplay.afterPlayer(recorder::playerMoved);
        recorder.sample();
        String end = "turn limit";
        int played = 0;
        while (played < spec.turns()) {
            recorder.turn = played + 1;
            try {
                autoplay.playTurn();
            } catch (RuntimeException e) {
                end = "crash";
                ObjectNode crash = result.putObject("crash");
                crash.put("turn", recorder.turn);
                crash.put("stage", autoplay.stage().name());
                if (autoplay.stagePlayer() != World.NONE) {
                    crash.put("player", recorder.label(autoplay.stagePlayer()));
                }
                crash.put("error", e.toString());
                ArrayNode trace = crash.putArray("trace");
                for (int i = 0; i < Math.min(12, e.getStackTrace().length); i++) {
                    trace.add(e.getStackTrace()[i].toString());
                }
                break;
            }
            played++;
            WorldCheck.check(world, recorder::violation);
            recorder.turnPlayed();
            boolean won = world.winner() != World.NONE;
            boolean settled = spec.untilSettled() != null && recorder.lastCityTurn > 0
                    && played - recorder.lastCityTurn >= spec.untilSettled() && !recorder.settlersLeft();
            boolean claimed = spec.untilClaimed() != null
                    && (long) (recorder.land - recorder.freeLand()) * 100 >= (long) spec.untilClaimed() * recorder.land;
            if (played % spec.every() == 0 || won || settled || claimed || played == spec.turns()) {
                recorder.sample();
            }
            if (claimed && !won) {
                end = "claimed";
                break;
            }
            if (settled && !won) {
                end = "settled";
                break;
            }
            if (won) {
                end = "victory";
                result.put("winner", recorder.label(world.winner()));
                break;
            }
        }
        world.setEvents(null);
        result.put("end", end);
        result.put("turnsPlayed", played);
        result.put("fingerprint", Long.toHexString(world.fingerprint()));
        ObjectNode violations = result.putObject("violations");
        violations.put("count", recorder.violations);
        ArrayNode first = violations.putArray("first");
        recorder.firstViolations.forEach(first::add);
        passed = !end.equals("crash") && recorder.violations == 0;
        milestones();
        series(recorder);
        totals(recorder);
        cities(world, recorder);
        leftovers();
        science();
        result.set("events", JSON.valueToTree(recorder.events));
        criteria(recorder);
        result.put("passed", passed);
    }

    /** Правила файла с подменами, которые назвала спека; подмены записаны в отчёте. */
    private GameRules rules() {
        GameRules rules = biq.rules();
        ObjectNode overrides = result.putObject("ruleOverrides");
        if (spec.barbarians() != null) {
            BarbarianParams stock = rules.barbarians();
            if (stock.basicUnit() == null) {
                throw new IllegalStateException(BiqRules.FILE + " names no barbarian unit types");
            }
            // Типы юнитов варваров — из файла; числа — наша шкала агрессивности, не оригинал.
            rules = rules.withBarbarians(BarbarianScale.standard().params(spec.barbarians(), stock.basicUnit(),
                    stock.advancedUnit(), stock.navalUnit()));
            overrides.put("barbarians", "aggression " + spec.barbarians() + " (BarbarianScale.standard)");
        }
        if (!spec.victory()) {
            rules = rules.withVictory(VictoryParams.NONE);
            overrides.put("victory", "off");
        }
        if (spec.peace()) {
            overrides.put("diplomacy", "locked peace between all players");
        }
        // Оптимальное число городов — по размеру карты спеки, а не «обычного» мира: размер, записанный в файле,
        // берёт число своей записи, любой другой — оценку по площади.
        int optimal = biq.optimalCities(spec.size(), spec.size());
        if (optimal != rules.optimalCities()) {
            rules = rules.withOptimalCities(optimal);
            overrides.put("optimalCities", optimal + " (world size of the map: file record or area estimate)");
        }
        return rules;
    }

    private World world(List<CivDef> civs, int[] startTypes, GameRules rules) {
        PlaytestSpec.MapSpec map = spec.map();
        MapGenParams params = MapGenParams.builder(seed).continents(map.continents()).landPercent(map.land())
                .islandsPercent(map.islands()).waterBodiesPercent(map.waters()).hillsPercent(map.hills())
                .mountainsPercent(map.mountains()).wetness(map.wetness()).temperature(map.temperature())
                .bonusResourcesPercent(map.bonus()).players(civs.size()).build();
        WorldMap generated = MapGenerator.generate(new DiamondGrid(spec.size(), spec.size(), true, false), params,
                biq.terrains(), biq.resources(), false);
        if (generated.startCount() != civs.size()) {
            throw new IllegalStateException("Map has " + generated.startCount() + " starts for " + civs.size()
                    + " players");
        }
        World world = new World(generated, rules, biq.units(), biq.techs(), civs, biq.buildings());
        for (int player = 0; player < civs.size(); player++) {
            for (int type : startTypes) {
                world.addUnit(type, player, generated.startTile(player));
            }
            for (int other = player + 1; spec.peace() && other < civs.size(); other++) {
                DiplomacyRules.lock(world, player, other, false);
            }
        }
        return world;
    }

    /** Откуда взяты данные партии: файл правил, его сумма, что в нём, кто играет и чем. */
    private void header(World world, List<CivDef> civs, GameRules rules) {
        result.put("spec", spec.name());
        result.put("seed", seed);
        result.put("commit", commit());
        result.set("specification", JSON.valueToTree(spec));
        ObjectNode source = result.putObject("biq");
        source.put("file", BiqRules.FILE);
        source.put("sha256", biq.sha256());
        source.set("sections", JSON.valueToTree(biq.sections()));
        source.put("unitTypes", biq.units().size());
        source.put("techs", biq.techs().size());
        source.put("civilizations", biq.playableCivs().size());
        source.put("buildings", biq.buildings().size());
        source.put("terrainTypes", biq.terrains().size());
        source.put("resources", biq.resources().size());
        source.put("verified", true);
        GridTopology grid = world.map().grid();
        ArrayNode players = result.putArray("players");
        for (int player = 0; player < civs.size(); player++) {
            CivDef civ = civs.get(player);
            ObjectNode node = players.addObject();
            node.put("index", player);
            node.put("civ", civ.id());
            node.put("name", civ.name());
            node.put("leader", civ.leader());
            node.set("traits", JSON.valueToTree(new java.util.TreeSet<>(civ.traits())));
            ArrayNode unique = node.putArray("uniqueUnits");
            for (UnitDef unit : biq.uniqueUnits(civ)) {
                unique.add(unit(unit));
            }
            int start = world.map().startTile(player);
            node.put("startX", grid.x(start));
            node.put("startY", grid.y(start));
        }
        ArrayNode start = result.putArray("startUnits");
        for (String name : spec.startUnits()) {
            start.add(unit(biq.unit(name)));
        }
        ObjectNode barbarians = result.putObject("barbarians");
        barbarians.put("active", rules.barbarians().basicUnit() != null);
        barbarians.put("basicUnit", rules.barbarians().basicUnit());
        barbarians.put("advancedUnit", rules.barbarians().advancedUnit());
        barbarians.put("navalUnit", rules.barbarians().navalUnit());
    }

    /** Коммит кода, на котором сыграна партия; «+changes» — в рабочем каталоге есть незакоммиченное. */
    private String commit() {
        try {
            java.io.File root = biq.file().getParent().getParent().toFile();
            String head = run(root, "git", "rev-parse", "--short", "HEAD");
            return head.isEmpty() ? "unknown" : head + (run(root, "git", "status", "--porcelain").isEmpty()
                    ? "" : "+changes");
        } catch (java.io.IOException | InterruptedException e) {
            return "unknown";
        }
    }

    private static String run(java.io.File dir, String... command) throws java.io.IOException, InterruptedException {
        Process process = new ProcessBuilder(command).directory(dir).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        return process.waitFor() == 0 ? output.trim() : "";
    }

    /** Тип юнита, как он записан в файле: чтобы числа были видны в отчёте, а не вспоминались. */
    private static ObjectNode unit(UnitDef def) {
        ObjectNode node = JSON.createObjectNode();
        node.put("id", def.id());
        node.put("attack", def.attack());
        node.put("defense", def.defense());
        node.put("moves", def.moves());
        node.put("cost", def.cost());
        if (def.requiresTech() != null) {
            node.put("requiresTech", def.requiresTech());
        }
        return node;
    }

    private void series(Recorder recorder) {
        result.set("sampleTurns", JSON.valueToTree(recorder.sampleTurns));
        int count = recorder.sampleTurns.size();
        ObjectNode series = result.putObject("series");
        ObjectNode byType = result.putObject("unitsByType");
        for (int player = 0; player < recorder.players; player++) {
            ObjectNode node = series.putObject(recorder.label(player));
            for (Metric metric : Metric.values()) {
                ArrayNode values = node.putArray(metric.key());
                for (int sample = 0; sample < count; sample++) {
                    values.add(recorder.samples.get(sample)[player][metric.ordinal()]);
                }
            }
            ObjectNode types = byType.putObject(recorder.label(player));
            for (int type = 0; type < recorder.world.unitTypes().size(); type++) {
                boolean seen = false;
                for (int sample = 0; sample < count; sample++) {
                    seen |= recorder.typeSamples.get(sample)[player][type] > 0;
                }
                if (seen) {
                    ArrayNode values = types.putArray(recorder.world.unitTypes().get(type).id());
                    for (int sample = 0; sample < count; sample++) {
                        values.add(recorder.typeSamples.get(sample)[player][type]);
                    }
                }
            }
        }
        ObjectNode resources = result.putObject("resources");
        for (int player = 0; player < recorder.players; player++) {
            ObjectNode node = resources.putObject(recorder.label(player));
            for (int resource = 0; resource < recorder.world.map().resourceTypes().size(); resource++) {
                boolean seen = false;
                for (int sample = 0; sample < count; sample++) {
                    seen |= recorder.resourceTileSamples.get(sample)[player][resource] > 0
                            || recorder.resourceCitySamples.get(sample)[player][resource] > 0;
                }
                if (!seen) {
                    continue;
                }
                ObjectNode entry = node.putObject(recorder.world.map().resourceTypes().get(resource).id());
                entry.put("kind", recorder.world.map().resourceTypes().get(resource).kind().name().toLowerCase(java.util.Locale.ROOT));
                ArrayNode tiles = entry.putArray("tiles");
                ArrayNode cities = entry.putArray("cities");
                for (int sample = 0; sample < count; sample++) {
                    tiles.add(recorder.resourceTileSamples.get(sample)[player][resource]);
                    cities.add(recorder.resourceCitySamples.get(sample)[player][resource]);
                }
            }
        }
        ObjectNode builtByType = result.putObject("unitsBuiltByType");
        ObjectNode producing = result.putObject("producing");
        for (int player = 0; player < recorder.players; player++) {
            ObjectNode types = builtByType.putObject(recorder.label(player));
            for (int type = 0; type < recorder.world.unitTypes().size(); type++) {
                if (recorder.built[player][type] > 0) {
                    ArrayNode values = types.putArray(recorder.world.unitTypes().get(type).id());
                    for (int sample = 0; sample < count; sample++) {
                        values.add(recorder.builtSamples.get(sample)[player][type]);
                    }
                }
            }
            java.util.TreeSet<String> ids = new java.util.TreeSet<>();
            for (int sample = 0; sample < count; sample++) {
                ids.addAll(recorder.producingSamples.get(sample).get(player).keySet());
            }
            ObjectNode node = producing.putObject(recorder.label(player));
            for (String id : ids) {
                ArrayNode values = node.putArray(id);
                for (int sample = 0; sample < count; sample++) {
                    values.add(recorder.producingSamples.get(sample).get(player).getOrDefault(id, 0));
                }
            }
        }
        ObjectNode global = result.putObject("world");
        for (Metric.Global metric : Metric.Global.values()) {
            ArrayNode values = global.putArray(metric.key());
            for (int sample = 0; sample < count; sample++) {
                values.add(recorder.globalSamples.get(sample)[metric.ordinal()]);
            }
        }
    }

    /** Итог по типам юнитов: появилось и пропало за партию у каждого владельца, варваров тоже. */
    private void totals(Recorder recorder) {
        ObjectNode totals = result.putObject("unitTotals");
        for (int owner = 0; owner < recorder.owners; owner++) {
            ObjectNode node = totals.putObject(recorder.label(owner));
            for (int type = 0; type < recorder.world.unitTypes().size(); type++) {
                if (recorder.built[owner][type] > 0 || recorder.gone[owner][type] > 0
                        || recorder.attacks[owner][type] > 0 || recorder.defenses[owner][type] > 0) {
                    ObjectNode each = node.putObject(recorder.world.unitTypes().get(type).id());
                    each.put("kind", recorder.kindOf(type));
                    each.put("built", recorder.built[owner][type]);
                    each.put("gone", recorder.gone[owner][type]);
                    each.put("attacked", recorder.attacks[owner][type]);
                    each.put("attacksWon", recorder.attacksWon[owner][type]);
                    each.put("defended", recorder.defenses[owner][type]);
                    each.put("defensesHeld", recorder.defensesHeld[owner][type]);
                    each.put("attackedBarbarians", recorder.barbarianAttacks[owner][type]);
                    each.put("attacksOnBarbariansWon", recorder.barbarianAttacksWon[owner][type]);
                    each.put("defendedFromBarbarians", recorder.barbarianDefenses[owner][type]);
                    each.put("defensesFromBarbariansHeld", recorder.barbarianDefensesHeld[owner][type]);
                }
            }
        }
    }

    private void cities(World world, Recorder recorder) {
        GridTopology grid = world.map().grid();
        ArrayNode cities = result.putArray("cities");
        for (int city = 0; city < world.cityCount(); city++) {
            ObjectNode node = cities.addObject();
            node.put("name", world.cityName(city));
            node.put("owner", recorder.label(world.cityOwner(city)));
            node.put("founded", world.cityFoundedTurn(city));
            node.put("population", world.cityPopulation(city));
            node.put("culture", world.cityCulture(city));
            node.put("x", grid.x(world.cityTile(city)));
            node.put("y", grid.y(world.cityTile(city)));
            node.put("producing", world.cityConstruction(city) != World.NONE
                    ? world.buildings().get(world.cityConstruction(city)).id()
                    : world.cityBuild(city) != World.NONE ? world.unitTypes().get(world.cityBuild(city)).id() : "-");
            // Ряды города в моменты sampleTurns; null — города ещё не было.
            String[] names = {"population", "foodSurplus", "shields", "commerce", "producing"};
            List<Object[]> samples = recorder.citySamples.getOrDefault(world.cityTile(city), List.of());
            ObjectNode series = node.putObject("series");
            for (int value = 0; value < names.length; value++) {
                ArrayNode values = series.putArray(names[value]);
                for (int sample = 0; sample < recorder.sampleTurns.size(); sample++) {
                    Object[] at = sample < samples.size() ? samples.get(sample) : null;
                    values.addPOJO(at == null ? null : at[value]);
                }
            }
            ArrayNode buildings = node.putArray("buildings");
            for (int building = 0; building < world.buildings().size(); building++) {
                if (world.hasBuilding(city, building)) {
                    buildings.add(world.buildings().get(building).id());
                }
            }
        }
    }

    /** Вехи расселения: когда основан последний город и на каком ходу занята такая доля суши. */
    private void milestones() {
        ObjectNode node = result.putObject("milestones");
        node.put("lastCityFounded", recorder.lastCityTurn);
        ObjectNode last = node.putObject("lastCityFoundedBy");
        for (int player = 0; player < recorder.players; player++) {
            last.put(recorder.label(player), recorder.lastCityTurnOf[player]);
        }
        ObjectNode claimed = node.putObject("landClaimedPercentOnTurn");
        for (int mark = 0; mark < Recorder.CLAIM_MARKS.length; mark++) {
            if (recorder.claimTurn[mark] > 0) {
                claimed.put(String.valueOf(Recorder.CLAIM_MARKS[mark]), recorder.claimTurn[mark]);
            }
        }
        node.put("landTiles", recorder.land);
        node.put("freeLandAtEnd", recorder.freeLand());
    }

    /**
     * Наука по игрокам: все технологии по порядку изучения с ходом и эпохой, ход перехода в каждую эпоху и
     * сколько ходов ушло на каждую технологию — из событий {@code tech} и {@code era} журнала.
     */
    private void science() {
        ObjectNode science = result.putObject("science");
        for (int player = 0; player < recorder.players; player++) {
            String label = recorder.label(player);
            ObjectNode node = science.putObject(label);
            ObjectNode eras = JSON.createObjectNode();
            ArrayNode techs = JSON.createArrayNode();
            int previous = 0;
            for (java.util.Map<String, Object> event : recorder.events) {
                if (!label.equals(event.get("player"))) {
                    continue;
                }
                int turn = (Integer) event.get("turn");
                if ("era".equals(event.get("type"))) {
                    eras.put(String.valueOf(event.get("era")), turn);
                } else if ("tech".equals(event.get("type"))) {
                    ObjectNode tech = techs.addObject();
                    tech.put("turn", turn);
                    tech.put("tech", (String) event.get("tech"));
                    tech.put("era", (Integer) event.get("era"));
                    tech.put("turns", turn - previous);
                    previous = turn;
                }
            }
            node.put("learned", techs.size());
            node.put("era", dev.game4x.core.rules.ResearchRules.era(world, player));
            node.set("eraOnTurn", eras);
            node.set("techs", techs);
        }
    }

    /** Что осталось к концу: лагеря варваров, поселенцы без города, руины. */
    private void leftovers() {
        GridTopology grid = world.map().grid();
        ArrayNode camps = result.putArray("campsLeft");
        for (int camp = 0; camp < world.campCount(); camp++) {
            int tile = world.campTile(camp);
            int guards = 0;
            for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
                guards++;
            }
            ObjectNode node = camps.addObject();
            node.put("x", grid.x(tile));
            node.put("y", grid.y(tile));
            node.put("units", guards);
            node.put("terrain", world.map().terrainAt(tile).id());
        }
        ArrayNode settlers = result.putArray("settlersLeft");
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) < recorder.players
                    && world.unitDef(unit).tags().contains(dev.game4x.core.rules.UnitRules.TAG_FOUNDS_CITY)) {
                int tile = world.unitTile(unit);
                ObjectNode node = settlers.addObject();
                node.put("player", recorder.label(world.unitOwner(unit)));
                node.put("x", grid.x(tile));
                node.put("y", grid.y(tile));
                node.put("in", world.cityAt(tile) == World.NONE ? "field" : world.cityName(world.cityAt(tile)));
                node.put("order", dev.game4x.core.data.UnitOrder.values()[world.unitOrder(unit)].name());
            }
        }
        ArrayNode ruins = result.putArray("ruins");
        for (int ruin = 0; ruin < world.ruinCount(); ruin++) {
            ObjectNode node = ruins.addObject();
            node.put("turn", world.ruinTurn(ruin));
            node.put("city", world.ruinName(ruin));
            node.put("of", recorder.label(world.ruinVictim(ruin)));
            node.put("by", recorder.label(world.ruinBy(ruin)));
        }
    }

    private void criteria(Recorder recorder) {
        ArrayNode verdicts = result.putArray("criteria");
        for (PlaytestSpec.Criterion criterion : spec.criteria()) {
            int sample = recorder.sampleTurns.size() - 1;
            for (int i = 0; criterion.turn() != null && i < recorder.sampleTurns.size(); i++) {
                if (recorder.sampleTurns.get(i) <= criterion.turn()) {
                    sample = i;
                }
            }
            ObjectNode node = verdicts.addObject();
            node.put("metric", criterion.metric());
            node.put("turn", recorder.sampleTurns.get(sample));
            if (criterion.min() != null) {
                node.put("min", criterion.min());
            }
            if (criterion.max() != null) {
                node.put("max", criterion.max());
            }
            boolean pass;
            if (criterion.metric().startsWith("world.")) {
                Metric.Global metric = Metric.Global.of(criterion.metric().substring(6));
                int value = recorder.globalSamples.get(sample)[metric.ordinal()];
                node.put("value", value);
                pass = within(criterion, value);
            } else {
                Metric metric = Metric.of(criterion.metric());
                node.put("player", criterion.player());
                CivDef namedCiv = List.of("*", "any", "sum").contains(criterion.player()) ? null
                        : biq.civ(criterion.player());
                ObjectNode values = node.putObject("values");
                int sum = 0;
                int ok = 0;
                int named = 0;
                boolean found = false;
                for (int player = 0; player < recorder.players; player++) {
                    int value = recorder.samples.get(sample)[player][metric.ordinal()];
                    values.put(recorder.label(player), value);
                    sum += value;
                    ok += within(criterion, value) ? 1 : 0;
                    if (recorder.world.playerCiv(player) == namedCiv) {
                        named = value;
                        found = true;
                    }
                }
                pass = switch (criterion.player()) {
                    case "*" -> ok == recorder.players;
                    case "any" -> ok > 0;
                    case "sum" -> within(criterion, sum);
                    default -> {
                        if (!found) {
                            throw new IllegalArgumentException("Criterion on " + criterion.metric()
                                    + " names player " + criterion.player() + ", who is not in the game");
                        }
                        yield within(criterion, named);
                    }
                };
            }
            node.put("pass", pass);
            passed &= pass;
        }
    }

    private static boolean within(PlaytestSpec.Criterion criterion, int value) {
        return (criterion.min() == null || value >= criterion.min())
                && (criterion.max() == null || value <= criterion.max());
    }
}
