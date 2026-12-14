package dev.game4x.core.ai;

import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Приёмка водного десанта без окна: два ИИ на разных материках, у каждого поселенец, рабочий и два воина.
 * Партия идёт сама; военный ИИ должен задумать поход за море, построить и собрать флот, выйти только под
 * охраной (или галерами), высадиться, драться, взять город и пустить в дело морскую пехоту.
 */
class InvasionAutoplayTest {

    static final int TURNS = 220;

    final AiFixture fixture = new AiFixture();

    /** Постройки фикстуры и «богатство»: праздный город отдаёт щиты в казну, а не копит войска. */
    static final java.util.List<dev.game4x.core.data.BuildingDef> BUILDINGS;

    static {
        java.util.List<dev.game4x.core.data.BuildingDef> buildings = new java.util.ArrayList<>(AiFixture.BUILDINGS);
        buildings.add(new dev.game4x.core.data.BuildingDef("wealth", 10, 0, 0,
                java.util.Set.of(dev.game4x.core.data.BuildingDef.TAG_BUILDABLE),
                java.util.List.of(new dev.game4x.core.effect.Modifier(dev.game4x.core.effect.Stat.WEALTH, null, 0, 8))));
        BUILDINGS = java.util.List.copyOf(buildings);
    }

    InvasionAutoplayTest() {
        fixture.units = SeaCampaignTest.UNITS;
        fixture.buildings = BUILDINGS;
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            int x = fixture.grid.x(tile);
            fixture.ground[tile] = x >= 26 && x < 34 ? AiFixture.COAST : AiFixture.GRASSLAND;
        }
    }

    World world() {
        World world = fixture.world();
        int[] starts = {fixture.at(12, 30), fixture.at(48, 30)};
        for (int player = 0; player < starts.length; player++) {
            world.addUnit(AiFixture.SETTLER, player, starts[player]);
            world.addUnit(AiFixture.WORKER, player, starts[player]);
            world.addUnit(AiFixture.WARRIOR, player, starts[player]);
            world.addUnit(AiFixture.WARRIOR, player, starts[player]);
        }
        return world;
    }

    /**
     * Без галер: транспорт (каравелла) сам не защищается, поэтому каждый конвой выходит с триерой.
     */
    @Test
    void transportsSailOnlyUnderEscort() {
        java.util.List<dev.game4x.core.data.UnitDef> units = new java.util.ArrayList<>(SeaCampaignTest.UNITS);
        dev.game4x.core.data.UnitDef galley = units.get(SeaCampaignTest.GALLEY);
        units.set(SeaCampaignTest.GALLEY, new dev.game4x.core.data.UnitDef(galley.id(), 0, galley.attack(),
                galley.defense(), galley.moves(), galley.hitPoints(), java.util.Set.of(
                dev.game4x.core.mechanics.UnitRules.TAG_SEA), java.util.List.of(), java.util.List.of(), 0, null, null,
                galley.capacity()));
        fixture.units = units;
        World world = world();
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        fixture.play(world, TURNS, new SplittableRandom(2026), log);

        assertThat(log.departed).isPositive();
        assertThat(log.departedUnguarded).isZero();
        assertThat(log.landed + log.fromShip).isPositive();
        assertThat(log.captured).isPositive();
    }

    /** Тот же мир и тот же генератор боёв — та же партия. */
    @Test
    void theSameSeedPlaysTheSameGame() {
        World first = world();
        World second = world();
        fixture.play(first, 150, new SplittableRandom(9), MilitaryTrace.NONE);
        fixture.play(second, 150, new SplittableRandom(9), MilitaryTrace.NONE);

        assertThat(second.cities().count()).isEqualTo(first.cities().count());
        for (int city = 0; city < first.cities().count(); city++) {
            assertThat(second.cities().owner(city)).isEqualTo(first.cities().owner(city));
            assertThat(second.cities().population(city)).isEqualTo(first.cities().population(city));
        }
        assertThat(second.units().slots()).isEqualTo(first.units().slots());
        for (int unit = 0; unit < first.units().slots(); unit++) {
            assertThat(second.units().exists(unit)).isEqualTo(first.units().exists(unit));
            if (first.units().exists(unit)) {
                assertThat(second.units().tile(unit)).isEqualTo(first.units().tile(unit));
            }
        }
    }

    @Test
    void aiInvadesAcrossTheSea() {
        World world = world();
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        fixture.play(world, TURNS, new SplittableRandom(2026), log);

        assertThat(log.planned).anyMatch(Campaign::overseas);
        assertThat(log.departed).isPositive();
        assertThat(log.departedUnguarded).isZero();
        // На берег выходят шагом с борта или морская пехота — победив с борта и войдя в город.
        assertThat(log.landed + log.fromShip).isPositive();
        assertThat(log.attacks).isPositive();
        assertThat(log.captured).isPositive();
        assertThat(log.fromShip).isPositive();
    }
}
