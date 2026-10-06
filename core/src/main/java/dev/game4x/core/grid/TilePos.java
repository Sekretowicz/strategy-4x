package dev.game4x.core.grid;

/** Координаты клетки в логической сетке (не в экранных координатах). */
public record TilePos(int x, int y) {
    @Override
    public String toString() {
        return "(" + x + "," + y + ")";
    }
}
