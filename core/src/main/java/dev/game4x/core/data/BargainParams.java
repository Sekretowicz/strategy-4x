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
 * Числа ИИ на столе торга ({@code core.ai.DealAi}), сверх цен пунктов из {@link DiplomacyParams}. Стандартные —
 * {@code data/rules/bargain.json}: доля золота — по разнице цен покупки и продажи технологии в опытах Spoonwood
 * (Alphabet: ИИ продаёт за 1163, покупает за 710–752, {@code docs/REFERENCE_CIV3_MECHANICS.md}, «Отношение и цена на
 * столе торга»); вес отношения, шанс торга и срок повтора — наши, до плейтеста.
 *
 * @param goldPercent     во сколько процентов номинала ИИ ценит золото, получаемое за свою технологию: технологию
 *                        он охотнее меняет на технологию; 100 — золото и технологии равноценны
 * @param attitudePercent на сколько процентов дороже ИИ ценит то, что отдаёт, за каждое очко плохого отношения к
 *                        собеседнику (и дешевле — за очко хорошего)
 * @param dealPercent     шанс за ход, что ИИ ищет сделку с державой, с которой мир, — и с ИИ, и с человеком (тогда он
 *                        приходит с предложением); общий враг его поднимает; ноль — не ищет
 * @param repeatTurns     сколько ходов ИИ не приходит к человеку с той же сделкой, с которой уже приходил: тот отказал
 *                        или не ответил; ноль — приходит снова, когда выпадет кубик
 * @param withdrawPercent шанс за ход, что ИИ требует убрать войска из его границ, куда игрок вошёл без права прохода
 *                        ({@code PassageRules.demands}); ноль — не требует
 * @param withdrawTurns   сколько ходов ИИ не повторяет требование после прошлого
 */
public record BargainParams(int goldPercent, int attitudePercent, int dealPercent, int repeatTurns,
                            int withdrawPercent, int withdrawTurns) {

    /** Торга сверх цен пунктов нет: золото равно технологиям, отношение на цену не влияет, предложений нет. */
    public static final BargainParams NONE = new BargainParams(100, 0, 0, 0);

    /** Без требований убрать войска. */
    public BargainParams(int goldPercent, int attitudePercent, int dealPercent, int repeatTurns) {
        this(goldPercent, attitudePercent, dealPercent, repeatTurns, 0, 0);
    }

    /** Где стандартные числа лежат в classpath: сборка {@code core} копирует туда {@code data/rules}. */
    private static final String RESOURCE = "/rules/bargain.json";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public BargainParams {
        if (goldPercent < 1 || goldPercent > 100 || attitudePercent < 0 || dealPercent < 0 || repeatTurns < 0
                || withdrawPercent < 0 || withdrawPercent > 100 || withdrawTurns < 0) {
            throw new IllegalArgumentException("Bargain numbers must be 1 <= goldPercent <= 100, others not negative: "
                    + goldPercent + ", " + attitudePercent + ", " + dealPercent + ", " + repeatTurns);
        }
    }

    /** Числа из файла (мод может положить свой {@code rules/bargain.json}). */
    public static BargainParams load(Path file) {
        try {
            return MAPPER.readValue(Files.readString(file), BargainParams.class);
        } catch (IOException | IllegalArgumentException e) {
            throw new DataRegistry.DataLoadException("Invalid bargain numbers in " + file + ": " + e.getMessage(), e);
        }
    }

    /** Стандартные числа — {@code data/rules/bargain.json}, собранный в classpath модуля {@code core}. */
    public static BargainParams standard() {
        return Standard.PARAMS;
    }

    /** Ленивая загрузка стандартных чисел: один раз, при первом обращении. */
    private static final class Standard {
        static final BargainParams PARAMS = read();

        private static BargainParams read() {
            try (InputStream in = BargainParams.class.getResourceAsStream(RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("No " + RESOURCE + " on the classpath: core is built without data/rules");
                }
                return MAPPER.readValue(in, BargainParams.class);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + RESOURCE, e);
            }
        }
    }
}
