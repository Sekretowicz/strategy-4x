package dev.game4x.core.data;

import dev.game4x.core.effect.Modifier;

import java.util.List;
import java.util.Set;

/**
 * Неизменяемое описание типа юнита, загружаемое из data/units/*.json.
 * Это ОПРЕДЕЛЕНИЕ, а не экземпляр юнита на карте.
 */
public record UnitDef(
        String id,
        int cost,
        int attack,
        int defense,
        int moves,
        int hitPoints,
        Set<String> tags,
        List<String> upgradesTo,
        List<Modifier> modifiers
) {
    public UnitDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("UnitDef.id is required");
        }
        tags = tags == null ? Set.of() : Set.copyOf(tags);
        upgradesTo = upgradesTo == null ? List.of() : List.copyOf(upgradesTo);
        modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
        if (hitPoints <= 0) {
            hitPoints = 3;
        }
        if (moves <= 0) {
            moves = 1;
        }
    }
}
