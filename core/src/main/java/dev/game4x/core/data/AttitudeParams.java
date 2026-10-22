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
 * Числа отношения игроков друг к другу ({@code core.diplomacy.AttitudeRules}): обиды и ярлыки шкалы. Шкала
 * прямая — выше нуля хорошее отношение, ниже плохое (в Civ3 наоборот). Вечных слагаемых нет: каждая обида
 * сходит к нулю за свой срок. Стандартные числа — {@code data/rules/attitude.json}: размеры — по штрафам оригинала
 * (объявление войны +4 и нарушение мира +4, разрыв договора +4, проваленная миссия +4,
 * {@code docs/REFERENCE_CIV3_MECHANICS.md}, «Отношение ИИ к игроку»), сроки и пределы — наши, до плейтеста.
 *
 * @param war          обида жертвы на агрессора: держится полной, пока идёт война, и тает после мира
 * @param brokenDeal   обида на сорвавшего сделку до её срока
 * @param caughtSpying обида на пойманного на шпионаже
 * @param levels       границы ярлыков шкалы
 */
public record AttitudeParams(Grudge war, Grudge brokenDeal, Grudge caughtSpying, Levels levels) {

    /** Виды обид; номер — место в хранилище {@code World}. */
    public enum Grievance {
        WAR,
        BROKEN_DEAL,
        CAUGHT_SPYING;

        public static final int COUNT = values().length;
    }

    /**
     * Одна обида.
     *
     * @param points на сколько очков отношения хуже за один случай
     * @param turns  за сколько ходов один случай сходит на нет (линейно)
     * @param max    предел обиды этого вида: повторы складываются, но не выше
     */
    public record Grudge(int points, int turns, int max) {

        public static final Grudge NONE = new Grudge(0, 1, 0);

        public Grudge {
            if (points < 0 || turns < 1 || max < points) {
                throw new IllegalArgumentException("Bad grudge: points " + points + ", turns " + turns + ", max " + max);
            }
        }
    }

    /**
     * Границы ярлыков: не ниже {@code gracious} — «Gracious», не ниже {@code polite} — «Polite», между —
     * «Cautious», не выше {@code annoyed} — «Annoyed», не выше {@code furious} — «Furious».
     */
    public record Levels(int gracious, int polite, int annoyed, int furious) {

        public Levels {
            if (!(furious <= annoyed && annoyed < 0 && 0 < polite && polite <= gracious)) {
                throw new IllegalArgumentException("Attitude levels must be furious <= annoyed < 0 < polite <= gracious: "
                        + furious + ", " + annoyed + ", " + polite + ", " + gracious);
            }
        }
    }

    /** Отношения нет: обид не бывает. Ярлыки — как в оригинале. */
    public static final AttitudeParams NONE = new AttitudeParams(Grudge.NONE, Grudge.NONE, Grudge.NONE,
            new Levels(11, 1, -1, -11));

    /** Где стандартные числа лежат в classpath: сборка {@code core} копирует туда {@code data/rules}. */
    private static final String RESOURCE = "/rules/attitude.json";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public AttitudeParams {
        if (war == null || brokenDeal == null || caughtSpying == null || levels == null) {
            throw new IllegalArgumentException("Every grievance and the levels need numbers");
        }
    }

    public Grudge grudge(Grievance kind) {
        return switch (kind) {
            case WAR -> war;
            case BROKEN_DEAL -> brokenDeal;
            case CAUGHT_SPYING -> caughtSpying;
        };
    }

    /** Числа из файла (мод может положить свой {@code rules/attitude.json}). */
    public static AttitudeParams load(Path file) {
        try {
            return MAPPER.readValue(Files.readString(file), AttitudeParams.class);
        } catch (IOException | IllegalArgumentException e) {
            throw new DataRegistry.DataLoadException("Invalid attitude numbers in " + file + ": " + e.getMessage(), e);
        }
    }

    /** Стандартные числа — {@code data/rules/attitude.json}, собранный в classpath модуля {@code core}. */
    public static AttitudeParams standard() {
        return Standard.PARAMS;
    }

    /** Ленивая загрузка стандартных чисел: один раз, при первом обращении. */
    private static final class Standard {
        static final AttitudeParams PARAMS = read();

        private static AttitudeParams read() {
            try (InputStream in = AttitudeParams.class.getResourceAsStream(RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("No " + RESOURCE + " on the classpath: core is built without data/rules");
                }
                return MAPPER.readValue(in, AttitudeParams.class);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + RESOURCE, e);
            }
        }
    }
}
