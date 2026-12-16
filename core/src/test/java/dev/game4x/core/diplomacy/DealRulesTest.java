package dev.game4x.core.diplomacy;

import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.world.WorldEvents;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Сделки: пункты, подписание, разовые пункты, золото за ход, отмена и срыв. */
class DealRulesTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void itemPacksAllFields() {
        long item = DealRules.item(Kind.TECH, 2, 5, 0);
        assertThat(DealRules.kind(item)).isEqualTo(Kind.TECH);
        assertThat(DealRules.giver(item)).isEqualTo(2);
        assertThat(DealRules.arg(item)).isEqualTo(5);
        assertThat(DealRules.amount(item)).isZero();

        long gold = DealRules.item(Kind.GOLD, 1, DealRules.NO_ARG, 1_000_000);
        assertThat(DealRules.arg(gold)).isEqualTo(DealRules.NO_ARG);
        assertThat(DealRules.amount(gold)).isEqualTo(1_000_000);
        assertThat(DealRules.giver(gold)).isEqualTo(1);
    }

    @Test
    void goldAndTechChangeHandsAtSigning() {
        World world = fixture.acquainted();
        world.players().learn(0, DiplomacyFixture.BRONZE);
        world.players().setPlayerResearch(1, DiplomacyFixture.BRONZE);
        long[] deal = {DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0),
                DealRules.item(Kind.GOLD, 1, DealRules.NO_ARG, 300)};

        long[][] heard = new long[1][];
        world.setEvents(new WorldEvents() {
            @Override
            public void dealSigned(int first, int second, long[] items) {
                heard[0] = items;
            }
        });

        assertThat(DealRules.sign(world, 0, 1, deal)).isEqualTo(Offer.OK);

        // Подписанную сделку слышит слушатель мира (запись партии).
        assertThat(heard[0]).containsExactly(deal);
        assertThat(world.players().knows(1, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(world.players().playerResearch(1)).isEqualTo(World.NONE);
        assertThat(world.players().playerGold(0)).isEqualTo(1300);
        assertThat(world.players().playerGold(1)).isEqualTo(700);
        // Разовые пункты не хранятся.
        assertThat(world.diplomacy().dealSlots()).isZero();
    }

    @Test
    void nobodyTradesWithTheDefeated() {
        World world = fixture.acquainted();
        long gift = DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 1);
        assertThat(DealRules.canOffer(world, 0, 1, gift)).isEqualTo(Offer.OK);

        world.victory().setPlayerDefeated(1);

        assertThat(DealRules.canOffer(world, 0, 1, gift)).isEqualTo(Offer.NO_PLAYER);
        assertThat(DealRules.canOffer(world, 1, 0, DealRules.item(Kind.GOLD, 1, DealRules.NO_ARG, 1)))
                .isEqualTo(Offer.NO_PLAYER);
    }

    @Test
    void offersAreRefusedWithReason() {
        World world = fixture.acquainted();
        world.players().learn(0, DiplomacyFixture.IRON_WORKING);

        assertThat(DealRules.canOffer(world, 0, 0, DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 1)))
                .isEqualTo(Offer.SELF);
        assertThat(DealRules.canOffer(world, 0, world.barbarianPlayer(), DealRules.item(Kind.GOLD, 0,
                DealRules.NO_ARG, 1))).isEqualTo(Offer.NO_PLAYER);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.GOLD, 1, DealRules.NO_ARG, 1)))
                .isEqualTo(Offer.BAD_ITEM);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 0)))
                .isEqualTo(Offer.BAD_ITEM);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 5000)))
                .isEqualTo(Offer.NO_GOLD);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.TECH, 0, DiplomacyFixture.MAP_MAKING, 0)))
                .isEqualTo(Offer.NOT_OWNED);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.TECH, 0, DiplomacyFixture.WRITING, 0)))
                .isEqualTo(Offer.ALREADY);
        // Железу нужна бронза, которой у второго нет.
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.TECH, 0, DiplomacyFixture.IRON_WORKING, 0)))
                .isEqualTo(Offer.CANNOT_LEARN);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.WORLD_MAP, 0)))
                .isEqualTo(Offer.UNSUPPORTED);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.TERRITORY_MAP, 0)))
                .isEqualTo(Offer.UNSUPPORTED);
        // Столицу не отдают, чужой город — тем более; прочий город — только при мире (см. WarRulesTest).
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.CITY, 0, 0, 0)))
                .isEqualTo(Offer.CAPITAL);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.CITY, 0, 1, 0)))
                .isEqualTo(Offer.NOT_OWNED);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.PEACE, 0)))
                .isEqualTo(Offer.NOT_AT_WAR);

        World strangers = fixture.world();
        CityFounding.place(strangers, 0, fixture.at(8, 8), 1, "A", true);
        CityFounding.place(strangers, 1, fixture.at(30, 30), 1, "B", true);
        strangers.players().setPlayerGold(0, 10);
        assertThat(DealRules.canOffer(strangers, 0, 1, DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 1)))
                .isEqualTo(Offer.NO_CONTACT);
    }

    @Test
    void atWarOnlyPeaceWithOneTimeItemsCanBeSigned() {
        World world = fixture.acquainted();
        world.players().learn(0, DiplomacyFixture.BRONZE);
        DiplomacyRules.declareWar(world, 0, 1);
        long tech = DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0);

        // В войну — мир и плата за него (золото, и за ход тоже, технологии, ресурсы, города); соглашения — нет.
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.ROP, 0))).isEqualTo(Offer.AT_WAR);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 5)))
                .isEqualTo(Offer.OK);
        assertThat(DealRules.canSign(world, 0, 1, new long[] {tech})).isEqualTo(Offer.AT_WAR);

        assertThat(DealRules.sign(world, 1, 0, new long[] {DealRules.item(Kind.PEACE, 1), tech}))
                .isEqualTo(Offer.OK);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        assertThat(world.players().knows(1, DiplomacyFixture.BRONZE)).isTrue();
        int deal = DealRules.find(world, 0, 1, Kind.PEACE, DealRules.NO_ARG);
        assertThat(deal).isNotEqualTo(World.NONE);
        assertThat(DealRules.turnsLeft(world, deal)).isEqualTo(20);
    }

    @Test
    void signingChecksTheWholeDeal() {
        World world = fixture.acquainted();
        long gold = DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 600);

        assertThat(DealRules.canSign(world, 0, 1, new long[0])).isEqualTo(Offer.EMPTY);
        assertThat(DealRules.canSign(world, 0, 1, new long[] {gold, gold})).isEqualTo(Offer.DUPLICATE);
        // Каждый пункт по отдельности по карману, вместе — нет.
        assertThat(DealRules.canSign(world, 0, 1, new long[] {gold,
                DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 600)})).isEqualTo(Offer.NO_GOLD);
        assertThat(DealRules.canSign(world, 0, 1, new long[] {DealRules.item(Kind.GOLD, 2, DealRules.NO_ARG, 1)}))
                .isEqualTo(Offer.BAD_ITEM);
        assertThat(DealRules.sign(world, 0, 1, new long[] {gold, gold})).isEqualTo(Offer.DUPLICATE);
        assertThat(world.players().playerGold(0)).isEqualTo(1000);
    }

    @Test
    void goldPerTurnIsPaidUntilThePayerRunsOut() {
        World world = fixture.acquainted();
        world.players().setPlayerGold(0, 25);
        world.players().setPlayerGold(1, 0);

        assertThat(DealRules.sign(world, 0, 1,
                new long[] {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 10)})).isEqualTo(Offer.OK);
        int deal = DealRules.find(world, 0, 1, Kind.GOLD_PER_TURN, DealRules.NO_ARG);

        DealRules.endTurn(world);
        DealRules.endTurn(world);
        assertThat(world.players().playerGold(0)).isEqualTo(5);
        assertThat(world.players().playerGold(1)).isEqualTo(20);
        assertThat(world.diplomacy().dealExists(deal)).isTrue();

        DealRules.endTurn(world);

        assertThat(world.diplomacy().dealExists(deal)).isFalse();
        assertThat(world.players().playerGold(0)).isEqualTo(5);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();
    }

    @Test
    void cancellingEarlyBreaksTheDealLateCancellingDoesNot() {
        World world = fixture.acquainted();
        long[] items = {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)};
        DealRules.sign(world, 0, 1, items);
        int early = DealRules.find(world, 0, 1, Kind.GOLD_PER_TURN, DealRules.NO_ARG);

        assertThat(DealRules.cancel(world, early, 2)).isEqualTo(DealRules.Cancel.NOT_PARTY);
        assertThat(DealRules.cancel(world, early, 1)).isEqualTo(DealRules.Cancel.OK);
        assertThat(world.diplomacy().brokeDeal(1, 0)).isTrue();
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();
        assertThat(DealRules.cancel(world, early, 1)).isEqualTo(DealRules.Cancel.NO_DEAL);

        DealRules.sign(world, 0, 2, items);
        int late = DealRules.find(world, 0, 2, Kind.GOLD_PER_TURN, DealRules.NO_ARG);
        // Номер отменённой сделки переиспользуется.
        assertThat(late).isEqualTo(early);
        for (int turn = 0; turn < 20; turn++) {
            world.advanceTurn();
        }
        assertThat(DealRules.turnsLeft(world, late)).isZero();
        assertThat(DealRules.cancel(world, late, 0)).isEqualTo(DealRules.Cancel.OK);
        assertThat(world.diplomacy().brokeDeal(0, 2)).isFalse();
    }

    @Test
    void endedDealsAreReportedWithWhoBrokeThem() {
        World world = fixture.acquainted();
        java.util.List<String> ended = new java.util.ArrayList<>();
        world.setEvents(new dev.game4x.core.world.WorldEvents() {
            @Override
            public void dealEnded(int first, int second, int by, boolean broken) {
                ended.add(first + "-" + second + " by " + by + (broken ? " broken" : ""));
            }
        });
        long[] items = {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)};
        DealRules.sign(world, 0, 1, items);
        DealRules.cancel(world, DealRules.find(world, 0, 1, Kind.GOLD_PER_TURN, DealRules.NO_ARG), 1);
        DealRules.sign(world, 0, 2, items);
        for (int turn = 0; turn < 20; turn++) {
            world.advanceTurn();
        }
        DealRules.cancel(world, DealRules.find(world, 0, 2, Kind.GOLD_PER_TURN, DealRules.NO_ARG), 0);

        assertThat(ended).containsExactly("0-1 by 1 broken", "0-2 by 0");
    }

    /** Конец хода для сделок {@code turns} раз подряд. */
    private static void turns(World world, int turns) {
        for (int turn = 0; turn < turns; turn++) {
            DealRules.endTurn(world);
            world.advanceTurn();
        }
    }

    @Test
    void aDealGivenEachTurnByOneSideEndsAfterItsTerm() {
        World world = fixture.acquainted();
        world.players().learn(1, DiplomacyFixture.BRONZE);
        long[] items = {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 5),
                DealRules.item(Kind.TECH, 1, DiplomacyFixture.BRONZE, 0)};
        assertThat(DealRules.sign(world, 0, 1, items)).isEqualTo(Offer.OK);
        int gold = world.players().playerGold(1);

        turns(world, 21);

        // Ровно 20 выплат, и сделки нет; никто её не срывал.
        assertThat(world.players().playerGold(1)).isEqualTo(gold + 100);
        assertThat(DealRules.find(world, 0, 1, Kind.GOLD_PER_TURN, DealRules.NO_ARG)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();
    }

    @Test
    void aDealGivenEachTurnByBothSidesOutlivesItsTerm() {
        World world = fixture.acquainted();
        long[] items = {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 5),
                DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 1)};
        assertThat(DealRules.sign(world, 0, 1, items)).isEqualTo(Offer.OK);

        turns(world, 25);

        assertThat(DealRules.find(world, 0, 1, Kind.GOLD_PER_TURN, DealRules.NO_ARG)).isNotEqualTo(World.NONE);
    }

    @Test
    void peaceOutlivesItsTribute() {
        World world = fixture.acquainted();
        DiplomacyRules.declareWar(world, 0, 1);
        long[] items = {DealRules.item(Kind.PEACE, 0), DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 5)};
        assertThat(DealRules.sign(world, 0, 1, items)).isEqualTo(Offer.OK);

        turns(world, 21);

        assertThat(DealRules.find(world, 0, 1, Kind.PEACE, DealRules.NO_ARG)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().atWar(0, 1)).isFalse();
    }

    @Test
    void citiesAreTradedOnlyInAPeaceTreaty() {
        World world = fixture.acquainted();
        int city = CityFounding.place(world, 0, fixture.at(12, 8), 1, "Town", false);
        long item = DealRules.item(Kind.CITY, 0, city, 0);

        assertThat(DealRules.canOffer(world, 0, 1, item)).isEqualTo(Offer.NOT_AT_WAR);

        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(DealRules.canOffer(world, 0, 1, item)).isEqualTo(Offer.OK);
        assertThat(DealRules.canSign(world, 0, 1, new long[] {item})).isEqualTo(Offer.AT_WAR);
    }

    @Test
    void warEndsAllDealsOfThePair() {
        World world = fixture.acquainted();
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 1)});
        DealRules.sign(world, 0, 2, new long[] {DealRules.item(Kind.GOLD_PER_TURN, 2, DealRules.NO_ARG, 1)});

        DiplomacyRules.declareWar(world, 0, 1);

        assertThat(DealRules.find(world, 0, 1, Kind.GOLD_PER_TURN, DealRules.NO_ARG)).isEqualTo(World.NONE);
        assertThat(DealRules.find(world, 0, 2, Kind.GOLD_PER_TURN, DealRules.NO_ARG)).isNotEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(0, 1)).isTrue();
    }

    @Test
    void contactNeedsEmbassyAndTechOnBothSides() {
        World world = fixture.acquainted();
        long contact = DealRules.item(Kind.CONTACT, 0, 2, 0);
        // Второй и третий не знакомы.
        World partial = fixture.world();
        CityFounding.place(partial, 0, fixture.at(8, 8), 1, "A", true);
        CityFounding.place(partial, 1, fixture.at(30, 8), 1, "B", true);
        CityFounding.place(partial, 2, fixture.at(8, 30), 1, "C", true);
        partial.diplomacy().setContact(0, 1);
        partial.diplomacy().setContact(0, 2);

        assertThat(DealRules.canOffer(world, 0, 1, contact)).isEqualTo(Offer.ALREADY);
        assertThat(DealRules.canOffer(partial, 0, 1, contact)).isEqualTo(Offer.NO_TECH);
        partial.players().learn(0, DiplomacyFixture.PRINTING);
        partial.players().learn(1, DiplomacyFixture.PRINTING);
        assertThat(DealRules.canOffer(partial, 0, 1, contact)).isEqualTo(Offer.NO_EMBASSY);
        partial.diplomacy().setEmbassy(1, 0);
        assertThat(DealRules.canOffer(partial, 0, 1, DealRules.item(Kind.CONTACT, 0, 1, 0)))
                .isEqualTo(Offer.BAD_TARGET);
        assertThat(DealRules.canOffer(partial, 1, 0, DealRules.item(Kind.CONTACT, 1, 2, 0)))
                .isEqualTo(Offer.BAD_TARGET);

        assertThat(DealRules.sign(partial, 0, 1, new long[] {contact})).isEqualTo(Offer.OK);

        assertThat(DiplomacyRules.hasContact(partial, 1, 2)).isTrue();
        assertThat(partial.diplomacy().dealSlots()).isZero();
    }

    @Test
    void workerMovesToTheNewOwnersCapital() {
        World world = fixture.acquainted();
        int worker = world.addUnit(DiplomacyFixture.WORKER, 0, fixture.at(8, 8));
        int warrior = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));

        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.WORKER, 0, warrior, 0)))
                .isEqualTo(Offer.NOT_OWNED);
        assertThat(DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.WORKER, 0, worker, 0)}))
                .isEqualTo(Offer.OK);

        assertThat(world.units().owner(worker)).isEqualTo(1);
        assertThat(world.units().tile(worker)).isEqualTo(fixture.at(30, 8));
        assertThat(world.units().moves(worker)).isZero();
    }

    @Test
    void workerIsTradedOnlyFromTheCapital() {
        World world = fixture.acquainted();
        int away = world.addUnit(DiplomacyFixture.WORKER, 0, fixture.at(12, 10));

        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.WORKER, 0, away, 0)))
                .isEqualTo(Offer.NOT_IN_CAPITAL);
        assertThat(DealRules.offerable(world, 0, 1)).doesNotContain(DealRules.item(Kind.WORKER, 0, away, 0));
    }

    @Test
    void offerableListsWhatCanBeGiven() {
        World world = fixture.acquainted();
        world.players().learn(0, DiplomacyFixture.BRONZE);
        world.players().learn(0, DiplomacyFixture.IRON_WORKING);
        int worker = world.addUnit(DiplomacyFixture.WORKER, 0, fixture.at(8, 8));

        long[] items = DealRules.offerable(world, 0, 1);

        assertThat(items).contains(DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 1000),
                DealRules.item(Kind.TECH, 0, DiplomacyFixture.BRONZE, 0),
                DealRules.item(Kind.WORKER, 0, worker, 0));
        // Железо второму не изучить без бронзы, письменность он знает, мира не нужно.
        assertThat(items).doesNotContain(DealRules.item(Kind.TECH, 0, DiplomacyFixture.IRON_WORKING, 0),
                DealRules.item(Kind.TECH, 0, DiplomacyFixture.WRITING, 0), DealRules.item(Kind.PEACE, 0));
        for (long item : items) {
            assertThat(DealRules.canOffer(world, 0, 1, item)).isEqualTo(Offer.OK);
        }
    }

    @Test
    void endOfTurnPaysDealsAndMeetsPlayers() {
        World world = fixture.acquainted();
        world.players().setPlayerGold(1, 0);
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 7)});

        UnitRules.endTurn(world);

        assertThat(world.players().playerGold(1)).isGreaterThanOrEqualTo(7);
    }
}
