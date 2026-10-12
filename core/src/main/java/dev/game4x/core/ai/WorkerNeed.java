package dev.game4x.core.ai;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

/**
 * Сколько рабочих держать игроку и опасно ли им ходить за границы. Рабочий стоит жителя, а убитого
 * варварами ИИ возмещал без конца, — поэтому их число считается от того, сколько земли у городов есть что
 * улучшать, а не «по одному на город».
 *
 * <p>Каждому городу — по {@link Weights#perCity} рабочего на {@link Weights#citizensPerWorker} жителей, но не
 * меньше одного и не больше {@link Weights#maxPerCity}: маленький город делает только самое нужное в
 * округе. Пока на материках игрока много ничьей земли, жители нужнее поселенцам — рабочих меньше
 * ({@link Weights#expansionPercent}); при многих варварах рабочие гибнут — их тоже меньше
 * ({@link Weights#dangerPercent}). Совсем без рабочих игрок не остаётся: хотя бы один на
 * {@link Weights#citiesPerMinimum} городов.
 *
 * <p>«Много варваров» — на материках игрока их сухопутных юнитов не меньше {@link Weights#barbariansPerCity} на
 * его город (в процентах). Тогда рабочие не выходят за свои границы ({@link WorkerPlanner}).
 */
public final class WorkerNeed {

    /**
     * Числа.
     *
     * @param citizensPerWorker  на столько жителей города — один рабочий
     * @param maxPerCity         больше стольких рабочих на город не бывает
     * @param freeLandPercent    ничьей земли на материках игрока не меньше такой доли — время расселяться
     * @param expansionPercent   во время расселения рабочих держится столько процентов от нужного
     * @param barbariansPerCity  варваров на материках игрока на каждый его город, в процентах, при которых их «много»
     * @param dangerPercent      при многих варварах рабочих держится столько процентов от нужного
     * @param citiesPerMinimum   хотя бы один рабочий на столько городов
     * @param dangerRadius       рабочий не берётся за клетку, до которой враждебному бойцу столько шагов или меньше
     */
    public record Weights(int citizensPerWorker, int maxPerCity, int freeLandPercent, int expansionPercent,
                          int barbariansPerCity, int dangerPercent, int citiesPerMinimum, int dangerRadius) {

        public static final Weights DEFAULT = new Weights(4, 3, 40, 60, 50, 50, 3, 2);
    }

    private WorkerNeed() {
    }

    /** Сколько рабочих игроку держать сейчас. */
    public static int wanted(World world, int player, Weights weights) {
        int cities = 0;
        int base = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player) {
                cities++;
                base += Math.min(weights.maxPerCity(),
                        1 + (world.cityPopulation(city) - 1) / Math.max(1, weights.citizensPerWorker()));
            }
        }
        if (cities == 0) {
            return 0;
        }
        long wanted = base * 100L;
        if (freeLandPercent(world, player) >= weights.freeLandPercent()) {
            wanted = wanted * weights.expansionPercent() / 100;
        }
        if (barbariansMany(world, player, weights)) {
            wanted = wanted * weights.dangerPercent() / 100;
        }
        int minimum = Math.max(1, (cities + weights.citiesPerMinimum() - 1) / weights.citiesPerMinimum());
        return (int) Math.max(minimum, (wanted + 50) / 100);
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

    /** Доля ничьей суши на материках, где у игрока есть города, в процентах. */
    static int freeLandPercent(World world, int player) {
        long[] home = continents(world, player);
        GridTopology grid = world.map().grid();
        int land = 0;
        int free = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (!world.map().isWater(tile) && onContinent(world, home, tile)) {
                land++;
                free += world.tileOwner(tile) == World.NONE ? 1 : 0;
            }
        }
        return land == 0 ? 0 : free * 100 / land;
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
