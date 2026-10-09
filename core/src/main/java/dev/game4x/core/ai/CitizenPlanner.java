package dev.game4x.core.ai;

import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.MoodRules;
import dev.game4x.core.world.World;

/**
 * Расстановка жителей города по клеткам за ИИ. Саму расстановку делают правила
 * ({@link CityRules#assignWorkers(World, int, int, int, int)}), здесь выбирается, что городу нужнее:
 * пробуем веса по порядку и смотрим, что вышло с едой, — так в расчёт попадает настоящий урожай
 * со всеми прибавками, а не его пересказ. Расставив, ИИ усмиряет город: пока в нём беспорядки,
 * снимает жителя с худшей клетки в развлекатели ({@link #calm}).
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
        calm(world, city, weights);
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

    /**
     * Усмиряет город: пока недовольных больше, чем счастливых, снимает жителя с клетки, которая по
     * этим весам даёт меньше всех. Снятый становится развлекателем — недовольным меньше, счастливым
     * лицом больше; город без жителей на клетках спокоен, так что цикл конечен.
     *
     * @return сколько жителей снято
     */
    static int calm(World world, int city, int weights) {
        int[] area = new int[CityRules.MAX_WORK_AREA];
        int count = CityRules.workArea(world, world.cityTile(city), area);
        int removed = 0;
        while (MoodRules.disorder(world, city)) {
            int worst = World.NONE;
            int worstValue = Integer.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                if (world.tileWorker(tile) != city) {
                    continue;
                }
                int value = YieldWeights.value(weights,
                        CityRules.food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0),
                        CityRules.shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1),
                        CityRules.commerce(world, tile) + BuildingRules.tileBonus(world, city, tile, 2));
                if (value < worstValue) {
                    worstValue = value;
                    worst = tile;
                }
            }
            if (worst == World.NONE) {
                break;
            }
            CityRules.toggleWorker(world, city, worst);
            removed++;
        }
        return removed;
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
