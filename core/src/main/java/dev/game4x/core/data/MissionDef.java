package dev.game4x.core.data;

/**
 * Миссия дипломата или шпиона (в Civ3 — секция ESPN). Какая это миссия, ядро узнаёт по {@code id}
 * (константы {@code EspionageRules.MISSION_*}); имя и описание — для экрана, переименовывать можно.
 *
 * @param name        отображаемое имя («Steal Technology»)
 * @param description строка подсказки («Steal a technology from this civilization»)
 * @param baseCost    базовая цена в золоте, из которой правила считают цену миссии
 * @param diplomats   миссию проводят дипломаты: через посольство, без внедрённого шпиона
 * @param spies       миссию проводят шпионы: нужно разведуправление
 */
public record MissionDef(String id, String name, String description, int baseCost, boolean diplomats,
                         boolean spies) {

    public MissionDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Mission id must not be blank");
        }
        if (baseCost < 0) {
            throw new IllegalArgumentException("Mission base cost must not be negative: " + id);
        }
        name = name == null ? id : name;
        description = description == null ? "" : description;
    }
}
