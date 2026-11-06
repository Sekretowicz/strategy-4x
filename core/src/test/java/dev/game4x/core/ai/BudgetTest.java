package dev.game4x.core.ai;

import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Доля науки ИИ от казны ({@link AiPlayer#budget}). */
class BudgetTest {

    final AiFixture fixture = new AiFixture();

    private World world() {
        World world = fixture.world();
        int city = CityRules.found(world, 0, fixture.at(20, 20), "Capital");
        world.setCityPopulation(city, 6);
        CityRules.assignWorkers(world, city);
        return world;
    }

    @Test
    void emptyTreasuryKeepsTheDefaultRate() {
        World world = world();
        world.setPlayerGold(0, 0);
        AiPlayer.budget(world, 0);
        assertThat(world.playerScienceRate(0)).isEqualTo(world.rules().scienceRatePercent());
    }

    @Test
    void fullerTreasuryGivesMoreToScienceSmoothly() {
        World world = world();
        int[] rates = new int[4];
        int[] gold = {100, 1000, 10_000, 1_000_000};
        for (int i = 0; i < gold.length; i++) {
            world.setPlayerGold(0, gold[i]);
            AiPlayer.budget(world, 0);
            rates[i] = world.playerScienceRate(0);
        }
        assertThat(rates).isSorted();
        assertThat(rates[0]).isGreaterThanOrEqualTo(world.rules().scienceRatePercent());
        assertThat(rates[3]).isEqualTo(100).isGreaterThan(rates[1]);
        assertThat(rates[3] % ResearchRules.RATE_STEP).isZero();
    }

    @Test
    void luxuryStaysAndHumanRateIsUntouched() {
        World world = world();
        world.setPlayerGold(0, 1_000_000);
        ResearchRules.setLuxuryRate(world, 0, 20);
        AiPlayer.budget(world, 0);
        assertThat(world.playerLuxuryRate(0)).isEqualTo(20);
        assertThat(world.playerScienceRate(0)).isEqualTo(80);

        World human = world();
        human.setPlayerHuman(0, true);
        human.setPlayerGold(0, 1_000_000);
        ResearchRules.setScienceRate(human, 0, 30);
        AiPlayer.budget(human, 0);
        assertThat(human.playerScienceRate(0)).isEqualTo(30);
    }
}
