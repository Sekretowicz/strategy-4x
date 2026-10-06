package dev.game4x.assets.civ3;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class Civ3TerrainOverlayTest {

    @Test
    void plainTerrainHasNoOverlay() {
        assertThat(Civ3TerrainOverlay.select("grassland", "grassland", false, false, "plains", "plains", "plains", "plains", 4, 4))
                .isEmpty();
        assertThat(Civ3TerrainOverlay.select("ocean", "ocean", false, false, null, null, null, null, 0, 0)).isEmpty();
    }

    @Test
    void hillSpriteIsMaskOfHillyNeighbours() {
        // Возвышенности на северо-востоке (2) и юго-востоке (8): спрайт 10 — строка 2, столбец 2.
        var overlay = Civ3TerrainOverlay.select("hills", "grassland", false, false, "plains", "mountains", "plains", "hills", 4, 4);

        assertThat(overlay).contains(new Civ3TerrainOverlay("Art/Terrain/xhills.pcx", 256, 144, 128, 72));
    }

    @Test
    void lonelyMountainUsesFirstSprite() {
        var overlay = Civ3TerrainOverlay.select("mountains", "grassland", false, false, null, "coast", "plains", "plains", 4, 4);

        assertThat(overlay).contains(new Civ3TerrainOverlay("Art/Terrain/Mountains.pcx", 0, 0, 128, 88));
    }

    @Test
    void mountainSurroundedByForestIsForested() {
        var overlay = Civ3TerrainOverlay.select("mountains", "grassland", false, false, "forest", "forest", "hills", "jungle", 4, 4);

        // Возвышенность только на юго-западе (4): строка 1, столбец 0.
        assertThat(overlay).contains(new Civ3TerrainOverlay("Art/Terrain/mountain forests.pcx", 0, 88, 128, 88));
    }

    @Test
    void forestSheetDependsOnBaseTerrain() {
        var grass = Civ3TerrainOverlay.select("forest", "grassland", false, false, "plains", "plains", "plains", "plains", 0, 0);
        var plains = Civ3TerrainOverlay.select("forest", "plains", false, false, "plains", "plains", "plains", "plains", 0, 0);
        var tundra = Civ3TerrainOverlay.select("forest", "tundra", false, false, "plains", "plains", "plains", "plains", 0, 0);

        assertThat(grass.orElseThrow().file()).isEqualTo("Art/Terrain/grassland forests.pcx");
        // Блок больших лиственных лесов: четыре столбца, две строки, начиная с 352-й.
        assertThat(grass.orElseThrow().x()).isIn(0, 128, 256, 384);
        assertThat(grass.orElseThrow().y()).isIn(352, 440);
        assertThat(plains.orElseThrow().file()).isEqualTo("Art/Terrain/plains forests.pcx");
        assertThat(tundra.orElseThrow().file()).isEqualTo("Art/Terrain/tundra forests.pcx");
    }

    @Test
    void vegetationNextToWaterUsesSmallSprites() {
        var inland = Civ3TerrainOverlay.select("jungle", "grassland", false, false, "plains", "plains", "plains", "plains", 6, 3);
        var coastal = Civ3TerrainOverlay.select("jungle", "grassland", false, false, "plains", "coast", "plains", "plains", 6, 3);

        // Большие джунгли — две верхние строки листа; малые лежат блоком ниже, в нём шесть столбцов.
        assertThat(inland.orElseThrow().y()).isIn(0, 88);
        assertThat(inland.orElseThrow().x()).isLessThan(4 * 128);
        assertThat(coastal.orElseThrow().y()).isIn(176, 264);
        assertThat(coastal.orElseThrow().x()).isLessThan(6 * 128);
        assertThat(coastal.orElseThrow().file()).isEqualTo("Art/Terrain/grassland forests.pcx");
    }

    @Test
    void snowCappedMountainUsesSnowSheetWithSameShape() {
        var bare = Civ3TerrainOverlay.select("mountains", "tundra", false, false, "plains", "mountains", "plains", "hills", 4, 4);
        var snowy = Civ3TerrainOverlay.select("mountains", "tundra", true, false, "plains", "mountains", "plains", "hills", 4, 4);

        assertThat(snowy.orElseThrow().file()).isEqualTo("Art/Terrain/Mountains-snow.pcx");
        assertThat(snowy.orElseThrow().x()).isEqualTo(bare.orElseThrow().x());
        assertThat(snowy.orElseThrow().y()).isEqualTo(bare.orElseThrow().y());
        // Холмам снег не положен: признак игнорируется.
        assertThat(Civ3TerrainOverlay.select("hills", "tundra", true, false, null, null, null, null, 0, 0)
                .orElseThrow().file()).isEqualTo("Art/Terrain/xhills.pcx");
    }

    @Test
    void pineForestUsesThirdBlockOfForestSheet() {
        var pine = Civ3TerrainOverlay.select("forest", "plains", false, true, "plains", "coast", "plains", "plains", 6, 3);

        assertThat(pine.orElseThrow().file()).isEqualTo("Art/Terrain/plains forests.pcx");
        assertThat(pine.orElseThrow().y()).isIn(704, 792);
        assertThat(pine.orElseThrow().x()).isLessThan(6 * 128);
    }

    @Test
    void seaIceEdgeFacesOpenWater() {
        // Северная шапка: ниже льда нет — кромка снизу (вторая строка листа).
        assertThat(Civ3TerrainOverlay.seaIce(true, false, 4, 1).y()).isEqualTo(64);
        // Южная шапка: выше льда нет — кромка сверху (четвёртая строка).
        assertThat(Civ3TerrainOverlay.seaIce(false, true, 4, 98).y()).isEqualTo(192);
        // Внутри шапки — сплошной лёд (первая или третья строка).
        assertThat(Civ3TerrainOverlay.seaIce(true, true, 4, 0).y()).isIn(0, 128);
        assertThat(Civ3TerrainOverlay.seaIce(true, true, 4, 0).file()).isEqualTo("Art/Terrain/polarICEcaps-final.pcx");
    }

    @Test
    void riverSpriteIsMaskOfSidesMeetingAtThePoint() {
        assertThat(Civ3TerrainOverlay.river(false, false, false, false, false)).isEmpty();
        // Вверх-право (2) и вниз-лево (4): спрайт 6 — строка 1, столбец 2.
        assertThat(Civ3TerrainOverlay.river(false, true, true, false, false))
                .contains(new Civ3TerrainOverlay("Art/Terrain/deltaRivers.pcx", 256, 64, 128, 64));
        // Одна сторона: на суше это исток, у воды — дельта.
        assertThat(Civ3TerrainOverlay.river(false, false, false, true, false).orElseThrow().file())
                .isEqualTo("Art/Terrain/mtnRivers.pcx");
        assertThat(Civ3TerrainOverlay.river(false, false, false, true, true))
                .contains(new Civ3TerrainOverlay("Art/Terrain/deltaRivers.pcx", 0, 128, 128, 64));
    }

    @Test
    void floodPlainSpriteFollowsRiverSides() {
        assertThat(Civ3TerrainOverlay.floodPlain(false, false, false, false)).isEmpty();
        assertThat(Civ3TerrainOverlay.floodPlain(true, false, false, true))
                .contains(new Civ3TerrainOverlay("Art/Terrain/floodplains.pcx", 128, 128, 128, 64));
    }

    @Test
    void marshHasItsOwnSheet() {
        var overlay = Civ3TerrainOverlay.select("marsh", "grassland", false, false, "plains", "plains", "plains", "plains", 2, 0);

        assertThat(overlay.orElseThrow().file()).isEqualTo("Art/Terrain/marsh.pcx");
        assertThat(overlay.orElseThrow().y()).isIn(0, 88);
        assertThat(overlay.orElseThrow().x()).isLessThan(4 * 128);
    }

    @Test
    void hillsWithOwnForestUseOvergrownSheet() {
        // Вокруг голые луга, но лес растёт на самих холмах.
        assertThat(Civ3TerrainOverlay.select("hills", "forest", "grassland", false, false,
                "grassland", "grassland", "grassland", "grassland", 4, 4).orElseThrow().file())
                .isEqualTo("Art/Terrain/hill forests.pcx");
        assertThat(Civ3TerrainOverlay.select("hills", "jungle", "grassland", false, false,
                "grassland", "hills", "grassland", "grassland", 4, 4).orElseThrow())
                .isEqualTo(new Civ3TerrainOverlay("Art/Terrain/hill jungle.pcx", 256, 0, 128, 72));
        assertThat(Civ3TerrainOverlay.select("hills", null, "grassland", false, false,
                "grassland", "grassland", "grassland", "grassland", 4, 4).orElseThrow().file())
                .isEqualTo("Art/Terrain/xhills.pcx");
    }

    @Test
    void vegetationUsesAllVariantsWithoutVisibleRows() {
        // На куске карты встречаются все восемь больших лесов...
        java.util.Set<Integer> seen = new java.util.TreeSet<>();
        int sameAsRightNeighbour = 0;
        int pairs = 0;
        for (int y = 0; y < 20; y++) {
            for (int x = y % 2; x < 40; x += 2) {
                var here = Civ3TerrainOverlay.select("forest", "grassland", false, false,
                        "plains", "plains", "plains", "plains", x, y).orElseThrow();
                var right = Civ3TerrainOverlay.select("forest", "grassland", false, false,
                        "plains", "plains", "plains", "plains", x + 2, y).orElseThrow();
                seen.add(here.x() * 1000 + here.y());
                sameAsRightNeighbour += here.equals(right) ? 1 : 0;
                pairs++;
            }
        }
        assertThat(seen).hasSize(8);
        // ...и соседи по строке совпадают примерно в одном случае из восьми, а не по правилу.
        assertThat((double) sameAsRightNeighbour / pairs).isBetween(0.04, 0.25);
        // Одна и та же клетка всегда рисуется одинаково.
        assertThat(Civ3TerrainOverlay.variant(7, 3, 8)).isEqualTo(Civ3TerrainOverlay.variant(7, 3, 8));
    }
}
