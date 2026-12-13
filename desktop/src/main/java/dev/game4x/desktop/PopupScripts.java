package dev.game4x.desktop;

import dev.game4x.assets.civ3.Civ3Script;
import dev.game4x.gui.Popup;

import java.util.List;

/** Окна оригинала из {@code Text/script.txt}: запись {@link Civ3Script.Popup} превращается в описание окна {@link Popup}. */
final class PopupScripts {
    /**
     * Во сколько раз окно шире числа {@code #xs} из {@code script.txt}. Снято с одного окна
     * ({@code #xs 400} — 648 точек при экране 1024×768), так что это догадка.
     */
    private static final float SCRIPT_WIDTH_FACTOR = 1.62f;

    private PopupScripts() {
    }

    /** @param args подстановки по номерам: {@code $CITY1} — {@code args[1]} */
    static Popup of(Civ3Script.Popup script, String... args) {
        Popup popup = Popup.text();
        for (String line : script.text()) {
            popup.text.add(Civ3Script.plain(Civ3Script.fill(line, args)));
        }
        for (int i = 0; i < script.items().size(); i++) {
            popup.items.add(Civ3Script.plain(Civ3Script.fill(script.items().get(i), args)));
            popup.itemIds.add(script.itemIds().get(i));
        }
        popup.activeItem = Math.max(0, Math.min(script.items().size() - 1, script.active()));
        popup.centered = script.centered();
        if (script.width() > 0) {
            popup.width = Math.round(script.width() * SCRIPT_WIDTH_FACTOR);
        }
        int advisor = List.of("domestic", "trade", "military", "foreign", "cultural", "science").indexOf(script.advisor());
        if (advisor >= 0) {
            popup.advisor(advisor, Math.max(0, List.of("happy", "angry", "sad", "surprised").indexOf(script.mood())));
        }
        if (!script.caption().isEmpty()) {
            popup.title = Civ3Script.plain(Civ3Script.fill(script.caption(), args));
        }
        return popup;
    }
}
