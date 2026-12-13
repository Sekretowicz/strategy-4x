package dev.game4x.core.headless;

import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Страховка для рефакторинга без смены поведения: отпечаток мира ({@link World#fingerprint}) после каждого хода
 * нескольких партий сверяется с эталоном {@code src/test/resources/fingerprint-baseline.txt}.
 *
 * <p>По умолчанию выключен — любая правка ИИ или механик законно меняет партии. Включается свойством:
 * <ul>
 *   <li>{@code -Ds4x.baseline=check} — сверить с эталоном (до и после каждого шага рефакторинга);</li>
 *   <li>{@code -Ds4x.baseline=update} — перезаписать эталон (только после намеренной смены поведения).</li>
 * </ul>
 * Запуск: {@code ./check.cmd module:core test:FingerprintBaselineTest baseline:check}.
 */
class FingerprintBaselineTest {

    private static final Path FILE = Path.of("src/test/resources/fingerprint-baseline.txt");

    /** Партии: seed, сторона карты, игроков, материков, ходов. Те же карты, что у теста детерминизма. */
    private static final long[][] GAMES = {
            {1, 40, 2, 1, 80},
            {2, 50, 3, 2, 80},
            {4, 80, 4, 1, 60},
            {7, 60, 3, 2, 60},
            {11, 40, 2, 1, 80}};

    @Test
    @EnabledIfSystemProperty(named = "s4x.baseline", matches = "check|update")
    void fingerprintsMatchTheBaseline() throws IOException {
        List<String> actual = play();
        if ("update".equals(System.getProperty("s4x.baseline"))) {
            Files.createDirectories(FILE.getParent());
            Files.write(FILE, actual);
            return;
        }
        assertThat(FILE).as("baseline file; create it with -Ds4x.baseline=update").exists();
        assertThat(actual).as("per-turn world fingerprints differ from the baseline")
                .isEqualTo(Files.readAllLines(FILE));
    }

    private static List<String> play() {
        List<String> lines = new ArrayList<>();
        for (long[] game : GAMES) {
            long seed = game[0];
            World world = HeadlessFixture.world(seed, (int) game[1], (int) game[2], (int) game[3]);
            Autoplay autoplay = new Autoplay(world, new SplittableRandom(seed * 31 + 7));
            lines.add("game " + seed + " " + game[1] + "x" + game[1] + " players=" + game[2] + " start "
                    + Long.toHexString(world.fingerprint()));
            for (int turn = 1; turn <= game[4] && world.victory().winner() == World.NONE; turn++) {
                autoplay.playTurn();
                StringBuilder line = new StringBuilder("turn ").append(turn).append(' ')
                        .append(Long.toHexString(world.fingerprint()));
                for (int part = 0; part < World.PRINT_PARTS; part++) {
                    line.append(' ').append(Long.toHexString(world.fingerprint(part)));
                }
                lines.add(line.toString());
            }
        }
        return lines;
    }
}
