package dev.game4x.core.headless;

import dev.game4x.core.ai.AiPlayer;
import dev.game4x.core.ai.BarbarianAi;
import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.ai.Reach;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BarbarianRules;
import dev.game4x.core.mechanics.OccupationRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.SplittableRandom;

/**
 * Замер хода с большим числом юнитов — не по умолчанию: {@code ./mvnw -pl core test
 * -Dtest=AutoplayBenchmarkTest -Ds4x.bench=on}. Партия на карте {@code s4x.benchSide} (160) с {@code s4x.benchPlayers}
 * (8) игроками играет {@code s4x.benchWarmup} (80) ходов, потом каждый игрок получает по {@code s4x.benchUnits} (250)
 * бойцов в своих городах, и {@code s4x.benchTurns} (20) ходов замеряются по стадиям. С {@code s4x.benchScatter=on}
 * бойцы встают на случайную свою или ничью сушу и идут домой своим ходом, с {@code s4x.benchWar=on} все воюют со
 * всеми — так замеряется ход, в котором движутся тысячи юнитов.
 */
class AutoplayBenchmarkTest {

    @Test
    @EnabledIfSystemProperty(named = "s4x.bench", matches = "on")
    void manyUnits() {
        int side = Integer.getInteger("s4x.benchSide", 160);
        int players = Integer.getInteger("s4x.benchPlayers", 8);
        int warmup = Integer.getInteger("s4x.benchWarmup", 80);
        int extra = Integer.getInteger("s4x.benchUnits", 250);
        int turns = Integer.getInteger("s4x.benchTurns", 20);
        long seed = Long.getLong("s4x.benchSeed", 5);
        World world = HeadlessFixture.world(seed, side, players, 1);
        SplittableRandom random = new SplittableRandom(seed);
        Autoplay autoplay = new Autoplay(world, random);
        long started = System.nanoTime();
        autoplay.play(warmup);
        System.out.printf("bench warmup %d turns: %.0f ms, %d cities, %d units%n", warmup,
                (System.nanoTime() - started) / 1e6, world.cities().count(), units(world, World.NONE));
        // Бойцы разных типов по кругу — в города владельца, а с s4x.benchScatter=on — на случайную ничью или
        // свою сушу: тогда они идут домой своим ходом. С s4x.benchWar=on все игроки воюют со всеми.
        int[] types = {2, 3, 4, 5};
        boolean scatter = "on".equals(System.getProperty("s4x.benchScatter"));
        SplittableRandom places = new SplittableRandom(seed + 1);
        for (int player = 0; player < world.playerCount(); player++) {
            int added = 0;
            for (int city = 0; added < extra && world.cityCountOf(player) > 0; city = (city + 1) % world.cities().count()) {
                if (world.cities().owner(city) != player) {
                    continue;
                }
                int tile = world.cities().tile(city);
                for (int tries = 0; scatter && tries < 100; tries++) {
                    int next = places.nextInt(world.map().grid().tileCount());
                    if (!world.map().isWater(next) && !world.map().impassable(next) && world.cityAt(next) == World.NONE
                            && world.continentOf(next) == world.continentOf(tile)
                            && (world.tileOwner(next) == World.NONE || world.tileOwner(next) == player)
                            && (world.units().firstAt(next) == World.NONE || world.units().owner(world.units().firstAt(next)) == player)) {
                        tile = next;
                        break;
                    }
                }
                world.addUnit(types[added % types.length], player, tile);
                added++;
            }
        }
        if ("on".equals(System.getProperty("s4x.benchWar"))) {
            for (int player = 0; player < world.playerCount(); player++) {
                for (int other = player + 1; other < world.playerCount(); other++) {
                    world.diplomacy().setWar(player, other, true);
                }
            }
        }
        Pathfinder pathfinder = new Pathfinder(world.map().grid());
        Pathfinder.Scratch scratch = pathfinder.newScratch();
        Reach reach = new Reach(world.map().grid());
        long[] stages = new long[5];
        long worst = 0;
        for (int turn = 0; turn < turns && world.victory().winner() == World.NONE; turn++) {
            long turnStart = System.nanoTime();
            long t = turnStart;
            for (int player = 0; player < world.playerCount(); player++) {
                AiPlayer.playTurn(world, player, pathfinder, scratch, reach, random, MilitaryTrace.NONE);
            }
            stages[0] += -t + (t = System.nanoTime());
            BarbarianAi.playTurn(world, pathfinder, scratch, random, MilitaryTrace.NONE);
            stages[1] += -t + (t = System.nanoTime());
            UnitRules.endTurn(world, pathfinder, scratch);
            stages[2] += -t + (t = System.nanoTime());
            BarbarianRules.endTurn(world, random);
            stages[3] += -t + (t = System.nanoTime());
            OccupationRules.endTurn(world, random);
            stages[4] += -t + (t = System.nanoTime());
            worst = Math.max(worst, t - turnStart);
        }
        System.out.printf("bench %dx%d, %d players, %d cities, %d units (%d barbarian) over %d turns: "
                        + "players %.1f, barbarians %.1f, end %.1f, camps %.1f, occupation %.1f ms/turn, worst %.0f ms, print %016x%n",
                side, side, players, world.cities().count(), units(world, World.NONE), units(world, world.barbarianPlayer()),
                turns, stages[0] / 1e6 / turns, stages[1] / 1e6 / turns, stages[2] / 1e6 / turns,
                stages[3] / 1e6 / turns, stages[4] / 1e6 / turns, worst / 1e6, world.fingerprint());
    }

    /** Сколько юнитов у владельца; {@link World#NONE} — у всех. */
    private static int units(World world, int owner) {
        int count = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            count += world.units().exists(unit) && (owner == World.NONE || world.units().owner(unit) == owner) ? 1 : 0;
        }
        return count;
    }
}
