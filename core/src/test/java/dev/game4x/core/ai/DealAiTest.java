package dev.game4x.core.ai;

import dev.game4x.core.ai.DealAi.Verdict;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DiplomacyFixture;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.TradeRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** ИИ на столе торга: цены пунктов, ответы, встречные предложения, мир и обмен роскошью между ИИ. */
class DealAiTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    private static long gold(int giver, int amount) {
        return DealRules.item(Kind.GOLD, giver, DealRules.NO_ARG, amount);
    }

    /** Бронзу знает только первый: её цена — 48 колб × 2/3 не знающих = 32 золотых. */
    private World bronzeAtFirst() {
        World world = fixture.acquainted();
        world.learn(0, DiplomacyFixture.BRONZE);
        return world;
    }

    @Test
    void itemsHaveStubPrices() {
        World world = bronzeAtFirst();

        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.PEACE, 1))).isEqualTo(100);
        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 5)))
                .isEqualTo(100);
        assertThat(DealAi.worth(world, 0, 1, gold(1, 70))).isEqualTo(70);
        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0)))
                .isEqualTo(32);
        // Роскошь — по городу получателя, стратегический ресурс — постоянная цена.
        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0)))
                .isEqualTo(30);
        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.IRON, 0)))
                .isEqualTo(150);
    }

    @Test
    void verdictFollowsTheRatioOfGettingToGiving() {
        World world = bronzeAtFirst();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 32)})).isEqualTo(Verdict.ACCEPT);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 25)})).isEqualTo(Verdict.CLOSE);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 20)})).isEqualTo(Verdict.DOUBTFUL);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 5)})).isEqualTo(Verdict.INSULTED);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech})).isEqualTo(Verdict.INSULTED);
        // Подарок принимается всегда, город не отдаётся никогда.
        assertThat(DealAi.judge(world, 1, 0, new long[] {tech})).isEqualTo(Verdict.ACCEPT);
        assertThat(DealAi.judge(world, 0, 1, new long[] {DealRules.item(Kind.CITY, 0, 0, 0), gold(1, 900)}))
                .isEqualTo(Verdict.NEVER);
    }

    @Test
    void aiNeverGivesItsLastSource() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        World world = linkedWorld();
        long wine = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0);

        assertThat(DealAi.judge(world, 0, 1, new long[] {wine, gold(1, 500)})).isEqualTo(Verdict.NEVER);
        assertThat(DealAi.counter(world, 0, 1, new long[] {wine})).isEmpty();
    }

    @Test
    void counterAsksForGoldThenGoldPerTurn() {
        World world = bronzeAtFirst();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).containsExactly(tech, gold(1, 32));
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech, gold(1, 20)})).containsExactly(tech, gold(1, 32));

        world.setPlayerGold(1, 10);
        long[] poor = DealAi.counter(world, 0, 1, new long[] {tech});
        assertThat(poor).containsExactly(tech, gold(1, 8),
                DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 2));
        assertThat(DealAi.judge(world, 0, 1, poor)).isEqualTo(Verdict.ACCEPT);

        world.setPlayerGold(1, 1);
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).isEmpty();
    }

    @Test
    void bidOffersTheWholeGain() {
        World world = bronzeAtFirst();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(DealAi.bid(world, 1, 0, new long[] {tech})).containsExactly(tech, gold(1, 32));
        assertThat(DealAi.bid(world, 0, 1, new long[] {tech})).isEmpty();
    }

    @Test
    void strongerAiSellsPeaceToWeaker() {
        World world = fixture.acquainted();
        for (int i = 0; i < 3; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        }
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        DiplomacyRules.declareWar(world, 0, 1);

        DealAi.negotiate(world, 0);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(world.playerGold(0)).isEqualTo(1100);
        assertThat(world.playerGold(1)).isEqualTo(900);
    }

    @Test
    void aiDoesNotDealWithHumansOnItsOwn() {
        World world = fixture.acquainted();
        DiplomacyRules.declareWar(world, 0, 1);
        world.setPlayerHuman(1, true);

        DealAi.negotiate(world, 0);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }

    /** Столицы первого и второго связаны дорогой. */
    private World linkedWorld() {
        World world = fixture.acquainted();
        for (int x = 10; x <= 28; x += 2) {
            DiplomacyFixture.road(world, fixture.at(x, 8));
        }
        return world;
    }

    @Test
    void aisSwapSurplusLuxuries() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        fixture.resources[fixture.at(8, 10)] = DiplomacyFixture.WINE;
        fixture.resources[fixture.at(28, 8)] = DiplomacyFixture.FURS;
        fixture.resources[fixture.at(30, 10)] = DiplomacyFixture.FURS;
        World world = linkedWorld();
        DiplomacyFixture.road(world, fixture.at(8, 10));
        DiplomacyFixture.road(world, fixture.at(30, 10));
        int first = DiplomacyRules.capital(world, 0);
        int second = DiplomacyRules.capital(world, 1);
        assertThat(TradeRules.luxuries(world, first)).isEqualTo(1);

        DealAi.negotiate(world, 0);

        assertThat(TradeRules.luxuries(world, first)).isEqualTo(2);
        assertThat(TradeRules.luxuries(world, second)).isEqualTo(2);
        assertThat(TradeRules.sources(world, first, DiplomacyFixture.WINE)).isEqualTo(1);
        assertThat(DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.FURS)).isNotEqualTo(World.NONE);
        // Повторно меняться нечем: последних источников ИИ не отдаёт.
        DealAi.negotiate(world, 1);
        assertThat(TradeRules.sources(world, first, DiplomacyFixture.WINE)).isEqualTo(1);
        assertThat(world.playerGold(0)).isEqualTo(1000);
    }

    @Test
    void aisSwapTechsAndBuyTheRestForGold() {
        World world = bronzeAtFirst();
        world.learn(1, DiplomacyFixture.MAP_MAKING);

        // Сами по себе ИИ технологиями не меняются: обмен выключен.
        DealAi.negotiate(world, 0);
        assertThat(world.knows(0, DiplomacyFixture.MAP_MAKING)).isFalse();

        // Бронза за картографию: обе редки одинаково (32 золотых), доплаты нет.
        DealAi.tradeTechs(world, 0, 1);
        assertThat(world.knows(0, DiplomacyFixture.MAP_MAKING)).isTrue();
        assertThat(world.knows(1, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(world.playerGold(0)).isEqualTo(1000);
        assertThat(world.playerGold(1)).isEqualTo(1000);

        // Третьему меняться нечем: обе технологии он покупает у первого, по 48 колб × 1/3 = 16 золотых.
        DealAi.tradeTechs(world, 2, 0);
        assertThat(world.knows(2, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(world.knows(2, DiplomacyFixture.MAP_MAKING)).isTrue();
        assertThat(world.playerGold(2)).isEqualTo(968);
        assertThat(world.playerGold(0)).isEqualTo(1032);
    }
}
