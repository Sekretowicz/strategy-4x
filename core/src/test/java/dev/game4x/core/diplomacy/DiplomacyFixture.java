package dev.game4x.core.diplomacy;

import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VisionParams;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Мир для тестов дипломатии: равнина 40×40, три игрока, технологии с дипломатическими метками. */
public final class DiplomacyFixture {

    public static final byte PLAINS = 0;
    public static final byte COAST = 1;
    public static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 1, 10, Set.of(), 0, 0, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));

    public static final byte WINE = 0;
    public static final byte IRON = 1;
    public static final byte FURS = 2;
    public static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("wine", "Wine", ResourceDef.Kind.LUXURY, 0, 0, 0, 0, Set.of()),
            new ResourceDef("iron", "Iron", ResourceDef.Kind.STRATEGIC, 0, 0, 0, 0, Set.of()),
            new ResourceDef("furs", "Furs", ResourceDef.Kind.LUXURY, 0, 0, 0, 0, Set.of()));

    public static final int WARRIOR = 0;
    public static final int WORKER = 1;
    public static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(WorkRules.TAG_ROAD), List.of(), List.of()),
            new UnitDef("swordsman", 20, 4, 2, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of(), 0,
                    "iron_working", null, 0, 0, 0, 0, 0, 0, 0, List.of("iron")));

    public static final int WRITING = 0;
    public static final int NATIONALISM = 1;
    public static final int MAP_MAKING = 2;
    public static final int PRINTING = 3;
    public static final int BRONZE = 4;
    public static final int IRON_WORKING = 5;
    public static final List<TechDef> TECHS = List.of(
            new TechDef("writing", "Writing", 2, 0, List.of(), false,
                    Set.of(TechDef.TAG_EMBASSY, TechDef.TAG_ALLIANCE)),
            new TechDef("nationalism", "Nationalism", 4, 0, List.of("writing"), false,
                    Set.of(TechDef.TAG_PROTECTION, TechDef.TAG_EMBARGO)),
            new TechDef("map_making", "Map Making", 2, 0, List.of(), false, Set.of(TechDef.TAG_PASSAGE)),
            new TechDef("printing_press", "Printing Press", 3, 0, List.of(), false,
                    Set.of(TechDef.TAG_CONTACT_TRADE)),
            new TechDef("bronze_working", "Bronze Working", 2, 0, List.of(), false),
            new TechDef("iron_working", "Iron Working", 3, 0, List.of("bronze_working"), false));

    public static final int HARBOR = 0;
    /** Разведуправление: открывает миссии шпионов; не строится (у него нет метки «строится»). */
    public static final int INTELLIGENCE_AGENCY = 1;
    public static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("harbor", "harbor", BuildingDef.Kind.IMPROVEMENT, 10, 0, 0, null, null, null, 0, null,
                    Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_WATER_TRADE), List.of(), 0),
            new BuildingDef("intelligence_agency", "Intelligence Agency", BuildingDef.Kind.SMALL_WONDER, 10, 0, 0,
                    "iron_working", null, null, 0, null, Set.of(BuildingDef.TAG_SPY_MISSIONS), List.of(), 0));

    /**
     * Обиды: война — 8 очков на 20 ходов (до 16), срыв сделки и пойманный шпион — по 4 на 20 ходов (до 12), разрушенный
     * город — 6 навсегда (до 24), вторжение без права прохода — 1 на 10 ходов (до 8); ярлыки — как в оригинале; мир без условий снимает 75 % обиды за войну.
     */
    public static final AttitudeParams ATTITUDE = new AttitudeParams(new AttitudeParams.Grudge(8, 20, 16),
            new AttitudeParams.Grudge(4, 20, 12), new AttitudeParams.Grudge(4, 20, 12),
            new AttitudeParams.Grudge(6, 0, 24), new AttitudeParams.Levels(11, 1, -1, -11), 75,
            AttitudeParams.Goodwill.NONE, new AttitudeParams.Grudge(1, 10, 8));

    /** Срок сделки 20 ходов, посольство за 30 золотых; цены ИИ — как у импортёра. */
    public static final DiplomacyParams DIPLOMACY = new DiplomacyParams(20, 30, 100, 20, 30, 150, 200, 100, 150, 50, 50,
            60, 75, 40).withAttitude(ATTITUDE);

    public final DiamondGrid grid = new DiamondGrid(40, 40, false);
    public final byte[] ground = new byte[grid.tileCount()];
    public final byte[] resources = new byte[grid.tileCount()];
    public DiplomacyParams diplomacy = DIPLOMACY;
    public List<JobDef> jobs = List.of(new JobDef(Job.ROAD, 6, null));
    /** Туман войны; {@code null} — без тумана. */
    public VisionParams vision;
    public int players = 3;
    /** Оптимальное число городов (OCN); ноль — не задано. */
    public int optimalCities;

    public DiplomacyFixture() {
        Arrays.fill(resources, WorldMap.NONE);
    }

    public int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    public World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid)).withResources(RESOURCES, resources);
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1,
                List.of(), 0, 240, 4, 50, 50, jobs, 2, 1, 20, 10, 6)
                .withDiplomacy(diplomacy);
        if (vision != null) {
            rules = rules.withVision(vision);
        }
        if (optimalCities > 0) {
            rules = rules.withOptimalCities(optimalCities);
        }
        CivDef[] civs = new CivDef[players];
        return new World(map, rules, UNITS, TECHS, Arrays.asList(civs), BUILDINGS);
    }

    /** Мир, где у каждого игрока столица в своём углу, все знакомы и у всех есть деньги и письменность. */
    public World acquainted() {
        World world = world();
        int[][] spots = {{8, 8}, {30, 8}, {8, 30}, {30, 30}};
        for (int player = 0; player < players; player++) {
            CityRules.place(world, player, at(spots[player][0], spots[player][1]), 3, "City" + player, true);
            world.setPlayerGold(player, 1000);
            world.learn(player, WRITING);
            for (int other = 0; other < player; other++) {
                world.setContact(player, other);
            }
        }
        return world;
    }

    public static void road(World world, int tile) {
        world.setTileImprovements(tile, Job.ROAD.addTo(world.tileImprovements(tile)));
    }
}
