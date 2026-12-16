package dev.game4x.core.ai;

import dev.game4x.core.data.BuildFocus;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Расстановка жителей и выбор производства. */
class CityPlannersTest {

    private final AiFixture fixture = new AiFixture();

    private static MilitaryPower forces(World world) {
        return ProductionPlanner.Weights.DEFAULT.forces(world);
    }

    private static CivDef civ(Set<BuildFocus> often, Set<BuildFocus> never) {
        return new CivDef("civ", "Civ", "Civ", "Leader", Set.of(), List.of(), List.of(), often, never);
    }

    @Test
    void growingCityKeepsFoodSurplus() {
        fixture.cover[fixture.at(21, 21)] = AiFixture.FOREST;
        World world = fixture.world();
        int city = CityFounding.found(world, 0, fixture.at(20, 20), "Capital");

        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.BALANCED);
        assertThat(CityYield.cityFoodSurplus(world, city)).isPositive();
    }

    @Test
    void hungryCityTakesFoodOverShields() {
        // Вокруг тундра, два леса и два луга: на «обычных» весах жители встали бы в лес, и город не рос бы.
        Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        fixture.cover[fixture.at(21, 21)] = AiFixture.FOREST;
        fixture.cover[fixture.at(21, 19)] = AiFixture.FOREST;
        fixture.ground[fixture.at(19, 19)] = AiFixture.GRASSLAND;
        fixture.ground[fixture.at(19, 21)] = AiFixture.GRASSLAND;
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 2, "Capital", true);

        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.FEED);

        assertThat(world.tileWorker(fixture.at(19, 19))).isEqualTo(city);
        assertThat(world.tileWorker(fixture.at(19, 21))).isEqualTo(city);
        assertThat(CityYield.cityFoodSurplus(world, city)).isPositive();
    }

    @Test
    void cappedCityTakesShields() {
        fixture.buildings = AiFixture.BUILDINGS;
        fixture.cover[fixture.at(21, 21)] = AiFixture.FOREST;
        World world = fixture.world();
        // Без реки и акведука посёлок не растёт дальше шести.
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 6, "Capital", true);

        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.WORK);
        assertThat(world.tileWorker(fixture.at(21, 21))).isEqualTo(city);
        assertThat(CityYield.cityFoodSurplus(world, city)).isNotNegative();
    }

    /** Луг и лес пополам: еда без щитов или щиты почти без еды — ни один набор весов не даёт смеси. */
    private World grassAndForest() {
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            if (fixture.grid.x(tile) > 20) {
                fixture.cover[tile] = AiFixture.FOREST;
            }
        }
        return fixture.world();
    }

    /** Щиты города, если все жители встанут на еду. */
    private static int shieldsOnFood(World world, int city) {
        CityWorkers.assignWorkers(world, city, YieldWeights.food(YieldWeights.FEED),
                YieldWeights.shields(YieldWeights.FEED), YieldWeights.commerce(YieldWeights.FEED));
        return CityYield.cityShields(world, city);
    }

    @Test
    void settlerCityMixesFoodAndShieldTiles() {
        World world = grassAndForest();
        // Жителей на поселенца уже хватает (seed 1384 tiny: Рим в четыре жителя на лугах и лесах).
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 4, "Capital", true);
        int onFood = shieldsOnFood(world, city);

        CityProduction.setProduction(world, city, AiFixture.SETTLER);
        CitizenPlanner.assign(world, city);

        // Все в лесу — голод, все на лугу — щит с клетки города; смесь — щиты без голода.
        assertThat(CityYield.cityFoodSurplus(world, city)).isNotNegative();
        assertThat(CityYield.cityShields(world, city)).isGreaterThan(onFood);
    }

    @Test
    void cappedCityMixesFoodAndShieldTiles() {
        fixture.buildings = AiFixture.BUILDINGS;
        World world = grassAndForest();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 6, "Capital", true);
        int onFood = shieldsOnFood(world, city);

        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.WORK);

        // Расти некуда: лес, сколько можно без голода, а не все на лугах ради ненужного роста.
        assertThat(CityYield.cityFoodSurplus(world, city)).isZero();
        assertThat(CityYield.cityShields(world, city)).isGreaterThan(onFood);
    }

    /** Пшеница и лес вокруг: на обычных весах жители берут пшеницу, на щитах — лес. */
    private World wheatAndForest() {
        for (int[] xy : new int[][] {{19, 19}, {19, 21}, {18, 20}, {20, 18}}) {
            fixture.resource[fixture.at(xy[0], xy[1])] = AiFixture.WHEAT;
        }
        for (int[] xy : new int[][] {{21, 21}, {21, 19}, {22, 20}, {20, 22}}) {
            fixture.cover[fixture.at(xy[0], xy[1])] = AiFixture.FOREST;
        }
        return fixture.world();
    }

    @Test
    void cityWithPeopleForSettlerWorksForShields() {
        World world = wheatAndForest();
        // Семь жителей — столько, сколько городу нужно, чтобы отдать двоих (GrowthPlan.keepSize здесь пять).
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 7, "Capital", true);
        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.BALANCED);
        int shields = CityYield.cityShields(world, city);

        CityProduction.setProduction(world, city, AiFixture.SETTLER);
        CitizenPlanner.assign(world, city);

        // Жителей на поселенца хватает, ждать остаётся щитов: жители уходят в лес, а город не голодает.
        assertThat(CityYield.cityShields(world, city)).isGreaterThan(shields);
        assertThat(CityYield.cityFoodSurplus(world, city)).isNotNegative();
        assertThat(world.tileWorker(fixture.at(21, 21))).isEqualTo(city);
    }

    @Test
    void unrulyCityStillWorksForSettler() {
        // Довольны только двое: город в семь жителей без развлекателей бунтует и щитов не даёт ни при каких весах.
        fixture.mood = new MoodParams(2, 2, 2, 6, 20, 20, 2);
        World world = wheatAndForest();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 7, "Capital", true);
        CitizenPlanner.assign(world, city);
        int shields = CityYield.cityShields(world, city);

        CityProduction.setProduction(world, city, AiFixture.SETTLER);
        CitizenPlanner.assign(world, city);

        // Веса для поселенца сравниваются уже с развлекателями: жители, что остались на клетках, идут в лес.
        assertThat(MoodRules.disorder(world, city)).isFalse();
        assertThat(CityYield.cityShields(world, city)).isGreaterThan(shields);
    }

    @Test
    void smallCityGrowsForSettlerFirst() {
        World world = wheatAndForest();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 1, "Capital", true);
        CitizenPlanner.assign(world, city);
        int food = CityYield.cityFoodSurplus(world, city);

        CityProduction.setProduction(world, city, AiFixture.SETTLER);
        CitizenPlanner.assign(world, city);

        // Одному жителю до поселенца расти дольше, чем копить щиты: он остаётся на пшенице.
        assertThat(CityYield.cityFoodSurplus(world, city)).isEqualTo(food);
    }

    @Test
    void emptyCityBuildsCheapestGuardFirst() {
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 3, "Capital", true);

        ProductionPlanner.Choice choice = ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world));

        // Копейщик защищается лучше, но воин вдвое дешевле: город защищён раньше.
        assertThat(choice.unitType()).isEqualTo(AiFixture.WARRIOR);
    }

    @Test
    void settlerComesAfterGuardAndEscort() {
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));

        // Страж есть, город может отдать жителей: сначала провожатый поселенцу.
        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world)).unitType())
                .isEqualTo(AiFixture.WARRIOR);

        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));

        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world)).unitType())
                .isEqualTo(AiFixture.SETTLER);
    }

    @Test
    void cityWaitsForCitizensBeforeSettler() {
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 1, "Capital", true);
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        // Щиты на поселенца почти накоплены, а житель один: поселенец забрал бы двух.
        int perTurn = CityYield.cityShields(world, city);
        world.cities().setShieldStock(city, 30 - perTurn);

        assertThat(GrowthPlan.ready(world, city, AiFixture.SETTLER)).isFalse();
        world.cities().setShieldStock(city, 0);
        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world)).unitType())
                .isEqualTo(AiFixture.SETTLER);
    }

    @Test
    void startedSettlerIsKeptWhileCityGrowsForIt() {
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 1, "Capital", true);
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.cities().setShieldStock(city, 30 - CityYield.cityShields(world, city));
        assertThat(GrowthPlan.ready(world, city, AiFixture.SETTLER)).isFalse();
        assertThat(CityYield.cityFoodSurplus(world, city)).isPositive();

        // Поселенец уже строится: щиты готовы раньше жителей, но город растёт — он дождётся их, а не бросит
        // поселенца ради другого (жители, вставшие ради поселенца на щиты, гасили бы ready каждый ход).
        CityProduction.setProduction(world, city, AiFixture.SETTLER);
        assertThat(GrowthPlan.underway(world, city, AiFixture.SETTLER)).isTrue();
        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world)).unitType())
                .isEqualTo(AiFixture.SETTLER);

        // Город, который строит другое, поселенца не начинает.
        CityProduction.setProduction(world, city, AiFixture.WARRIOR);
        assertThat(GrowthPlan.underway(world, city, AiFixture.SETTLER)).isFalse();
    }

    @Test
    void smallCityKeepsFewerCitizensThanGrownOne() {
        ironAroundTwoWheat();
        World small = fixture.world();
        int young = CityFounding.place(small, 0, fixture.at(20, 20), 1, "Capital", true);
        World grown = fixture.world();
        int old = CityFounding.place(grown, 0, fixture.at(20, 20), 5, "Capital", true);

        // Та же земля. Городу в пять жителей до семи расти недолго, а щиты на поселенца он копит, уже работая
        // на железе, — он оставляет себе пятерых. Городу в один житель до семи далеко: он отдаёт поселенца
        // раньше, с шести, — первый выходит скорее, а новый город окупает спешку.
        assertThat(GrowthPlan.keepSize(small, young, AiFixture.SETTLER))
                .isLessThan(GrowthPlan.keepSize(grown, old, AiFixture.SETTLER));
    }

    /** Две клетки пшеницы и железо на остальных: жители сверх первых двух приносят щиты, а еды хватает. */
    private void ironAroundTwoWheat() {
        int[][] around = {{21, 21}, {19, 19}, {21, 19}, {19, 21}, {22, 20}, {18, 20}, {20, 22}, {20, 18}};
        for (int i = 0; i < around.length; i++) {
            fixture.resource[fixture.at(around[i][0], around[i][1])] = i < 2 ? AiFixture.WHEAT : AiFixture.IRON;
        }
    }

    @Test
    void productiveLandKeepsMoreCitizens() {
        World poor = fixture.world();
        int plain = CityFounding.place(poor, 0, fixture.at(20, 20), 3, "Capital", true);
        // Две клетки пшеницы и железо на остальных: жители сверх первых двух приносят щиты, а еды хватает.
        int[][] around = {{21, 21}, {19, 19}, {21, 19}, {19, 21}, {22, 20}, {18, 20}, {20, 22}, {20, 18}};
        for (int i = 0; i < around.length; i++) {
            fixture.resource[fixture.at(around[i][0], around[i][1])] = i < 2 ? AiFixture.WHEAT : AiFixture.IRON;
        }
        World rich = fixture.world();
        int fertile = CityFounding.place(rich, 0, fixture.at(20, 20), 3, "Capital", true);

        // На ровном лугу больший город поселенцев быстрее не делает — оставляем одного жителя.
        assertThat(GrowthPlan.keepSize(poor, plain, AiFixture.SETTLER)).isEqualTo(1);
        // Здесь больший город и растёт, и строит быстрее: оставляем больше.
        assertThat(GrowthPlan.keepSize(rich, fertile, AiFixture.SETTLER)).isGreaterThan(1);
    }

    @Test
    void settlerLeavesCityWithEscort() {
        fixture.river(28, 20);
        World world = fixture.world();
        CityFounding.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        int guard = world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        int escort = world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));

        fixture.play(world, 1);

        // Ушли вдвоём, дешёвый — в провожатых; сильный остался городу.
        assertThat(world.units().tile(settler)).isNotEqualTo(fixture.at(20, 20));
        assertThat(world.units().tile(escort)).isEqualTo(world.units().tile(settler));
        assertThat(world.units().tile(guard)).isEqualTo(fixture.at(20, 20));

        fixture.play(world, 14);

        assertThat(world.cityCountOf(0)).isEqualTo(2);
        assertThat(world.units().tile(escort)).isEqualTo(world.cities().tile(1));
    }

    @Test
    void settlerWithoutEscortStillGoesWhenCityBuildsNoGuard() {
        fixture.buildings = AiFixture.BUILDINGS;
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 1, "Capital", true);
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));
        // Город занят храмом больше чем наполовину: стража он не строит, ждать некого.
        dev.game4x.core.mechanics.BuildingRules.setConstruction(world, city, AiFixture.TEMPLE);
        world.cities().setShieldStock(city, 20);

        fixture.play(world, 1);

        assertThat(world.units().tile(settler)).isNotEqualTo(fixture.at(20, 20));
    }

    /** Тундра, где селиться негде, и луг вплотную к городу: жителям есть где стоять, рабочему — что улучшать. */
    private void tundraWithMeadowAround(int tile) {
        Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        int[] around = new int[9];
        int count = fixture.grid.area(tile, 1, around);
        for (int i = 0; i < count; i++) {
            fixture.ground[around[i]] = AiFixture.GRASSLAND;
        }
    }

    @Test
    void cityWithoutWorkersBuildsWorkerWhenNowhereToSettle() {
        tundraWithMeadowAround(fixture.at(20, 20));
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 6, "Capital", true);
        CityWorkers.assignWorkers(world, city);
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));

        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world)).unitType())
                .isEqualTo(AiFixture.WORKER);
    }

    @Test
    void civBiasScalesItsOwnTerm() {
        fixture.buildings = AiFixture.BUILDINGS;
        tundraWithMeadowAround(fixture.at(20, 20));
        World plain = fixture.world();
        // Город в четыре жителя на неулучшенном лугу: рабочий ему нужен, но не любой ценой (WorkerNeed.priority).
        int city = CityFounding.place(plain, 0, fixture.at(20, 20), 4, "Capital", false);
        CityWorkers.assignWorkers(plain, city);
        plain.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        // Один рабочий уже есть: без рабочих вовсе нехватка перевесила бы любое пристрастие.
        plain.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        fixture.civs = List.of(civ(Set.of(BuildFocus.CULTURE), Set.of(BuildFocus.WORKERS)), AiFixture.civ("second"));
        World biased = fixture.world();
        CityWorkers.assignWorkers(biased, CityFounding.place(biased, 0, fixture.at(20, 20), 4, "Capital", false));
        biased.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        biased.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        ProductionPlanner.Weights weights = ProductionPlanner.Weights.DEFAULT;
        int culture = ProductionPlanner.Term.CULTURE.ordinal();
        int work = ProductionPlanner.Term.WORK.ordinal();
        int upkeep = ProductionPlanner.Term.UPKEEP.ordinal();

        // «Build often» и «build never» умножают слагаемое своего рода, остальных не трогают.
        assertThat(terms(biased, city, true, AiFixture.TEMPLE)[culture])
                .isEqualTo(terms(plain, city, true, AiFixture.TEMPLE)[culture] * weights.oftenPercent() / 100);
        assertThat(terms(biased, city, false, AiFixture.WORKER)[work])
                .isEqualTo(terms(plain, city, false, AiFixture.WORKER)[work] * weights.neverPercent() / 100);
        assertThat(terms(biased, city, true, AiFixture.TEMPLE)[upkeep])
                .isEqualTo(terms(plain, city, true, AiFixture.TEMPLE)[upkeep]).isNegative();
        // Рабочий нужнее храма, пока цивилизация не избегает рабочих и не налегает на культуру.
        assertThat(ProductionPlanner.choose(plain, city, new CitySites(plain, 0), forces(plain)).unitType())
                .isEqualTo(AiFixture.WORKER);
        assertThat(ProductionPlanner.choose(biased, city, new CitySites(biased, 0), forces(biased)).building())
                .isEqualTo(AiFixture.TEMPLE);
    }

    @Test
    void buildNeverStillDefendsEmptyCity() {
        fixture.civs = List.of(civ(Set.of(), Set.of(BuildFocus.DEFENSE)), AiFixture.civ("second"));
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 3, "Capital", false);

        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world)).unitType())
                .isEqualTo(AiFixture.WARRIOR);
    }

    @Test
    void emptyCityTakesStrongGuardWhenItIsJustAsQuick() {
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        // Щитов уже хватает на любого: ждать копейщика не дольше, чем воина.
        world.cities().setShieldStock(city, 20);

        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world)).unitType())
                .isEqualTo(AiFixture.SPEARMAN);
    }

    @Test
    void buildingScoresForEverythingItGives() {
        fixture.buildings = List.of(new BuildingDef("forum", 40, 1, 3, Set.of(BuildingDef.TAG_BUILDABLE),
                List.of(new Modifier(Stat.SHIELDS, null, 100))));
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 3, "Capital", true);

        long[] terms = terms(world, city, true, 0);

        assertThat(terms[ProductionPlanner.Term.CULTURE.ordinal()]).isPositive();
        assertThat(terms[ProductionPlanner.Term.YIELD.ordinal()]).isPositive();
    }

    @Test
    void aqueductIsWorthMoreAsCityNearsItsLimit() {
        fixture.buildings = List.of(new BuildingDef("aqueduct", 60, 1, 0,
                Set.of(BuildingDef.TAG_BUILDABLE, BuildingDef.TAG_SIZE_CITY), List.of()));
        World world = fixture.world();
        int small = CityFounding.place(world, 0, fixture.at(20, 20), 2, "Small", true);
        int grown = CityFounding.place(world, 0, fixture.at(40, 40), 6, "Grown", false);
        // Щиты почти накоплены: акведук был бы готов задолго до того, как малый город дорастёт до предела.
        world.cities().setShieldStock(small, 55);
        // Городу, которому нечем расти, до предела не дойти: акведук ему ни к чему.
        Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        World barren = fixture.world();
        int stuck = CityFounding.place(barren, 0, fixture.at(20, 20), 2, "Stuck", true);

        int growth = ProductionPlanner.Term.GROWTH.ordinal();
        assertThat(terms(world, grown, true, 0)[growth]).isEqualTo(ProductionPlanner.Weights.DEFAULT.growth());
        assertThat(terms(world, small, true, 0)[growth]).isPositive().isLessThan(terms(world, grown, true, 0)[growth]);
        assertThat(CityYield.cityFoodSurplus(barren, stuck)).isNotPositive();
        assertThat(terms(barren, stuck, true, 0)[growth]).isZero();
    }

    @Test
    void rivalArmyCallsForBiggerGarrison() {
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 3, "Town", false);
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        CityFounding.place(world, 1, fixture.at(40, 40), 3, "Rival", true);
        int defense = ProductionPlanner.Term.DEFENSE.ordinal();

        // Сосед безоружен: одного стража небольшому городу хватает.
        assertThat(terms(world, city, false, AiFixture.SPEARMAN)[defense]).isZero();

        for (int i = 0; i < 4; i++) {
            world.addUnit(AiFixture.ARCHER, 1, fixture.at(40, 40));
        }
        // Армия соседа далеко: гарнизон готовится к тому, что рядом, а не ко всей чужой армии.
        assertThat(terms(world, city, false, AiFixture.SPEARMAN)[defense]).isZero();

        // С кем мир, того атака считается вполовину: четырёх лучников у ворот одному копейщику хватает, восьми — нет.
        for (int i = 0; i < 8; i++) {
            world.addUnit(AiFixture.ARCHER, 1, fixture.at(24, 20));
        }

        assertThat(terms(world, city, false, AiFixture.SPEARMAN)[defense]).isPositive();
        assertThat(terms(world, city, false, AiFixture.ARCHER)[ProductionPlanner.Term.OFFENSE.ordinal()]).isPositive();
    }

    @Test
    void idleCityBuildsTroopsInsteadOfGold() {
        fixture.buildings = InvasionAutoplayTest.BUILDINGS;
        int wealth = fixture.buildings.size() - 1;
        // Тундра: селиться негде, улучшать нечего.
        Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        World world = fixture.world();
        int city = CityFounding.found(world, 0, fixture.at(20, 20), "Idle");
        for (int building = 0; building < wealth; building++) {
            world.addBuilding(city, building);
        }
        for (int i = 0; i < 3; i++) {
            UnitOrders.fortify(world, world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20)));
        }
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));

        ProductionPlanner.Choice choice = ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world));

        // Войск не бывает слишком много: городу без других нужд нападающий ценнее «богатства».
        assertThat(choice.building()).isEqualTo(World.NONE);
        assertThat(world.unitTypes().get(choice.unitType()).attack()).isPositive();
    }

    @Test
    void attackersKeepValueBeyondAnyArmySize() {
        // Армия во много раз сильнее чужой: нужда в нападающих меньше, но не ноль — предела численности нет.
        World world = fixture.world();
        int city = CityFounding.found(world, 0, fixture.at(20, 20), "Capital");
        CityFounding.found(world, 1, fixture.at(40, 20), "Rival");
        world.addUnit(AiFixture.SPEARMAN, 1, fixture.at(40, 20));
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        long few = terms(world, city, false, AiFixture.ARCHER)[ProductionPlanner.Term.OFFENSE.ordinal()];
        for (int i = 0; i < 30; i++) {
            world.addUnit(AiFixture.ARCHER, 0, fixture.at(20, 20));
        }
        long many = terms(world, city, false, AiFixture.ARCHER)[ProductionPlanner.Term.OFFENSE.ordinal()];

        assertThat(many).isPositive().isLessThan(few);
    }

    /** Слагаемые, которыми планировщик оценил этот вариант; нули — вариант городу недоступен. */
    private static long[] terms(World world, int city, boolean building, int index) {
        long[] found = new long[ProductionPlanner.Term.COUNT];
        ProductionPlanner.choose(world, city, new CitySites(world, 0), forces(world),
                ProductionPlanner.Weights.DEFAULT, (isBuilding, option, turns, terms, score) -> {
                    if (isBuilding == building && option == index) {
                        System.arraycopy(terms, 0, found, 0, terms.length);
                    }
                });
        return found;
    }

    @Test
    void halfBuiltThingIsNotDropped() {
        World world = fixture.world();
        int city = CityFounding.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        CityProduction.setProduction(world, city, AiFixture.ARCHER);
        world.cities().setShieldStock(city, 15);

        assertThat(ProductionPlanner.apply(world, city, new CitySites(world, 0), forces(world))).isFalse();
        assertThat(world.cities().build(city)).isEqualTo(AiFixture.ARCHER);
    }

    @Test
    void empireGrowsOnItsOwn() {
        fixture.buildings = AiFixture.BUILDINGS;
        fixture.river(20, 20);
        World world = fixture.world();
        world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.SETTLER, 1, fixture.at(44, 44));

        fixture.play(world, 120);

        assertThat(world.cityCountOf(0)).isGreaterThanOrEqualTo(3);
        assertThat(world.cityCountOf(1)).isGreaterThanOrEqualTo(2);
        for (int city = 0; city < world.cities().count(); city++) {
            assertThat(world.cities().population(city)).isPositive();
        }
    }
}
