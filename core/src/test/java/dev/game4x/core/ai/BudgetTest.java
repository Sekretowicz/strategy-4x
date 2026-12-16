package dev.game4x.core.ai;

import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Доли торговли ИИ ({@link AiPlayer#budget}): наука без минуса в казне, развлечения вместо развлекателей. */
class BudgetTest {

    final AiFixture fixture = new AiFixture();

    /** Город на лугу посреди воды: каждая клетка округи даёт торговлю. */
    private World world(int population) {
        Arrays.fill(fixture.ground, AiFixture.COAST);
        fixture.ground[fixture.at(20, 20)] = AiFixture.GRASSLAND;
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), population, "Capital", true);
        CityWorkers.assignWorkers(world, city);
        return world;
    }

    @Test
    void scienceIsTheHighestRateWithoutDeficit() {
        fixture.buildings = AiFixture.BUILDINGS;
        World world = world(6);
        world.addBuilding(0, AiFixture.TEMPLE);
        world.addBuilding(0, AiFixture.FACTORY);
        world.players().setPlayerGold(0, 1_000_000);

        AiPlayer.budget(world, 0);

        // Казна полна, но в минус наука её не ведёт: на шаг больше — и содержание построек не покрыто.
        int rate = world.players().playerScienceRate(0);
        assertThat(ResearchRules.income(world, 0)).isNotNegative();
        assertThat(rate).isLessThan(100).isPositive();
        ResearchRules.setScienceRate(world, 0, rate + ResearchRules.RATE_STEP);
        assertThat(ResearchRules.income(world, 0)).isNegative();
    }

    @Test
    void withoutUpkeepAllCommerceGoesToScience() {
        World world = world(6);
        world.players().setPlayerGold(0, 0);
        AiPlayer.budget(world, 0);
        assertThat(world.players().playerScienceRate(0)).isEqualTo(100);
    }

    @Test
    void lastTurnOfResearchTakesOnlyWhatItNeeds() {
        fixture.techs = List.of(new TechDef("pottery", "Pottery", 20, 0, List.of(), false));
        World world = world(6);
        ResearchRules.setResearch(world, 0, 0);
        world.players().setPlayerBeakers(0, ResearchRules.cost(world, 0) - 1);
        world.players().setPlayerResearchTurns(0, world.rules().maxResearchTurns() - 2);

        AiPlayer.budget(world, 0);

        // Колбы почти набраны: технология выйдет в этот ход и при малой доле, остальное — в казну.
        int rate = world.players().playerScienceRate(0);
        assertThat(rate).isLessThan(100);
        assertThat(ResearchRules.turnsLeft(world, 0, 0)).isEqualTo(1);
        if (rate > 0) {
            ResearchRules.setScienceRate(world, 0, rate - ResearchRules.RATE_STEP);
            assertThat(ResearchRules.turnsLeft(world, 0, 0)).isGreaterThan(1);
        }
    }

    @Test
    void luxuryReplacesEntertainersWhenCheaper() {
        // Довольны двое: город в четыре жителя без развлечений держал бы развлекателя, а с ним терял бы клетку.
        fixture.mood = new MoodParams(2, 0, 2, 0);
        World world = world(4);

        AiPlayer.budget(world, 0);
        CitizenPlanner.assign(world, 0);

        assertThat(world.players().playerLuxuryRate(0)).isPositive();
        assertThat(MoodRules.disorder(world, 0)).isFalse();
        assertThat(MoodRules.entertainers(MoodRules.mood(world, 0))).isZero();
        assertThat(world.players().playerScienceRate(0) + world.players().playerLuxuryRate(0)).isLessThanOrEqualTo(100);
    }

    @Test
    void noLuxuryWithoutUnrestAndHumanRatesAreUntouched() {
        World world = world(4);
        ResearchRules.setLuxuryRate(world, 0, 20);
        AiPlayer.budget(world, 0);
        assertThat(world.players().playerLuxuryRate(0)).isZero();
        assertThat(world.players().playerScienceRate(0)).isEqualTo(100);

        World human = world(4);
        human.players().setPlayerHuman(0, true);
        ResearchRules.setScienceRate(human, 0, 30);
        ResearchRules.setLuxuryRate(human, 0, 20);
        AiPlayer.budget(human, 0);
        assertThat(human.players().playerScienceRate(0)).isEqualTo(30);
        assertThat(human.players().playerLuxuryRate(0)).isEqualTo(20);
    }
}
