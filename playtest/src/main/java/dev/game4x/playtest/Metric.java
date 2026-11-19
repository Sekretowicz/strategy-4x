package dev.game4x.playtest;

import java.util.List;
import java.util.Locale;

/**
 * Метрики игрока: число на игрока на каждый замер. В JSON и критериях метрика называется строчными буквами
 * ({@code units_built}). Накопительные считаются с первого хода партии; стартовые юниты в них не входят.
 */
public enum Metric {
    /** Городов. */
    CITIES,
    /** Жителей во всех городах. */
    CITIZENS,
    /** Клеток в своих границах. */
    TERRITORY,
    /** Городов в беспорядках. */
    DISORDER,
    /** Построек во всех городах. */
    BUILDINGS,
    /** Культура всех городов. */
    CULTURE,
    /** Урожай всех городов за ход: излишек еды, щиты, торговля, из неё наука и налоги. */
    FOOD_SURPLUS,
    SHIELDS,
    COMMERCE,
    SCIENCE,
    TAXES,
    /** Городов, где еды не хватает, и жителей-развлекателей. */
    STARVING,
    ENTERTAINERS,
    COLONIES,
    /**
     * Клеток, на которых стоят жители; из них неулучшенных — где рабочий игрока ещё может прибавить урожай
     * ({@code WorkerNeed.rawWorked}); их доля в процентах; сколько рабочих ИИ хочет держать ({@code WorkerNeed.wanted}).
     */
    WORKED_TILES,
    RAW_TILES,
    RAW_PERCENT,
    WORKERS_WANTED,
    /** Рабочих без работы в момент замера ({@code World.unitJob} пуст); из них стоящих в своём городе. */
    WORKERS_IDLE,
    WORKERS_IN_CITY,
    /** Клеток с жителями, закрытых для рабочих опасностью ({@code WorkerPlanner.danger}). */
    DANGER_TILES,
    /** Городов с ненулевым шансом перехода к другой державе ({@code OccupationRules.flipRisk}). */
    FLIP_RISK,
    /** Действующих сделок игрока и пунктов «ресурс» в них. */
    DEALS,
    RESOURCE_DEALS,
    /** Номер формы правления и доля науки в процентах. */
    GOVERNMENT,
    SCIENCE_RATE,
    /** Поселенцев пропало сверх основанных городов (погибли, взяты, влились в город). */
    SETTLERS_LOST,
    /**
     * Видов роскоши и стратегических ресурсов, дошедших по торговой сети хотя бы до одного города
     * ({@code TradeRules.has}); какие именно и сколько клеток с ними в границах — раздел {@code resources}.
     */
    LUXURIES,
    STRATEGIC,
    GOLD,
    /** Прирост казны за ход (за вычетом содержания построек и юнитов). */
    INCOME,
    /** Золота за ход на юнитов сверх бесплатных по форме правления ({@code GovernmentRules.unitSupport}). */
    UNIT_SUPPORT,
    /** Известных технологий. */
    TECHS,
    ERA,
    SCORE,
    /** С кем из игроков сейчас война. */
    WARS,
    /** Юнитов всего и по родам: каждый тип входит ровно в один род. */
    UNITS,
    SETTLERS,
    WORKERS,
    OFFENSE,
    DEFENSE,
    ARTILLERY,
    NAVAL,
    OTHER_UNITS,
    /** Юнитов с приказом военного замысла и похода на лагерь. */
    ON_CAMPAIGN,
    ON_HUNT,
    /**
     * Армии глазами ИИ ({@code MilitaryPower} с числами планировщика производства): своя атака и защита, от какой
     * чужой атаки защищаться и какую чужую защиту пробивать.
     */
    ARMY_ATTACK,
    ARMY_DEFENSE,
    THREAT,
    RESISTANCE,
    /** Накопительно: юнитов появилось (построено). */
    UNITS_BUILT,
    /** Накопительно: юнитов пропало — погибли, основали город, влились в него, ушли в колонию. */
    UNITS_GONE,
    /** Накопительно: юнитов взято у игрока в плен. */
    UNITS_CAPTURED,
    /** Накопительно: построек достроено. */
    BUILDINGS_BUILT,
    /** Накопительно: городов основано, взято, потеряно (взяты или разрушены). */
    CITIES_FOUNDED,
    CITIES_TAKEN,
    CITIES_LOST,
    /** Накопительно: боёв с варварами и между игроками, всего и выигранных (напал и победил или выстоял). */
    BARBARIAN_BATTLES,
    BARBARIAN_BATTLES_WON,
    PLAYER_BATTLES,
    PLAYER_BATTLES_WON,
    /** Накопительно: военных замыслов, походов на лагеря, разорённых походами лагерей. */
    CAMPAIGNS,
    HUNTS,
    HUNTS_DROPPED,
    CAMPS_CLEARED,
    /** Накопительно: сделок подписано; технологий получено и отдано по сделкам. */
    TRADES,
    TECHS_GOT,
    TECHS_GIVEN,
    /** Накопительно: сделок сорвано этим игроком (отменил или порвал войной раньше срока) и всего кончилось. */
    DEALS_BROKEN,
    DEALS_ENDED,
    /** Накопительно: вылетов на бомбёжку, из них долетевших; сбито своих самолётов; юнитов убито с воздуха. */
    SORTIES,
    SORTIES_HIT,
    PLANES_SHOT_DOWN,
    AIR_KILLS,
    /** Накопительно: воздушных боёв — вылетов игрока, встреченных перехватчиком, и из них сбитых перехватчиков. */
    AIR_BATTLES,
    INTERCEPTORS_LOST,
    /** Накопительно: залпов стрелков (обстрел) и убитых ими юнитов. */
    VOLLEYS,
    VOLLEY_KILLS,
    /** Накопительно: конвоев замыслов вышло, бойцов высажено, ударов с борта. */
    CONVOYS,
    LANDINGS,
    SHIP_ATTACKS,
    /** Накопительно: поселенцев посажено на корабль к месту за морем; поселенцев влилось в города без места. */
    COLONISTS_SAILED,
    SETTLERS_JOINED,
    /**
     * Накопительно: сверки расстановки жителей точным перебором ({@code CitizenOracle}) сразу после хода ИИ —
     * по городу на ход, кроме городов в беспорядках; в скольких перебор нашёл больше щитов и торговли при той же
     * еде, сколько их недодано всего (щиты × 3 + торговля × 2), и сколько раз город стоял, хотя мог бы расти.
     */
    ORACLE_CHECKS,
    ORACLE_WORSE,
    ORACLE_LOSS,
    ORACLE_MISSED_GROWTH,
    /** Накопительно: город сменил то, что строит, не достроив, при начатом ящике щитов. */
    PRODUCTION_SWITCHES,
    /** Накопительно: на клетке в своих границах шахту сменило орошение или наоборот — прежняя работа выброшена. */
    FIELD_REPLACED,
    /**
     * Коррупция и армия, читаются из мира в момент замера (стоят в конце перечисления, чтобы не сдвигать накопительные в
     * сохранённых партиях; замер пишет их после счётчиков): средняя доля потерянной торговли городов державы и самого
     * потерявшего города, в процентах; средняя доля потерянных щитов (waste); городов, где сейчас праздник; юнитов с атакой —
     * от них растёт коррупция.
     */
    CORRUPTION,
    CORRUPTION_MAX,
    WASTE,
    CELEBRATING,
    ARMY_UNITS;

    /** Первая накопительная метрика: всё до неё читается из мира в момент замера, кроме последних пяти — они тоже из мира. */
    static final Metric FIRST_COUNTER = UNITS_BUILT;

    /**
     * Группы метрик для выбора, что писать в отчёт (окно запуска, {@code PlaytestSpec.LogSpec.metrics}): каждая
     * метрика — ровно в одной группе (тест {@code MetricGroupsTest}).
     */
    static final java.util.Map<String, List<Metric>> GROUPS = groups();

    /**
     * Метрики, которые остаются в рядах при любом фильтре: их читают выжимка ({@code Summary}) и сравнения
     * ({@code Compare}).
     */
    static final java.util.Set<Metric> REQUIRED = java.util.Collections.unmodifiableSet(java.util.EnumSet.of(
            CITIES, CITIZENS, WORKERS, RAW_PERCENT, UNITS, LUXURIES, STRATEGIC, TECHS, GOLD, UNITS_BUILT, UNITS_GONE,
            BARBARIAN_BATTLES, BARBARIAN_BATTLES_WON, PLAYER_BATTLES, PLAYER_BATTLES_WON, CITIES_TAKEN, CITIES_LOST,
            TRADES, TECHS_GOT, TECHS_GIVEN, CORRUPTION, WASTE, ARMY_UNITS));

    private static java.util.Map<String, List<Metric>> groups() {
        java.util.Map<String, List<Metric>> groups = new java.util.LinkedHashMap<>();
        groups.put("Cities", List.of(CITIES, CITIZENS, TERRITORY, DISORDER, BUILDINGS, CULTURE, STARVING,
                ENTERTAINERS, COLONIES, FLIP_RISK, CITIES_FOUNDED, CITIES_TAKEN, CITIES_LOST, BUILDINGS_BUILT,
                PRODUCTION_SWITCHES));
        groups.put("Economy", List.of(FOOD_SURPLUS, SHIELDS, COMMERCE, SCIENCE, TAXES, GOLD, INCOME, UNIT_SUPPORT, GOVERNMENT,
                SCIENCE_RATE, TECHS, ERA, SCORE, LUXURIES, STRATEGIC));
        groups.put("Corruption", List.of(CORRUPTION, CORRUPTION_MAX, WASTE, CELEBRATING, ARMY_UNITS));
        groups.put("Workers", List.of(WORKED_TILES, RAW_TILES, RAW_PERCENT, WORKERS_WANTED, WORKERS_IDLE,
                WORKERS_IN_CITY, DANGER_TILES, FIELD_REPLACED));
        groups.put("Citizen oracle", List.of(ORACLE_CHECKS, ORACLE_WORSE, ORACLE_LOSS, ORACLE_MISSED_GROWTH));
        groups.put("Army", List.of(UNITS, SETTLERS, WORKERS, OFFENSE, DEFENSE, ARTILLERY, NAVAL, OTHER_UNITS,
                UNITS_BUILT, UNITS_GONE, UNITS_CAPTURED, SETTLERS_LOST, SETTLERS_JOINED, COLONISTS_SAILED));
        groups.put("War", List.of(WARS, ON_CAMPAIGN, ON_HUNT, ARMY_ATTACK, ARMY_DEFENSE, THREAT, RESISTANCE,
                BARBARIAN_BATTLES, BARBARIAN_BATTLES_WON, PLAYER_BATTLES, PLAYER_BATTLES_WON, CAMPAIGNS, HUNTS,
                HUNTS_DROPPED, CAMPS_CLEARED));
        groups.put("Air, sea, bombard", List.of(SORTIES, SORTIES_HIT, PLANES_SHOT_DOWN, AIR_KILLS, AIR_BATTLES,
                INTERCEPTORS_LOST, VOLLEYS,
                VOLLEY_KILLS, CONVOYS, LANDINGS, SHIP_ATTACKS));
        groups.put("Diplomacy", List.of(DEALS, RESOURCE_DEALS, TRADES, TECHS_GOT, TECHS_GIVEN, DEALS_BROKEN,
                DEALS_ENDED));
        return java.util.Collections.unmodifiableMap(groups);
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Метрика по имени из критерия; {@code null} — такой нет. */
    static Metric of(String key) {
        for (Metric metric : values()) {
            if (metric.key().equals(key)) {
                return metric;
            }
        }
        return null;
    }

    /** Метрики мира: число на замер. В критериях — с приставкой {@code world.}. */
    public enum Global {
        /** Лагерей варваров. */
        CAMPS,
        /** Юнитов варваров. */
        BARBARIANS,
        /** Накопительно: юнитов варваров появилось и пропало. */
        BARBARIANS_SPAWNED,
        BARBARIANS_GONE,
        /** Накопительно: лагерей появилось и пропало (разорены или ушли под чьи-то границы). */
        CAMPS_APPEARED,
        CAMPS_GONE,
        /** Клеток суши всего, из них ничьих, и клеток, где хоть кто-то из игроков может основать город. */
        LAND,
        FREE_LAND,
        CITY_SITES,
        /** Городов на карте и руин. */
        CITIES,
        RUINS,
        /** Накопительно: нарушений инвариантов мира. */
        VIOLATIONS;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Global of(String key) {
            for (Global metric : values()) {
                if (metric.key().equals(key)) {
                    return metric;
                }
            }
            return null;
        }
    }
}
