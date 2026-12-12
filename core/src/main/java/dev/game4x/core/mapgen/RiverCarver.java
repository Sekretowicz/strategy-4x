package dev.game4x.core.mapgen;

import dev.game4x.core.grid.Regions;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.util.DoubleKeyHeap;
import dev.game4x.core.util.IndexSort;

import java.util.Arrays;

/**
 * Прокладывает реки по границам клеток. Река начинается в горах (реже — на холмах) или вытекает
 * из озера и течёт вниз до океана, внутреннего моря или другого озера.
 *
 * <p>Сначала для каждого угла клетки на суше находится самый «лёгкий» путь к морю (дешевле идти
 * низинами), затем из выбранных истоков реки просто идут по этим путям. Поэтому вода всегда
 * куда-то дотекает, а пути из соседних истоков сливаются — получаются притоки.
 *
 * <p>Всё на номерах углов и клеток: данные углов — в массивах длиной
 * {@link CornerTopology#cornerCount()}, результат — маска сторон с рекой у каждой клетки.
 */
final class RiverCarver {

    /** Истоки не ближе друг к другу, иначе реки шли бы пучком; на «мокрой» карте — теснее. */
    private static final int SOURCE_SPACING = 5;
    private static final int MIN_SOURCE_SPACING = 2;
    /** Горная река короче этого числа границ не появляется вовсе. */
    private static final int MIN_LENGTH = 4;
    /** Насколько исток привлекательнее за каждую границу пути до моря. */
    private static final double LENGTH_APPEAL = 0.04;
    /** Длиннее этого река «достаточно длинная»: дальше длина исток не украшает. */
    private static final int LONG_RIVER = 14;
    /** Прибавка привлекательности истоку у горы и у холма: в горах реки начинаются чаще всего. */
    private static final double MOUNTAIN_APPEAL = 0.7;
    private static final double HILL_APPEAL = 0.25;
    /** Из такой доли озёр вытекает река. */
    private static final double LAKES_WITH_OUTFLOW = 0.7;

    private static final int NOT_A_LAKE = -1;
    private static final int SIDES = CornerTopology.SIDES;

    private final GridTopology grid;
    private final CornerTopology corners;
    private final long[] land;
    private final long[] sink;
    private final double[] elevation;
    private final long[] mountain;
    private final long[] hill;
    private final PositionNoise noise;
    /** Номер озера для клеток воды, не входящей в {@code sink}; для остальных — {@link #NOT_A_LAKE}. */
    private final int[] lakeOf;
    private final int lakeCount;

    /** Углы суши в порядке обхода клеток — он же стабильный порядок для всего остального. */
    private final int[] landCorners;
    private final int landCornerCount;
    private final long[] isLandCorner;
    /** Углы, которых касается вода из {@code sink}: здесь реки заканчиваются. */
    private final long[] atSink;

    /** Цена пути от угла до моря; {@link Double#MAX_VALUE}, пока путь не найден. */
    private final double[] cost;
    /** Следующий угол вниз по течению или {@link CornerTopology#NO_CORNER}. */
    private final int[] downstream;
    /** В какую сторону от угла лежит {@code downstream}: номер соседа угла. */
    private final byte[] downstreamDirection;
    /** Число границ от угла до моря. */
    private final int[] length;
    /** Результат: у каждой клетки биты сторон, вдоль которых течёт река. */
    private final byte[] riverSides;
    /** Рабочий массив под одно русло: стороны числами {@code клетка * SIDES + сторона}. */
    private int[] course = new int[64];

    private RiverCarver(GridTopology grid, CornerTopology corners, long[] land, long[] sink,
                        double[] elevation, long[] mountain, long[] hill, PositionNoise noise) {
        this.grid = grid;
        this.corners = corners;
        this.land = land;
        this.sink = sink;
        this.elevation = elevation;
        this.mountain = mountain;
        this.hill = hill;
        this.noise = noise;
        int tileCount = grid.tileCount();
        Regions lakes = Regions.label(grid, tile -> !Bits.get(land, tile) && !Bits.get(sink, tile));
        this.lakeCount = lakes.count();
        this.lakeOf = new int[tileCount];
        for (int tile = 0; tile < tileCount; tile++) {
            lakeOf[tile] = lakes.regionOf(tile) == Regions.NONE ? NOT_A_LAKE : lakes.regionOf(tile);
        }

        int cornerCount = corners.cornerCount();
        this.isLandCorner = Bits.create(cornerCount);
        this.atSink = Bits.create(cornerCount);
        int[] found = new int[cornerCount];
        int count = 0;
        for (int tile = 0; tile < tileCount; tile++) {
            if (!Bits.get(land, tile)) {
                continue;
            }
            for (int k = 0; k < SIDES; k++) {
                int corner = corners.tileCorner(tile, k);
                if (!Bits.get(isLandCorner, corner)) {
                    Bits.set(isLandCorner, corner);
                    found[count++] = corner;
                    if (touchesSink(corner)) {
                        Bits.set(atSink, corner);
                    }
                }
            }
        }
        this.landCorners = found;
        this.landCornerCount = count;
        this.cost = new double[cornerCount];
        this.downstream = new int[cornerCount];
        this.downstreamDirection = new byte[cornerCount];
        this.length = new int[cornerCount];
        this.riverSides = new byte[tileCount];
        Arrays.fill(cost, Double.MAX_VALUE);
        Arrays.fill(downstream, CornerTopology.NO_CORNER);
    }

    /**
     * @param land      суша, набор битов по номеру клетки
     * @param sink      вода, к которой стекает всё: океан и внутренние моря. Озёра сюда не входят:
     *                  река может впасть в озеро, но из озера вода течёт дальше
     * @param elevation высота клеток суши
     * @param sources   сколько горных истоков поставить; к ним добавятся реки, вытекающие из озёр
     * @param density   во сколько раз рек больше обычного: чем больше, тем ближе друг к другу истоки
     * @return у каждой клетки маска сторон с рекой; граница отмечена у обеих клеток, которые делит
     */
    static byte[] carve(GridTopology grid, long[] land, long[] sink, double[] elevation,
                        long[] mountain, long[] hill, PositionNoise noise, int sources, double density) {
        if (!(grid instanceof CornerTopology corners) || sources <= 0) {
            return new byte[grid.tileCount()];
        }
        RiverCarver carver = new RiverCarver(grid, corners, land, sink, elevation, mountain, hill, noise);
        carver.findWaysToSea();
        int spacing = density <= 1 ? SOURCE_SPACING
                : Math.max(MIN_SOURCE_SPACING, (int) Math.round(SOURCE_SPACING / Math.sqrt(density)));
        carver.flowFromMountains(sources, spacing);
        carver.flowFromLakes();
        return carver.riverSides;
    }

    /** Поиск от всех углов, касающихся моря, вглубь суши: каждому углу — куда течь дальше. */
    private void findWaysToSea() {
        DoubleKeyHeap queue = new DoubleKeyHeap(1024);
        for (int i = 0; i < landCornerCount; i++) {
            int corner = landCorners[i];
            if (Bits.get(atSink, corner)) {
                cost[corner] = 0;
                queue.add(0, corner);
            }
        }
        while (!queue.isEmpty()) {
            double stepCost = queue.minKey();
            int corner = queue.poll();
            if (stepCost > cost[corner]) {
                continue;
            }
            for (int k = 0; k < SIDES; k++) {
                int next = corners.cornerNeighbor(corner, k);
                if (next == CornerTopology.NO_CORNER || !Bits.get(isLandCorner, next) || Bits.get(atSink, next)
                        || !isLandEdge(corners.cornerSide(corner, k))) {
                    continue;
                }
                int x = corners.cornerX(next);
                int y = corners.cornerY(next);
                // Подъём дорог. Плавный шум раскладывает по суше «неудобные» пятна, которые русло
                // огибает, — без него река шла бы прямой линией по диагонали сетки.
                double bend = noise.smooth(Layer.RIVER, x, y, 4);
                double nextCost = stepCost + 0.1 + 1.5 * height(next) + 2.5 * bend * bend
                        + 0.4 * noise.value(Layer.RIVER + 5, x, y);
                if (nextCost < cost[next]) {
                    cost[next] = nextCost;
                    downstream[next] = corner;
                    // Соседи угла идут по кругу: обратное направление — через один.
                    downstreamDirection[next] = (byte) (k ^ 2);
                    length[next] = length[corner] + 1;
                    queue.add(nextCost, next);
                }
            }
        }
    }

    /** Истоки — у гор и холмов, там, откуда до моря достаточно далеко. */
    private void flowFromMountains(int sources, int spacing) {
        int[] candidates = new int[landCornerCount];
        int candidateCount = 0;
        double[] appeal = new double[cost.length];
        for (int i = 0; i < landCornerCount; i++) {
            int corner = landCorners[i];
            if (downstream[corner] == CornerTopology.NO_CORNER || length[corner] < MIN_LENGTH
                    || lakeAt(corner) != NOT_A_LAKE) {
                continue;
            }
            double relief = 0;
            for (int k = 0; k < SIDES; k++) {
                int tile = corners.cornerTile(corner, k);
                if (tile != GridTopology.NO_TILE) {
                    relief = Math.max(relief,
                            Bits.get(mountain, tile) ? MOUNTAIN_APPEAL : Bits.get(hill, tile) ? HILL_APPEAL : 0);
                }
            }
            candidates[candidateCount++] = corner;
            appeal[corner] = relief + height(corner) + LENGTH_APPEAL * Math.min(length[corner], LONG_RIVER)
                    + 0.3 * noise.value(Layer.RIVER + 6, corners.cornerX(corner), corners.cornerY(corner));
        }
        // По убыванию привлекательности, при равной — по номеру угла (то есть по строкам сверху вниз).
        candidates = Arrays.copyOf(candidates, candidateCount);
        Arrays.sort(candidates);
        IndexSort.byScoreDescending(candidates, appeal);

        int[] chosen = new int[sources];
        int chosenCount = 0;
        for (int source : candidates) {
            if (chosenCount >= sources) {
                break;
            }
            boolean crowded = false;
            for (int i = 0; i < chosenCount && !crowded; i++) {
                crowded = corners.cornerDistance(source, chosen[i]) < spacing;
            }
            if (crowded) {
                continue;
            }
            int courseLength = course(source, NOT_A_LAKE);
            boolean joinsRiver = courseLength > 0 && hasRiver(course[courseLength - 1]);
            if (courseLength >= MIN_LENGTH || joinsRiver && courseLength > 1) {
                chosen[chosenCount++] = source;
                addRiver(courseLength);
            }
        }
    }

    /** Из большинства озёр вытекает река — с того берега, откуда ближе всего до моря. */
    private void flowFromLakes() {
        int[] outlet = new int[lakeCount];
        Arrays.fill(outlet, CornerTopology.NO_CORNER);
        for (int i = 0; i < landCornerCount; i++) {
            int corner = landCorners[i];
            int lake = lakeAt(corner);
            if (lake != NOT_A_LAKE && downstream[corner] != CornerTopology.NO_CORNER
                    && (outlet[lake] == CornerTopology.NO_CORNER || cost[corner] < cost[outlet[lake]])) {
                outlet[lake] = corner;
            }
        }
        for (int lake = 0; lake < lakeCount; lake++) {
            int corner = outlet[lake];
            if (corner != CornerTopology.NO_CORNER && noise.value(Layer.RIVER + 7,
                    corners.cornerX(corner), corners.cornerY(corner)) < LAKES_WITH_OUTFLOW) {
                addRiver(course(corner, lake));
            }
        }
    }

    /**
     * Русло от истока вниз по течению: до моря, до озера или до уже проложенной реки
     * (последняя граница тогда — общая с ней). Стороны складываются в {@link #course}.
     *
     * @param sourceLake озеро, из которого река вытекает: его берег устьем не считается
     * @return число границ в русле
     */
    private int course(int source, int sourceLake) {
        int count = 0;
        for (int corner = source; downstream[corner] != CornerTopology.NO_CORNER; corner = downstream[corner]) {
            int lake = lakeAt(corner);
            if (lake != NOT_A_LAKE && lake != sourceLake) {
                break;
            }
            int side = corners.cornerSide(corner, downstreamDirection[corner]);
            if (count == course.length) {
                course = Arrays.copyOf(course, count * 2);
            }
            course[count++] = side;
            if (hasRiver(side)) {
                break;
            }
        }
        return count;
    }

    private boolean hasRiver(int side) {
        return (riverSides[side / SIDES] & 1 << side % SIDES) != 0;
    }

    /** Отмечает первые {@code count} сторон из {@link #course} у обеих клеток каждой границы. */
    private void addRiver(int count) {
        for (int i = 0; i < count; i++) {
            int tile = course[i] / SIDES;
            int side = course[i] % SIDES;
            riverSides[tile] |= (byte) (1 << side);
            riverSides[corners.sideNeighbor(tile, side)] |= (byte) (1 << (side ^ 2));
        }
    }

    private boolean touchesSink(int corner) {
        for (int k = 0; k < SIDES; k++) {
            int tile = corners.cornerTile(corner, k);
            if (tile != GridTopology.NO_TILE && Bits.get(sink, tile)) {
                return true;
            }
        }
        return false;
    }

    /** Озеро, которого касается угол, или {@link #NOT_A_LAKE}. */
    private int lakeAt(int corner) {
        for (int k = 0; k < SIDES; k++) {
            int tile = corners.cornerTile(corner, k);
            if (tile != GridTopology.NO_TILE && lakeOf[tile] != NOT_A_LAKE) {
                return lakeOf[tile];
            }
        }
        return NOT_A_LAKE;
    }

    /** Река течёт только между двумя клетками суши. */
    private boolean isLandEdge(int side) {
        if (side == CornerTopology.NO_SIDE) {
            return false;
        }
        int tile = side / SIDES;
        return Bits.get(land, tile) && Bits.get(land, corners.sideNeighbor(tile, side % SIDES));
    }

    /** Высота угла — средняя по клеткам суши вокруг него. */
    private double height(int corner) {
        double sum = 0;
        int count = 0;
        for (int k = 0; k < SIDES; k++) {
            int tile = corners.cornerTile(corner, k);
            if (tile != GridTopology.NO_TILE && Bits.get(land, tile)) {
                sum += elevation[tile];
                count++;
            }
        }
        return count == 0 ? 0 : sum / count;
    }
}
