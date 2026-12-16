package dev.game4x.core.mechanics;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.DiseaseParams;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.world.WorldEvents;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;

class DiseaseRulesTest {

    private static final byte FLOOD_PLAIN = 1;
    private static final byte JUNGLE = 2;
    /** Как в Civ3: джунгли и пойма болеют с силой 50, пойму лечит технология. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1),
            new TerrainDef("flood_plain", TerrainAxis.GROUND, "Flood Plain", 1, false, 3, 0, 0, 0,
                    Set.of(TerrainDef.TAG_CURABLE_DISEASE), 1, 0, 1, null, 50),
            new TerrainDef("jungle", TerrainAxis.COVER, "Jungle", 2, false, 1, 0, 0, 25, Set.of(), 0, 0, 1,
                    Job.CLEAR_WETLANDS, 50));
    private static final int WARRIOR = 0;
    private static final int WORKER = 1;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(WorkRules.TAG_CLEAR_WETLANDS), List.of(), List.of()));
    private static final List<TechDef> TECHS = List.of(
            new TechDef("sanitation", "Sanitation", 10, 0, List.of(), false, Set.of(TechDef.TAG_CURES_DISEASE)));
    private static final CivDef PLAIN = new CivDef("plain", "Plain", "Plain", "Nobody", Set.of(), List.of(), List.of());
    /** Шанс клетки силы 50 — 100 %: каждый бросок неудачный. */
    private static final DiseaseParams SURE = new DiseaseParams(1000, 200, 200);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];
    private final byte[] relief = new byte[grid.tileCount()];
    private final byte[] cover = new byte[grid.tileCount()];
    private final List<String> events = new ArrayList<>();

    DiseaseRulesTest() {
        Arrays.fill(relief, WorldMap.NONE);
        Arrays.fill(cover, WorldMap.NONE);
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(DiseaseParams disease) {
        WorldMap map = new WorldMap(grid, TERRAINS, ground, relief, cover, new byte[grid.tileCount()],
                Rivers.of(grid, List.of()));
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1)
                .withDisease(disease);
        World world = new World(map, rules, UNITS, TECHS, List.of(PLAIN, PLAIN));
        world.setEvents(new WorldEvents() {
            @Override
            public void diseaseStruck(int city) {
                events.add("city " + world.cities().name(city));
            }

            @Override
            public void unitDiseased(int unit) {
                events.add("unit " + unit);
            }
        });
        return world;
    }

    @Test
    void cityLosesOneCitizenATurnFromDiseaseInItsArea() {
        cover[at(22, 20)] = JUNGLE;
        cover[at(20, 22)] = JUNGLE;
        World world = world(SURE);
        int city = CityFounding.place(world, 0, at(20, 20), 4, "Ur", true);

        DiseaseRules.endTurn(world, RandomGenerator.of("L64X128MixRandom"));

        // Две больные клетки и верный бросок — всё равно один житель за ход.
        assertThat(world.cities().population(city)).isEqualTo(3);
        assertThat(events).containsExactly("city Ur");
    }

    @Test
    void townOfOneAndTownWithoutDiseaseAreSafe() {
        cover[at(22, 20)] = JUNGLE;
        World world = world(SURE);
        int small = CityFounding.place(world, 0, at(20, 20), 1, "Ur", true);
        int clean = CityFounding.place(world, 0, at(30, 20), 5, "Uruk", false);

        DiseaseRules.endTurn(world, RandomGenerator.of("L64X128MixRandom"));

        assertThat(world.cities().population(small)).isEqualTo(1);
        assertThat(world.cities().population(clean)).isEqualTo(5);
        assertThat(events).isEmpty();
    }

    @Test
    void techCuresFloodPlainButNotJungle() {
        ground[at(22, 20)] = FLOOD_PLAIN;
        cover[at(32, 20)] = JUNGLE;
        ground[at(22, 30)] = FLOOD_PLAIN;
        World world = world(SURE);
        world.players().learn(0, 0);
        int river = CityFounding.place(world, 0, at(20, 20), 4, "Ur", true);
        int jungle = CityFounding.place(world, 0, at(30, 20), 4, "Uruk", false);
        // У второго игрока технологии нет: его пойма болеет.
        int theirs = CityFounding.place(world, 1, at(20, 30), 4, "Kish", true);
        assertThat(DiseaseRules.strength(world, at(22, 20), true)).isZero();
        assertThat(DiseaseRules.strength(world, at(22, 20), false)).isEqualTo(50);

        DiseaseRules.endTurn(world, RandomGenerator.of("L64X128MixRandom"));

        assertThat(world.cities().population(river)).isEqualTo(4);
        assertThat(world.cities().population(jungle)).isEqualTo(3);
        assertThat(world.cities().population(theirs)).isEqualTo(3);
    }

    @Test
    void chanceIsBaseTimesStrengthTimesTiles() {
        cover[at(22, 20)] = JUNGLE;
        cover[at(20, 22)] = JUNGLE;
        cover[at(18, 20)] = JUNGLE;
        // 10 ‰ × (3 × 50 %) × 100 % = 1,5 % = 150 000 из 10 000 000.
        World world = world(new DiseaseParams(10, 100, 100));
        int city = CityFounding.place(world, 0, at(20, 20), 4, "Ur", true);

        DiseaseRules.endTurn(world, new Fixed(150_000));
        assertThat(world.cities().population(city)).isEqualTo(4);
        DiseaseRules.endTurn(world, new Fixed(149_999));
        assertThat(world.cities().population(city)).isEqualTo(3);
    }

    @Test
    void unitDiesOnlyAfterStandingAWholeTurnOutsideCities() {
        cover[at(20, 20)] = JUNGLE;
        cover[at(24, 20)] = JUNGLE;
        cover[at(30, 20)] = JUNGLE;
        World world = world(SURE);
        int resting = world.addUnit(WARRIOR, 0, at(20, 20));
        int walking = world.addUnit(WARRIOR, 0, at(24, 20));
        world.units().setMoves(walking, 0);
        CityFounding.place(world, 0, at(30, 20), 1, "Ur", true);
        int garrison = world.addUnit(WARRIOR, 0, at(30, 20));
        // Невоенный юнит не болеет, даже простояв ход на джунглях.
        int idleWorker = world.addUnit(WORKER, 0, at(20, 20));

        DiseaseRules.endTurn(world, RandomGenerator.of("L64X128MixRandom"));

        assertThat(world.units().exists(resting)).isFalse();
        assertThat(world.units().exists(walking)).isTrue();
        assertThat(world.units().exists(garrison)).isTrue();
        assertThat(world.units().exists(idleWorker)).isTrue();
        assertThat(events).containsExactly("unit " + resting);
    }

    @Test
    void noDiseaseWithoutNumbers() {
        cover[at(22, 20)] = JUNGLE;
        cover[at(20, 20)] = JUNGLE;
        World world = world(DiseaseParams.NONE);
        int city = CityFounding.place(world, 0, at(30, 20), 4, "Ur", true);
        int unit = world.addUnit(WARRIOR, 0, at(20, 20));

        DiseaseRules.endTurn(world, new Fixed(0));

        assertThat(world.cities().population(city)).isEqualTo(4);
        assertThat(world.units().exists(unit)).isTrue();
    }

    /** Генератор, у которого каждый бросок — одно и то же число. */
    private record Fixed(long value) implements RandomGenerator {
        @Override
        public long nextLong() {
            return value;
        }

        @Override
        public long nextLong(long bound) {
            return value;
        }
    }
}
