package dev.game4x.core.diplomacy;

import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Ресурсы в сделках: торговый путь между столицами, обмен источниками, обрыв сделки и эмбарго. */
class ResourceDealTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    /** Столицы первого (8,8) и второго (30,8) связаны дорогой; у первого вино у столицы. */
    private World linked() {
        fixture.resources[fixture.at(10, 8)] = DiplomacyFixture.WINE;
        World world = fixture.acquainted();
        for (int x = 10; x <= 28; x += 2) {
            DiplomacyFixture.road(world, fixture.at(x, 8));
        }
        return world;
    }

    private static int capital(World world, int player) {
        return DiplomacyRules.capital(world, player);
    }

    @Test
    void roadThroughBothLandsAndNeutralLinksCapitals() {
        World world = linked();

        assertThat(TradeRules.linked(world, 0, 1)).isTrue();
        assertThat(TradeRules.linked(world, 1, 0)).isTrue();
        assertThat(TradeRules.linked(world, 0, 2)).isFalse();
        // Столица связана сама с собой; это же видно в снимке.
        assertThat(TradeRules.connected(world, capital(world, 0))).isTrue();
        assertThat(dev.game4x.core.view.MapSnapshot.of(world).cities().cityConnected(capital(world, 0))).isTrue();
        assertThat(dev.game4x.core.view.MapSnapshot.of(world).cities().cityContinent(capital(world, 0)))
                .isEqualTo(world.continentOf(world.cities().tile(capital(world, 0))));

        // Город третьего игрока на дороге: через его землю путь не идёт.
        CityFounding.place(world, 2, fixture.at(20, 10), 1, "Toll", false);
        assertThat(world.tileOwner(fixture.at(20, 8))).isEqualTo(2);
        assertThat(TradeRules.linked(world, 0, 1)).isFalse();
    }

    @Test
    void warCutsTheRoute() {
        World world = linked();
        DiplomacyRules.declareWar(world, 0, 1);

        assertThat(TradeRules.linked(world, 0, 1)).isFalse();
    }

    @Test
    void givenLuxuryMovesFromGiverToTaker() {
        World world = linked();
        assertThat(TradeRules.luxuries(world, capital(world, 0))).isEqualTo(1);
        assertThat(TradeRules.exportable(world, 0, DiplomacyFixture.WINE)).isEqualTo(1);
        long wine = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0);

        assertThat(DealRules.canOffer(world, 1, 0, DealRules.item(Kind.RESOURCE, 1, DiplomacyFixture.WINE, 0)))
                .isEqualTo(Offer.NOT_OWNED);
        assertThat(DealRules.canOffer(world, 0, 1, DealRules.item(Kind.RESOURCE, 0, 99, 0)))
                .isEqualTo(Offer.BAD_ITEM);
        assertThat(DealRules.sign(world, 0, 1, new long[] {wine})).isEqualTo(Offer.OK);

        assertThat(TradeRules.has(world, capital(world, 1), DiplomacyFixture.WINE)).isTrue();
        assertThat(TradeRules.sources(world, capital(world, 1), DiplomacyFixture.WINE)).isEqualTo(1);
        assertThat(TradeRules.luxuries(world, capital(world, 1))).isEqualTo(1);
        // Отдавший остался без вина: последний источник человек отдать может.
        assertThat(TradeRules.has(world, capital(world, 0), DiplomacyFixture.WINE)).isFalse();
        assertThat(TradeRules.luxuries(world, capital(world, 0))).isZero();
        assertThat(TradeRules.exportable(world, 0, DiplomacyFixture.WINE)).isZero();
        // Полученное дальше не отдаётся, а отданное второй раз — нечем.
        assertThat(DealRules.canOffer(world, 1, 2, DealRules.item(Kind.RESOURCE, 1, DiplomacyFixture.WINE, 0)))
                .isEqualTo(Offer.NOT_OWNED);
        assertThat(DealRules.canOffer(world, 0, 2, wine)).isEqualTo(Offer.NOT_OWNED);

        DealRules.endTurn(world);
        assertThat(DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.WINE)).isNotEqualTo(World.NONE);
    }

    @Test
    void resourceOfferNeedsRouteAndAbsentResource() {
        World world = linked();
        long wine = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0);
        assertThat(DealRules.canOffer(world, 0, 2, wine)).isEqualTo(Offer.NO_ROUTE);

        // У второго своё вино: покупать незачем.
        int own = fixture.at(30, 10);
        fixture.resources[own] = DiplomacyFixture.WINE;
        World withWine = linked();
        assertThat(withWine.tileOwner(own)).isEqualTo(1);
        DiplomacyFixture.road(withWine, own);
        assertThat(DealRules.canOffer(withWine, 0, 1, wine)).isEqualTo(Offer.ALREADY);
    }

    @Test
    void brokenRoadEndsTheDealAtTheEndOfTurn() {
        World world = linked();
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0)});
        int deal = DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.WINE);

        world.setTileImprovements(fixture.at(20, 8), 0);
        DealRules.endTurn(world);

        assertThat(world.diplomacy().dealExists(deal)).isFalse();
        assertThat(world.diplomacy().brokeDeal(0, 1)).isFalse();
        assertThat(TradeRules.has(world, capital(world, 0), DiplomacyFixture.WINE)).isTrue();
        assertThat(TradeRules.has(world, capital(world, 1), DiplomacyFixture.WINE)).isFalse();
    }

    @Test
    void lostSourceEndsTheDeal() {
        World world = linked();
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0)});
        int deal = DealRules.find(world, 0, 1, Kind.RESOURCE, DiplomacyFixture.WINE);

        // Дорога к вину разорена: источник выпал из сети столицы.
        world.setTileImprovements(fixture.at(10, 8), 0);
        DealRules.endTurn(world);

        assertThat(world.diplomacy().dealExists(deal)).isFalse();
    }

    @Test
    void embargoStopsResourceTradeWithTheTarget() {
        World world = linked();
        world.players().learn(0, DiplomacyFixture.NATIONALISM);
        world.players().learn(1, DiplomacyFixture.NATIONALISM);
        // Третий — сосед первого по дороге, ему вино уже идёт.
        int toll = fixture.at(8, 30);
        for (int y = 10; y <= 28; y += 2) {
            DiplomacyFixture.road(world, fixture.at(8, y));
        }
        assertThat(world.cities().tile(capital(world, 2))).isEqualTo(toll);
        long wine = DealRules.item(Kind.RESOURCE, 0, DiplomacyFixture.WINE, 0);
        assertThat(DealRules.sign(world, 0, 2, new long[] {wine})).isEqualTo(Offer.OK);
        long embargo = DealRules.item(Kind.EMBARGO, 1, 2, 0);

        assertThat(DealRules.canOffer(world, 1, 0, embargo)).isEqualTo(Offer.NO_EMBASSY);
        world.diplomacy().setEmbassy(0, 1);
        assertThat(DealRules.canOffer(world, 1, 0, DealRules.item(Kind.EMBARGO, 1, 0, 0)))
                .isEqualTo(Offer.BAD_TARGET);
        assertThat(DealRules.sign(world, 1, 0, new long[] {embargo})).isEqualTo(Offer.OK);

        // Сделка с вином отменена первым до срока — это срыв.
        assertThat(DealRules.find(world, 0, 2, Kind.RESOURCE, DiplomacyFixture.WINE)).isEqualTo(World.NONE);
        assertThat(world.diplomacy().brokeDeal(0, 2)).isTrue();
        assertThat(DealRules.embargoed(world, 0, 2)).isTrue();
        assertThat(DealRules.canOffer(world, 0, 2, wine)).isEqualTo(Offer.EMBARGO);
        assertThat(DealRules.canOffer(world, 2, 1, DealRules.item(Kind.GOLD, 2, DealRules.NO_ARG, 5)))
                .isEqualTo(Offer.OK);
        assertThat(DealRules.canOffer(world, 1, 0, embargo)).isEqualTo(Offer.ALREADY);
    }
}
