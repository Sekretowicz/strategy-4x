package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BombardParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.BombardRules.Bombard;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;

/** Обстрел и ракеты: выстрелы без ответа, нелетальность, расходуемая ракета, ракетоносец. */
class BombardRulesTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 0, Set.of()),
            new TerrainDef("coast", TerrainAxis.GROUND, "Coast", 1, false, 1, 0, 2, 0, Set.of(TerrainDef.TAG_WATER)));
    private static final int ARTILLERY = 0;
    private static final int CRUISE = 1;
    private static final int SPEARMAN = 2;
    private static final int SUBMARINE = 3;
    private static final int TACTICAL = 4;
    private static final int GALLEY = 5;
    private static final int FRIGATE = 6;
    private static final Set<String> MISSILE = Set.of(BombardRules.TAG_ONE_SHOT, BombardRules.TAG_LETHAL_LAND,
            BombardRules.TAG_LETHAL_SEA);
    private static final List<UnitDef> UNITS = List.of(
            // Числа Conquests: артиллерия 12 / 2 / 2, крылатая ракета 16 / 4 / 3.
            new UnitDef("artillery", 80, 0, 0, 1, 3, Set.of(), List.of(), List.of(), 0, null, null, 0, 0, 0, 12, 2, 2),
            new UnitDef("cruise_missile", 60, 0, 0, 1, 3, MISSILE, List.of(), List.of(), 0, null, null, 0, 0, 0,
                    16, 4, 3),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("submarine", 140, 8, 4, 5, 3, Set.of(UnitTags.TAG_SEA, TransportRules.TAG_CARRIES_MISSILES),
                    List.of(), List.of(), 0, null, null, 1),
            new UnitDef("tactical_missile", 90, 0, 0, 1, 3, Set.of(BombardRules.TAG_ONE_SHOT,
                    BombardRules.TAG_LETHAL_LAND, BombardRules.TAG_LETHAL_SEA, TransportRules.TAG_TACTICAL),
                    List.of(), List.of(), 0, null, null, 0, 0, 0, 16, 4, 1),
            new UnitDef("galley", 30, 1, 1, 3, 3, Set.of(UnitTags.TAG_SEA), List.of(), List.of(), 0, null, null, 2),
            new UnitDef("frigate", 60, 2, 2, 5, 3, Set.of(UnitTags.TAG_SEA), List.of(), List.of()));
    private static final int PALACE = 0;
    private static final int TEMPLE = 1;
    private static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("palace", 100, 0, 1, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_CAPITAL), List.of()),
            new BuildingDef("temple", 30, 1, 2, Set.of(BuildingDef.TAG_BUILDABLE), List.of()));
    /** Защита построек и жителей — 16, как в Civ3; прибавок города и укрепления нет, чтобы шансы считались в уме. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            0, 0, 0, 0, 1).withBombard(new BombardParams(16, 16));
    private static final int SEA_FROM = 28;
    private static final int SEA_TO = 36;

    private final DiamondGrid grid = new DiamondGrid(60, 60, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    /** Кубики: дробный бросок всегда {@code roll} (от 0 до 1), выбор из нескольких — всегда {@code pick}. */
    private static RandomGenerator dice(double roll, int pick) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                return 0;
            }

            @Override
            public double nextDouble() {
                return roll;
            }

            @Override
            public int nextInt(int bound) {
                return Math.min(pick, bound - 1);
            }
        };
    }

    private static RandomGenerator hit() {
        return dice(0, 0);
    }

    private static RandomGenerator miss() {
        return dice(0.999, 0);
    }

    private World world() {
        byte[] ground = new byte[grid.tileCount()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            ground[tile] = (byte) (grid.x(tile) >= SEA_FROM && grid.x(tile) < SEA_TO ? 1 : 0);
        }
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, ground, none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        World world = new World(map, RULES, UNITS, List.of(), Arrays.asList(new CivDef[2]), BUILDINGS);
        CityFounding.place(world, 0, at(10, 10), 3, "Home", true);
        CityFounding.place(world, 1, at(20, 10), 3, "Rival", true);
        DiplomacyRules.declareWar(world, 0, 1);
        return world;
    }

    @Test
    void artilleryWoundsButNeverKills() {
        World world = world();
        int gun = world.addUnit(ARTILLERY, 0, at(14, 10));
        int target = world.addUnit(SPEARMAN, 1, at(16, 10));
        world.units().setOrder(target, UnitOrder.FORTIFY.ordinal(), World.NONE, 0);
        BombardRules.Result result = new BombardRules.Result();

        // Сила 12 против защиты 2: шанс выстрела 12 / 14.
        assertThat(BombardRules.hitPermille(world, gun, at(16, 10))).isEqualTo(857);
        assertThat(BombardRules.bombard(world, gun, at(16, 10), hit(), result)).isEqualTo(Bombard.OK);

        assertThat(result.shots).isEqualTo(2);
        assertThat(result.unitHits).isEqualTo(2);
        assertThat(result.unitsKilled).isZero();
        assertThat(world.units().hitPoints(target)).isEqualTo(1);
        // Стрелок цел, стоит на месте и в этом ходу больше не стреляет; раненый в поле выбит из укрытия.
        assertThat(world.units().tile(gun)).isEqualTo(at(14, 10));
        assertThat(world.units().order(target)).isEqualTo(UnitOrder.NONE.ordinal());
        assertThat(BombardRules.canBombard(world, gun, at(16, 10))).isEqualTo(Bombard.NO_MOVES);

        // Со следующего хода добивать нечем: юнит с одним очком обычному обстрелу не цель, улучшений нет.
        UnitTurn.endTurn(world);
        world.units().setHitPoints(target, 1);
        assertThat(BombardRules.hitPermille(world, gun, at(16, 10))).isEqualTo(-1);
        BombardRules.bombard(world, gun, at(16, 10), hit(), result);
        assertThat(result.hit()).isFalse();
        assertThat(world.units().exists(target)).isTrue();
    }

    @Test
    void missedShotsChangeNothing() {
        World world = world();
        int gun = world.addUnit(ARTILLERY, 0, at(14, 10));
        int target = world.addUnit(SPEARMAN, 1, at(16, 10));
        BombardRules.Result result = new BombardRules.Result();

        BombardRules.bombard(world, gun, at(16, 10), miss(), result);

        assertThat(result.hit()).isFalse();
        assertThat(world.units().hitPoints(target)).isEqualTo(3);
        assertThat(world.units().moves(gun)).isZero();
    }

    @Test
    void bombardNeedsRangeAndSomethingForeign() {
        World world = world();
        int gun = world.addUnit(ARTILLERY, 0, at(14, 10));
        int spearman = world.addUnit(SPEARMAN, 0, at(12, 10));
        world.addUnit(SPEARMAN, 1, at(24, 10));
        world.addUnit(SPEARMAN, 0, at(15, 11));

        assertThat(BombardRules.canBombard(world, spearman, at(13, 11))).isEqualTo(Bombard.CANNOT);
        assertThat(BombardRules.canBombard(world, gun, at(14, 10))).isEqualTo(Bombard.TOO_FAR);
        assertThat(BombardRules.canBombard(world, gun, at(24, 10))).isEqualTo(Bombard.TOO_FAR);
        // Свои юниты и пустая ничья клетка — не цель.
        assertThat(BombardRules.canBombard(world, gun, at(15, 11))).isEqualTo(Bombard.NO_TARGET);
        assertThat(BombardRules.canBombard(world, gun, at(13, 11))).isEqualTo(Bombard.NO_TARGET);
        DiplomacyRules.lock(world, 0, 1, false);
        world.addUnit(SPEARMAN, 1, at(16, 10));
        assertThat(BombardRules.canBombard(world, gun, at(16, 10))).isEqualTo(Bombard.ALLY);
    }

    @Test
    void cruiseMissileKillsAndIsSpent() {
        World world = world();
        int missile = world.addUnit(CRUISE, 0, at(12, 10));
        int target = world.addUnit(SPEARMAN, 1, at(20, 10));
        BombardRules.Result result = new BombardRules.Result();

        // Дальность четыре клетки: до города соперника — ровно столько.
        assertThat(grid.distance(at(12, 10), at(20, 10))).isEqualTo(4);
        assertThat(BombardRules.bombard(world, missile, at(20, 10), hit(), result)).isEqualTo(Bombard.OK);

        assertThat(result.shots).isEqualTo(3);
        assertThat(result.unitsKilled).isEqualTo(1);
        assertThat(result.spent).isTrue();
        assertThat(world.units().exists(target)).isFalse();
        assertThat(world.units().exists(missile)).isFalse();
        // Город остался за хозяином: обстрел клеток не занимает.
        assertThat(world.cities().owner(world.cityAt(at(20, 10)))).isEqualTo(1);
    }

    @Test
    void emptyCityLosesCitizensAndBuildingsButNotThePalace() {
        World world = world();
        int city = world.cityAt(at(20, 10));
        world.addBuilding(city, TEMPLE);
        BombardRules.Result result = new BombardRules.Result();

        // Выпали жители: три выстрела, но последнего жителя город не теряет.
        BombardRules.bombard(world, world.addUnit(CRUISE, 0, at(12, 10)), at(20, 10), dice(0, 0), result);
        assertThat(result.citizens).isEqualTo(2);
        assertThat(world.cities().population(city)).isEqualTo(1);

        // Выпали постройки, и из них — храм (вторая по списку): он уничтожен, следующие выстрелы — мимо.
        BombardRules.bombard(world, world.addUnit(CRUISE, 0, at(12, 10)), at(20, 10), dice(0, 1), result);
        assertThat(result.buildings).isEqualTo(1);
        assertThat(world.cities().hasBuilding(city, TEMPLE)).isFalse();
        assertThat(world.cities().hasBuilding(city, PALACE)).isTrue();
    }

    @Test
    void emptyTileLosesFieldAndRoadButKeepsTheFortress() {
        World world = world();
        int tile = at(20, 12);
        assertThat(world.tileOwner(tile)).isEqualTo(1);
        world.setTileImprovements(tile, Job.FORTRESS.addTo(Job.MINE.addTo(Job.ROAD.code())));
        BombardRules.Result result = new BombardRules.Result();

        BombardRules.bombard(world, world.addUnit(CRUISE, 0, at(14, 12)), tile, hit(), result);

        assertThat(result.improvements).isEqualTo(2);
        assertThat(world.tileImprovements(tile)).isEqualTo(Job.FORTRESS.code());
        // Клетка с любым улучшением — цель, даже если уничтожить на ней уже нечего; голая клетка — нет.
        int missile = world.addUnit(CRUISE, 0, at(14, 12));
        assertThat(BombardRules.canBombard(world, missile, tile)).isEqualTo(Bombard.OK);
        world.setTileImprovements(tile, 0);
        assertThat(BombardRules.canBombard(world, missile, tile)).isEqualTo(Bombard.NO_TARGET);
    }

    @Test
    void unarmedUnitsOnABareTileAreNotATarget() {
        World world = world();
        int tile = at(16, 30);
        assertThat(world.tileOwner(tile)).isEqualTo(World.NONE);
        int missile = world.addUnit(CRUISE, 0, at(14, 30));

        // Чужая пушка без атаки и защиты на голой ничьей клетке — не цель; с копейщиком рядом — цель.
        world.addUnit(ARTILLERY, 1, tile);
        assertThat(BombardRules.canBombard(world, missile, tile)).isEqualTo(Bombard.NO_TARGET);
        world.addUnit(SPEARMAN, 1, tile);
        assertThat(BombardRules.canBombard(world, missile, tile)).isEqualTo(Bombard.OK);
    }

    @Test
    void bombardingAPeacefulNeighbourDeclaresWar() {
        World world = world();
        DiplomacyRules.makePeace(world, 0, 1);
        int gun = world.addUnit(ARTILLERY, 0, at(14, 10));
        world.addUnit(SPEARMAN, 1, at(16, 10));
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();

        BombardRules.bombard(world, gun, at(16, 10), miss(), null);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }

    @Test
    void submarineCarriesOnlyTacticalMissilesAndTheyFireFromItsDeck() {
        World world = world();
        CityFounding.place(world, 0, at(27, 11), 3, "Port", false);
        int submarine = world.addUnit(SUBMARINE, 0, at(27, 11));
        int galley = world.addUnit(GALLEY, 0, at(27, 11));
        int tactical = world.addUnit(TACTICAL, 0, at(27, 11));
        int cruise = world.addUnit(CRUISE, 0, at(27, 11));
        int spearman = world.addUnit(SPEARMAN, 0, at(27, 11));

        assertThat(TransportRules.canBoard(world, cruise, submarine)).isEqualTo(TransportRules.Board.CANNOT);
        assertThat(TransportRules.canBoard(world, spearman, submarine)).isEqualTo(TransportRules.Board.CANNOT);
        assertThat(TransportRules.board(world, tactical, submarine)).isEqualTo(TransportRules.Board.OK);
        // Обычный транспорт берёт любых сухопутных, ракету тоже.
        assertThat(TransportRules.board(world, cruise, galley)).isEqualTo(TransportRules.Board.OK);

        assertThat(UnitMovement.move(world, submarine, at(28, 10))).isEqualTo(UnitMovement.Move.OK);
        assertThat(UnitMovement.move(world, galley, at(28, 10))).isEqualTo(UnitMovement.Move.OK);
        int frigate = world.addUnit(FRIGATE, 1, at(32, 10));
        assertThat(world.units().tile(tactical)).isEqualTo(at(28, 10));

        // В море с борта стреляет только тактическая ракета.
        assertThat(BombardRules.canBombard(world, cruise, at(32, 10))).isEqualTo(Bombard.FROM_SHIP);
        assertThat(BombardRules.bombard(world, tactical, at(32, 10), hit(), null)).isEqualTo(Bombard.OK);
        assertThat(world.units().hitPoints(frigate)).isEqualTo(2);
        assertThat(world.units().exists(tactical)).isFalse();
        assertThat(world.units().cargoCount(submarine)).isZero();
    }
}
