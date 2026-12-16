package dev.game4x.core.ai;

import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Поселенцы за море ({@link Colonists}): свой остров занят — поселенец плывёт на соседний материк; корабля нет —
 * порт строит транспорт; места нет нигде — поселенец вливается в город.
 */
class ColonistsTest {

    final AiFixture fixture = new AiFixture();
    final int port;

    ColonistsTest() {
        // Поселенец Civ3 вливается в город (метка joins_city), как и в conquests.biq.
        java.util.List<dev.game4x.core.data.UnitDef> units = new java.util.ArrayList<>(SeaCampaignTest.UNITS);
        units.set(AiFixture.SETTLER, new dev.game4x.core.data.UnitDef("settler", 30, 0, 0, 1, 3,
                java.util.Set.of(UnitTags.TAG_BUILDABLE, UnitTags.TAG_FOUNDS_CITY, UnitTags.TAG_JOINS_CITY),
                java.util.List.of(), java.util.List.of(), 2));
        fixture.units = java.util.List.copyOf(units);
        Arrays.fill(fixture.ground, AiFixture.COAST);
        port = fixture.at(12, 10);
    }

    /** Свой островок у порта — западная половина клетки вокруг него, весь в округе города, и, если {@code land}, материк на востоке. */
    World world(boolean land) {
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            int x = fixture.grid.x(tile);
            int y = fixture.grid.y(tile);
            boolean island = fixture.grid.distance(tile, port) <= 1 && x <= fixture.grid.x(port);
            boolean east = land && x >= 30 && x <= 44 && y >= 2 && y <= 20;
            fixture.ground[tile] = island || east ? AiFixture.GRASSLAND : AiFixture.COAST;
        }
        World world = fixture.world();
        CityFounding.place(world, 0, port, 3, null, true);
        UnitOrders.fortify(world, world.addUnit(AiFixture.SPEARMAN, 0, port));
        UnitOrders.fortify(world, world.addUnit(AiFixture.SPEARMAN, 0, port));
        return world;
    }

    private int citiesOn(World world, int player, int continent) {
        int count = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            count += world.cities().owner(city) == player && world.continentOf(world.cities().tile(city)) == continent ? 1 : 0;
        }
        return count;
    }

    @Test
    void settlerWithoutRoomAtHomeSailsAndFoundsOverseas() {
        World world = world(true);
        int settler = world.addUnit(AiFixture.SETTLER, 0, port);
        world.addUnit(SeaCampaignTest.GALLEY, 0, port);
        int continent = world.continentOf(fixture.at(36, 10));
        assertThat(new CitySites(world, 0).best(settler, new Reach(fixture.grid))).isEqualTo(GridTopology.NO_TILE);

        fixture.play(world, 12);

        assertThat(citiesOn(world, 0, continent)).isPositive();
    }

    @Test
    void portWithWaitingSettlerBuildsTransport() {
        World world = world(true);
        int settler = world.addUnit(AiFixture.SETTLER, 0, port);
        UnitOrders.sentry(world, settler);
        CitySites sites = new CitySites(world, 0);
        assertThat(Colonists.waiting(world, 0, port, sites)).isEqualTo(1);

        long[] transport = new long[SeaCampaignTest.UNITS.size()];
        ProductionPlanner.choose(world, world.cityAt(port), sites, ProductionPlanner.Weights.DEFAULT.forces(world),
                ProductionPlanner.Weights.DEFAULT, MilitaryDemand.NONE, (building, index, turns, terms, score) -> {
                    if (!building) {
                        transport[index] = terms[ProductionPlanner.Term.TRANSPORT.ordinal()];
                    }
                });
        assertThat(transport[SeaCampaignTest.CARAVEL]).isPositive();
        assertThat(transport[SeaCampaignTest.TRIREME]).isZero();

        // Корабль в порту есть — строить больше не для кого.
        world.addUnit(SeaCampaignTest.CARAVEL, 0, port);
        assertThat(Colonists.waiting(world, 0, port, new CitySites(world, 0))).isZero();
    }

    @Test
    void settlerWithNowhereToGoJoinsTheCityAfterWaiting() {
        World world = world(false);
        int city = world.cityAt(port);
        world.addUnit(AiFixture.SETTLER, 0, port);
        int[] joined = new int[1];
        MilitaryTrace trace = new MilitaryTrace() {
            @Override
            public void settlerJoined(int player, int into) {
                assertThat(into).isEqualTo(city);
                joined[0]++;
            }
        };

        fixture.play(world, Colonists.Weights.DEFAULT.patience() - 1, null, trace);
        assertThat(joined[0]).isZero();
        fixture.play(world, 3, null, trace);

        int settlers = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            settlers += world.units().exists(unit) && world.units().type(unit) == AiFixture.SETTLER ? 1 : 0;
        }
        assertThat(settlers).isZero();
        assertThat(joined[0]).isEqualTo(1);
    }

    @Test
    void colonizingShipIsNotFreeForCampaigns() {
        World world = world(true);
        int settler = world.addUnit(AiFixture.SETTLER, 0, port);
        int galley = world.addUnit(SeaCampaignTest.GALLEY, 0, port);
        UnitOrders.sentry(world, settler);
        Colonists.play(world, 0, new CitySites(world, 0), new dev.game4x.core.path.Pathfinder(fixture.grid),
                new dev.game4x.core.path.Pathfinder(fixture.grid).newScratch(), MilitaryTrace.NONE);

        assertThat(world.units().order(galley)).isEqualTo(UnitOrder.COLONIZE.ordinal());
        assertThat(world.units().carrier(settler)).isEqualTo(galley);
        assertThat(Forces.free(world, 0, galley)).isFalse();
        assertThat(world.continentOf(world.units().goal(galley))).isEqualTo(world.continentOf(fixture.at(36, 10)));
    }

    @Test
    void enemyFleetAtWarKeepsSettlersAshore() {
        World world = world(true);
        for (int i = 0; i < 6; i++) {
            world.addUnit(SeaCampaignTest.TRIREME, 1, fixture.at(20, 30));
        }
        CitySites calm = new CitySites(world, 0);
        calm.seaSafety(Colonists.safety(world, 0, ProductionPlanner.Weights.DEFAULT.forces(world)));
        assertThat(calm.overseas(port, 3, GridTopology.NO_TILE)).isNotEqualTo(GridTopology.NO_TILE);

        world.diplomacy().setWar(0, 1, true);
        int safety = Colonists.safety(world, 0, ProductionPlanner.Weights.DEFAULT.forces(world));
        assertThat(safety).isLessThan(50);
        CitySites war = new CitySites(world, 0);
        war.seaSafety(safety);
        assertThat(war.overseas(port, 3, GridTopology.NO_TILE)).isEqualTo(GridTopology.NO_TILE);
    }

    @Test
    void shipLeftAtSeaWithSettlerFindsItAPlace() {
        World world = world(true);
        int water = fixture.at(20, 10);
        int galley = world.addUnit(SeaCampaignTest.GALLEY, 0, water);
        int settler = world.addUnit(AiFixture.SETTLER, 0, water);
        world.units().setCarrier(settler, galley);

        fixture.play(world, 10);

        assertThat(citiesOn(world, 0, world.continentOf(fixture.at(36, 10)))).isPositive();
    }

    @Test
    void siteWithForeignUnitOnItIsNotTaken() {
        World world = world(true);
        CitySites sites = new CitySites(world, 0);
        int site = sites.overseas(port, 3, GridTopology.NO_TILE);
        world.addUnit(AiFixture.WORKER, 1, site);

        int other = new CitySites(world, 0).overseas(port, 3, GridTopology.NO_TILE);
        assertThat(other).isNotEqualTo(site).isNotEqualTo(GridTopology.NO_TILE);
        assertThat(Colonists.occupied(world, 0, site)).isTrue();
    }
}
