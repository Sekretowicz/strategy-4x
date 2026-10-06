package dev.game4x.core.data;

import java.util.Set;

/**
 * Неизменяемое описание ресурса на клетке. Пока приходит из импорта Civ3, позже — из
 * data/resources/*.json.
 *
 * @param name     отображаемое имя
 * @param food     прибавка еды клетке; так же щиты и торговля
 * @param terrains id типов рельефа, на которых ресурс встречается. Сверяется с самым заметным
 *                 в клетке: с покровом, если он есть; иначе с высотой; иначе с грунтом
 */
public record ResourceDef(
        String id,
        String name,
        Kind kind,
        int food,
        int shields,
        int commerce,
        Set<String> terrains
) {
    /** Роль ресурса в игре. Бонусные встречаются часто, остальные — редкие. */
    public enum Kind { BONUS, LUXURY, STRATEGIC }

    public ResourceDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("ResourceDef.id is required");
        }
        if (kind == null) {
            throw new IllegalArgumentException("ResourceDef.kind is required: " + id);
        }
        name = name == null || name.isBlank() ? id : name;
        terrains = terrains == null ? Set.of() : Set.copyOf(terrains);
    }
}
