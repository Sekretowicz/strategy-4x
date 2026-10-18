package dev.game4x.core.ai;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.World;

/**
 * Когда городу строить юнита, который забирает жителей (поселенца, рабочего), чтобы не «высушить»
 * себя. Город ходит по кругу: вырос — отдал жителей — растёт снова. Круг длится столько, сколько
 * дольше: вырастить отданных жителей или накопить щиты на юнита. Чем больше жителей город
 * оставляет себе, тем больше у него щитов, но и расти ему обычно дольше; лучший остаток — тот, при
 * котором круг короче всего ({@link #keepSize}). Строить юнита пора, когда к его готовности город
 * дорастёт до остатка плюс цена юнита в жителях ({@link #ready}).
 *
 * <p>Все числа берутся из мира: урожай клеток округи города по правилам, цена юнита в щитах и
 * жителях, ёмкость запаса еды и предел размера города.
 */
public final class GrowthPlan {

    /** Круг длиннее лучшего не больше чем на столько процентов считается не хуже лучшего. */
    private static final int NEAR_BEST_PERCENT = 10;

    private GrowthPlan() {
    }

    /**
     * Сколько жителей городу оставлять себе, отдавая юнита такого типа: наименьший остаток, при
     * котором круг «вырасти и построить» почти самый короткий. Наименьший — потому что первый юнит
     * тогда выходит раньше, а новый город окупает эту спешку.
     *
     * @return остаток, не меньше одного
     */
    public static int keepSize(World world, int city, int unitType) {
        UnitDef def = world.unitTypes().get(unitType);
        int taken = def.populationCost();
        int limit = Math.min(BuildingRules.maxPopulation(world, city), CityRules.MAX_WORK_AREA) - taken;
        int[] food = new int[CityRules.MAX_WORK_AREA + 1];
        int[] shields = new int[CityRules.MAX_WORK_AREA + 1];
        int known = yields(world, city, food, shields);
        int sizes = Math.max(1, limit);
        long bestCycle = Long.MAX_VALUE;
        for (int keep = 1; keep <= sizes; keep++) {
            bestCycle = Math.min(bestCycle, cycle(world, city, keep, taken, def.cost(), food, shields, known));
        }
        for (int keep = 1; keep <= sizes && bestCycle != Long.MAX_VALUE; keep++) {
            if (cycle(world, city, keep, taken, def.cost(), food, shields, known)
                    <= bestCycle * (100 + NEAR_BEST_PERCENT) / 100) {
                return keep;
            }
        }
        return 1;
    }

    /**
     * Пора ли городу строить юнита, забирающего жителей: к тому ходу, когда накопятся щиты, в городе
     * будет не меньше {@link #keepSize} плюс цена юнита в жителях.
     */
    public static boolean ready(World world, int city, int unitType) {
        UnitDef def = world.unitTypes().get(unitType);
        int turns = CityRules.turnsToBuild(def.cost(), world.cityShieldStock(city), CityRules.cityShields(world, city));
        if (turns < 0) {
            return false;
        }
        int population = world.cityPopulation(city);
        int surplus = CityRules.cityFoodSurplus(world, city);
        int box = CityRules.growthFood(world, city);
        // Рост за время постройки — по нынешнему излишку: грубо, но в ту сторону, что город не пересохнет.
        long grown = surplus <= 0 || box <= 0 ? 0 : (world.cityFoodStock(city) + (long) surplus * turns) / box;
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
        if (world.cityConstruction(city) != World.NONE || world.cityBuild(city) != unitType) {
            return false;
        }
        int need = Math.min(keepSize(world, city, unitType) + world.unitTypes().get(unitType).populationCost(),
                BuildingRules.maxPopulation(world, city));
        return world.cityPopulation(city) >= need || CityRules.cityFoodSurplus(world, city) > 0;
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
            int box = size <= rules.townMaxSize() ? rules.growthFoodTown()
                    : size <= rules.cityMaxSize() ? rules.growthFoodCity() : rules.growthFoodMetropolis();
            grow += 100L * box / surplus;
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
     * Урожай города при каждом числе работающих жителей: клетка под городом плюс лучшие клетки округи
     * по порядку, в каком их заняли бы жители растущего города.
     *
     * @param food    сюда — еда города при {@code i} работающих жителях; так же щиты
     * @return при скольких жителях округа кончается: дальше урожай не растёт
     */
    private static int yields(World world, int city, int[] food, int[] shields) {
        int[] area = new int[CityRules.MAX_WORK_AREA];
        int count = CityRules.workArea(world, world.cityTile(city), area);
        int owner = world.cityOwner(city);
        int center = world.cityTile(city);
        food[0] = CityRules.food(world, center);
        shields[0] = CityRules.shields(world, center);
        int weights = YieldWeights.BALANCED;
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
                        CityRules.commerce(world, tile));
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
        return CityRules.food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0);
    }

    private static int tileShields(World world, int city, int tile) {
        return CityRules.shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1);
    }
}
