package dev.game4x.core.ai;

import dev.game4x.core.ai.DealAi.Verdict;
import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.BargainParams;
import dev.game4x.core.data.DataRegistry;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.diplomacy.DiplomacyFixture;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.WarRules;
import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ИИ на столе торга: цены пунктов, ответы, встречные предложения, монополия и цена отношения, мир, обмен
 * технологиями и роскошью между ИИ, предложение человеку.
 */
class DealAiTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    private static long gold(int giver, int amount) {
        return DealRules.item(Kind.GOLD, giver, DealRules.NO_ARG, amount);
    }

    /**
     * Знакомые друг с другом, с посольствами между всеми: переговоры не тратят казну на посольство
     * ({@code DealAi.openEmbassy}), и в тестах торга видна только цена сделок.
     */
    private World acquainted() {
        World world = fixture.acquainted();
        for (int player = 0; player < world.playerCount(); player++) {
            for (int host = 0; host < world.playerCount(); host++) {
                if (player != host) {
                    world.diplomacy().setEmbassy(player, host);
                }
            }
        }
        return world;
    }

    /** Бронзу знает только первый: её цена — 48 колб × 2/3 не знающих = 32 золотых. */
    private World bronzeAtFirst() {
        World world = acquainted();
        world.players().learn(0, DiplomacyFixture.BRONZE);
        return world;
    }

    @Test
    void itemsHaveStubPrices() {
        World world = bronzeAtFirst();

        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 5)))
                .isEqualTo(100);
        assertThat(DealAi.worth(world, 0, 1, gold(1, 70))).isEqualTo(70);
        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0)))
                .isEqualTo(32);
        // Роскошь — по городу получателя; стратегический ресурс без юнита, которому он нужен, не стоит ничего.
        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0)))
                .isEqualTo(30);
        assertThat(DealAi.worth(world, 0, 1, DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.IRON, 0)))
                .isEqualTo(0);
    }

    @Test
    void strategicResourceIsWorthWhatItAddsToTheBestUnit() {
        World world = acquainted();
        long iron = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.IRON, 0);
        assertThat(DealAi.resourceWorth(world, 1, DiplomacyFixture.IRON)).isZero();

        world.players().learn(1, DiplomacyFixture.BRONZE);
        world.players().learn(1, DiplomacyFixture.IRON_WORKING);
        long shields = dev.game4x.core.mechanics.CityYield.cityShields(world, 1);
        // Нападающих без железа нет — прибавка 100%; щиты города за срок сделки в 20 ходов.
        assertThat(DealAi.worth(world, 0, 1, iron)).isEqualTo(shields * 20);
    }

    @Test
    void resourceForAKnownJobIsWorthTheRulePrice() {
        fixture.jobs = List.of(new JobDef(Job.ROAD, 6, null),
                new JobDef(Job.RAILROAD, 6, "bronze_working", List.of("iron")));
        World world = acquainted();
        assertThat(DealAi.resourceWorth(world, 1, DiplomacyFixture.IRON)).isZero();

        world.players().learn(1, DiplomacyFixture.BRONZE);

        assertThat(DealAi.resourceWorth(world, 1, DiplomacyFixture.IRON)).isEqualTo(150);
    }

    /** Вино у первого в двух источниках, столицы связаны дорогой. */
    private World wineAtFirst() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        fixture.resources[fixture.at(8, 10)] = DiplomacyFixture.WINE;
        World world = acquainted();
        for (int x = 10; x <= 28; x += 2) {
            DiplomacyFixture.road(world, fixture.at(x, 8));
        }
        DiplomacyFixture.road(world, fixture.at(8, 10));
        return world;
    }

    @Test
    void aResourceIsPaidPerTurnWhileIncomeAllows() {
        World world = wineAtFirst();
        long wine = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0);
        assertThat(DealRules.canOffer(world, 0, 1, wine)).isEqualTo(Offer.OK);
        long income = dev.game4x.core.mechanics.ResearchRules.income(world, 1);

        long[] deal = DealAi.counter(world, 0, 1, new long[] {wine});

        // Цена 30; за ход — сколько позволяет доход и не больше цены / 20, остальное разово.
        long perTurn = Math.max(0, Math.min(1, income));
        assertThat(deal).contains(wine);
        if (perTurn > 0) {
            assertThat(deal).contains(DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 1));
            assertThat(deal).contains(gold(1, 10));
        } else {
            assertThat(deal).contains(gold(1, 30));
        }
    }

    @Test
    void aTechIsSoldForAResource() {
        fixture.resources[fixture.at(30, 10)] = DiplomacyFixture.WINE;
        fixture.resources[fixture.at(32, 8)] = DiplomacyFixture.WINE;
        World world = bronzeAtFirstAndThird();
        for (int x = 10; x <= 28; x += 2) {
            DiplomacyFixture.road(world, fixture.at(x, 8));
        }
        DiplomacyFixture.road(world, fixture.at(30, 10));
        DiplomacyFixture.road(world, fixture.at(32, 8));
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);
        long wine = DealRules.item(Kind.RESOURCE, 1, DiplomacyFixture.WINE, 0);

        assertThat(DealRules.canOffer(world, 1, 0, wine)).isEqualTo(Offer.OK);
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).containsExactly(tech, wine);
    }

    @Test
    void aLosingDealIsCancelledAfterItsTerm() {
        World world = wineAtFirst();
        long wine = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0);
        long rent = DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 1);
        assertThat(DealRules.sign(world, 0, 1, new long[] {wine, rent})).isEqualTo(Offer.OK);
        world.players().setPlayerHuman(1, true);

        DealAi.negotiate(world, 0);
        assertThat(DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.WINE)).isNotEqualTo(World.NONE);
        for (int turn = 0; turn < 20; turn++) {
            world.advanceTurn();
        }

        // И с человеком так же: вино стоит 30, а 1 золотой за ход — 20; поставщик отменяет сделку без срыва.
        DealAi.negotiate(world, 0);
        assertThat(DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.WINE)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();
    }

    @Test
    void aScenarioAllyGetsTheFloorPrice() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(60, 2, 0, 0));
        World world = bronzeAtFirst();
        DiplomacyRules.allyForever(world, 0, 1);
        AttitudeRules.offend(world, 0, 1, AttitudeParams.Grievance.BROKEN_DEAL);
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(AttitudeRules.level(world, 0, 1)).isEqualTo(AttitudeRules.Level.GRACIOUS);
        assertThat(DealAi.monopoly(world, 0, 1, DiplomacyFixture.BRONZE)).isFalse();
        // Цена 32: нижняя граница 10% — 3,2, до целого — 4; золото по номиналу, надбавки за технологию нет.
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).containsExactly(tech, gold(1, 4));
    }

    @Test
    void aLockedPeaceAloneIsNoAlliance() {
        World world = bronzeAtFirst();
        // Партия без войн (PlaytestSpec.peace): мир зафиксирован, но союза нет — отношение и цена обычные.
        DiplomacyRules.lock(world, 0, 1, false);
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(AttitudeRules.level(world, 0, 1)).isEqualTo(AttitudeRules.Level.CAUTIOUS);
        assertThat(DealAi.givePercent(world, 0, 1)).isEqualTo(100);
        assertThat(DealAi.monopoly(world, 0, 1, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 4)})).isEqualTo(Verdict.NEVER);
    }

    @Test
    void aCommonEnemyMakesSellingCheaperAndLiftsTheMonopoly() {
        World world = bronzeAtFirst();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);
        assertThat(DealAi.rivalryPercent(world, 0, 1)).isEqualTo(100);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 900)})).isEqualTo(Verdict.NEVER);

        world.diplomacy().setWar(0, 2, true);
        world.diplomacy().setWar(1, 2, true);

        // По городу у ИИ и у общего врага: половина цены, монополии нет.
        assertThat(DealAi.rivalryPercent(world, 0, 1)).isEqualTo(50);
        assertThat(DealAi.monopoly(world, 0, 1, DiplomacyFixture.BRONZE)).isFalse();
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 27)})).isEqualTo(Verdict.ACCEPT);
    }

    /** Бронзу знают первый и третий: не монополия, цена — 48 колб × 1/3 не знающих = 16 золотых. */
    private World bronzeAtFirstAndThird() {
        World world = bronzeAtFirst();
        world.players().learn(2, DiplomacyFixture.BRONZE);
        return world;
    }

    @Test
    void verdictFollowsTheRatioOfGettingToGiving() {
        World world = bronzeAtFirstAndThird();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 16)})).isEqualTo(Verdict.ACCEPT);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 12)})).isEqualTo(Verdict.CLOSE);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 10)})).isEqualTo(Verdict.DOUBTFUL);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech, gold(1, 5)})).isEqualTo(Verdict.INSULTED);
        assertThat(DealAi.judge(world, 0, 1, new long[] {tech})).isEqualTo(Verdict.INSULTED);
        // Подарок принимается всегда, город не отдаётся никогда.
        assertThat(DealAi.judge(world, 1, 0, new long[] {tech})).isEqualTo(Verdict.ACCEPT);
        assertThat(DealAi.judge(world, 0, 1, new long[] {DealRules.item(Kind.CITY, 0, 0, 0), gold(1, 900)}))
                .isEqualTo(Verdict.NEVER);
    }

    @Test
    void monopolyGoesOnlyForATech() {
        World world = bronzeAtFirst();
        world.players().learn(1, DiplomacyFixture.MAP_MAKING);
        world.players().learn(1, DiplomacyFixture.PRINTING);
        long bronze = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);
        long map = DealRules.item(Kind.TECH, 1, DiplomacyFixture.MAP_MAKING, 0);

        assertThat(DealAi.monopoly(world, 0, 1, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(DealAi.judge(world, 0, 1, new long[] {bronze, gold(1, 900)})).isEqualTo(Verdict.NEVER);
        assertThat(DealAi.judge(world, 0, 1, new long[] {bronze, map})).isEqualTo(Verdict.ACCEPT);
        // Взамен — самая дешёвая технология, что покрывает бронзу: картография (32) дешевле печати (48).
        assertThat(DealAi.counter(world, 0, 1, new long[] {bronze})).containsExactly(bronze, map);
        // Меняться нечем — монополию не отдают вовсе.
        assertThat(DealAi.counter(world, 0, 2, new long[] {DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0)}))
                .isEmpty();
        // Узнал ещё кто-то — монополии нет.
        world.players().learn(2, DiplomacyFixture.BRONZE);
        assertThat(DealAi.monopoly(world, 0, 1, DiplomacyFixture.BRONZE)).isFalse();
    }

    @Test
    void techForGoldCostsMoreThanTheAiPays() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(60, 0, 0, 0));
        World world = bronzeAtFirstAndThird();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        // Продаёт за 16 / 60% = 27 золотых, а сам за ту же бронзу даёт 16.
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).containsExactly(tech, gold(1, 27));
        assertThat(DealAi.bid(world, 1, 0, new long[] {tech})).containsExactly(tech, gold(1, 16));
    }

    @Test
    void grudgeRaisesThePrice() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(100, 2, 0, 0));
        World world = bronzeAtFirstAndThird();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);
        AttitudeRules.offend(world, 0, 1, AttitudeParams.Grievance.BROKEN_DEAL);

        // Обида в 4 очка — на 8% дороже: 16 × 1,08 = 17,28, до целого — 18 (без обиды — 16).
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).containsExactly(tech, gold(1, 18));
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
        World world = bronzeAtFirstAndThird();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).containsExactly(tech, gold(1, 16));
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech, gold(1, 10)})).containsExactly(tech, gold(1, 16));

        world.players().setPlayerGold(1, 10);
        long[] poor = DealAi.counter(world, 0, 1, new long[] {tech});
        assertThat(poor).containsExactly(tech, gold(1, 9),
                DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 1));
        assertThat(DealAi.judge(world, 0, 1, poor)).isEqualTo(Verdict.ACCEPT);

        world.players().setPlayerGold(1, 0);
        assertThat(DealAi.counter(world, 0, 1, new long[] {tech})).isEmpty();
    }

    @Test
    void bidOffersTheWholeGain() {
        World world = bronzeAtFirstAndThird();
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(DealAi.bid(world, 1, 0, new long[] {tech})).containsExactly(tech, gold(1, 16));
        assertThat(DealAi.bid(world, 0, 1, new long[] {tech})).isEmpty();
    }

    @Test
    void formalWarEndsInPeaceForNothingAfterQuietTurns() {
        fixture.players = 2;
        World world = acquainted();
        DiplomacyRules.declareWar(world, 0, 1);

        // Свежая война миром не кончается, даже формальная.
        for (int turn = 0; turn < 3; turn++) {
            world.advanceTurn();
        }
        DealAi.negotiate(world, 0);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();

        // Общей границы нет, никого не убили, похода нет: через полсотни тихих ходов — мир даром.
        for (int turn = 0; turn < 47; turn++) {
            world.advanceTurn();
        }
        DealAi.negotiate(world, 0);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(world.players().playerGold(0)).isEqualTo(1000);
        assertThat(world.players().playerGold(1)).isEqualTo(1000);
    }

    @Test
    void losingAiPaysForPeace() {
        World world = acquainted();
        for (int i = 0; i < 3; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        }
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        DiplomacyRules.declareWar(world, 0, 1);
        for (int i = 0; i < 8; i++) {
            world.diplomacy().addWarKill(0, 1);
        }
        for (int turn = 0; turn < 50; turn++) {
            world.advanceTurn();
        }
        MilitaryPower power = new MilitaryPower(world, 100, 100);
        assertThat(WarScore.peaceGain(world, 1, 0, power)).isPositive();
        assertThat(WarScore.peaceGain(world, 0, 1, power)).isNegative();

        DealAi.negotiate(world, 0);

        // Проигрывающий платит выигрывающему, сколько тот просит.
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(world.players().playerGold(0)).isGreaterThan(1000);
        assertThat(world.players().playerGold(0) + world.players().playerGold(1)).isEqualTo(2000);
    }

    @Test
    void warWithoutChangeTiresTheWinnerAndACityRestartsTheClock() {
        World world = acquainted();
        for (int i = 0; i < 3; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        }
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        DiplomacyRules.declareWar(world, 0, 1);
        for (int i = 0; i < 8; i++) {
            world.diplomacy().addWarKill(0, 1);
        }
        MilitaryPower power = new MilitaryPower(world, 100, 100);
        long fresh = WarScore.peaceGain(world, 0, 1, power);
        assertThat(fresh).isNegative();

        // Сотня ходов без взятого города: выигрывающий устал и сам хочет мира.
        for (int turn = 0; turn < 100; turn++) {
            world.advanceTurn();
        }
        assertThat(WarRules.stalled(world, 0, 1)).isEqualTo(100);
        assertThat(WarScore.peaceGain(world, 0, 1, power)).isPositive();

        // Взятый город — перемена: часы заново, и выигрывающий снова просит за мир плату.
        world.diplomacy().addWarCapture(0, 1);
        assertThat(WarRules.stalled(world, 1, 0)).isZero();
        assertThat(WarScore.peaceGain(world, 0, 1, power)).isEqualTo(fresh);
    }

    @Test
    void winnerWithoutCitiesStopsAskingAPoorEnemyToPay() {
        World world = acquainted();
        for (int i = 0; i < 6; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        }
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        world.players().setPlayerGold(1, 0);
        DiplomacyRules.declareWar(world, 0, 1);
        // Сильный бьёт юниты бедного, но городов не берёт: на кону много, затишья нет.
        for (int i = 0; i < 30; i++) {
            world.diplomacy().addWarKill(0, 1);
        }
        MilitaryPower power = new MilitaryPower(world, 100, 100);
        assertThat(WarScore.peaceGain(world, 0, 1, power)).isNegative();

        // Перевес городов не приносит: через сотню ходов сильный не ждёт платы, которой у бедного нет, и мир — даром.
        for (int turn = 0; turn < 100; turn++) {
            world.advanceTurn();
        }
        DealAi.negotiate(world, 0);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
    }

    @Test
    void ownLossesMakePeaceDearer() {
        World world = acquainted();
        DiplomacyRules.declareWar(world, 0, 1);
        MilitaryPower power = new MilitaryPower(world, 100, 100);
        long fresh = WarScore.peaceGain(world, 0, 1, power);

        // Равные потери: перевеса нет, но каждой стороне мир дороже — тем больше, чем больше она потеряла.
        for (int i = 0; i < 10; i++) {
            world.diplomacy().addWarKill(0, 1);
            world.diplomacy().addWarKill(1, 0);
        }
        assertThat(WarScore.peaceGain(world, 0, 1, power)).isGreaterThan(fresh);
    }

    @Test
    void losingAiWithoutGoldReturnsACapturedCity() {
        World world = acquainted();
        int taken = dev.game4x.core.mechanics.CityFounding.place(world, 0, fixture.at(12, 8), 8, "Taken", false);
        for (int i = 0; i < 3; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        }
        DiplomacyRules.declareWar(world, 1, 0);
        dev.game4x.core.mechanics.CityTransfer.capture(world, taken, 1);
        for (int i = 0; i < 12; i++) {
            world.diplomacy().addWarKill(0, 1);
        }
        world.players().setPlayerGold(1, 0);
        for (int turn = 0; turn < 5; turn++) {
            world.advanceTurn();
        }

        DealAi.negotiate(world, 0);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(world.cities().owner(world.cityAt(fixture.at(12, 8)))).isZero();
    }

    @Test
    void aiDoesNotDealWithHumansOnItsOwn() {
        World world = fixture.acquainted();
        DiplomacyRules.declareWar(world, 0, 1);
        world.players().setPlayerHuman(1, true);

        DealAi.negotiate(world, 0);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }

    /** Столицы первого и второго связаны дорогой. */
    private World linkedWorld() {
        World world = acquainted();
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
        assertThat(world.players().playerGold(0)).isEqualTo(1000);
    }

    @Test
    void aisSwapTechsAndBuyTheRestForGold() {
        World world = bronzeAtFirst();
        world.players().learn(1, DiplomacyFixture.MAP_MAKING);

        // Бронза за картографию: обе редки одинаково (32 золотых), доплаты нет.
        DealAi.negotiate(world, 0);
        assertThat(world.players().knows(0, DiplomacyFixture.MAP_MAKING)).isTrue();
        assertThat(world.players().knows(1, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(world.players().playerGold(0)).isEqualTo(1000);
        assertThat(world.players().playerGold(1)).isEqualTo(1000);

        // Третьему меняться нечем: обе технологии он покупает у первого, по 48 колб × 1/3 = 16 золотых.
        DealAi.negotiate(world, 2);
        assertThat(world.players().knows(2, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(world.players().knows(2, DiplomacyFixture.MAP_MAKING)).isTrue();
        assertThat(world.players().playerGold(2)).isEqualTo(968);
        assertThat(world.players().playerGold(0)).isEqualTo(1032);
    }

    @Test
    void aisDoNotBuyTechsDearerThanTheyValueThem() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(60, 0, 0, 0));
        World world = bronzeAtFirstAndThird();

        // Продавец хочет 27 золотых за бронзу, которую покупатель ценит в 16: не сладилось.
        DealAi.negotiate(world, 1);
        assertThat(world.players().knows(1, DiplomacyFixture.BRONZE)).isFalse();
        assertThat(world.players().playerGold(1)).isEqualTo(1000);
    }

    @Test
    void aiComesToHumanWithASwap() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(60, 0, 100, 0));
        World world = bronzeAtFirst();
        world.players().setPlayerHuman(1, true);
        long bronze = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);
        long map = DealRules.item(Kind.TECH, 1, DiplomacyFixture.MAP_MAKING, 0);

        // У человека нет ничего, что нужно ИИ, а монополию за золото ИИ не продаёт, — не приходит.
        assertThat(DealAi.proposal(world, 0, 1, new SplittableRandom(1))).isEmpty();

        world.players().learn(1, DiplomacyFixture.MAP_MAKING);
        assertThat(DealAi.proposal(world, 0, 1, new SplittableRandom(1))).containsExactly(map, bronze);
        // Сам с человеком ИИ не меняется.
        DealAi.negotiate(world, 0);
        assertThat(world.players().knows(0, DiplomacyFixture.MAP_MAKING)).isFalse();
    }

    @Test
    void aiDoesNotRepeatAProposalTheHumanLeftUnsigned() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(60, 0, 100, 3));
        World world = bronzeAtFirst();
        world.players().setPlayerHuman(1, true);
        world.players().learn(1, DiplomacyFixture.MAP_MAKING);
        long bronze = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);
        long map = DealRules.item(Kind.TECH, 1, DiplomacyFixture.MAP_MAKING, 0);

        assertThat(DealAi.proposal(world, 0, 1, new SplittableRandom(1))).containsExactly(map, bronze);
        // Человек не подписал: та же сделка — не раньше чем через три хода, а другой у ИИ нет.
        world.advanceTurn();
        world.advanceTurn();
        assertThat(DealAi.proposal(world, 0, 1, new SplittableRandom(1))).isEmpty();
        world.advanceTurn();
        assertThat(DealAi.proposal(world, 0, 1, new SplittableRandom(1))).containsExactly(map, bronze);
    }

    @Test
    void aiSellsAHumanWhatHeNeedsAndTheDiceDecideWhen() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(100, 0, 0, 0));
        World world = bronzeAtFirstAndThird();
        world.players().setPlayerHuman(1, true);
        long bronze = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        assertThat(DealAi.proposal(world, 0, 1, new SplittableRandom(1))).isEmpty();
        assertThat(DealAi.offerTo(world, 0, 1)).containsExactly(bronze, gold(1, 16));
    }

    @Test
    void theDiceDecideWhetherAisTrade() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(100, 0, 0, 0));
        World world = bronzeAtFirstAndThird();

        DealAi.negotiate(world, 1, new SplittableRandom(1));
        assertThat(world.players().knows(1, DiplomacyFixture.BRONZE)).isFalse();

        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withBargain(new BargainParams(100, 0, 100, 0));
        World sure = bronzeAtFirstAndThird();
        DealAi.negotiate(sure, 1, new SplittableRandom(1));
        assertThat(sure.players().knows(1, DiplomacyFixture.BRONZE)).isTrue();
    }

    @Test
    void anyGoodsCanBeSwapped() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        fixture.resources[fixture.at(8, 10)] = DiplomacyFixture.WINE;
        World world = linkedWorld();
        DiplomacyFixture.road(world, fixture.at(8, 10));
        world.players().learn(1, DiplomacyFixture.MAP_MAKING);
        world.players().learn(2, DiplomacyFixture.MAP_MAKING);

        // Роскошь за технологию: картографию просит первый, платит вином, золото не тронуто.
        DealAi.negotiate(world, 0);

        assertThat(world.players().knows(0, DiplomacyFixture.MAP_MAKING)).isTrue();
        assertThat(DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.WINE)).isNotEqualTo(World.NONE);
    }

    @Test
    void standardBargainNumbersLoad() {
        BargainParams standard = BargainParams.standard();
        assertThat(standard.goldPercent()).isBetween(1, 100);
        assertThat(DataRegistry.load(List.of(Path.of("../data"))).bargain()).contains(standard);
    }

    @Test
    void aiOpensEmbassiesWithEveryoneItKnows() {
        World world = fixture.acquainted();
        world.players().setPlayerHuman(1, true);

        DealAi.negotiate(world, 0);

        // И у человека: сделок с ним ИИ сам не ищет, но посольство ему нужно для любого будущего пакта.
        assertThat(DiplomacyRules.embassyBetween(world, 0, 1)).isTrue();
        assertThat(DiplomacyRules.embassyBetween(world, 0, 2)).isTrue();
        assertThat(world.players().playerGold(0)).isEqualTo(1000 - 2 * DiplomacyFixture.DIPLOMACY.embassyCost());
    }

    @Test
    void aiAtWarBuysAnAlly() {
        World world = acquainted();
        // Враг — человек: с ним ИИ сам мира не ищет, и война остаётся.
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 0, 1);

        DealAi.negotiate(world, 0);

        // Силы и размер равны: союз стоит номинал (200) обоим — первому он выгоден на мерку, третьему чужая ссора
        // (с целью не воевал: желание — половина, log₂ ½ — минус мерка). Первый платит золотом, третий вступает.
        assertThat(DealRules.find(world, 0, 2, Kind.ALLIANCE, 1)).isNotEqualTo(World.NONE);
        assertThat(DiplomacyRules.atWar(world, 2, 1)).isTrue();
        assertThat(world.players().playerGold(0)).isEqualTo(800);
        assertThat(world.players().playerGold(2)).isEqualTo(1200);
    }

    @Test
    void allyMakesNoSeparatePeaceWhileTheAllianceRuns() {
        World world = acquainted();
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(DealRules.sign(world, 0, 2, new long[] {DealRules.item(Kind.ALLIANCE, 0, 1, 0)}))
                .isEqualTo(Offer.OK);
        long peace = DealRules.item(Kind.PEACE, 2);

        assertThat(DealAi.judge(world, 2, 1, new long[] {peace, gold(1, 1000)})).isEqualTo(Verdict.NEVER);
        // Союз отслужил срок — мир можно.
        for (int turn = 0; turn < DiplomacyFixture.DIPLOMACY.dealTurns(); turn++) {
            world.advanceTurn();
        }
        assertThat(DealAi.judge(world, 2, 1, new long[] {peace, gold(1, 1000)})).isNotEqualTo(Verdict.NEVER);
    }

    @Test
    void recentPeaceIsNotBrokenForAnAlliance() {
        World world = acquainted();
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 2, 1);
        assertThat(DealRules.sign(world, 2, 1, new long[] {DealRules.item(Kind.PEACE, 2)})).isEqualTo(Offer.OK);
        DiplomacyRules.declareWar(world, 0, 1);

        // Третий только что помирился с целью: союз сорвёт мир в его сроке. Это не запрещено, но стоит сотой доли
        // желания (boundPercent 1), и ещё половину — память о мире после срока (peacePercent 100): log₂ 0,005 — минус
        // 7,6 мерки, больше, чем есть в казне у первого.
        long expected = Math.round(200 * Math.log(0.01 * 0.5) / Math.log(2));
        assertThat(DealAi.allianceGain(world, 2, 0, 1, new MilitaryPower(world, 100, 100))).isEqualTo(expected);
        assertThat(DealAi.judge(world, 2, 0, new long[] {DealRules.item(Kind.ALLIANCE, 0, 1, 0), gold(0, 1000)}))
                .isNotEqualTo(Verdict.ACCEPT);
    }

    @Test
    void peaceSignedThisTurnIsNotBrokenByAnAllianceAtAnyPrice() {
        World world = acquainted();
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 2, 1);
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(DealRules.sign(world, 2, 1, new long[] {DealRules.item(Kind.PEACE, 2)})).isEqualTo(Offer.OK);
        long[] alliance = {DealRules.item(Kind.ALLIANCE, 0, 1, 0), gold(0, 1000)};

        // В тот же ход союз против того, с кем только что помирился, — ни за какие деньги: он сорвал бы мир, не дав
        // ему и хода (standard3 v4, seed 100, ход 280).
        assertThat(DealAi.judge(world, 2, 0, alliance)).isEqualTo(Verdict.NEVER);
        DealAi.negotiate(world, 0);
        assertThat(DiplomacyRules.atWar(world, 2, 1)).isFalse();

        // Ходом позже — уже не запрет, а цена (recentPeaceIsNotBrokenForAnAlliance).
        world.advanceTurn();
        assertThat(DealAi.judge(world, 2, 0, alliance)).isNotEqualTo(Verdict.NEVER);
    }

    @Test
    void aiAtWarDoesNotJoinAnotherOne() {
        fixture.players = 4;
        World world = acquainted();
        world.players().setPlayerHuman(1, true);
        world.players().setPlayerHuman(3, true);
        DiplomacyRules.declareWar(world, 0, 1);
        DiplomacyRules.declareWar(world, 2, 3);
        long alliance = DealRules.item(Kind.ALLIANCE, 0, 1, 0);

        DealAi.negotiate(world, 0);

        assertThat(DealRules.find(world, 0, 2, Kind.ALLIANCE, 1)).isEqualTo(World.NONE);
        assertThat(DealAi.judge(world, 2, 0, new long[] {alliance})).isEqualTo(Verdict.NEVER);
    }

    @Test
    void joiningAgainstTheStrongIsDearAndCallingTheStrongIsWorthMore() {
        World world = acquainted();
        DiplomacyRules.declareWar(world, 0, 1);
        for (int i = 0; i < 4; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        }
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(8, 30));
        MilitaryPower power = new MilitaryPower(world, 100, 100);

        // Третий с первым против цели: 2 против 4 — силы в первой степени, половина; с целью не воевал — половина;
        // цель вдвое сильнее средней державы (4 из 6 на троих) — в квадрате, вчетверо охотнее. Желание — единица:
        // против сильного вступает даром, хотя коалиция слабее.
        assertThat(DealAi.allianceGain(world, 2, 0, 1, power)).isZero();
        assertThat(DealAi.allianceWorth(world, 2, 0, 1, power)).isZero();
        // Первому враг вчетверо сильнее, а союзник прибавит лишь пятую часть войны: 200 × 4 × 2 × 1/5.
        assertThat(DealAi.allianceWorth(world, 0, 2, 1, power)).isEqualTo(320);
        // Обида на цель: две войны — 16 очков, по 10 % желания за очко (×2,6).
        AttitudeRules.offend(world, 2, 1, AttitudeParams.Grievance.WAR);
        AttitudeRules.offend(world, 2, 1, AttitudeParams.Grievance.WAR);
        assertThat(DealAi.allianceGain(world, 2, 0, 1, power))
                .isEqualTo(Math.round(200 * Math.log(2.6) / Math.log(2)));
    }

    @Test
    void aiJoinsForFreeAgainstThoseItHates() {
        World world = acquainted();
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 0, 1);
        // Третий зол на цель: та воевала с ним (16 очков обиды — ×2,6 желания против половины за чужую ссору).
        AttitudeRules.offend(world, 2, 1, AttitudeParams.Grievance.WAR);
        AttitudeRules.offend(world, 2, 1, AttitudeParams.Grievance.WAR);

        DealAi.negotiate(world, 0);

        assertThat(DealRules.find(world, 0, 2, Kind.ALLIANCE, 1)).isNotEqualTo(World.NONE);
        assertThat(DiplomacyRules.atWar(world, 2, 1)).isTrue();
        assertThat(world.players().playerGold(0)).isEqualTo(1000);
        assertThat(world.players().playerGold(2)).isEqualTo(1000);
    }

    @Test
    void aiTakesATechnologyForJoiningTheWar() {
        World world = acquainted();
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 0, 1);
        // Бронзу знают первый и враг (48 колб × 1/3 не знающих = 16): её третий берёт, остаток — золотом.
        world.players().learn(0, DiplomacyFixture.BRONZE);
        world.players().learn(1, DiplomacyFixture.BRONZE);

        DealAi.negotiate(world, 0);

        assertThat(DealRules.find(world, 0, 2, Kind.ALLIANCE, 1)).isNotEqualTo(World.NONE);
        assertThat(world.players().knows(2, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(world.players().playerGold(2)).isEqualTo(1000 + 200 - 16);
    }

    @Test
    void monopolyIsNotAskedForAnAllianceButGoldIs() {
        World world = acquainted();
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 0, 1);
        // Бронзу знает только первый: монополию он за союз не отдаст — третий берёт всё золотом.
        world.players().learn(0, DiplomacyFixture.BRONZE);

        DealAi.negotiate(world, 0);

        assertThat(DealRules.find(world, 0, 2, Kind.ALLIANCE, 1)).isNotEqualTo(World.NONE);
        assertThat(world.players().knows(2, DiplomacyFixture.BRONZE)).isFalse();
        assertThat(world.players().playerGold(2)).isEqualTo(1200);
    }

    @Test
    void aiWithLandToSettleAsksMoreForAnAlliance() {
        // Заготовка ИИ: поселенец строится, вокруг — пустой луг.
        AiFixture land = new AiFixture();
        land.civs = List.of(AiFixture.civ("first"), AiFixture.civ("second"), AiFixture.civ("third"));
        land.diplomacy = DiplomacyFixture.DIPLOMACY;
        World world = land.world();
        int[][] spots = {{10, 10}, {40, 10}, {10, 40}};
        for (int player = 0; player < 3; player++) {
            dev.game4x.core.mechanics.CityFounding.place(world, player, land.at(spots[player][0], spots[player][1]), 3,
                    "City" + player, true);
            world.players().setPlayerGold(player, 1000);
            for (int other = 0; other < player; other++) {
                world.diplomacy().setContact(player, other);
                world.diplomacy().setEmbassy(player, other);
            }
        }
        DiplomacyRules.declareWar(world, 0, 1);
        long alliance = DealRules.item(Kind.ALLIANCE, 0, 1, 0);

        // Свободная земля не запрещает союз, но снижает желание: 1 / (1 + 3 × места / города), и чужая ссора — половина.
        assertThat(WarDecision.freeLand(world, 2)).isTrue();
        int sites = WarDecision.freeSites(world, 2, WarDecision.Weights.DEFAULT.landSitesPerCity());
        double willing = 0.5 / (1 + 3.0 * sites);
        assertThat(DealAi.allianceGain(world, 2, 0, 1, new MilitaryPower(world, 100, 100)))
                .isEqualTo(Math.round(200 * Math.log(willing) / Math.log(2)));
        assertThat(DealAi.judge(world, 2, 0, new long[] {alliance, gold(0, 1000)})).isNotEqualTo(Verdict.ACCEPT);
        // Тот, кто уже воюет с целью, расселению не помеха: союз ему выгоден.
        assertThat(DealAi.judge(world, 0, 2, new long[] {alliance})).isEqualTo(Verdict.ACCEPT);
    }

    @Test
    void aiTakesASurplusLuxuryForJoiningTheWar() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        fixture.resources[fixture.at(8, 10)] = DiplomacyFixture.WINE;
        World world = acquainted();
        // Столицы первого и третьего связаны дорогой; вино у первого — в двух источниках.
        for (int y = 10; y <= 28; y += 2) {
            DiplomacyFixture.road(world, fixture.at(8, y));
        }
        DiplomacyFixture.road(world, fixture.at(10, 8));
        world.players().setPlayerHuman(1, true);
        DiplomacyRules.declareWar(world, 0, 1);

        DealAi.negotiate(world, 0);

        // Технологии взамен нет: вино (город × 30 = 30) и остаток золотом.
        assertThat(DealRules.find(world, 0, 2, Kind.ALLIANCE, 1)).isNotEqualTo(World.NONE);
        assertThat(DealRules.find(world, 0, 2, Kind.RESOURCE, DiplomacyFixture.WINE)).isNotEqualTo(World.NONE);
        assertThat(world.players().playerGold(2)).isEqualTo(1000 + 200 - 30);
    }
}
