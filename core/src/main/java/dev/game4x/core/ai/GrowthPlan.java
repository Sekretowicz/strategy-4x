package dev.game4x.core.ai;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.world.World;

/**
 * Когда городу строить юнита, который забирает жителей (поселенца, рабочего), чтобы не «высушить»
 * себя. Город ходит по кругу: вырос — отдал жителей — растёт снова. Круг длится столько, сколько
 * дольше: вырастить отданных жителей или накопить щиты на юнита. Чем больше жителей город
 * оставляет себе, тем больше у него щитов, но и расти ему обычно дольше, а до первого юнита — дорасти
 * от нынешнего размера до остатка плюс цена. Лучший остаток ({@link #keepSize}) — тот, при котором
 * юниты, первый и все за ним, в сумме выходят раньше всего; ранний юнит ценнее, потому что новый город
 * сам начинает строить. Строить юнита пора, когда к его готовности город дорастёт до остатка плюс цена
 * юнита в жителях ({@link #ready}).
 *
 * <p>Все числа берутся из мира: урожай клеток округи города по правилам, цена юнита в щитах и
 * жителях, ёмкость запаса еды и предел размера города.
 */
public final class GrowthPlan {

    private GrowthPlan() {
    }

    /**
     * Сколько жителей городу оставлять себе, отдавая юнита такого типа. Каждому остатку — ход первого
     * юнита (дорасти от нынешнего размера до остатка плюс цена и накопить щиты, {@link #first}) и длина
     * круга за ним ({@link #cycle}); юниты складываются со скидкой {@code e^(-ход / τ)}. {@code τ} — за
     * сколько первого такого юнита дал бы новый город в один житель на этой же земле: столько новый город
     * не окупается, и юнит, вышедший на {@code τ} ходов позже, стоит в {@code e} раз меньше. Выбирается
     * остаток с наибольшей суммой {@code e^(-первый / τ) / (1 - e^(-круг / τ))}; при равных — меньший.
     *
     * @return остаток, не меньше одного
     */
    public static int keepSize(World world, int city, int unitType) {
        UnitDef def = world.unitTypes().get(unitType);
        int taken = def.populationCost();
        int limit = Math.min(BuildingRules.maxPopulation(world, city), CityWorkers.MAX_WORK_AREA) - taken;
        int sets = YieldWeights.FOR_UNIT.length;
        int[][] food = new int[sets][CityWorkers.MAX_WORK_AREA + 1];
        int[][] shields = new int[sets][CityWorkers.MAX_WORK_AREA + 1];
        int[] known = new int[sets];
        for (int w = 0; w < sets; w++) {
            known[w] = yields(world, city, YieldWeights.FOR_UNIT[w], food[w], shields[w]);
        }
        int sizes = Math.max(1, limit);
        long fresh = Long.MAX_VALUE;
        for (int w = 0; w < sets; w++) {
            for (int keep = 1; keep <= sizes; keep++) {
                fresh = Math.min(fresh, first(world, city, keep, taken, def.cost(), food[w], shields[w], known[w],
                        1, 0, 0));
            }
        }
        if (fresh == Long.MAX_VALUE) {
            return 1;
        }
        double payback = Math.max(1, fresh);
        int population = world.cities().population(city);
        int foodStock = world.cities().foodStock(city);
        int shieldStock = world.cities().shieldStock(city);
        int best = 1;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (int keep = 1; keep <= sizes; keep++) {
            for (int w = 0; w < sets; w++) {
                long start = first(world, city, keep, taken, def.cost(), food[w], shields[w], known[w], population,
                        foodStock, shieldStock);
                if (start == Long.MAX_VALUE) {
                    continue;
                }
                long round = cycle(world, city, keep, taken, def.cost(), food[w], shields[w], known[w]);
                // Логарифм суммы: первый юнит и ряд следующих через круг (круг не замыкается — юнит один).
                double value = -start / payback
                        - (round == Long.MAX_VALUE ? 0 : StrictMath.log(-StrictMath.expm1(-round / payback)));
                if (value > bestValue) {
                    bestValue = value;
                    best = keep;
                }
            }
        }
        return best;
    }

    /**
     * Пора ли городу строить юнита, забирающего жителей: к тому ходу, когда накопятся щиты, в городе
     * будет не меньше {@link #keepSize} плюс цена юнита в жителях.
     */
    public static boolean ready(World world, int city, int unitType) {
        UnitDef def = world.unitTypes().get(unitType);
        int turns = CityProduction.turnsToBuild(def.cost(), world.cities().shieldStock(city), CityYield.cityShields(world, city));
        if (turns < 0) {
            return false;
        }
        int population = world.cities().population(city);
        int surplus = CityYield.cityFoodSurplus(world, city);
        int box = CityWorkers.growthFood(world, city);
        // Рост за время постройки — по нынешнему излишку: грубо, но в ту сторону, что город не пересохнет.
        long grown = surplus <= 0 || box <= 0 ? 0 : (world.cities().foodStock(city) + (long) surplus * turns) / box;
        long expected = Math.min(population + grown, BuildingRules.maxPopulation(world, city));
        return expected >= keepSize(world, city, unitType) + def.populationCost();
    }

    /**
     * Город уже строит юнита, забирающего жителей, и тот выйдет: жителей хватает или город растёт. Начатого ИИ
     * не бросает, даже когда {@link #ready} больше не выполняется: строя такого юнита, город ставит жителей ради
     * скорого выхода ({@link CitizenPlanner}), часто на щиты в ущерб еде, — и {@code ready}, считающее рост при
     * нынешнем излишке, гаснет. Без этого город каждый ход метался бы между юнитом и другой стройкой.
     */
    public static boolean underway(World world, int city, int unitType) {
        if (world.cities().construction(city) != World.NONE || world.cities().build(city) != unitType) {
            return false;
        }
        int need = Math.min(keepSize(world, city, unitType) + world.unitTypes().get(unitType).populationCost(),
                BuildingRules.maxPopulation(world, city));
        return world.cities().population(city) >= need || CityYield.cityFoodSurplus(world, city) > 0;
    }

    /**
     * Длина круга в сотых хода: сколько дольше — вырастить отданных жителей от остатка или накопить
     * щиты, работая в среднем размере круга. Круг, который не замыкается (еды или щитов нет), бесконечен.
     */
    private static long cycle(World world, int city, int keep, int taken, int cost, int[] food, int[] shields,
                              int known) {
        GameRules rules = world.rules();
        long grow = 0;
        long shieldSum = 0;
        for (int size = keep; size < keep + taken; size++) {
            int at = Math.min(size, known);
            int surplus = food[at] - size * rules.foodPerCitizen();
            if (surplus <= 0) {
                return Long.MAX_VALUE;
            }
            grow += 100L * box(rules, size) / surplus;
            shieldSum += shields[at];
        }
        if (taken == 0) {
            shieldSum = shields[Math.min(keep, known)];
        }
        long perTurn = shieldSum * (100 + BuildingRules.percent(world, city, Stat.SHIELDS)) / Math.max(1, taken);
        if (perTurn <= 0) {
            return Long.MAX_VALUE;
        }
        return Math.max(grow, 100L * 100 * cost / perTurn);
    }

    /**
     * Когда в сотых хода выйдет первый юнит при таком остатке: город растёт от нынешнего размера до остатка
     * плюс цена юнита в жителях, по пути копит щиты (с нынешним запасом), а дорос раньше, чем накопил, —
     * докапливает в этом размере. Уже больший город не растёт и строит своими щитами.
     */
    private static long first(World world, int city, int keep, int taken, int cost, int[] food, int[] shields,
                              int known, int population, int foodStock, int shieldStock) {
        GameRules rules = world.rules();
        int percent = 100 + BuildingRules.percent(world, city, Stat.SHIELDS);
        int target = keep + taken;
        long time = 0;
        long gathered = 0;
        long need = 100L * (cost - shieldStock);
        int stock = foodStock;
        for (int size = population; size < target; size++) {
            int at = Math.min(size, known);
            int surplus = food[at] - size * rules.foodPerCitizen();
            if (surplus <= 0) {
                return Long.MAX_VALUE;
            }
            long turns = 100L * Math.max(0, box(rules, size) - stock) / surplus;
            stock = 0;
            time += turns;
            gathered += (long) shields[at] * percent * turns / 100;
        }
        if (gathered >= need) {
            return time;
        }
        long perTurn = (long) shields[Math.min(Math.max(population, target), known)] * percent;
        return perTurn <= 0 ? Long.MAX_VALUE : time + 100 * (need - gathered) / perTurn;
    }

    /** Сколько еды нужно городу этого размера, чтобы вырасти на жителя. */
    private static int box(GameRules rules, int size) {
        return size <= rules.townMaxSize() ? rules.growthFoodTown()
                : size <= rules.cityMaxSize() ? rules.growthFoodCity() : rules.growthFoodMetropolis();
    }

    /**
     * Урожай города при каждом числе работающих жителей: клетка под городом плюс лучшие по этим весам
     * клетки округи по порядку, в каком их заняли бы жители растущего города.
     *
     * @param food    сюда — еда города при {@code i} работающих жителях; так же щиты
     * @return при скольких жителях округа кончается: дальше урожай не растёт
     */
    private static int yields(World world, int city, int weights, int[] food, int[] shields) {
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        int owner = world.cities().owner(city);
        int center = world.cities().tile(city);
        food[0] = CityYield.food(world, center);
        shields[0] = CityYield.shields(world, center);
        long taken = 0;
        int known = 0;
        while (true) {
            int best = -1;
            int bestValue = -1;
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                int worker = world.tileWorker(tile);
                if ((taken >>> i & 1) != 0 || tile == center || world.tileOwner(tile) != owner
                        || world.cityAt(tile) != World.NONE || worker != World.NONE && worker != city) {
                    continue;
                }
                int value = YieldWeights.value(weights, tileFood(world, city, tile), tileShields(world, city, tile),
                        CityYield.commerce(world, tile));
                if (value > bestValue) {
                    bestValue = value;
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            taken |= 1L << best;
            known++;
            food[known] = food[known - 1] + tileFood(world, city, area[best]);
            shields[known] = shields[known - 1] + tileShields(world, city, area[best]);
        }
        return known;
    }

    private static int tileFood(World world, int city, int tile) {
        return CityYield.food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0);
    }

    private static int tileShields(World world, int city, int tile) {
        return CityYield.shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1);
    }
}
