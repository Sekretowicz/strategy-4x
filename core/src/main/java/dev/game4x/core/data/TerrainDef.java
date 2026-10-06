package dev.game4x.core.data;

import java.util.Set;

/**
 * Неизменяемое описание типа рельефа. Пока приходит из импорта Civ3, позже — из data/terrain/*.json.
 *
 * @param name                отображаемое имя
 * @param moveCost            стоимость входа на клетку
 * @param defenseBonusPercent бонус защиты в процентах (складывается с остальными)
 * @param tags                например {@link #TAG_WATER}; по тегам работают условия эффектов
 */
public record TerrainDef(
        String id,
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

    public TerrainDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("TerrainDef.id is required");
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
}
