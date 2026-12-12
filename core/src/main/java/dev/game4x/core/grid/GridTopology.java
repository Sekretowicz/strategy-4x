package dev.game4x.core.grid;

import java.util.List;

/**
 * Геометрия карты. Весь остальной код (правила, поиск пути, радиусы городов)
 * должен работать только через этот интерфейс, чтобы позже можно было добавить гексы.
 */
public interface GridTopology {

    int width();

    int height();

    /** Заворачивается ли карта по X: правый край соседствует с левым. */
    boolean wrapsX();

    /** Заворачивается ли карта по Y: нижний край соседствует с верхним. */
    boolean wrapsY();

    boolean contains(TilePos pos);

    /** Соседи в порядке, стабильном между запусками (важно для детерминизма). */
    List<TilePos> neighbors(TilePos pos);

    /** Расстояние в «шагах» сетки без учёта стоимости рельефа. */
    int distance(TilePos a, TilePos b);

    /** Все клетки на расстоянии не больше radius (включая центр). */
    List<TilePos> area(TilePos center, int radius);

    /** Приводит координаты к канонической форме (например, при заворачивании карты по X). */
    TilePos normalize(TilePos pos);

    /** Число клеток карты. Данные по клеткам хранятся в массивах этой длины. */
    int tileCount();

    /** Номер клетки в диапазоне {@code [0, tileCount)}; позиция должна принадлежать карте. */
    default int indexOf(TilePos pos) {
        if (!contains(pos)) {
            throw new IllegalArgumentException("Position is outside the map: " + pos);
        }
        TilePos canonical = normalize(pos);
        return indexOf(canonical.x(), canonical.y());
    }

    /** Обратное к {@link #indexOf}: каноническая позиция клетки с данным номером. */
    default TilePos posAt(int index) {
        return new TilePos(x(index), y(index));
    }

    // ---- То же самое на номерах клеток: без объектов, для расчётов по всей карте.

    /** Отсутствующий сосед или клетка вне карты. */
    int NO_TILE = -1;

    /** Координата X клетки с данным номером. */
    int x(int tile);

    /** Координата Y клетки с данным номером. */
    int y(int tile);

    /** Номер клетки с такими координатами (с учётом заворота) или {@link #NO_TILE}. */
    int indexOf(int x, int y);

    /** Сколько направлений у клетки: длина записи одной клетки в {@link #neighborTable()}. */
    int directions();

    /**
     * Соседи всех клеток одним массивом: сосед клетки {@code tile} в направлении {@code d} лежит
     * в {@code [tile * directions() + d]}; {@link #NO_TILE}, если в ту сторону карты нет.
     * Порядок направлений тот же, что у {@link #neighbors}. Массив общий — не изменять.
     */
    int[] neighborTable();

    /**
     * Касается ли клетка соседа в этом направлении только углом, а не стороной. У квадратной сетки
     * это диагонали; у гексов таких соседей нет.
     */
    boolean touchesAtCorner(int direction);

    /** {@link #distance(TilePos, TilePos)} по номерам клеток. */
    int distance(int a, int b);

    /**
     * {@link #area(TilePos, int)} по номерам клеток: записывает клетки в {@code out} и возвращает
     * их число. В {@code out} должно быть место под {@code (2 * radius + 1)²} номеров.
     */
    int area(int center, int radius, int[] out);
}
