package dev.game4x.core.data;

import java.util.Set;

/**
 * Неизменяемое описание ресурса на клетке. Пока приходит из импорта Civ3, позже — из
 * data/resources/*.json.
 *
 * @param name     отображаемое имя
 * @param food     прибавка еды клетке; так же щиты и торговля
 * @param appearancePercent сколько месторождений приходится на игрока, в процентах: 160 — в среднем
 *                 1,6 на каждого. 0 — частота не задана, её выбирает генератор по роли ресурса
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
        int appearancePercent,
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
        if (appearancePercent < 0) {
            throw new IllegalArgumentException("ResourceDef.appearancePercent must not be negative: " + id);
        }
        name = name == null || name.isBlank() ? id : name;
        terrains = terrains == null ? Set.of() : Set.copyOf(terrains);
    }
}
