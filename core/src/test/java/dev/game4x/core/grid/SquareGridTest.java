package dev.game4x.core.grid;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SquareGridTest {

    @Test
    void cornerHasThreeNeighbours() {
        var grid = new SquareGrid(10, 10, false);
        assertThat(grid.neighbors(new TilePos(0, 0))).hasSize(3);
    }

    @Test
    void innerTileHasEightNeighbours() {
        var grid = new SquareGrid(10, 10, false);
        assertThat(grid.neighbors(new TilePos(5, 5))).hasSize(8);
    }

    @Test
    void diagonalCostsSameAsStraight() {
        var grid = new SquareGrid(10, 10, false);
        assertThat(grid.distance(new TilePos(0, 0), new TilePos(3, 3))).isEqualTo(3);
        assertThat(grid.distance(new TilePos(0, 0), new TilePos(3, 1))).isEqualTo(3);
    }

    @Test
    void wrapsAlongX() {
        var grid = new SquareGrid(10, 5, true);
        assertThat(grid.distance(new TilePos(0, 0), new TilePos(9, 0))).isEqualTo(1);
        assertThat(grid.neighbors(new TilePos(0, 2))).contains(new TilePos(9, 2));
    }

    @Test
    void areaOfRadiusTwoIsTwentyFiveTiles() {
        var grid = new SquareGrid(20, 20, false);
        assertThat(grid.area(new TilePos(10, 10), 2)).hasSize(25);
    }

    @Test
    void corruptionDistanceIsMaxPlusHalfOfMin() {
        var grid = new SquareGrid(10, 10, false);
        assertThat(grid.corruptionDistance(grid.indexOf(1, 1), grid.indexOf(5, 3))).isEqualTo(5);
        assertThat(grid.corruptionDistance(grid.indexOf(1, 1), grid.indexOf(1, 1))).isZero();
        assertThat(grid.corruptionMaxDistance()).isEqualTo(7);
    }
}
