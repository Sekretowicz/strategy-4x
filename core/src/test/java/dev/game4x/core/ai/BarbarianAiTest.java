package dev.game4x.core.ai;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BarbarianRules;
import dev.game4x.core.mechanics.BarbarianRules.Camp;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CombatRules;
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

/** Варвары по ходам: лагеря появляются и копят отряд, отряд идёт в набег, грабит и разоряет, лагеря восстают. */
class BarbarianAiTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 0, 0, 10, Set.of(), 1, 1, 1));
    private static final int WARRIOR = 0;
    private static final int SWORDSMAN = 1;
    private static final int HORSEMAN = 2;
    private static final int SPEARMAN = 3;
    private static final int SETTLER = 4;
    private static final int CHAMPION = 5;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitTags.TAG_PILLAGE), List.of("swordsman"), List.of()),
            new UnitDef("swordsman", 30, 3, 2, 1, 3, Set.of(UnitTags.TAG_PILLAGE), List.of(), List.of(), 0, "iron",
                    null),
            new UnitDef("horseman", 30, 2, 1, 2, 3, Set.of(UnitTags.TAG_PILLAGE), List.of(), List.of(), 0, "riding",
                    null),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("settler", 30, 0, 0, 1, 3, Set.of(UnitTags.TAG_FOUNDS_CITY), List.of(), List.of(), 1),
            new UnitDef("champion", 99, 100, 100, 1, 3, Set.of(), List.of(), List.of()));
    private static final int IRON = 0;
    private static final List<TechDef> TECHS = List.of(new TechDef("iron", "Iron Working", 3, 0, List.of(), false),
            new TechDef("riding", "Horseback Riding", 3, 0, List.of(), false));
    private static final CivDef PLAIN = new CivDef("plain", "Plain", "Plain", "Nobody", Set.of(), List.of(), List.of());

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    private final Pathfinder pathfinder = new Pathfinder(grid);
    private final Pathfinder.Scratch scratch = pathfinder.newScratch();

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    /**
     * Два игрока — два лагеря, за лагерь 25 золота, лагеря не ближе четырёх шагов. Отряд — двое сверх
     * сторожа, цель ищут за 12 шагов, варвар уносит пятую часть казны.
     *
     * @param campTurns       раз во сколько ходов появляется лагерь (с третьего хода); ноль — не появляются
     * @param unitTurns       раз во сколько ходов лагерь получает юнита; ноль — не получает
     * @param uprisingPercent доля восстающих лагерей; восставший сразу получает четверых
     */
    private World world(int campTurns, int unitTurns, int uprisingPercent) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none.clone(),
                new byte[grid.tileCount()], Rivers.none(grid));
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1)
                .withBarbarians(new BarbarianParams("warrior", "horseman", 100, 25, 4, 3, campTurns, unitTurns, 2, 12,
                        50, uprisingPercent, 4, 0, 20));
        return new World(map, rules, UNITS, TECHS, List.of(PLAIN, PLAIN));
    }

    /** Ход варваров и конец хода мира — в том порядке, в каком их зовёт игра. */
    private void turn(World world, RandomGenerator random) {
        BarbarianAi.playTurn(world, pathfinder, scratch, random);
        UnitTurn.endTurn(world, pathfinder, scratch);
        BarbarianRules.endTurn(world, random);
    }

    private static int barbarians(World world) {
        int count = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            count += world.units().exists(unit) && world.units().owner(unit) == world.barbarianPlayer() ? 1 : 0;
        }
        return count;
    }

    /** Первый по номеру варвар, стоящий не в этом лагере, или {@link World#NONE}. */
    private static int raider(World world, int campTile) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == world.barbarianPlayer()
                    && world.units().tile(unit) != campTile) {
                return unit;
            }
        }
        return World.NONE;
    }

    /** Лагерь на клетке и ещё столько юнитов в нём сверх сторожа. */
    private static void camp(World world, int tile, int extra) {
        assertThat(BarbarianRules.placeCamp(world, tile)).isEqualTo(Camp.OK);
        for (int n = 0; n < extra; n++) {
            UnitOrders.fortify(world, world.addUnit(WARRIOR, world.barbarianPlayer(), tile));
        }
    }

    /**
     * Предел числа варваров: по одному на игрока и по одному на 400 клеток суши — на этой карте из 800 клеток
     * луга четверо. Лагерь копит отряд и восстаёт только до предела, новых лагерей сверх него не появляется.
     */
    @Test
    void barbariansStopAtTheUnitLimit() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none.clone(),
                new byte[grid.tileCount()], Rivers.none(grid));
        GameRules rules = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2, 25, 0, 50, 100, 1)
                .withBarbarians(new BarbarianParams("warrior", "horseman", 200, 25, 4, 3, 1, 1, 10, 12,
                        50, 100, 6, 0, 20, null, 0, 0, 1, 400));
        World world = new World(map, rules, UNITS, TECHS, List.of(PLAIN, PLAIN));
        assertThat(BarbarianRules.maxUnits(world)).isEqualTo(2 + grid.tileCount() / 400);
        RandomGenerator random = new SplittableRandom(3);
        camp(world, at(20, 20), 0);

        for (int n = 0; n < 12; n++) {
            turn(world, random);
            assertThat(world.units().countOf(world.barbarianPlayer())).isEqualTo(barbarians(world))
                    .isLessThanOrEqualTo(BarbarianRules.maxUnits(world));
        }
        assertThat(barbarians(world)).isEqualTo(BarbarianRules.maxUnits(world));
        assertThat(BarbarianRules.room(world)).isZero();
        // Без предела тот же лагерь копил бы дальше.
        assertThat(BarbarianRules.maxUnits(world(0, 1, 0))).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void campsAppearFromTheFirstCampTurnUpToTheLimit() {
        World world = world(1, 0, 0);
        RandomGenerator random = new SplittableRandom(7);

        turn(world, random);
        assertThat(world.turn()).isEqualTo(2);
        assertThat(world.barbarians().campCount()).isZero();
        turn(world, random);
        assertThat(world.barbarians().campCount()).isEqualTo(1);
        turn(world, random);
        turn(world, random);
        assertThat(world.barbarians().campCount()).isEqualTo(2).isEqualTo(BarbarianRules.maxCamps(world));
        for (int camp = 0; camp < world.barbarians().campCount(); camp++) {
            assertThat(BarbarianRules.squad(world, world.barbarians().campTile(camp))).isEqualTo(1);
        }
    }

    @Test
    void campGathersASquadAndStopsWhenItIsFull() {
        World world = world(0, 2, 0);
        RandomGenerator random = new SplittableRandom(7);
        camp(world, at(20, 20), 0);

        turn(world, random);
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(1);
        turn(world, random);
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(2);
        for (int n = 0; n < 10; n++) {
            turn(world, random);
        }
        // Городов в мире нет: отряд из двоих и сторожа ждёт в лагере и больше не растёт.
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(3);
        assertThat(barbarians(world)).isEqualTo(3);
    }

    @Test
    void fullSquadRaidsAnUndefendedCityAndLeavesWithGold() {
        World world = world(0, 0, 0);
        RandomGenerator random = new SplittableRandom(7);
        int city = CityFounding.place(world, 0, at(26, 26), 3, "Town", false);
        // Вся торговля — в науку: казна сама не растёт, и видно, сколько унесли.
        world.players().setPlayerScienceRate(0, 100);
        world.players().setPlayerGold(0, 100);
        camp(world, at(20, 20), 2);
        int guard = world.units().firstAt(at(20, 20));

        BarbarianAi.playTurn(world, pathfinder, scratch, random);

        // Двое вышли к городу, сторож остался укреплённым в лагере.
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(1);
        assertThat(world.units().order(guard)).isEqualTo(UnitOrder.FORTIFY.ordinal());
        int raider = raider(world, at(20, 20));
        assertThat(world.units().order(raider)).isEqualTo(UnitOrder.RAID.ordinal());
        assertThat(world.units().goal(raider)).isEqualTo(at(26, 26));

        for (int n = 0; n < 10; n++) {
            turn(world, random);
        }
        // Каждый унёс пятую часть того, что было в казне, и исчез; город остался владельцу.
        assertThat(world.players().playerGold(0)).isEqualTo(64);
        assertThat(barbarians(world)).isEqualTo(1);
        assertThat(world.cities().owner(city)).isZero();
        assertThat(world.cities().population(city)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void sackTakesShieldsThenPeopleWhenThereIsNoGold() {
        World world = world(0, 0, 0);
        int city = CityFounding.place(world, 0, at(26, 26), 2, "Town", false);
        world.cities().setShieldStock(city, 9);
        int barbarians = world.barbarianPlayer();

        assertThat(BarbarianRules.sack(world, world.addUnit(WARRIOR, barbarians, at(25, 25)), at(26, 26)))
                .isEqualTo(BarbarianRules.Loot.PRODUCTION);
        assertThat(world.cities().shieldStock(city)).isZero();
        assertThat(BarbarianRules.sack(world, world.addUnit(WARRIOR, barbarians, at(25, 25)), at(26, 26)))
                .isEqualTo(BarbarianRules.Loot.POPULATION);
        assertThat(world.cities().population(city)).isEqualTo(1);
        assertThat(BarbarianRules.sack(world, world.addUnit(WARRIOR, barbarians, at(25, 25)), at(26, 26)))
                .isEqualTo(BarbarianRules.Loot.NOTHING);
        assertThat(world.cities().population(city)).isEqualTo(1);
        assertThat(barbarians(world)).isZero();

        // В город с защитником не войти и его не ограбить; игрок грабить не умеет.
        world.addUnit(SPEARMAN, 0, at(26, 26));
        int late = world.addUnit(WARRIOR, barbarians, at(25, 25));
        assertThat(BarbarianRules.sack(world, late, at(26, 26))).isEqualTo(BarbarianRules.Loot.CANNOT);
        assertThat(BarbarianRules.canSack(world, world.addUnit(WARRIOR, 1, at(27, 27)), at(26, 26))).isFalse();
    }

    @Test
    void squadTooWeakForTheCityPillagesTheLandInstead() {
        World world = world(0, 0, 0);
        RandomGenerator random = new SplittableRandom(7);
        int city = CityFounding.place(world, 0, at(26, 26), 3, "Town", false);
        world.players().setPlayerScienceRate(0, 100);
        world.players().setPlayerGold(0, 100);
        for (int n = 0; n < 3; n++) {
            UnitOrders.fortify(world, world.addUnit(SPEARMAN, 0, at(26, 26)));
        }
        world.setTileImprovements(at(22, 24), Job.MINE.addTo(0));
        camp(world, at(20, 20), 2);
        assertThat(CombatRules.defensePower(world, at(26, 26))).isGreaterThan(2 * 3);

        BarbarianAi.playTurn(world, pathfinder, scratch, random);
        // Двое вышли из лагеря, но цели-города у них нет: они пошли разорять.
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(1);
        assertThat(world.units().goal(raider(world, at(20, 20)))).isEqualTo(World.NONE);
        for (int n = 0; n < 10; n++) {
            turn(world, random);
        }

        assertThat(world.tileImprovements(at(22, 24))).isZero();
        assertThat(world.players().playerGold(0)).isEqualTo(100);
        assertThat(world.cities().population(city)).isGreaterThanOrEqualTo(3);
        // Разорять больше нечего: набег кончился, оба ушли; в лагере остался сторож.
        assertThat(barbarians(world)).isEqualTo(1);
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(1);
    }

    /**
     * Городу отряд не по силам, а разорять нечего: отряд не выходит, а ждёт в лагере. Вышедший без цели и без
     * добычи стоял бы у города без дела, и вся земля вокруг была бы опасной для рабочих.
     */
    @Test
    void squadWithNothingToTakeWaitsInTheCamp() {
        World world = world(0, 0, 0);
        RandomGenerator random = new SplittableRandom(7);
        CityFounding.place(world, 0, at(26, 26), 3, "Town", false);
        for (int n = 0; n < 3; n++) {
            UnitOrders.fortify(world, world.addUnit(SPEARMAN, 0, at(26, 26)));
        }
        camp(world, at(20, 20), 2);

        for (int n = 0; n < 5; n++) {
            turn(world, random);
        }

        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(3);
        assertThat(raider(world, at(20, 20))).isEqualTo(World.NONE);

        // Появилась добыча — отряд выходит её разорять.
        world.setTileImprovements(at(22, 24), Job.MINE.addTo(0));
        BarbarianAi.playTurn(world, pathfinder, scratch, random);
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(1);
    }

    @Test
    void newUnitTypeRaisesCampsAndTheHordeAttacksWhateverTheOdds() {
        World world = world(0, 0, 100);
        RandomGenerator random = new SplittableRandom(7);
        world.addUnit(SETTLER, 1, at(4, 4));
        CityFounding.place(world, 0, at(26, 26), 3, "Town", false);
        for (int n = 0; n < 3; n++) {
            UnitOrders.fortify(world, world.addUnit(SPEARMAN, 0, at(26, 26)));
        }
        camp(world, at(20, 20), 0);

        // Первый конец хода только запоминает, чем варвары воюют; повода для восстания нет.
        turn(world, random);
        turn(world, random);
        assertThat(barbarians(world)).isEqualTo(1);
        assertThat(world.barbarians().campUprising(0)).isZero();

        world.players().learn(0, IRON);
        world.players().learn(1, IRON);
        UnitTurn.endTurn(world, pathfinder, scratch);
        BarbarianRules.endTurn(world, random);

        assertThat(world.barbarians().campUprising(0)).isEqualTo(World.CAMP_RISEN);
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(5);
        int risen = world.units().next(world.units().firstAt(at(20, 20)));
        assertThat(world.units().type(risen)).isEqualTo(SWORDSMAN);

        BarbarianAi.playTurn(world, pathfinder, scratch, random);

        // Орда слабее гарнизона, но идёт на город, а не разорять; сторож остаётся.
        assertThat(world.barbarians().campUprising(0)).isZero();
        assertThat(BarbarianRules.squad(world, at(20, 20))).isEqualTo(1);
        assertThat(world.units().order(risen)).isEqualTo(UnitOrder.RAID.ordinal());
        assertThat(world.units().goal(risen)).isEqualTo(at(26, 26));
        assertThat(world.units().orderJob(risen)).isEqualTo(1);
        // Второй раз по тому же поводу лагерь не восстаёт.
        turn(world, random);
        assertThat(world.barbarians().campUprising(0)).isZero();
    }

    @Test
    void killingTheLastGuardDispersesTheCamp() {
        World world = world(0, 0, 0);
        camp(world, at(20, 20), 0);
        int champion = world.addUnit(CHAMPION, 1, at(21, 21));

        CombatRules.attack(world, champion, at(20, 20), new SplittableRandom(1));

        assertThat(world.units().tile(champion)).isEqualTo(at(20, 20));
        assertThat(world.barbarians().campCount()).isZero();
        assertThat(world.players().playerGold(1)).isEqualTo(25);
    }

    @Test
    void sameSeedGivesTheSameGame() {
        assertThat(play(11)).isEqualTo(play(11));
    }

    /** Двадцать ходов с появлением лагерей, отрядами и набегами; итог — где что стоит. */
    private String play(long seed) {
        World world = world(1, 2, 100);
        RandomGenerator random = new SplittableRandom(seed);
        CityFounding.place(world, 0, at(10, 10), 3, "North", false);
        CityFounding.place(world, 1, at(30, 30), 3, "South", false);
        UnitOrders.fortify(world, world.addUnit(SPEARMAN, 1, at(30, 30)));
        world.players().setPlayerGold(0, 100);
        for (int n = 0; n < 20; n++) {
            turn(world, random);
        }
        StringBuilder state = new StringBuilder().append(world.players().playerGold(0));
        for (int camp = 0; camp < world.barbarians().campCount(); camp++) {
            state.append(" camp ").append(world.barbarians().campTile(camp));
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit)) {
                state.append(' ').append(world.units().owner(unit)).append(':').append(world.units().tile(unit))
                        .append(':').append(world.units().hitPoints(unit));
            }
        }
        return state.toString();
    }
}
