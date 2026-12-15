package dev.game4x.assets.proc;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Скины городов полны: у каждой культуры на каждую эпоху есть дома, фирменные здания и центр на любой размер. */
class CitySkinTest {

    @Test
    void everySkinCoversEveryEraAndSize() {
        for (int style = 0; style < CityArt.STYLES; style++) {
            CitySkin skin = CitySkin.of(style);
            assertThat(skin.style).isEqualTo(style);
            assertThat(skin.facades).as("facades of style " + style).isNotEmpty();
            assertThat(skin.pal.wall).isNotNull();
            for (int era = 0; era < CityArt.ERAS; era++) {
                assertThat(skin.houses(era)).as("houses " + style + ":" + era).isNotEmpty();
                assertThat(skin.icons(era)).as("icons " + style + ":" + era).isNotEmpty();
                for (int level = 0; level < CityArt.LEVELS; level++) {
                    assertThat(skin.centre(era, level)).as("centre " + style + ":" + era + ":" + level).isNotNull();
                }
            }
        }
    }

    @Test
    void industryAppearsInTheIndustrialEraAndStays() {
        for (int style = 0; style < CityArt.STYLES; style++) {
            CitySkin skin = CitySkin.of(style);
            assertThat(skin.industry(0)).isEmpty();
            assertThat(skin.industry(1)).isEmpty();
            assertThat(skin.industry(2)).isNotEmpty();
            assertThat(skin.industry(3)).isNotEmpty();
        }
    }

    @Test
    void modernEraHasTowersAndASignatureSkyscraper() {
        for (int style = 0; style < CityArt.STYLES; style++) {
            CitySkin skin = CitySkin.of(style);
            assertThat(skin.houses(3)).contains(CitySkin.House.TOWER, CitySkin.House.LOWRISE);
            assertThat(skin.icons(3)).contains(CitySkin.Icon.SIGNATURE);
            assertThat(skin.signature).isNotNull();
        }
    }
}
