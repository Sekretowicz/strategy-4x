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
 * @param irrigationFood      сколько еды прибавляет орошение; 0 — орошать нельзя
 * @param mineShields         сколько щитов прибавляет шахта; 0 — шахту не построить
 * @param roadCommerce        сколько торговли прибавляет дорога; 0 — дорогу не проложить
 * @param clearedBy           работа, которая снимает этот покров (лес — вырубка, джунгли и болото — расчистка);
 *                            {@code null} — не снять. Только у покрова: грунт и высота не снимаются
 * @param diseasePercent      сила болезни клетки — процент к базовому шансу {@link DiseaseParams#chancePerMille()};
 *                            0 — рельеф не болеет (в Civ3 болеют джунгли, болото и пойма)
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
        Set<String> tags,
        int irrigationFood,
        int mineShields,
        int roadCommerce,
        Job clearedBy,
        int diseasePercent
) {
    /** Рельеф без болезней. */
    public TerrainDef(String id, TerrainAxis axis, String name, int moveCost, boolean impassable, int food,
                      int shields, int commerce, int defenseBonusPercent, Set<String> tags, int irrigationFood,
                      int mineShields, int roadCommerce, Job clearedBy) {
        this(id, axis, name, moveCost, impassable, food, shields, commerce, defenseBonusPercent, tags, irrigationFood,
                mineShields, roadCommerce, clearedBy, 0);
    }

    /** Рельеф, который рабочие не снимают. */
    public TerrainDef(String id, TerrainAxis axis, String name, int moveCost, boolean impassable, int food,
                      int shields, int commerce, int defenseBonusPercent, Set<String> tags, int irrigationFood,
                      int mineShields, int roadCommerce) {
        this(id, axis, name, moveCost, impassable, food, shields, commerce, defenseBonusPercent, tags, irrigationFood,
                mineShields, roadCommerce, null);
    }

    /** Рельеф, на котором рабочим делать нечего. */
    public TerrainDef(String id, TerrainAxis axis, String name, int moveCost, boolean impassable, int food,
                      int shields, int commerce, int defenseBonusPercent, Set<String> tags) {
        this(id, axis, name, moveCost, impassable, food, shields, commerce, defenseBonusPercent, tags, 0, 0, 0);
    }

    public static final String TAG_WATER = "water";
    /** Вода глубже прибрежной: торговой сети нужна технология с {@link TechDef#TAG_SEA_TRADE}. */
    public static final String TAG_SEA = "sea";
    /** Открытый океан: торговой сети нужна технология с {@link TechDef#TAG_OCEAN_TRADE}. */
    public static final String TAG_OCEAN = "ocean";
    /** На таком рельефе нельзя основать город (в Civ3 — горы и вулканы). */
    public static final String TAG_NO_CITIES = "no_cities";
    /** Болезнь от этого рельефа проходит у игрока, знающего технологию с {@link TechDef#TAG_CURES_DISEASE} (пойма). */
    public static final String TAG_CURABLE_DISEASE = "curable_disease";

    public TerrainDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("TerrainDef.id is required");
        }
        if (axis == null) {
            throw new IllegalArgumentException("TerrainDef.axis is required: " + id);
        }
        name = name == null || name.isBlank() ? id : name;
        tags = tags == null ? Set.of() : Set.copyOf(tags);
        if (diseasePercent < 0) {
            throw new IllegalArgumentException("Disease strength must not be negative: " + id);
        }
        if (moveCost <= 0) {
            moveCost = 1;
        }
        if (clearedBy != null && (axis != TerrainAxis.COVER || clearedBy.layer() != null)) {
            throw new IllegalArgumentException("Only cover is cleared, and by a clearing job: " + id);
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
