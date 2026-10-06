package dev.game4x.core.path;

import dev.game4x.core.grid.SquareGrid;
import dev.game4x.core.grid.TilePos;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PathfinderTest {

    private final SquareGrid grid = new SquareGrid(10, 10, false);
    private final Pathfinder pathfinder = new Pathfinder(grid);

    @Test
    void straightLineOnFlatTerrain() {
        var path = pathfinder.findPath(new TilePos(0, 0), new TilePos(5, 3), (f, t) -> 1, 1);
        assertThat(path).isPresent();
        assertThat(path.get()).hasSize(6).startsWith(new TilePos(0, 0)).endsWith(new TilePos(5, 3));
    }

    @Test
    void goesAroundWall() {
        MoveCost wall = (f, t) -> (grid.x(t) == 5 && grid.y(t) < 9) ? MoveCost.IMPASSABLE : 1;
        var path = pathfinder.findPath(new TilePos(0, 0), new TilePos(9, 0), wall, 1);
        assertThat(path).isPresent();
        assertThat(path.get()).hasSize(19); // 9 шагов вниз до прохода и 9 обратно вверх
    }

    @Test
    void noPathWhenFullyBlocked() {
        MoveCost wall = (f, t) -> grid.x(t) == 5 ? MoveCost.IMPASSABLE : 1;
        assertThat(pathfinder.findPath(new TilePos(0, 0), new TilePos(9, 0), wall, 1)).isEmpty();
    }

    @Test
    void prefersCheaperTerrain() {
        // клетки с y == 0 — «дорога» стоимостью 1, остальное — «холмы» стоимостью 3
        MoveCost roads = (f, t) -> grid.y(t) == 0 ? 1 : 3;
        var path = pathfinder.findPath(new TilePos(0, 0), new TilePos(6, 0), roads, 1).orElseThrow();
        assertThat(path).allMatch(p -> p.y() == 0);
    }

    @Test
    void worksOnTileNumbersAndReusesScratchMemory() {
        MoveCost wall = (f, t) -> (grid.x(t) == 5 && grid.y(t) < 9) ? MoveCost.IMPASSABLE : 1;
        Pathfinder.Scratch scratch = pathfinder.newScratch();
        int start = grid.indexOf(0, 0);
        int goal = grid.indexOf(9, 0);

        int[] first = pathfinder.findPath(start, goal, wall, 1, scratch);
        // Вторым поиском в той же памяти — другой маршрут: остатки первого мешать не должны.
        int[] other = pathfinder.findPath(goal, grid.indexOf(6, 9), (f, t) -> 1, 1, scratch);
        int[] again = pathfinder.findPath(start, goal, wall, 1, scratch);

        assertThat(first).hasSize(19).startsWith(start).endsWith(goal);
        assertThat(other).hasSize(10);
        assertThat(again).isEqualTo(first);
        assertThat(pathfinder.findPath(start, goal, (f, t) -> grid.x(t) == 5 ? MoveCost.IMPASSABLE : 1, 1, scratch))
                .isEmpty();
        assertThat(pathfinder.findPath(start, start, wall, 1, scratch)).containsExactly(start);
    }

    @Test
    void isDeterministic() {
        MoveCost flat = (f, t) -> 1;
        var first = pathfinder.findPath(new TilePos(0, 0), new TilePos(7, 4), flat, 1);
        for (int i = 0; i < 20; i++) {
            assertThat(pathfinder.findPath(new TilePos(0, 0), new TilePos(7, 4), flat, 1)).isEqualTo(first);
        }
    }
}
