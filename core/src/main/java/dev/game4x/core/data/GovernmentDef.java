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
 * @param assimilation   шанс в процентах, что за ход один чужой житель города станет своим
 * @param resistance     поправка в процентах к шансу сопротивления в городе, взятом у державы с формой
 *                       правления под этим номером; короче списка форм — остальным ноль
 */
public record GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                            boolean start, boolean transition, int assimilation, int[] resistance) {

    /** Форма правления без ассимиляции и поправок к сопротивлению. */
    public GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                         boolean start, boolean transition) {
        this(id, name, requiresTech, hurry, militaryPolice, start, transition, 0, new int[0]);
    }

    @Override
    public int[] resistance() {
        return resistance.clone();
    }

    /** Поправка к шансу сопротивления в городе, взятом у державы с такой формой правления. */
    public int resistanceVs(int government) {
        return government >= 0 && government < resistance.length ? resistance[government] : 0;
    }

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
        resistance = resistance == null ? new int[0] : resistance.clone();
        if (assimilation < 0 || assimilation > 100) {
            throw new IllegalArgumentException("GovernmentDef.assimilation must be a percent: " + id);
        }
        if (militaryPolice < 0) {
            throw new IllegalArgumentException("GovernmentDef.militaryPolice must not be negative: " + id);
        }
    }
}
