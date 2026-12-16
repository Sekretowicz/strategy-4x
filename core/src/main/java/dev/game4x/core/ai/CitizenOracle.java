package dev.game4x.core.ai;

import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.world.World;

/**
 * Проверка расстановки жителей ({@link CitizenPlanner}) точным перебором: могли бы те же жители,
 * встав на другие клетки, дать городу не меньше нужной еды и больше всего прочего? «Прочее» — щиты и
 * торговля в весах {@link YieldWeights#BALANCED}. Нужная еда — та, что дала расстановка ИИ; городу,
 * упёршемуся в предел размера, — только прокорм: лишняя еда ему ни к чему. Ещё — мог ли голодающий или
 * стоящий город расти, если поставить жителей ради еды.
 *
 * <p>Перебор — динамика по клеткам: лучшее «прочее» для числа занятых клеток и суммы их еды. Урожай
 * клетки тот же, что у правил (рельеф, ресурс, улучшения, прибавки построек), поэтому расхождение с ИИ
 * означает ошибку выбора, а не арифметики. Настроение и проценты построек к щитам не учитываются.
 * Инструмент замера (плейтест, метрики {@code oracle_*}), сам мир не меняет; рабочая память своя, один на поток.
 */
public final class CitizenOracle {

    /** Нет такой расстановки. */
    private static final int NONE = -1;

    private final int[] area = new int[CityWorkers.MAX_WORK_AREA];
    private final int[] food = new int[CityWorkers.MAX_WORK_AREA];
    private final int[] value = new int[CityWorkers.MAX_WORK_AREA];
    /** Лучшее «прочее» по [занято клеток][сумма еды]; {@link #NONE} — недостижимо. */
    private int[] best = new int[0];

    private int plannedFood;
    private int plannedValue;
    private int bestValue;
    private int maxFood;
    private int neededFood;

    /**
     * Сверяет нынешнюю расстановку города с лучшей. Итог — в {@link #loss()}, {@link #missedGrowth},
     * и остальных полях.
     */
    public void check(World world, int city) {
        int shieldsWeight = YieldWeights.shields(YieldWeights.BALANCED);
        int commerceWeight = YieldWeights.commerce(YieldWeights.BALANCED);
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        int tiles = 0;
        int totalFood = 0;
        plannedFood = 0;
        plannedValue = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (!workable(world, city, tile)) {
                continue;
            }
            int f = CityYield.food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0);
            int v = shieldsWeight * (CityYield.shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1))
                    + commerceWeight * (CityYield.commerce(world, tile) + BuildingRules.tileBonus(world, city, tile, 2));
            if (world.tileWorker(tile) == city) {
                plannedFood += f;
                plannedValue += v;
            }
            food[tiles] = f;
            value[tiles] = v;
            totalFood += f;
            tiles++;
        }
        int workers = CityWorkers.workingCitizens(world, city);
        int width = totalFood + 1;
        int size = (workers + 1) * width;
        if (best.length < size) {
            best = new int[size];
        }
        java.util.Arrays.fill(best, 0, size, NONE);
        best[0] = 0;
        for (int t = 0; t < tiles; t++) {
            // Сверху вниз по числу клеток: каждая клетка берётся не больше раза.
            for (int used = Math.min(workers, t + 1); used >= 1; used--) {
                int from = (used - 1) * width;
                int to = used * width;
                for (int sum = totalFood; sum >= food[t]; sum--) {
                    int previous = best[from + sum - food[t]];
                    if (previous != NONE && previous + value[t] > best[to + sum]) {
                        best[to + sum] = previous + value[t];
                    }
                }
            }
        }
        int surplus = CityYield.cityFoodSurplus(world, city);
        neededFood = YieldWeights.capped(world, city) && surplus > 0 ? plannedFood - surplus : plannedFood;
        bestValue = plannedValue;
        maxFood = plannedFood;
        int row = workers * width;
        for (int sum = 0; sum <= totalFood; sum++) {
            if (best[row + sum] == NONE) {
                continue;
            }
            maxFood = Math.max(maxFood, sum);
            if (sum >= neededFood) {
                bestValue = Math.max(bestValue, best[row + sum]);
            }
        }
    }

    /** Та же проверка, что у правил: клетка в территории владельца, без города, не занята другим городом. */
    private static boolean workable(World world, int city, int tile) {
        return world.tileOwner(tile) == world.cities().owner(city) && world.cityAt(tile) == World.NONE
                && (world.tileWorker(tile) == World.NONE || world.tileWorker(tile) == city);
    }

    /** Еда с клеток, которые обрабатывают жители (без клетки города). */
    public int plannedFood() {
        return plannedFood;
    }

    /** Щиты и торговля с них в весах {@link YieldWeights#BALANCED}. */
    public int plannedValue() {
        return plannedValue;
    }

    /** Сколько еды с клеток лучшая расстановка должна была дать не меньше. */
    public int neededFood() {
        return neededFood;
    }

    /** Лучшие щиты и торговля при этой еде теми же жителями. */
    public int bestValue() {
        return bestValue;
    }

    /** Сколько еды могли бы дать те же жители, встав ради неё. */
    public int maxFood() {
        return maxFood;
    }

    /** Насколько расстановка ИИ хуже лучшей; ноль — лучше нельзя. */
    public int loss() {
        return bestValue - plannedValue;
    }

    /**
     * Город голодает или стоит, хотя мог бы расти: еды ему не хватает, а ради неё жители могли бы
     * дать излишек. Город, упёршийся в предел размера, не в счёт.
     */
    public boolean missedGrowth(World world, int city) {
        int surplus = CityYield.cityFoodSurplus(world, city);
        return surplus <= 0 && !YieldWeights.capped(world, city) && surplus + maxFood - plannedFood > 0;
    }
}
