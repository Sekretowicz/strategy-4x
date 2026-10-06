package dev.game4x.core.data;

/**
 * Ось, по которой тип рельефа описывает клетку. У клетки три независимых свойства: что под ногами,
 * насколько высоко и что растёт. Поэтому лес бывает и на равнине, и на холмах.
 */
public enum TerrainAxis {
    /** Грунт или вода: пустыня, луг, побережье. Есть у каждой клетки. */
    GROUND,
    /** Высота: холмы, горы. Клетка без неё ровная. */
    RELIEF,
    /** Покров: лес, джунгли, болото. Клетка без него открытая. */
    COVER;

    /** Ось для привычных id рельефа Civ3; всё незнакомое — грунт. */
    public static TerrainAxis ofStandardId(String id) {
        return switch (id) {
            case "hills", "mountains", "volcano" -> RELIEF;
            case "forest", "jungle", "marsh" -> COVER;
            default -> GROUND;
        };
    }
}
