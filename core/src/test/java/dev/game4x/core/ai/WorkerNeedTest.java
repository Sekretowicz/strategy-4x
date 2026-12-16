package dev.game4x.core.ai;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static dev.game4x.core.ai.AiFixture.ARCHER;
import static dev.game4x.core.ai.AiFixture.SPEARMAN;
import static dev.game4x.core.ai.AiFixture.WARRIOR;
import static dev.game4x.core.ai.AiFixture.WORKER;
import static org.assertj.core.api.Assertions.assertThat;

/** Сколько рабочих держит ИИ и как он их бережёт. Город игрока 0 — на западе почти пустой карты. */
class WorkerNeedTest {

    final AiFixture fixture = new AiFixture();
    final int home = fixture.at(10, 30);
    /** Мир с городом игрока 0 в столько жителей; оптимум городов — {@link #optimal} (ноль — не задан). */
    World world(int population) {
        World world = optimal == 0 ? fixture.world() : new World(fixture.world().map(),
                fixture.world().rules().withOptimalCities(optimal), fixture.units, fixture.techs, fixture.civs,
                fixture.buildings);
        int city = CityFounding.place(world, 0, home, 3, null, true);
        world.cities().setPopulation(city, population);
        CityWorkers.assignWorkers(world, city);
        UnitOrders.fortify(world, world.addUnit(SPEARMAN, 0, home));
        return world;
    }

    int optimal;

    /** Вся округа города улучшена: дорога и орошение на каждой клетке. */
    static void improve(World world, int city) {
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        for (int i = 0; i < count; i++) {
            world.setTileImprovements(area[i], Job.IRRIGATION.addTo(Job.ROAD.addTo(0)));
        }
        CityWorkers.assignWorkers(world, city);
    }

    @Test
    void workersFollowUnimprovedWorkedLand() {
        // Луг без улучшений: каждая клетка с жителем — работа, на каждую — рабочий.
        assertThat(WorkerNeed.rawWorked(world(6), 0)).isEqualTo(6);
        assertThat(WorkerNeed.wanted(world(1), 0, null)).isEqualTo(1);
        assertThat(WorkerNeed.wanted(world(6), 0, null)).isEqualTo(6);
        // Вся земля улучшена — рабочие не нужны.
        World done = world(6);
        improve(done, 0);
        assertThat(WorkerNeed.rawWorked(done, 0)).isZero();
        assertThat(WorkerNeed.wanted(done, 0, null)).isZero();
    }

    @Test
    void minedTileIsNotLeftForIrrigation() {
        // Шахта вместо орошения — тоже возделанная клетка: с дорогой на ней работы больше нет.
        World world = world(6);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(0), area);
        for (int i = 0; i < count; i++) {
            world.setTileImprovements(area[i], Job.MINE.addTo(Job.ROAD.addTo(0)));
        }
        CityWorkers.assignWorkers(world, 0);
        assertThat(WorkerNeed.rawWorked(world, 0)).isZero();
    }

    @Test
    void landWorkersCannotReachAsksForNoWorkers() {
        World raided = world(7);
        int raw = WorkerNeed.rawWorked(raided, 0);
        Reach reach = new Reach(fixture.grid);
        assertThat(WorkerNeed.wanted(raided, 0, WorkerPlanner.danger(raided, 0, reach))).isEqualTo(raw);
        // Варвар у стен: клетки вокруг него опасны, рабочих под них не нужно.
        raided.addUnit(WARRIOR, raided.barbarianPlayer(), fixture.at(11, 31));
        assertThat(WorkerNeed.wanted(raided, 0, WorkerPlanner.danger(raided, 0, reach))).isLessThan(raw);
        assertThat(WorkerNeed.rawWorked(raided, 0)).isEqualTo(raw);
    }

    /** Штат — рабочий на город: с одним рабочим у одного города множитель нехватки равен единице. */
    static final WorkerNeed.Weights STAFFED = new WorkerNeed.Weights(50, 2, 100, 900);

    @Test
    void smallTownAlmostNeverGivesCitizenToWorker() {
        // Зрелая держава (оптимум не задан): квадрат доли пути до предела посёлка — 0, 1/25, 4/25... от ста процентов.
        assertThat(WorkerNeed.priority(world(1), 0, 1, STAFFED)).isZero();
        assertThat(WorkerNeed.priority(world(2), 0, 1, STAFFED)).isEqualTo(4);
        assertThat(WorkerNeed.priority(world(3), 0, 1, STAFFED)).isEqualTo(16);
        assertThat(WorkerNeed.priority(world(6), 0, 1, STAFFED)).isEqualTo(100);
        // Город крупнее посёлка рабочих строит охотнее.
        assertThat(WorkerNeed.priority(world(12), 0, 1, STAFFED)).isGreaterThan(100);
        // Молодая держава: один город из восьми оптимальных — рабочего строит только доросший до предела посёлка.
        optimal = 8;
        assertThat(WorkerNeed.priority(world(2), 0, 1, STAFFED)).isZero();
        assertThat(WorkerNeed.priority(world(4), 0, 1, STAFFED)).isLessThan(5);
        assertThat(WorkerNeed.priority(world(5), 0, 1, STAFFED)).isBetween(10, 30);
        assertThat(WorkerNeed.priority(world(6), 0, 1, STAFFED)).isEqualTo(100);
    }

    /**
     * Житель без дела отдаётся даром: молодая держава, город в четыре жителя — рабочего он почти не строит, но
     * когда один из четырёх в развлекателях, готовность полная, как у доросшего до предела посёлка.
     */
    @Test
    void idleCitizenGoesToAWorkerWhateverTheSize() {
        optimal = 8;
        World world = world(4);
        assertThat(WorkerNeed.priority(world, 0, 1, STAFFED)).isLessThan(5);

        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, home, area);
        for (int i = 0; i < count; i++) {
            if (area[i] != home && world.tileWorker(area[i]) == 0) {
                world.setTileWorker(area[i], World.NONE);
                break;
            }
        }
        assertThat(CityWorkers.workingCitizens(world, 0)).isEqualTo(3);
        // Готовность — единица; трое на неулучшенных клетках из четырёх жителей.
        assertThat(WorkerNeed.priority(world, 0, 1, STAFFED)).isEqualTo(75);
    }

    @Test
    void fewerWorkersPerCityRaiseThePriority() {
        // Нехватка — (1 + k) / (1 + k × штат) при k = 9: без рабочих вдесятеро, при полном штате единица,
        // при двойном — 10/19.
        World world = world(3);
        assertThat(WorkerNeed.priority(world, 0, 0, STAFFED)).isEqualTo(160);
        assertThat(WorkerNeed.priority(world, 0, 1, STAFFED)).isEqualTo(16);
        assertThat(WorkerNeed.priority(world, 0, 2, STAFFED)).isEqualTo(8);
        // Числа по умолчанию: приоритет падает с каждым рабочим, но до нуля не доходит.
        int none = WorkerNeed.priority(world, 0, 0, WorkerNeed.Weights.DEFAULT);
        int one = WorkerNeed.priority(world, 0, 1, WorkerNeed.Weights.DEFAULT);
        int many = WorkerNeed.priority(world, 0, 6, WorkerNeed.Weights.DEFAULT);
        assertThat(none).isEqualTo(160);
        assertThat(one).isLessThan(none);
        assertThat(many).isBetween(1, one - 1);
        // Город в одного жителя рабочего не строит и при полной нехватке.
        assertThat(WorkerNeed.priority(world(1), 0, 0, WorkerNeed.Weights.DEFAULT)).isZero();
    }

    @Test
    void cityOnImprovedLandBuildsNoWorker() {
        World done = world(6);
        improve(done, 0);
        assertThat(WorkerNeed.priority(done, 0, 0, WorkerNeed.Weights.DEFAULT)).isZero();
    }

    @Test
    void workerLeavesTheReachOfARaiderAndHoldsNoOrder() {
        World world = world(3);
        int worker = world.addUnit(WORKER, 0, fixture.at(16, 30));
        world.addUnit(WARRIOR, world.barbarianPlayer(), fixture.at(20, 30));
        Pathfinder pathfinder = new Pathfinder(fixture.grid);
        Reach reach = new Reach(fixture.grid);
        assertThat(Bits.get(WorkerPlanner.danger(world, 0, reach), world.units().tile(worker))).isTrue();

        AiPlayer.playTurn(world, 0, pathfinder, pathfinder.newScratch(), reach);

        int tile = world.units().tile(worker);
        assertThat(tile == home || !Bits.get(WorkerPlanner.danger(world, 0, reach), tile)).isTrue();
        assertThat(world.units().order(worker)).isNotEqualTo(UnitOrder.GO_TO.ordinal());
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

        WorkerPlanner.Task task = new WorkerPlanner(world, 0, danger, null, pathfinder, pathfinder.newScratch())
                .choose(worker, reach);

        assertThat(task == null || !Bits.get(danger, task.tile())).isTrue();
    }

    @Test
    void enemyArmyMakesWorkRiskyWhileOwnTroopsCanStrikeBack() {
        World world = world(3);
        world.addUnit(WORKER, 0, home);
        world.diplomacy().setWar(0, 1, true);
        // Лучник соседа у округи: клетку рядом с ним он возьмёт за ход, но копейщик из города отобьёт рабочего.
        world.addUnit(ARCHER, 1, fixture.at(13, 31));
        int tile = fixture.at(12, 30);
        Reach reach = new Reach(fixture.grid);
        int[] risk = new int[fixture.grid.tileCount()];

        long[] danger = WorkerPlanner.danger(world, 0, reach, risk);

        assertThat(Bits.get(danger, tile)).isFalse();
        assertThat(risk[tile]).isBetween(1, 99);

        // Отбить некому — клетка под запретом, как у варвара.
        for (int unit = world.units().firstAt(home), next; unit != World.NONE; unit = next) {
            next = world.units().next(unit);
            if (world.units().type(unit) == SPEARMAN) {
                world.removeUnit(unit);
            }
        }
        danger = WorkerPlanner.danger(world, 0, reach, risk);
        assertThat(Bits.get(danger, tile)).isTrue();
        assertThat(risk[tile]).isEqualTo(100);
    }
}
