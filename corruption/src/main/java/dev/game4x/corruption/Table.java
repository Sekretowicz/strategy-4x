package dev.game4x.corruption;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Таблица уровней коррупции: наборы чисел по имени ({@link Weights}) и слова для интерфейса ({@link Level}). Форма
 * правления ссылается на набор по имени; оригинал называл их словом (Rampant — деспотия, Minimal — демократия…), у нас
 * это просто имя набора чисел, которое мод может переопределить. Стандартная таблица — {@code data/corruption/presets.json}.
 *
 * @param presets наборы чисел; порядок как в файле
 * @param levels  слова для интерфейса от меньшей коррупции к большей; последнее — без предела
 */
public record Table(List<Weights> presets, List<Level> levels) {

    private static final String RESOURCE = "/corruption/presets.json";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public Table {
        presets = List.copyOf(presets);
        levels = List.copyOf(levels);
        if (levels.isEmpty()) {
            throw new IllegalArgumentException("Corruption table needs levels");
        }
        for (int i = 1; i < levels.size(); i++) {
            if (levels.get(i).upToBp() < levels.get(i - 1).upToBp()) {
                throw new IllegalArgumentException("Corruption levels must not decrease");
            }
        }
        for (int i = 0; i < presets.size(); i++) {
            for (int j = 0; j < i; j++) {
                if (presets.get(i).name().equalsIgnoreCase(presets.get(j).name())) {
                    throw new IllegalArgumentException("Duplicate corruption preset " + presets.get(i).name());
                }
            }
        }
    }

    /** Набор по имени без учёта регистра; неизвестное имя — ошибка (опечатка в данных не должна молча обнулять коррупцию). */
    public Weights preset(String name) {
        for (Weights w : presets) {
            if (w.name().equalsIgnoreCase(name)) {
                return w;
            }
        }
        throw new IllegalArgumentException("Unknown corruption preset '" + name + "'");
    }

    /** Слово для интерфейса: первый уровень, чей предел не меньше итога; выше всех — последний. */
    public String levelOf(int totalBp) {
        for (Level level : levels) {
            if (totalBp <= level.upToBp()) {
                return level.name();
            }
        }
        return levels.get(levels.size() - 1).name();
    }

    /** Стандартная таблица из classpath модуля. */
    public static Table standard() {
        try (InputStream in = Table.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("No " + RESOURCE + " in classpath");
            }
            return MAPPER.readValue(in, Table.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Таблица из каталога {@code corruption/presets.json} мода или данных. */
    public static Table load(Path file) {
        try {
            return MAPPER.readValue(Files.newBufferedReader(file), Table.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
