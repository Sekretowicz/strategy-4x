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
import java.util.Map;
import java.util.TreeMap;

/**
 * Таблица уровней коррупции: наборы чисел по имени ({@link Weights}) и слова для интерфейса ({@link Level}). Форма
 * правления ссылается на набор по имени; оригинал называл их словом (Rampant — деспотия, Minimal — демократия…), у нас
 * это просто имя набора чисел, которое мод может переопределить. Стандартная таблица — {@code data/corruption/presets.json}.
 *
 * @param presets наборы чисел; порядок как в файле
 * @param levels  слова для интерфейса от меньшей коррупции к большей; последнее — без предела
 * @param governments какой набор у формы правления с таким id (для импорта из {@code .biq}, где тип коррупции записан
 *                    числом, смысл которого не сверен); может быть пустым
 * @param defaultPreset набор для формы правления, которой нет в {@code governments}
 */
public record Table(List<Weights> presets, List<Level> levels, Map<String, String> governments,
                    String defaultPreset) {

    private static final String RESOURCE = "/corruption/presets.json";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public Table {
        presets = List.copyOf(presets);
        levels = List.copyOf(levels);
        governments = governments == null ? Map.of() : Map.copyOf(new TreeMap<>(governments));
        defaultPreset = defaultPreset == null ? Weights.NONE.name() : defaultPreset;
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

    /** Имя набора для формы правления с таким id: из {@code governments}, иначе {@code defaultPreset}; проверяется на существование. */
    public String presetNameFor(String governmentId) {
        String name = governmentId == null ? null : governments.get(governmentId.toLowerCase(java.util.Locale.ROOT));
        name = name == null ? defaultPreset : name;
        preset(name);
        return name;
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
