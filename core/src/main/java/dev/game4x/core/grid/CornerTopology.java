package dev.game4x.core.grid;

import java.util.List;
import java.util.Optional;

/**
 * Углы клеток и стороны между ними — то, по чему текут реки. Дополняет {@link GridTopology}:
 * та знает только о клетках, а реке нужно знать, как стороны клеток соединяются в линию.
 *
 * <p>Угол задаётся позицией в тех же координатах, что и клетки, но клеткой не является.
 */
public interface CornerTopology {

    /** Углы клетки по часовой стрелке. */
    List<TilePos> corners(TilePos tile);

    /** Клетки карты, сходящиеся в углу. У края карты их меньше, чем обычно. */
    List<TilePos> tilesAround(TilePos corner);

    /** Углы, соединённые с данным стороной клетки. */
    List<TilePos> cornerNeighbors(TilePos corner);

    /**
     * Сторона, соединяющая два соседних угла, как граница между двумя клетками.
     * Пусто, если углы не соседние или по одну из сторон границы карты нет клетки.
     */
    Optional<Edge> edgeBetween(TilePos corner, TilePos neighborCorner);

    // ---- То же самое на номерах: без объектов, для расчётов по всей карте.

    int NO_CORNER = -1;
    int NO_SIDE = -1;
    /** Сторон у клетки и углов у клетки; столько же сторон и клеток сходится в углу. */
    int SIDES = 4;

    /** Размер массива, в который помещаются данные по всем углам. Часть номеров может не использоваться. */
    int cornerCount();

    /** Номер угла с такими координатами (с учётом заворота) или {@link #NO_CORNER}. */
    int cornerIndex(int x, int y);

    int cornerX(int corner);

    int cornerY(int corner);

    /** Угол клетки номер {@code k} по часовой стрелке, в порядке {@link #corners}. */
    int tileCorner(int tile, int k);

    /** Клетка у угла в порядке {@link #tilesAround} или {@link GridTopology#NO_TILE}, если её нет. */
    int cornerTile(int corner, int k);

    /** Соседний угол в порядке {@link #cornerNeighbors} или {@link #NO_CORNER} за пределами карты. */
    int cornerNeighbor(int corner, int k);

    /**
     * Сторона клетки, ведущая из угла к его соседу номер {@code k}, числом
     * {@code клетка * SIDES + сторона}; {@link #NO_SIDE}, если по одну из сторон границы нет клетки.
     */
    int cornerSide(int corner, int k);

    /**
     * Клетка по другую сторону стороны {@code side} или {@link GridTopology#NO_TILE}. Для неё
     * это сторона с номером {@code side ^ 2}: стороны идут по кругу, противоположные — через одну.
     */
    int sideNeighbor(int tile, int side);

    /** Расстояние между углами в шагах сетки. */
    int cornerDistance(int a, int b);
}
