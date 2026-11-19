package dev.game4x.core.ai;

import dev.game4x.core.data.VisionParams;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Разведка ИИ: знакомство держав по зрению. */
class ScoutingTest {

    private final AiFixture fixture = new AiFixture();

    @Test
    void spareFighterExploresUntilPowersMeet() {
        fixture.vision = new VisionParams(1, 1, 2, Map.of());
        World world = fixture.world();
        CityRules.place(world, 0, fixture.at(20, 20), 3, "Home", true);
        CityRules.place(world, 1, fixture.at(28, 28), 3, "Rival", true);
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 1, fixture.at(28, 28));
        assertThat(DiplomacyRules.hasContact(world, 0, 1)).isFalse();

        fixture.play(world, 80);

        assertThat(DiplomacyRules.hasContact(world, 0, 1)).isTrue();
    }

    @Test
    void lonelyGarrisonStaysHome() {
        fixture.vision = new VisionParams(1, 1, 2, Map.of());
        World world = fixture.world();
        CityRules.place(world, 0, fixture.at(20, 20), 3, "Home", true);
        CityRules.place(world, 1, fixture.at(28, 28), 3, "Rival", true);
        int guard = world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));

        fixture.play(world, 3);

        assertThat(world.unitTile(guard)).isEqualTo(fixture.at(20, 20));
    }
}
