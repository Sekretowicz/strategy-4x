package dev.game4x.core.world;

import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Реки карты. Река не занимает клетку, а идёт по границе между двумя клетками, как в Civ3 и Civ4.
 *
 * <p>Хранится байт на клетку: бит {@code k} — река течёт вдоль стороны {@code k} этой клетки
 * (нумерация сторон — {@link CornerTopology#sideNeighbor}). Граница отмечена у обеих клеток,
 * которые она делит, поэтому любой вопрос о клетке — одна проверка её байта.
 * Неизменяемы.
 */
public final class Rivers {

    private static final int SIDES = CornerTopology.SIDES;

    private final GridTopology grid;
    /** Стороны и углы клеток; {@code null} у сетки, которая их не знает, — там рек нет. */
    private final CornerTopology corners;
    private final byte[] sides;
    private final int edgeCount;

    private Rivers(GridTopology grid, byte[] sides) {
        this.grid = grid;
        this.corners = grid instanceof CornerTopology c ? c : null;
        this.sides = sides;
        int marks = 0;
        for (byte mask : sides) {
            marks += Integer.bitCount(mask);
        }
        this.edgeCount = marks / 2;
    }

    public static Rivers none(GridTopology grid) {
        return new Rivers(grid, new byte[grid.tileCount()]);
    }

    /**
     * @param sides маска сторон с рекой для каждой клетки. Достаточно отметить границу у одной из
     *              двух клеток; стороны, за которыми карты нет, отбрасываются
     */
    public static Rivers ofSides(GridTopology grid, byte[] sides) {
        if (sides.length != grid.tileCount()) {
            throw new IllegalArgumentException("River sides must have " + grid.tileCount() + " entries");
        }
        byte[] both = new byte[sides.length];
        if (!(grid instanceof CornerTopology corners)) {
            for (byte mask : sides) {
                if (mask != 0) {
                    throw new IllegalArgumentException("This grid has no tile sides for rivers to run along");
                }
            }
            return new Rivers(grid, both);
        }
        for (int tile = 0; tile < sides.length; tile++) {
            for (int side = 0; side < SIDES; side++) {
                int other = corners.sideNeighbor(tile, side);
                if ((sides[tile] & 1 << side) != 0 && other != GridTopology.NO_TILE) {
                    both[tile] |= (byte) (1 << side);
                    both[other] |= (byte) (1 << (side ^ 2));
                }
            }
        }
        return new Rivers(grid, both);
    }

    /** Реки по списку границ; повторы не мешают. Для тестов и разовой сборки, не для расчётов. */
    public static Rivers of(GridTopology grid, Collection<Edge> edges) {
        byte[] sides = new byte[grid.tileCount()];
        for (Edge edge : edges) {
            int a = grid.indexOf(edge.a());
            int side = sideBetween(grid, a, grid.indexOf(edge.b()));
            if (side < 0) {
                throw new IllegalArgumentException("Tiles do not share a side: " + edge);
            }
            sides[a] |= (byte) (1 << side);
        }
        return ofSides(grid, sides);
    }

    private static int sideBetween(GridTopology grid, int from, int to) {
        if (grid instanceof CornerTopology corners) {
            for (int side = 0; side < SIDES; side++) {
                if (corners.sideNeighbor(from, side) == to) {
                    return side;
                }
            }
        }
        return -1;
    }

    /** Маска сторон клетки, вдоль которых течёт река. */
    public int sides(int tile) {
        return sides[tile];
    }

    /** Есть ли река на границе между двумя клетками. */
    public boolean between(int first, int second) {
        int mask = sides[first];
        if (mask == 0) {
            return false;
        }
        for (int side = 0; side < SIDES; side++) {
            if ((mask & 1 << side) != 0 && corners.sideNeighbor(first, side) == second) {
                return true;
            }
        }
        return false;
    }

    public boolean between(TilePos first, TilePos second) {
        return between(grid.indexOf(first), grid.indexOf(second));
    }

    /** Течёт ли река вдоль хотя бы одной стороны клетки. */
    public boolean borders(int tile) {
        return sides[tile] != 0;
    }

    public boolean borders(TilePos tile) {
        return sides[grid.indexOf(tile)] != 0;
    }

    /** Число границ с рекой. */
    public int edgeCount() {
        return edgeCount;
    }

    /** Все границы с рекой списком, в порядке клеток. Собирается заново при каждом вызове. */
    public List<Edge> edges() {
        List<Edge> result = new ArrayList<>(edgeCount);
        for (int tile = 0; tile < sides.length; tile++) {
            for (int side = 0; side < SIDES; side++) {
                // Каждая граница отмечена дважды; берём её у клетки с меньшим номером.
                if ((sides[tile] & 1 << side) != 0 && corners.sideNeighbor(tile, side) > tile) {
                    result.add(Edge.of(grid.posAt(tile), grid.posAt(corners.sideNeighbor(tile, side))));
                }
            }
        }
        return result;
    }
}
