package dev.game4x.core.data;

import java.util.Map;

/**
 * Числа обзора — туман войны. Что из них следует, решает {@code core.world.World} (кто что видит) и
 * {@code core.mechanics.VisionRules}. Пока приходят из импорта Civ3 (в файле их нет — числа импортёра), позже — из
 * data/rules/*.json.
 *
 * <p>Обзор есть у юнита, города и каждой клетки территории игрока: «смотрящий» видит клетки в {@code radius}
 * шагов от себя. Смотрящий на возвышенности (высота клетки больше нуля) видит ещё одно кольцо — клетку этого
 * кольца, если между ними (среди её соседей на шаг ближе к смотрящему) есть клетка ниже его собственной. Так с
 * гор видно через холмы, а через горы не видно никому. Юнит с меткой {@link UnitDef#TAG_RADAR} видит на
 * {@code radarRadius} шагов, и рельеф ему не мешает.
 *
 * @param radius      обзор юнита и клетки территории; в Civ3 — 1. Отрицательный — тумана в игре нет: все
 *                    видят всё ({@link #NONE})
 * @param cityRadius  обзор самого города (поверх обзора его клетки как территории)
 * @param radarRadius обзор юнита с радаром; не больше {@code radius} — радар ничего не прибавляет
 * @param heights     высота рельефа по id типа (грунта, высоты или покрова); у клетки — наибольшая из трёх
 *                    осей; нет в списке — ноль
 */
public record VisionParams(int radius, int cityRadius, int radarRadius, Map<String, Integer> heights) {

    /** Тумана нет: каждый игрок видит всю карту. */
    public static final VisionParams NONE = new VisionParams(-1, -1, -1, Map.of());

    public VisionParams {
        heights = heights == null ? Map.of() : Map.copyOf(heights);
        if (radius >= 0 && (cityRadius < 0 || radarRadius < 0)) {
            throw new IllegalArgumentException("VisionParams: city and radar radii must not be negative");
        }
        if (Math.max(radius, Math.max(cityRadius, radarRadius)) > 8) {
            throw new IllegalArgumentException("VisionParams: radius over 8 is not supported");
        }
        for (Map.Entry<String, Integer> height : heights.entrySet()) {
            if (height.getValue() < 0 || height.getValue() > Byte.MAX_VALUE) {
                throw new IllegalArgumentException("VisionParams: height of " + height.getKey() + " out of range");
            }
        }
    }

    /** Есть ли в игре туман войны. */
    public boolean fog() {
        return radius >= 0;
    }

    /** Дальше стольких шагов от себя не видит никто. */
    public int maxReach() {
        return Math.max(Math.max(radius, cityRadius) + 1, radarRadius);
    }
}
