package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static dev.game4x.core.ai.AiFixture.SPEARMAN;
import static dev.game4x.core.ai.AiFixture.WARRIOR;
import static dev.game4x.core.ai.AiFixture.WORKER;
import static org.assertj.core.api.Assertions.assertThat;

/** Сколько рабочих держит ИИ и как он их бережёт. Город игрока 0 — на западе почти пустой карты. */
class WorkerNeedTest {

    final AiFixture fixture = new AiFixture();
    final int home = fixture.at(10, 30);
    /** Рабочий на три клетки, чтобы числа в тестах были круглыми. */
    static final WorkerNeed.Weights PLAIN = new WorkerNeed.Weights(3, 50, 50, 2);

    /** Мир с городом игрока 0 в столько жителей; оптимум городов — {@link #optimal} (ноль — не задан). */
    World world(int population) {
        World world = optimal == 0 ? fixture.world() : new World(fixture.world().map(),
                fixture.world().rules().withOptimalCities(optimal), fixture.units, fixture.techs, fixture.civs,
                fixture.buildings);
        int city = CityRules.place(world, 0, home, 3, null, true);
        world.setCityPopulation(city, population);
        CityRules.assignWorkers(world, city);
        UnitRules.fortify(world, world.addUnit(SPEARMAN, 0, home));
        return world;
    }

    int optimal;

    /** Вся округа города улучшена: дорога и орошение на каждой клетке. */
    static void improve(World world, int city) {
        int[] area = new int[CityRules.MAX_WORK_AREA];
        int count = CityRules.workArea(world, world.cityTile(city), area);
        for (int i = 0; i < count; i++) {
            world.setTileImprovements(area[i], Job.IRRIGATION.addTo(Job.ROAD.addTo(0)));
        }
        CityRules.assignWorkers(world, city);
    }

    @Test
    void workersFollowUnimprovedWorkedLand() {
        // Оптимум не задан — держава зрелая с первого города. Луг без улучшений: каждая клетка с жителем —
        // работа, рабочий на три таких, неполная тройка — тоже рабочий.
        assertThat(WorkerNeed.rawWorked(world(6), 0)).isEqualTo(6);
        assertThat(WorkerNeed.wanted(world(1), 0, PLAIN)).isEqualTo(1);
        assertThat(WorkerNeed.wanted(world(6), 0, PLAIN)).isEqualTo(2);
        assertThat(WorkerNeed.wanted(world(7), 0, PLAIN)).isEqualTo(3);
        // Вся земля улучшена — рабочие не нужны.
        World done = world(6);
        improve(done, 0);
        assertThat(WorkerNeed.rawWorked(done, 0)).isZero();
        assertThat(WorkerNeed.wanted(done, 0, PLAIN)).isZero();
    }

    @Test
    void youngEmpireKeepsFewWorkers() {
        // Один город из двадцати оптимальных: двенадцать клеток работы — всё равно один рабочий.
        optimal = 20;
        World world = world(12);
        assertThat(WorkerNeed.wanted(world, 0, PLAIN)).isEqualTo(1);
        optimal = 2;
        assertThat(WorkerNeed.wanted(world(12), 0, PLAIN)).isEqualTo(2);
        // Варваров много — вдвое меньше, но один рабочий остаётся.
        World raided = world(12);
        raided.addUnit(WARRIOR, raided.barbarianPlayer(), fixture.at(30, 30));
        assertThat(WorkerNeed.barbariansMany(raided, 0, PLAIN)).isTrue();
        assertThat(WorkerNeed.wanted(raided, 0, PLAIN)).isEqualTo(1);
    }

    @Test
    void smallTownAlmostNeverGivesCitizenToWorker() {
        // Зрелая держава (оптимум не задан): квадрат доли пути до предела посёлка — 0, 1/25, 4/25... от ста процентов.
        assertThat(WorkerNeed.priority(world(1), 0)).isZero();
        assertThat(WorkerNeed.priority(world(2), 0)).isEqualTo(4);
        assertThat(WorkerNeed.priority(world(3), 0)).isEqualTo(16);
        assertThat(WorkerNeed.priority(world(6), 0)).isEqualTo(100);
        // Город крупнее посёлка рабочих строит охотнее.
        assertThat(WorkerNeed.priority(world(12), 0)).isGreaterThan(100);
        // Молодая держава: один город из восьми оптимальных — рабочего строит только доросший до предела посёлка.
        optimal = 8;
        assertThat(WorkerNeed.priority(world(2), 0)).isZero();
        assertThat(WorkerNeed.priority(world(4), 0)).isLessThan(5);
        assertThat(WorkerNeed.priority(world(5), 0)).isBetween(10, 30);
        assertThat(WorkerNeed.priority(world(6), 0)).isEqualTo(100);
    }

    @Test
    void cityOnImprovedLandBuildsNoWorker() {
        World done = world(6);
        improve(done, 0);
        assertThat(WorkerNeed.priority(done, 0)).isZero();
    }

    @Test
    void workerLeavesTheReachOfARaiderAndHoldsNoOrder() {
        World world = world(3);
        int worker = world.addUnit(WORKER, 0, fixture.at(16, 30));
        world.addUnit(WARRIOR, world.barbarianPlayer(), fixture.at(20, 30));
        Pathfinder pathfinder = new Pathfinder(fixture.grid);
        Reach reach = new Reach(fixture.grid);
        assertThat(Bits.get(WorkerPlanner.danger(world, 0, reach), world.unitTile(worker))).isTrue();

        AiPlayer.playTurn(world, 0, pathfinder, pathfinder.newScratch(), reach);

        int tile = world.unitTile(worker);
        assertThat(tile == home || !Bits.get(WorkerPlanner.danger(world, 0, reach), tile)).isTrue();
        assertThat(world.unitOrder(worker)).isNotEqualTo(UnitOrder.GO_TO.ordinal());
    }

    @Test
    void workerTakesNoJobNextToARaider() {
        World world = world(3);
        int worker = world.addUnit(WORKER, 0, home);
        // Варвар у самого города: вся округа под ударом, кроме дальних клеток.
        world.addUnit(WARRIOR, world.barbarianPlayer(), fixture.at(13, 31));
        Pathfinder pathfinder = new Pathfinder(fixture.grid);
        Reach reach = new Reach(fixture.grid);
        long[] danger = WorkerPlanner.danger(world, 0, reach);

        WorkerPlanner.Task task = new WorkerPlanner(world, 0, danger, pathfinder, pathfinder.newScratch())
                .choose(worker, reach);

        assertThat(task == null || !Bits.get(danger, task.tile())).isTrue();
    }
}
