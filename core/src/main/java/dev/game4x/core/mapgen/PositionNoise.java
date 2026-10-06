package dev.game4x.core.mapgen;

import dev.game4x.core.grid.GridTopology;

/**
 * Шум, зависящий только от seed, номера слоя и координат клетки или угла. Состояния нет, порядок вычисления
 * не важен: любую клетку можно посчитать отдельно и в любом потоке, результат тот же.
 * На карте с заворотом шум на шве непрерывен.
 *
 * <p>Координаты клетки используются как точка на плоскости. Для квадратных сеток это честно;
 * гексам понадобится своё вложение в плоскость.
 */
final class PositionNoise {

    private final long seed;
    private final int width;
    private final int height;
    private final boolean wrapX;
    private final boolean wrapY;

    PositionNoise(long seed, GridTopology grid) {
        this.seed = seed;
        this.width = grid.width();
        this.height = grid.height();
        this.wrapX = grid.wrapsX();
        this.wrapY = grid.wrapsY();
    }

    /** Несглаженное значение 0..1 для клетки: «бросок кубика», привязанный к позиции. */
    double value(int layer, int x, int y) {
        return lattice(layer, x, y);
    }

    /** Плавный шум 0..1 с пятнами размером около {@code cell} единиц координат. */
    double smooth(int layer, int x, int y, int cell) {
        // При завороте подгоняем шаг решётки так, чтобы в размер карты уложилось целое число ячеек.
        int cellsX = wrapX ? Math.max(1, Math.round((float) width / cell)) : 0;
        int cellsY = wrapY ? Math.max(1, Math.round((float) height / cell)) : 0;
        double fx = wrapX ? (double) x * cellsX / width : (double) x / cell;
        double fy = wrapY ? (double) y * cellsY / height : (double) y / cell;
        int x0 = (int) Math.floor(fx);
        int y0 = (int) Math.floor(fy);
        double tx = fade(fx - x0);
        double ty = fade(fy - y0);
        int x1 = x0 + 1;
        int y1 = y0 + 1;
        if (wrapX) {
            x0 = Math.floorMod(x0, cellsX);
            x1 = Math.floorMod(x1, cellsX);
        }
        if (wrapY) {
            y0 = Math.floorMod(y0, cellsY);
            y1 = Math.floorMod(y1, cellsY);
        }
        double top = lerp(lattice(layer, x0, y0), lattice(layer, x1, y0), tx);
        double bottom = lerp(lattice(layer, x0, y1), lattice(layer, x1, y1), tx);
        return lerp(top, bottom, ty);
    }

    /** Три октавы плавного шума: крупные формы плюс мелкая рябь. Значения 0..1. */
    double fractal(int layer, int x, int y, int cell) {
        double sum = smooth(layer, x, y, cell)
                + 0.5 * smooth(layer + 1, x, y, Math.max(2, cell / 2))
                + 0.25 * smooth(layer + 2, x, y, Math.max(2, cell / 4));
        return sum / 1.75;
    }

    private double lattice(int layer, int x, int y) {
        long h = seed + layer * 0x9E3779B97F4A7C15L;
        h = mix(h ^ x * 0xBF58476D1CE4E5B9L);
        h = mix(h ^ y * 0x94D049BB133111EBL);
        return (h >>> 11) * 0x1.0p-53;
    }

    private static long mix(long h) {
        h ^= h >>> 30;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 27;
        h *= 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    private static double fade(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
