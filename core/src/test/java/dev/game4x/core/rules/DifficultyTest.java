package dev.game4x.core.rules;

import dev.game4x.core.data.DifficultyDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DifficultyTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()));
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()));
    private static final List<DifficultyDef> LEVELS = List.of(
            new DifficultyDef("Chieftain", 4, 20, 0, 0, 0, 0), new DifficultyDef("Warlord", 3, 12, 0, 0, 0, 0),
            new DifficultyDef("Regent", 2, 10, 0, 0, 0, 0), new DifficultyDef("Sid", 1, 4, 1, 1, 2, 4));

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private World world(boolean levels) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2);
        if (levels) {
            rules = rules.withMood(new MoodParams(2, 0, 1, 6).withLevels(LEVELS));
        }
        return new World(map, rules, UNITS, 2);
    }

    @Test
    void withoutLevelsNothingChanges() {
        World world = world(false);
        assertThat(world.difficulty()).isEqualTo(World.NONE);
        assertThat(world.difficultyDef()).isNull();
        assertThatThrownBy(() -> world.setDifficulty(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void regentIsTheDefaultAndLeavesRulesAsTheyAre() {
        World world = world(true);
        int city = CityRules.found(world, 1, grid.indexOf(20, 20), "Town");
        assertThat(world.difficulty()).isEqualTo(2);
        assertThat(CityRules.cityShields(world, city)).isEqualTo(2);
        assertThat(world.contentCitizens(1)).isEqualTo(2);
    }

    @Test
    void levelChangesAiProductionOnTheFlyButNotTheHumans() {
        World world = world(true);
        world.setPlayerHuman(0, true);
        int human = CityRules.found(world, 0, grid.indexOf(10, 10), "Mine");
        int ai = CityRules.found(world, 1, grid.indexOf(20, 20), "Theirs");

        world.setDifficulty(3);
        assertThat(CityRules.cityShields(world, ai)).isEqualTo(5);
        assertThat(CityRules.cityShields(world, human)).isEqualTo(2);
        assertThat(world.contentCitizens(0)).isEqualTo(1);
        assertThat(world.contentCitizens(1)).isEqualTo(2);

        world.setDifficulty(0);
        assertThat(CityRules.cityShields(world, ai)).isEqualTo(1);
        assertThat(world.contentCitizens(0)).isEqualTo(4);
    }

    @Test
    void costFactorAboveRegentRaisesResearchCostAndBelowDoesNot() {
        World world = world(true);
        DifficultyDef regent = LEVELS.get(2);
        assertThat(regent.researchCostPermille()).isEqualTo(1000);
        assertThat(LEVELS.get(0).researchCostPermille()).isEqualTo(1000);
        assertThat(LEVELS.get(3).researchCostPermille()).isEqualTo(2500);
        assertThat(world.difficultyLevels()).hasSize(4);
    }

    @Test
    void differentLevelsGiveDifferentFingerprints() {
        World a = world(true);
        World b = world(true);
        b.setDifficulty(3);
        assertThat(a.fingerprint()).isNotEqualTo(b.fingerprint());
    }

    @Test
    void startForcesAddTheLevelsUnitsForAiOnly() {
        World world = world(true);
        world.setPlayerHuman(0, true);
        world.setDifficulty(3);
        int tile = grid.indexOf(10, 10);

        assertThat(dev.game4x.core.ai.StartForces.add(world, 0, tile, 0, 0)).isZero();
        // Sid: 1 защитник, нападающих нет (нет типа с атакой больше защиты), добавки 2 + 4.
        int added = dev.game4x.core.ai.StartForces.add(world, 1, tile, 0, 0);
        assertThat(added).isEqualTo(1 + 2 + 4);
        assertThat(world.firstUnitAt(tile)).isNotEqualTo(World.NONE);
    }
}
