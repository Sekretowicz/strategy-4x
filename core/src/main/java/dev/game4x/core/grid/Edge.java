package dev.game4x.core.grid;

/**
 * Граница между двумя клетками, имеющими общую сторону. По границам идут реки.
 * Порядок клеток не важен: {@link #of} всегда ставит их одинаково, поэтому границы можно сравнивать.
 */
public record Edge(TilePos a, TilePos b) {

    public static Edge of(TilePos first, TilePos second) {
        boolean ordered = first.y() != second.y() ? first.y() < second.y() : first.x() <= second.x();
        return ordered ? new Edge(first, second) : new Edge(second, first);
    }
}
