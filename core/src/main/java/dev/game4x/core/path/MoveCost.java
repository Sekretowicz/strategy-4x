package dev.game4x.core.path;

/**
 * Стоимость входа в клетку {@code to} из клетки {@code from}; клетки — номерами
 * ({@code GridTopology.indexOf}). Зависит от юнита, рельефа, дорог и т.д.
 */
@FunctionalInterface
public interface MoveCost {

    int IMPASSABLE = Integer.MAX_VALUE;

    int cost(int from, int to);
}
