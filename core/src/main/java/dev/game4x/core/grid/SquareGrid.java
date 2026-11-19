package dev.game4x.core.grid;

import java.util.ArrayList;
import java.util.List;

/**
 * Квадратная сетка с 8 направлениями движения, как в Civ3/Civ4.
 * Диагональный шаг стоит столько же, сколько прямой, поэтому расстояние — Чебышёва.
 * Опционально заворачивается по X (цилиндрическая карта).
 */
public final class SquareGrid implements GridTopology {

    private static final int[][] DIRECTIONS = {
            {0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}
    };

    private final int width;
    private final int height;
    private final boolean wrapX;
    private final int[] neighborTable;

    public SquareGrid(int width, int height, boolean wrapX) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Grid size must be positive: " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
        this.wrapX = wrapX;
        this.neighborTable = new int[width * height * DIRECTIONS.length];
        for (int tile = 0; tile < width * height; tile++) {
            for (int d = 0; d < DIRECTIONS.length; d++) {
                neighborTable[tile * DIRECTIONS.length + d] =
                        indexOf(tile % width + DIRECTIONS[d][0], tile / width + DIRECTIONS[d][1]);
            }
        }
    }

    @Override
    public int x(int tile) {
        return tile % width;
    }

    @Override
    public int y(int tile) {
        return tile / width;
    }

    @Override
    public int indexOf(int x, int y) {
        if (y < 0 || y >= height) {
            return NO_TILE;
        }
        if (wrapX) {
            x = Math.floorMod(x, width);
        } else if (x < 0 || x >= width) {
            return NO_TILE;
        }
        return y * width + x;
    }

    @Override
    public int directions() {
        return DIRECTIONS.length;
    }

    @Override
    public boolean touchesAtCorner(int direction) {
        // Направления идут по кругу с севера: нечётные — диагонали.
        return (direction & 1) != 0;
    }

    @Override
    public int[] neighborTable() {
        return neighborTable;
    }

    @Override
    public int distance(int a, int b) {
        int dx = Math.abs(a % width - b % width);
        if (wrapX) {
            dx = Math.min(dx, width - dx);
        }
        return Math.max(dx, Math.abs(a / width - b / width));
    }

    @Override
    public int corruptionDistance(int a, int b) {
        int dx = Math.abs(a % width - b % width);
        if (wrapX) {
            dx = Math.min(dx, width - dx);
        }
        int dy = Math.abs(a / width - b / width);
        return Math.max(dx, dy) + Math.min(dx, dy) / 2;
    }

    @Override
    public int corruptionMaxDistance() {
        // Ширина в клетках; в удвоенных координатах ромбовой карты она вдвое больше.
        return Math.max(1, (2 * width + height) / 4);
    }

    @Override
    public int area(int center, int radius, int[] out) {
        int cx = center % width;
        int cy = center / width;
        int count = 0;
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int tile = indexOf(cx + dx, cy + dy);
                if (tile != NO_TILE) {
                    out[count++] = tile;
                }
            }
        }
        return count;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public boolean wrapsX() {
        return wrapX;
    }

    @Override
    public boolean wrapsY() {
        return false;
    }

    @Override
    public boolean contains(TilePos pos) {
        boolean xOk = wrapX || (pos.x() >= 0 && pos.x() < width);
        return xOk && pos.y() >= 0 && pos.y() < height;
    }

    @Override
    public TilePos normalize(TilePos pos) {
        if (!wrapX) {
            return pos;
        }
        return new TilePos(Math.floorMod(pos.x(), width), pos.y());
    }

    @Override
    public int tileCount() {
        return width * height;
    }

    @Override
    public int indexOf(TilePos pos) {
        if (!contains(pos)) {
            throw new IllegalArgumentException("Position is outside the map: " + pos);
        }
        TilePos p = normalize(pos);
        return p.y() * width + p.x();
    }

    @Override
    public TilePos posAt(int index) {
        return new TilePos(index % width, index / width);
    }

    @Override
    public List<TilePos> neighbors(TilePos pos) {
        List<TilePos> result = new ArrayList<>(8);
        for (int[] d : DIRECTIONS) {
            TilePos candidate = new TilePos(pos.x() + d[0], pos.y() + d[1]);
            if (contains(candidate)) {
                result.add(normalize(candidate));
            }
        }
        return result;
    }

    @Override
    public int distance(TilePos a, TilePos b) {
        int dx = Math.abs(a.x() - b.x());
        if (wrapX) {
            dx = Math.min(dx, width - dx);
        }
        int dy = Math.abs(a.y() - b.y());
        return Math.max(dx, dy);
    }

    @Override
    public List<TilePos> area(TilePos center, int radius) {
        List<TilePos> result = new ArrayList<>();
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                TilePos candidate = new TilePos(center.x() + dx, center.y() + dy);
                if (contains(candidate)) {
                    result.add(normalize(candidate));
                }
            }
        }
        return result;
    }
}
