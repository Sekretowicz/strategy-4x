package dev.game4x.core.data;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Реестр игровых определений. Каталоги загружаются по порядку: базовые данные,
 * затем моды. Определение с тем же id из более позднего каталога ПЕРЕОПРЕДЕЛЯЕТ раннее.
 */
public final class DataRegistry {

    // "defense" в JSON → Stat.DEFENSE; неизвестные поля — ошибка (ловит опечатки в модах)
    private final ObjectMapper mapper = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final Map<String, UnitDef> units = new LinkedHashMap<>();
    private BarbarianScale barbarianScale;
    private AttitudeParams attitude;
    private BargainParams bargain;
    private DiseaseParams disease;

    /** @param dataRoots например [data, mods/my-mod] — порядок важен */
    public static DataRegistry load(List<Path> dataRoots) {
        DataRegistry registry = new DataRegistry();
        for (Path root : dataRoots) {
            registry.loadUnits(root.resolve("units"));
            Path barbarians = root.resolve("rules").resolve("barbarians.json");
            if (Files.isRegularFile(barbarians)) {
                registry.barbarianScale = BarbarianScale.load(barbarians);
            }
            Path attitude = root.resolve("rules").resolve("attitude.json");
            if (Files.isRegularFile(attitude)) {
                registry.attitude = AttitudeParams.load(attitude);
            }
            Path bargain = root.resolve("rules").resolve("bargain.json");
            if (Files.isRegularFile(bargain)) {
                registry.bargain = BargainParams.load(bargain);
            }
            Path disease = root.resolve("rules").resolve("disease.json");
            if (Files.isRegularFile(disease)) {
                registry.disease = DiseaseParams.load(disease);
            }
        }
        registry.validate();
        return registry;
    }

    private void loadUnits(Path dir) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(p -> p.toString().endsWith(".json"))
                    .sorted() // детерминированный порядок
                    .forEach(this::loadUnitFile);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + dir, e);
        }
    }

    private void loadUnitFile(Path file) {
        try {
            UnitDef def = mapper.readValue(file.toFile(), UnitDef.class);
            units.put(def.id(), def);
        } catch (IOException e) {
            throw new DataLoadException("Invalid unit definition in " + file + ": " + e.getMessage(), e);
        }
    }

    /** Проверки ссылочной целостности после загрузки всех каталогов. */
    private void validate() {
        for (UnitDef def : units.values()) {
            for (String target : def.upgradesTo()) {
                if (!units.containsKey(target)) {
                    throw new DataLoadException(
                            "Unit '" + def.id() + "' upgrades to unknown unit '" + target + "'", null);
                }
            }
        }
    }

    public Optional<UnitDef> unit(String id) {
        return Optional.ofNullable(units.get(id));
    }

    /** Шкала агрессивности варваров из последнего каталога, где она есть ({@code rules/barbarians.json}). */
    public Optional<BarbarianScale> barbarianScale() {
        return Optional.ofNullable(barbarianScale);
    }

    /** Обиды и ярлыки отношения из последнего каталога, где они есть ({@code rules/attitude.json}). */
    public Optional<AttitudeParams> attitude() {
        return Optional.ofNullable(attitude);
    }

    /** Числа ИИ на столе торга из последнего каталога, где они есть ({@code rules/bargain.json}). */
    public Optional<BargainParams> bargain() {
        return Optional.ofNullable(bargain);
    }

    /** Числа болезней из последнего каталога, где они есть ({@code rules/disease.json}). */
    public Optional<DiseaseParams> disease() {
        return Optional.ofNullable(disease);
    }

    public Map<String, UnitDef> units() {
        return Collections.unmodifiableMap(units);
    }

    public static final class DataLoadException extends RuntimeException {
        public DataLoadException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
