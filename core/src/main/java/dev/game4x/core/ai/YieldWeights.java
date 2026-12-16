package dev.game4x.core.ai;

import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.world.World;

/**
 * Сколько для города стоит единица еды, щитов и торговли. Одна мера на всех, кто за город решает:
 * по ней жители встают на клетки ({@link CitizenPlanner}) и рабочие выбирают, что улучшать
 * ({@link WorkerPlanner}), — иначе рабочие строили бы одно, а жители обрабатывали другое.
 *
 * <p>Веса упакованы в одно число: еда в младшем байте, щиты во втором, торговля в третьем.
 */
public final class YieldWeights {

    /** Город голодает или не растёт: еда важнее всего. */
    public static final int FEED = pack(8, 2, 1);
    /** Город растёт: еда впереди, но не любой ценой. */
    public static final int BALANCED = pack(4, 3, 2);
    /** Еды хватает или расти некуда: городу нужны щиты и торговля. */
    public static final int WORK = pack(2, 3, 2);
    /** Щиты впереди всего: город копит на юнита, а жителей на него ему уже хватает. */
    public static final int BUILD = pack(1, 4, 1);
    /**
     * Из чего выбирает город, который растит жителей и копит щиты на юнита с жителями ({@link CitizenPlanner});
     * при равенстве — первый.
     */
    static final int[] FOR_UNIT = {BALANCED, FEED, WORK, BUILD};

    /** При таком излишке еды на ход город растёт достаточно быстро, чтобы заняться щитами. */
    private static final int AMPLE_SURPLUS = 4;

    private YieldWeights() {
    }

    public static int pack(int food, int shields, int commerce) {
        return food | shields << 8 | commerce << 16;
    }

    public static int food(int weights) {
        return weights & 0xFF;
    }

    public static int shields(int weights) {
        return weights >>> 8 & 0xFF;
    }

    public static int commerce(int weights) {
        return weights >>> 16 & 0xFF;
    }

    /** Цена урожая в этих весах. */
    public static int value(int weights, int food, int shields, int commerce) {
        return food(weights) * food + shields(weights) * shields + commerce(weights) * commerce;
    }

    /** Упёрся ли город в предел размера: без акведука или больницы еда сверх прокорма ему ни к чему. */
    public static boolean capped(World world, int city) {
        return world.cities().population(city) >= BuildingRules.maxPopulation(world, city);
    }

    /** Что городу нужнее сейчас, при нынешней расстановке жителей. */
    public static int of(World world, int city) {
        int surplus = CityYield.cityFoodSurplus(world, city);
        if (surplus <= 0) {
            return FEED;
        }
        return capped(world, city) || surplus >= AMPLE_SURPLUS ? WORK : BALANCED;
    }
}
