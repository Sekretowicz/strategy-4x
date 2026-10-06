package dev.game4x.civ3;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PkwareDclTest {

    @Test
    void decodesLiterals() {
        // Заголовок (литералы не кодированы, словарь 4), литералы «A» и «B», признак конца.
        byte[] stream = bytes(0x00, 0x04, 0x82, 0x08, 0x05, 0xFC, 0x03);

        assertThat(PkwareDcl.decompress(stream)).isEqualTo("AB".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void decodesOverlappingBackReference() {
        // Литерал «A», затем «скопировать 3 байта с расстояния 1».
        byte[] stream = bytes(0x00, 0x04, 0x82, 0x3E, 0x04, 0xFC, 0x03);

        assertThat(PkwareDcl.decompress(stream)).isEqualTo("AAAA".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void recognisesCiv3Header() {
        assertThat(PkwareDcl.looksCompressed(bytes(0x00, 0x06, 0x84))).isTrue();
        assertThat(PkwareDcl.looksCompressed("BICX".getBytes(StandardCharsets.US_ASCII))).isFalse();
    }

    @Test
    void rejectsTruncatedStream() {
        assertThatThrownBy(() -> PkwareDcl.decompress(bytes(0x00, 0x04, 0x82)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }
}
