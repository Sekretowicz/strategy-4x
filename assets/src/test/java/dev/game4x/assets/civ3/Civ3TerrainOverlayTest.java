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

        assertThat(grass).contains(new Civ3TerrainOverlay("Art/Terrain/grassland forests.pcx", 0, 352, 128, 88));
        assertThat(plains.orElseThrow().file()).isEqualTo("Art/Terrain/plains forests.pcx");
        assertThat(tundra.orElseThrow().file()).isEqualTo("Art/Terrain/tundra forests.pcx");
    }

    @Test
    void vegetationNextToWaterUsesSmallSprites() {
        var inland = Civ3TerrainOverlay.select("jungle", "grassland", false, false, "plains", "plains", "plains", "plains", 6, 3);
        var coastal = Civ3TerrainOverlay.select("jungle", "grassland", false, false, "plains", "coast", "plains", "plains", 6, 3);

        // Столбец 3, вторая строка варианта; малые спрайты лежат блоком ниже больших.
        assertThat(inland).contains(new Civ3TerrainOverlay("Art/Terrain/grassland forests.pcx", 384, 88, 128, 88));
        assertThat(coastal).contains(new Civ3TerrainOverlay("Art/Terrain/grassland forests.pcx", 384, 264, 128, 88));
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

        assertThat(pine).contains(new Civ3TerrainOverlay("Art/Terrain/plains forests.pcx", 384, 792, 128, 88));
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

        assertThat(overlay).contains(new Civ3TerrainOverlay("Art/Terrain/marsh.pcx", 128, 0, 128, 88));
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
}
