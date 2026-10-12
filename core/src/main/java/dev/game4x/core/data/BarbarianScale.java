package dev.game4x.core.data;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Агрессивность варваров — одно число — и выводимые из него числа правил ({@link BarbarianParams}).
 *
 * <p>Шкала: {@link #NONE} (ноль и меньше) — варваров нет; {@link #ROAMING} = 100 — опорный уровень, на нём
 * каждое число равно своему {@link Curve#base()}; дальше шкала непрерывна и не ограничена сверху. Уровни
 * Civ3 — точки на ней через равные шаги в половину опорного: {@link #SEDENTARY}, {@link #ROAMING},
 * {@link #RESTLESS}, {@link #RAGING}.
 *
 * <p>Каждое число — степенная кривая {@code base × (a / 100)^exponent}, округлённая и зажатая в
 * {@code [min, max]}: положительная степень — растёт с агрессивностью, отрицательная — убывает (сроки в
 * ходах), ноль — не зависит. Кривая плавная и без порогов, а при агрессивности, стремящейся к нулю, число
 * лагерей уходит в ноль, а сроки — в бесконечность: «почти нет варваров» непрерывно переходит в «нет
 * варваров». Коэффициенты — данные ({@code data/rules/barbarians.json}).
 */
public record BarbarianScale(Curve campsPercent, Curve campGold, Curve campSpacing, Curve firstCampTurn,
                             Curve campTurns, Curve unitTurns, Curve raidSize, Curve raidRange,
                             Curve advancedPercent, Curve uprisingPercent, Curve uprisingSize, Curve uprisingDelay,
                             Curve sackGoldPercent, Curve shipTurns, Curve shipsPercent, Curve unitsPerPlayer,
                             Curve landTilesPerUnit, Curve attackPercent, Curve targetJitter) {

    /** Варваров нет. */
    public static final int NONE = 0;
    /** Civ3 «Sedentary»: вдвое спокойнее опорного уровня. */
    public static final int SEDENTARY = 50;
    /** Civ3 «Roaming» — опорный уровень: числа правил равны {@link Curve#base()}. */
    public static final int ROAMING = 100;
    /** Civ3 «Restless». */
    public static final int RESTLESS = 150;
    /** Civ3 «Raging». */
    public static final int RAGING = 200;

    /** Где стандартная шкала лежит в classpath: сборка {@code core} копирует туда {@code data/rules}. */
    private static final String RESOURCE = "/rules/barbarians.json";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    /**
     * Одно число как функция агрессивности.
     *
     * @param base     значение на опорном уровне {@link #ROAMING}
     * @param exponent степень: насколько сильно число следует за агрессивностью (1 — пропорционально,
     *                 −1 — обратно пропорционально, 0 — постоянно)
     * @param min      нижняя граница; в JSON можно не писать — ноль
     * @param max      верхняя граница; в JSON можно не писать — без границы
     */
    public record Curve(double base, double exponent, Integer min, Integer max) {

        public Curve {
            min = min == null ? 0 : min;
            max = max == null ? Integer.MAX_VALUE : max;
            if (base < 0 || min < 0 || min > max || Double.isNaN(exponent) || Double.isInfinite(exponent)) {
                throw new IllegalArgumentException("Bad barbarian curve: base " + base + ", exponent " + exponent
                        + ", min " + min + ", max " + max);
            }
        }

        public Curve(double base, double exponent) {
            this(base, exponent, null, null);
        }

        /**
         * Число при агрессивности {@code aggression} (больше нуля). {@code StrictMath}, а не {@code Math}:
         * результат не должен зависеть от машины.
         */
        public int at(int aggression) {
            double value = base * StrictMath.pow((double) aggression / ROAMING, exponent);
            long rounded = StrictMath.round(value);
            return (int) Math.max(min, Math.min(max, rounded));
        }
    }

    public BarbarianScale {
        if (Arrays.asList(campsPercent, campGold, campSpacing, firstCampTurn, campTurns, unitTurns, raidSize,
                raidRange, advancedPercent, uprisingPercent, uprisingSize, uprisingDelay, sackGoldPercent, shipTurns,
                shipsPercent, unitsPerPlayer, landTilesPerUnit, attackPercent, targetJitter).contains(null)) {
            throw new IllegalArgumentException("Every barbarian number needs a curve");
        }
    }

    /**
     * Числа правил при агрессивности {@code aggression}; типы юнитов приходят из правил, а не из шкалы.
     * Ноль и меньше — {@link BarbarianParams#NONE}.
     */
    public BarbarianParams params(int aggression, String basicUnit, String advancedUnit, String navalUnit) {
        if (aggression <= NONE) {
            return BarbarianParams.NONE;
        }
        return new BarbarianParams(basicUnit, advancedUnit, campsPercent.at(aggression), campGold.at(aggression),
                campSpacing.at(aggression), firstCampTurn.at(aggression), campTurns.at(aggression),
                unitTurns.at(aggression), raidSize.at(aggression), raidRange.at(aggression),
                advancedPercent.at(aggression), uprisingPercent.at(aggression), uprisingSize.at(aggression),
                uprisingDelay.at(aggression), sackGoldPercent.at(aggression), navalUnit, shipTurns.at(aggression),
                shipsPercent.at(aggression), unitsPerPlayer.at(aggression), landTilesPerUnit.at(aggression),
                attackPercent.at(aggression), targetJitter.at(aggression));
    }

    /** Все кривые по порядку полей — для проверок. */
    public List<Curve> curves() {
        return List.of(campsPercent, campGold, campSpacing, firstCampTurn, campTurns, unitTurns, raidSize, raidRange,
                advancedPercent, uprisingPercent, uprisingSize, uprisingDelay, sackGoldPercent, shipTurns,
                shipsPercent, unitsPerPlayer, landTilesPerUnit, attackPercent, targetJitter);
    }

    /** Шкала из файла (мод может положить свой {@code rules/barbarians.json}). */
    public static BarbarianScale load(Path file) {
        try {
            return MAPPER.readValue(Files.readString(file), BarbarianScale.class);
        } catch (IOException | IllegalArgumentException e) {
            throw new DataRegistry.DataLoadException("Invalid barbarian scale in " + file + ": " + e.getMessage(), e);
        }
    }

    /** Стандартная шкала — {@code data/rules/barbarians.json}, собранный в classpath модуля {@code core}. */
    public static BarbarianScale standard() {
        return Standard.SCALE;
    }

    /** Ленивая загрузка стандартной шкалы: один раз, при первом обращении. */
    private static final class Standard {
        static final BarbarianScale SCALE = read();

        private static BarbarianScale read() {
            try (InputStream in = BarbarianScale.class.getResourceAsStream(RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("No " + RESOURCE + " on the classpath: core is built without data/rules");
                }
                return MAPPER.readValue(in, BarbarianScale.class);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + RESOURCE, e);
            }
        }
    }
}
