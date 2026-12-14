package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Собственная графика проекта: набор полный, детерминированный, плитки — ромбы, а значки подобраны. */
class ProcArtTest {

    private static final Map<String, RgbaImage> ALL = ProcArt.buildAll();

    @Test
    void everyKindOfSpriteIsPresent() {
        assertThat(ALL).containsKeys("g:grassland:0", "g:ocean:2", "g:unknown:0", "o:forest:0", "o:pine:1", "o:jungle:2",
                "o:hills:0", "o:mountains:1", "o:snow:2", "o:marsh:0", "city:0:0:0", "city:2:1:1", "city:4:3:2", "city:ring",
                "city:flag", "river:0", "river:3", "shore:0", "shore:3", "marker:body", "marker:ring", "badge");
    }

    @Test
    void groundTileIsADiamond() {
        RgbaImage tile = ALL.get("g:grassland:0");
        assertThat(tile.width()).isEqualTo(ProcArt.TILE_W);
        assertThat(tile.height()).isEqualTo(ProcArt.TILE_H);
        // Углы холста пусты, центр плотный.
        assertThat(alpha(tile, 1, 1)).isZero();
        assertThat(alpha(tile, ProcArt.TILE_W - 2, ProcArt.TILE_H - 2)).isZero();
        assertThat(alpha(tile, 64, 32)).isEqualTo(255);
        assertThat(alpha(tile, 64, 3)).isGreaterThan(0);
    }

    @Test
    void drawingIsDeterministic() {
        Map<String, RgbaImage> again = ProcArt.buildAll();
        assertThat(again.keySet()).containsExactlyElementsOf(ALL.keySet());
        for (String name : new String[] {"g:desert:1", "o:forest:2", "o:mountains:0", "city:3:2:2", "city:4:1:0", "marker:body"}) {
            assertThat(Arrays.equals(ALL.get(name).argb(), again.get(name).argb())).as(name).isTrue();
        }
    }

    @Test
    void variantsOfOneTerrainDiffer() {
        assertThat(Arrays.equals(ALL.get("g:grassland:0").argb(), ALL.get("g:grassland:1").argb())).isFalse();
        assertThat(Arrays.equals(ALL.get("o:forest:0").argb(), ALL.get("o:forest:1").argb())).isFalse();
    }

    @Test
    void overlaysAreDrawnAndStayOnTheirCanvas() {
        for (String name : ALL.keySet()) {
            if (!name.startsWith("o:") && !name.startsWith("city:")) {
                continue;
            }
            RgbaImage image = ALL.get(name);
            long visible = Arrays.stream(image.argb()).filter(p -> (p >>> 24) != 0).count();
            boolean city = name.matches("city:\\d:\\d:\\d");
            assertThat(image.width()).as(name).isEqualTo(city ? CityArt.W : ProcArt.SPRITE);
            // Флаг и ободок города — тонкие линии, им достаточно нескольких десятков точек.
            assertThat(visible).as(name).isGreaterThan(name.equals("city:flag") || name.equals("city:ring") ? 50 : 200);
        }
    }

    @Test
    void everyCityStyleEraAndSizeIsDrawnAndDistinct() {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int style = 0; style < ProcArt.CITY_STYLES; style++) {
            for (int era = 0; era < CityArt.ERAS; era++) {
                for (int level = 0; level < CityArt.LEVELS; level++) {
                    String name = "city:" + style + ":" + era + ":" + level;
                    RgbaImage image = ALL.get(name);
                    assertThat(image).as(name).isNotNull();
                    assertThat(image.height()).as(name).isEqualTo(CityArt.H);
                    assertThat(Arrays.stream(image.argb()).filter(p -> (p >>> 24) != 0).count()).as(name).isGreaterThan(2000);
                    assertThat(seen.add(Arrays.hashCode(image.argb()))).as(name + " differs from the others").isTrue();
                    // Рисунок не упирается в край холста: ни одна башня не обрезана.
                    for (int x = 0; x < image.width(); x++) {
                        assertThat(alpha(image, x, 0)).as(name + " top edge").isZero();
                        assertThat(alpha(image, x, image.height() - 1)).as(name + " bottom edge").isZero();
                    }
                    for (int y = 0; y < image.height(); y++) {
                        assertThat(alpha(image, 0, y)).as(name + " left edge").isZero();
                        assertThat(alpha(image, image.width() - 1, y)).as(name + " right edge").isZero();
                    }
                }
            }
        }
    }

    @Test
    void biggerCitiesCoverMoreGround() {
        for (int style = 0; style < ProcArt.CITY_STYLES; style++) {
            for (int era = 0; era < CityArt.ERAS; era++) {
                long small = visible("city:" + style + ":" + era + ":0");
                long big = visible("city:" + style + ":" + era + ":2");
                assertThat(big).as("style " + style + " era " + era).isGreaterThan(small);
            }
        }
    }

    private static long visible(String name) {
        return Arrays.stream(ALL.get(name).argb()).filter(p -> (p >>> 24) != 0).count();
    }

    @Test
    void everyBakedEmojiLoads() {
        for (String code : ProcEmoji.CODES) {
            assertThat(ProcEmoji.load(code)).as(code).isNotNull();
        }
        assertThat(ALL.keySet().stream().filter(name -> name.startsWith("em:")).count())
                .isEqualTo(ProcEmoji.CODES.length);
    }

    @Test
    void iconsAreChosenByName() {
        assertThat(ProcEmoji.forUnit("catapult")).isEqualTo("1f4a3");
        assertThat(ProcEmoji.forUnit("longbowman")).isEqualTo("1f3f9");
        assertThat(ProcEmoji.forUnit("settler")).isEqualTo("26fa");
        assertThat(ProcEmoji.forUnit("mech_infantry")).isEqualTo("2699");
        assertThat(ProcEmoji.forUnit("something_unknown")).isEqualTo("2694");
        assertThat(ProcEmoji.forResource("whales", "Whales")).isEqualTo("1f40b");
        assertThat(ProcEmoji.forResource("wines", "Wines")).isEqualTo("1f347");
        assertThat(ProcEmoji.forResource("saltpeter", "Saltpeter")).isEqualTo("1f4a5");
        assertThat(ProcEmoji.forResource("aluminum", "Aluminum")).isEqualTo("1f96b");
        assertThat(ProcEmoji.forResource("rubber", "Rubber")).isEqualTo("1f6de");
        assertThat(ProcEmoji.forResource("tobacco", "Tobacco")).isEqualTo("1f6ac");
        assertThat(ProcEmoji.forResource("incense", "Incense")).isEqualTo("1fa94");
        assertThat(ProcEmoji.forResource("coal", "Coal")).isEqualTo("coal");
        assertThat(ProcEmoji.forResource("zzz", "Zzz")).isEqualTo("2b50");
        for (String id : new String[] {"settler", "worker", "archer", "horseman", "galley", "fighter", "icbm", "army"}) {
            assertThat(ProcEmoji.CODES).contains(ProcEmoji.forUnit(id));
        }
    }

    private static int alpha(RgbaImage image, int x, int y) {
        return image.argb()[y * image.width() + x] >>> 24;
    }
}
