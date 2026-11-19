package dev.game4x.core.grid;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiamondGridTest {

    @Test
    void tileExistsOnlyWhenCoordinatesHaveSameParity() {
        var grid = new DiamondGrid(10, 10, false);
        assertThat(grid.contains(new TilePos(2, 4))).isTrue();
        assertThat(grid.contains(new TilePos(3, 5))).isTrue();
        assertThat(grid.contains(new TilePos(3, 4))).isFalse();
        assertThat(grid.contains(new TilePos(10, 4))).isFalse();
        assertThat(grid.tileCount()).isEqualTo(50);
    }

    @Test
    void innerTileHasEightNeighbours() {
        var grid = new DiamondGrid(10, 10, false);
        assertThat(grid.neighbors(new TilePos(4, 4))).containsExactly(
                new TilePos(4, 2), new TilePos(5, 3), new TilePos(6, 4), new TilePos(5, 5),
                new TilePos(4, 6), new TilePos(3, 5), new TilePos(2, 4), new TilePos(3, 3));
    }

    @Test
    void cornerHasThreeNeighbours() {
        var grid = new DiamondGrid(10, 10, false);
        assertThat(grid.neighbors(new TilePos(0, 0))).containsExactly(
                new TilePos(2, 0), new TilePos(1, 1), new TilePos(0, 2));
    }

    @Test
    void everyNeighbourIsOneStepAway() {
        var grid = new DiamondGrid(12, 12, false);
        TilePos center = new TilePos(6, 6);
        assertThat(grid.neighbors(center)).allSatisfy(n -> assertThat(grid.distance(center, n)).isEqualTo(1));
        assertThat(grid.distance(center, new TilePos(6, 0))).isEqualTo(3);
        assertThat(grid.distance(center, new TilePos(9, 3))).isEqualTo(3);
        assertThat(grid.distance(center, new TilePos(10, 4))).isEqualTo(3);
    }

    @Test
    void wrapsAlongX() {
        var grid = new DiamondGrid(10, 6, true);
        assertThat(grid.distance(new TilePos(0, 2), new TilePos(8, 2))).isEqualTo(1);
        assertThat(grid.neighbors(new TilePos(0, 2))).contains(new TilePos(8, 2), new TilePos(9, 1), new TilePos(9, 3));
        assertThat(grid.normalize(new TilePos(-1, 3))).isEqualTo(new TilePos(9, 3));
    }

    @Test
    void wrapsAlongY() {
        var grid = new DiamondGrid(10, 6, false, true);
        assertThat(grid.wrapsY()).isTrue();
        assertThat(grid.distance(new TilePos(4, 0), new TilePos(4, 4))).isEqualTo(1);
        assertThat(grid.neighbors(new TilePos(4, 0))).contains(new TilePos(4, 4), new TilePos(3, 5), new TilePos(5, 5));
        assertThat(grid.normalize(new TilePos(3, -1))).isEqualTo(new TilePos(3, 5));
        assertThat(grid.contains(new TilePos(-1, 1))).isFalse();
    }

    @Test
    void closedInBothDirectionsHasNoEdges() {
        var torus = new DiamondGrid(12, 8, true, true);
        for (int i = 0; i < torus.tileCount(); i++) {
            assertThat(torus.neighbors(torus.posAt(i))).hasSize(8).doesNotHaveDuplicates();
        }
        assertThat(torus.indexOf(new TilePos(-1, -1))).isEqualTo(torus.indexOf(new TilePos(11, 7)));
    }

    @Test
    void wrapAlongYNeedsEvenHeight() {
        assertThatThrownBy(() -> new DiamondGrid(10, 7, false, true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cornersLinkTilesIntoEdges() {
        var grid = new DiamondGrid(10, 10, false);
        TilePos tile = new TilePos(4, 4);

        assertThat(grid.corners(tile)).containsExactly(
                new TilePos(4, 3), new TilePos(5, 4), new TilePos(4, 5), new TilePos(3, 4));
        assertThat(grid.tilesAround(new TilePos(5, 4))).containsExactlyInAnyOrder(
                new TilePos(5, 3), new TilePos(6, 4), new TilePos(5, 5), new TilePos(4, 4));
        // Сторона между верхним и правым углом клетки — её граница с северо-восточным соседом.
        assertThat(grid.edgeBetween(new TilePos(4, 3), new TilePos(5, 4)))
                .contains(Edge.of(tile, new TilePos(5, 3)));
        assertThat(grid.edgeBetween(new TilePos(4, 3), new TilePos(4, 5))).isEmpty();
        // У края карты по одну сторону клетки нет.
        assertThat(grid.edgeBetween(new TilePos(0, -1), new TilePos(1, 0))).isEmpty();
    }

    @Test
    void cornersWorkAcrossWrapSeam() {
        var grid = new DiamondGrid(10, 6, true);

        assertThat(grid.corners(new TilePos(0, 2))).contains(new TilePos(9, 2));
        assertThat(grid.edgeBetween(new TilePos(9, 2), new TilePos(0, 1)))
                .contains(Edge.of(new TilePos(0, 2), new TilePos(9, 1)));
    }

    @Test
    void areaMatchesDistance() {
        var grid = new DiamondGrid(40, 40, false);
        TilePos center = new TilePos(20, 20);
        assertThat(grid.area(center, 2))
                .hasSize(25)
                .doesNotHaveDuplicates()
                .allSatisfy(p -> assertThat(grid.distance(center, p)).isLessThanOrEqualTo(2));
    }

    @Test
    void indexAndPositionAreInverse() {
        var grid = new DiamondGrid(8, 5, true);
        for (int i = 0; i < grid.tileCount(); i++) {
            TilePos pos = grid.posAt(i);
            assertThat(grid.contains(pos)).isTrue();
            assertThat(grid.indexOf(pos)).isEqualTo(i);
        }
        assertThat(grid.posAt(4)).isEqualTo(new TilePos(1, 1));
        assertThat(grid.indexOf(new TilePos(-1, 1))).isEqualTo(grid.indexOf(new TilePos(7, 1)));
    }

    @Test
    void tileNumberApiAgreesWithPositionApi() {
        for (DiamondGrid grid : new DiamondGrid[] {
                new DiamondGrid(10, 7, false), new DiamondGrid(10, 7, true),
                new DiamondGrid(12, 8, false, true), new DiamondGrid(12, 8, true, true)}) {
            int[] around = new int[25];
            for (int tile = 0; tile < grid.tileCount(); tile++) {
                TilePos pos = grid.posAt(tile);
                assertThat(new TilePos(grid.x(tile), grid.y(tile))).isEqualTo(pos);
                assertThat(grid.indexOf(pos.x(), pos.y())).isEqualTo(tile);

                List<TilePos> neighbors = new ArrayList<>();
                for (int d = 0; d < grid.directions(); d++) {
                    int n = grid.neighborTable()[tile * grid.directions() + d];
                    if (n != GridTopology.NO_TILE) {
                        neighbors.add(grid.posAt(n));
                        assertThat(grid.distance(tile, n)).isEqualTo(grid.distance(pos, grid.posAt(n)));
                    }
                }
                assertThat(neighbors).isEqualTo(grid.neighbors(pos));

                List<TilePos> area = new ArrayList<>();
                for (int i = 0, count = grid.area(tile, 2, around); i < count; i++) {
                    area.add(grid.posAt(around[i]));
                }
                assertThat(area).isEqualTo(grid.area(pos, 2));

                for (int k = 0; k < CornerTopology.SIDES; k++) {
                    int corner = grid.tileCorner(tile, k);
                    TilePos cornerPos = new TilePos(grid.cornerX(corner), grid.cornerY(corner));
                    assertThat(corner).isBetween(0, grid.cornerCount() - 1);
                    assertThat(cornerPos).isEqualTo(grid.corners(pos).get(k));
                    assertThat(grid.cornerIndex(cornerPos.x(), cornerPos.y())).isEqualTo(corner);

                    List<TilePos> tiles = new ArrayList<>();
                    for (int t = 0; t < CornerTopology.SIDES; t++) {
                        if (grid.cornerTile(corner, t) != GridTopology.NO_TILE) {
                            tiles.add(grid.posAt(grid.cornerTile(corner, t)));
                        }
                    }
                    assertThat(tiles).isEqualTo(grid.tilesAround(cornerPos));

                    for (int n = 0; n < CornerTopology.SIDES; n++) {
                        TilePos nextPos = grid.cornerNeighbors(cornerPos).get(n);
                        int side = grid.cornerSide(corner, n);
                        Optional<Edge> edge = grid.edgeBetween(cornerPos, nextPos);
                        assertThat(side != CornerTopology.NO_SIDE).isEqualTo(edge.isPresent());
                        if (edge.isPresent()) {
                            int first = side / CornerTopology.SIDES;
                            int second = grid.sideNeighbor(first, side % CornerTopology.SIDES);
                            assertThat(Edge.of(grid.posAt(first), grid.posAt(second))).isEqualTo(edge.get());
                            // С другой стороны границы это сторона «напротив».
                            assertThat(grid.sideNeighbor(second, side % CornerTopology.SIDES ^ 2)).isEqualTo(first);
                        }
                    }
                }
            }
        }
    }

    @Test
    void rejectsOddWidth() {
        assertThatThrownBy(() -> new DiamondGrid(9, 5, false)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void corruptionDistanceCountsDiagonalAxesWithHalfOfTheShorterOne() {
        var grid = new DiamondGrid(20, 20, false);
        int origin = grid.indexOf(4, 4);
        // Вдоль одной диагонали — по шагу на клетку.
        assertThat(grid.corruptionDistance(origin, grid.indexOf(6, 6))).isEqualTo(2);
        assertThat(grid.corruptionDistance(origin, grid.indexOf(6, 2))).isEqualTo(2);
        // Строго вправо на 4 удвоенных — по два шага вдоль обеих осей: 2 + 2/2.
        assertThat(grid.corruptionDistance(origin, grid.indexOf(8, 4))).isEqualTo(3);
        assertThat(grid.corruptionDistance(origin, grid.indexOf(4, 8))).isEqualTo(3);
        assertThat(grid.corruptionDistance(origin, origin)).isZero();
        assertThat(grid.corruptionDistance(origin, grid.indexOf(8, 4)))
                .isEqualTo(grid.corruptionDistance(grid.indexOf(8, 4), origin));
        assertThat(grid.corruptionMaxDistance()).isEqualTo(10);
    }

    @Test
    void corruptionDistanceWrapsAroundTheMap() {
        var grid = new DiamondGrid(10, 10, true, true);
        // По краям карты 0 и 8 соседи через шов: 2 удвоенных единицы, а не 8.
        assertThat(grid.corruptionDistance(grid.indexOf(0, 4), grid.indexOf(8, 4)))
                .isEqualTo(grid.corruptionDistance(grid.indexOf(0, 4), grid.indexOf(2, 4)));
        assertThat(grid.corruptionDistance(grid.indexOf(0, 0), grid.indexOf(0, 8)))
                .isEqualTo(grid.corruptionDistance(grid.indexOf(0, 0), grid.indexOf(0, 2)));
    }
}
