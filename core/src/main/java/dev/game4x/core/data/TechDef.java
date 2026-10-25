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
 *                 {@link #TAG_OCEAN_TRADE}, дипломатические {@link #TAG_EMBASSY}, {@link #TAG_PROTECTION},
 *                 {@link #TAG_PASSAGE}, {@link #TAG_ALLIANCE}, {@link #TAG_EMBARGO}, {@link #TAG_MAP_TRADE},
 *                 {@link #TAG_CONTACT_TRADE}, {@link #TAG_CURES_DISEASE}
 */
public record TechDef(String id, String name, int cost, int era, List<String> requires, boolean optional,
                      Set<String> tags) {
    /** Торговая сеть идёт через клетки моря ({@link TerrainDef#TAG_SEA}). */
    public static final String TAG_SEA_TRADE = "sea_trade";
    /** Торговая сеть идёт через клетки океана ({@link TerrainDef#TAG_OCEAN}), а с ними и моря. */
    public static final String TAG_OCEAN_TRADE = "ocean_trade";
    /** Можно учреждать посольства (в Civ3 — бит 0 флагов TECH, Writing). */
    public static final String TAG_EMBASSY = "embassy";
    /** Можно заключать пакт о взаимной защите (бит 8, Nationalism). */
    public static final String TAG_PROTECTION = "mutual_protection";
    /** Можно давать право прохода (бит 9, Map Making). */
    public static final String TAG_PASSAGE = "right_of_passage";
    /** Можно заключать военный союз против третьей стороны (бит 10, Writing). */
    public static final String TAG_ALLIANCE = "military_alliance";
    /** Можно объявлять торговое эмбарго третьей стороне (бит 11, Nationalism). */
    public static final String TAG_EMBARGO = "trade_embargo";
    /** Можно торговать картами (бит 15, Navigation). */
    public static final String TAG_MAP_TRADE = "map_trade";
    /** Можно торговать контактами с третьими сторонами (бит 16, Printing Press). */
    public static final String TAG_CONTACT_TRADE = "contact_trade";
    /**
     * Проходит болезнь от рельефа с {@link TerrainDef#TAG_CURABLE_DISEASE} (бит 3, Sanitation). В оригинале флаг не
     * работает: игра проверяет технологию с номером 8 — Writing (C3X, {@code patch_disease_stopping_tech_flag_bug}).
     */
    public static final String TAG_CURES_DISEASE = "cures_disease";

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
