package dev.game4x.core.world;

/**
 * Признак клетки поверх её рельефа. Сейчас признаки только описывают облик местности и на
 * правила не влияют; когда появятся влияющие (бонусный луг, река), они лягут сюда же.
 */
public enum TileFeature {
    /** Снег на возвышенности: гора или вулкан в холодном краю. */
    SNOW_CAPPED,
    /** Хвойный лес вместо лиственного. */
    PINE_FOREST,
    /** Морской лёд: полярная шапка на воде. */
    SEA_ICE;

    byte mask() {
        return (byte) (1 << ordinal());
    }

    /** Битовая маска набора признаков — в таком виде они хранятся в массиве карты. */
    public static byte maskOf(TileFeature... features) {
        byte mask = 0;
        for (TileFeature feature : features) {
            mask |= feature.mask();
        }
        return mask;
    }
}
