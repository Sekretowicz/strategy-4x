package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BombardParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.AirRules.Sortie;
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

/** Задания авиации: бомбёжка и её три преграды — дежурный истребитель, зенитная батарея, юниты ПВО. */
public class AirMissionsTest {

    public static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 0, Set.of()));
    public static final int BOMBER = 0;
    public static final int FIGHTER = 1;
    public static final int STEALTH = 2;
    public static final int SPEARMAN = 3;
    public static final int FLAK = 4;
    private static final Set<String> BOMBS = Set.of(UnitRules.TAG_AIR, AirRules.TAG_BOMBS,
            BombardRules.TAG_LETHAL_LAND, BombardRules.TAG_LETHAL_SEA);
    public static final List<UnitDef> UNITS = List.of(
            // Числа Conquests: бомбардировщик 0.2, обстрел 12, три выстрела, радиус 10; истребитель 4.2, радиус 6.
            new UnitDef("bomber", 100, 0, 2, 1, 3, BOMBS, List.of(), List.of(), 0, null, null, 0, 10, 30, 12, 0, 3),
            new UnitDef("fighter", 80, 4, 2, 1, 3, Set.of(UnitRules.TAG_AIR, AirRules.TAG_BOMBS,
                    AirRules.TAG_INTERCEPTS), List.of(), List.of(), 0, null, null, 0, 6, 18, 3, 0, 1),
            new UnitDef("stealth_bomber", 240, 0, 2, 1, 3, Set.of(UnitRules.TAG_AIR, AirRules.TAG_BOMBS,
                    AirRules.TAG_STEALTH, BombardRules.TAG_LETHAL_LAND), List.of(), List.of(), 0, null, null, 0,
                    10, 30, 12, 0, 3),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(), List.of(), List.of()),
            new UnitDef("flak", 70, 1, 6, 1, 3, Set.of(), List.of(), List.of(), 0, null, null, 0, 0, 0, 0, 0, 0, 2));
    public static final int PALACE = 0;
    public static final int BATTERY = 1;
    public static final List<BuildingDef> BUILDINGS = List.of(
            new BuildingDef("palace", 100, 0, 1, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_CAPITAL), List.of()),
            new BuildingDef("sam_battery", 80, 2, 0, Set.of(BuildingDef.TAG_BUILDABLE),
                    List.of(new Modifier(Stat.AIR_DEFENSE, null, 0, 8))));
    /** Числа Civ3: перехват 50 %, невидимки — 5 %, ПВО юнита делится на десять, стреляют четверо. */
    public static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            0, 0, 0, 0, 1).withBombard(new BombardParams(16, 16, 50, 5, 10, 4));

    private final DiamondGrid grid = new DiamondGrid(60, 60, false);
    /** Свой город — база; до чужого пять клеток. */
    private final int home = at(10, 10);
    private final int rival = at(20, 10);
    /** Поле в трёх клетках от своей базы и в двух от чужой: истребитель оттуда достаёт (радиус — 6). */
    private final int field = at(16, 10);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    /** Кубики: дробный бросок всегда {@code roll} (от 0 до 1), бросок из ста — всегда {@code percent}. */
    public static RandomGenerator dice(double roll, int percent) {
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
                return Math.min(percent, bound - 1);
            }
        };
    }

    public static World world(DiamondGrid grid) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none,
                new byte[grid.tileCount()], Rivers.none(grid));
        World world = new World(map, RULES, UNITS, List.of(), Arrays.asList(new CivDef[2]), BUILDINGS);
        CityFounding.place(world, 0, grid.indexOf(10, 10), 3, "Home", true);
        CityFounding.place(world, 1, grid.indexOf(20, 10), 3, "Rival", true);
        DiplomacyRules.declareWar(world, 0, 1);
        return world;
    }

    @Test
    void bomberKillsWhatArtilleryOnlyWounds() {
        World world = world(grid);
        int bomber = world.addUnit(BOMBER, 0, home);
        int target = world.addUnit(SPEARMAN, 1, field);
        Sortie sortie = new Sortie();

        // Сила 12 против защиты 2, три выстрела; обстрел бомбардировщика убивает.
        assertThat(BombardRules.hitPermille(world, bomber, field)).isEqualTo(857);
        assertThat(AirRules.bomb(world, bomber, field, dice(0, 0), sortie)).isEqualTo(Bombard.OK);

        assertThat(sortie.stopped).isEqualTo(Sortie.NOTHING);
        assertThat(sortie.strike.shots).isEqualTo(3);
        assertThat(sortie.strike.unitsKilled).isEqualTo(1);
        assertThat(world.units().exists(target)).isFalse();
        assertThat(world.units().exists(bomber)).isTrue();
        assertThat(world.units().tile(bomber)).isEqualTo(home);
        assertThat(world.units().moves(bomber)).isZero();
        assertThat(AirRules.canBomb(world, bomber, field)).isEqualTo(Bombard.NO_MOVES);
    }

    @Test
    void bombingNeedsAMissionATargetAndRange() {
        World world = world(grid);
        int bomber = world.addUnit(BOMBER, 0, home);
        world.addUnit(SPEARMAN, 1, field);
        world.addUnit(SPEARMAN, 1, at(40, 10));

        assertThat(AirRules.canBomb(world, bomber, field)).isEqualTo(Bombard.OK);
        assertThat(AirRules.canBomb(world, bomber, at(40, 10))).isEqualTo(Bombard.TOO_FAR);
        assertThat(AirRules.canBomb(world, bomber, home)).isEqualTo(Bombard.TOO_FAR);
        assertThat(AirRules.canBomb(world, bomber, at(14, 10))).isEqualTo(Bombard.NO_TARGET);
        assertThat(AirRules.canBomb(world, world.addUnit(SPEARMAN, 0, home), field)).isEqualTo(Bombard.CANNOT);
        // Самолёт обычным обстрелом не стреляет, а пушка не летает.
        assertThat(BombardRules.canBombard(world, bomber, field)).isEqualTo(Bombard.CANNOT);
    }

    @Test
    void patrollingFighterInterceptsOnceATurnWithinItsRange() {
        World world = world(grid);
        int first = world.addUnit(BOMBER, 0, home);
        int second = world.addUnit(BOMBER, 0, home);
        int target = world.addUnit(SPEARMAN, 1, field);
        int fighter = world.addUnit(FIGHTER, 1, rival);
        Sortie sortie = new Sortie();

        // Пока истребитель не дежурит, перехватывать некому.
        assertThat(AirRules.interceptor(world, 0, field)).isEqualTo(World.NONE);
        assertThat(AirRules.patrol(world, fighter)).isTrue();
        assertThat(AirRules.interceptor(world, 0, field)).isEqualTo(fighter);
        // Весь радиус: в шести клетках от его базы ещё перехватывает, в семи — уже нет.
        assertThat(AirRules.interceptor(world, 0, at(8, 10))).isEqualTo(fighter);
        assertThat(AirRules.interceptor(world, 0, at(6, 10))).isEqualTo(World.NONE);

        // Перехват состоялся, истребитель выиграл все раунды: бомбардировщик сбит, цель цела.
        AirRules.bomb(world, first, field, dice(0, 0), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.INTERCEPTOR);
        assertThat(sortie.shotDown).isTrue();
        assertThat(sortie.interceptorLost).isFalse();
        assertThat(sortie.interceptorOwner).isEqualTo(1);
        assertThat(world.units().exists(first)).isFalse();
        assertThat(world.units().hitPoints(target)).isEqualTo(3);
        assertThat(world.units().hitPoints(fighter)).isEqualTo(3);
        assertThat(world.units().moves(fighter)).isZero();
        assertThat(AirRules.patrolling(world, fighter)).isTrue();

        // Второй вылет того же хода перехватывать уже некому.
        AirRules.bomb(world, second, field, dice(0, 0), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.NOTHING);
        assertThat(world.units().exists(target)).isFalse();

        // С новым ходом истребитель снова на страже.
        UnitRules.endTurn(world);
        assertThat(AirRules.interceptor(world, 0, field)).isEqualTo(fighter);
    }

    @Test
    void interceptionIsAChanceAndTheBomberMayWinTheFight() {
        World world = world(grid);
        int target = world.addUnit(SPEARMAN, 1, field);
        int fighter = world.addUnit(FIGHTER, 1, rival);
        AirRules.patrol(world, fighter);
        Sortie sortie = new Sortie();

        // Бросок 50 из ста при шансе 50 % — перехвата нет: бомбы падают.
        AirRules.bomb(world, world.addUnit(BOMBER, 0, home), field, dice(0, 50), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.NOTHING);
        assertThat(world.units().exists(target)).isFalse();
        assertThat(world.units().moves(fighter)).isPositive();

        // Перехват состоялся, но все раунды за бомбардировщиком: истребитель сбит, а вылет всё равно сорван.
        int second = world.addUnit(SPEARMAN, 1, field);
        int bomber = world.addUnit(BOMBER, 0, home);
        AirRules.bomb(world, bomber, field, dice(0.999, 49), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.INTERCEPTOR);
        assertThat(sortie.shotDown).isFalse();
        assertThat(sortie.interceptorLost).isTrue();
        assertThat(world.units().exists(fighter)).isFalse();
        assertThat(world.units().exists(bomber)).isTrue();
        assertThat(world.units().moves(bomber)).isZero();
        assertThat(world.units().hitPoints(second)).isEqualTo(3);
        assertThat(sortie.strike.shots).isZero();
    }

    @Test
    void stealthIsInterceptedFarLessOften() {
        World world = world(grid);
        world.addUnit(SPEARMAN, 1, field);
        world.addUnit(SPEARMAN, 1, field);
        AirRules.patrol(world, world.addUnit(FIGHTER, 1, rival));
        AirRules.patrol(world, world.addUnit(FIGHTER, 1, rival));
        Sortie sortie = new Sortie();

        // Бросок 10 из ста: обычный самолёт перехвачен (шанс 50 %), невидимка — нет (5 %).
        AirRules.bomb(world, world.addUnit(STEALTH, 0, home), field, dice(0, 10), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.NOTHING);
        AirRules.bomb(world, world.addUnit(BOMBER, 0, home), field, dice(0, 10), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.INTERCEPTOR);
    }

    @Test
    void cityBatteryShootsDownOrAtLeastSpoilsTheSortie() {
        World world = world(grid);
        int city = world.cityAt(rival);
        world.addBuilding(city, BATTERY);
        assertThat(AirRules.battery(world, city)).isEqualTo(8);
        Sortie sortie = new Sortie();

        // Сработала и попала: 8 против защиты 2.
        int first = world.addUnit(BOMBER, 0, home);
        AirRules.bomb(world, first, rival, dice(0, 0), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.BATTERY);
        assertThat(sortie.shotDown).isTrue();
        assertThat(world.units().exists(first)).isFalse();

        // Сработала и промахнулась: самолёт цел, но бомб не сбросил.
        int second = world.addUnit(BOMBER, 0, home);
        AirRules.bomb(world, second, rival, dice(0.999, 0), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.BATTERY);
        assertThat(sortie.shotDown).isFalse();
        assertThat(world.units().exists(second)).isTrue();
        assertThat(world.units().moves(second)).isZero();
        assertThat(world.cities().population(city)).isEqualTo(3);

        // Не сработала — будто батареи нет: бомбы падают на город.
        AirRules.bomb(world, world.addUnit(BOMBER, 0, home), rival, dice(0, 99), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.NOTHING);
        assertThat(sortie.strike.hit()).isTrue();
    }

    @Test
    void flakOnTheTargetTileFiresWithoutAnyTriggerChance() {
        World world = world(grid);
        int target = world.addUnit(SPEARMAN, 1, field);
        world.addUnit(FLAK, 1, field);
        UnitDef bomber = UNITS.get(BOMBER);
        // Одна зенитка: 0,2 против защиты 2 — 1/11.
        assertThat(AirRules.flakPermille(world, bomber, field)).isEqualTo(91);
        Sortie sortie = new Sortie();

        int first = world.addUnit(BOMBER, 0, home);
        AirRules.bomb(world, first, field, dice(0, 99), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.FLAK);
        assertThat(sortie.shotDown).isTrue();
        assertThat(world.units().exists(first)).isFalse();
        assertThat(world.units().hitPoints(target)).isEqualTo(3);

        // Промахнулась — самолёт долетел.
        AirRules.bomb(world, world.addUnit(BOMBER, 0, home), field, dice(0.999, 99), sortie);
        assertThat(sortie.stopped).isEqualTo(Sortie.NOTHING);
        assertThat(sortie.strike.shots).isEqualTo(3);

        // Стреляют не больше четырёх: шестая зенитка шанса не прибавляет.
        for (int i = 0; i < 3; i++) {
            world.addUnit(FLAK, 1, field);
        }
        assertThat(AirRules.flakPermille(world, bomber, field)).isEqualTo(317);
        world.addUnit(FLAK, 1, field);
        world.addUnit(FLAK, 1, field);
        assertThat(AirRules.flakPermille(world, bomber, field)).isEqualTo(317);
        assertThat(AirRules.flakPermille(world, bomber, at(14, 10))).isZero();
    }

    @Test
    void onlyFightersPatrolAndAnyOtherMissionEndsThePatrol() {
        World world = world(grid);
        int fighter = world.addUnit(FIGHTER, 0, home);
        world.addUnit(SPEARMAN, 1, field);

        assertThat(AirRules.patrol(world, world.addUnit(BOMBER, 0, home))).isFalse();
        assertThat(AirRules.patrol(world, world.addUnit(SPEARMAN, 0, home))).isFalse();
        assertThat(AirRules.patrol(world, fighter)).isTrue();
        assertThat(world.units().order(fighter)).isEqualTo(UnitOrder.INTERCEPT.ordinal());
        // Дежурного «следующий юнит» игроку не предлагает.
        assertThat(UnitRules.nextUnitToMove(world, 0, World.NONE)).isNotEqualTo(fighter);

        AirRules.bomb(world, fighter, field, dice(0, 0), null);
        assertThat(AirRules.patrolling(world, fighter)).isFalse();
    }

    @Test
    void bombingAPeacefulNeighbourDeclaresWar() {
        World world = world(grid);
        DiplomacyRules.makePeace(world, 0, 1);
        world.addUnit(SPEARMAN, 1, field);

        AirRules.bomb(world, world.addUnit(BOMBER, 0, home), field, dice(0, 0), null);

        assertThat(DiplomacyRules.atWar(world, 0, 1)).isTrue();
    }
}
