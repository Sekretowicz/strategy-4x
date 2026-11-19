package dev.game4x.core.ai;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.Edge;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Маленький мир для тестов ИИ: ромбическая карта из луга, на которой тест расставляет остальное. */
final class AiFixture {

    static final byte GRASSLAND = 0;
    static final byte COAST = 1;
    static final byte HILLS = 2;
    static final byte FOREST = 3;
    static final byte TUNDRA = 4;
    /** Как в Civ3: луг орошается и копается, холмы только копаются, в тундре рабочим делать нечего. */
    static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of(), 0, 2, 1),
            new TerrainDef("forest", TerrainAxis.COVER, "Forest", 2, false, 1, 2, 0, 25, Set.of(), 0, 0, 1),
            new TerrainDef("tundra", TerrainAxis.GROUND, "Tundra", 1, false, 1, 0, 0, 10, Set.of()));

    static final byte WHEAT = 0;
    static final byte IRON = 1;
    static final List<ResourceDef> RESOURCES = List.of(
            new ResourceDef("wheat", "Wheat", ResourceDef.Kind.BONUS, 2, 0, 0, 0, Set.of("grassland")),
            new ResourceDef("iron", "Iron", ResourceDef.Kind.STRATEGIC, 0, 1, 0, 0, Set.of("hills", "grassland")));

    static final int SETTLER = 0;
    static final int WORKER = 1;
    static final int WARRIOR = 2;
    static final int SPEARMAN = 3;
    static final int ARCHER = 4;
    private static final String BUILDABLE = UnitRules.TAG_BUILDABLE;
    static final List<UnitDef> UNITS = List.of(
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(BUILDABLE, UnitRules.TAG_FOUNDS_CITY), List.of(), List.of(), 2),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(BUILDABLE, WorkRules.TAG_ROAD, WorkRules.TAG_MINE,
                    WorkRules.TAG_IRRIGATION), List.of(), List.of(), 1),
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(BUILDABLE), List.of(), List.of()),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(BUILDABLE), List.of(), List.of()),
            new UnitDef("archer", 20, 2, 1, 1, 3, Set.of(BUILDABLE), List.of(), List.of()));

    static final int PALACE = 0;
    static final int TEMPLE = 1;
    static final int FACTORY = 2;
    static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("palace", 100, 0, 1, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_CAPITAL), List.of()),
            new BuildingDef("temple", 30, 1, 2, Set.of(BuildingDef.TAG_BUILDABLE), List.of()),
            new BuildingDef("factory", 60, 3, 0, Set.of(BuildingDef.TAG_BUILDABLE),
                    List.of(new Modifier(Stat.SHIELDS, null, 50))));

    static final List<JobDef> JOBS = List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.MINE, 12, null),
            new JobDef(Job.IRRIGATION, 8, null));

    final DiamondGrid grid = new DiamondGrid(60, 60, false);
    final byte[] ground = new byte[grid.tileCount()];
    final byte[] relief = new byte[grid.tileCount()];
    final byte[] cover = new byte[grid.tileCount()];
    final byte[] resource = new byte[grid.tileCount()];
    final List<Edge> rivers = new ArrayList<>();
    List<CivDef> civs = List.of(civ("first"), civ("second"));
    List<BuildingDef> buildings = List.of();
    /** Технологии партии; по умолчанию их нет. */
    List<TechDef> techs = List.of();
    /** Типы юнитов партии; по умолчанию {@link #UNITS}. */
    List<UnitDef> units = UNITS;
    /** Уровни боевого опыта; пусто — опыта в игре нет. */
    List<ExperienceLevel> levels = List.of();
    int startLevel;
    /** Числа о дипломатии; по умолчанию сделок нет. */
    DiplomacyParams diplomacy = DiplomacyParams.NONE;
    /** Обзор; по умолчанию тумана нет. */
    dev.game4x.core.data.VisionParams vision = dev.game4x.core.data.VisionParams.NONE;
    /** Настроение жителей; по умолчанию его нет, и города не бунтуют. */
    MoodParams mood = MoodParams.NONE;
    /** Формы правления; по умолчанию их нет (и содержания юнитов нет). */
    List<GovernmentDef> governments = List.of();

    AiFixture() {
        Arrays.fill(relief, WorldMap.NONE);
        Arrays.fill(cover, WorldMap.NONE);
        Arrays.fill(resource, WorldMap.NONE);
    }

    static CivDef civ(String id) {
        return new CivDef(id, id, id, id, Set.of(), List.of(), List.of());
    }

    int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    /** Река вдоль северо-восточной стороны клетки. */
    void river(int x, int y) {
        rivers.add(new Edge(new TilePos(x, y), new TilePos(x + 1, y - 1)));
    }

    World world() {
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, cover, new byte[grid.tileCount()],
                Rivers.of(grid, rivers)).withResources(RESOURCES, resource);
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1,
                levels, startLevel, 240, 4, 50, 50, JOBS, 2, 3, 20, 10, 6).withDiplomacy(diplomacy).withMood(mood)
                .withVision(vision);
        rules = governments.isEmpty() ? rules : rules.withGovernments(governments, 3);
        return new World(map, rules, units, techs, civs, buildings);
    }

    /** Все игроки под ИИ делают ход, потом ход кончается — столько раз. */
    void play(World world, int turns) {
        play(world, turns, null, MilitaryTrace.NONE);
    }

    /**
     * То же с военным ИИ. Кубика войны нет ({@link WarDecision.Weights#NO_DICE}): заготовки проверяют сами замыслы,
     * а земли в них свободно много.
     *
     * @param random генератор боёв; {@code null} — без военного ИИ
     */
    void play(World world, int turns, RandomGenerator random, MilitaryTrace trace) {
        Pathfinder pathfinder = new Pathfinder(grid);
        Pathfinder.Scratch scratch = pathfinder.newScratch();
        Reach reach = new Reach(grid);
        for (int turn = 0; turn < turns; turn++) {
            for (int player = 0; player < world.playerCount(); player++) {
                AiPlayer.playTurn(world, player, pathfinder, scratch, reach, random, trace, UnlockPlanner.DEFAULT,
                        WarDecision.Weights.NO_DICE);
            }
            UnitRules.endTurn(world, pathfinder, scratch);
        }
    }
}
