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

/**
 * Числа болезней от рельефа ({@code core.mechanics.DiseaseRules}). Сила болезни у клетки — процент
 * {@link TerrainDef#diseasePercent()}: шанс одной клетки за ход — {@code chancePerMille × сила / 100}. Город за ход
 * бросает один раз на сумму по всем клеткам своей округи, юнит — на свою клетку, если простоял на ней весь ход.
 * Формулы оригинала нет нигде (см. {@code docs/REFERENCE_CIV3_MECHANICS.md}, «Болезни»): числа наши, до плейтеста —
 * {@code data/rules/disease.json}.
 *
 * @param chancePerMille шанс за ход в тысячных от клетки с силой болезни 100
 * @param cityPercent    множитель шанса города, в процентах
 * @param unitPercent    множитель шанса юнита, в процентах
 */
public record DiseaseParams(int chancePerMille, int cityPercent, int unitPercent) {

    /** Болезней нет. */
    public static final DiseaseParams NONE = new DiseaseParams(0, 0, 0);

    /** Где стандартные числа лежат в classpath: сборка {@code core} копирует туда {@code data/rules}. */
    private static final String RESOURCE = "/rules/disease.json";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public DiseaseParams {
        if (chancePerMille < 0 || chancePerMille > 1000 || cityPercent < 0 || unitPercent < 0) {
            throw new IllegalArgumentException("Bad disease numbers: chance " + chancePerMille + "‰, city "
                    + cityPercent + "%, unit " + unitPercent + "%");
        }
    }

    /** Числа из файла (мод может положить свой {@code rules/disease.json}). */
    public static DiseaseParams load(Path file) {
        try {
            return MAPPER.readValue(Files.readString(file), DiseaseParams.class);
        } catch (IOException | IllegalArgumentException e) {
            throw new DataRegistry.DataLoadException("Invalid disease numbers in " + file + ": " + e.getMessage(), e);
        }
    }

    /** Стандартные числа — {@code data/rules/disease.json}, собранный в classpath модуля {@code core}. */
    public static DiseaseParams standard() {
        return Standard.PARAMS;
    }

    /** Ленивая загрузка стандартных чисел: один раз, при первом обращении. */
    private static final class Standard {
        static final DiseaseParams PARAMS = read();

        private static DiseaseParams read() {
            try (InputStream in = DiseaseParams.class.getResourceAsStream(RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("No " + RESOURCE + " on the classpath: core is built without data/rules");
                }
                return MAPPER.readValue(in, DiseaseParams.class);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + RESOURCE, e);
            }
        }
    }
}
