package dev.game4x.core.data;

/**
 * Неизменяемое описание формы правления. Пока приходит из импорта Civ3, позже — из
 * data/governments/*.json. От формы правления пока зависят только способ ускорения производства и
 * предел военной полиции.
 *
 * @param name           отображаемое имя
 * @param requiresTech   id технологии, без которой форму не выбрать; {@code null} — не нужна
 * @param hurry          чем при этой форме ускоряют производство
 * @param militaryPolice скольких недовольных, самое большее, делают довольными войска в городе
 * @param start          с этой формы игрок начинает партию (деспотия)
 * @param transition     переходная форма (анархия): её не выбирают, в ней игрок пережидает революцию
 */
public record GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                            boolean start, boolean transition) {

    /** Способ ускорения производства. */
    public enum Hurry {
        /** Ускорять нельзя. */
        NONE,
        /** Принудительный труд: город отдаёт жителей. */
        LABOR,
        /** За золото из казны. */
        GOLD
    }

    public GovernmentDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("GovernmentDef.id is required");
        }
        name = name == null || name.isBlank() ? id : name;
        hurry = hurry == null ? Hurry.NONE : hurry;
        if (militaryPolice < 0) {
            throw new IllegalArgumentException("GovernmentDef.militaryPolice must not be negative: " + id);
        }
    }
}
