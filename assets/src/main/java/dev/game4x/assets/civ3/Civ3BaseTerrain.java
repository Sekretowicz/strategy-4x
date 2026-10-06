package dev.game4x.assets.civ3;

import java.util.Optional;

/** Базовые типы рельефа, для которых в Civ3 есть листы переходов. Лес, холмы, горы — надстройки поверх. */
public enum Civ3BaseTerrain {
    DESERT, PLAINS, GRASSLAND, TUNDRA, COAST, SEA, OCEAN;

    /** По id типа рельефа из игровых данных ("grassland", "coast"); пусто, если это не базовый тип Civ3. */
    public static Optional<Civ3BaseTerrain> fromId(String id) {
        for (Civ3BaseTerrain terrain : values()) {
            if (terrain.name().equalsIgnoreCase(id)) {
                return Optional.of(terrain);
            }
        }
        return Optional.empty();
    }

    public boolean isWater() {
        return this == COAST || this == SEA || this == OCEAN;
    }
}
