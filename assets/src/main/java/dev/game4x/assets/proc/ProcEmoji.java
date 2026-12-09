package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * Запечённые эмодзи Twemoji (CC-BY 4.0, см. {@code THIRD_PARTY_NOTICES.md}): PNG 64 px в
 * {@code proc/emoji/<код>.png}. Здесь же выбор значка по типу юнита и ресурса.
 * Список кодов должен совпадать с тем, что запекает {@code scripts/bake-emoji.mjs}.
 */
public final class ProcEmoji {

    public static final String[] CODES = {
            "2694", "1f3f9", "1f6e1", "1f40e", "1f4a3", "1f418", "26f5", "1f6a2", "2708", "2699", "1fa96", "1f42a",
            "1f575", "1f451", "1f9ed", "26fa", "26cf", "1f33e", "1f404", "1f41f", "1f40b", "1f529", "1faa8", "1f6e2",
            "1fa99", "1f4b0", "1f48e", "1f347", "1f336", "1f98a", "1f3a8", "1f9f5", "1f36c", "1f342", "1f9c2", "2622",
            "1f98c", "1f411", "1f416", "1f34e", "1f33d", "1f34c", "1f528", "1f52c", "1f3e0", "2b50", "1f332", "1f9f1",
<<<<<<< HEAD
            "1f3db", "1f4a5", "1f3f0", "1f6a9", "2753", "1f525", "1f480", "1f4a7", "coal", "1f96b", "1f6de", "1f6ac", "1fa94"
=======
            "1f3db", "1f4a5", "1f3f0", "1f6a9", "2753", "1f525", "1f480", "1f4a7", "270b", "23f3"
>>>>>>> origin/claude/vigilant-knuth-kb9lao
    };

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
