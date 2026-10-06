package dev.game4x.core.data;

import java.util.List;

/**
 * Технология.
 *
 * @param cost     условная цена изучения; в колбы её переводят правила ({@code GameRules.techRate})
 * @param era      номер эпохи с нуля: технологии следующей эпохи открываются, когда изучены все
 *                 обязательные технологии предыдущих
 * @param requires id технологий, без которых эту изучать нельзя
 * @param optional необязательная для перехода в следующую эпоху
 */
public record TechDef(String id, String name, int cost, int era, List<String> requires, boolean optional) {
    public TechDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("TechDef.id is required");
        }
        requires = requires == null ? List.of() : List.copyOf(requires);
    }
}
