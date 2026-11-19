package dev.game4x.core.data;

import dev.game4x.core.effect.Modifier;

import java.util.List;
import java.util.Set;

/**
 * Неизменяемое описание постройки города: обычной, малого или великого чуда. Пока приходит из
 * импорта Civ3, позже — из data/buildings/*.json.
 *
 * <p>Числа, которые есть у всякой постройки, — поля; то, что постройка меняет в городе, —
 * {@code modifiers} (проценты и прибавки, см. {@code Stat}) и {@code tags} (умения без числа).
 *
 * @param name              отображаемое имя
 * @param cost              цена в щитах; 0 и меньше — построить нельзя
 * @param maintenance       сколько золота за ход стоит владельцу содержание
 * @param culture           сколько культуры за ход даёт городу
 * @param requiresTech      id технологии, без которой не построить; {@code null} — не нужна
 * @param obsoleteTech      id технологии, после которой постройку уже не начать; {@code null} — не устаревает
 * @param requiresBuilding  id постройки, которая нужна раньше этой; {@code null} — не нужна
 * @param requiredCount     сколько таких построек нужно: одна — в этом же городе, больше — столько
 *                          городов владельца должны её иметь (биржи для Уолл-стрит)
 * @param requiresResources id ресурсов, без которых не построить
 * @param happy             сколько довольных лиц постройка даёт своему городу: каждое делает одного
 *                          недовольного жителя довольным
 */
public record BuildingDef(
        String id,
        String name,
        Kind kind,
        int cost,
        int maintenance,
        int culture,
        String requiresTech,
        String obsoleteTech,
        String requiresBuilding,
        int requiredCount,
        List<String> requiresResources,
        Set<String> tags,
        List<Modifier> modifiers,
        int happy
) {
    public enum Kind {
        /** Обычная постройка: по одной на город. */
        IMPROVEMENT,
        /** Малое чудо: одно у игрока. */
        SMALL_WONDER,
        /** Великое чудо: одно на весь мир. */
        WONDER
    }

    /** Без этой метки постройку в городах не строят (части корабля, чудеса с условиями, которых в игре нет). */
    public static final String TAG_BUILDABLE = "buildable";
    /** Дворец: город с ним — столица; у игрока он один и переезжает, когда его строят в другом городе. */
    public static final String TAG_CAPITAL = "capital";
    /**
     * Второй дворец против коррупции (Forbidden Palace, Secret Police HQ; в .biq — флаг малого чуда «reduces
     * corruption»). Такое чудо — второй центр отсчёта расстояния для коррупции ({@code CorruptionRules}); его
     * действие в своём городе задают модификаторы {@code Stat.CORRUPTION_CAP}.
     */
    public static final String TAG_SECOND_PALACE = "second_palace";
    /**
     * Разведуправление: владельцу открыты миссии шпионов ({@code EspionageRules}; в .biq — флаг малого чуда
     * «allows spy missions», Intelligence Agency).
     */
    public static final String TAG_SPY_MISSIONS = "spy_missions";
    /**
     * Космическая программа (Apollo Program; в .biq — флаг «build spaceship parts»): малое чудо открывает части
     * корабля владельцу, великое — всем.
     */
    public static final String TAG_SPACE_PROGRAM = "space_program";
    /** Владелец получает каждую технологию, известную двум другим державам, с которыми знаком (Великая библиотека). */
    public static final String TAG_SHARED_KNOWLEDGE = "shared_knowledge";
    /** Владелец не платит содержание построек торговых ({@link #TAG_COMMERCIAL}; торговая компания Смита). */
    public static final String TAG_PAYS_COMMERCIAL_UPKEEP = "pays_commercial_upkeep";
    /** Строится только в городе у воды. */
    public static final String TAG_COASTAL = "coastal";
    /** Строится только в городе у реки. */
    public static final String TAG_RIVER = "river";
    /** Строится только в городе у реки или у воды. */
    public static final String TAG_NEAR_WATER = "near_water";
    /** Нужные ресурсы должны лежать в рабочей округе города, на территории его владельца. */
    public static final String TAG_LOCAL_RESOURCES = "local_resources";
    /** Из построек с этой меткой в городе остаётся одна: новая сносит прежнюю (электростанции). */
    public static final String TAG_EXCLUSIVE = "exclusive";
    /** Позволяет посёлку вырасти в город (акведук). */
    public static final String TAG_SIZE_CITY = "size_city";
    /** Позволяет городу вырасти в мегаполис (больница). */
    public static final String TAG_SIZE_METROPOLIS = "size_metropolis";
    /**
     * Сухопутные, морские, воздушные юниты, построенные в городе, появляются на уровень опытнее; в городе с такой
     * постройкой юниты той же стихии улучшаются ({@code UnitRules.upgrade}) — казармы, гавань, аэропорт.
     */
    public static final String TAG_VETERAN_LAND = "veteran_land";
    public static final String TAG_VETERAN_SEA = "veteran_sea";
    public static final String TAG_VETERAN_AIR = "veteran_air";
    /** Чудо на всю державу: улучшение юнитов вдвое дешевле (Leonardo's Workshop). */
    public static final String TAG_HALF_UPGRADE_COST = "half_upgrade_cost";
    /** Роскошь радует город сильнее: каждый следующий её вид даёт больше счастливых лиц (рынок). */
    public static final String TAG_LUXURY_TRADE = "luxury_trade";
    /** Город торгует по морю: его торговая сеть соединена с сетями других таких городов на том же море (гавань). */
    public static final String TAG_WATER_TRADE = "water_trade";
    /** Город торгует по воздуху: его сеть соединена с сетями всех таких городов владельца (аэропорт). */
    public static final String TAG_AIR_TRADE = "air_trade";
    /** Довольные лица другим городам владельца постройка даёт только на своём материке. */
    public static final String TAG_CONTINENTAL = "continental";

    /**
     * Постройка торговых (рынок, банк): группа для скидок цивилизаций, см. {@code Stat.BUILDING_COST}. У великого
     * чуда (Колосс) метка значит другое: оно может начать золотой век цивилизации с этой чертой (в ядре его
     * ещё нет), а скидки не даёт.
     */
    public static final String TAG_COMMERCIAL = "commercial";
    /** То же для трудолюбивых (у чудес — пирамиды, Великая стена). */
    public static final String TAG_INDUSTRIOUS = "industrious";

    /** Постройка, никого не радующая. */
    public BuildingDef(String id, String name, Kind kind, int cost, int maintenance, int culture, String requiresTech,
                       String obsoleteTech, String requiresBuilding, int requiredCount,
                       List<String> requiresResources, Set<String> tags, List<Modifier> modifiers) {
        this(id, name, kind, cost, maintenance, culture, requiresTech, obsoleteTech, requiresBuilding, requiredCount,
                requiresResources, tags, modifiers, 0);
    }

    /** Обычная постройка без требований: цена, содержание, культура и то, что она меняет. */
    public BuildingDef(String id, int cost, int maintenance, int culture, Set<String> tags, List<Modifier> modifiers) {
        this(id, null, Kind.IMPROVEMENT, cost, maintenance, culture, null, null, null, 0, null, tags, modifiers);
    }

    public BuildingDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("BuildingDef.id is required");
        }
        name = name == null || name.isBlank() ? id : name;
        kind = kind == null ? Kind.IMPROVEMENT : kind;
        requiresResources = requiresResources == null ? List.of() : List.copyOf(requiresResources);
        tags = tags == null ? Set.of() : Set.copyOf(tags);
        modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
        if (requiresBuilding != null && requiredCount < 1) {
            requiredCount = 1;
        }
        if (maintenance < 0 || culture < 0) {
            throw new IllegalArgumentException("BuildingDef maintenance and culture must not be negative: " + id);
        }
    }
}
