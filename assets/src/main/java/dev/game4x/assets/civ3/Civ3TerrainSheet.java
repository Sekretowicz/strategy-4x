package dev.game4x.assets.civ3;

import static dev.game4x.assets.civ3.Civ3BaseTerrain.COAST;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.DESERT;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.GRASSLAND;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.OCEAN;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.PLAINS;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.SEA;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.TUNDRA;

/**
 * Листы рельефа из {@code Art/Terrain}. В листе 9×9 спрайтов 128×64, и каждый спрайт — не клетка,
 * а ВЕРШИНА, в которой сходятся четыре клетки: все сочетания трёх типов рельефа на четырёх углах
 * (3 в степени 4 = 81). Буквы в имени файла — эти три типа по порядку.
 */
public enum Civ3TerrainSheet {
    XTGC("xtgc.pcx", TUNDRA, GRASSLAND, COAST),
    XPGC("xpgc.pcx", PLAINS, GRASSLAND, COAST),
    XDGC("xdgc.pcx", DESERT, GRASSLAND, COAST),
    XDPC("xdpc.pcx", DESERT, PLAINS, COAST),
    XDGP("xdgp.pcx", DESERT, GRASSLAND, PLAINS),
    WCSO("wCSO.pcx", COAST, SEA, OCEAN),
    /** Только море: все 81 спрайт — варианты одной и той же картинки. */
    WSSS("wSSS.pcx", SEA, SEA, SEA),
    /** Только океан: все 81 спрайт — варианты. */
    WOOO("wOOO.pcx", OCEAN, OCEAN, OCEAN);

    public static final int COLUMNS = 9;
    public static final int SPRITE_COUNT = 81;
    public static final int SPRITE_WIDTH = 128;
    public static final int SPRITE_HEIGHT = 64;

    private final String fileName;
    private final Civ3BaseTerrain[] slots;

    Civ3TerrainSheet(String fileName, Civ3BaseTerrain... slots) {
        this.fileName = fileName;
        this.slots = slots;
    }

    public String fileName() {
        return fileName;
    }

    boolean covers(Civ3BaseTerrain terrain) {
        return slotOf(terrain) >= 0;
    }

    /** Номер типа рельефа в листе (0–2) или -1, если в листе его нет. */
    int slotOf(Civ3BaseTerrain terrain) {
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == terrain) {
                return i;
            }
        }
        return -1;
    }
}
