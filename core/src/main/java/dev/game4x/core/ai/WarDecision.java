package dev.game4x.core.ai;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Начать ли ИИ новую войну и с кем. Раз в ход игрок бросает один кубик на сумму шансов по всем, на кого мог бы
 * напасть; шанс на цель — {@link Weights#chancePerMillion}, умноженный на множители набора ({@link WarFactor}):
 * <pre>
 *   шанс(цель) = chancePerMillion × Π готовность(игрок) × Π привлекательность(игрок, цель)
 * </pre>
 * Стандартный набор нападения — {@link StandardWarFactor#ATTACK}: ворота (уже воюет; городов не больше доли OCN),
 * свободная земля (снижает шанс), теснота, сделки с целью и пакты её защитников (сорвать их можно, но дорого), силы
 * против цели и её защитников по пакту, обида, цель за морем, реванш за удержанные города, память прошлых войн и
 * постоянная вражда за ущерб. Свой набор — перегрузка {@link #rival(World, int, RandomGenerator, Weights, List)}: так
 * множитель добавляют, убирают или проверяют порознь, не трогая остальные.
 * <p>
 * Те же множители решают, вступить ли в чужую войну союзом ({@link #willingness}, набор
 * {@link StandardWarFactor#ALLIANCE}): там без кубика — произведение множителей переводится в цену союза на столе торга
 * ({@code DealAi.allianceGain}). Так «напасть самому» и «вступить за компанию» не расходятся.
 * <p>
 * Схема «сначала готовность, потом цель» повторяет ИИ оригинала: там каждый ход бросается цепочка проверок «1 из N»
 * на самого игрока, затем выбирается цель по оценке ({@code docs/REFERENCE_C3X_THREAD.md}, §3.2). Здесь проверки —
 * множители одного шанса: один бросок на ход, а не цепочка, поэтому ряд кубиков партии не зависит от числа множителей.
 * <p>
 * Кубик — переданный генератор хода; чистые функции, своего состояния нет. Выпавший соперник только разрешает
 * {@link WarPlanner} выбрать цель у него: войну объявит выступивший замысел.
 */
public final class WarDecision {

    /**
     * Числа решения о войне. Каждое читает свой множитель {@link StandardWarFactor}; новое число — новое поле здесь и
     * в {@link #DEFAULT}.
     *
     * @param dice             бросать ли кубик; {@code false} — новую войну можно начать с любым, как только
     *                         планировщик найдёт цель ({@link WarPlanner#ANY_RIVAL}): так проверяют сами замыслы
     * @param chancePerMillion шанс за ход напасть на равного по силам соседа при полной тесноте и без свободной земли,
     *                         в миллионных
     * @param minCitiesPercent при скольких процентах оптимального числа городов (OCN) и меньше войны нет
     *                         ({@link StandardWarFactor#CITIES})
     * @param landPercent      насколько свободная земля снижает шанс: {@code 1 / (1 + landPercent/100 × места /
     *                         города)} ({@link StandardWarFactor#LAND}); ноль — земля не в счёт
     * @param landSitesPerCity больше стольких мест на город не считать: дальше множитель земли почти не меняется
     * @param hungerPower      в какой степени теснота входит в шанс: больше — война позже, когда развиваться уже
     *                         некуда
     * @param oddsPower        в какой степени входит отношение сил {@code своя / чужая}: больше — осторожнее
     * @param maxOddsPercent   больше стольких процентов перевес сил шанс не поднимает
     * @param overseasPercent  какой долей шанс считается против того, у кого нет города на материке игрока; той же
     *                         долей в силы цели идёт заморский защитник по пакту
     * @param grudgePercent    на сколько процентов шанс выше за каждое очко плохого отношения к цели
     * @param revanchePercent  на сколько процентов шанс выше, если цель держит отнятых у игрока городов столько же,
     *                         сколько у него своих ({@link StandardWarFactor#REVANCHE})
     * @param preyPercent      на сколько процентов шанс выше против того, у кого в прошлых войнах только брали
     *                         города, и ниже — против того, кто только брал ({@link StandardWarFactor#HISTORY})
     * @param memoryTurns      за сколько ходов после мира память о войне остывает в {@code e} раз
     * @param damagePercent    на сколько процентов шанс выше, если цель за все войны причинила игроку ущерба на
     *                         столько городов, сколько у него сейчас своих ({@link StandardWarFactor#DAMAGE}); ущерб не
     *                         тает
     * @param razedPercent     сколько процентов взятого города весит в ущербе разрушенный город
     * @param unitsPerCity     сколько убитых сухопутных юнитов весят в ущербе как один отнятый город
     * @param strangerPercent  какой долей считается союз против того, с кем ни разу не воевал
     *                         ({@link StandardWarFactor#STRANGER}); только в наборе союза
     * @param boundPercent     какой долей считается цель за каждую сделку, которую война с ней сорвёт
     *                         ({@link StandardWarFactor#BOUND}, {@link StandardWarFactor#PACTS}): сделки войну не
     *                         запрещают, но ИИ обычно их не рвёт
     * @param dominancePercent в какой степени (в процентах: 100 — первая) входит доля цели в общей сухопутной силе
     *                         держав против равной доли ({@link StandardWarFactor#DOMINANCE}): против сильнейшего
     *                         слабые объединяются охотнее; только в наборе союза
     * @param allianceOddsPower в какой степени входит отношение сил вместе с воюющими против цели
     *                         ({@link StandardWarFactor#ALLIED_ODDS}); только в наборе союза
     * @param comradePercent   насколько реже война с тем, с кем подписывал союз: {@code 1 / (1 + comradePercent/100 ×
     *                         союзы)} ({@link StandardWarFactor#COMRADES})
     * @param peacePercent     насколько реже война с тем, с кем подписывал мир: {@code 1 / (1 + peacePercent/100 ×
     *                         договоры)} ({@link StandardWarFactor#TREATIES})
     * @param tradePercent     насколько реже война с торговым партнёром: {@code 1 / (1 + tradePercent/100 ×
     *                         log₂(1 + обмены))} ({@link StandardWarFactor#PARTNERS})
     * @param temperOdds       N в «1 из N» оригинала у цивилизации средней агрессивности: в Civ3 ИИ задумывает войну
     *                         с шансом 1 из (12 − 2 × агрессивность) ({@link StandardWarFactor#TEMPER})
     * @param temperStep       на сколько N меньше за каждый уровень агрессивности; ноль — агрессивность не в счёт
     */
    public record Weights(boolean dice, int chancePerMillion, int minCitiesPercent, int landPercent,
                          int landSitesPerCity, int hungerPower, int oddsPower, int maxOddsPercent,
                          int overseasPercent, int grudgePercent, int revanchePercent, int preyPercent,
                          int memoryTurns, int damagePercent, int razedPercent, int unitsPerCity,
                          int strangerPercent, int boundPercent, int dominancePercent, int allianceOddsPower,
                          int comradePercent, int peacePercent, int tradePercent, int temperOdds,
                          int temperStep) {

        public static final Weights DEFAULT = new Weights(true, 20_000, 25, 300, 8, 2, 2, 400, 30, 10, 100, 50, 50,
                100, 150, 8, 50, 1, 200, 1, 300, 100, 50, 12, 2);

        /** Без кубика и без оглядки на землю: война с любым, на кого есть замысел. */
        public static final Weights NO_DICE = new Weights(false, 0, 0, 0, 1, 0, 0, 100, 100, 0, 0, 0, 1,
                0, 100, 1, 100, 100, 0, 0, 0, 0, 0, 12, 0);

        public Weights {
            if (temperOdds - temperStep * CivDef.MAX_AGGRESSION <= 0) {
                throw new IllegalArgumentException("temperOdds must stay positive at the top aggression: "
                        + temperOdds + " - " + temperStep + " x " + CivDef.MAX_AGGRESSION);
            }
        }
    }

    private WarDecision() {
    }

    /**
     * Есть ли у игрока ещё куда расселяться — по той же мерке, по которой его города строят поселенцев
     * ({@link ProductionPlanner}): место под город с оценкой не ниже {@link CitySites.Weights#minScore} не дальше
     * {@link ProductionPlanner.Weights#settleRadius} от своего города и на его материке. Чужие границы мест не
     * дают ({@code CityRules.canFound}); свои и ничьи — дают. Без городов — есть. Кому основывать города нечем —
     * поселенца нет и ни один город его не построит (сценарий «Napoleonic Europe»), — расселяться некуда.
     * Войну это не запрещает (множитель {@link StandardWarFactor#LAND} лишь снижает шанс); по этой мерке ИИ не
     * вступает в союз-войну ({@code DealAi}), а плейтест решает, что суша заселена.
     */
    public static boolean freeLand(World world, int player) {
        return founds(world, player) && freeSites(world, player, 1) > 0;
    }

    /** Может ли игрок основать город: у него есть поселенец или хоть один его город может его построить. */
    static boolean founds(World world, int player) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == player
                    && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                return true;
            }
        }
        for (int type = 0; type < world.unitTypes().size(); type++) {
            if (!world.unitTypes().get(type).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                continue;
            }
            for (int city = 0; city < world.cityCount(); city++) {
                if (world.cityOwner(city) == player && CityRules.canBuild(world, city, type) == CityRules.Build.OK) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Сколько мест под город у игрока ещё есть (см. {@link #freeLand}), но не больше {@code limit}.
     *
     * @param limit на скольких остановить счёт; {@link Integer#MAX_VALUE} — все
     */
    public static int freeSites(World world, int player, int limit) {
        if (world.cityCountOf(player) == 0) {
            return limit;
        }
        GridTopology grid = world.map().grid();
        int radius = ProductionPlanner.Weights.DEFAULT.settleRadius();
        int minScore = CitySites.Weights.DEFAULT.minScore();
        CitySites sites = CitySites.unreserved(world, player);
        long[] seen = Bits.create(grid.tileCount());
        int[] around = new int[(2 * radius + 1) * (2 * radius + 1)];
        int found = 0;
        for (int city = 0; city < world.cityCount() && found < limit; city++) {
            if (world.cityOwner(city) != player) {
                continue;
            }
            int continent = world.continentOf(world.cityTile(city));
            int count = grid.area(world.cityTile(city), radius, around);
            for (int i = 0; i < count && found < limit; i++) {
                int tile = around[i];
                if (Bits.get(seen, tile)) {
                    continue;
                }
                Bits.set(seen, tile);
                if (world.continentOf(tile) == continent && sites.score(tile) >= minScore) {
                    found++;
                }
            }
        }
        return found;
    }

    /**
     * Теснота игрока в тысячных: среднее по городам из двух половин — доля построенного среди того, что город
     * может строить (нечего строить — тысяча), и размер в долях предела роста ({@link BuildingRules#maxPopulation}).
     * Без городов — ноль.
     */
    public static int hunger(World world, int player) {
        long sum = 0;
        int cities = 0;
        int buildings = world.buildings().size();
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != player) {
                continue;
            }
            int built = 0;
            int open = 0;
            for (int building = 0; building < buildings; building++) {
                if (world.hasBuilding(city, building)) {
                    built++;
                } else if (BuildingRules.canConstruct(world, city, building) == BuildingRules.Construct.OK
                        && world.buildings().get(building).cost() > 0) {
                    open++;
                }
            }
            long built1000 = built + open == 0 ? 1000 : 1000L * built / (built + open);
            int limit = BuildingRules.maxPopulation(world, city);
            long grown = Math.min(1000, 1000L * world.cityPopulation(city) / Math.max(1, Math.min(limit, 1000)));
            sum += (built1000 + grown) / 2;
            cities++;
        }
        return cities == 0 ? 0 : (int) (sum / cities);
    }

    /**
     * Отношение сил игрока и цели в процентах, не больше {@link Weights#maxOddsPercent}: своя армия против армии цели
     * и тех, кто вступится за неё по пакту ({@link DiplomacyRules#defends}; заморский защитник — долей
     * {@link Weights#overseasPercent}). Силы — сухопутные, {@link MilitaryPower#strength}. Своих партнёров по пакту не
     * считаем: пакт оборонительный, в нападении они не помогут. У цели и защитников нет армии — наибольшее; армий нет ни
     * у кого — равные силы.
     *
     * @param allies прибавлять ли к своей силе всех, кто уже воюет с целью: так считает вступающий в союз — войну он
     *               поведёт не один
     */
    static long odds(WarFactor.Situation situation, int target, boolean allies) {
        World world = situation.world();
        int player = situation.player();
        MilitaryPower power = situation.power();
        Weights weights = situation.weights();
        long theirs = power.strength(target);
        long mine = power.strength(player);
        for (int other = 0; other < world.playerCount(); other++) {
            if (DiplomacyRules.defends(world, other, player, target)) {
                long strength = power.strength(other);
                theirs += neighbours(world, player, other) ? strength : strength * weights.overseasPercent() / 100;
            } else if (allies && other != player && other != target && world.playerAlive(other)
                    && world.atWar(other, target)) {
                mine += power.strength(other);
            }
        }
        if (theirs <= 0) {
            return mine <= 0 ? 100 : weights.maxOddsPercent();
        }
        return Math.min(weights.maxOddsPercent(), mine * 100 / theirs);
    }

    /** Произведение готовностей набора; на первом нуле счёт обрывается, остальное не считается. */
    static double readiness(WarFactor.Situation situation, List<WarFactor> factors) {
        double product = 1;
        for (WarFactor factor : factors) {
            product *= factor.readiness(situation);
            if (product <= 0) {
                return 0;
            }
        }
        return product;
    }

    /** Произведение привлекательностей цели; не кандидат ({@link #candidate}) — ноль. */
    static double appeal(WarFactor.Situation situation, int target, List<WarFactor> factors) {
        if (!candidate(situation.world(), situation.player(), target)) {
            return 0;
        }
        double product = 1;
        for (WarFactor factor : factors) {
            product *= factor.appeal(situation, target);
            if (product <= 0) {
                return 0;
            }
        }
        return product;
    }

    /**
     * Шанс за ход, в миллионных, что игрок начнёт войну с этой целью (стандартный набор); ноль — не может или не
     * станет.
     */
    public static long chance(World world, int player, int target, Weights weights) {
        WarFactor.Situation situation = new WarFactor.Situation(world, player, weights);
        double ready = readiness(situation, StandardWarFactor.ATTACK);
        return ready <= 0 ? 0
                : Math.round(weights.chancePerMillion() * ready * appeal(situation, target, StandardWarFactor.ATTACK));
    }

    /**
     * Насколько игрок хочет вступить союзом в чужую войну против цели: произведение готовности и привлекательности
     * набора союза ({@link StandardWarFactor#ALLIANCE}), без {@code chancePerMillion} и без кубика. Единица —
     * безразлично (равные силы, обид и памяти нет); больше — хочет, меньше — нужна плата; ноль — не вступит ни за что
     * (ворота). В цену союза переводит {@code DealAi.allianceGain}.
     *
     * @param power армии для торга (без поправок): та же оценка, что у прочих цен союза
     */
    public static double willingness(World world, int player, int target, MilitaryPower power) {
        return willingness(world, player, target, power, Weights.DEFAULT, StandardWarFactor.ALLIANCE);
    }

    /** То же с другими числами и набором множителей. */
    public static double willingness(World world, int player, int target, MilitaryPower power, Weights weights,
                                     List<WarFactor> factors) {
        WarFactor.Situation situation = new WarFactor.Situation(world, player, weights, power);
        double ready = readiness(situation, factors);
        return ready <= 0 ? 0 : ready * appeal(situation, target, factors);
    }

    /**
     * Может ли игрок вообще начать войну в этот ход, по готовности стандартного набора: ворота открыты и готовность
     * не ноль. Цели не смотрит. По ней военный ИИ бросает задуманный, но не выступивший замысел против того, с кем
     * мир: задуман при одной готовности, а теперь кубик войны не дал бы вовсе (например, уже воюет с другим).
     */
    public static boolean ready(World world, int player) {
        return readiness(new WarFactor.Situation(world, player, Weights.DEFAULT), StandardWarFactor.ATTACK) > 0;
    }

    /**
     * С кем игрок начнёт войну в этот ход (стандартный набор множителей). См. {@link #rival(World, int,
     * RandomGenerator, Weights, List)}.
     */
    public static int rival(World world, int player, RandomGenerator random, Weights weights) {
        return rival(world, player, random, weights, StandardWarFactor.ATTACK);
    }

    /**
     * С кем игрок начнёт войну в этот ход: один бросок кубика на сумму шансов всех целей. {@link World#NONE} — ни с
     * кем: готовность ноль (ворота закрыты) или кубик не выпал. Без кубика ({@link Weights#dice}) —
     * {@link WarPlanner#ANY_RIVAL}. Кубик бросается, только если хоть у одной цели шанс не ноль, и ровно один раз.
     *
     * @param factors множители шанса ({@link WarFactor}), в порядке счёта
     */
    public static int rival(World world, int player, RandomGenerator random, Weights weights,
                            List<WarFactor> factors) {
        if (!weights.dice()) {
            return WarPlanner.ANY_RIVAL;
        }
        WarFactor.Situation situation = new WarFactor.Situation(world, player, weights);
        double ready = readiness(situation, factors);
        if (ready <= 0) {
            return World.NONE;
        }
        long[] chances = new long[world.playerCount()];
        long total = 0;
        for (int target = 0; target < chances.length; target++) {
            chances[target] = Math.round(weights.chancePerMillion() * ready * appeal(situation, target, factors));
            total += chances[target];
        }
        if (total == 0) {
            return World.NONE;
        }
        long roll = random.nextLong(1_000_000);
        for (int target = 0; target < chances.length; target++) {
            if (roll < chances[target]) {
                return target;
            }
            roll -= chances[target];
        }
        return World.NONE;
    }

    /**
     * Разбор шанса для трассы: готовность по множителям, затем на каждую цель-кандидата — привлекательность по
     * множителям и итог в миллионных; нейтральные множители (единица) не печатаются. Ничего не меняет и кубика не
     * бросает. Пример: {@code readiness LAND=0.25 HUNGER=0.49 | 2: ODDS=2.25 GRUDGE=1.2 = 6615}.
     */
    public static String explain(World world, int player, Weights weights, List<WarFactor> factors) {
        WarFactor.Situation situation = new WarFactor.Situation(world, player, weights);
        StringBuilder out = new StringBuilder("readiness");
        double ready = 1;
        for (WarFactor factor : factors) {
            double value = factor.readiness(situation);
            if (value != 1) {
                out.append(' ').append(factor.name()).append('=').append(round(value));
            }
            ready *= value;
            if (ready <= 0) {
                return out.toString();
            }
        }
        for (int target = 0; target < world.playerCount(); target++) {
            if (!candidate(world, player, target)) {
                continue;
            }
            out.append(" | ").append(target).append(':');
            double appeal = 1;
            for (WarFactor factor : factors) {
                double value = factor.appeal(situation, target);
                if (value != 1) {
                    out.append(' ').append(factor.name()).append('=').append(round(value));
                }
                appeal *= value;
            }
            out.append(" = ").append(Math.round(weights.chancePerMillion() * ready * appeal));
        }
        return out.toString();
    }

    private static String round(double value) {
        return Double.toString(Math.round(value * 100) / 100.0);
    }

    /**
     * Может ли игрок напасть на цель: живой знакомый соперник, и войну пускают правила. Сделки не держат: их срыв —
     * множитель {@link StandardWarFactor#BOUND}, а не запрет.
     */
    private static boolean candidate(World world, int player, int target) {
        return target != player && target < world.playerCount() && world.playerAlive(target)
                && world.cityCountOf(target) > 0 && DiplomacyRules.hasContact(world, player, target)
                && !world.atWar(player, target)
                && DiplomacyRules.canDeclareWar(world, player, target) == DiplomacyRules.War.OK;
    }

    /** Есть ли у цели город на материке, где есть город игрока. */
    static boolean neighbours(World world, int player, int target) {
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != target) {
                continue;
            }
            int continent = world.continentOf(world.cityTile(city));
            for (int own = 0; own < world.cityCount(); own++) {
                if (world.cityOwner(own) == player && world.continentOf(world.cityTile(own)) == continent) {
                    return true;
                }
            }
        }
        return false;
    }
}
