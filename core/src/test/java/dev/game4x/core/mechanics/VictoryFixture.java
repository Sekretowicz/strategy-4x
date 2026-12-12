package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Мир для тестов железных дорог и победы: равнина 40×40, три игрока, железо и уголь, паровая машина. */
final class VictoryFixture {

    static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 1, 1, 1, 10, Set.of(), 1, 1, 1));

    static final byte IRON = 0;
    static final byte COAL = 1;
    static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("iron", "Iron", ResourceDef.Kind.STRATEGIC, 0, 0, 0, 0, Set.of()),
            new ResourceDef("coal", "Coal", ResourceDef.Kind.STRATEGIC, 0, 0, 0, 0, Set.of()));

    static final int WORKER = 0;
    static final int WARRIOR = 1;
    static final int TANK = 2;
    static final int KING = 3;
    static final int SETTLER = 4;
    static final List<UnitDef> UNITS = List.of(
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(WorkRules.TAG_ROAD, WorkRules.TAG_MINE,
                    WorkRules.TAG_IRRIGATION, WorkRules.TAG_RAILROAD), List.of(), List.of()),
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("tank", 100, 1000, 8, 2, 3, Set.of(), List.of(), List.of()),
            new UnitDef("king", 0, 0, 1, 1, 3, Set.of(UnitDef.TAG_KING), List.of(), List.of()),
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(UnitRules.TAG_FOUNDS_CITY), List.of(), List.of(), 1));

    static final int STEAM = 0;
    static final List<TechDef> TECHS = List.of(new TechDef("steam_power", "Steam Power", 5, 0, List.of(), false));

    static final int WONDER = 0;
    static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("pyramids", "Pyramids", BuildingDef.Kind.WONDER, 400, 0, 4, null, null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE), List.of(), 0));

    /** Числа Civ3: дорога 6 и железная дорога 12 базовых ходов, рабочий вкладывает 2, по дороге втрое быстрее. */
    static final List<JobDef> JOBS = List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.MINE, 12, null),
            new JobDef(Job.IRRIGATION, 8, null),
            new JobDef(Job.RAILROAD, 12, "steam_power", List.of("iron", "coal")));

    final DiamondGrid grid = new DiamondGrid(40, 40, false);
    final byte[] resources = new byte[grid.tileCount()];
    VictoryParams victory = VictoryParams.NONE;

    VictoryFixture() {
        Arrays.fill(resources, WorldMap.NONE);
    }

    int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none,
                new byte[grid.tileCount()], Rivers.none(grid)).withResources(RESOURCES, resources);
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1,
                List.of(), 0, 240, 4, 50, 50, JOBS, 2, 3, 20, 10, 6)
                .withRailroadBonus(1).withVictory(victory);
        return new World(map, rules, UNITS, TECHS, Arrays.asList(new CivDef[3]), BUILDINGS);
    }

    static void improve(World world, int tile, Job job) {
        world.setTileImprovements(tile, job.addTo(world.tileImprovements(tile)));
    }
}
