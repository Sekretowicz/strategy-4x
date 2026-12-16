package dev.game4x.core.ai;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BarbarianRules;
import dev.game4x.core.mechanics.BarbarianRules.Camp;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.mechanics.UnitTurn;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;

/** Морские варвары: лагерь у моря спускает корабли, корабли охотятся на корабли игроков. */
class SeaBarbariansTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final int GALLEY = 1;
    private static final int FRIGATE = 2;
    private static final int BOAT = 4;
    private static final int LINER = 5;
    private static final Set<String> SEA = Set.of(UnitTags.TAG_SEA);
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("galley", 30, 1, 1, 3, 3, SEA, List.of(), List.of(), 0, "sailing", null),
            new UnitDef("frigate", 60, 30, 2, 4, 3, SEA, List.of(), List.of(), 0, "iron", null),
            // Уникальный корабль одной цивилизации: варварам не достаётся.
            new UnitDef("dromon", 60, 90, 2, 4, 3, SEA, List.of(), List.of(), 0, "sailing", Set.of("plain")),
            new UnitDef("boat", 10, 0, 1, 2, 3, SEA, List.of(), List.of()),
            new UnitDef("liner", 99, 100, 100, 2, 3, SEA, List.of(), List.of(), 0, "steel", null));
    private static final int SAILING = 0;
    private static final int IRON = 1;
    private static final List<TechDef> TECHS = List.of(new TechDef("sailing", "Sailing", 3, 0, List.of(), false),
            new TechDef("iron", "Iron Working", 3, 0, List.of(), false),
            new TechDef("steel", "Steel", 3, 0, List.of(), false));
    private static final CivDef PLAIN = new CivDef("plain", "Plain", "Plain", "Nobody", Set.of(), List.of(), List.of());
    /** Суша — левее этого столбца, правее — море. */
    private static final int SHORE = 20;

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final Pathfinder pathfinder = new Pathfinder(grid);
    private final Pathfinder.Scratch scratch = pathfinder.newScratch();

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    /**
     * Левая половина карты — суша, правая — море, и ещё пруд в одну клетку на суше. Два игрока: два
     * лагеря и два корабля варваров; корабль лагерь спускает каждый ход, сухопутных юнитов не получает.
     */
    private World world(int pond) {
        byte[] ground = new byte[grid.tileCount()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ground[tile] = (byte) (grid.x(tile) >= SHORE || tile == pond ? 1 : 0);
        }
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none.clone(), new byte[grid.tileCount()],
                Rivers.none(grid));
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1)
                .withBarbarians(new BarbarianParams("warrior", null, 100, 25, 4, 3, 0, 0, 2, 12, 0, 0, 0, 0, 20,
                        "galley", 1, 100));
        World world = new World(map, rules, UNITS, TECHS, List.of(PLAIN, PLAIN));
        // Живым считается игрок, у которого что-то есть.
        world.addUnit(0, 0, at(2, 30));
        world.addUnit(0, 1, at(2, 34));
        return world;
    }

    private void turn(World world, RandomGenerator random) {
        BarbarianAi.playTurn(world, pathfinder, scratch, random);
        UnitTurn.endTurn(world, pathfinder, scratch);
        BarbarianRules.endTurn(world, random);
    }

    private static void learn(World world, int tech) {
        world.players().learn(0, tech);
        world.players().learn(1, tech);
    }

    @Test
    void shipTypeIsTheStrongestSeaTypeMostPlayersKnow() {
        World world = world(GridTopology.NO_TILE);

        assertThat(BarbarianRules.shipType(world)).isEqualTo(World.NONE);
        world.players().learn(0, SAILING);
        assertThat(BarbarianRules.shipType(world)).as("half of the players is not enough").isEqualTo(World.NONE);
        world.players().learn(1, SAILING);
        assertThat(BarbarianRules.shipType(world)).as("the unique dromon is skipped").isEqualTo(GALLEY);
        learn(world, IRON);
        assertThat(BarbarianRules.shipType(world)).isEqualTo(FRIGATE);
    }

    @Test
    void onlyACampByTheSeaLaunchesShipsAndOnlyUpToTheLimit() {
        int pond = at(6, 6);
        World world = world(pond);
        learn(world, SAILING);
        RandomGenerator random = new SplittableRandom(3);
        int inland = at(5, 5);
        int coastal = at(19, 21);
        assertThat(BarbarianRules.placeCamp(world, inland)).isEqualTo(Camp.OK);
        assertThat(BarbarianRules.placeCamp(world, coastal)).isEqualTo(Camp.OK);

        assertThat(BarbarianRules.harbor(world, inland)).as("a pond is not a sea").isEqualTo(GridTopology.NO_TILE);
        assertThat(grid.distance(coastal, BarbarianRules.harbor(world, coastal))).isEqualTo(1);

        BarbarianRules.endTurn(world, random);
        assertThat(BarbarianRules.ships(world)).isEqualTo(1);
        assertThat(world.units().firstAt(pond)).isEqualTo(World.NONE);
        for (int n = 0; n < 6; n++) {
            turn(world, random);
        }
        assertThat(BarbarianRules.ships(world)).isEqualTo(2).isEqualTo(BarbarianRules.maxShips(world));
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().def(unit).tags().contains(UnitTags.TAG_SEA)) {
                assertThat(world.units().def(unit).id()).isEqualTo("galley");
                assertThat(world.map().isWater(world.units().tile(unit))).isTrue();
            }
        }
    }

    @Test
    void noShipsUntilTheirTechnologyIsKnown() {
        World world = world(GridTopology.NO_TILE);
        assertThat(BarbarianRules.placeCamp(world, at(19, 21))).isEqualTo(Camp.OK);

        BarbarianRules.endTurn(world, new SplittableRandom(3));

        assertThat(BarbarianRules.ships(world)).isZero();
    }

    @Test
    void shipHuntsDownAPlayerShipInRange() {
        World world = world(GridTopology.NO_TILE);
        RandomGenerator random = new SplittableRandom(5);
        int hunter = world.addUnit(FRIGATE, world.barbarianPlayer(), at(24, 20));
        int boat = world.addUnit(BOAT, 0, at(32, 20));

        for (int n = 0; n < 4 && world.units().exists(boat); n++) {
            turn(world, random);
        }

        assertThat(world.units().exists(boat)).isFalse();
        assertThat(world.units().exists(hunter)).isTrue();
    }

    @Test
    void shipKeepsOffAShipItCannotBeat() {
        World world = world(GridTopology.NO_TILE);
        RandomGenerator random = new SplittableRandom(5);
        int galley = world.addUnit(GALLEY, world.barbarianPlayer(), at(24, 20));
        int liner = world.addUnit(LINER, 0, at(26, 20));
        UnitOrders.fortify(world, liner);

        for (int n = 0; n < 10; n++) {
            turn(world, random);
            assertThat(world.map().isWater(world.units().tile(galley))).isTrue();
        }

        assertThat(world.units().exists(galley)).isTrue();
        assertThat(world.units().hitPoints(liner)).isEqualTo(3);
    }

    @Test
    void sameSeedSameSea() {
        long[] prints = new long[2];
        for (int run = 0; run < 2; run++) {
            World world = world(GridTopology.NO_TILE);
            learn(world, SAILING);
            RandomGenerator random = new SplittableRandom(11);
            assertThat(BarbarianRules.placeCamp(world, at(19, 21))).isEqualTo(Camp.OK);
            world.addUnit(BOAT, 0, at(30, 10));
            for (int n = 0; n < 20; n++) {
                turn(world, random);
            }
            for (int unit = 0; unit < world.units().slots(); unit++) {
                prints[run] = prints[run] * 31 + (world.units().exists(unit) ? world.units().tile(unit) + 1 : 0);
            }
        }
        assertThat(prints[0]).isEqualTo(prints[1]);
    }
}
