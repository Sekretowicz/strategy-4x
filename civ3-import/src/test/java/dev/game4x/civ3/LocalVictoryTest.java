package dev.game4x.civ3;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.data.VictoryParams.Mode;
import dev.game4x.core.mechanics.VictoryRules;
import dev.game4x.core.mechanics.WorkRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Железные дороги и условия победы из настоящих сценариев. Без local.properties пропускается. */
class LocalVictoryTest {

    private static BiqFile conquest(String name) {
        Path root = LocalCiv3.root().orElse(null);
        assumeTrue(root != null, "Civ3 is not installed locally");
        return BiqFile.read(root.resolve("Conquests").resolve("Conquests").resolve(name));
    }

    @Test
    void pacificWarIsWonByCoalitionPointsOrDomination() {
        VictoryParams victory = Civ3Scenario.victory(conquest("9 WWII in the Pacific.biq"));

        assertThat(victory.has(Mode.VICTORY_POINTS)).isTrue();
        assertThat(victory.has(Mode.DOMINATION)).isTrue();
        assertThat(victory.has(Mode.CONQUEST)).isFalse();
        assertThat(victory.has(Mode.REGICIDE)).isFalse();
        assertThat(victory.coalition()).isTrue();
        assertThat(victory.turnLimit()).isEqualTo(50);
        assertThat(victory.pointLimit()).isEqualTo(40000);
        assertThat(victory.dominationLandPercent()).isEqualTo(66);
        assertThat(victory.dominationPopulationPercent()).isEqualTo(46);
        assertThat(victory.unitPoints()).isEqualTo(5);
        assertThat(victory.cityPoints()).isEqualTo(100);
        assertThat(victory.locationPoints()).isEqualTo(30);
    }

    @Test
    void pacificWarStartsWithRailroadsAndVictoryLocations() {
        World world = Civ3Scenario.from(conquest("9 WWII in the Pacific.biq")).world();

        int railroads = 0;
        int roads = 0;
        for (int tile = 0; tile < world.map().grid().tileCount(); tile++) {
            railroads += WorkRules.has(world, tile, Job.RAILROAD) ? 1 : 0;
            roads += WorkRules.has(world, tile, Job.ROAD) ? 1 : 0;
        }
        assertThat(railroads).isGreaterThan(150);
        assertThat(roads).isGreaterThan(railroads);
        assertThat(world.hasRailroads()).isTrue();
        assertThat(world.victoryLocations()).hasSize(31);

        JobDef railroad = world.rules().job(Job.RAILROAD);
        assertThat(railroad.turns()).isEqualTo(10);
        assertThat(railroad.requiresResources()).containsExactly("iron", "coal");
        assertThat(world.unitTypes().get(0).tags()).contains(WorkRules.TAG_RAILROAD);
        // Союзники против Японии: победа общая.
        int allies = 0;
        for (int other = 1; other < world.playerCount(); other++) {
            allies += VictoryRules.allied(world, 0, other) ? 1 : 0;
        }
        assertThat(allies).isPositive().isLessThan(world.playerCount() - 1);
    }

    @Test
    void shortGameModesAndKingsAreRead() {
        BiqFile sengoku = conquest("7 Sengoku - Sword of the Shogun.biq");
        VictoryParams victory = Civ3Scenario.victory(sengoku);
        assertThat(victory.has(Mode.REGICIDE)).isTrue();
        assertThat(victory.has(Mode.CONQUEST)).isTrue();
        assertThat(victory.has(Mode.VICTORY_POINTS)).isFalse();
        assertThat(Civ3Scenario.unitTypes(sengoku)).filteredOn(type -> type.tags().contains(UnitDef.TAG_KING))
                .isNotEmpty().allMatch(type -> type.id().startsWith("shogun"));

        VictoryParams middleAges = Civ3Scenario.victory(conquest("4 Middle Ages.biq"));
        assertThat(middleAges.has(Mode.MASS_REGICIDE)).isTrue();
        assertThat(middleAges.pointLimit()).isEqualTo(30000);
    }
}
