package dev.game4x.core.ai;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.world.World;

/**
 * Расстановка жителей города по клеткам за ИИ. Саму расстановку делают правила
 * ({@link CityWorkers#assignWorkers(World, int, int, int, int)}), здесь выбирается, что городу нужнее:
 * пробуем веса по порядку и смотрим, что вышло с едой, — так в расчёт попадает настоящий урожай
 * со всеми прибавками, а не его пересказ. Расставив, ИИ усмиряет город: пока в нём беспорядки,
 * снимает жителя с худшей клетки в развлекатели ({@link CityWorkers#calm}).
 *
 * <p>Город, который строит юнита, забирающего жителей (поселенца), ждёт двух вещей: щитов на юнита и жителей,
 * чтобы его отдать ({@link GrowthPlan#keepSize} плюс цена юнита в жителях). Ему жители встают так, чтобы юнит был
 * готов раньше: из наборов весов берётся тот, при котором позже из двух наступает раньше всего.
 *
 * <p>Наборы весов ставят всех жителей по одному правилу, и на земле, где еда и щиты на разных клетках (луг — еда без
 * щитов, лес — щиты почти без еды), каждый набор крайний: «на еду» — все на лугах и один щит с клетки под городом,
 * остальные — все в лесу и голод. Смесь (половина на лугу, половина в лесу: излишек ноль, щиты есть) не дал бы ни
 * один набор, поэтому к ним добавлена расстановка с нижней границей излишка еды ({@link #assignFed}). Без неё
 * столица seed 1384 {@code tiny} сто ходов давала щит за ход при пяти жителях и строила поселенца по 29 ходов.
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
        CityWorkers.calm(world, city, YieldWeights.food(weights), YieldWeights.shields(weights),
                YieldWeights.commerce(weights));
        return weights;
    }

    private static int place(World world, int city) {
        int unit = world.cities().construction(city) == World.NONE ? world.cities().build(city) : World.NONE;
        if (unit != World.NONE && world.unitTypes().get(unit).populationCost() > 0) {
            int weights = forUnit(world, city, unit);
            if (weights != 0) {
                return weights;
            }
        }
        if (YieldWeights.capped(world, city)) {
            // Расти некуда: щиты и торговля, лишь бы не голодать — и смесью клеток, если все на щитах голодали бы.
            if (fed(world, city, YieldWeights.WORK)) {
                return YieldWeights.WORK;
            }
            assignFed(world, city, YieldWeights.WORK, 0);
            if (CityYield.cityFoodSurplus(world, city) >= 0) {
                return YieldWeights.WORK;
            }
        }
        assign(world, city, YieldWeights.BALANCED);
        int surplus = CityYield.cityFoodSurplus(world, city);
        if (surplus > 0) {
            return YieldWeights.BALANCED;
        }
        // Еды не хватает даже на рост: больше её дают только «голодные» веса; не дали — прежние лучше.
        assign(world, city, YieldWeights.FEED);
        if (CityYield.cityFoodSurplus(world, city) > surplus) {
            return YieldWeights.FEED;
        }
        assign(world, city, YieldWeights.BALANCED);
        return YieldWeights.BALANCED;
    }

    /**
     * Веса, при которых юнит, забирающий жителей, будет готов раньше всего ({@link #turnsToUnit}).
     *
     * @return веса, по которым жители уже стоят, или 0 — ни при каких юнит не выйдет (нет щитов, голод)
     */
    private static int forUnit(World world, int city, int unitType) {
        UnitDef def = world.unitTypes().get(unitType);
        // Больше предела размера город не вырастет: тогда ждёт столько, сколько может вместить.
        int need = Math.min(GrowthPlan.keepSize(world, city, unitType) + def.populationCost(),
                BuildingRules.maxPopulation(world, city));
        int best = 0;
        long bestTurns = Long.MAX_VALUE;
        for (int weights : YieldWeights.FOR_UNIT) {
            // С усмирением: в беспорядках город щитов не даёт, и без развлекателей ни одни веса не годились бы.
            assign(world, city, weights);
            CityWorkers.calm(world, city, YieldWeights.food(weights), YieldWeights.shields(weights),
                    YieldWeights.commerce(weights));
            long turns = turnsToUnit(world, city, def, need);
            if (turns < bestTurns) {
                bestTurns = turns;
                best = weights;
            }
        }
        // Смеси: щиты при каждом излишке еды от нуля до того, что дают жители на еде. Меньший излишок — больше
        // щитов, но дольше расти до нужных жителей; срок до юнита решает, какой лучше.
        assign(world, city, YieldWeights.FEED);
        int most = CityYield.cityFoodSurplus(world, city);
        int bestFloor = -1;
        for (int floor = 0; floor <= most; floor++) {
            assignFed(world, city, YieldWeights.BUILD, floor);
            CityWorkers.calm(world, city, YieldWeights.food(YieldWeights.BUILD), YieldWeights.shields(YieldWeights.BUILD),
                    YieldWeights.commerce(YieldWeights.BUILD));
            long turns = turnsToUnit(world, city, def, need);
            if (turns < bestTurns) {
                bestTurns = turns;
                best = YieldWeights.BUILD;
                bestFloor = floor;
            }
        }
        if (bestFloor >= 0) {
            assignFed(world, city, YieldWeights.BUILD, bestFloor);
        } else if (best != 0) {
            assign(world, city, best);
        }
        return best;
    }

    /**
     * Расстановка с нижней границей излишка еды: сначала жители встают на еду ({@link YieldWeights#FEED}), затем по
     * одному переходят на свободные клетки, лучшие по {@code weights}, пока излишек не ниже {@code floor}; каждый раз
     * — переход с наибольшей прибавкой, при равной — первый по порядку округи. Если и на еде излишек ниже границы,
     * жители остаются на еде.
     */
    static void assignFed(World world, int city, int weights, int floor) {
        assign(world, city, YieldWeights.FEED);
        int surplus = CityYield.cityFoodSurplus(world, city);
        int owner = world.cities().owner(city);
        int center = world.cities().tile(city);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, center, area);
        int[] food = new int[count];
        int[] value = new int[count];
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            food[i] = CityYield.food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0);
            value[i] = YieldWeights.value(weights, food[i],
                    CityYield.shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1),
                    CityYield.commerce(world, tile) + BuildingRules.tileBonus(world, city, tile, 2));
        }
        while (true) {
            int from = -1;
            int to = -1;
            int bestGain = 0;
            for (int a = 0; a < count; a++) {
                if (area[a] == center || world.tileWorker(area[a]) != city) {
                    continue;
                }
                for (int b = 0; b < count; b++) {
                    int tile = area[b];
                    if (tile == center || world.tileWorker(tile) != World.NONE || world.tileOwner(tile) != owner
                            || world.cityAt(tile) != World.NONE) {
                        continue;
                    }
                    int gain = value[b] - value[a];
                    if (gain > bestGain && surplus - food[a] + food[b] >= floor) {
                        bestGain = gain;
                        from = a;
                        to = b;
                    }
                }
            }
            if (from < 0) {
                return;
            }
            world.setTileWorker(area[from], World.NONE);
            world.setTileWorker(area[to], city);
            surplus += food[to] - food[from];
        }
    }

    /**
     * Через сколько ходов юнит будет готов при нынешней расстановке: позже из двух — щиты на него и рост до
     * {@code need} жителей при нынешнем излишке еды. {@link Long#MAX_VALUE} — никогда или город голодает.
     */
    private static long turnsToUnit(World world, int city, UnitDef def, int need) {
        int surplus = CityYield.cityFoodSurplus(world, city);
        int shields = CityProduction.turnsToBuild(def.cost(), world.cities().shieldStock(city), CityYield.cityShields(world, city));
        if (surplus < 0 || shields < 0) {
            return Long.MAX_VALUE;
        }
        int population = world.cities().population(city);
        if (population >= need) {
            return shields;
        }
        if (surplus == 0) {
            return Long.MAX_VALUE;
        }
        GameRules rules = world.rules();
        long food = -world.cities().foodStock(city);
        for (int size = population; size < need; size++) {
            food += size <= rules.townMaxSize() ? rules.growthFoodTown()
                    : size <= rules.cityMaxSize() ? rules.growthFoodCity() : rules.growthFoodMetropolis();
        }
        return Math.max(shields, (food + surplus - 1) / surplus);
    }

    private static boolean fed(World world, int city, int weights) {
        assign(world, city, weights);
        return CityYield.cityFoodSurplus(world, city) >= 0;
    }

    private static void assign(World world, int city, int weights) {
        CityWorkers.assignWorkers(world, city, YieldWeights.food(weights), YieldWeights.shields(weights),
                YieldWeights.commerce(weights));
    }
}
