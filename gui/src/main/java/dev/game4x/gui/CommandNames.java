package dev.game4x.gui;

/** Названия команд панели для подсказки под курсором (с клавишей в скобках), как в оригинале. */
public final class CommandNames {

    private CommandNames() {
    }

    /** Подсказка к кнопке команды; пустая строка, если команды нет. */
    public static String name(int command, boolean russian) {
        return switch (command) {
            case Commands.COMMAND_SKIP -> "Hold: skip the turn (Space)";
            case Commands.COMMAND_WAIT -> "Wait: next unit (W)";
            case Commands.COMMAND_FORTIFY -> "Fortify (F)";
            case Commands.COMMAND_SENTRY -> "Sentry (Y)";
            case Commands.COMMAND_GOTO -> "Go to (G)";
            case Commands.COMMAND_PILLAGE -> "Pillage (P)";
            case Commands.COMMAND_JOIN_CITY -> "Join city (Shift+J)";
            case Commands.COMMAND_UPGRADE -> "Upgrade unit (U)";
            case Commands.COMMAND_FORTRESS -> "Build fortress (Ctrl+F)";
            case Commands.COMMAND_AIRFIELD -> "Build airfield (Ctrl+A)";
            case Commands.COMMAND_BOMBARD -> "Bombard (B)";
            case Commands.COMMAND_BOMBING -> "Bombing mission (B)";
            case Commands.COMMAND_INTERCEPT -> "Air superiority mission (S)";
            case Commands.COMMAND_REBASE -> "Re-base mission (G)";
            case Commands.COMMAND_ROAD_TO -> "Build road to (Ctrl+R)";
            case Commands.COMMAND_RAILROAD -> "Build railroad (Shift+R)";
            case Commands.COMMAND_RAILROAD_TO -> "Build railroad to (Ctrl+Shift+R)";
            case Commands.COMMAND_DISBAND -> russian ? "Распустить (D)" : "Disband (D)";
            case Commands.COMMAND_COLONY -> "Build colony (B)";
            case Commands.COMMAND_FOUND_CITY -> russian ? "Основать город (B)" : "Found city (B)";
            case Commands.COMMAND_END_TURN -> russian ? "Конец хода (Enter)" : "End turn (Enter)";
            case Commands.COMMAND_ROAD -> "Build road (R)";
            case Commands.COMMAND_MINE -> "Build mine (M)";
            case Commands.COMMAND_IRRIGATE -> "Irrigate (I)";
            case Commands.COMMAND_CLEAR_FOREST -> "Clear forest (Shift+C)";
            case Commands.COMMAND_CLEAR_WETLANDS -> "Clear wetlands (Shift+C)";
            case Commands.COMMAND_CITY_PREV -> "Previous city";
            case Commands.COMMAND_CITY -> "Center on city";
            case Commands.COMMAND_CITY_NEXT -> "Next city";
            case Commands.COMMAND_STACK_ALL -> "Move units in stack (X)";
            case Commands.COMMAND_STACK_TYPE -> "Move units of same type in stack (Ctrl+X)";
            case Commands.COMMAND_UNIT_PREV -> "Previous unit";
            case Commands.COMMAND_UNIT -> "Center on unit (C)";
            case Commands.COMMAND_UNIT_NEXT -> "Next unit (W)";
            case Commands.COMMAND_DIPLOMACY -> "Start Diplomacy";
            case Commands.COMMAND_ESPIONAGE -> "Espionage";
            default -> "";
        };
    }
}
