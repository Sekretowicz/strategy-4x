package dev.game4x.core.world;

import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.view.MapSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorldMapTest {

    private static final TerrainDef GRASS = new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 1, 0, 10, Set.of());
    private static final TerrainDef FOREST = new TerrainDef("forest", TerrainAxis.COVER, "Forest", 2, false, 1, 2, 0, 25, Set.of());
    private static final TerrainDef COAST =
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER));

    @Test
    void tileHasRuleTerrainAndBaseLayer() {
        var grid = new DiamondGrid(4, 2, false);
        // Клетки по порядку: (0,0), (2,0), (1,1), (3,1).
        var map = new WorldMap(grid, List.of(GRASS, FOREST, COAST), new short[] {0, 1, 2, 0}, new short[] {0, 0, 2, 0});

        assertThat(map.terrainAt(new TilePos(2, 0))).isEqualTo(FOREST);
        assertThat(map.baseTerrainAt(new TilePos(2, 0))).isEqualTo(GRASS);
        assertThat(map.terrainAt(new TilePos(1, 1)).isWater()).isTrue();
    }

    @Test
    void tileHasIndependentGroundReliefAndCover() {
        var grid = new DiamondGrid(4, 2, false);
        TerrainDef hills = new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of());
        byte none = WorldMap.NONE;
        // Клетка (2,0) — лес на холмах на лугу; клетка (1,1) — голые холмы.
        var map = new WorldMap(grid, List.of(GRASS, FOREST, hills), new byte[] {0, 0, 0, 0},
                new byte[] {none, 2, 2, none}, new byte[] {none, 1, none, none}, new byte[4], Rivers.none(grid));

        assertThat(map.groundAt(1)).isEqualTo(GRASS);
        assertThat(map.reliefAt(1)).isEqualTo(hills);
        assertThat(map.coverAt(1)).isEqualTo(FOREST);
        assertThat(map.terrainAt(1)).isEqualTo(FOREST);
        assertThat(map.terrainAt(2)).isEqualTo(hills);
        assertThat(map.reliefAt(0)).isNull();
        assertThat(map.coverIndex(0)).isEqualTo(WorldMap.NO_TYPE);
        assertThat(map.moveCost(0)).isEqualTo(1);
        assertThat(map.moveCost(1)).isEqualTo(2);
        // Тип нельзя положить не на свою ось.
        assertThatThrownBy(() -> new WorldMap(grid, List.of(GRASS, FOREST), new byte[] {0, 1, 0, 0},
                new byte[] {none, none, none, none}, new byte[] {none, none, none, none}, new byte[4],
                Rivers.none(grid))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void snapshotShowsTheSameMap() {
        var grid = new DiamondGrid(4, 2, false);
        var map = new WorldMap(grid, List.of(GRASS, FOREST), new short[] {0, 1, 0, 0}, new short[] {0, 0, 0, 0});

        MapSnapshot snapshot = MapSnapshot.of(map);

        assertThat(snapshot.grid()).isSameAs(grid);
        assertThat(snapshot.terrainAt(new TilePos(2, 0))).isEqualTo(FOREST);
        assertThat(snapshot.baseTerrainAt(new TilePos(2, 0))).isEqualTo(GRASS);
    }

    @Test
    void riversLieOnBordersBetweenTiles() {
        var grid = new DiamondGrid(4, 2, false);
        Rivers rivers = Rivers.of(grid, List.of(
                Edge.of(new TilePos(0, 0), new TilePos(1, 1)),
                Edge.of(new TilePos(1, 1), new TilePos(0, 0))));
        var map = new WorldMap(grid, List.of(GRASS), new short[4], new short[4], new byte[4], rivers);

        assertThat(rivers.edges()).hasSize(1);
        assertThat(map.rivers().between(new TilePos(1, 1), new TilePos(0, 0))).isTrue();
        assertThat(map.rivers().between(new TilePos(1, 1), new TilePos(2, 0))).isFalse();
        assertThat(map.rivers().borders(new TilePos(0, 0))).isTrue();
        assertThat(map.rivers().borders(new TilePos(3, 1))).isFalse();
        assertThat(MapSnapshot.of(map).hasRiver(new TilePos(0, 0), new TilePos(1, 1))).isTrue();
    }

    @Test
    void rejectsWrongArraySizeAndUnknownTerrain() {
        var grid = new DiamondGrid(4, 2, false);
        assertThatThrownBy(() -> new WorldMap(grid, List.of(GRASS), new short[3], new short[4]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorldMap(grid, List.of(GRASS), new short[] {0, 0, 5, 0}, new short[4]))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
