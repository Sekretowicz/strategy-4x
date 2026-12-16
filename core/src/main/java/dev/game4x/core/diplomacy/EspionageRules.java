package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.EspionageParams;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.mechanics.VisionRules;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Миссии дипломатов и шпионов, как на экране шпионажа Civ3. Миссии — {@code GameRules.diplomacy().missions()}
 * (из .biq — секция ESPN): у каждой отмечено, кто её проводит. Дипломатические миссии открывает технология
 * посольств ({@link TechDef#TAG_EMBASSY}), и все, кроме самого посольства, идут через посольство у цели.
 * Шпионские открывает разведуправление ({@link BuildingDef#TAG_SPY_MISSIONS}); все, кроме внедрения, требуют
 * внедрённого у цели шпиона ({@link World#hasSpy}).
 *
 * <p>Цена — по формуле оригинала {@code base × dist × level + base × X} ({@link #cost}); у рискованных миссий
 * ({@link #risky}) игрок выбирает режим риска: осторожность дороже, но надёжнее (числа —
 * {@code DiplomacyParams.espionage}). Исполняются посольство, осмотр города, кража технологии и карты, внедрение
 * и разоблачение шпиона; у кражи планов, пропаганды и саботажа проверка доходит до {@link Mission#NOT_IMPLEMENTED}.
 * Пойманный исполнитель — обида цели ({@link AttitudeRules}, {@link World#caughtSpying}): войны он не объявляет,
 * пойманный шпион пропадает.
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

    /** Режимы риска рискованной миссии: номер в массивах {@link EspionageParams}. */
    public static final int IMMEDIATELY = 0;
    public static final int CAREFULLY = 1;
    public static final int SAFELY = 2;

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
        /** Город не того игрока или не выбран. */
        NO_CITY,
        /** Посольство или шпион уже есть. */
        ALREADY,
        /** Отказ правил посольства ({@link DiplomacyRules#canEstablishEmbassy}): война, нет столицы. */
        EMBASSY_REFUSED,
        /** Миссия без города идёт в столицу цели, а столицы нет. */
        NO_CAPITAL,
        /** Внедрение недавно провалилось: новая попытка пока закрыта. */
        BARRED,
        /** Рискованной миссии не выбран режим риска. */
        NO_RISK,
        /** Не хватает золота на миссию. */
        NO_GOLD,
        /** Правила миссию пускают, но её механики в ядре ещё нет. */
        NOT_IMPLEMENTED
    }

    /** Чем кончилась миссия; {@link #REFUSED} — правила её не пустили, и ничего не изменилось. */
    public enum Outcome {
        REFUSED,
        SUCCESS,
        /** Исполнитель ушёл непойманным, но ничего не добыл. */
        FAILED,
        /** Исполнителя поймали: инцидент, шпион пропал. */
        CAUGHT,
        /** Красть нечего: цель не знает ничего, что игрок мог бы изучить. */
        UNABLE
    }

    private static final Outcome[] OUTCOMES = Outcome.values();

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
                if (tech == World.NONE || world.players().knows(player, tech)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Есть ли у игрока разведуправление: город с постройкой {@link BuildingDef#TAG_SPY_MISSIONS}. */
    public static boolean intelligenceCenter(World world, int player) {
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && BuildingRules.hasTag(world, city, BuildingDef.TAG_SPY_MISSIONS)) {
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

    /** Внедрён ли у {@code host} шпион игрока. */
    public static boolean hasSpy(World world, int player, int host) {
        return world.diplomacy().hasSpy(player, host);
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
     * Рискованная ли миссия: игрок выбирает, сколько заплатить за осторожность («Immediately», «Carefully»,
     * «Safely»), и от этого зависит, поймают ли исполнителя. Посольство и осмотр города удаются всегда, пропаганду
     * не ловят, у внедрения шанс один (провал — поимка).
     */
    public static boolean risky(MissionDef mission) {
        return switch (mission.id()) {
            case MISSION_EMBASSY, MISSION_INVESTIGATE_CITY, MISSION_PROPAGANDA, MISSION_PLANT_SPY -> false;
            default -> true;
        };
    }

    /** Есть ли у миссии механика в ядре. */
    public static boolean implemented(MissionDef mission) {
        return switch (mission.id()) {
            case MISSION_STEAL_PLANS, MISSION_PROPAGANDA, MISSION_SABOTAGE -> false;
            default -> true;
        };
    }

    /**
     * Пускают ли правила миссию игрока против другого — без денег и режима риска. Город проверяется, только если
     * он задан и миссии нужен ({@link #needsCity}); {@link World#NONE} — проверка без города: «доступна ли миссия
     * этой державе».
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
        if (!world.diplomacy().hasContact(player, target)) {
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
            if (world.diplomacy().hasEmbassy(player, target)) {
                return Mission.ALREADY;
            }
        } else if (!spy && !world.diplomacy().hasEmbassy(player, target)) {
            return Mission.NO_EMBASSY;
        }
        boolean plant = def.id().equals(MISSION_PLANT_SPY);
        if (spy && plant == hasSpy(world, player, target)) {
            return plant ? Mission.ALREADY : Mission.NO_SPY;
        }
        if (city != World.NONE && needsCity(def) && (city >= world.cities().count() || world.cities().owner(city) != target)) {
            return Mission.NO_CITY;
        }
        if (embassy) {
            // Деньги — в проверке с режимом риска: цена посольства своя, по формуле миссии.
            return DiplomacyRules.canEstablishEmbassy(world, player, target, 0) == DiplomacyRules.Embassy.OK
                    ? Mission.OK : Mission.EMBASSY_REFUSED;
        }
        if (!implemented(def)) {
            return Mission.NOT_IMPLEMENTED;
        }
        if (plant && world.diplomacy().spyBarred(player, target)) {
            return Mission.BARRED;
        }
        return !needsCity(def) && DiplomacyRules.capital(world, target) == World.NONE ? Mission.NO_CAPITAL
                : Mission.OK;
    }

    /**
     * Можно ли провести миссию сейчас: правила пускают ({@link #canPerform(World, int, int, int, boolean, int)}),
     * город выбран (если нужен), режим риска выбран (если миссия рискованная) и на неё хватает золота.
     *
     * @param risk режим риска ({@link #IMMEDIATELY}...); у нерискованной миссии не важен
     */
    public static Mission canPerform(World world, int player, int target, int mission, boolean spy, int city,
                                     int risk) {
        Mission verdict = canPerform(world, player, target, mission, spy, city);
        if (verdict != Mission.OK) {
            return verdict;
        }
        MissionDef def = world.rules().diplomacy().missions().get(mission);
        if (needsCity(def) && city == World.NONE) {
            return Mission.NO_CITY;
        }
        if (risky(def) && (risk < 0 || risk >= EspionageParams.RISKS)) {
            return Mission.NO_RISK;
        }
        return world.players().playerGold(player) < cost(world, player, target, mission, city, risk) ? Mission.NO_GOLD
                : Mission.OK;
    }

    /**
     * Цена миссии в золоте по формуле оригинала: {@code base × dist × level + base × X}, у рискованной миссии —
     * с наценкой режима риска. {@code base} — базовая цена миссии, {@code dist} — расстояние от города цели (у миссий
     * без города — её столицы) до ближайшего города игрока, {@code level} — 1 у посёлка, 2 у города, 3 у мегаполиса.
     * Второе слагаемое: у посольства {@code base + размер} (так в статье), у осмотра {@code base × размер}, у кражи
     * технологии {@code base × технологий цели × techRate / 100}, у кражи карты {@code base × средняя сторона карты},
     * у внедрения и разоблачения — {@code base}.
     *
     * @param city город цели; у миссий без города не важен
     * @param risk режим риска; у нерискованной миссии не важен
     * @return цена или -1, если её не посчитать: нет города или столицы, не выбран режим риска, нет механики
     */
    public static int cost(World world, int player, int target, int mission, int city, int risk) {
        if (mission < 0 || mission >= world.rules().diplomacy().missions().size() || target < 0
                || target >= world.playerCount()) {
            return -1;
        }
        MissionDef def = world.rules().diplomacy().missions().get(mission);
        int site = needsCity(def) ? city : DiplomacyRules.capital(world, target);
        if (!implemented(def) || site == World.NONE || site >= world.cities().count() || world.cities().owner(site) != target
                || risky(def) && (risk < 0 || risk >= EspionageParams.RISKS)) {
            return -1;
        }
        long base = def.baseCost();
        long price = base * distance(world, player, site) * (CityYield.sizeLevel(world, site) + 1);
        GridTopology grid = world.map().grid();
        price += switch (def.id()) {
            case MISSION_EMBASSY -> base + world.cities().population(site);
            case MISSION_INVESTIGATE_CITY -> base * world.cities().population(site);
            case MISSION_STEAL_TECH -> base * techCount(world, target) * world.rules().techRate() / 100;
            case MISSION_STEAL_MAP -> base * ((grid.width() + grid.height()) / 2);
            default -> base;
        };
        if (risky(def)) {
            price = price * world.rules().diplomacy().espionage().costPercent(risk) / 100;
        }
        return (int) Math.min(Integer.MAX_VALUE, price);
    }

    /** Расстояние от города до ближайшего города игрока; городов нет — ноль. */
    private static int distance(World world, int player, int city) {
        GridTopology grid = world.map().grid();
        int best = Integer.MAX_VALUE;
        for (int own = 0; own < world.cities().count(); own++) {
            if (world.cities().owner(own) == player) {
                best = Math.min(best, grid.distance(world.cities().tile(city), world.cities().tile(own)));
            }
        }
        return best == Integer.MAX_VALUE ? 0 : best;
    }

    private static int techCount(World world, int player) {
        int count = 0;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            count += world.players().knows(player, tech) ? 1 : 0;
        }
        return count;
    }

    /**
     * Проводит миссию и платит за неё ({@link #cost}). Посольство и осмотр города удаются всегда (осмотр в мире
     * ничего не меняет — город покажет клиент). Внедрение удаётся с шансом {@code plantPercent}; провал — поимка, и
     * новая попытка закрыта, пока запрет не снимет {@link #endTurn}. У рискованной миссии сначала бросок «не
     * попался» (шанс от исполнителя и режима риска), потом «добился своего» ({@code successPercent}): кража
     * технологии даёт случайную из тех, что цель знает, а игрок может изучать (нет таких — {@link Outcome#UNABLE}
     * без бросков); кража карты — карту цели ({@link VisionRules#giveMap}); разоблачение убирает шпиона цели у
     * игрока (нет его — провал). Пойманный — обида цели ({@link AttitudeRules}), пойманный шпион пропадает.
     * Деньги платятся при любом итоге, кроме отказа.
     *
     * @param risk   режим риска; у нерискованной миссии не важен
     * @param random генератор бросков
     * @return итог — {@link #outcome} и {@link #stolenTech}; при отказе ({@link Outcome#REFUSED}) мир не меняется,
     *         причину скажет {@link #canPerform(World, int, int, int, boolean, int, int)}
     */
    public static int perform(World world, int player, int target, int mission, boolean spy, int city, int risk,
                              RandomGenerator random) {
        if (canPerform(world, player, target, mission, spy, city, risk) != Mission.OK) {
            return result(Outcome.REFUSED, World.NONE);
        }
        MissionDef def = world.rules().diplomacy().missions().get(mission);
        EspionageParams params = world.rules().diplomacy().espionage();
        world.players().setPlayerGold(player, world.players().playerGold(player) - cost(world, player, target, mission, city, risk));
        switch (def.id()) {
            case MISSION_EMBASSY -> {
                world.diplomacy().setEmbassy(player, target);
                return result(Outcome.SUCCESS, World.NONE);
            }
            case MISSION_INVESTIGATE_CITY -> {
                return result(Outcome.SUCCESS, World.NONE);
            }
            case MISSION_PLANT_SPY -> {
                if (roll(random, params.plantPercent())) {
                    world.diplomacy().setSpy(player, target, true);
                    return result(Outcome.SUCCESS, World.NONE);
                }
                world.diplomacy().setSpyBarred(player, target, true);
                AttitudeRules.offend(world, target, player, AttitudeParams.Grievance.CAUGHT_SPYING);
                return result(Outcome.CAUGHT, World.NONE);
            }
            default -> {
            }
        }
        boolean steal = def.id().equals(MISSION_STEAL_TECH);
        int stealable = steal ? stealable(world, player, target, -1) : 0;
        if (steal && stealable == 0) {
            return result(Outcome.UNABLE, World.NONE);
        }
        if (!roll(random, params.escapePercent(spy, risk))) {
            AttitudeRules.offend(world, target, player, AttitudeParams.Grievance.CAUGHT_SPYING);
            if (spy) {
                world.diplomacy().setSpy(player, target, false);
            }
            return result(Outcome.CAUGHT, World.NONE);
        }
        boolean expose = def.id().equals(MISSION_EXPOSE_SPY);
        if (expose && !world.diplomacy().hasSpy(target, player) || !roll(random, params.successPercent())) {
            return result(Outcome.FAILED, World.NONE);
        }
        int tech = World.NONE;
        if (steal) {
            tech = stealable(world, player, target, random.nextInt(stealable));
            world.players().learn(player, tech);
        } else if (def.id().equals(MISSION_STEAL_MAP)) {
            VisionRules.giveMap(world, target, player, false);
        } else if (expose) {
            world.diplomacy().setSpy(target, player, false);
        }
        return result(Outcome.SUCCESS, tech);
    }

    /**
     * Технологии, которые игрок может украсть у цели: она их знает, а он может изучать
     * ({@link ResearchRules#canResearch}, как при обмене). {@code pick} меньше нуля — сколько их; иначе номер
     * технологии, {@code pick}-й по порядку.
     */
    private static int stealable(World world, int player, int target, int pick) {
        int count = 0;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (world.players().knows(target, tech) && !world.players().knows(player, tech)
                    && ResearchRules.canResearch(world, player, tech)) {
                if (count == pick) {
                    return tech;
                }
                count++;
            }
        }
        return count;
    }

    private static boolean roll(RandomGenerator random, int percent) {
        return random.nextInt(100) < percent;
    }

    private static int result(Outcome outcome, int tech) {
        return outcome.ordinal() | (tech + 1) << 8;
    }

    /** Чем кончилась миссия, по итогу {@link #perform}. */
    public static Outcome outcome(int result) {
        return OUTCOMES[result & 0xFF];
    }

    /** Украденная технология по итогу {@link #perform} или {@link World#NONE}. */
    public static int stolenTech(int result) {
        return (result >>> 8) - 1;
    }

    /**
     * Конец хода: запрет на новое внедрение после провала снимается с шансом один из {@code plantRetryOneIn} —
     * по парам в порядке номеров, бросок только за стоящий запрет (без запретов генератор не трогается).
     */
    public static void endTurn(World world, RandomGenerator random) {
        int oneIn = world.rules().diplomacy().espionage().plantRetryOneIn();
        if (oneIn <= 0) {
            return;
        }
        for (int player = 0; player < world.playerCount(); player++) {
            for (int host = 0; host < world.playerCount(); host++) {
                if (world.diplomacy().spyBarred(player, host) && random.nextInt(oneIn) == 0) {
                    world.diplomacy().setSpyBarred(player, host, false);
                }
            }
        }
    }
}
