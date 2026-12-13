package dev.game4x.core.headless;

import dev.game4x.core.util.SeededRandom;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldSave;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

/**
 * Сохранённая на середине партия, загруженная в мир, построенный заново, — тот же мир по отпечатку, и доигранная
 * с сохранённого генератора совпадает с партией без перерыва на каждом ходу.
 */
class WorldSaveTest {

    private static final String[] PARTS = {"players", "tiles", "cities", "units", "relations", "other"};

    @Test
    void savedGameContinuesAsUninterrupted() throws IOException {
        long seed = 2;
        World whole = HeadlessFixture.world(seed, 50, 3, 2);
        SeededRandom wholeRandom = new SeededRandom(seed);
        Autoplay wholePlay = new Autoplay(whole, wholeRandom);
        for (int turn = 0; turn < 60; turn++) {
            wholePlay.playTurn();
        }
        byte[] saved = save(whole);
        long state = wholeRandom.state();

        World loaded = HeadlessFixture.world(seed, 50, 3, 2);
        WorldSave.Loaded result = load(loaded, saved);
        assertThat(result.missing()).isEmpty();
        assertThat(result.unknown()).isEmpty();
        compare(whole, loaded, "after loading");
        assertThat(loaded.turn()).isEqualTo(whole.turn());

        Autoplay loadedPlay = new Autoplay(loaded, new SeededRandom(state));
        for (int turn = 0; turn < 60; turn++) {
            wholePlay.playTurn();
            loadedPlay.playTurn();
            compare(whole, loaded, "turn " + whole.turn());
        }
        assertThat(whole.cities().count()).as("the game went somewhere").isGreaterThan(3);
    }

    @Test
    void saveOfAnotherMapIsRefused() throws IOException {
        World first = HeadlessFixture.world(1, 40, 2, 1);
        new Autoplay(first, new SeededRandom(1)).playTurn();
        byte[] saved = save(first);
        assertThatThrownBy(() -> load(HeadlessFixture.world(3, 40, 2, 1), saved))
                .isInstanceOf(WorldSave.Mismatch.class);
        assertThatThrownBy(() -> load(HeadlessFixture.world(2, 50, 3, 2), saved))
                .isInstanceOf(WorldSave.Mismatch.class);
    }

    private static void compare(World expected, World actual, String when) {
        for (int part = 0; part < World.PRINT_PARTS; part++) {
            if (expected.fingerprint(part) != actual.fingerprint(part)) {
                fail("%s: worlds differ in %s", when, PARTS[part]);
            }
        }
    }

    private static byte[] save(World world) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        WorldSave.write(world, new DataOutputStream(bytes));
        return bytes.toByteArray();
    }

    private static WorldSave.Loaded load(World world, byte[] saved) throws IOException {
        return WorldSave.read(world, new DataInputStream(new ByteArrayInputStream(saved)));
    }
}
