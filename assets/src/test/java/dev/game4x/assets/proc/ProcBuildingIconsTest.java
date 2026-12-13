package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Значки построек: на каждый id свой рисунок, размер единый, рисование детерминировано. */
class ProcBuildingIconsTest {

    @Test
    void everyIdHasItsOwnIcon() {
        Map<String, RgbaImage> all = ProcBuildingIcons.buildAll();
        assertThat(all).hasSize(ProcBuildingIcons.IDS.length);
        Set<Integer> hashes = new HashSet<>(); // order-free
        for (RgbaImage image : all.values()) {
            assertThat(image.width()).isEqualTo(ProcBuildingIcons.SIZE);
            assertThat(image.height()).isEqualTo(ProcBuildingIcons.SIZE);
            hashes.add(Arrays.hashCode(image.argb()));
        }
        assertThat(hashes).hasSize(all.size());
    }

    @Test
    void drawingIsDeterministic() {
        assertThat(ProcBuildingIcons.icon("the_pyramids").argb()).isEqualTo(ProcBuildingIcons.icon("the_pyramids").argb());
    }

    @Test
    void iconIsDrawnAtRequestedSize() {
        RgbaImage big = ProcBuildingIcons.icon("the_pyramids", 192);
        assertThat(big.width()).isEqualTo(192);
        assertThat(big.argb()).hasSize(192 * 192);
        // Центр плашки плотный, угол холста пуст.
        assertThat(big.argb()[96 * 192 + 96] >>> 24).isEqualTo(255);
        assertThat(big.argb()[0] >>> 24).isZero();
    }
}
