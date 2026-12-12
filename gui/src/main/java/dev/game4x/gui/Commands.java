package dev.game4x.gui;

/**
 * Номера команд панели и биты возможностей юнита: общий словарь оболочки, общего слоя GUI и рендеров. Команда — то, что
 * делает кнопка панели или клавиша; возможность — бит маски, по которой панель решает, какие кнопки показать.
 */
public final class Commands {

    private Commands() {
    }

    public static final int NO_COMMAND = -1;
    /** Пропустить ход юнита. */
    public static final int COMMAND_SKIP = 0;
    /** Подождать: перейти к следующему юниту, не тратя ход этого. */
    public static final int COMMAND_WAIT = 1;
    public static final int COMMAND_DISBAND = 2;
    public static final int COMMAND_FOUND_CITY = 3;
    public static final int COMMAND_END_TURN = 4;
    public static final int COMMAND_ROAD = 5;
    public static final int COMMAND_MINE = 6;
    public static final int COMMAND_IRRIGATE = 7;
    public static final int COMMAND_FORTIFY = 8;
    public static final int COMMAND_SENTRY = 9;
    /** Идти к клетке: после команды игрок указывает цель на карте. */
    public static final int COMMAND_GOTO = 10;
    public static final int COMMAND_PILLAGE = 11;
    public static final int COMMAND_JOIN_CITY = 12;
    public static final int COMMAND_FORTRESS = 13;
    /** Тянуть дорогу до клетки, которую игрок укажет на карте. */
    public static final int COMMAND_ROAD_TO = 14;
    /** Поставить колонию на ресурсе вне границ. */
    public static final int COMMAND_COLONY = 15;
    public static final int COMMAND_RAILROAD = 16;
    /** Тянуть железную дорогу до клетки, которую игрок укажет на карте. */
    public static final int COMMAND_RAILROAD_TO = 17;
    /** Аэродром: кнопка с овалом полосы (место в листе — по рисунку, со снимком оригинала не сверено). */
    public static final int COMMAND_AIRFIELD = 18;
    /** Обстрел: кнопка с мишенью (место в листе — по рисунку, со снимком оригинала не сверено). */
    public static final int COMMAND_BOMBARD = 19;
    /** Задания авиации: бомбёжка (кнопка с одной бомбой, как в оригинале) и дежурство (с винтом — по рисунку). */
    public static final int COMMAND_BOMBING = 20;
    public static final int COMMAND_INTERCEPT = 21;
    /** Перелёт самолёта на другую базу: кнопка с самолётом, как на снимке оригинала. */
    public static final int COMMAND_REBASE = 22;
    /** Вырубить лес (кнопка с топором) и расчистить джунгли или болото (с мачете), как в оригинале. */
    public static final int COMMAND_CLEAR_FOREST = 23;
    public static final int COMMAND_CLEAR_WETLANDS = 24;
    /**
     * Кнопки над правой панелью, как в Play the World: перебор городов (стрелки и город посередине), приказ всей
     * стопке и юнитам одного типа в ней, перебор юнитов (стрелки и юнит посередине).
     */
    public static final int COMMAND_CITY_PREV = 25;
    public static final int COMMAND_CITY = 26;
    public static final int COMMAND_CITY_NEXT = 27;
    public static final int COMMAND_STACK_ALL = 28;
    public static final int COMMAND_STACK_TYPE = 29;
    public static final int COMMAND_UNIT_PREV = 30;
    public static final int COMMAND_UNIT = 31;
    public static final int COMMAND_UNIT_NEXT = 32;
    /**
     * Квадратные кнопки на правой колонне панели, как в оригинале: D — переговоры (окно выбора державы),
     * E — экран шпионажа. Видны, только когда открыты (биты {@link #CONSOLE_DIPLOMACY}, {@link #CONSOLE_ESPIONAGE}).
     */
    public static final int COMMAND_DIPLOMACY = 33;
    public static final int COMMAND_ESPIONAGE = 34;
    /** Улучшить устаревший юнит в своём городе за золото: кнопка с молнией, как в оригинале (U). */
    public static final int COMMAND_UPGRADE = 35;
    public static final int CONSOLE_DIPLOMACY = 1;
    public static final int CONSOLE_ESPIONAGE = 2;
    /** Что выбранный юнит может сделать прямо сейчас: биты для {@code abilities}; кнопки остального не видны. */
    public static final int CAN_FOUND_CITY = 1;
    public static final int CAN_ROAD = 2;
    public static final int CAN_MINE = 4;
    public static final int CAN_IRRIGATE = 8;
    public static final int CAN_FORTRESS = 16;
    public static final int CAN_PILLAGE = 32;
    public static final int CAN_JOIN_CITY = 64;
    public static final int CAN_ROAD_TO = 128;
    public static final int CAN_SKIP = 256;
    public static final int CAN_WAIT = 512;
    public static final int CAN_FORTIFY = 1024;
    public static final int CAN_SENTRY = 2048;
    public static final int CAN_GOTO = 4096;
    public static final int CAN_DISBAND = 8192;
    public static final int CAN_COLONY = 16384;
    public static final int CAN_RAILROAD = 32768;
    public static final int CAN_RAILROAD_TO = 65536;
    public static final int CAN_AIRFIELD = 131072;
    public static final int CAN_BOMBARD = 262144;
    public static final int CAN_BOMBING = 524288;
    public static final int CAN_INTERCEPT = 1048576;
    public static final int CAN_REBASE = 2097152;
    public static final int CAN_CLEAR_FOREST = 4194304;
    public static final int CAN_CLEAR_WETLANDS = 8388608;
    public static final int CAN_UPGRADE = 16777216;

    /** Кнопки меню вверху слева, как в оригинале: меню, цивилопедия, советники. */
    public static final int MENU_NONE = -1;
    public static final int MENU_MENU = 0;
    public static final int MENU_PEDIA = 1;
    public static final int MENU_ADVISORS = 2;
}
