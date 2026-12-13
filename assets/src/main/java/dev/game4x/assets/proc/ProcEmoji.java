package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * Запечённые эмодзи Twemoji (CC-BY 4.0, см. {@code THIRD_PARTY_NOTICES.md}): PNG 64 px в
 * {@code proc/emoji/<код>.png}. Здесь же выбор значка по типу юнита и ресурса.
 * Список кодов должен совпадать с тем, что запекает {@code scripts/bake-emoji.mjs}.
 */
public final class ProcEmoji {

    public static final String[] CODES = {
            "2694", "1f3f9", "1f6e1", "1f40e", "1f4a3", "1f418", "26f5", "1f6a2", "2708", "2699", "1fa96", "1f42a",
            "1f575", "1f451", "1f9ed", "26fa", "26cf", "1f33e", "1f404", "1f41f", "1f40b", "1f529", "1faa8", "1f6e2",
            "1fa99", "1f4b0", "1f48e", "1f347", "1f336", "1f98a", "1f3a8", "1f9f5", "1f36c", "1f342", "1f9c2",
            "2622", "1f98c", "1f411", "1f416", "1f34e", "1f33d", "1f34c", "1f528", "1f52c", "1f3e0", "2b50", "1f332",
            "1f9f1", "1f3db", "1f4a5", "1f3f0", "1f6a9", "2753", "1f525", "1f480", "1f4a7", "coal", "1f96b", "1f6de",
            "1f6ac", "1fa94", "270b", "23f3", "1f30e", "1f319", "1f334", "1f385", "1f386", "1f3a0", "1f3af", "1f3c3",
            "1f3c7", "1f3f4-200d-2620-fe0f", "1f406", "1f419", "1f434", "1f43a", "1f43b", "1f468", "1f469", "1f470",
            "1f471", "1f473", "1f474", "1f478", "1f482", "1f4e1", "1f52b", "1f52d", "1f531", "1f5e1", "1f5fa",
            "1f680", "1f681", "1f69b", "1f6a3", "1f6a4", "1f6e0", "1f6e5", "1f6e9", "1f6eb", "1f6f3", "1f6f6",
            "1f6f8", "1f934", "1f977", "1f985", "1f987", "1f988", "1f9d3", "1f9d4", "1f9d5", "1f9d9", "1f9db",
            "1f9dd", "1f9e8", "1fa82", "1fa93", "2693", "271d"
    };

    /** Значок по точному id типа юнита из сценария Conquests; всё, чего здесь нет, подбирается по ключевым словам. */
    private static final Map<String, String> UNIT_ICONS = Map.ofEntries(
            Map.entry("settler", "26fa"),
            Map.entry("worker", "26cf"),
            Map.entry("scout", "1f9ed"),
            Map.entry("explorer", "1f5fa"),
            Map.entry("chasqui_scout", "1f3c3"),
            Map.entry("warrior", "1f5e1"),
            Map.entry("enkidu_warrior", "1f43b"),
            Map.entry("jaguar_warrior", "1f406"),
            Map.entry("smoke_jaguar", "1f406"),
            Map.entry("mounted_warrior", "1f434"),
            Map.entry("archer", "1f3f9"),
            Map.entry("bowman", "1f3af"),
            Map.entry("longbowman", "1f3f9"),
            Map.entry("javelin_thrower", "1f531"),
            Map.entry("hwach_a", "1f9e8"),
            Map.entry("spearman", "1f6e1"),
            Map.entry("hoplite", "1f3db"),
            Map.entry("pikeman", "1f6a9"),
            Map.entry("impi", "1f6e1"),
            Map.entry("swordsman", "2694"),
            Map.entry("legionary", "1f985"),
            Map.entry("gallic_swordsman", "1f9d4"),
            Map.entry("immortals", "1f480"),
            Map.entry("samurai", "1f977"),
            Map.entry("berserk", "1fa93"),
            Map.entry("ansar_warrior", "1f319"),
            Map.entry("numidian_mercenary", "1f4b0"),
            Map.entry("swiss_mercenary", "1fa99"),
            Map.entry("medieval_infantry", "1f3f0"),
            Map.entry("horseman", "1f40e"),
            Map.entry("rider", "1f40e"),
            Map.entry("ancient_cavalry", "1f434"),
            Map.entry("knight", "1f3c7"),
            Map.entry("crusader", "271d"),
            Map.entry("cavalry", "1f3c7"),
            Map.entry("keshik", "1f3f9"),
            Map.entry("sipahi", "1f319"),
            Map.entry("cossack", "1f43a"),
            Map.entry("conquistador", "1f30e"),
            Map.entry("chariot", "1f3a0"),
            Map.entry("war_chariot", "1f3a0"),
            Map.entry("three_man_chariot", "1f3a0"),
            Map.entry("war_elephant", "1f418"),
            Map.entry("musketman", "1f52b"),
            Map.entry("musketeer", "1f52b"),
            Map.entry("rifleman", "1fa96"),
            Map.entry("infantry", "1fa96"),
            Map.entry("guerilla", "1f334"),
            Map.entry("marine", "2693"),
            Map.entry("modern_paratrooper", "1fa82"),
            Map.entry("paratrooper", "1fa82"),
            Map.entry("tow_infantry", "1f9e8"),
            Map.entry("mech_infantry", "1f69b"),
            Map.entry("tank", "2699"),
            Map.entry("panzer", "1f6e0"),
            Map.entry("modern_armor", "1f6e1"),
            Map.entry("catapult", "1f4a3"),
            Map.entry("trebuchet", "1faa8"),
            Map.entry("cannon", "1f4a5"),
            Map.entry("artillery", "1f4a5"),
            Map.entry("radar_artillery", "1f52d"),
            Map.entry("flak", "1f386"),
            Map.entry("mobile_sam", "1f4e1"),
            Map.entry("cruise_missile", "1f680"),
            Map.entry("icbm", "1f680"),
            Map.entry("tactical_nuke", "2622"),
            Map.entry("nuke", "2622"),
            Map.entry("curragh", "1f6f6"),
            Map.entry("galley", "1f6a3"),
            Map.entry("dromon", "1f6a3"),
            Map.entry("caravel", "26f5"),
            Map.entry("carrack", "1f6f3"),
            Map.entry("galleon", "1f6a2"),
            Map.entry("frigate", "1f6e5"),
            Map.entry("man_o_war", "1f6e5"),
            Map.entry("privateer", "1f3f4-200d-2620-fe0f"),
            Map.entry("ironclad", "1f6a2"),
            Map.entry("transport", "1f6a2"),
            Map.entry("destroyer", "1f6a4"),
            Map.entry("cruiser", "1f6e5"),
            Map.entry("battleship", "1f6f3"),
            Map.entry("carrier", "1f6eb"),
            Map.entry("aegis_cruiser", "1f4e1"),
            Map.entry("submarine", "1f988"),
            Map.entry("nuclear_submarine", "1f419"),
            Map.entry("fighter", "1f6e9"),
            Map.entry("jet_fighter", "2708"),
            Map.entry("f_15", "1f6e9"),
            Map.entry("stealth_fighter", "1f6f8"),
            Map.entry("bomber", "1f6eb"),
            Map.entry("stealth_bomber", "1f987"),
            Map.entry("helicopter", "1f681"),
            Map.entry("army", "1f6a9"),
            Map.entry("leader", "1f934"),
            Map.entry("princess", "1f478"),
            Map.entry("cleopatra", "1f469"),
            Map.entry("elizabeth", "1f470"),
            Map.entry("catherine", "1f9d5"),
            Map.entry("joan_d_arc", "1f478"),
            Map.entry("isabella", "1f9dd"),
            Map.entry("theodora", "1f9db"),
            Map.entry("lincoln", "1f934"),
            Map.entry("hammurabi", "1f474"),
            Map.entry("mao", "1f9d4"),
            Map.entry("bismarck", "1f468"),
            Map.entry("alexander", "1f473"),
            Map.entry("caesar", "1f385"),
            Map.entry("xerxes", "1f9d9"),
            Map.entry("hiawatha", "1f471"),
            Map.entry("shaka", "1f9d3"),
            Map.entry("montezuma", "1f482"),
            Map.entry("abu", "1f451"),
            Map.entry("hannibal", "1f934"),
            Map.entry("osman", "1f474"),
            Map.entry("temujin", "1f9d4"),
            Map.entry("gandhi", "1f468"),
            Map.entry("ragnar", "1f473"),
            Map.entry("brennus", "1f385"),
            Map.entry("tokugawa", "1f9d9"),
            Map.entry("wang_kon", "1f471"),
            Map.entry("mursilis", "1f9d3"),
            Map.entry("gilgamesh", "1f482"),
            Map.entry("henry", "1f451"),
            Map.entry("william_of_orange", "1f934"),
            Map.entry("pachacuti", "1f474"));

    private ProcEmoji() {
    }

    /** Картинка эмодзи или {@code null}, если файла нет. */
    public static RgbaImage load(String code) {
        try (InputStream in = ProcEmoji.class.getResourceAsStream("/proc/emoji/" + code + ".png")) {
            if (in == null) {
                return null;
            }
            BufferedImage image = ImageIO.read(in);
            int w = image.getWidth();
            int h = image.getHeight();
            return new RgbaImage(w, h, image.getRGB(0, 0, w, h, null, 0, w));
        } catch (IOException e) {
            return null;
        }
    }

    /** Код значка для типа юнита по его id; для неизвестного — меч. */
    public static String forUnit(String id) {
        String s = id.toLowerCase();
        String exact = UNIT_ICONS.get(s);
        if (exact != null) {
            return exact;
        }
        if (has(s, "settler", "colonist", "founder")) {
            return "26fa";
        }
        if (has(s, "worker", "engineer", "slave", "peasant", "labor")) {
            return "26cf";
        }
        if (has(s, "archer", "bow", "crossbow", "longbow", "slinger")) {
            return "1f3f9";
        }
        if (has(s, "spear", "pike", "phalanx", "hoplite", "lance", "halberd")) {
            return "1f6e1";
        }
        if (has(s, "horse", "chariot", "knight", "cavalry", "dragoon", "cossack", "camel", "mounted", "rider")) {
            return "1f40e";
        }
        if (has(s, "elephant")) {
            return "1f418";
        }
        if (has(s, "catapult", "cannon", "artillery", "ballista", "trebuchet", "howitzer", "mortar", "ram")) {
            return "1f4a3";
        }
        if (has(s, "galley", "trireme", "caravel", "galleon", "frigate", "ship", "boat", "longboat", "ironclad")) {
            return "26f5";
        }
        if (has(s, "transport", "destroyer", "cruiser", "battleship", "submarine", "carrier", "sub")) {
            return "1f6a2";
        }
        if (has(s, "plane", "fighter", "bomber", "helicopter", "jet", "stealth", "air")) {
            return "2708";
        }
        if (has(s, "nuke", "icbm", "missile")) {
            return s.contains("nuke") ? "2622" : "1f4a5";
        }
        if (has(s, "army")) {
            return "1f6a9";
        }
        if (has(s, "impi")) {
            return "1f6e1";
        }
        if (has(s, "tank", "armor", "panzer", "mech")) {
            return "2699";
        }
        if (has(s, "infantry", "musket", "rifle", "marine", "paratrooper", "guerilla", "partisan", "soldier", "gunner")) {
            return "1fa96";
        }
        if (has(s, "caravan", "trader", "merchant", "freight")) {
            return "1f42a";
        }
        if (has(s, "diplomat", "spy", "agent")) {
            return "1f575";
        }
        if (has(s, "leader", "king", "general")) {
            return "1f451";
        }
        if (has(s, "explorer", "scout")) {
            return "1f9ed";
        }
        return "2694";
    }

    /** Код значка для ресурса по id или названию; для неизвестного — звезда. */
    public static String forResource(String id, String name) {
        String s = (id + " " + name).toLowerCase();
        if (has(s, "wheat", "grain", "rice", "barley")) {
            return "1f33e";
        }
        if (has(s, "corn", "maize")) {
            return "1f33d";
        }
        if (has(s, "cattle", "cow", "bison", "buffalo", "beef")) {
            return "1f404";
        }
        if (has(s, "fish", "shrimp", "crab", "seafood")) {
            return "1f41f";
        }
        if (has(s, "whale")) {
            return "1f40b";
        }
        if (has(s, "horse")) {
            return "1f40e";
        }
        if (has(s, "oasis")) {
            return "1f4a7";
        }
        if (has(s, "saltpeter", "nitrate")) {
            return "1f4a5";
        }
        if (has(s, "alumin")) {
            return "1f96b";
        }
        if (has(s, "rubber")) {
            return "1f6de";
        }
        if (has(s, "tobacco")) {
            return "1f6ac";
        }
        if (has(s, "incense")) {
            return "1fa94";
        }
        if (has(s, "coal")) {
            return "coal";
        }
        if (has(s, "iron")) {
            return "1f529";
        }
        if (has(s, "stone", "marble", "copper")) {
            return "1faa8";
        }
        if (has(s, "oil", "petrol")) {
            return "1f6e2";
        }
        if (has(s, "gold")) {
            return "1fa99";
        }
        if (has(s, "silver")) {
            return "1f4b0";
        }
        if (has(s, "gem", "diamond", "jewel")) {
            return "1f48e";
        }
        if (has(s, "wine", "grape")) {
            return "1f347";
        }
        if (has(s, "spice", "pepper")) {
            return "1f336";
        }
        if (has(s, "fur")) {
            return "1f98a";
        }
        if (has(s, "dye", "pigment")) {
            return "1f3a8";
        }
        if (has(s, "silk", "cotton", "wool")) {
            return "1f9f5";
        }
        if (has(s, "sugar")) {
            return "1f36c";
        }
        if (has(s, "tea", "coffee")) {
            return "1f342";
        }
        if (has(s, "salt")) {
            return "1f9c2";
        }
        if (has(s, "uranium")) {
            return "2622";
        }
        if (has(s, "game", "deer", "ivory")) {
            return s.contains("ivory") ? "1f418" : "1f98c";
        }
        if (has(s, "sheep")) {
            return "1f411";
        }
        if (has(s, "pig", "hog", "boar")) {
            return "1f416";
        }
        if (has(s, "fruit", "apple", "orange", "date")) {
            return "1f34e";
        }
        if (has(s, "banana")) {
            return "1f34c";
        }
        if (has(s, "wood", "lumber", "timber")) {
            return "1f332";
        }
        return "2b50";
    }

    private static boolean has(String s, String... parts) {
        for (String part : parts) {
            if (s.contains(part)) {
                return true;
            }
        }
        return false;
    }
}
