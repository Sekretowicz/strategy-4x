package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.mechanics.UnitRules;

/**
 * Для чего ИИ держит юнита этого типа. Роль записана в данных меткой типа ({@link #tag()}): в правилах
 * Civ3 это «AI strategy» юнита. У типа без единой такой метки роль угадывается по его числам и
 * умениям — так ведут себя данные, где ролей никто не расставлял.
 */
public enum UnitRole {
    OFFENSE("ai_offense"),
    DEFENSE("ai_defense"),
    ARTILLERY("ai_artillery"),
    EXPLORE("ai_explore"),
    /** Улучшает клетки. */
    TERRAFORM("ai_terraform"),
    /** Основывает города. */
    SETTLE("ai_settle"),
    /** Боевой корабль: охраняет транспорты и топит чужие. */
    NAVAL_POWER("ai_naval_power"),
    /** Возит сухопутных. Корабль с обеими морскими ролями (галера Civ3) ходит без охраны. */
    NAVAL_TRANSPORT("ai_naval_transport");

    private static final String PREFIX = "ai_";

    private final String tag;

    UnitRole(String tag) {
        this.tag = tag;
    }

    /** Метка типа юнита, которой роль записана в данных. */
    public String tag() {
        return tag;
    }

    /** Отведена ли типу эта роль. */
    public boolean of(UnitDef def) {
        for (String each : def.tags()) {
            if (each.startsWith(PREFIX)) {
                return def.tags().contains(tag);
            }
        }
        boolean worker = false;
        for (String each : def.tags()) {
            worker |= each.startsWith("work_");
        }
        boolean settler = def.tags().contains(UnitRules.TAG_FOUNDS_CITY);
        boolean sea = def.tags().contains(UnitRules.TAG_SEA);
        return switch (this) {
            case NAVAL_POWER -> sea && def.attack() > 0;
            case NAVAL_TRANSPORT -> dev.game4x.core.mechanics.TransportRules.isTransport(def);
            case SETTLE -> settler;
            case TERRAFORM -> worker && !settler;
            case OFFENSE -> !settler && !worker && def.attack() > def.defense();
            case DEFENSE -> !settler && !worker && def.defense() > 0 && def.attack() <= def.defense();
            case EXPLORE -> !settler && !worker && def.attack() == 0 && def.defense() == 0 && def.moves() > 1;
            case ARTILLERY -> false;
        };
    }

    /** Сухопутный ли это боец, способный стоять в гарнизоне: умеет защищаться и держится ради боя. */
    public static boolean garrison(UnitDef def) {
        return def.defense() > 0 && !def.tags().contains(UnitRules.TAG_SEA) && !def.tags().contains(UnitRules.TAG_AIR)
                && (OFFENSE.of(def) || DEFENSE.of(def));
    }
}
