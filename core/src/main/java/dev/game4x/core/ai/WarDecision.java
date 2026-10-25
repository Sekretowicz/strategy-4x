package dev.game4x.core.ai;

import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Начать ли ИИ новую войну и с кем: раз в ход игрок бросает кубик на каждого, на кого мог бы напасть. Шанс мал и
 * складывается из причин воевать:
 * <ul>
 *   <li>земля — пока у игрока есть место под новый город, ради которого его города строят поселенцев
 *       ({@link #freeLand}), войны нет вовсе: сначала расселение;</li>
 *   <li>теснота ({@link #hunger}) — городам нечего строить, кроме юнитов, и расти им некуда: чем теснее, тем
 *       вероятнее война, в степени {@link Weights#hungerPower};</li>
 *   <li>силы ({@link #odds}) — своя армия против армии цели: на сильного ИИ не бросается, на слабого — охотнее;</li>
 *   <li>обида — плохое отношение к цели прибавляет к шансу; цель за морем — долей.</li>
 * </ul>
 * Кубик — переданный генератор хода; чистые функции, своего состояния нет. Выпавший соперник только разрешает
 * {@link WarPlanner} выбрать цель у него: войну объявит выступивший замысел. Второй войны разом ИИ не начинает.
 */
public final class WarDecision {

    /**
     * Числа решения о войне.
     *
     * @param dice             бросать ли кубик; {@code false} — новую войну можно начать с любым, как только
     *                         планировщик найдёт цель ({@link WarPlanner#ANY_RIVAL}): так проверяют сами замыслы
     * @param chancePerMillion шанс за ход напасть на равного по силам соседа при полной тесноте, в миллионных
     * @param hungerPower      в какой степени теснота входит в шанс: больше — война позже, когда развиваться уже
     *                         некуда
     * @param oddsPower        в какой степени входит отношение сил {@code своя / чужая}: больше — осторожнее
     * @param maxOddsPercent   больше стольких процентов перевес сил шанс не поднимает
     * @param overseasPercent  какой долей шанс считается против того, у кого нет города на материке игрока
     * @param grudgePercent    на сколько процентов шанс выше за каждое очко плохого отношения к цели
     */
    public record Weights(boolean dice, int chancePerMillion, int hungerPower, int oddsPower, int maxOddsPercent,
                          int overseasPercent, int grudgePercent) {

        public static final Weights DEFAULT = new Weights(true, 20_000, 2, 2, 400, 30, 10);

        /** Без кубика и без оглядки на землю: война с любым, на кого есть замысел. */
        public static final Weights NO_DICE = new Weights(false, 0, 0, 0, 100, 100, 0);
    }

    private WarDecision() {
    }

    /**
     * Есть ли у игрока ещё куда расселяться — по той же мерке, по которой его города строят поселенцев
     * ({@link ProductionPlanner}): место под город с оценкой не ниже {@link CitySites.Weights#minScore} не дальше
     * {@link ProductionPlanner.Weights#settleRadius} от своего города и на его материке. Чужие границы мест не
     * дают ({@code CityRules.canFound}); свои и ничьи — дают. Без городов — есть. Кому основывать города нечем —
     * поселенца нет и ни один город его не построит (сценарий «Napoleonic Europe»), — расселяться некуда.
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
     * Отношение сил игрока и цели в процентах: {@code своя / чужая} по {@link MilitaryPower#strength}, не больше
     * {@link Weights#maxOddsPercent}. У цели нет армии — наибольшее.
     */
    static long odds(MilitaryPower power, int player, int target, Weights weights) {
        long theirs = power.strength(target);
        long mine = power.strength(player);
        return theirs <= 0 ? weights.maxOddsPercent()
                : Math.min(weights.maxOddsPercent(), mine * 100 / theirs);
    }

    /**
     * Шанс за ход, в миллионных, что игрок начнёт войну с этой целью; ноль — не может или не станет. Не
     * смотрит на свободную землю и идущие войны — это {@link #rival}.
     *
     * @param hunger теснота игрока ({@link #hunger})
     */
    public static long chance(World world, int player, int target, MilitaryPower power, int hunger,
                              Weights weights) {
        if (!candidate(world, player, target)) {
            return 0;
        }
        double chance = weights.chancePerMillion()
                * StrictMath.pow(hunger / 1000.0, weights.hungerPower())
                * StrictMath.pow(odds(power, player, target, weights) / 100.0, weights.oddsPower());
        int grudge = Math.max(0, -AttitudeRules.attitude(world, player, target));
        chance *= 1 + grudge * weights.grudgePercent() / 100.0;
        if (!neighbours(world, player, target)) {
            chance = chance * weights.overseasPercent() / 100;
        }
        return Math.round(chance);
    }

    /**
     * С кем игрок начнёт войну в этот ход: один бросок кубика на сумму шансов всех целей ({@link #chance}).
     * {@link World#NONE} — ни с кем: кубик не выпал, игрок уже воюет, ему ещё есть куда расселяться
     * ({@link #freeLand}) или он не начинает войн вовсе. Без кубика ({@link Weights#dice}) — {@link WarPlanner#ANY_RIVAL}.
     */
    public static int rival(World world, int player, RandomGenerator random, Weights weights) {
        if (!weights.dice()) {
            return WarPlanner.ANY_RIVAL;
        }
        if (DiplomacyRules.atWar(world, player) || world.cityCountOf(player) == 0 || freeLand(world, player)) {
            return World.NONE;
        }
        MilitaryPower power = new MilitaryPower(world, 100, 100);
        int hunger = hunger(world, player);
        long[] chances = new long[world.playerCount()];
        long total = 0;
        for (int target = 0; target < chances.length; target++) {
            chances[target] = chance(world, player, target, power, hunger, weights);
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

    /** Может ли игрок напасть на цель: живой знакомый соперник, войну пускают правила и не держат сделки. */
    private static boolean candidate(World world, int player, int target) {
        return target != player && target < world.playerCount() && world.playerAlive(target)
                && world.cityCountOf(target) > 0 && DiplomacyRules.hasContact(world, player, target)
                && !world.atWar(player, target)
                && DiplomacyRules.canDeclareWar(world, player, target) == DiplomacyRules.War.OK
                && !DealRules.bound(world, player, target);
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
