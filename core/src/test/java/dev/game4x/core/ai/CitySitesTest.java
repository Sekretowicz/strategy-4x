package dev.game4x.core.ai;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CitySitesTest {

    private final AiFixture fixture = new AiFixture();

    @Test
    void riverMakesSiteBetter() {
        fixture.river(40, 40);
        World world = fixture.world();
        CitySites sites = new CitySites(world, 0);

        assertThat(sites.score(fixture.at(40, 40))).isGreaterThan(sites.score(fixture.at(20, 20)));
    }

    @Test
    void resourcesMakeSiteBetter() {
        fixture.resource[fixture.at(42, 40)] = AiFixture.WHEAT;
        fixture.resource[fixture.at(38, 40)] = AiFixture.IRON;
        World world = fixture.world();
        CitySites sites = new CitySites(world, 0);
        int plain = sites.score(fixture.at(20, 20));

        assertThat(sites.score(fixture.at(40, 40))).isGreaterThan(plain);
        // Только один из ресурсов в округе — всё ещё лучше пустого места, но хуже обоих.
        assertThat(sites.score(fixture.at(44, 40))).isBetween(plain + 1, sites.score(fixture.at(40, 40)) - 1);
    }

    @Test
    void siteUnderAForeignUnitIsNotNear() {
        World world = fixture.world();
        CitySites sites = new CitySites(world, 0);
        int site = fixture.at(20, 20);
        assertThat(sites.anyNear(site, 0)).isTrue();

        // Чужой юнит на месте: поселенцу туда не встать, и городу незачем строить поселенца ради него
        // (standard3 v4, seed 53: немецкий поселенец в границах Египта, 310 египетских поселенцев влились обратно).
        world.addUnit(AiFixture.SETTLER, 1, site);
        assertThat(new CitySites(world, 0).anyNear(site, 0)).isFalse();
        assertThat(new CitySites(world, 1).anyNear(site, 0)).isTrue();
    }

    @Test
    void riverMultipliesScore() {
        fixture.river(40, 40);
        World world = fixture.world();
        CitySites sites = new CitySites(world, 0);

        // Река прибавляет торговлю клеткам вдоль неё, так что выходит не меньше множителя.
        assertThat(sites.score(fixture.at(40, 40)))
                .isGreaterThanOrEqualTo(sites.score(fixture.at(20, 20)) * 160 / 100);
    }

    @Test
    void seafarersValueCoastMore() {
        for (int x = 0; x < 60; x += 2) {
            // Большое море, а не озеро: полоса воды вдоль края карты.
            fixture.ground[fixture.at(x, 58)] = AiFixture.COAST;
        }
        fixture.civs = List.of(AiFixture.civ("first"), new CivDef("sailors", "Sailors", "Sailor", "Leader",
                Set.of(CivDef.SEAFARING), List.of(), List.of()));
        World world = fixture.world();
        int coast = fixture.at(30, 56);
        int inland = fixture.at(30, 30);

        CitySites landsmen = new CitySites(world, 0);
        CitySites sailors = new CitySites(world, 1);

        assertThat(landsmen.score(coast)).isNotEqualTo(CitySites.NO_SITE);
        assertThat(sailors.score(inland)).isEqualTo(landsmen.score(inland));
        assertThat(sailors.score(coast)).isGreaterThan(landsmen.score(coast));
    }

    @Test
    void riverMouthBeatsRiverInland() {
        // Море вдоль края карты; река течёт к нему: устье и та же река в глубине суши.
        for (int y = 0; y < 60; y++) {
            for (int x = 50 + (y & 1); x < 60; x += 2) {
                fixture.ground[fixture.at(x, y)] = AiFixture.COAST;
            }
        }
        for (int x = 38; x <= 48; x++) {
            fixture.river(x, 68 - x);
        }
        World world = fixture.world();
        CitySites sites = new CitySites(world, 0);
        int mouth = fixture.at(48, 20);
        int inland = fixture.at(40, 28);

        assertThat(world.map().rivers().borders(mouth)).isTrue();
        assertThat(world.map().rivers().borders(inland)).isTrue();
        assertThat(sites.score(mouth)).isGreaterThan(sites.score(inland));
    }

    @Test
    void rareResourceIsWorthMore() {
        // Железо одно на всю карту, пшеницы много.
        fixture.resource[fixture.at(42, 40)] = AiFixture.IRON;
        fixture.resource[fixture.at(12, 40)] = AiFixture.WHEAT;
        for (int x = 2; x < 20; x += 2) {
            fixture.resource[fixture.at(x, 4)] = AiFixture.WHEAT;
        }
        World world = fixture.world();
        CitySites sites = new CitySites(world, 0);
        int plain = sites.score(fixture.at(28, 28));

        // Пшеница даёт две еды (8 в весах), железо один щит (3): сверх урожая железо дороже.
        assertThat(sites.score(fixture.at(40, 40)) - plain - 3).isGreaterThan(sites.score(fixture.at(10, 40)) - plain - 8);
    }

    @Test
    void sharedTilesAreWorthNothing() {
        World world = fixture.world();
        CitySites free = new CitySites(world, 0);
        int alone = free.score(fixture.at(26, 20));
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        CitySites sites = new CitySites(world, 0);

        // В трёх шагах от столицы часть округи уже её; в пяти округи не пересекаются.
        assertThat(sites.score(fixture.at(26, 20))).isLessThan(alone);
        assertThat(sites.score(fixture.at(30, 20))).isEqualTo(free.score(fixture.at(30, 20)));
    }

    @Test
    void waterAndCrowdedPlacesAreNoSites() {
        fixture.ground[fixture.at(30, 30)] = AiFixture.COAST;
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        CitySites sites = new CitySites(world, 0);

        assertThat(sites.score(fixture.at(30, 30))).isEqualTo(CitySites.NO_SITE);
        assertThat(sites.score(fixture.at(21, 21))).isEqualTo(CitySites.NO_SITE);
    }

    @Test
    void sharedLandIsWorthLess() {
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        CitySites sites = new CitySites(world, 0);

        // В двух шагах почти вся округа уже у столицы; в четырёх — своя.
        assertThat(sites.score(fixture.at(24, 20))).isLessThan(sites.score(fixture.at(28, 20)));
    }

    @Test
    void poorLandIsNotWorthCity() {
        Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        World world = fixture.world();
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));

        assertThat(new CitySites(world, 0).best(settler, new Reach(fixture.grid))).isEqualTo(GridTopology.NO_TILE);
    }

    @Test
    void playerWhoLostEveryCitySettlesEvenPoorLand() {
        Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        World world = fixture.world();
        world.players().countCityFounded(0);
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));

        assertThat(new CitySites(world, 0).best(settler, new Reach(fixture.grid))).isNotEqualTo(GridTopology.NO_TILE);
    }

    @Test
    void firstSettlerFoundsWhereItStandsOnEvenLand() {
        World world = fixture.world();
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));

        assertThat(new CitySites(world, 0).best(settler, new Reach(fixture.grid))).isEqualTo(fixture.at(20, 20));
    }

    @Test
    void secondSettlerWalksToRiver() {
        // Река в нескольких шагах от столицы: три клетки подряд вдоль неё.
        fixture.river(28, 20);
        fixture.river(29, 21);
        fixture.river(30, 22);
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));

        int site = new CitySites(world, 0).best(settler, new Reach(fixture.grid));

        assertThat(site).isNotEqualTo(GridTopology.NO_TILE);
        assertThat(world.map().rivers().borders(site)).isTrue();

        fixture.play(world, 12);

        assertThat(world.cityCountOf(0)).isEqualTo(2);
        assertThat(world.cities().tile(1)).isEqualTo(site);
    }

    @Test
    void twoSettlersDoNotShareSite() {
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));
        for (int guard = 0; guard < 3; guard++) {
            world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        }

        fixture.play(world, 12);

        assertThat(world.cityCountOf(0)).isEqualTo(3);
        int distance = world.map().grid().distance(world.cities().tile(1), world.cities().tile(2));
        assertThat(distance).isGreaterThanOrEqualTo(3);
    }

    @Test
    void sameWorldGivesSameChoice() {
        fixture.river(28, 20);
        fixture.resource[fixture.at(14, 20)] = AiFixture.WHEAT;
        World first = fixture.world();
        World second = fixture.world();
        int settler = first.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));
        second.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));

        assertThat(new CitySites(first, 0).best(settler, new Reach(fixture.grid)))
                .isEqualTo(new CitySites(second, 0).best(settler, new Reach(fixture.grid)));
    }

    @Test
    void goalOfSettlerIsClosedUnlessUnreserved() {
        World world = fixture.world();
        CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));
        int goal = fixture.at(28, 20);
        world.units().setOrder(settler, UnitOrder.GO_TO.ordinal(), goal, 0);

        assertThat(new CitySites(world, 0).score(goal)).isEqualTo(CitySites.NO_SITE);
        assertThat(CitySites.unreserved(world, 0).score(goal)).isGreaterThan(0);
    }
}
