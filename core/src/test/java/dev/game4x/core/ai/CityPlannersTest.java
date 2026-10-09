package dev.game4x.core.ai;

import dev.game4x.core.data.BuildFocus;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Расстановка жителей и выбор производства. */
class CityPlannersTest {

    private final AiFixture fixture = new AiFixture();

    private static CivDef civ(Set<BuildFocus> often, Set<BuildFocus> never) {
        return new CivDef("civ", "Civ", "Civ", "Leader", Set.of(), List.of(), List.of(), often, never);
    }

    @Test
    void growingCityKeepsFoodSurplus() {
        fixture.cover[fixture.at(21, 21)] = AiFixture.FOREST;
        World world = fixture.world();
        int city = CityRules.found(world, 0, fixture.at(20, 20), "Capital");

        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.BALANCED);
        assertThat(CityRules.cityFoodSurplus(world, city)).isPositive();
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
        int city = CityRules.place(world, 0, fixture.at(20, 20), 2, "Capital", true);

        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.FEED);

        assertThat(world.tileWorker(fixture.at(19, 19))).isEqualTo(city);
        assertThat(world.tileWorker(fixture.at(19, 21))).isEqualTo(city);
        assertThat(CityRules.cityFoodSurplus(world, city)).isPositive();
    }

    @Test
    void cappedCityTakesShields() {
        fixture.buildings = AiFixture.BUILDINGS;
        fixture.cover[fixture.at(21, 21)] = AiFixture.FOREST;
        World world = fixture.world();
        // Без реки и акведука посёлок не растёт дальше шести.
        int city = CityRules.place(world, 0, fixture.at(20, 20), 6, "Capital", true);

        assertThat(CitizenPlanner.assign(world, city)).isEqualTo(YieldWeights.WORK);
        assertThat(world.tileWorker(fixture.at(21, 21))).isEqualTo(city);
        assertThat(CityRules.cityFoodSurplus(world, city)).isNotNegative();
    }

    @Test
    void emptyCityBuildsCheapestGuardFirst() {
        World world = fixture.world();
        int city = CityRules.place(world, 0, fixture.at(20, 20), 3, "Capital", true);

        ProductionPlanner.Choice choice = ProductionPlanner.choose(world, city, new CitySites(world, 0));

        // Копейщик защищается лучше, но воин вдвое дешевле: город защищён раньше.
        assertThat(choice.unitType()).isEqualTo(AiFixture.WARRIOR);
    }

    @Test
    void settlerComesAfterGuardAndEscort() {
        World world = fixture.world();
        int city = CityRules.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));

        // Страж есть, город может отдать жителей: сначала провожатый поселенцу.
        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0)).unitType())
                .isEqualTo(AiFixture.WARRIOR);

        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));

        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0)).unitType())
                .isEqualTo(AiFixture.SETTLER);
    }

    @Test
    void cityWaitsForCitizensBeforeSettler() {
        World world = fixture.world();
        int city = CityRules.place(world, 0, fixture.at(20, 20), 1, "Capital", true);
        world.addUnit(AiFixture.WORKER, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        // Щиты на поселенца почти накоплены, а житель один: поселенец забрал бы двух.
        int perTurn = CityRules.cityShields(world, city);
        world.setCityShieldStock(city, 30 - perTurn);

        assertThat(GrowthPlan.ready(world, city, AiFixture.SETTLER)).isFalse();
        world.setCityShieldStock(city, 0);
        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0)).unitType())
                .isEqualTo(AiFixture.SETTLER);
    }

    @Test
    void productiveLandKeepsMoreCitizens() {
        World poor = fixture.world();
        int plain = CityRules.place(poor, 0, fixture.at(20, 20), 3, "Capital", true);
        // Две клетки пшеницы и железо на остальных: жители сверх первых двух приносят щиты, а еды хватает.
        int[][] around = {{21, 21}, {19, 19}, {21, 19}, {19, 21}, {22, 20}, {18, 20}, {20, 22}, {20, 18}};
        for (int i = 0; i < around.length; i++) {
            fixture.resource[fixture.at(around[i][0], around[i][1])] = i < 2 ? AiFixture.WHEAT : AiFixture.IRON;
        }
        World rich = fixture.world();
        int fertile = CityRules.place(rich, 0, fixture.at(20, 20), 3, "Capital", true);

        // На ровном лугу больший город поселенцев быстрее не делает — оставляем одного жителя.
        assertThat(GrowthPlan.keepSize(poor, plain, AiFixture.SETTLER)).isEqualTo(1);
        // Здесь больший город и растёт, и строит быстрее: оставляем больше.
        assertThat(GrowthPlan.keepSize(rich, fertile, AiFixture.SETTLER)).isGreaterThan(1);
    }

    @Test
    void settlerLeavesCityWithEscort() {
        fixture.river(28, 20);
        World world = fixture.world();
        CityRules.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        int guard = world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        int escort = world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));

        fixture.play(world, 1);

        // Ушли вдвоём, дешёвый — в провожатых; сильный остался городу.
        assertThat(world.unitTile(settler)).isNotEqualTo(fixture.at(20, 20));
        assertThat(world.unitTile(escort)).isEqualTo(world.unitTile(settler));
        assertThat(world.unitTile(guard)).isEqualTo(fixture.at(20, 20));

        fixture.play(world, 14);

        assertThat(world.cityCountOf(0)).isEqualTo(2);
        assertThat(world.unitTile(escort)).isEqualTo(world.cityTile(1));
    }

    @Test
    void settlerWithoutEscortStillGoesWhenCityBuildsNoGuard() {
        fixture.buildings = AiFixture.BUILDINGS;
        World world = fixture.world();
        int city = CityRules.place(world, 0, fixture.at(20, 20), 1, "Capital", true);
        world.addUnit(AiFixture.WARRIOR, 0, fixture.at(20, 20));
        int settler = world.addUnit(AiFixture.SETTLER, 0, fixture.at(20, 20));
        // Город занят храмом больше чем наполовину: стража он не строит, ждать некого.
        dev.game4x.core.rules.BuildingRules.setConstruction(world, city, AiFixture.TEMPLE);
        world.setCityShieldStock(city, 20);

        fixture.play(world, 1);

        assertThat(world.unitTile(settler)).isNotEqualTo(fixture.at(20, 20));
    }

    @Test
    void cityWithoutWorkersBuildsWorkerWhenNowhereToSettle() {
        Arrays.fill(fixture.ground, AiFixture.TUNDRA);
        World world = fixture.world();
        int city = CityRules.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));

        assertThat(ProductionPlanner.choose(world, city, new CitySites(world, 0)).unitType())
                .isEqualTo(AiFixture.WORKER);
    }

    @Test
    void buildNeverAndBuildOftenShiftChoice() {
        fixture.buildings = AiFixture.BUILDINGS;
        fixture.civs = List.of(civ(Set.of(BuildFocus.CULTURE), Set.of(BuildFocus.SETTLERS, BuildFocus.WORKERS)),
                AiFixture.civ("second"));
        World world = fixture.world();
        int city = CityRules.place(world, 0, fixture.at(20, 20), 3, "Capital", false);
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));

        ProductionPlanner.Choice choice = ProductionPlanner.choose(world, city, new CitySites(world, 0));

        assertThat(choice.building()).isEqualTo(AiFixture.TEMPLE);
        // «Build never» не мешает защитить пустой город.
        fixture.civs = List.of(civ(Set.of(), Set.of(BuildFocus.DEFENSE)), AiFixture.civ("second"));
        World bare = fixture.world();
        int open = CityRules.place(bare, 0, fixture.at(20, 20), 3, "Capital", false);
        assertThat(ProductionPlanner.choose(bare, open, new CitySites(bare, 0)).unitType())
                .isEqualTo(AiFixture.WARRIOR);
    }

    @Test
    void halfBuiltThingIsNotDropped() {
        World world = fixture.world();
        int city = CityRules.place(world, 0, fixture.at(20, 20), 3, "Capital", true);
        world.addUnit(AiFixture.SPEARMAN, 0, fixture.at(20, 20));
        CityRules.setProduction(world, city, AiFixture.ARCHER);
        world.setCityShieldStock(city, 15);

        assertThat(ProductionPlanner.apply(world, city, new CitySites(world, 0))).isFalse();
        assertThat(world.cityBuild(city)).isEqualTo(AiFixture.ARCHER);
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
        for (int city = 0; city < world.cityCount(); city++) {
            assertThat(world.cityPopulation(city)).isPositive();
        }
    }
}
