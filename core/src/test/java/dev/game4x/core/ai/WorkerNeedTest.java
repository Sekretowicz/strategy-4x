package dev.game4x.core.ai;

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
    /** Без поправок на свободную землю и варваров: только размер городов. */
    static final WorkerNeed.Weights PLAIN = new WorkerNeed.Weights(4, 3, 101, 60, 50, 50, 3, 2);

    World world(int population) {
        World world = fixture.world();
        int city = CityRules.place(world, 0, home, 3, null, true);
        world.setCityPopulation(city, population);
        UnitRules.fortify(world, world.addUnit(SPEARMAN, 0, home));
        return world;
    }

    @Test
    void workersFollowCitySize() {
        assertThat(WorkerNeed.wanted(world(1), 0, PLAIN)).isEqualTo(1);
        assertThat(WorkerNeed.wanted(world(5), 0, PLAIN)).isEqualTo(2);
        assertThat(WorkerNeed.wanted(world(9), 0, PLAIN)).isEqualTo(3);
        // Больше трёх на город не бывает.
        assertThat(WorkerNeed.wanted(world(20), 0, PLAIN)).isEqualTo(3);
    }

    @Test
    void freeLandAndBarbariansCutWorkersButNotToZero() {
        World world = world(9);
        // Почти вся суша ничья: время расселяться — 60 % от трёх.
        assertThat(WorkerNeed.wanted(world, 0, WorkerNeed.Weights.DEFAULT)).isEqualTo(2);
        world.addUnit(WARRIOR, world.barbarianPlayer(), fixture.at(30, 30));
        assertThat(WorkerNeed.barbariansMany(world, 0, WorkerNeed.Weights.DEFAULT)).isTrue();
        // И варваров много — ещё вдвое меньше, но один рабочий остаётся.
        assertThat(WorkerNeed.wanted(world, 0, WorkerNeed.Weights.DEFAULT)).isEqualTo(1);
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
