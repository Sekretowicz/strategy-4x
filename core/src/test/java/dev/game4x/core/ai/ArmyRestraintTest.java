package dev.game4x.core.ai;

import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * В мирное время армия не строится ценой науки ({@link ProductionPlanner.Army}): с гарнизонами во всех городах, пока
 * технология изучается дольше наименьшего срока и долю науки есть куда поднять, город строит не армию; юнит, который
 * увёл бы доход в минус, не строится вовсе.
 */
class ArmyRestraintTest {

    private final AiFixture fixture = new AiFixture();

    /** Технология дороже, чем город изучит за наименьший срок: науке есть куда расти. */
    private World world() {
        fixture.techs = List.of(new TechDef("bronze", "Bronze", 50, 0, List.of(), false));
        fixture.buildings = AiFixture.BUILDINGS;
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 1, "Home", true);
        CityWorkers.assignWorkers(world, city);
        // Два воина — страж и провожатый, рабочий и поселенец есть: городу не нужны ни охрана, ни рабочие, и без
        // сдерживания лучник (нападающий) перевешивал бы храм.
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WORKER, 0, fixture.at(21, 21));
        // Поселенец уже в пути: второго городу не строить.
        world.addUnit(AiFixture.SETTLER, 0, fixture.at(16, 16));
        // Сосед рядом с крепкой обороной: нажим на нападающих высок, и без сдерживания город строил бы лучников.
        int far = CityFounding.place(world, 1, fixture.at(26, 20), 1, "Near", true);
        for (int i = 0; i < 6; i++) {
            world.addUnit(AiFixture.SPEARMAN, 1, world.cities().tile(far));
        }
        world.players().setPlayerResearch(0, 0);
        ResearchRules.setScienceRate(world, 0, 50);
        return world;
    }

    private static boolean army(World world, ProductionPlanner.Choice choice) {
        return choice.unitType() != World.NONE && choice.unitType() != AiFixture.SETTLER && choice.unitType() != AiFixture.WORKER;
    }

    private ProductionPlanner.Choice choose(World world) {
        return ProductionPlanner.choose(world, 0, new CitySites(world, 0),
                ProductionPlanner.Weights.DEFAULT.forces(world));
    }

    @Test
    void peacefulGarrisonedPowerWithRoomForScienceBuildsNoArmy() {
        World world = world();

        assertThat(ProductionPlanner.army(world, 0)).isEqualTo(ProductionPlanner.Army.STANDING);
        assertThat(choose(world).building()).isEqualTo(AiFixture.TEMPLE);
    }

    @Test
    void warLetsTheArmyCompeteAgain() {
        World world = world();
        world.diplomacy().setWar(0, 1, true);

        assertThat(ProductionPlanner.army(world, 0)).isEqualTo(ProductionPlanner.Army.FREE);
        assertThat(army(world, choose(world))).as("choice %s", choose(world)).isTrue();
    }

    @Test
    void emptyCityOrResearchAtItsShortestTermLetsTheArmyCompete() {
        World world = world();
        // Наука за наименьший срок окупает технологию — поднимать её незачем.
        world.players().setPlayerResearch(0, World.NONE);
        assertThat(ProductionPlanner.army(world, 0)).isEqualTo(ProductionPlanner.Army.FREE);

        World bare = world();
        for (int unit = 0; unit < bare.units().slots(); unit++) {
            if (bare.units().exists(unit) && bare.units().owner(unit) == 0) {
                bare.removeUnit(unit);
            }
        }
        // Городу не хватает гарнизона: пустому городу — боец.
        assertThat(ProductionPlanner.army(bare, 0)).isEqualTo(ProductionPlanner.Army.FREE);
        assertThat(choose(bare).unitType()).isEqualTo(AiFixture.WARRIOR);
    }

    @Test
    void unitThatWouldTakeIncomeBelowZeroIsNotBuiltInPeace() {
        // Ни одного бесплатного юнита, каждый — по золотому за ход.
        fixture.governments = List.of(new GovernmentDef("tyranny", "Tyranny", null, GovernmentDef.Hurry.NONE, 0,
                true, false, 0, new int[0], new GovernmentDef.UnitSupport(0, 0, 0, 0, 1)));
        World world = world();
        world.players().setPlayerGovernment(0, 0);
        ResearchRules.setScienceRate(world, 0, 100);

        assertThat(ResearchRules.income(world, 0)).isLessThan(1);
        assertThat(ProductionPlanner.army(world, 0)).isEqualTo(ProductionPlanner.Army.UNPAID);
        assertThat(army(world, choose(world))).as("choice %s", choose(world)).isFalse();
    }
}
