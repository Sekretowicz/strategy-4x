package dev.game4x.core.data;

import java.util.Set;

/**
 * Неизменяемое описание типа рельефа. Пока приходит из импорта Civ3, позже — из data/terrain/*.json.
 *
 * @param axis                чем этот тип является для клетки: грунтом, высотой или покровом
 * @param name                отображаемое имя
 * @param moveCost            стоимость входа на клетку
 * @param defenseBonusPercent бонус защиты в процентах (складывается с остальными)
 * @param tags                например {@link #TAG_WATER}; по тегам работают условия эффектов
 */
public record TerrainDef(
        String id,
        TerrainAxis axis,
        String name,
        int moveCost,
        boolean impassable,
        int food,
        int shields,
        int commerce,
        int defenseBonusPercent,
        Set<String> tags
) {
    public static final String TAG_WATER = "water";
    /** На таком рельефе нельзя основать город (в Civ3 — горы и вулканы). */
    public static final String TAG_NO_CITIES = "no_cities";

    public TerrainDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("TerrainDef.id is required");
        }
        if (axis == null) {
            throw new IllegalArgumentException("TerrainDef.axis is required: " + id);
        }
        name = name == null || name.isBlank() ? id : name;
        tags = tags == null ? Set.of() : Set.copyOf(tags);
        if (moveCost <= 0) {
            moveCost = 1;
        }
    }

    public boolean isWater() {
        return tags.contains(TAG_WATER);
    }

    /** Можно ли основать город на клетке с таким грунтом, высотой или покровом. */
    public boolean allowsCities() {
        return !tags.contains(TAG_WATER) && !tags.contains(TAG_NO_CITIES);
    }
}
