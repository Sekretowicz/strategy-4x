package dev.game4x.playtest;

import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Описание партии плейтеста: всё, чем один прогон отличается от другого. Имена цивилизаций и юнитов — из
 * {@code biq/conquests.biq} (id или название), их проверяет {@link BiqRules}.
 *
 * @param name       имя спеки — им называются файлы отчёта
 * @param seeds      по партии на каждое число: оно задаёт и карту, и кубики
 * @param size       сторона карты в координатах сетки (ромбы, заворот по X)
 * @param civs       цивилизации игроков по порядку
 * @param startUnits типы юнитов, которые каждый игрок получает на стартовой клетке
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
 * @param wins       какими победами из файла партия может кончиться — имена {@code VictoryParams.Mode} строчными
 *                   ({@code conquest}, {@code domination}); прочие режимы и предел ходов файла выключены, конец по
 *                   времени — {@code turns}; {@code null} — все условия файла. Только при {@code victory}
 */
public record PlaytestSpec(String name, long[] seeds, int size, List<String> civs, List<String> startUnits,
                           int turns, int every, Integer barbarians, boolean peace, Boolean victory,
                           Integer untilSettled, Integer untilClaimed, Boolean untilFull, MapSpec map,
                           List<Criterion> criteria, List<String> wins) {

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
        startUnits = startUnits == null ? List.of("settler", "worker") : List.copyOf(startUnits);
        turns = turns == 0 ? 200 : turns;
        every = every == 0 ? 10 : every;
        victory = victory == null || victory;
        untilFull = untilFull != null && untilFull;
        map = map == null ? MapSpec.DEFAULT : map;
        criteria = criteria == null ? List.of() : List.copyOf(criteria);
        wins = wins == null ? null : List.copyOf(wins);
    }

    /** Читает спеку; в файле допустимы комментарии, неизвестное поле — ошибка. */
    public static PlaytestSpec load(Path file) {
        ObjectMapper mapper = JsonMapper.builder().enable(JsonReadFeature.ALLOW_JAVA_COMMENTS).build();
        try {
            return mapper.readValue(file.toFile(), PlaytestSpec.class);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read spec " + file + ": " + e.getMessage(), e);
        }
    }

    /** Та же спека с одним параметром, заданным из командной строки. */
    public PlaytestSpec with(String key, String value) {
        return switch (key) {
            case "seeds" -> {
                String[] parts = value.split(",");
                long[] list = new long[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    list[i] = Long.parseLong(parts[i].trim());
                }
                yield new PlaytestSpec(name, list, size, civs, startUnits, turns, every, barbarians, peace, victory,
                        untilSettled, untilClaimed, untilFull, map, criteria, wins);
            }
            case "size" -> new PlaytestSpec(name, seeds, Integer.parseInt(value), civs, startUnits, turns, every,
                    barbarians, peace, victory, untilSettled, untilClaimed, untilFull, map, criteria, wins);
            case "civs" -> {
                List<String> list = new ArrayList<>();
                for (String part : value.split(",")) {
                    list.add(part.trim());
                }
                yield new PlaytestSpec(name, seeds, size, list, startUnits, turns, every, barbarians, peace, victory,
                        untilSettled, untilClaimed, untilFull, map, criteria, wins);
            }
            case "turns" -> new PlaytestSpec(name, seeds, size, civs, startUnits, Integer.parseInt(value), every,
                    barbarians, peace, victory, untilSettled, untilClaimed, untilFull, map, criteria, wins);
            case "every" -> new PlaytestSpec(name, seeds, size, civs, startUnits, turns, Integer.parseInt(value),
                    barbarians, peace, victory, untilSettled, untilClaimed, untilFull, map, criteria, wins);
            case "barbarians" -> new PlaytestSpec(name, seeds, size, civs, startUnits, turns, every,
                    Integer.valueOf(value), peace, victory, untilSettled, untilClaimed, untilFull, map, criteria, wins);
            case "peace" -> new PlaytestSpec(name, seeds, size, civs, startUnits, turns, every, barbarians,
                    on(value), victory, untilSettled, untilClaimed, untilFull, map, criteria, wins);
            case "victory" -> new PlaytestSpec(name, seeds, size, civs, startUnits, turns, every, barbarians, peace,
                    on(value), untilSettled, untilClaimed, untilFull, map, criteria, wins);
            case "settled" -> new PlaytestSpec(name, seeds, size, civs, startUnits, turns, every, barbarians, peace,
                    victory, value.equals("off") ? null : Integer.valueOf(value), untilClaimed, untilFull, map, criteria, wins);
            case "claimed" -> new PlaytestSpec(name, seeds, size, civs, startUnits, turns, every, barbarians, peace,
                    victory, untilSettled, value.equals("off") ? null : Integer.valueOf(value), untilFull, map, criteria, wins);
            case "full" -> new PlaytestSpec(name, seeds, size, civs, startUnits, turns, every, barbarians, peace,
                    victory, untilSettled, untilClaimed, on(value), map, criteria, wins);
            case "wins" -> {
                List<String> list = new ArrayList<>();
                for (String part : value.split(",")) {
                    list.add(part.trim());
                }
                yield new PlaytestSpec(name, seeds, size, civs, startUnits, turns, every, barbarians, peace, victory,
                        untilSettled, untilClaimed, untilFull, map, criteria, value.equals("all") ? null : list);
            }
            default -> throw new IllegalArgumentException("Unknown playtest parameter " + key);
        };
    }

    /** Параметры, которые можно задать из командной строки. */
    public static final List<String> OVERRIDES = List.of("seeds", "size", "civs", "turns", "every", "barbarians",
            "peace", "victory", "wins", "settled", "claimed", "full");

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
