package dev.game4x.core.diplomacy;

import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Война мимоходом: пути и приказ идти не занимают пустой город того, с кем мир (UnitMovement.seizesInPeace). */
class PeacefulMovesTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void pathGoesAroundAnEmptyCityOfThoseAtPeace() {
        World world = fixture.world();
        int city = fixture.at(12, 12);
        CityFounding.place(world, 1, city, 3, "Neighbour", true);
        int warrior = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(10, 12));
        Pathfinder pathfinder = new Pathfinder(fixture.grid);

        // Кратчайший путь — два шага через город; в обход — длиннее, но без войны.
        int[] path = UnitMovement.path(world, warrior, fixture.at(14, 12), pathfinder, pathfinder.newScratch());
        assertThat(path).isNotEmpty().doesNotContain(city).endsWith(fixture.at(14, 12));
        assertThat(path.length).isGreaterThan(3);
        // С тем, с кем война, путь идёт напрямик: город взять — дело похода.
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(UnitMovement.path(world, warrior, fixture.at(14, 12), pathfinder, pathfinder.newScratch()))
                .contains(city);
    }

    @Test
    void goToDoesNotSeizeTheCityOfThoseAtPeace() {
        World world = fixture.world();
        int city = fixture.at(12, 12);
        CityFounding.place(world, 1, city, 3, "Neighbour", true);
        int warrior = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(10, 12));
        Pathfinder pathfinder = new Pathfinder(fixture.grid);

        // Приказ идти исполняется вслепую: в город, куда шли, пока в нём был защитник, он не входит.
        UnitOrders.goTo(world, warrior, city, pathfinder, pathfinder.newScratch());

        assertThat(world.cities().owner(world.cityAt(city))).isEqualTo(1);
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        // Шаг прямо в город — по-прежнему захват и война.
        assertThat(UnitMovement.move(world, warrior, city)).isEqualTo(UnitMovement.Move.OK);
        assertThat(world.cities().owner(world.cityAt(city))).isZero();
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }
}
