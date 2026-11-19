package dev.game4x.core.data;

import dev.game4x.core.effect.Modifier;

import java.util.List;

/**
 * Неизменяемое описание формы правления. Пока приходит из импорта Civ3, позже — из
 * data/governments/*.json. От формы правления зависят способ ускорения производства, предел военной
 * полиции, ассимиляция, сопротивление захваченных и содержание юнитов.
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
 * @param support        содержание юнитов: сколько бесплатно и почём каждый сверх того; {@code null} — все бесплатно
 * @param buildingUpkeep  платит ли держава за содержание построек (флаг записи GOVT; у анархии — нет)
 * @param corruption     имя набора чисел коррупции из {@code data/corruption/presets.json} (модуль {@code corruption});
 *                       {@code none} — коррупции нет
 * @param celebration    что даёт празднующему городу эта форма правления: {@code Stat.TRADE_TILE_COMMERCE} — плоская
 *                       прибавка торговли клеткам, уже дающим торговлю, {@code Stat.SHIELD_TILE_SHIELDS} — то же щитам
 */
public record GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                            boolean start, boolean transition, int assimilation, int[] resistance,
                            UnitSupport support, boolean buildingUpkeep, String corruption,
                            List<Modifier> celebration) {

    /** Набор чисел коррупции, которого нет: потерь нет. */
    public static final String NO_CORRUPTION = "none";

    /** Форма правления, чей праздник ничего не даёт. */
    public GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                         boolean start, boolean transition, int assimilation, int[] resistance,
                         UnitSupport support, boolean buildingUpkeep, String corruption) {
        this(id, name, requiresTech, hurry, militaryPolice, start, transition, assimilation, resistance, support,
                buildingUpkeep, corruption, List.of());
    }

    /** Форма правления без коррупции. */
    public GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                         boolean start, boolean transition, int assimilation, int[] resistance,
                         UnitSupport support, boolean buildingUpkeep) {
        this(id, name, requiresTech, hurry, militaryPolice, start, transition, assimilation, resistance, support,
                buildingUpkeep, NO_CORRUPTION, List.of());
    }

    /** Форма правления, при которой постройки содержатся. */
    public GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                         boolean start, boolean transition, int assimilation, int[] resistance,
                         UnitSupport support) {
        this(id, name, requiresTech, hurry, militaryPolice, start, transition, assimilation, resistance, support,
                true);
    }

    /** Форма правления без ассимиляции и поправок к сопротивлению; юниты бесплатны. */
    public GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                         boolean start, boolean transition) {
        this(id, name, requiresTech, hurry, militaryPolice, start, transition, 0, new int[0], UnitSupport.FREE, true);
    }

    /** Форма правления, при которой юниты бесплатны. */
    public GovernmentDef(String id, String name, String requiresTech, Hurry hurry, int militaryPolice,
                         boolean start, boolean transition, int assimilation, int[] resistance) {
        this(id, name, requiresTech, hurry, militaryPolice, start, transition, assimilation, resistance,
                UnitSupport.FREE, true);
    }

    /**
     * Содержание юнитов, как в Civ3 (запись GOVT): держава содержит бесплатно {@code free} юнитов и ещё по
     * {@code perTown}, {@code perCity}, {@code perMetropolis} на каждый свой посёлок, город и мегаполис (по размеру —
     * {@code GameRules.townMaxSize}, {@code cityMaxSize}); каждый юнит сверх этого стоит {@code goldPerUnit} золота
     * за ход.
     *
     * @param free          бесплатных на всю державу; меньше нуля — бесплатны все юниты (так в записи GOVT отмечена
     *                      анархия)
     * @param goldPerUnit   золота за ход с каждого юнита сверх бесплатных; ноль — бесплатны все
     */
    public record UnitSupport(int free, int perTown, int perCity, int perMetropolis, int goldPerUnit) {

        /** Все юниты бесплатны. */
        public static final UnitSupport FREE = new UnitSupport(-1, 0, 0, 0, 0);

        public UnitSupport {
            if (perTown < 0 || perCity < 0 || perMetropolis < 0 || goldPerUnit < 0) {
                throw new IllegalArgumentException("Unit support numbers must not be negative");
            }
        }

        /** Бесплатны ли все юниты. */
        public boolean allFree() {
            return free < 0 || goldPerUnit == 0;
        }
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
        support = support == null ? UnitSupport.FREE : support;
        corruption = corruption == null || corruption.isBlank() ? NO_CORRUPTION : corruption;
        celebration = celebration == null ? List.of() : List.copyOf(celebration);
        if (assimilation < 0 || assimilation > 100) {
            throw new IllegalArgumentException("GovernmentDef.assimilation must be a percent: " + id);
        }
        if (militaryPolice < 0) {
            throw new IllegalArgumentException("GovernmentDef.militaryPolice must not be negative: " + id);
        }
    }
}
