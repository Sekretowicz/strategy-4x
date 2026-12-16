package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.WorkRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

/**
 * Сколько рабочих держать игроку, насколько городу стоит строить рабочего и опасно ли им ходить за границы.
 * Рабочий стоит жителя, поэтому всё считается от трёх вещей: размера города, земли, на которой стоят его жители,
 * и зрелости державы. Мерки берутся из правил, а не из чисел ИИ: размер города — в долях посёлка
 * ({@code GameRules.townMaxSize}), зрелость — число городов в долях оптимального для этого мира
 * ({@code GameRules.optimalCities}, OCN в Civ3).
 *
 * <p><b>Сколько держать</b> ({@link #wanted}): по рабочему на каждую клетку, на которой стоит житель и которую
 * рабочий игрока ещё может улучшить ({@link #rawWorked}), по всем городам. Клетки, куда рабочим сейчас нельзя
 * ({@link WorkerPlanner#danger}), не в счёт: рабочий, которому негде работать, — зря отданный житель. Это
 * потолок, а не план: сколько рабочих появится на деле, решает приоритет городов.
 *
 * <p><b>Кому строить</b> ({@link #priority}):
 * <pre>
 * приоритет = готовность × доля жителей на неулучшенных клетках × нехватка
 * готовность = доля + без дела × max(0, 1 − доля),  доля = ((жители − 1) / (townMaxSize − 1)) ^ (1 + 1 / зрелость)
 * зрелость = города / OCN
 * нехватка = (1 + k) / (1 + k × штат),  штат = рабочие / (города × workersPerCityPercent / 100),
 *            k = shortagePercent / 100
 * </pre>
 * Размер считается в жителях сверх первого — первого город отдать не может, — в долях пути до предела посёлка.
 * Город в одного жителя рабочего не строит никогда, в два — почти никогда: его доля мала и возводится в
 * степень (у державы с оптимальным числом городов — во вторую). Чем моложе держава, тем степень круче — у неё
 * рабочего строит только город, доросший до предела посёлка; у зрелой кривая спрямляется. Город крупнее посёлка
 * получает приоритет больше единицы. Город, где все жители стоят на улучшенных клетках, рабочего не строит вовсе.
 *
 * <p>Житель без дела (развлекатель: клетки ему нет или он усмиряет беспорядки) отдаётся даром — каждый прибавляет
 * готовности целую долю, недостающую до единицы, каков бы ни был город. Иначе город, упёршийся в свой предел
 * раньше предела посёлка (Персеполь в {@code ancient} seed 31: пять жителей, один в развлекателях, излишек еды ноль
 * на неулучшенной земле), считался бы молодым и маленьким и не строил рабочего, без которого ему не вырасти.
 *
 * <p>Нехватка — множитель от того, сколько рабочих у державы уже есть (живые и строящиеся в других городах) на
 * её города: без рабочих — {@code 1 + k} (вдесятеро при k = 9), при полном штате
 * ({@link Weights#workersPerCityPercent} рабочих на сто городов) — единица, сверх штата — плавно меньше. Без
 * него держава до конца расселения держала одного-двух рабочих на шесть-восемь городов. Числа подогнаны
 * плейтестом {@code tiny} (две державы, 16 seed): крутизну по зрелости смягчать нельзя — рабочие из городов в
 * два-три жителя задерживают расселение сильнее, чем окупаются.
 *
 * <p>«Много варваров» — на материках игрока их сухопутных юнитов не меньше {@link Weights#barbariansPerCity} на
 * его город (в процентах). Тогда рабочие не выходят за свои границы ({@link WorkerPlanner}).
 */
public final class WorkerNeed {

    /**
     * Числа.
     *
     * @param barbariansPerCity     варваров на материках игрока на каждый его город, в процентах, при которых их «много»
     * @param dangerRadius          рабочий не берётся за клетку, до которой враждебному бойцу столько шагов или меньше
     * @param workersPerCityPercent штат: сколько рабочих на город, в процентах, держава считает полным; при полном
     *                              штате множитель нехватки в {@link #priority} равен единице, сверх штата — меньше
     * @param shortagePercent       на сколько процентов приоритет выше у державы совсем без рабочих, чем при полном
     *                              штате: 900 — вдесятеро. Больше — первые рабочие выходят раньше и из городов
     *                              поменьше, но города основываются позже
     */
    public record Weights(int barbariansPerCity, int dangerRadius, int workersPerCityPercent, int shortagePercent) {

        public static final Weights DEFAULT = new Weights(50, 2, 150, 900);
    }

    /** Работы, которые прибавляют клетке урожай: по ним клетка считается неулучшенной. */
    private static final Job[] YIELD_JOBS = {Job.IRRIGATION, Job.MINE, Job.ROAD, Job.RAILROAD};

    private WorkerNeed() {
    }

    /**
     * Сколько рабочих игроку держать сейчас.
     *
     * @param danger клетки, куда рабочих не посылать ({@link WorkerPlanner#danger}); {@code null} — таких нет
     */
    public static int wanted(World world, int player, long[] danger) {
        int jobs = jobs(world, player);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int raw = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player) {
                raw += rawWorked(world, city, jobs, area, danger);
            }
        }
        return raw;
    }

    /**
     * Насколько городу стоит строить рабочего, в процентах; у города крупнее посёлка и у державы без рабочих —
     * больше ста. Ноль — город жителя не отдаёт.
     *
     * @param workers сколько рабочих у игрока уже есть, считая тех, что строятся в других городах
     */
    public static int priority(World world, int city, int workers, Weights weights) {
        int population = world.cities().population(city);
        int cities = Math.max(1, world.cityCountOf(world.cities().owner(city)));
        // Жители сверх первого: его город отдать не может.
        double size = (population - 1.0) / Math.max(1, world.rules().townMaxSize() - 1);
        double steepness = 1 + (double) optimalCities(world) / cities;
        // Штат: доля рабочих от полного числа; нехватка — гипербола от него, без порогов.
        double staffed = 100.0 * workers / ((double) cities * Math.max(1, weights.workersPerCityPercent()));
        double boost = weights.shortagePercent() / 100.0;
        double shortage = (1 + boost) / (1 + boost * staffed);
        // StrictMath: степень обязана совпадать на любой машине, от неё зависит выбор производства.
        double share = StrictMath.pow(size, steepness);
        // Жители без дела отдаются даром: каждый — целая доля, недостающая до единицы.
        int idle = MoodRules.entertainers(MoodRules.mood(world, city));
        double ready = share + idle * Math.max(0, 1 - share);
        return (int) Math.round(100 * ready * shortage * rawWorked(world, city) / Math.max(1, population));
    }

    /** Оптимальное число городов мира; правила без него считают державу зрелой с первого города. */
    private static int optimalCities(World world) {
        return Math.max(1, world.rules().optimalCities());
    }

    /** На скольких клетках города стоят его жители, а рабочий игрока ещё может прибавить урожай. */
    public static int rawWorked(World world, int city) {
        return rawWorked(world, city, jobs(world, world.cities().owner(city)), new int[CityWorkers.MAX_WORK_AREA], null);
    }

    /**
     * @param jobs   работы, доступные игроку, — {@link #jobs}
     * @param area   рабочая память под округу города
     * @param danger клетки не в счёт; {@code null} — считать все
     */
    private static int rawWorked(World world, int city, int jobs, int[] area, long[] danger) {
        int center = world.cities().tile(city);
        int count = CityWorkers.workArea(world, center, area);
        int raw = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            raw += tile != center && world.tileWorker(tile) == city && (danger == null || !Bits.get(danger, tile))
                    && improvable(world, tile, jobs) ? 1 : 0;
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
            if ((tech == World.NONE || world.players().knows(player, tech)) && WorkRules.supplied(world, player, YIELD_JOBS[i])) {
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
            // Возделанная клетка (шахта или орошение) улучшена: заменять одно другим — не работа.
            if ((jobs >>> i & 1) == 0 || !WorkRules.suits(world, tile, job) || WorkRules.has(world, tile, job)
                    || job.layer() == Job.Layer.FIELD && Job.Layer.FIELD.of(before) != 0
                    || job == Job.IRRIGATION && !WorkRules.hasWaterSource(world, tile)
                    || job == Job.RAILROAD && !WorkRules.has(world, tile, Job.ROAD)) {
                continue;
            }
            int after = job.addTo(before);
            if (YieldWeights.value(YieldWeights.BALANCED,
                    CityYield.food(world, tile, after) - CityYield.food(world, tile, before),
                    CityYield.shields(world, tile, after) - CityYield.shields(world, tile, before),
                    CityYield.commerce(world, tile, after) - CityYield.commerce(world, tile, before)) > 0) {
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
        if (world.units().countOf(owner) == 0) {
            return false;
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == owner && world.units().land(unit)
                    && onContinent(world, home, world.units().tile(unit))) {
                barbarians++;
            }
        }
        return cities > 0 && barbarians * 100 >= (long) cities * weights.barbariansPerCity();
    }

    /** Материки, где у игрока есть города: бит на номер материка. */
    private static long[] continents(World world, int player) {
        long[] home = Bits.create(64);
        for (int city = 0; city < world.cities().count(); city++) {
            int continent = world.continentOf(world.cities().tile(city));
            if (world.cities().owner(city) == player && continent >= 0) {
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
