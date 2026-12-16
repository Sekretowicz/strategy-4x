package dev.game4x.core.mechanics;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.BarbarianRules.Camp;
import dev.game4x.core.mechanics.UnitMovement.Move;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Варвары: лагеря, их сторожа, разорение лагеря и типы юнитов, которыми варвары догоняют игроков. */
class BarbarianRulesTest {

    private static final byte COAST = 1;
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 10, Set.of(TerrainDef.TAG_WATER)));
    private static final int WARRIOR = 0;
    private static final int SWORDSMAN = 1;
    private static final int LEGIONARY = 2;
    private static final int INFANTRY = 3;
    private static final int SETTLER = 4;
    /** Цепочка как в Civ3: между общими типами стоит уникальный юнит одной цивилизации. */
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(), List.of("swordsman"), List.of()),
            new UnitDef("swordsman", 30, 3, 2, 1, 3, Set.of(), List.of("legionary"), List.of(), 0, "iron", null),
            new UnitDef("legionary", 30, 3, 3, 1, 3, Set.of(), List.of("infantry"), List.of(), 0, "iron",
                    Set.of("rome")),
            new UnitDef("infantry", 40, 4, 2, 1, 3, Set.of(), List.of(), List.of(), 0, "feudalism", null),
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(UnitTags.TAG_FOUNDS_CITY), List.of(), List.of(), 1));
    private static final int IRON = 0;
    private static final int FEUDALISM = 1;
    private static final List<TechDef> TECHS = List.of(new TechDef("iron", "Iron Working", 3, 0, List.of(), false),
            new TechDef("feudalism", "Feudalism", 6, 0, List.of("iron"), false));
    private static final CivDef PLAIN = new CivDef("plain", "Plain", "Plain", "Nobody", Set.of(), List.of(), List.of());
    /** Три игрока и 100% — три лагеря; за лагерь 25 золота; лагеря не ближе четырёх шагов. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2)
            .withBarbarians(new BarbarianParams("warrior", null, 100, 25, 4));

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final byte[] ground = new byte[grid.tileCount()];

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(GameRules rules) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none.clone(), new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, rules, UNITS, TECHS, List.of(PLAIN, PLAIN, PLAIN));
    }

    @Test
    void campComesWithAFortifiedGuardOwnedByNobodyAmongPlayers() {
        World world = world(RULES);

        assertThat(BarbarianRules.placeCamp(world, at(20, 20))).isEqualTo(Camp.OK);

        assertThat(world.barbarians().campCount()).isEqualTo(1);
        assertThat(world.barbarians().campAt(at(20, 20))).isZero();
        assertThat(world.barbarians().campAt(at(21, 21))).isEqualTo(World.NONE);
        int guard = world.units().firstAt(at(20, 20));
        assertThat(world.units().type(guard)).isEqualTo(WARRIOR);
        assertThat(world.units().owner(guard)).isEqualTo(world.barbarianPlayer()).isEqualTo(world.playerCount());
        assertThat(world.units().order(guard)).isEqualTo(UnitOrder.FORTIFY.ordinal());
        // Игрокам варвар не достаётся: ни в переборе юнитов, ни в конце хода.
        for (int player = 0; player < world.playerCount(); player++) {
            assertThat(UnitOrders.nextUnitToMove(world, player, World.NONE)).isEqualTo(World.NONE);
        }
        UnitTurn.endTurn(world);
        assertThat(world.units().exists(guard)).isTrue();
    }

    @Test
    void campNeedsFreeLandAwayFromPlayersAndOtherCamps() {
        ground[at(10, 10)] = COAST;
        World world = world(RULES);
        CityFounding.place(world, 0, at(30, 30), 1, "Town", false);
        world.addUnit(WARRIOR, 1, at(20, 10));

        assertThat(BarbarianRules.canPlaceCamp(world, at(10, 10))).isEqualTo(Camp.TERRAIN);
        assertThat(BarbarianRules.canPlaceCamp(world, at(30, 30))).isEqualTo(Camp.OWNED);
        assertThat(BarbarianRules.canPlaceCamp(world, at(31, 31))).isEqualTo(Camp.OWNED);
        assertThat(BarbarianRules.canPlaceCamp(world, at(20, 10))).isEqualTo(Camp.OCCUPIED);
        assertThat(BarbarianRules.canPlaceCamp(world, at(21, 11))).isEqualTo(Camp.OCCUPIED);
        assertThat(BarbarianRules.canPlaceCamp(world, at(22, 12))).isEqualTo(Camp.OK);

        assertThat(BarbarianRules.placeCamp(world, at(20, 20))).isEqualTo(Camp.OK);
        assertThat(BarbarianRules.canPlaceCamp(world, at(20, 20))).isEqualTo(Camp.TOO_CLOSE);
        assertThat(BarbarianRules.canPlaceCamp(world, at(23, 23))).isEqualTo(Camp.TOO_CLOSE);
        assertThat(BarbarianRules.canPlaceCamp(world, at(24, 24))).isEqualTo(Camp.OK);
        // Свои юниты варварам не помеха: лагерь можно поставить рядом со сторожем другого лагеря.
        assertThat(BarbarianRules.placeCamp(world, at(24, 24))).isEqualTo(Camp.OK);
        assertThat(BarbarianRules.placeCamp(world, at(10, 30))).isEqualTo(Camp.OK);
        assertThat(BarbarianRules.maxCamps(world)).isEqualTo(3);
        assertThat(BarbarianRules.canPlaceCamp(world, at(6, 20))).isEqualTo(Camp.LIMIT);
    }

    @Test
    void rulesWithoutBarbariansAllowNoCamps() {
        World world = world(new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2));

        assertThat(BarbarianRules.placeCamp(world, at(20, 20))).isEqualTo(Camp.NO_BARBARIANS);
        assertThat(world.barbarians().campCount()).isZero();
        assertThat(world.units().firstAt(at(20, 20))).isEqualTo(World.NONE);
    }

    @Test
    void unitEnteringAnEmptyCampDispersesItForGold() {
        World world = world(RULES);
        BarbarianRules.placeCamp(world, at(20, 20));
        BarbarianRules.placeCamp(world, at(30, 30));
        int guard = world.units().firstAt(at(20, 20));
        int warrior = world.addUnit(WARRIOR, 1, at(18, 18));
        UnitMovement.move(world, warrior, at(19, 19));
        world.units().setMoves(warrior, world.moveScale());

        // Пока сторож жив, в лагерь не войти.
        assertThat(UnitMovement.move(world, warrior, at(20, 20))).isEqualTo(Move.FOREIGN);
        assertThat(world.barbarians().campCount()).isEqualTo(2);

        world.removeUnit(guard);
        assertThat(UnitMovement.move(world, warrior, at(20, 20))).isEqualTo(Move.OK);

        assertThat(world.barbarians().campCount()).isEqualTo(1);
        assertThat(world.barbarians().campAt(at(20, 20))).isEqualTo(World.NONE);
        // Оставшийся лагерь занял освободившийся номер.
        assertThat(world.barbarians().campAt(at(30, 30))).isZero();
        assertThat(world.players().playerGold(1)).isEqualTo(25);
        assertThat(world.players().playerGold(0)).isZero();
    }

    @Test
    void barbariansNeitherDisperseTheirCampNorTakeCities() {
        World world = world(RULES);
        BarbarianRules.placeCamp(world, at(20, 20));
        int raider = world.addUnit(WARRIOR, world.barbarianPlayer(), at(21, 21));
        CityFounding.place(world, 0, at(30, 30), 1, "Town", false);
        int other = world.addUnit(WARRIOR, world.barbarianPlayer(), at(31, 31));

        assertThat(UnitMovement.move(world, raider, at(20, 20))).isEqualTo(Move.OK);
        assertThat(world.barbarians().campCount()).isEqualTo(1);

        assertThat(UnitMovement.canCapture(world, other, at(30, 30))).isFalse();
        assertThat(UnitMovement.move(world, other, at(30, 30))).isEqualTo(Move.FOREIGN);
        assertThat(world.cities().owner(0)).isZero();
    }

    @Test
    void barbariansTakeTheNextTypeWhenMostLivingPlayersKnowItsTech() {
        World world = world(RULES);
        for (int player = 0; player < 3; player++) {
            world.addUnit(SETTLER, player, at(4 + 4 * player, 4));
        }
        assertThat(BarbarianRules.unitType(world, WARRIOR)).isEqualTo(WARRIOR);

        // Один из трёх — мало, двое — больше половины.
        world.players().learn(0, IRON);
        assertThat(BarbarianRules.widelyKnown(world, IRON)).isFalse();
        assertThat(BarbarianRules.unitType(world, WARRIOR)).isEqualTo(WARRIOR);
        world.players().learn(1, IRON);
        assertThat(BarbarianRules.unitType(world, WARRIOR)).isEqualTo(SWORDSMAN);

        // Уникальный юнит той же технологии варварам не достаётся, а следующий общий — достаётся.
        world.players().learn(0, FEUDALISM);
        world.players().learn(1, FEUDALISM);
        assertThat(BarbarianRules.unitType(world, WARRIOR)).isEqualTo(INFANTRY);
        assertThat(BarbarianRules.unitType(world, LEGIONARY)).isEqualTo(INFANTRY);

        BarbarianRules.placeCamp(world, at(20, 20));
        assertThat(world.units().type(world.units().firstAt(at(20, 20)))).isEqualTo(INFANTRY);
    }

    @Test
    void deadPlayersDoNotCountTowardsTheMajority() {
        World world = world(RULES);
        world.addUnit(SETTLER, 0, at(4, 4));
        int last = world.addUnit(SETTLER, 1, at(8, 4));
        // Третьего игрока в мире нет вовсе: живых двое, технологию знает один — не большинство.
        world.players().learn(0, IRON);
        assertThat(world.playerAlive(2)).isFalse();
        assertThat(BarbarianRules.widelyKnown(world, IRON)).isFalse();

        world.removeUnit(last);
        assertThat(BarbarianRules.widelyKnown(world, IRON)).isTrue();
        assertThat(BarbarianRules.unitType(world, WARRIOR)).isEqualTo(SWORDSMAN);
    }
}
