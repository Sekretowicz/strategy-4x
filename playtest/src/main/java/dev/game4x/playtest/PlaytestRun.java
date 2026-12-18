package dev.game4x.playtest;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.JsonNode;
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
import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.ai.WarDecision;
import dev.game4x.core.view.WorldEvents;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import dev.game4x.core.world.WorldSave;
import dev.game4x.core.util.SeededRandom;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Одна партия плейтеста: мир из {@link BiqRules} и генератора карты, ходы ИИ, замеры, вердикты по критериям.
 * Итог — дерево JSON ({@link #result()}): в нём всё, что нужно для разбора партии без повторного прогона.
 * <p>
 * Партию играет либо ИИ целиком ({@link #play}), либо человек в прототипе ({@link #start} с номером игрока):
 * клиент сам ходит и доигрывает конец хода, а запись зовёт по шагам — {@link #turnStarting()} в начале хода,
 * {@link #turnPlayed()} после конца хода, {@link #note} для комментария. Мир тот же, что у ИИ с тем же seed.
 * <p>
 * Партию можно сохранить ({@link #save}) и продолжить ({@link #resume}): человеком в прототипе или ИИ
 * ({@link #playOn()}) — она пойдёт так же, как без перерыва, с той же записью.
 */
public final class PlaytestRun {

    static final ObjectMapper JSON = new ObjectMapper();
    /** Запись в сохранении — по полям, без геттеров: {@code transient} у {@link Recorder} не сохраняется. */
    private static final ObjectMapper STATE = new ObjectMapper()
            .setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.NONE)
            .setVisibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY);
    private static final int SAVE_MAGIC = 0x53345850; // "S4XP"
    private static final int SAVE_VERSION = 1;

    private final PlaytestSpec spec;
    private final long seed;
    private final BiqRules biq;
    /** Всё, что известно до первого хода: откуда правила, кто играет, подмены. */
    private final ObjectNode header = JSON.createObjectNode();
    private ObjectNode result;
    private boolean passed = true;
    private World world;
    private Recorder recorder;
    private int played;
    private String end = "turn limit";
    private ObjectNode crash;
    /** Кубики партии: и ИИ, и боёв человека; состояние уходит в сохранение. */
    private SeededRandom random;
    /** Что загрузка сохранения не нашла в файле или в коде ({@link #resume}); у новой партии пусто. */
    private WorldSave.Loaded loaded = new WorldSave.Loaded(List.of(), List.of());
    /** Наблюдатель партии ИИ ({@link #play(PlaytestSpec, long, BiqRules, Watch)}). */
    private Watch watch = run -> true;

    private PlaytestRun(PlaytestSpec spec, long seed, BiqRules biq) {
        this.spec = spec;
        this.seed = seed;
        this.biq = biq;
    }

    /** Играет партию спеки с этим seed. */
    public static PlaytestRun play(PlaytestSpec spec, long seed, BiqRules biq) {
        return play(spec, seed, biq, run -> true);
    }

    /**
     * Играет партию спеки с этим seed, показывая каждый ход наблюдателю: прогресс в окне запуска, сохранения и
     * картинки по ходу партии ({@link #snapshots}), остановка.
     */
    public static PlaytestRun play(PlaytestSpec spec, long seed, BiqRules biq, Watch watch) {
        PlaytestRun run = new PlaytestRun(spec, seed, biq);
        run.setUp(World.NONE);
        run.watch = watch;
        run.play(false);
        return run;
    }

    /**
     * Мир партии до первого хода — тот же, что у {@link #play} с этим seed: для мини-карты окна запуска. Имена спеки
     * проверяются так же, как у партии.
     */
    public static World preview(PlaytestSpec spec, long seed, BiqRules biq) {
        PlaytestRun run = new PlaytestRun(spec, seed, biq);
        run.setUp(World.NONE);
        return run.world;
    }

    /**
     * Наблюдатель партии ИИ: зовётся в начале каждого хода, после {@link #turnStarting()} — в этот момент партию
     * можно сохранить так же, как прототип ({@link #save}). Не меняет мир.
     */
    @FunctionalInterface
    public interface Watch {
        /** @return играть дальше; {@code false} — остановить партию (конец — {@code stopped}) */
        boolean turn(PlaytestRun run);

        /** Сначала этот наблюдатель, потом {@code next}; партия идёт дальше, только если оба согласны. */
        default Watch then(Watch next) {
            return run -> turn(run) & next.turn(run);
        }
    }

    /**
     * Наблюдатель, который по ходу партии пишет в {@code dir} сохранения ({@code <base>-t<ход>.save}, каждые
     * {@code saveEvery} ходов спеки) и картинки карты ({@code <base>-t<ход>.png}, каждые {@code mapEvery}). Ход в
     * имени — сколько ходов сыграно.
     */
    public static Watch snapshots(Path dir, String base) {
        return run -> {
            int played = run.played;
            Integer saves = run.spec.saveEvery();
            Integer maps = run.spec.mapEvery();
            try {
                if (played > 0 && saves != null && played % saves == 0) {
                    run.save(dir.resolve(base + "-t" + played + ".save"));
                }
                if (played > 0 && maps != null && played % maps == 0) {
                    Files.createDirectories(dir);
                    MapImage.write(run.world, dir.resolve(base + "-t" + played + ".png"));
                }
            } catch (IOException e) {
                throw new java.io.UncheckedIOException("Cannot write a snapshot of " + base, e);
            }
            return true;
        };
    }

    /**
     * Партия спеки с этим seed, которую играет человек за игрока {@code human}: тот же мир, что у {@link #play},
     * замер после каждого хода. Ходит клиент; он же зовёт {@link #turnStarting()} и {@link #turnPlayed()} и слушает
     * мир вместе с записью ({@link #events()}, {@link #trace()}). Первый ход уже начат: {@link #turnStarting()} —
     * после каждого {@link #turnPlayed()}.
     */
    public static PlaytestRun start(PlaytestSpec spec, long seed, BiqRules biq, int human) {
        PlaytestRun run = new PlaytestRun(spec.with("every", "1"), seed, biq);
        run.setUp(human);
        run.turnStarting();
        return run;
    }

    /**
     * Партия из сохранения ({@link #save}): мир строится заново из спеки и seed, как у новой партии, и поверх него
     * кладутся сохранённые мир, запись и кубики. Дальше партия идёт так же, как шла бы без перерыва: человек
     * продолжает ход в прототипе, ИИ доигрывает её {@link #playOn()}. Новый ход не начинается: сохранение сделано
     * уже после {@link #turnStarting()}.
     *
     * @throws WorldSave.Mismatch мир из спеки не тот, что в сохранении (сменились генератор карты или правила)
     */
    /**
     * Заголовок сохранения без мира — для списка сохранений в окне запуска: {@code specification}, {@code seed},
     * {@code human} (номер игрока или -1), {@code played} (сыгранных ходов), {@code end}. Мира не строит.
     */
    public static JsonNode saveHeader(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != SAVE_MAGIC) {
                throw new WorldSave.Mismatch("Not a saved playtest game: " + file);
            }
            int version = in.readInt();
            if (version != SAVE_VERSION) {
                throw new WorldSave.Mismatch("Saved game version " + version + ", this code reads " + SAVE_VERSION);
            }
            byte[] json = new byte[in.readInt()];
            in.readFully(json);
            ObjectNode state = (ObjectNode) JSON.readTree(json);
            state.remove("recorder");
            return state;
        }
    }

    /**
     * Под каким именем идёт дальше партия, загруженная из {@code save}: автосохранение ({@code <имя>.save}, рядом его
     * отчёт {@code <имя>.json}) — под тем же, его отчёт продолжается; любое другое (снимок хода, «Save as…», копия) —
     * веткой {@code <имя>-<stamp>}, чтобы следующий ход не переписал загруженный файл.
     */
    public static String continuedName(Path save, String stamp) {
        String name = save.getFileName().toString().replaceFirst("\\.save$", "");
        return Files.isRegularFile(save.resolveSibling(name + ".json")) ? name : name + "-" + stamp;
    }

    public static PlaytestRun resume(Path file, BiqRules biq) throws IOException {
        return resume(file, biq, java.util.Map.of());
    }

    /**
     * Партия из сохранения с другими условиями конца: {@code change} — параметры {@link PlaytestSpec#AFTER_LOAD}
     * (ключ — значение, как из командной строки). Сохранение, снятое на ходу, когда мест под город не осталось
     * ({@code untilFull}), иначе кончилось бы на первом же ходу, поэтому без {@code full} в {@code change} это
     * условие у него выключается.
     */
    public static PlaytestRun resume(Path file, BiqRules biq, java.util.Map<String, String> change)
            throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != SAVE_MAGIC) {
                throw new WorldSave.Mismatch("Not a saved playtest game: " + file);
            }
            int version = in.readInt();
            if (version != SAVE_VERSION) {
                throw new WorldSave.Mismatch("Saved game version " + version + ", this code reads " + SAVE_VERSION);
            }
            byte[] json = new byte[in.readInt()];
            in.readFully(json);
            JsonNode state = JSON.readTree(json);
            PlaytestSpec spec = JSON.treeToValue(state.get("specification"), PlaytestSpec.class);
            if (state.get("end").asText().equals("full") && !change.containsKey("full")) {
                spec = spec.with("full", "off");
            }
            for (java.util.Map.Entry<String, String> entry : new java.util.TreeMap<>(change).entrySet()) {
                if (!PlaytestSpec.AFTER_LOAD.contains(entry.getKey())) {
                    throw new IllegalArgumentException(entry.getKey() + " cannot change in a saved game; can: "
                            + PlaytestSpec.AFTER_LOAD);
                }
                spec = spec.with(entry.getKey(), entry.getValue());
            }
            PlaytestRun run = new PlaytestRun(spec, state.get("seed").asLong(), biq);
            run.setUp(state.get("human").asInt());
            run.loaded = WorldSave.read(run.world, in);
            STATE.readerForUpdating(run.recorder).readValue(state.get("recorder"));
            run.recorder.loaded();
            run.played = state.get("played").asInt();
            run.end = state.get("end").asText();
            run.crash = state.has("crash") ? (ObjectNode) state.get("crash") : null;
            run.random = new SeededRandom(state.get("random").asLong());
            return run;
        }
    }

    /**
     * Сохраняет партию: спеку, seed, мир, запись и кубики. Файл пишется рядом и подменяет старый одним шагом —
     * упавшая на середине запись не портит прошлое сохранение.
     */
    public void save(Path file) throws IOException {
        ObjectNode state = JSON.createObjectNode();
        state.set("specification", JSON.valueToTree(spec));
        state.put("seed", seed);
        state.put("human", recorder.human);
        state.put("played", played);
        state.put("end", end);
        state.put("random", random.state());
        if (crash != null) {
            state.set("crash", crash);
        }
        state.set("recorder", STATE.valueToTree(recorder));
        byte[] json = JSON.writeValueAsBytes(state);
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(Files.newOutputStream(part))))) {
            out.writeInt(SAVE_MAGIC);
            out.writeInt(SAVE_VERSION);
            out.writeInt(json.length);
            out.write(json);
            WorldSave.write(world, out);
        }
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Поля мира, которых не было в файле сохранения (оно старше кода): они остались как в новом мире. */
    public WorldSave.Loaded loaded() {
        return loaded;
    }

    /** Кубики партии: ими же бросает клиент, который ходит за человека, — тогда сохранение продолжит их. */
    public SeededRandom random() {
        return random;
    }

    /** Партия из сохранения дальше без человека: ИИ ходит за всех до конца спеки. */
    public void playOn() {
        play(true);
    }

    /** Дерево отчёта на этот момент: собирается заново после каждого хода и комментария. */
    public ObjectNode result() {
        if (result == null) {
            result = report();
        }
        return result;
    }

    public PlaytestSpec spec() {
        return spec;
    }

    /** Ход, который сейчас играется (с единицы). */
    public int turn() {
        return played + 1;
    }

    /** Сколько ходов сыграно. */
    public int played() {
        return played;
    }

    /** Чем кончилась бы партия ИИ к этому ходу: {@code turn limit}, {@code settled}, {@code claimed}, {@code victory}. */
    public String end() {
        return end;
    }

    /** Слушатель событий мира, через который пишется партия; клиент ставит его вместе со своим. */
    public WorldEvents events() {
        return recorder;
    }

    /** Трасса военного ИИ, через которую пишутся бои и замыслы. */
    public MilitaryTrace trace() {
        return recorder;
    }

    /** ИИ {@code ai} пришёл к человеку со сделкой (в прототипе — стол торга в начале хода): событие {@code proposal}. */
    public void proposal(int ai, long[] items) {
        recorder.turn = turn();
        recorder.proposal(ai, recorder.human, items);
        result = null;
    }

    /**
     * Человек спросил ИИ {@code ai} о сделке на столе: событие {@code offer}.
     *
     * @param ask    {@code accept}, {@code counter} или {@code bid}
     * @param answer ответ ИИ: ступень {@code DealAi.Verdict} строчными, {@code reply} или {@code none}
     * @param reply  встречная сделка ИИ (на {@code counter} и {@code bid}); пусто — её нет
     */
    public void offer(int ai, long[] items, String ask, String answer, long[] reply) {
        recorder.turn = turn();
        recorder.offer(recorder.human, ai, items, ask, answer, reply);
        result = null;
    }

    /** Комментарий к ходу, который сейчас играется: событие {@code note} в журнале. */
    public void note(String text) {
        recorder.turn = turn();
        recorder.note(text);
        result = null;
    }

    /** Начало хода: что предложил бы ИИ до того, как игрок пошёл. */
    public void turnStarting() {
        recorder.turn = turn();
        recorder.turnStarting();
    }

    /**
     * Ход доигран (и конец хода тоже): инварианты, журнал, замер.
     *
     * @return кончилась бы партия ИИ на этом ходу (победа, расселение, занятая суша или предел ходов)
     */
    public boolean turnPlayed() {
        recorder.turn = turn();
        played++;
        WorldCheck.check(world, recorder::violation);
        recorder.turnPlayed();
        boolean won = world.winner() != World.NONE;
        boolean settled = spec.untilSettled() != null && recorder.lastCityTurn > 0
                && played - recorder.lastCityTurn >= spec.untilSettled() && !recorder.settlersLeft();
        boolean claimed = spec.untilClaimed() != null
                && (long) (recorder.land - recorder.freeLand()) * 100 >= (long) spec.untilClaimed() * recorder.land;
        boolean full = spec.untilFull() && full();
        if (played % spec.every() == 0 || won || settled || claimed || full || played == spec.turns()) {
            recorder.sample();
        }
        result = null;
        end = won ? "victory" : claimed ? "claimed" : full ? "full" : settled ? "settled" : "turn limit";
        return won || claimed || full || settled || played >= spec.turns();
    }

    /** Мест под город не осталось ни у кого — по мерке, по которой ИИ решает, что расселяться некуда. */
    private boolean full() {
        for (int player = 0; player < world.playerCount(); player++) {
            if (WarDecision.freeLand(world, player)) {
                return false;
            }
        }
        return true;
    }

    /** Критерии выполнены, партия не упала и инварианты мира держались. */
    public boolean passed() {
        result();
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

    /** Мир, заголовок отчёта и запись до первого хода. */
    private void setUp(int human) {
        // Все имена спеки — из файла правил: неизвестное имя здесь же и откажет.
        List<CivDef> civs = new ArrayList<>();
        for (String name : spec.civs()) {
            civs.add(biq.civ(name));
        }
        int[][] startTypes = new int[civs.size()][];
        for (int player = 0; player < civs.size(); player++) {
            List<String> names = startUnits(spec, biq, civs.get(player));
            startTypes[player] = new int[names.size()];
            for (int i = 0; i < names.size(); i++) {
                startTypes[player][i] = biq.unitIndex(names.get(i));
            }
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
        world = world(civs, startTypes, rules, human);
        biq.verify(world, rules);
        header(world, civs, rules);

        random = new SeededRandom(seed);
        recorder = new Recorder(world);
        recorder.checkOracle = spec.log().oracle();
        if (human != World.NONE) {
            recorder.human = human;
            header.put("human", recorder.label(human));
        }
        recorder.sample();
    }

    /**
     * Ходы ИИ до конца партии.
     *
     * @param started первый ход уже начат ({@link #turnStarting()} был до сохранения)
     */
    private void play(boolean started) {
        world.setEvents(recorder);
        Autoplay autoplay = new Autoplay(world, random, recorder, true);
        autoplay.afterPlayer(recorder::playerMoved);
        boolean over = played >= spec.turns();
        while (!over) {
            if (!started) {
                turnStarting();
            }
            started = false;
            if (!watch.turn(this)) {
                end = "stopped";
                break;
            }
            try {
                autoplay.playTurn();
            } catch (RuntimeException e) {
                end = "crash";
                crash = JSON.createObjectNode();
                crash.put("turn", turn());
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
            over = turnPlayed();
        }
        world.setEvents(null);
    }

    /** Отчёт о партии на этот момент: заголовок, итог, ряды, журнал, вердикты. */
    private ObjectNode report() {
        ObjectNode result = header.deepCopy();
        this.result = result;
        if (crash != null) {
            result.set("crash", crash);
        }
        if (world.winner() != World.NONE) {
            result.put("winner", recorder.label(world.winner()));
            // Вид победы: господство, завоевание, культура, очки, время или космос (VictoryRules.Win).
            result.put("win", dev.game4x.core.rules.VictoryRules.win(world).name().toLowerCase(java.util.Locale.ROOT));
        }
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
        result.set("choices", JSON.valueToTree(recorder.choices()));
        result.set("events", JSON.valueToTree(logged(recorder.events, "type", spec.log().events())));
        criteria(recorder);
        result.put("passed", passed);
        return result;
    }

    /**
     * Файлы партии в каталоге: {@code <base>.json} (отчёт), {@code .txt} (выжимка), {@code .decisions.jsonl} (журнал
     * решений, строка JSON на запись — его ищут grep'ом по городу, игроку или ходу) и {@code .png} (карта сейчас).
     *
     * @return выжимка
     */
    public String write(Path dir, String base) throws IOException {
        Files.createDirectories(dir);
        JSON.writerWithDefaultPrettyPrinter().writeValue(dir.resolve(base + ".json").toFile(), result());
        String summary = Summary.of(result());
        Files.writeString(dir.resolve(base + ".txt"), summary, StandardCharsets.UTF_8);
        StringBuilder lines = new StringBuilder();
        for (java.util.Map<String, Object> decision : logged(decisions(), "kind", spec.log().decisions())) {
            lines.append(JSON.writeValueAsString(decision)).append('\n');
        }
        Files.writeString(dir.resolve(base + ".decisions.jsonl"), lines, StandardCharsets.UTF_8);
        MapImage.write(world, dir.resolve(base + ".png"));
        return summary;
    }

    /** Метрика попадает в ряды: её назвал фильтр, её читает выжимка или критерий. */
    private boolean logged(Metric metric) {
        List<String> metrics = spec.log().metrics();
        if (metrics == null || metrics.contains(metric.key()) || Metric.REQUIRED.contains(metric)) {
            return true;
        }
        for (PlaytestSpec.Criterion criterion : spec.criteria()) {
            if (criterion.metric().equals(metric.key())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Записи журнала, которые пропускает фильтр спеки: вид ({@code field} — {@code type} или {@code kind}) из
     * {@code kinds}, ход в окне, игрок из названных (запись без игрока проходит).
     */
    private List<java.util.Map<String, Object>> logged(List<java.util.Map<String, Object>> entries, String field,
                                                       List<String> kinds) {
        PlaytestSpec.LogSpec log = spec.log();
        if (kinds == null && log.players() == null && log.from() == null && log.to() == null) {
            return entries;
        }
        List<String> players = log.players() == null ? null : playerLabels(log.players());
        List<java.util.Map<String, Object>> kept = new ArrayList<>();
        for (java.util.Map<String, Object> entry : entries) {
            if (kinds != null && !kinds.contains(String.valueOf(entry.get(field)))) {
                continue;
            }
            if (entry.get("turn") instanceof Integer turn && !log.turn(turn)) {
                continue;
            }
            if (players != null && !concerns(entry, players)) {
                continue;
            }
            kept.add(entry);
        }
        return kept;
    }

    /** Запись касается одного из игроков: он в {@code player}, {@code with} или {@code against}, или игрока нет. */
    private static boolean concerns(java.util.Map<String, Object> entry, List<String> players) {
        boolean anyone = false;
        for (String field : List.of("player", "with", "against")) {
            Object value = entry.get(field);
            if (value != null) {
                anyone = true;
                if (players.contains(String.valueOf(value))) {
                    return true;
                }
            }
        }
        return !anyone;
    }

    /** Метки игроков в отчёте ({@code Recorder.label}) по именам цивилизаций из файла; «barbarians» — варвары. */
    private List<String> playerLabels(List<String> names) {
        List<String> labels = new ArrayList<>();
        for (String name : names) {
            if (name.equalsIgnoreCase("barbarians")) {
                labels.add("barbarians");
                continue;
            }
            CivDef civ = biq.civ(name);
            for (int player = 0; player < world.playerCount(); player++) {
                if (world.playerCiv(player) == civ) {
                    labels.add(recorder.label(player));
                }
            }
        }
        return labels;
    }

    /** Правила файла с подменами, которые назвала спека; подмены записаны в отчёте. */
    private GameRules rules() {
        GameRules rules = biq.rules();
        ObjectNode overrides = header.putObject("ruleOverrides");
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
        } else if (spec.wins() != null) {
            // Только названные победы — включены, даже если файл их не включает (в conquests.biq режимов нет: их
            // выбирают при начале партии); прочие режимы выключены, предел ходов файла — только с «time».
            VictoryParams stock = rules.victory();
            int modes = 0;
            for (String name : spec.wins()) {
                if (!name.equals(PlaytestSpec.TIME)) {
                    modes |= VictoryParams.Mode.valueOf(name.toUpperCase(Locale.ROOT)).bit();
                }
            }
            int limit = spec.wins().contains(PlaytestSpec.TIME) ? stock.turnLimit() : 0;
            rules = rules.withVictory(new VictoryParams(modes, limit, stock.pointLimit(),
                    stock.citiesLost(), stock.cityCulture(), stock.civCulture(), stock.dominationLandPercent(),
                    stock.dominationPopulationPercent(), stock.wonderPoints(), stock.unitPoints(), stock.techPoints(),
                    stock.cityPoints(), stock.locationPoints(), stock.coalition()));
            overrides.put("victory", (spec.wins().isEmpty() ? "none" : String.join(",", spec.wins()))
                    + " only, turn limit " + limit + " (file modes "
                    + stock.modes() + ", limit " + stock.turnLimit() + "; domination " + stock.dominationLandPercent()
                    + "% land, " + stock.dominationPopulationPercent() + "% population)");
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

    /**
     * Стартовые юниты игрока этой цивилизации: названные спекой — всем одинаково, а без них — как в оригинале: «Start
     * Unit 1» и «Start Unit 2» правил файла, экспансионистам ещё «Scout». Добавки ИИ за уровень сложности
     * ({@code s4x.difficulty}) раздаёт {@link dev.game4x.core.ai.StartForces}.
     */
    static List<String> startUnits(PlaytestSpec spec, BiqRules biq, CivDef civ) {
        if (spec.startUnits() != null) {
            return spec.startUnits();
        }
        List<String> units = new ArrayList<>(biq.startUnits().units());
        if (biq.startUnits().scout() != null && civ.traits().contains(CivDef.EXPANSIONIST)) {
            units.add(biq.startUnits().scout());
        }
        return units;
    }

    private World world(List<CivDef> civs, int[][] startTypes, GameRules rules, int human) {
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
        // Уровень сложности партии: s4x.difficulty (окно запуска, run.cmd difficulty:N); без него — Regent.
        Integer level = Integer.getInteger("s4x.difficulty");
        if (level != null && level >= 0 && level < world.difficultyLevels().size()) {
            world.setDifficulty(level);
        }
        List<String> rulesStart = biq.startUnits().units();
        int start1 = rulesStart.size() > 0 ? biq.unitIndex(rulesStart.get(0)) : World.NONE;
        int start2 = rulesStart.size() > 1 ? biq.unitIndex(rulesStart.get(1)) : World.NONE;
        for (int player = 0; player < civs.size(); player++) {
            for (int type : startTypes[player]) {
                world.addUnit(type, player, generated.startTile(player));
            }
            if (spec.startUnits() == null && player != human) {
                dev.game4x.core.ai.StartForces.add(world, player, generated.startTile(player), start1, start2);
            }
            for (int other = player + 1; spec.peace() && other < civs.size(); other++) {
                DiplomacyRules.lock(world, player, other, false);
            }
        }
        return world;
    }

    /** Откуда взяты данные партии: файл правил, его сумма, что в нём, кто играет и чем. */
    private void header(World world, List<CivDef> civs, GameRules rules) {
        header.put("spec", spec.name());
        header.put("seed", seed);
        header.put("commit", commit());
        header.set("specification", JSON.valueToTree(spec));
        ObjectNode source = header.putObject("biq");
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
        ArrayNode players = header.putArray("players");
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
        // Стартовые юниты: общие из спеки или «как в файле» — тогда по цивилизации (разведчик экспансионистов).
        ArrayNode start = header.putArray("startUnits");
        java.util.TreeSet<String> listed = new java.util.TreeSet<>();
        for (CivDef civ : civs) {
            for (String name : startUnits(spec, biq, civ)) {
                if (listed.add(name)) {
                    start.add(unit(biq.unit(name)));
                }
            }
        }
        header.put("startUnitsFrom", spec.startUnits() == null
                ? "file (Start Unit 1, Start Unit 2; Scout for expansionists)" : "spec");
        ObjectNode barbarians = header.putObject("barbarians");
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
                if (!logged(metric)) {
                    continue;
                }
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
            // Ряды города в моменты sampleTurns; null — города ещё не было. Фильтр спеки может их выключить.
            String[] names = {"population", "foodSurplus", "shields", "commerce", "producing"};
            List<Object[]> samples = recorder.citySamples.getOrDefault(world.cityTile(city), List.of());
            if (spec.log().cities()) {
                ObjectNode series = node.putObject("series");
                for (int value = 0; value < names.length; value++) {
                    ArrayNode values = series.putArray(names[value]);
                    for (int sample = 0; sample < recorder.sampleTurns.size(); sample++) {
                        Object[] at = sample < samples.size() ? samples.get(sample) : null;
                        values.addPOJO(at == null ? null : at[value]);
                    }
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
