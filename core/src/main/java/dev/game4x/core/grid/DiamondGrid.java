package dev.game4x.core.grid;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Квадратная сетка, повёрнутая на 45°: прямоугольная карта из ромбов, как в Civ3.
 * Те же 8 направлений и та же цена диагонали, что у {@link SquareGrid}, но другая форма карты
 * и другой заворот.
 *
 * <p>Координаты «удвоенные»: клетка существует, только если {@code x + y} чётно. Шаг по экранной
 * диагонали меняет обе координаты на 1, шаг строго вверх/вниз или влево/вправо — одну на 2.
 * В строке {@code width / 2} клеток. Заворот по X и по Y идёт именно в этих координатах, поэтому
 * привести такую карту к {@link SquareGrid} поворотом нельзя. С обоими заворотами карта — тор.
 *
 * <p>Углы клеток — позиции, где {@code x + y} нечётно: у клетки {@code (x, y)} это точки на единицу
 * выше, ниже, левее и правее. Стороны клеток идут между углами по диагонали.
 */
public final class DiamondGrid implements GridTopology, CornerTopology {

    /** По часовой стрелке, начиная с севера (верх экрана). */
    private static final int[][] DIRECTIONS = {
            {0, -2}, {1, -1}, {2, 0}, {1, 1}, {0, 2}, {-1, 1}, {-2, 0}, {-1, -1}
    };
    /** От клетки к её углам и от угла к клеткам вокруг: север, восток, юг, запад. */
    private static final int[][] CROSS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    private final int width;
    private final int height;
    private final boolean wrapX;
    private final boolean wrapY;
    /** Клеток в строке. */
    private final int rowTiles;
    /** Углов в строке: по X они занимают позиции от -1 до width через одну. */
    private final int rowCorners;
    private final int[] neighborTable;

    public DiamondGrid(int width, int height, boolean wrapX) {
        this(width, height, wrapX, false);
    }

    /**
     * @param width  ширина в удвоенных координатах, чётная; клеток в строке вдвое меньше
     * @param height число строк; при завороте по Y — чётное, иначе на шве не сойдётся чётность
     */
    public DiamondGrid(int width, int height, boolean wrapX, boolean wrapY) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Grid size must be positive: " + width + "x" + height);
        }
        if (width % 2 != 0) {
            throw new IllegalArgumentException("Width must be even: " + width);
        }
        if (wrapY && height % 2 != 0) {
            throw new IllegalArgumentException("Height must be even to wrap along Y: " + height);
        }
        this.width = width;
        this.height = height;
        this.wrapX = wrapX;
        this.wrapY = wrapY;
        this.rowTiles = width / 2;
        this.rowCorners = width / 2 + 1;
        int tiles = rowTiles * height;
        this.neighborTable = new int[tiles * DIRECTIONS.length];
        for (int tile = 0; tile < tiles; tile++) {
            int x = x(tile);
            int y = y(tile);
            for (int d = 0; d < DIRECTIONS.length; d++) {
                neighborTable[tile * DIRECTIONS.length + d] = indexOf(x + DIRECTIONS[d][0], y + DIRECTIONS[d][1]);
            }
        }
    }

    @Override
    public int x(int tile) {
        int y = tile / rowTiles;
        return tile % rowTiles * 2 + (y & 1);
    }

    @Override
    public int y(int tile) {
        return tile / rowTiles;
    }

    @Override
    public int indexOf(int x, int y) {
        if (((x + y) & 1) != 0) {
            return NO_TILE;
        }
        if (wrapX) {
            x = Math.floorMod(x, width);
        } else if (x < 0 || x >= width) {
            return NO_TILE;
        }
        if (wrapY) {
            y = Math.floorMod(y, height);
        } else if (y < 0 || y >= height) {
            return NO_TILE;
        }
        return y * rowTiles + (x >> 1);
    }

    @Override
    public int directions() {
        return DIRECTIONS.length;
    }

    @Override
    public boolean touchesAtCorner(int direction) {
        // Ромбы касаются сторонами по экранным диагоналям (нечётные направления), а строго
        // вверх, вниз, влево и вправо — только углами.
        return (direction & 1) == 0;
    }

    @Override
    public int[] neighborTable() {
        return neighborTable;
    }

    @Override
    public int distance(int a, int b) {
        return steps(x(a) - x(b), y(a) - y(b));
    }

    @Override
    public int corruptionDistance(int a, int b) {
        int dx = Math.abs(x(a) - x(b));
        if (wrapX) {
            dx = Math.min(dx, width - dx);
        }
        int dy = Math.abs(y(a) - y(b));
        if (wrapY) {
            dy = Math.min(dy, height - dy);
        }
        // Оси ромба — экранные диагонали: вдоль СЗ/ЮВ и вдоль СВ/ЮЗ.
        int along = (dx + dy) / 2;
        int across = Math.abs(dx - dy) / 2;
        return Math.max(along, across) + Math.min(along, across) / 2;
    }

    @Override
    public int corruptionMaxDistance() {
        return Math.max(1, (width + height) / 4);
    }

    /** Расстояние между позициями одной чётности по разности их координат. */
    private int steps(int dx, int dy) {
        dx = Math.abs(dx);
        if (wrapX) {
            dx = Math.min(dx, width - dx);
        }
        dy = Math.abs(dy);
        if (wrapY) {
            dy = Math.min(dy, height - dy);
        }
        // В повёрнутых осях это расстояние Чебышёва: max(|dx + dy|, |dx - dy|) / 2.
        return (dx + dy) / 2;
    }

    @Override
    public int area(int center, int radius, int[] out) {
        int cx = x(center);
        int cy = y(center);
        int count = 0;
        // Обход по повёрнутым осям: там область — квадрат со стороной 2 * radius + 1.
        for (int v = -radius; v <= radius; v++) {
            for (int u = -radius; u <= radius; u++) {
                int tile = indexOf(cx + u - v, cy + u + v);
                if (tile != NO_TILE) {
                    out[count++] = tile;
                }
            }
        }
        return count;
    }

    // ---- Углы и стороны по номерам

    @Override
    public int cornerCount() {
        return rowCorners * (height + 2);
    }

    @Override
    public int cornerIndex(int x, int y) {
        if (((x + y) & 1) == 0) {
            return NO_CORNER;
        }
        if (wrapX) {
            x = Math.floorMod(x, width);
        }
        if (wrapY) {
            y = Math.floorMod(y, height);
        }
        if (x < -1 || x > width || y < -1 || y > height) {
            return NO_CORNER;
        }
        return (y + 1) * rowCorners + ((x + 1) >> 1);
    }

    @Override
    public int cornerX(int corner) {
        int row = corner / rowCorners;
        return corner % rowCorners * 2 - (row & 1);
    }

    @Override
    public int cornerY(int corner) {
        return corner / rowCorners - 1;
    }

    @Override
    public int tileCorner(int tile, int k) {
        return cornerIndex(x(tile) + CROSS[k][0], y(tile) + CROSS[k][1]);
    }

    @Override
    public int cornerTile(int corner, int k) {
        return indexOf(cornerX(corner) + CROSS[k][0], cornerY(corner) + CROSS[k][1]);
    }

    @Override
    public int cornerNeighbor(int corner, int k) {
        int[] d = DIRECTIONS[2 * k + 1];
        return cornerIndex(cornerX(corner) + d[0], cornerY(corner) + d[1]);
    }

    @Override
    public int cornerSide(int corner, int k) {
        // Сторона между углами разделяет две клетки: одна сдвинута от угла по X, другая по Y.
        int[] d = DIRECTIONS[2 * k + 1];
        int first = indexOf(cornerX(corner) + d[0], cornerY(corner));
        int second = indexOf(cornerX(corner), cornerY(corner) + d[1]);
        if (first == NO_TILE || second == NO_TILE) {
            return NO_SIDE;
        }
        // От первой клетки вторая лежит по диагонали «назад по X, вперёд по Y».
        return first * SIDES + (3 - k);
    }

    @Override
    public int sideNeighbor(int tile, int side) {
        return neighborTable[tile * DIRECTIONS.length + 2 * side + 1];
    }

    @Override
    public int cornerDistance(int a, int b) {
        return steps(cornerX(a) - cornerX(b), cornerY(a) - cornerY(b));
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
        return wrapY;
    }

    @Override
    public boolean contains(TilePos pos) {
        if (Math.floorMod(pos.x() + pos.y(), 2) != 0) {
            return false;
        }
        boolean xOk = wrapX || (pos.x() >= 0 && pos.x() < width);
        boolean yOk = wrapY || (pos.y() >= 0 && pos.y() < height);
        return xOk && yOk;
    }

    @Override
    public TilePos normalize(TilePos pos) {
        if (!wrapX && !wrapY) {
            return pos;
        }
        return new TilePos(
                wrapX ? Math.floorMod(pos.x(), width) : pos.x(),
                wrapY ? Math.floorMod(pos.y(), height) : pos.y());
    }

    @Override
    public int tileCount() {
        return width / 2 * height;
    }

    @Override
    public int indexOf(TilePos pos) {
        if (!contains(pos)) {
            throw new IllegalArgumentException("Position is outside the map: " + pos);
        }
        TilePos p = normalize(pos);
        return p.y() * (width / 2) + p.x() / 2;
    }

    @Override
    public TilePos posAt(int index) {
        int y = index / (width / 2);
        int x = index % (width / 2) * 2 + (y & 1);
        return new TilePos(x, y);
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
        if (wrapY) {
            dy = Math.min(dy, height - dy);
        }
        // В повёрнутых осях это расстояние Чебышёва: max(|dx + dy|, |dx - dy|) / 2.
        return (dx + dy) / 2;
    }

    @Override
    public List<TilePos> area(TilePos center, int radius) {
        List<TilePos> result = new ArrayList<>();
        // Обход по повёрнутым осям: там область — квадрат со стороной 2 * radius + 1.
        for (int v = -radius; v <= radius; v++) {
            for (int u = -radius; u <= radius; u++) {
                TilePos candidate = new TilePos(center.x() + u - v, center.y() + u + v);
                if (contains(candidate)) {
                    result.add(normalize(candidate));
                }
            }
        }
        return result;
    }

    @Override
    public List<TilePos> corners(TilePos tile) {
        return List.of(
                normalize(new TilePos(tile.x(), tile.y() - 1)),
                normalize(new TilePos(tile.x() + 1, tile.y())),
                normalize(new TilePos(tile.x(), tile.y() + 1)),
                normalize(new TilePos(tile.x() - 1, tile.y())));
    }

    @Override
    public List<TilePos> tilesAround(TilePos corner) {
        List<TilePos> result = new ArrayList<>(4);
        addIfOnMap(result, corner.x(), corner.y() - 1);
        addIfOnMap(result, corner.x() + 1, corner.y());
        addIfOnMap(result, corner.x(), corner.y() + 1);
        addIfOnMap(result, corner.x() - 1, corner.y());
        return result;
    }

    private void addIfOnMap(List<TilePos> tiles, int x, int y) {
        TilePos tile = new TilePos(x, y);
        if (contains(tile)) {
            tiles.add(normalize(tile));
        }
    }

    @Override
    public List<TilePos> cornerNeighbors(TilePos corner) {
        return List.of(
                normalize(new TilePos(corner.x() + 1, corner.y() - 1)),
                normalize(new TilePos(corner.x() + 1, corner.y() + 1)),
                normalize(new TilePos(corner.x() - 1, corner.y() + 1)),
                normalize(new TilePos(corner.x() - 1, corner.y() - 1)));
    }

    @Override
    public Optional<Edge> edgeBetween(TilePos corner, TilePos neighborCorner) {
        int dx = neighborCorner.x() - corner.x();
        int dy = neighborCorner.y() - corner.y();
        // Через шов заворота соседний угол оказывается «на другом конце» карты.
        if (wrapX && Math.abs(dx) > 1) {
            dx -= Integer.signum(dx) * width;
        }
        if (wrapY && Math.abs(dy) > 1) {
            dy -= Integer.signum(dy) * height;
        }
        if (Math.abs(dx) != 1 || Math.abs(dy) != 1) {
            return Optional.empty();
        }
        // Сторона между углами разделяет две клетки: одна сдвинута от угла по X, другая по Y.
        TilePos first = new TilePos(corner.x() + dx, corner.y());
        TilePos second = new TilePos(corner.x(), corner.y() + dy);
        if (!contains(first) || !contains(second)) {
            return Optional.empty();
        }
        return Optional.of(Edge.of(normalize(first), normalize(second)));
    }
}
