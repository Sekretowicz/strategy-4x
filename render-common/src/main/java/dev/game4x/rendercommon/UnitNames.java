package dev.game4x.rendercommon;

/** Имя типа юнита для показа игроку: названий в ядре пока нет, поэтому из id («war_elephant» → «War elephant»). */
public final class UnitNames {
    private UnitNames() {
    }

    public static String display(String id) {
        String spaced = id.replace('_', ' ');
        return spaced.substring(0, 1).toUpperCase() + spaced.substring(1);
    }
}
