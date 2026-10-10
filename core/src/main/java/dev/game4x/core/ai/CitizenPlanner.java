package dev.game4x.core.ai;

import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.World;

/**
 * Расстановка жителей города по клеткам за ИИ. Саму расстановку делают правила
 * ({@link CityRules#assignWorkers(World, int, int, int, int)}), здесь выбирается, что городу нужнее:
 * пробуем веса по порядку и смотрим, что вышло с едой, — так в расчёт попадает настоящий урожай
 * со всеми прибавками, а не его пересказ. Расставив, ИИ усмиряет город: пока в нём беспорядки,
 * снимает жителя с худшей клетки в развлекатели ({@link CityRules#calm}).
 */
public final class CitizenPlanner {

    private CitizenPlanner() {
    }

    /**
     * Расставляет жителей города: растущему — еда впереди, упёршемуся в предел размера — щиты и
     * торговля, лишь бы не голодал; голодающему — еда любой ценой.
     *
     * @return веса, на которых остановились, см. {@link YieldWeights}
     */
    public static int assign(World world, int city) {
        int weights = place(world, city);
        CityRules.calm(world, city, YieldWeights.food(weights), YieldWeights.shields(weights),
                YieldWeights.commerce(weights));
        return weights;
    }

    private static int place(World world, int city) {
        if (YieldWeights.capped(world, city) && fed(world, city, YieldWeights.WORK)) {
            return YieldWeights.WORK;
        }
        assign(world, city, YieldWeights.BALANCED);
        int surplus = CityRules.cityFoodSurplus(world, city);
        if (surplus > 0) {
            return YieldWeights.BALANCED;
        }
        // Еды не хватает даже на рост: больше её дают только «голодные» веса; не дали — прежние лучше.
        assign(world, city, YieldWeights.FEED);
        if (CityRules.cityFoodSurplus(world, city) > surplus) {
            return YieldWeights.FEED;
        }
        assign(world, city, YieldWeights.BALANCED);
        return YieldWeights.BALANCED;
    }

    private static boolean fed(World world, int city, int weights) {
        assign(world, city, weights);
        return CityRules.cityFoodSurplus(world, city) >= 0;
    }

    private static void assign(World world, int city, int weights) {
        CityRules.assignWorkers(world, city, YieldWeights.food(weights), YieldWeights.shields(weights),
                YieldWeights.commerce(weights));
    }
}
