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
                "o:hills:0", "o:mountains:1", "o:snow:2", "o:marsh:0", "city:0", "city:1", "city:2", "city:ring",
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
        for (String name : new String[] {"g:desert:1", "o:forest:2", "o:mountains:0", "city:2", "marker:body"}) {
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
            assertThat(image.width()).as(name).isEqualTo(ProcArt.SPRITE);
            // Флаг и ободок города — тонкие линии, им достаточно нескольких десятков точек.
            assertThat(visible).as(name).isGreaterThan(name.equals("city:flag") || name.equals("city:ring") ? 50 : 200);
        }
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
    void drawnUnitIconsAreVisibleAndDistinct() {
        java.util.Set<Integer> fingerprints = new java.util.HashSet<>();
        for (String id : ProcUnitArt.ids()) {
            RgbaImage image = ProcUnitArt.icon(id);
            int visible = 0;
            for (int argb : image.argb()) {
                if (argb >>> 24 > 128) {
                    visible++;
                }
            }
            assertThat(visible).as(id).isGreaterThan(400);
            assertThat(java.util.Arrays.equals(image.argb(), ProcUnitArt.icon(id).argb())).as(id).isTrue();
            fingerprints.add(java.util.Arrays.hashCode(image.argb()));
        }
        // у tactical_nuke и nuke один значок (сценарии называют ядерную бомбу по-разному)
        assertThat(fingerprints).hasSize(ProcUnitArt.ids().length - 1);
        assertThat(ALL).containsKey("unit:tank").containsKey("unit:cleopatra");
        for (String id : new String[] {"settler", "worker", "archer", "horseman", "galley", "fighter", "icbm", "army"}) {
            assertThat(ProcUnitArt.has(id)).as(id).isTrue();
        }
    }

    @Test
    void iconsAreChosenByName() {
        assertThat(ProcEmoji.forUnit("catapult")).isEqualTo("1f4a3");
        assertThat(ProcEmoji.forUnit("longbowman")).isEqualTo("1f3f9");
        assertThat(ProcEmoji.forUnit("settler")).isEqualTo("26fa");
        assertThat(ProcEmoji.forUnit("mech_infantry")).isEqualTo("1f69b");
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

    @Test
    void everyConquestsUnitHasItsOwnBakedIcon() {
        String[] ids = {"settler", "worker", "scout", "explorer", "marine", "modern_paratrooper", "warrior", "archer",
                "spearman", "swordsman", "chariot", "horseman", "pikeman", "longbowman", "musketman", "knight",
                "rifleman", "cavalry", "infantry", "tank", "mech_infantry", "modern_armor", "catapult", "cannon",
                "artillery", "radar_artillery", "cruise_missile", "tactical_nuke", "icbm", "galley", "caravel",
                "frigate", "galleon", "ironclad", "transport", "carrier", "submarine", "destroyer", "battleship",
                "aegis_cruiser", "nuclear_submarine", "fighter", "bomber", "helicopter", "jet_fighter",
                "stealth_fighter", "stealth_bomber", "leader", "army", "jaguar_warrior", "bowman", "hoplite", "impi",
                "legionary", "immortals", "war_chariot", "rider", "mounted_warrior", "musketeer", "samurai",
                "war_elephant", "cossack", "panzer", "man_o_war", "f_15", "privateer", "keshik", "conquistador",
                "berserk", "sipahi", "gallic_swordsman", "ansar_warrior", "numidian_mercenary", "hwach_a",
                "medieval_infantry", "guerilla", "princess", "lincoln", "cleopatra", "joan_d_arc", "enkidu_warrior",
                "three_man_chariot", "swiss_mercenary", "carrack", "trebuchet", "smoke_jaguar", "chasqui_scout",
                "javelin_thrower", "dromon", "cruiser", "crusader", "ancient_cavalry", "curragh", "paratrooper",
                "tow_infantry", "flak", "mobile_sam"};
        java.util.Set<String> distinct = new java.util.TreeSet<>();
        for (String id : ids) {
            String code = ProcEmoji.forUnit(id);
            assertThat(ProcEmoji.CODES).as(id).contains(code);
            assertThat(ProcEmoji.load(code)).as(id).isNotNull();
            distinct.add(code);
        }
        assertThat(distinct.size()).isGreaterThanOrEqualTo(65);
        assertThat(ProcEmoji.forUnit("knight")).isNotEqualTo(ProcEmoji.forUnit("tank"));
    }

    private static int alpha(RgbaImage image, int x, int y) {
        return image.argb()[y * image.width() + x] >>> 24;
    }
}
