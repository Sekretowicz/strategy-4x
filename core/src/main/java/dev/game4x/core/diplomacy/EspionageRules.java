package dev.game4x.core.diplomacy;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.world.World;

/**
 * Миссии дипломатов и шпионов, как на экране шпионажа Civ3. Миссии — {@code GameRules.diplomacy().missions()}
 * (из .biq — секция ESPN): у каждой отмечено, кто её проводит. Дипломатические миссии открывает технология
 * посольств ({@link TechDef#TAG_EMBASSY}), и все, кроме самого посольства, идут через посольство у цели.
 * Шпионские открывает разведуправление ({@link BuildingDef#TAG_SPY_MISSIONS}); все, кроме внедрения, требуют
 * внедрённого у цели шпиона, а внедрённых шпионов в ядре пока нет.
 *
 * <p>Исполняется пока только посольство ({@link DiplomacyRules#establishEmbassy}); у остальных миссий проверка
 * доходит до {@link Mission#NOT_IMPLEMENTED}: правила их пускают, механики ещё нет.
 */
public final class EspionageRules {

    /** id миссий; из .biq — по порядку записей ESPN. */
    public static final String MISSION_EMBASSY = "build_embassy";
    public static final String MISSION_INVESTIGATE_CITY = "investigate_city";
    public static final String MISSION_STEAL_TECH = "steal_technology";
    public static final String MISSION_STEAL_MAP = "steal_world_map";
    public static final String MISSION_PLANT_SPY = "plant_spy";
    public static final String MISSION_STEAL_PLANS = "steal_plans";
    public static final String MISSION_PROPAGANDA = "initiate_propaganda";
    public static final String MISSION_SABOTAGE = "sabotage_production";
    public static final String MISSION_EXPOSE_SPY = "expose_enemy_spy";

    /** Можно ли провести миссию; всё, кроме {@link #OK}, — причина отказа. */
    public enum Mission {
        OK,
        SELF,
        NO_PLAYER,
        BARBARIANS,
        /** В правилах нет дипломатии или такой миссии. */
        NO_DIPLOMACY,
        NO_CONTACT,
        /** Эту миссию не проводит выбранный исполнитель (дипломат или шпион). */
        WRONG_AGENT,
        /** Дипломату нужна технология посольств. */
        NO_TECH,
        /** Шпиону нужно разведуправление. */
        NO_CENTER,
        /** Дипломатическая миссия идёт через посольство у цели, а его нет. */
        NO_EMBASSY,
        /** Шпионская миссия требует внедрённого у цели шпиона. */
        NO_SPY,
        /** Город не того игрока. */
        NO_CITY,
        /** Посольство уже есть. */
        ALREADY,
        /** Отказ правил посольства ({@link DiplomacyRules#canEstablishEmbassy}): война, нет столицы, нет денег. */
        EMBASSY_REFUSED,
        /** Правила миссию пускают, но её механики в ядре ещё нет. */
        NOT_IMPLEMENTED
    }

    private EspionageRules() {
    }

    /** Открыты ли игроку дипломатические миссии: знает технологию посольств, и дипломатия в игре есть. */
    public static boolean diplomaticAdvance(World world, int player) {
        return world.rules().diplomacy().active() && DiplomacyRules.knowsTag(world, player, TechDef.TAG_EMBASSY);
    }

    /**
     * Знает ли игрок технологию, открывающую разведуправление. Нет такой постройки в правилах — {@code false}.
     */
    public static boolean espionageAdvance(World world, int player) {
        for (BuildingDef building : world.buildings()) {
            if (building.tags().contains(BuildingDef.TAG_SPY_MISSIONS)) {
                int tech = building.requiresTech() == null ? World.NONE : world.techIndex(building.requiresTech());
                if (tech == World.NONE || world.knows(player, tech)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Есть ли у игрока разведуправление: город с постройкой {@link BuildingDef#TAG_SPY_MISSIONS}. */
    public static boolean intelligenceCenter(World world, int player) {
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player && BuildingRules.hasTag(world, city, BuildingDef.TAG_SPY_MISSIONS)) {
                return true;
            }
        }
        return false;
    }

    /** Может ли игрок вести хоть какой-то шпионаж: дипломатами или шпионами. */
    public static boolean canConduct(World world, int player) {
        return !world.rules().diplomacy().missions().isEmpty()
                && (diplomaticAdvance(world, player) || intelligenceCenter(world, player));
    }

    /** Внедрён ли у {@code host} шпион игрока. Внедрения в ядре пока нет: всегда {@code false}. */
    public static boolean hasSpy(World world, int player, int host) {
        return false;
    }

    /** Нужен ли миссии город цели (а не держава целиком). */
    public static boolean needsCity(MissionDef mission) {
        return switch (mission.id()) {
            case MISSION_INVESTIGATE_CITY, MISSION_STEAL_TECH, MISSION_STEAL_MAP, MISSION_STEAL_PLANS,
                 MISSION_PROPAGANDA, MISSION_SABOTAGE -> true;
            default -> false;
        };
    }

    /**
     * Рискованная ли миссия: исполнителя могут поймать, и игрок выбирает, сколько заплатить за осторожность
     * («Immediately», «Carefully», «Safely»). Посольство и осмотр города удаются всегда, пропаганду не ловят.
     */
    public static boolean risky(MissionDef mission) {
        return switch (mission.id()) {
            case MISSION_EMBASSY, MISSION_INVESTIGATE_CITY, MISSION_PROPAGANDA -> false;
            default -> true;
        };
    }

    /**
     * Может ли игрок провести миссию против другого. Город проверяется, только если он задан и миссии нужен
     * ({@link #needsCity}); {@link World#NONE} — проверка без города: «доступна ли миссия этой державе».
     *
     * @param mission номер миссии в {@code GameRules.diplomacy().missions()}
     * @param spy     исполнитель — шпион, а не дипломат
     */
    public static Mission canPerform(World world, int player, int target, int mission, boolean spy, int city) {
        if (player == target) {
            return Mission.SELF;
        }
        if (player == world.barbarianPlayer() || target == world.barbarianPlayer()) {
            return Mission.BARBARIANS;
        }
        if (player < 0 || target < 0 || player >= world.playerCount() || target >= world.playerCount()) {
            return Mission.NO_PLAYER;
        }
        if (mission < 0 || mission >= world.rules().diplomacy().missions().size()) {
            return Mission.NO_DIPLOMACY;
        }
        MissionDef def = world.rules().diplomacy().missions().get(mission);
        if (!world.hasContact(player, target)) {
            return Mission.NO_CONTACT;
        }
        if (spy ? !def.spies() : !def.diplomats()) {
            return Mission.WRONG_AGENT;
        }
        if (!spy && !diplomaticAdvance(world, player)) {
            return Mission.NO_TECH;
        }
        if (spy && !intelligenceCenter(world, player)) {
            return Mission.NO_CENTER;
        }
        boolean embassy = def.id().equals(MISSION_EMBASSY);
        if (embassy) {
            if (world.hasEmbassy(player, target)) {
                return Mission.ALREADY;
            }
        } else if (!spy && !world.hasEmbassy(player, target)) {
            return Mission.NO_EMBASSY;
        }
        boolean plant = def.id().equals(MISSION_PLANT_SPY);
        if (spy && plant == hasSpy(world, player, target)) {
            return plant ? Mission.ALREADY : Mission.NO_SPY;
        }
        if (city != World.NONE && needsCity(def) && (city >= world.cityCount() || world.cityOwner(city) != target)) {
            return Mission.NO_CITY;
        }
        if (embassy) {
            return DiplomacyRules.canEstablishEmbassy(world, player, target) == DiplomacyRules.Embassy.OK
                    ? Mission.OK : Mission.EMBASSY_REFUSED;
        }
        return Mission.NOT_IMPLEMENTED;
    }

    /**
     * Проводит миссию. Пока исполняется только посольство: за него платят, как в
     * {@link DiplomacyRules#establishEmbassy}.
     *
     * @return {@link Mission#OK}, если проведена; иначе причина отказа, и ничего не меняется
     */
    public static Mission perform(World world, int player, int target, int mission, boolean spy, int city) {
        Mission verdict = canPerform(world, player, target, mission, spy, city);
        if (verdict == Mission.OK) {
            DiplomacyRules.establishEmbassy(world, player, target);
        }
        return verdict;
    }
}
