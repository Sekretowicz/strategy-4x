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
        int city = CityFounding.place(world, 1, fixture.at(12, 12), 3, "Home", true);

        assertThat(world.cities().nationals(city, 1)).isEqualTo(3);
        assertThat(world.cities().nationals(city, 0)).isZero();

        world.cities().setPopulation(city, 5);

        assertThat(world.cities().nationals(city, 1)).isEqualTo(5);
    }

    @Test
    void captureKeepsNationalityAndNewCitizensBelongToTheConqueror() {
        World world = fixture.world();
        int city = CityFounding.place(world, 1, fixture.at(12, 12), 3, "Taken", true);

        CityTransfer.capture(world, city, 0);

        assertThat(world.cities().owner(city)).isZero();
        assertThat(world.cities().nationals(city, 1)).isEqualTo(3);
        assertThat(world.cities().nationals(city, 0)).isZero();

        world.cities().setPopulation(city, 5);

        assertThat(world.cities().nationals(city, 1)).isEqualTo(3);
        assertThat(world.cities().nationals(city, 0)).isEqualTo(2);

        // Убывают сперва чужие.
        world.cities().setPopulation(city, 3);

        assertThat(world.cities().nationals(city, 1)).isEqualTo(1);
        assertThat(world.cities().nationals(city, 0)).isEqualTo(2);

        world.cities().setPopulation(city, 1);

        assertThat(world.cities().nationals(city, 1)).isZero();
        assertThat(world.cities().nationals(city, 0)).isEqualTo(1);
    }

    @Test
    void snapshotNamesTheNationOfEveryFace() {
        World world = fixture.world();
        int city = CityFounding.place(world, 1, fixture.at(12, 12), 2, "Taken", true);
        CityTransfer.capture(world, city, 0);
        world.cities().setPopulation(city, 5);

        MapSnapshot map = MapSnapshot.of(world);

        assertThat(map.cities().cityNationals(city, 1)).isEqualTo(2);
        int foreign = 0;
        for (int citizen = 0; citizen < map.cities().cityPopulation(city); citizen++) {
            foreign += map.cities().citizenNation(city, citizen) == 1 ? 1 : 0;
            assertThat(map.cities().citizenNation(city, citizen)).isIn(0, 1);
        }
        assertThat(foreign).isEqualTo(2);
    }
}
