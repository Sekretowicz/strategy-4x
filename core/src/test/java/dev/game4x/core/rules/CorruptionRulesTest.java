package dev.game4x.core.rules;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.BuildingDef.Kind;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import dev.game4x.corruption.Breakdown;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Сбор входных чисел для коррупции из мира: расстояние до дворца, размер державы, армия, постройки города. */
class CorruptionRulesTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of(), 0, 0, 1));
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(WorkRules.TAG_ROAD), List.of(), List.of()));
    private static final int WARRIOR = 0;
    private static final int WORKER = 1;

    private static final int PALACE = 0;
    private static final int FORBIDDEN = 1;
    private static final int COURTHOUSE = 2;
    private static final List<BuildingDef> BUILDINGS = List.of(
            // Дворец — обычная постройка с большими снятием и потолком: особого случая для столицы нет.
            new BuildingDef("palace", 4, 0, 1, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_CAPITAL),
                    List.of(new Modifier(Stat.CORRUPTION, null, -100), new Modifier(Stat.CORRUPTION_CAP, null, -100))),
            new BuildingDef("forbidden_palace", "Forbidden Palace", Kind.SMALL_WONDER, 30, 0, 2, null, null, null, 0,
                    null, Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SECOND_PALACE),
                    List.of(new Modifier(Stat.CORRUPTION_CAP, null, -70))),
            new BuildingDef("courthouse", 10, 1, 0, Set.of(BuildingDef.TAG_BUILDABLE),
                    List.of(new Modifier(Stat.CORRUPTION, null, -20))));

    private static final List<GovernmentDef> GOVERNMENTS = List.of(
            new GovernmentDef("anarchy", "Anarchy", null, GovernmentDef.Hurry.NONE, 0, false, true),
            new GovernmentDef("despotism", "Despotism", null, GovernmentDef.Hurry.LABOR, 2, true, false, 0,
                    new int[0], GovernmentDef.UnitSupport.FREE, true, "rampant"),
            new GovernmentDef("democracy", "Democracy", null, GovernmentDef.Hurry.GOLD, 0, false, false, 0,
                    new int[0], GovernmentDef.UnitSupport.FREE, true, "minimal"));
    private static final int DESPOTISM = 1;
    private static final int DEMOCRACY = 2;
    private static final GameRules BASE = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50,
            List.of(new JobDef(Job.ROAD, 6, null), new JobDef(Job.COLONY, 1, null)), 2, 1, 20, 10, 6)
            .withMood(new MoodParams(2, 2, 1, 6, 20, 20, 2)).withOptimalCities(6);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world(GameRules rules, CivDef... civs) {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none, new byte[grid.tileCount()],
                Rivers.none(grid));
        return new World(map, rules, UNITS, List.of(),
                civs.length == 0 ? Arrays.asList(new CivDef[2]) : Arrays.asList(civs), BUILDINGS);
    }

    private World empire() {
        World world = world(BASE.withGovernments(GOVERNMENTS, 3));
        int capital = CityRules.found(world, 0, at(10, 10), "Capital");
        world.addBuilding(capital, PALACE);
        BuildingRules.makeCapital(world, capital);
        CityRules.found(world, 0, at(16, 10), "Near");
        CityRules.found(world, 0, at(30, 10), "Far");
        return world;
    }

    @Test
    void noGovernmentsMeansNoCorruption() {
        World world = world(BASE);
        int capital = CityRules.found(world, 0, at(10, 10), "Capital");
        int far = CityRules.found(world, 0, at(30, 10), "Far");
        assertThat(CorruptionRules.bp(world, far)).isZero();
        assertThat(CorruptionRules.bp(world, capital)).isZero();
        assertThat(CorruptionRules.lostCommerce(world, far, 20)).isZero();
    }

    @Test
    void capitalHasNoCorruptionThroughThePalaceEffectOnly() {
        World world = empire();
        assertThat(CorruptionRules.bp(world, 0)).isZero();
        // Те же правила, но без дворца в городе: потери есть — особой ветки для столицы в коде нет.
        assertThat(CorruptionRules.bp(world, 1)).isPositive();
        world.removeBuilding(0, PALACE);
        assertThat(CorruptionRules.bp(world, 0)).isPositive();
    }

    @Test
    void farCitiesLoseMoreThanNearOnesButDistanceIsNotEverything() {
        World world = empire();
        int near = 1;
        int far = 2;
        int nearBp = CorruptionRules.bp(world, near);
        int farBp = CorruptionRules.bp(world, far);
        assertThat(nearBp).isPositive();
        assertThat(farBp).isGreaterThan(nearBp);
        Breakdown b = CorruptionRules.breakdown(world, far);
        assertThat(b.total()).isEqualTo(farBp);
        assertThat(b.distance()).isGreaterThan(b.size());
        assertThat(b.level()).isNotEmpty();
        assertThat(CorruptionRules.lostCommerce(world, far, 100)).isEqualTo(Math.round(farBp / 100f));
    }

    @Test
    void democracyLosesLessToDistanceThanDespotism() {
        World world = empire();
        int far = 2;
        int despotic = CorruptionRules.bp(world, far);
        world.setPlayerGovernment(0, DEMOCRACY);
        assertThat(CorruptionRules.bp(world, far)).isLessThan(despotic);
        world.setPlayerGovernment(0, DESPOTISM);
        assertThat(CorruptionRules.bp(world, far)).isEqualTo(despotic);
    }

    @Test
    void biggerEmpireLosesMoreInEveryCity() {
        World world = empire();
        int near = 1;
        int before = CorruptionRules.bp(world, near);
        for (int i = 0; i < 6; i++) {
            CityRules.found(world, 0, at(14 + 2 * i, 14), "Extra" + i);
        }
        assertThat(CorruptionRules.bp(world, near)).isGreaterThan(before);
        // Чужая держава не в счёте.
        World other = empire();
        CityRules.found(other, 1, at(20, 30), "Foreign");
        assertThat(CorruptionRules.bp(other, near)).isEqualTo(before);
    }

    @Test
    void armySizeAddsCorruptionAlways() {
        World world = empire();
        int near = 1;
        int before = CorruptionRules.bp(world, near);
        for (int i = 0; i < 100; i++) {
            world.addUnit(WARRIOR, 0, at(10, 10));
        }
        int armed = CorruptionRules.bp(world, near);
        assertThat(armed).isGreaterThan(before);
        // Рабочие не армия.
        for (int i = 0; i < 100; i++) {
            world.addUnit(WORKER, 0, at(10, 10));
        }
        assertThat(CorruptionRules.bp(world, near)).isEqualTo(armed);
        // Чужая армия не крадёт у нас.
        for (int i = 0; i < 100; i++) {
            world.addUnit(WARRIOR, 1, at(20, 30));
        }
        assertThat(CorruptionRules.bp(world, near)).isEqualTo(armed);
    }

    @Test
    void armyUnitsFollowUnitsAcrossTypeOwnerAndRemoval() {
        World world = empire();
        int unit = world.addUnit(WARRIOR, 0, at(10, 10));
        assertThat(world.armyUnits(0)).isEqualTo(1);
        world.setUnitOwner(unit, 1);
        assertThat(world.armyUnits(0)).isZero();
        assertThat(world.armyUnits(1)).isEqualTo(1);
        world.setUnitType(unit, WORKER);
        assertThat(world.armyUnits(1)).isZero();
        world.setUnitType(unit, WARRIOR);
        world.removeUnit(unit);
        assertThat(world.armyUnits(1)).isZero();
    }

    @Test
    void forbiddenPalaceIsASecondCenterAndLimitsLossesInItsCity() {
        World world = empire();
        int far = 2;
        int next = CityRules.found(world, 0, at(34, 10), "NextToFar");
        int before = CorruptionRules.bp(world, far);
        int nextBefore = CorruptionRules.breakdown(world, next).distance();
        world.addBuilding(far, FORBIDDEN);
        Breakdown b = CorruptionRules.breakdown(world, far);
        assertThat(b.distance()).isZero();
        assertThat(b.cap()).isEqualTo(2000);
        assertThat(b.total()).isLessThan(before);
        // Соседний город теперь считает расстояние до запретного дворца, а не до далёкой столицы.
        assertThat(CorruptionRules.breakdown(world, next).distance()).isLessThan(nextBefore);
    }

    @Test
    void buildingsAgainstCorruptionAddUp() {
        World world = empire();
        int far = 2;
        int bare = CorruptionRules.bp(world, far);
        world.addBuilding(far, COURTHOUSE);
        assertThat(CorruptionRules.bp(world, far)).isEqualTo(bare - 2000);
    }

    @Test
    void cityYieldsLoseCommerceAndShieldsToCorruption() {
        World world = empire();
        int far = 2;
        int bp = CorruptionRules.bp(world, far);
        assertThat(bp).isPositive();
        // Щиты: waste считается от сырых щитов клеток города.
        World clean = world(BASE);
        int cleanCity = CityRules.found(clean, 0, at(30, 10), "Far");
        int raw = CityRules.cityShields(clean, cleanCity);
        assertThat(raw).isPositive();
        assertThat(CityRules.cityShields(world, far)).isLessThanOrEqualTo(raw);
    }

    // ---- Праздник

    private static final List<GovernmentDef> CELEBRATING = List.of(
            new GovernmentDef("anarchy", "Anarchy", null, GovernmentDef.Hurry.NONE, 0, false, true),
            new GovernmentDef("monarchy", "Monarchy", null, GovernmentDef.Hurry.GOLD, 3, true, false, 0, new int[0],
                    GovernmentDef.UnitSupport.FREE, true, "none",
                    List.of(new Modifier(Stat.SHIELD_TILE_SHIELDS, null, 0, 1))));

    @Test
    void celebratingCityGetsTheGovernmentsTileBonusOnTilesThatAlreadyProduce() {
        World world = world(BASE.withGovernments(CELEBRATING, 3));
        int city = CityRules.found(world, 0, at(10, 10), "Capital");
        int calm = CityRules.cityShields(world, city);
        assertThat(calm).isPositive();
        world.setCityCelebrating(city, true);
        // Клетки без щитов бонуса не получают: прибавка равна числу обрабатываемых клеток с щитами.
        int celebrating = CityRules.cityShields(world, city);
        assertThat(celebrating).isGreaterThan(calm);
        world.setCityCelebrating(city, false);
        assertThat(CityRules.cityShields(world, city)).isEqualTo(calm);
        // Торговлю эта форма правления не трогает.
        int commerce = CityRules.cityCommerce(world, city);
        world.setCityCelebrating(city, true);
        assertThat(CityRules.cityCommerce(world, city)).isEqualTo(commerce);
    }

    @Test
    void celebrationCutsWasteButNotCorruption() {
        World world = empire();
        int far = 2;
        int corruption = CorruptionRules.bp(world, far);
        int waste = CorruptionRules.wasteBp(world, far);
        assertThat(waste).isEqualTo(corruption);
        world.setCityCelebrating(far, true);
        assertThat(CorruptionRules.bp(world, far)).isEqualTo(corruption);
        assertThat(CorruptionRules.wasteBp(world, far)).isLessThan(waste);
        // Потеря щитов следует за waste, а не за коррупцией.
        assertThat(CorruptionRules.lostShields(world, far, 100)).isLessThan(CorruptionRules.lostCommerce(world, far, 100));
    }

    @Test
    void celebrationIsFixedAtTheEndOfTheTurnAndReportedToTheListener() {
        World world = empire();
        List<String> seen = new java.util.ArrayList<>();
        world.setEvents(new dev.game4x.core.view.WorldEvents() {
            @Override
            public void celebrationStarted(int city) {
                seen.add("start " + city);
            }

            @Override
            public void celebrationEnded(int city) {
                seen.add("end " + city);
            }
        });
        world.setCityCelebrating(1, true);
        world.setCityCelebrating(1, true);
        assertThat(MoodRules.celebration(world, 1)).isTrue();
        // Маленькому городу праздновать нечем: ход его кончает.
        CityRules.endTurn(world, 1);
        assertThat(MoodRules.celebration(world, 1)).isFalse();
        assertThat(seen).containsExactly("start 1", "end 1");
    }

    @Test
    void centerSavingGrowsWithDistanceFromTheCapital() {
        World world = empire();
        int near = 1;
        int far = 2;
        CorruptionRules.Saving atFar = CorruptionRules.centerSaving(world, far);
        CorruptionRules.Saving atNear = CorruptionRules.centerSaving(world, near);
        // Второй центр в далёком городе возвращает ему много потерь, а рядом со столицей почти ничего.
        assertThat(atFar.shields() + atFar.commerce()).isGreaterThan(atNear.shields() + atNear.commerce());
        assertThat(atFar.shields() + atFar.commerce()).isPositive();
        // Без форм правления выгоды нет.
        World bare = world(BASE);
        int capital = CityRules.found(bare, 0, at(10, 10), "Capital");
        assertThat(CorruptionRules.centerSaving(bare, capital)).isEqualTo(new CorruptionRules.Saving(0L, 0L));
    }
}
