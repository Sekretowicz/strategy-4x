package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyFixture;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Национальность жителей: захваченный город хранит жителей прежнего владельца. */
class CitizenNationalityTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void citizensAreBornWithTheOwnersNationality() {
        World world = fixture.world();
        int city = CityRules.place(world, 1, fixture.at(12, 12), 3, "Home", true);

        assertThat(world.cityNationals(city, 1)).isEqualTo(3);
        assertThat(world.cityNationals(city, 0)).isZero();

        world.setCityPopulation(city, 5);

        assertThat(world.cityNationals(city, 1)).isEqualTo(5);
    }

    @Test
    void captureKeepsNationalityAndNewCitizensBelongToTheConqueror() {
        World world = fixture.world();
        int city = CityRules.place(world, 1, fixture.at(12, 12), 3, "Taken", true);

        CityRules.capture(world, city, 0);

        assertThat(world.cityOwner(city)).isZero();
        assertThat(world.cityNationals(city, 1)).isEqualTo(3);
        assertThat(world.cityNationals(city, 0)).isZero();

        world.setCityPopulation(city, 5);

        assertThat(world.cityNationals(city, 1)).isEqualTo(3);
        assertThat(world.cityNationals(city, 0)).isEqualTo(2);

        // Убывают сперва чужие.
        world.setCityPopulation(city, 3);

        assertThat(world.cityNationals(city, 1)).isEqualTo(1);
        assertThat(world.cityNationals(city, 0)).isEqualTo(2);

        world.setCityPopulation(city, 1);

        assertThat(world.cityNationals(city, 1)).isZero();
        assertThat(world.cityNationals(city, 0)).isEqualTo(1);
    }

    @Test
    void snapshotNamesTheNationOfEveryFace() {
        World world = fixture.world();
        int city = CityRules.place(world, 1, fixture.at(12, 12), 2, "Taken", true);
        CityRules.capture(world, city, 0);
        world.setCityPopulation(city, 5);

        MapSnapshot map = MapSnapshot.of(world);

        assertThat(map.cityNationals(city, 1)).isEqualTo(2);
        int foreign = 0;
        for (int citizen = 0; citizen < map.cityPopulation(city); citizen++) {
            foreign += map.citizenNation(city, citizen) == 1 ? 1 : 0;
            assertThat(map.citizenNation(city, citizen)).isIn(0, 1);
        }
        assertThat(foreign).isEqualTo(2);
    }
}
