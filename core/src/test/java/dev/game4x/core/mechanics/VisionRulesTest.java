package dev.game4x.core.mechanics;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VisionParams;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Туман войны: обзор юнитов, рельефа, городов и территории, память о скрытом. */
class VisionRulesTest {

    private static final byte GRASS = 0;
    private static final byte COAST = 1;
    private static final byte HILLS = 2;
    private static final byte MOUNTAINS = 3;
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)),
            new TerrainDef("hills", TerrainAxis.RELIEF, "Hills", 2, false, 1, 0, 0, 50, Set.of()),
            new TerrainDef("mountains", TerrainAxis.RELIEF, "Mountains", 3, false, 0, 1, 0, 100,
                    Set.of(TerrainDef.TAG_NO_CITIES)));
    private static final int WARRIOR = 0;
    private static final int RADAR = 1;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("radar_artillery", 30, 0, 1, 1, 3, Set.of(UnitDef.TAG_RADAR), List.of(), List.of()));
    private static final VisionParams VISION = new VisionParams(1, 1, 2, Map.of("hills", 1, "mountains", 2));
    /** Граница нового города — одно кольцо; культура 10 раздвигает её на шаг. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50, List.of(), 2, 3, 20, 10, 3).withVision(VISION);

    private DiamondGrid grid = new DiamondGrid(40, 40, false);
    private byte[] ground = new byte[grid.tileCount()];
    private byte[] relief = none();

    private byte[] none() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        return none;
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(GameRules rules) {
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, none(), new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, rules, UNITS, 2);
    }

    private World world() {
        return world(RULES);
    }

    @Test
    void unitSeesItsNeighboursOnly() {
        World world = world();
        assertThat(world.vision().fog()).isTrue();
        assertThat(world.vision().explored(0, at(20, 20))).isFalse();

        world.addUnit(WARRIOR, 0, at(20, 20));

        // Восемь соседей ромба и сама клетка.
        for (int tile : new int[] {at(20, 20), at(21, 21), at(19, 19), at(21, 19), at(21, 21), at(22, 20),
                at(18, 20), at(20, 22), at(20, 18)}) {
            assertThat(world.vision().visible(0, tile)).as("tile %s", grid.posAt(tile)).isTrue();
            assertThat(world.vision().explored(0, tile)).isTrue();
        }
        assertThat(VisionRules.exploredCount(world, 0)).isEqualTo(9);
        // Вторая клетка в сторону уже не видна; другой игрок не видит ничего.
        assertThat(world.vision().visible(0, at(24, 20))).isFalse();
        assertThat(world.vision().visible(0, at(22, 22))).isFalse();
        assertThat(world.vision().explored(0, at(24, 20))).isFalse();
        assertThat(world.vision().visible(1, at(20, 20))).isFalse();
        assertThat(VisionRules.exploredCount(world, 1)).isZero();
        // Варвары видят всё: их обзор не ведётся.
        assertThat(world.vision().visible(world.barbarianPlayer(), at(30, 30))).isTrue();
    }

    @Test
    void highGroundSeesFartherButNotOverEqualOrHigherGround() {
        relief[at(20, 20)] = HILLS;
        relief[at(22, 20)] = HILLS;
        World world = world();
        world.addUnit(WARRIOR, 0, at(20, 20));

        // С холма видно второе кольцо через ровную клетку...
        assertThat(world.vision().visible(0, at(20, 24))).isTrue();
        assertThat(world.vision().visible(0, at(22, 22))).isTrue();
        // ...но не через холм того же роста: между (20,20) и (24,20) только (22,20).
        assertThat(world.vision().visible(0, at(24, 20))).isFalse();
        // Третьего кольца нет.
        assertThat(world.vision().visible(0, at(20, 26))).isFalse();
    }

    @Test
    void mountainsSeeOverHillsAndNobodySeesOverMountains() {
        relief[at(20, 20)] = MOUNTAINS;
        relief[at(22, 20)] = HILLS;
        relief[at(18, 20)] = MOUNTAINS;
        World world = world();
        world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(world.vision().visible(0, at(24, 20))).as("over hills").isTrue();
        assertThat(world.vision().visible(0, at(16, 20))).as("over mountains").isFalse();
    }

    @Test
    void flatGroundSeesOneRingEvenNextToHills() {
        relief[at(22, 20)] = HILLS;
        World world = world();
        world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(world.vision().visible(0, at(22, 20))).isTrue();
        assertThat(world.vision().visible(0, at(24, 20))).isFalse();
    }

    @Test
    void radarSeesTwoRingsThroughMountains() {
        relief[at(22, 20)] = MOUNTAINS;
        World world = world();
        world.addUnit(RADAR, 0, at(20, 20));

        assertThat(world.vision().visible(0, at(24, 20))).isTrue();
        assertThat(world.vision().visible(0, at(22, 22))).isTrue();
        assertThat(world.vision().visible(0, at(26, 20))).isFalse();
    }

    @Test
    void cityAndItsTerritorySeeOneRingBeyondTheBorder() {
        World world = world();
        int city = CityFounding.place(world, 0, at(20, 20), 1, "Rome", true);

        // Граница — одно кольцо (borderRadius 1), каждая её клетка видит ещё одно.
        assertThat(world.tileOwner(at(22, 20))).isZero();
        assertThat(world.vision().visible(0, at(24, 20))).isTrue();
        assertThat(world.vision().visible(0, at(22, 22))).isTrue();
        assertThat(world.vision().visible(0, at(26, 20))).isFalse();
        assertThat(world.vision().visible(0, at(23, 23))).isFalse();

        // Город раздвинул границы — обзор шире (угловые клетки граница Civ3 берёт позже, поэтому по прямой).
        CityBorders.setCulture(world, city, 10);
        assertThat(world.tileOwner(at(22, 22))).isZero();
        assertThat(world.vision().visible(0, at(23, 23))).isTrue();
    }

    @Test
    void capturedCityChangesWhoSeesItAndLoserRemembersIt() {
        World world = world();
        int city = CityFounding.place(world, 0, at(20, 20), 3, "Rome", false);
        assertThat(world.vision().visible(1, at(20, 20))).isFalse();

        CityTransfer.capture(world, city, 1);

        assertThat(world.vision().visible(1, at(20, 20))).isTrue();
        assertThat(world.vision().visible(0, at(20, 20))).isFalse();
        assertThat(world.vision().explored(0, at(20, 20))).isTrue();
        int memory = world.vision().cityMemoryAt(0, at(20, 20));
        assertThat(memory).isNotEqualTo(World.NONE);
        assertThat(world.vision().cityMemoryOwner(memory)).isEqualTo(1);
        assertThat(world.vision().cityMemoryName(memory)).isEqualTo("Rome");
        assertThat(world.vision().knownOwner(0, at(20, 20))).isEqualTo(1);
        assertThat(world.vision().cityMemoryAt(1, at(20, 20))).isEqualTo(World.NONE);
    }

    @Test
    void sightWrapsAroundDiamondMap() {
        grid = new DiamondGrid(40, 40, true, true);
        ground = new byte[grid.tileCount()];
        relief = none();
        World world = world();
        world.addUnit(WARRIOR, 0, at(0, 0));

        // Соседи за обоими швами.
        assertThat(world.vision().visible(0, at(38, 0))).isTrue();
        assertThat(world.vision().visible(0, at(39, 39))).isTrue();
        assertThat(world.vision().visible(0, at(0, 38))).isTrue();
        assertThat(world.vision().visible(0, at(1, 39))).isTrue();
        assertThat(world.vision().visible(0, at(36, 0))).isFalse();
        assertThat(VisionRules.exploredCount(world, 0)).isEqualTo(9);

        // Шаг через шов: старое скрылось, но осталось разведанным.
        world.setUnitTile(0, at(38, 0));
        assertThat(world.vision().visible(0, at(36, 0))).isTrue();
        assertThat(world.vision().visible(0, at(2, 0))).isFalse();
        assertThat(world.vision().explored(0, at(2, 0))).isTrue();
        assertThat(VisionRules.exploredCount(world, 0)).isEqualTo(14);
    }

    @Test
    void exploredStaysAndSightLeavesWithTheUnit() {
        World world = world();
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int other = world.addUnit(WARRIOR, 0, at(20, 20));

        world.setUnitTile(warrior, at(22, 20));
        // Второй юнит остался — прежняя округа ещё видна.
        assertThat(world.vision().visible(0, at(18, 20))).isTrue();
        assertThat(world.vision().sightCount(0, at(21, 21))).isEqualTo(2);

        world.removeUnit(other);
        assertThat(world.vision().visible(0, at(18, 20))).isFalse();
        assertThat(world.vision().explored(0, at(18, 20))).isTrue();
        assertThat(world.vision().visible(0, at(24, 20))).isTrue();

        world.setUnitTile(warrior, at(30, 20));
        assertThat(world.vision().visible(0, at(24, 20))).isFalse();
        assertThat(world.vision().explored(0, at(24, 20))).isTrue();
        assertThat(world.vision().explored(0, at(26, 20))).isFalse();
    }

    @Test
    void fogKeepsWhatThePlayerSawLast() {
        World world = world();
        int city = CityFounding.place(world, 1, at(20, 20), 2, "Carthage", true);
        int scout = world.addUnit(WARRIOR, 0, at(22, 20));
        assertThat(world.vision().visible(0, at(20, 20))).isTrue();
        assertThat(world.vision().cityMemoryAt(0, at(20, 20))).isEqualTo(World.NONE);

        world.setUnitTile(scout, at(30, 20));
        world.cities().setPopulation(city, 5);
        world.setTileImprovements(at(21, 21), Job.MINE.addTo(world.tileImprovements(at(21, 21))));

        // Скрытый город — каким был; новая шахта — не видна.
        int memory = world.vision().cityMemoryAt(0, at(20, 20));
        assertThat(world.vision().cityMemorySize(memory)).isEqualTo(2);
        assertThat(Job.MINE.in(world.vision().knownImprovements(0, at(21, 21)))).isFalse();
        assertThat(Job.ROAD.in(world.vision().knownImprovements(0, at(20, 20)))).isTrue();
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.sight().fog()).isTrue();
        int remembered = snapshot.sight().rememberedCityAt(0, at(20, 20));
        assertThat(snapshot.sight().rememberedCitySize(remembered)).isEqualTo(2);
        // Ступень размера — по запомненному размеру (посёлок), а не по нынешнему.
        assertThat(snapshot.sight().rememberedCitySizeLevel(remembered)).isZero();
        assertThat(snapshot.sight().rememberedCityName(remembered)).isEqualTo("Carthage");
        assertThat(snapshot.sight().rememberedCityOwner(remembered)).isEqualTo(1);
        assertThat(snapshot.sight().rememberedCityPlayer(remembered)).isZero();
        assertThat(snapshot.sight().rememberedCityTile(remembered)).isEqualTo(at(20, 20));
        assertThat(snapshot.sight().knowsImprovement(0, at(21, 21), Job.MINE)).isFalse();
        assertThat(snapshot.sight().knownOwner(0, at(20, 20))).isEqualTo(1);
        assertThat(snapshot.sight().explored(0, at(20, 20))).isTrue();
        assertThat(snapshot.sight().visible(0, at(20, 20))).isFalse();
        assertThat(snapshot.sight().visible(1, at(20, 20))).isTrue();

        // Город разрушен, пока его не видят: память о нём остаётся.
        CityTransfer.raze(world, city);
        assertThat(world.vision().cityMemoryAt(0, at(20, 20))).isNotEqualTo(World.NONE);

        // Вернулся — видит, что есть: памяти больше нет.
        world.setUnitTile(scout, at(22, 20));
        assertThat(world.vision().cityMemoryAt(0, at(20, 20))).isEqualTo(World.NONE);
        assertThat(world.vision().knownImprovements(0, at(21, 21))).isEqualTo(world.tileImprovements(at(21, 21)));
        assertThat(MapSnapshot.of(world).sight().rememberedCityAt(0, at(20, 20))).isEqualTo(MapSnapshot.NONE);
    }

    @Test
    void worldMapTradeRevealsWhatTheGiverKnows() {
        World world = world();
        CityFounding.place(world, 1, at(10, 10), 1, "Carthage", true);
        int scout = world.addUnit(WARRIOR, 1, at(30, 30));
        world.setUnitTile(scout, at(32, 30));
        world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(VisionRules.giveMap(world, 1, 0, true)).isEqualTo(9);
        assertThat(world.vision().explored(0, at(10, 10))).isTrue();
        assertThat(world.vision().visible(0, at(10, 10))).isFalse();
        assertThat(world.vision().cityMemoryAt(0, at(10, 10))).isNotEqualTo(World.NONE);
        assertThat(world.vision().explored(0, at(30, 30))).isFalse();

        VisionRules.giveMap(world, 1, 0, false);
        assertThat(world.vision().explored(0, at(28, 30))).isTrue();
        assertThat(world.vision().explored(0, at(34, 30))).isTrue();
        // Своего обзора обмен не трогает.
        assertThat(world.vision().visible(0, at(21, 21))).isTrue();
    }

    @Test
    void withoutFogEverybodySeesEverything() {
        World world = world(new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2));
        world.addUnit(WARRIOR, 0, at(20, 20));

        assertThat(world.vision().fog()).isFalse();
        assertThat(world.vision().visible(1, at(20, 20))).isTrue();
        assertThat(world.vision().explored(0, at(0, 0))).isTrue();
        assertThat(MapSnapshot.of(world).sight().visible(0, at(0, 0))).isTrue();
        assertThat(VisionRules.giveMap(world, 0, 1, false)).isZero();
    }

    @Test
    void incrementalSightMatchesFullRecountAndIsDeterministic() {
        relief[at(20, 20)] = HILLS;
        relief[at(24, 24)] = MOUNTAINS;
        for (int tile = 0; tile < grid.tileCount(); tile += 7) {
            relief[tile] = tile % 3 == 0 ? HILLS : WorldMap.NONE;
        }
        ground[at(30, 30)] = COAST;
        long first = randomPlay(world(), 42);
        long second = randomPlay(world(), 42);
        assertThat(first).isEqualTo(second);
    }

    /** Случайные шаги, появления, гибели, захваты; после каждого действия сверяет обзор с пересчётом. */
    private long randomPlay(World world, long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        int[] counts = new int[2 * grid.tileCount()];
        int city = CityFounding.place(world, 1, at(16, 16), 3, "Carthage", true);
        for (int step = 0; step < 400; step++) {
            int action = random.nextInt(10);
            int tile = random.nextInt(grid.tileCount());
            if (action < 2 && !world.map().isWater(tile)) {
                world.addUnit(random.nextInt(UNITS.size()), random.nextInt(2), tile);
            } else if (action == 2 && world.units().slots() > 0) {
                int unit = random.nextInt(world.units().slots());
                if (world.units().exists(unit)) {
                    world.removeUnit(unit);
                }
            } else if (action == 3 && world.cities().count() > 0) {
                CityTransfer.capture(world, 0, 1 - world.cities().owner(0));
            } else if (action == 4 && world.cities().count() > 0) {
                CityBorders.setCulture(world, 0, world.cities().culture(0) + 5);
            } else if (action == 5 && world.units().slots() > 0) {
                int unit = random.nextInt(world.units().slots());
                if (world.units().exists(unit)) {
                    world.setUnitOwner(unit, 1 - world.units().owner(unit));
                }
            } else {
                for (int unit = 0; unit < world.units().slots(); unit++) {
                    if (world.units().exists(unit)) {
                        int[] table = grid.neighborTable();
                        int next = table[world.units().tile(unit) * grid.directions() + random.nextInt(grid.directions())];
                        if (next != DiamondGrid.NO_TILE && !world.map().isWater(next)) {
                            world.setUnitTile(unit, next);
                        }
                    }
                }
            }
            if (step == 300 && world.cities().count() > 0) {
                CityTransfer.raze(world, city);
            }
            for (int player = 0; player < 2; player++) {
                for (int t = 0; t < grid.tileCount(); t++) {
                    counts[player * grid.tileCount() + t] = world.vision().sightCount(player, t);
                }
            }
            long explored = VisionRules.exploredCount(world, 0) * 31L + VisionRules.exploredCount(world, 1);
            world.vision().rebuildVision();
            for (int player = 0; player < 2; player++) {
                for (int t = 0; t < grid.tileCount(); t++) {
                    assertThat(world.vision().sightCount(player, t)).as("step %d, player %d, tile %s", step, player,
                            grid.posAt(t)).isEqualTo(counts[player * grid.tileCount() + t]);
                    // Видимое всегда разведано.
                    assertThat(!world.vision().visible(player, t) || world.vision().explored(player, t)).isTrue();
                }
            }
            assertThat(VisionRules.exploredCount(world, 0) * 31L + VisionRules.exploredCount(world, 1))
                    .isEqualTo(explored);
        }
        long print = 17;
        for (int player = 0; player < 2; player++) {
            for (int t = 0; t < grid.tileCount(); t++) {
                print = print * 31 + (world.vision().explored(player, t) ? 1 : 0) + 2L * world.vision().sightCount(player, t)
                        + 7L * world.vision().knownImprovements(player, t) + 13L * world.vision().knownOwner(player, t);
            }
        }
        for (int memory = 0; memory < world.vision().cityMemoryCount(); memory++) {
            print = print * 31 + world.vision().cityMemoryTile(memory) * 3L + world.vision().cityMemorySize(memory);
        }
        return print;
    }
}
