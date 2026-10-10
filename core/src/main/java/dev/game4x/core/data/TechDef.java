package dev.game4x.core.data;

import java.util.List;
import java.util.Set;

/**
 * Технология.
 *
 * @param cost     условная цена изучения; в колбы её переводят правила ({@code GameRules.techRate})
 * @param era      номер эпохи с нуля: технологии следующей эпохи открываются, когда изучены все
 *                 обязательные технологии предыдущих
 * @param requires id технологий, без которых эту изучать нельзя
 * @param optional необязательная для перехода в следующую эпоху
 * @param tags     что технология даёт сама, помимо юнитов и построек: {@link #TAG_SEA_TRADE},
 *                 {@link #TAG_OCEAN_TRADE}
 */
public record TechDef(String id, String name, int cost, int era, List<String> requires, boolean optional,
                      Set<String> tags) {
    /** Торговая сеть идёт через клетки моря ({@link TerrainDef#TAG_SEA}). */
    public static final String TAG_SEA_TRADE = "sea_trade";
    /** Торговая сеть идёт через клетки океана ({@link TerrainDef#TAG_OCEAN}), а с ними и моря. */
    public static final String TAG_OCEAN_TRADE = "ocean_trade";

    /** Технология без своих умений. */
    public TechDef(String id, String name, int cost, int era, List<String> requires, boolean optional) {
        this(id, name, cost, era, requires, optional, Set.of());
    }

    public TechDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("TechDef.id is required");
        }
        requires = requires == null ? List.of() : List.copyOf(requires);
        tags = tags == null ? Set.of() : Set.copyOf(tags);
    }
}
