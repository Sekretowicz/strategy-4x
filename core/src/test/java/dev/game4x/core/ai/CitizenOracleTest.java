package dev.game4x.core.ai;

import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

class CitizenOracleTest {

    private final AiFixture fixture = new AiFixture();

    /** Округа города из случайного рельефа и ресурсов: каждый раз своя. */
    private World randomCity(SplittableRandom random, int population) {
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            fixture.ground[tile] = random.nextInt(6) == 0 ? AiFixture.TUNDRA : AiFixture.GRASSLAND;
            int roll = random.nextInt(6);
            fixture.relief[tile] = roll == 0 ? AiFixture.HILLS : WorldMap.NONE;
            fixture.cover[tile] = roll == 1 ? AiFixture.FOREST : WorldMap.NONE;
            int resource = random.nextInt(8);
            fixture.resource[tile] = resource == 0 && roll > 1 ? AiFixture.WHEAT
                    : resource == 1 && roll == 0 ? AiFixture.IRON : WorldMap.NONE;
        }
        World world = fixture.world();
        CityFounding.place(world, 0, fixture.at(20, 20), population, "Capital", true);
        return world;
    }

    @Test
    void agreesWithBruteForceOverAllSubsets() {
        SplittableRandom random = new SplittableRandom(7);
        CitizenOracle oracle = new CitizenOracle();
        for (int round = 0; round < 60; round++) {
            World world = randomCity(random, 1 + random.nextInt(6));
            // Расстановка по случайным весам — любая, лишь бы законная.
            CityWorkers.assignWorkers(world, 0, random.nextInt(10), random.nextInt(10), random.nextInt(10));
            oracle.check(world, 0);

            int[] area = new int[CityWorkers.MAX_WORK_AREA];
            int count = CityWorkers.workArea(world, world.cities().tile(0), area);
            int[] food = new int[count];
            int[] value = new int[count];
            int tiles = 0;
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                if (world.cityAt(tile) != World.NONE || world.tileOwner(tile) != 0) {
                    continue;
                }
                food[tiles] = CityYield.food(world, tile) + BuildingRules.tileBonus(world, 0, tile, 0);
                value[tiles] = 3 * CityYield.shields(world, tile) + 2 * CityYield.commerce(world, tile);
                tiles++;
            }
            int workers = CityWorkers.workingCitizens(world, 0);
            int bestValue = Integer.MIN_VALUE;
            int maxFood = Integer.MIN_VALUE;
            for (int mask = 0; mask < 1 << tiles; mask++) {
                if (Integer.bitCount(mask) != workers) {
                    continue;
                }
                int f = 0;
                int v = 0;
                for (int t = 0; t < tiles; t++) {
                    if ((mask >>> t & 1) != 0) {
                        f += food[t];
                        v += value[t];
                    }
                }
                maxFood = Math.max(maxFood, f);
                if (f >= oracle.neededFood()) {
                    bestValue = Math.max(bestValue, v);
                }
            }
            assertThat(oracle.bestValue()).as("round %d", round).isEqualTo(bestValue);
            assertThat(oracle.maxFood()).as("round %d", round).isEqualTo(maxFood);
            assertThat(oracle.loss()).isGreaterThanOrEqualTo(0);
        }
    }

    /**
     * Веса «рост» ставят жителей по взвешенной сумме, в которой щиты и торговля — в тех же долях, что у
     * сверки, а еда весит больше: лучше такой расстановки при той же еде не бывает.
     */
    @Test
    void balancedWeightsAreNeverBeaten() {
        SplittableRandom random = new SplittableRandom(11);
        CitizenOracle oracle = new CitizenOracle();
        for (int round = 0; round < 60; round++) {
            World world = randomCity(random, 1 + random.nextInt(8));
            CityWorkers.assignWorkers(world, 0, YieldWeights.food(YieldWeights.BALANCED),
                    YieldWeights.shields(YieldWeights.BALANCED), YieldWeights.commerce(YieldWeights.BALANCED));
            oracle.check(world, 0);
            assertThat(oracle.loss()).as("round %d", round).isZero();
        }
    }

    @Test
    void seesACityThatStandsStillWhileItCouldGrow() {
        // Тундра кругом, кроме одной клетки луга с пшеницей.
        java.util.Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        fixture.resource[fixture.at(21, 21)] = AiFixture.WHEAT;
        fixture.ground[fixture.at(21, 21)] = AiFixture.GRASSLAND;
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 2, "Capital", true);
        // Оба жителя на тундре: 2 с центра + 1 + 1 - 4 = 0, город стоит.
        CityWorkers.assignWorkers(world, city, 0, 0, 0);
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            if (world.tileWorker(tile) == city) {
                world.setTileWorker(tile, World.NONE);
            }
        }
        world.setTileWorker(fixture.at(22, 20), city);
        world.setTileWorker(fixture.at(18, 20), city);
        assertThat(CityYield.cityFoodSurplus(world, city)).isZero();

        CitizenOracle oracle = new CitizenOracle();
        oracle.check(world, city);

        assertThat(oracle.missedGrowth(world, city)).isTrue();
        assertThat(oracle.maxFood()).isEqualTo(5);

        CitizenPlanner.assign(world, city);
        oracle.check(world, city);
        assertThat(oracle.missedGrowth(world, city)).isFalse();
    }
}
