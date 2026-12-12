package dev.game4x.renderproc;

import dev.game4x.gui.Commands;

import java.util.Map;

/**
 * Значки команд нижней панели для собственного рендера: номер команды ({@link Commands}) → код эмодзи из набора
 * {@code ProcEmoji}. Кнопки без значка рисуются знаком или словом.
 */
final class ProcCommandIcons {

    private static final Map<Integer, String> CODES = Map.ofEntries(
            Map.entry(Commands.COMMAND_FOUND_CITY, "1f3e0"),
            Map.entry(Commands.COMMAND_COLONY, "26fa"),
            Map.entry(Commands.COMMAND_JOIN_CITY, "1f3db"),
            Map.entry(Commands.COMMAND_ROAD, "1f9f1"),
            Map.entry(Commands.COMMAND_ROAD_TO, "1f9f1"),
            Map.entry(Commands.COMMAND_RAILROAD, "2699"),
            Map.entry(Commands.COMMAND_RAILROAD_TO, "2699"),
            Map.entry(Commands.COMMAND_MINE, "26cf"),
            Map.entry(Commands.COMMAND_IRRIGATE, "1f4a7"),
            Map.entry(Commands.COMMAND_CLEAR_FOREST, "1f332"),
            Map.entry(Commands.COMMAND_CLEAR_WETLANDS, "1f4a7"),
            Map.entry(Commands.COMMAND_FORTRESS, "1f3f0"),
            Map.entry(Commands.COMMAND_AIRFIELD, "2708"),
            Map.entry(Commands.COMMAND_GOTO, "1f9ed"),
            Map.entry(Commands.COMMAND_FORTIFY, "1f6e1"),
            Map.entry(Commands.COMMAND_SENTRY, "1f6a9"),
            Map.entry(Commands.COMMAND_SKIP, "270b"),
            Map.entry(Commands.COMMAND_WAIT, "23f3"),
            Map.entry(Commands.COMMAND_BOMBARD, "1f4a3"),
            Map.entry(Commands.COMMAND_BOMBING, "1f4a5"),
            Map.entry(Commands.COMMAND_INTERCEPT, "2708"),
            Map.entry(Commands.COMMAND_REBASE, "2708"),
            Map.entry(Commands.COMMAND_UPGRADE, "2b50"),
            Map.entry(Commands.COMMAND_PILLAGE, "1f525"),
            Map.entry(Commands.COMMAND_DISBAND, "1f480"),
            Map.entry(Commands.COMMAND_CITY, "1f3db"),
            Map.entry(Commands.COMMAND_UNIT, "1fa96"));

    private ProcCommandIcons() {
    }

    /** Код эмодзи команды или {@code null}, если у неё значка нет. */
    static String code(int command) {
        return CODES.get(command);
    }
}
