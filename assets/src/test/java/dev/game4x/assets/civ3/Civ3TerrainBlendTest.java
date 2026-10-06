package dev.game4x.assets.civ3;

import org.junit.jupiter.api.Test;

import static dev.game4x.assets.civ3.Civ3BaseTerrain.COAST;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.DESERT;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.GRASSLAND;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.OCEAN;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.PLAINS;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.SEA;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.TUNDRA;
import static org.assertj.core.api.Assertions.assertThat;

class Civ3TerrainBlendTest {

    @Test
    void indexIsTernaryNumberOverCorners() {
        // Пример из OpenCiv3: N=grass, NW=coast, NE=tundra, центр=coast → 1 + 6 + 0 + 54.
        assertThat(Civ3TerrainBlend.select(GRASSLAND, COAST, TUNDRA, COAST, 0))
                .isEqualTo(new Civ3TerrainBlend(Civ3TerrainSheet.XTGC, 61));
    }

    @Test
    void uniformLandUsesSpriteOfItsSlot() {
        assertThat(Civ3TerrainBlend.select(GRASSLAND, GRASSLAND, GRASSLAND, GRASSLAND, 7))
                .isEqualTo(new Civ3TerrainBlend(Civ3TerrainSheet.XDGC, 40));
        assertThat(Civ3TerrainBlend.select(TUNDRA, TUNDRA, TUNDRA, TUNDRA, 7))
                .isEqualTo(new Civ3TerrainBlend(Civ3TerrainSheet.XTGC, 0));
    }

    @Test
    void sheetCoversAllTerrainsOfTheVertex() {
        assertThat(Civ3TerrainBlend.select(DESERT, PLAINS, GRASSLAND, DESERT, 0).sheet())
                .isEqualTo(Civ3TerrainSheet.XDGP);
        assertThat(Civ3TerrainBlend.select(DESERT, PLAINS, COAST, DESERT, 0).sheet())
                .isEqualTo(Civ3TerrainSheet.XDPC);
        assertThat(Civ3TerrainBlend.select(PLAINS, GRASSLAND, COAST, COAST, 0).sheet())
                .isEqualTo(Civ3TerrainSheet.XPGC);
    }

    @Test
    void openWaterPicksVariantByArgument() {
        assertThat(Civ3TerrainBlend.select(OCEAN, OCEAN, OCEAN, OCEAN, 85))
                .isEqualTo(new Civ3TerrainBlend(Civ3TerrainSheet.WOOO, 4));
        assertThat(Civ3TerrainBlend.select(SEA, SEA, SEA, SEA, -1))
                .isEqualTo(new Civ3TerrainBlend(Civ3TerrainSheet.WSSS, 80));
    }

    @Test
    void mixedWaterUsesCoastSeaOceanSheet() {
        assertThat(Civ3TerrainBlend.select(COAST, SEA, OCEAN, COAST, 0))
                .isEqualTo(new Civ3TerrainBlend(Civ3TerrainSheet.WCSO, 3 + 18));
    }

    @Test
    void terrainMissingFromSheetIsReplacedInsteadOfFailing() {
        // Суша рядом с морем: моря в листах суши нет, рисуется как побережье.
        assertThat(Civ3TerrainBlend.select(GRASSLAND, SEA, GRASSLAND, GRASSLAND, 0))
                .isEqualTo(Civ3TerrainBlend.select(GRASSLAND, COAST, GRASSLAND, GRASSLAND, 0));
        // Тундра рядом с пустыней в Civ3 невозможна: пустыня рисуется лугом.
        assertThat(Civ3TerrainBlend.select(TUNDRA, DESERT, TUNDRA, TUNDRA, 0))
                .isEqualTo(Civ3TerrainBlend.select(TUNDRA, GRASSLAND, TUNDRA, TUNDRA, 0));
    }

    @Test
    void rowAndColumnFollowNineColumnLayout() {
        Civ3TerrainBlend blend = new Civ3TerrainBlend(Civ3TerrainSheet.XTGC, 61);
        assertThat(blend.column()).isEqualTo(7);
        assertThat(blend.row()).isEqualTo(6);
    }
}
