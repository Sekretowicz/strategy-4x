package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

/**
 * Сколько рабочих держать игроку, насколько городу стоит строить рабочего и опасно ли им ходить за границы.
 * Рабочий стоит жителя, поэтому всё считается от трёх вещей: размера города, земли, на которой стоят его жители,
 * и зрелости державы. Мерки берутся из правил, а не из чисел ИИ: размер города — в долях посёлка
 * ({@code GameRules.townMaxSize}), зрелость — число городов в долях оптимального для этого мира
 * ({@code GameRules.optimalCities}, OCN в Civ3).
 *
 * <p><b>Сколько держать</b> ({@link #wanted}):
 * <pre>
 * рабочих = ⌈ клетки × зрелость / tilesPerWorker ⌉,   зрелость = города / OCN
 * </pre>
 * «Клетки» — те, на которых стоят жители и которые рабочий игрока ещё может улучшить ({@link #rawWorked}), по
 * всем городам. Молодой державе рабочих почти не нужно — силы идут в рост; перевалив за оптимум, она держит их
 * больше, чем просит земля. Пока улучшать есть что, один рабочий нужен всегда (округление вверх). При многих
 * варварах рабочие гибнут — их меньше ({@link Weights#dangerPercent}).
 *
 * <p><b>Кому строить</b> ({@link #priority}):
 * <pre>
 * приоритет = ((жители − 1) / (townMaxSize − 1)) ^ (1 + 1 / зрелость) × доля жителей на неулучшенных клетках
 * </pre>
 * Размер считается в жителях сверх первого — первого город отдать не может, — в долях пути до предела посёлка.
 * Город в одного жителя рабочего не строит никогда, в два — почти никогда: его доля мала и возводится в
 * степень (у державы с оптимальным числом городов — во вторую). Чем моложе держава, тем степень круче — у неё рабочего строит только город, доросший до предела посёлка; у
 * зрелой кривая спрямляется. Город крупнее посёлка получает приоритет больше единицы. Город, где все жители
 * стоят на улучшенных клетках, рабочего не строит вовсе.
 *
 * <p>«Много варваров» — на материках игрока их сухопутных юнитов не меньше {@link Weights#barbariansPerCity} на
 * его город (в процентах). Тогда рабочие не выходят за свои границы ({@link WorkerPlanner}).
 */
public final class WorkerNeed {

    /**
     * Числа.
     *
     * @param tilesPerWorker    на столько обрабатываемых неулучшенных клеток — один рабочий у державы с
     *                          оптимальным числом городов
     * @param barbariansPerCity варваров на материках игрока на каждый его город, в процентах, при которых их «много»
     * @param dangerPercent     при многих варварах рабочих держится столько процентов от нужного
     * @param dangerRadius      рабочий не берётся за клетку, до которой враждебному бойцу столько шагов или меньше
     */
    public record Weights(int tilesPerWorker, int barbariansPerCity, int dangerPercent, int dangerRadius) {

        public static final Weights DEFAULT = new Weights(6, 50, 50, 2);
    }

    /** Работы, которые прибавляют клетке урожай: по ним клетка считается неулучшенной. */
    private static final Job[] YIELD_JOBS = {Job.IRRIGATION, Job.MINE, Job.ROAD, Job.RAILROAD};

    private WorkerNeed() {
    }

    /** Сколько рабочих игроку держать сейчас. */
    public static int wanted(World world, int player, Weights weights) {
        int jobs = jobs(world, player);
        int[] area = new int[CityRules.MAX_WORK_AREA];
        int cities = 0;
        long raw = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player) {
                cities++;
                raw += rawWorked(world, city, jobs, area);
            }
        }
        int danger = barbariansMany(world, player, weights) ? weights.dangerPercent() : 100;
        long full = 100L * optimalCities(world) * Math.max(1, weights.tilesPerWorker());
        return (int) ((raw * cities * danger + full - 1) / full);
    }

    /**
     * Насколько городу стоит строить рабочего, в процентах; у города крупнее посёлка — больше ста. Ноль — город
     * жителя не отдаёт.
     */
    public static int priority(World world, int city) {
        int population = world.cityPopulation(city);
        int cities = world.cityCountOf(world.cityOwner(city));
        // Жители сверх первого: его город отдать не может.
        double size = (population - 1.0) / Math.max(1, world.rules().townMaxSize() - 1);
        double steepness = 1 + (double) optimalCities(world) / Math.max(1, cities);
        // StrictMath: степень обязана совпадать на любой машине, от неё зависит выбор производства.
        return (int) Math.round(100 * StrictMath.pow(size, steepness) * rawWorked(world, city)
                / Math.max(1, population));
    }

    /** Оптимальное число городов мира; правила без него считают державу зрелой с первого города. */
    private static int optimalCities(World world) {
        return Math.max(1, world.rules().optimalCities());
    }

    /** На скольких клетках города стоят его жители, а рабочий игрока ещё может прибавить урожай. */
    public static int rawWorked(World world, int city) {
        return rawWorked(world, city, jobs(world, world.cityOwner(city)), new int[CityRules.MAX_WORK_AREA]);
    }

    /**
     * @param jobs работы, доступные игроку, — {@link #jobs}
     * @param area рабочая память под округу города
     */
    private static int rawWorked(World world, int city, int jobs, int[] area) {
        int center = world.cityTile(city);
        int count = CityRules.workArea(world, center, area);
        int raw = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            raw += tile != center && world.tileWorker(tile) == city && improvable(world, tile, jobs) ? 1 : 0;
        }
        return raw;
    }

    /** Работы из {@link #YIELD_JOBS}, которые игрок может делать: бит на номер в списке. */
    private static int jobs(World world, int player) {
        int jobs = 0;
        for (int i = 0; i < YIELD_JOBS.length; i++) {
            JobDef def = world.rules().job(YIELD_JOBS[i]);
            if (def == null) {
                continue;
            }
            int tech = world.techIndex(def.requiresTech());
            if ((tech == World.NONE || world.knows(player, tech)) && WorkRules.supplied(world, player, YIELD_JOBS[i])) {
                jobs |= 1 << i;
            }
        }
        return jobs;
    }

    /** Прибавит ли клетке урожай хоть одна из доступных работ. */
    private static boolean improvable(World world, int tile, int jobs) {
        int before = world.tileImprovements(tile);
        for (int i = 0; i < YIELD_JOBS.length; i++) {
            Job job = YIELD_JOBS[i];
            if ((jobs >>> i & 1) == 0 || !WorkRules.suits(world, tile, job) || WorkRules.has(world, tile, job)
                    || job == Job.IRRIGATION && !WorkRules.hasWaterSource(world, tile)
                    || job == Job.RAILROAD && !WorkRules.has(world, tile, Job.ROAD)) {
                continue;
            }
            int after = job.addTo(before);
            if (YieldWeights.value(YieldWeights.BALANCED,
                    CityRules.food(world, tile, after) - CityRules.food(world, tile, before),
                    CityRules.shields(world, tile, after) - CityRules.shields(world, tile, before),
                    CityRules.commerce(world, tile, after) - CityRules.commerce(world, tile, before)) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Много ли варваров на материках игрока: не меньше {@link Weights#barbariansPerCity} процентов на его город. */
    public static boolean barbariansMany(World world, int player, Weights weights) {
        long[] home = continents(world, player);
        int cities = world.cityCountOf(player);
        int barbarians = 0;
        int owner = world.barbarianPlayer();
        if (world.unitCountOf(owner) == 0) {
            return false;
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == owner && world.unitLand(unit)
                    && onContinent(world, home, world.unitTile(unit))) {
                barbarians++;
            }
        }
        return cities > 0 && barbarians * 100 >= (long) cities * weights.barbariansPerCity();
    }

    /** Материки, где у игрока есть города: бит на номер материка. */
    private static long[] continents(World world, int player) {
        long[] home = Bits.create(64);
        for (int city = 0; city < world.cityCount(); city++) {
            int continent = world.continentOf(world.cityTile(city));
            if (world.cityOwner(city) == player && continent >= 0) {
                if (continent >= home.length * 64) {
                    home = java.util.Arrays.copyOf(home, continent / 64 + 1);
                }
                Bits.set(home, continent);
            }
        }
        return home;
    }

    private static boolean onContinent(World world, long[] home, int tile) {
        int continent = world.continentOf(tile);
        return continent >= 0 && continent < home.length * 64 && Bits.get(home, continent);
    }
}
