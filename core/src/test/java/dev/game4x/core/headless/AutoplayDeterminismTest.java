package dev.game4x.core.headless;

import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Партия без окна на карте из генератора: два прогона с одним seed совпадают отпечатком мира на каждом ходу,
 * а инварианты мира ({@link WorldCheck}) держатся после каждого хода.
 *
 * <p>Длинный режим — не по умолчанию: {@code ./mvnw -pl core test -Dtest=AutoplayDeterminismTest#soak
 * -Ds4x.soak=200} гоняет столько seed (с {@code s4x.soakFrom}, по умолчанию 1) на картах трёх размеров по
 * {@code s4x.soakTurns} ходов (по умолчанию 300) и печатает итог каждой партии.
 */
class AutoplayDeterminismTest {

    private static final String[] PARTS = {"players", "tiles", "cities", "units", "relations", "other"};

    /** Итог партии: сколько сыграно ходов, отпечаток и что в мире к концу. */
    record Outcome(int turns, long print, int cities, int units, int ruins, int winner, List<String> violations) {
    }

    /**
     * Играет одну партию дважды в ногу и сверяет отпечатки после каждого хода.
     *
     * @return итог первой партии
     */
    static Outcome playTwice(long seed, int side, int players, int continents, int turns) {
        World first = HeadlessFixture.world(seed, side, players, continents);
        World second = HeadlessFixture.world(seed, side, players, continents);
        assertThat(second.fingerprint()).as("fresh worlds").isEqualTo(first.fingerprint());
        Autoplay one = new Autoplay(first, new SplittableRandom(seed * 31 + 7));
        Autoplay two = new Autoplay(second, new SplittableRandom(seed * 31 + 7));
        List<String> violations = new ArrayList<>();
        WorldCheck.check(first, (kind, detail) -> violations.add("start " + kind + ": " + detail));
        int played = 0;
        String game = "seed " + seed + ", " + side + "x" + side + ", " + players + " players, " + continents
                + " continents";
        while (played < turns && first.victory().winner() == World.NONE) {
            turn(one, game);
            turn(two, game);
            played++;
            for (int part = 0; part < World.PRINT_PARTS; part++) {
                if (first.fingerprint(part) != second.fingerprint(part)) {
                    fail("%s: worlds diverge in %s after turn %d", game, PARTS[part], played);
                }
            }
            int turn = played;
            WorldCheck.check(first, (kind, detail) -> violations.add("turn " + turn + " " + kind + ": " + detail));
        }
        int units = 0;
        for (int unit = 0; unit < first.units().slots(); unit++) {
            units += first.units().exists(unit) ? 1 : 0;
        }
        return new Outcome(played, first.fingerprint(), first.cities().count(), units, first.ruinCount(), first.victory().winner(),
                violations);
    }

    private static void turn(Autoplay autoplay, String game) {
        try {
            autoplay.playTurn();
        } catch (RuntimeException error) {
            throw new AssertionError(game + ": crash on turn " + autoplay.world().turn() + ", stage "
                    + autoplay.stage() + (autoplay.stagePlayer() != World.NONE ? " of player "
                    + autoplay.stagePlayer() : ""), error);
        }
    }

    @ParameterizedTest(name = "seed {0}, {1}x{1}, {2} players, {3} continents")
    @CsvSource({
            "1, 40, 2, 1, 120",
            "2, 50, 3, 2, 120",
            "4, 80, 4, 1, 100"})
    void theSameSeedPlaysTheSameGame(long seed, int side, int players, int continents, int turns) {
        Outcome outcome = playTwice(seed, side, players, continents, turns);

        assertThat(outcome.violations()).isEmpty();
        assertThat(outcome.cities()).isGreaterThan(players);
    }

    @Test
    void differentSeedsPlayDifferentGames() {
        World first = HeadlessFixture.world(1, 40, 2, 1);
        World second = HeadlessFixture.world(1, 40, 2, 1);
        new Autoplay(first, new SplittableRandom(1)).play(30);
        new Autoplay(second, new SplittableRandom(2)).play(30);

        // Отпечаток видит разницу: иначе тест на совпадение ничего не доказывал бы.
        assertThat(second.fingerprint()).isNotEqualTo(first.fingerprint());
    }

    @Test
    void fingerprintSeesEveryKindOfChange() {
        World world = HeadlessFixture.world(1, 40, 2, 1);
        long[] before = parts(world);
        world.players().setPlayerGold(0, world.players().playerGold(0) + 1);
        assertThat(changed(before, parts(world))).containsExactly("players");

        before = parts(world);
        int unit = world.units().firstAt(world.map().startTile(1));
        world.units().setMoves(unit, world.units().moves(unit) - 1);
        assertThat(changed(before, parts(world))).containsExactly("units");

        before = parts(world);
        world.diplomacy().setWar(0, 1, true);
        assertThat(changed(before, parts(world))).containsExactly("relations");
    }

    private static long[] parts(World world) {
        long[] parts = new long[World.PRINT_PARTS];
        for (int part = 0; part < parts.length; part++) {
            parts[part] = world.fingerprint(part);
        }
        return parts;
    }

    private static List<String> changed(long[] before, long[] after) {
        List<String> changed = new ArrayList<>();
        for (int part = 0; part < before.length; part++) {
            if (before[part] != after[part]) {
                changed.add(PARTS[part]);
            }
        }
        return changed;
    }

    /** Длинный прогон на многих seed: включается свойством {@code s4x.soak} — числом seed. */
    @Test
    @EnabledIfSystemProperty(named = "s4x.soak", matches = "\\d+")
    void soak() {
        int seeds = Integer.getInteger("s4x.soak");
        int from = Integer.getInteger("s4x.soakFrom", 1);
        int turns = Integer.getInteger("s4x.soakTurns", 300);
        int[][] maps = {{40, 2, 1}, {60, 3, 2}, {80, 4, 1}};
        List<String> problems = new ArrayList<>();
        for (int seed = from; seed < from + seeds; seed++) {
            int[] map = maps[seed % maps.length];
            long started = System.nanoTime();
            try {
                HeadlessFixture.world(seed, map[0], map[1], map[2]);
            } catch (IllegalArgumentException impossible) {
                // Генератор вправе отказать: на карте не нашлось места всем игрокам. Это не ошибка партии.
                System.out.printf("soak seed %d: no map (%s)%n", seed, impossible.getMessage());
                continue;
            }
            try {
                Outcome outcome = playTwice(seed, map[0], map[1], map[2], turns);
                System.out.printf("soak seed %d %dx%d/%d/%d: %d turns, %d cities, %d units, %d ruins, winner %d, "
                                + "%d violations, print %016x, %.1f s%n", seed, map[0], map[0], map[1], map[2],
                        outcome.turns(), outcome.cities(), outcome.units(), outcome.ruins(), outcome.winner(),
                        outcome.violations().size(), outcome.print(), (System.nanoTime() - started) / 1e9);
                for (String violation : outcome.violations().subList(0, Math.min(5, outcome.violations().size()))) {
                    problems.add("seed " + seed + " " + violation);
                }
            } catch (AssertionError error) {
                System.out.printf("soak seed %d: %s%n", seed, error.getMessage());
                if (error.getCause() != null) {
                    error.getCause().printStackTrace(System.out);
                }
                problems.add("seed " + seed + ": " + error.getMessage());
            }
        }
        assertThat(problems).isEmpty();
    }
}
