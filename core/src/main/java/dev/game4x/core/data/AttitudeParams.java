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
 * прямая — выше нуля хорошее отношение, ниже плохое (в Civ3 наоборот). Обида сходит к нулю за свой срок; вечная
 * одна — за разрушенный город (срок ноль). Стандартные числа — {@code data/rules/attitude.json}: размеры — по штрафам оригинала
 * (объявление войны +4 и нарушение мира +4, разрыв договора +4, проваленная миссия +4,
 * {@code docs/REFERENCE_CIV3_MECHANICS.md}, «Отношение ИИ к игроку»), сроки и пределы — наши, до плейтеста.
 *
 * @param war          обида жертвы на агрессора: держится полной, пока идёт война, и тает после мира
 * @param brokenDeal   обида на сорвавшего сделку до её срока
 * @param caughtSpying обида на пойманного на шпионаже
 * @param razedCity    обида на разрушившего город: в стандартных числах вечная
 * @param levels       границы ярлыков шкалы
 * @param peaceReliefPercent какую долю обиды за войну на принявшего мир снимает мир с предложившего, когда принявший
 *                     ничего за мир не просит; чем больше просит, тем меньше доля ({@code AttitudeRules.peaceSigned})
 * @param goodwill     расположение: что улучшает отношение (сделки, подарки, ресурсы по сделке)
 * @param aggression   на сколько очков хуже отношение ко всем за каждый уровень агрессивности цивилизации
 *                     ({@code CivDef.aggression}; у миролюбивой — лучше). Как в оригинале: агрессивность — основа
 *                     отношения, уровень — очко ({@code docs/REFERENCE_CIV3_MECHANICS.md}, «Исходные слагаемые», столбец
 *                     Regent–Monarch; {@code docs/REFERENCE_C3X_THREAD.md}, §3.2). Ноль — агрессивность не в счёт
 */
public record AttitudeParams(Grudge war, Grudge brokenDeal, Grudge caughtSpying, Grudge razedCity, Levels levels,
                             int peaceReliefPercent, Goodwill goodwill, int aggression) {

    /** Агрессивность цивилизации на отношение не влияет. */
    public AttitudeParams(Grudge war, Grudge brokenDeal, Grudge caughtSpying, Grudge razedCity, Levels levels,
                          int peaceReliefPercent, Goodwill goodwill) {
        this(war, brokenDeal, caughtSpying, razedCity, levels, peaceReliefPercent, goodwill, 0);
    }

    /** Без расположения: отношение складывается только из обид. */
    public AttitudeParams(Grudge war, Grudge brokenDeal, Grudge caughtSpying, Grudge razedCity, Levels levels,
                          int peaceReliefPercent) {
        this(war, brokenDeal, caughtSpying, razedCity, levels, peaceReliefPercent, Goodwill.NONE);
    }

    /** Виды хранимого расположения; номер — место в хранилище {@code World}. */
    public enum Favor {
        /** Недавний обмен: сделка, где обе стороны что-то дали. */
        TRADE,
        /** Подарок: сделка, где дала только одна сторона. */
        GIFT;

        public static final int COUNT = values().length;
    }

    /**
     * Расположение — то, что улучшает отношение; по оригиналу ({@code docs/REFERENCE_CIV3_MECHANICS.md}, «Отношение ИИ к
     * игроку»): недавний обмен +1 без накопления, ресурс по действующей сделке +5 (сколько ресурсов — не важно),
     * подарок — очко за каждые {@code gift.gold} золотых его цены до предела. Отличие от оригинала (решение
     * пользователя): золото в подарке весит меньше, технология — больше; подарки не копятся сверх предела, а всё
     * расположение вместе не выше {@code max} — дарами не купить ИИ целиком.
     *
     * @param trade        обмен: столько очков сразу после сделки, сходят за срок; предел — не копится
     * @param gift         подарок
     * @param resourceDeal очков, пока получатель берёт у дарителя хотя бы один ресурс по действующей сделке
     * @param max          предел всего расположения в очках
     */
    public record Goodwill(Grudge trade, Gift gift, int resourceDeal, int max) {

        public static final Goodwill NONE = new Goodwill(Grudge.NONE, Gift.NONE, 0, 0);

        public Goodwill {
            trade = trade == null ? Grudge.NONE : trade;
            gift = gift == null ? Gift.NONE : gift;
            if (resourceDeal < 0 || max < 0) {
                throw new IllegalArgumentException("Goodwill must not be negative: " + resourceDeal + ", " + max);
            }
        }
    }

    /**
     * Подарок. Цена — мерка правил в золоте ({@code DealRules.tribute}), золото и золото за ход — в
     * {@code goldPercent} её, технология — в {@code techPercent}.
     *
     * @param gold        сколько золотых взвешенной цены дают очко
     * @param max         предел очков от подарков: лишнее сгорает
     * @param turns       за сколько ходов предел сходит на нет (линейно)
     */
    public record Gift(int gold, int max, int turns, int goldPercent, int techPercent) {

        public static final Gift NONE = new Gift(1, 0, 1, 0, 0);

        public Gift {
            if (gold < 1 || max < 0 || turns < 1 || goldPercent < 0 || techPercent < 0) {
                throw new IllegalArgumentException("Bad gift numbers: gold " + gold + ", max " + max + ", turns "
                        + turns + ", percents " + goldPercent + "/" + techPercent);
            }
        }
    }

    /** Виды обид; номер — место в хранилище {@code World}. */
    public enum Grievance {
        WAR,
        BROKEN_DEAL,
        CAUGHT_SPYING,
        RAZED_CITY;

        public static final int COUNT = values().length;
    }

    /**
     * Одна обида.
     *
     * @param points на сколько очков отношения хуже за один случай
     * @param turns  за сколько ходов один случай сходит на нет (линейно); ноль — не сходит никогда
     * @param max    предел обиды этого вида: повторы складываются, но не выше
     */
    public record Grudge(int points, int turns, int max) {

        public static final Grudge NONE = new Grudge(0, 1, 0);

        /** Сходит ли обида со временем. */
        public boolean fades() {
            return turns > 0;
        }

        public Grudge {
            if (points < 0 || turns < 0 || max < points) {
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
    public static final AttitudeParams NONE = new AttitudeParams(Grudge.NONE, Grudge.NONE, Grudge.NONE, Grudge.NONE,
            new Levels(11, 1, -1, -11), 0);

    /** Где стандартные числа лежат в classpath: сборка {@code core} копирует туда {@code data/rules}. */
    private static final String RESOURCE = "/rules/attitude.json";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public AttitudeParams {
        // Обиды за разрушенный город в старых файлах чисел нет: её нет и в игре.
        razedCity = razedCity == null ? Grudge.NONE : razedCity;
        goodwill = goodwill == null ? Goodwill.NONE : goodwill;
        if (war == null || brokenDeal == null || caughtSpying == null || levels == null) {
            throw new IllegalArgumentException("Every grievance and the levels need numbers");
        }
        if (peaceReliefPercent < 0 || peaceReliefPercent > 100) {
            throw new IllegalArgumentException("Peace relief must be 0..100 percent: " + peaceReliefPercent);
        }
        if (aggression < 0) {
            throw new IllegalArgumentException("Aggression points must not be negative: " + aggression);
        }
    }

    public Grudge grudge(Grievance kind) {
        return switch (kind) {
            case WAR -> war;
            case BROKEN_DEAL -> brokenDeal;
            case CAUGHT_SPYING -> caughtSpying;
            case RAZED_CITY -> razedCity;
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
