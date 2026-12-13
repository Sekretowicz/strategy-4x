package dev.game4x.playtest;

import dev.game4x.civ3.Civ3Ruleset;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Описание партии плейтеста: всё, чем один прогон отличается от другого. Имена цивилизаций и юнитов — из
 * {@code biq/conquests.biq} (id или название), их проверяет {@link Civ3Ruleset}.
 *
 * @param name       имя спеки — им называются файлы отчёта
 * @param seeds      по партии на каждое число: оно задаёт и карту, и кубики
 * @param size       сторона карты в координатах сетки (ромбы, заворот по X)
 * @param civs       цивилизации игроков по порядку
 * @param startUnits типы юнитов, которые каждый игрок получает на стартовой клетке; {@code null} — как в файле
 *                   ({@link PlaytestRun#startUnits}: «Start Unit 1/2» правил, экспансионистам ещё «Scout»)
 * @param turns      предел ходов
 * @param every      раз во сколько ходов снимать метрики
 * @param barbarians агрессивность варваров (0 — нет, 50, 100, 150, 200 — уровни Civ3); {@code null} — как в файле
 * @param peace      между игроками мир навсегда — воюют только с варварами
 * @param victory    действуют ли условия победы из файла (без них партия идёт до предела ходов)
 * @param untilSettled остановиться, когда расселение кончилось: столько ходов подряд нет новых городов и ни у
 *                   кого нет поселенца; {@code null} — играть до предела ходов
 * @param untilClaimed остановиться, когда в чьих-то границах столько процентов суши (100 — ничьих клеток не
 *                   осталось); {@code null} — играть до предела ходов
 * @param untilFull  остановиться, когда мест под город не осталось ни у кого — по мерке, по которой ИИ решает,
 *                   что расселяться некуда ({@code WarDecision.freeLand}); на сохранении этого хода
 *                   ({@code s4x.save}) начинаются партии «после расселения»
 * @param map        параметры генератора карты
 * @param criteria   критерии успеха
 * @param wins       какими победами партия может кончиться — выбор при начале партии, как в оригинале (в
 *                   {@code .biq} режимы не включены): имена {@code VictoryParams.Mode} строчными ({@code conquest},
 *                   {@code domination}) и {@code time} — победа по времени на пределе ходов файла; невыбранные
 *                   выключены, пороги и цены — из файла; {@code null} — условия файла как есть. Только при
 *                   {@code victory}
 * @param log        что попадает в отчёт ({@link LogSpec}); {@code null} — всё
 * @param saveEvery  сохранять партию каждые столько ходов ({@code <имя>-t<ход>.save}); {@code null} — нет
 * @param mapEvery   картинка карты каждые столько ходов ({@code <имя>-t<ход>.png}); {@code null} — только в конце
 */
public record PlaytestSpec(String name, long[] seeds, int size, List<String> civs, List<String> startUnits,
                           int turns, int every, Integer barbarians, boolean peace, Boolean victory,
                           Integer untilSettled, Integer untilClaimed, Boolean untilFull, MapSpec map,
                           List<Criterion> criteria, List<String> wins, LogSpec log, Integer saveEvery,
                           Integer mapEvery) {

    /**
     * Что из записанного попадает в отчёт. Запись идёт полностью (сохранение и вердикты от фильтра не зависят),
     * фильтр — на выходе; только {@code oracle} выключает сам счёт, он дорогой.
     *
     * @param metrics   метрики игрока в рядах {@code series}; {@code null} — все. Метрики выжимки
     *                  ({@link Metric#REQUIRED}) и критериев остаются всегда
     * @param events    типы событий журнала ({@link Recorder#EVENT_TYPES}); {@code null} — все
     * @param decisions виды записей журнала решений ({@link Recorder#DECISION_KINDS}); {@code null} — все
     * @param players   цивилизации, чьи события и решения пишутся; {@code null} — все. События без игрока
     *                  остаются; на ряды метрик не действует
     * @param from      первый ход событий и решений; {@code null} — с начала
     * @param to        последний ход событий и решений; {@code null} — до конца
     * @param cities    ряды каждого города ({@code cities[].series}); {@code null} — да
     * @param oracle    сверка жителей с точным перебором ({@code oracle_*}); {@code null} — да
     */
    public record LogSpec(List<String> metrics, List<String> events, List<String> decisions, List<String> players,
                          Integer from, Integer to, Boolean cities, Boolean oracle) {

        static final LogSpec ALL = new LogSpec(null, null, null, null, null, null, null, null);

        public LogSpec {
            metrics = metrics == null ? null : List.copyOf(metrics);
            events = events == null ? null : List.copyOf(events);
            decisions = decisions == null ? null : List.copyOf(decisions);
            players = players == null ? null : List.copyOf(players);
            cities = cities == null || cities;
            oracle = oracle == null || oracle;
            for (String metric : metrics == null ? List.<String>of() : metrics) {
                if (Metric.of(metric) == null) {
                    throw new IllegalArgumentException("Unknown metric " + metric + " in log");
                }
            }
            for (String type : events == null ? List.<String>of() : events) {
                if (!Recorder.EVENT_TYPES.contains(type)) {
                    throw new IllegalArgumentException("Unknown event " + type + " in log; known: "
                            + Recorder.EVENT_TYPES);
                }
            }
            for (String kind : decisions == null ? List.<String>of() : decisions) {
                if (!Recorder.DECISION_KINDS.contains(kind)) {
                    throw new IllegalArgumentException("Unknown decision " + kind + " in log; known: "
                            + Recorder.DECISION_KINDS);
                }
            }
        }

        /** Ход {@code turn} в окне {@code from..to}. */
        boolean turn(int turn) {
            return (from == null || turn >= from) && (to == null || turn <= to);
        }
    }

    /** Параметры генератора карты; ноль или пропуск — умолчание. */
    public record MapSpec(Integer continents, Integer land, Integer islands, Integer waters, Integer hills,
                          Integer mountains, Integer wetness, Integer temperature, Integer bonus) {

        static final MapSpec DEFAULT = new MapSpec(null, null, null, null, null, null, null, null, null);

        public MapSpec {
            continents = continents == null ? 1 : continents;
            land = land == null ? 40 : land;
            islands = islands == null ? 100 : islands;
            waters = waters == null ? 125 : waters;
            hills = hills == null ? 14 : hills;
            mountains = mountains == null ? 6 : mountains;
            wetness = wetness == null ? 20 : wetness;
            temperature = temperature == null ? -20 : temperature;
            bonus = bonus == null ? 100 : bonus;
        }
    }

    /**
     * Критерий успеха: метрика на ходу {@code turn} должна лежать между {@code min} и {@code max}.
     *
     * @param metric имя метрики игрока ({@code cities}) или мира ({@code world.camps})
     * @param player {@code "*"} (по умолчанию) — у каждого игрока, {@code "any"} — хотя бы у одного,
     *               {@code "sum"} — в сумме, иначе цивилизация; метрикам мира не нужен
     * @param turn   ход замера; {@code null} — последний замер партии
     */
    public record Criterion(String metric, String player, Integer turn, Integer min, Integer max) {

        public Criterion {
            if (metric == null || metric.isBlank()) {
                throw new IllegalArgumentException("Criterion without a metric");
            }
            if (min == null && max == null) {
                throw new IllegalArgumentException("Criterion on " + metric + " has neither min nor max");
            }
            player = player == null ? "*" : player;
        }
    }

    /** Подмены и запись спеки — через дерево JSON: поля спеки перечислены в одном месте — в самом record. */
    private static final ObjectMapper TREE = JsonMapper.builder().enable(JsonReadFeature.ALLOW_JAVA_COMMENTS).build();

    public PlaytestSpec {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Spec without a name");
        }
        if (civs == null || civs.isEmpty()) {
            throw new IllegalArgumentException("Spec " + name + " names no civilizations");
        }
        seeds = seeds == null || seeds.length == 0 ? new long[] {1} : seeds.clone();
        size = size == 0 ? 80 : size;
        civs = List.copyOf(civs);
        startUnits = startUnits == null ? null : List.copyOf(startUnits);
        turns = turns == 0 ? 200 : turns;
        every = every == 0 ? 10 : every;
        victory = victory == null || victory;
        untilFull = untilFull != null && untilFull;
        map = map == null ? MapSpec.DEFAULT : map;
        criteria = criteria == null ? List.of() : List.copyOf(criteria);
        wins = wins == null ? null : List.copyOf(wins);
        for (String win : wins == null ? List.<String>of() : wins) {
            if (!WINS.contains(win)) {
                throw new IllegalArgumentException("Unknown victory " + win + ", known: " + WINS);
            }
        }
        log = log == null ? LogSpec.ALL : log;
        if (saveEvery != null && saveEvery <= 0 || mapEvery != null && mapEvery <= 0) {
            throw new IllegalArgumentException("saveEvery and mapEvery are positive or absent");
        }
    }

    /** Имена побед в {@code wins}: режимы {@code VictoryParams.Mode} строчными и {@code time}. */
    public static final List<String> WINS = winNames();

    private static List<String> winNames() {
        List<String> names = new java.util.ArrayList<>();
        for (dev.game4x.core.data.VictoryParams.Mode mode : dev.game4x.core.data.VictoryParams.Mode.values()) {
            names.add(mode.name().toLowerCase(java.util.Locale.ROOT));
        }
        names.add(TIME);
        return List.copyOf(names);
    }

    /** Победа по времени: на пределе ходов файла побеждает лучший по очкам победы или по счёту. */
    public static final String TIME = "time";

    /** Читает спеку; в файле допустимы комментарии, неизвестное поле — ошибка. */
    public static PlaytestSpec load(Path file) {
        ObjectMapper mapper = JsonMapper.builder().enable(JsonReadFeature.ALLOW_JAVA_COMMENTS).build();
        try {
            return mapper.readValue(file.toFile(), PlaytestSpec.class);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read spec " + file + ": " + e.getMessage(), e);
        }
    }

    /**
     * Та же спека с одним параметром, заданным из командной строки: ключ — из {@link #OVERRIDES}, значение —
     * строкой ({@code seeds} — {@code 1,4,9} и диапазоны {@code 1-5}; {@code settled}, {@code claimed},
     * {@code saves}, {@code maps} — число или {@code off}; флаги — {@code on}/{@code off}).
     */
    public PlaytestSpec with(String key, String value) {
        ObjectNode tree = TREE.valueToTree(this);
        switch (key) {
            case "seeds" -> {
                ArrayNode list = tree.putArray("seeds");
                for (long seed : seeds(value)) {
                    list.add(seed);
                }
            }
            case "civs", "wins" -> {
                if (key.equals("wins")) {
                    // Названные победы включают победу и в спеке, где она выключена; «off» — победы нет.
                    tree.put("victory", !value.equals("off"));
                    if (value.equals("all") || value.equals("off")) {
                        tree.putNull("wins");
                        break;
                    }
                }
                ArrayNode list = tree.putArray(key);
                for (String part : value.split(",")) {
                    list.add(part.trim());
                }
            }
            case "size", "turns", "every" -> tree.put(key, Integer.parseInt(value.trim()));
            case "barbarians" -> tree.put(key, Integer.valueOf(value.trim()));
            case "peace", "victory" -> tree.put(key, on(value));
            case "full" -> tree.put("untilFull", on(value));
            case "settled", "claimed", "saves", "maps" -> {
                String field = switch (key) {
                    case "settled" -> "untilSettled";
                    case "claimed" -> "untilClaimed";
                    case "saves" -> "saveEvery";
                    default -> "mapEvery";
                };
                if (value.equals("off")) {
                    tree.putNull(field);
                } else {
                    tree.put(field, Integer.parseInt(value.trim()));
                }
            }
            default -> throw new IllegalArgumentException("Unknown playtest parameter " + key);
        }
        try {
            return TREE.treeToValue(tree, PlaytestSpec.class);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot set " + key + " to " + value + ": " + e.getMessage(), e);
        }
    }

    /** Список seed'ов: числа через запятую и диапазоны «от-до» ({@code 1-5,9}), без повторов, по порядку записи. */
    public static long[] seeds(String value) {
        java.util.LinkedHashSet<Long> list = new java.util.LinkedHashSet<>();
        for (String part : value.split(",")) {
            String item = part.trim();
            if (item.isEmpty()) {
                continue;
            }
            int dash = item.indexOf('-', 1);
            if (dash < 0) {
                list.add(Long.parseLong(item));
                continue;
            }
            long from = Long.parseLong(item.substring(0, dash).trim());
            long to = Long.parseLong(item.substring(dash + 1).trim());
            if (to < from || to - from > 10_000) {
                throw new IllegalArgumentException("Bad seed range " + item);
            }
            for (long seed = from; seed <= to; seed++) {
                list.add(seed);
            }
        }
        if (list.isEmpty()) {
            throw new IllegalArgumentException("No seeds in \"" + value + "\"");
        }
        long[] seeds = new long[list.size()];
        int i = 0;
        for (long seed : list) {
            seeds[i++] = seed;
        }
        return seeds;
    }

    /** Пишет спеку файлом, который читает {@link #load}. */
    public void save(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        TREE.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), this);
    }

    /** Параметры, которые можно задать из командной строки. */
    public static final List<String> OVERRIDES = List.of("seeds", "size", "civs", "turns", "every", "barbarians",
            "peace", "victory", "wins", "settled", "claimed", "full", "saves", "maps");

    /** Параметры, которые можно сменить у сохранённой партии: предел ходов, шаг замера и условия конца. */
    public static final List<String> AFTER_LOAD = List.of("turns", "every", "settled", "claimed", "full");

    private static boolean on(String value) {
        return switch (value) {
            case "on", "true" -> true;
            case "off", "false" -> false;
            default -> throw new IllegalArgumentException("Expected on or off, got " + value);
        };
    }
}
