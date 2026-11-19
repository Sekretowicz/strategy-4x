package dev.game4x.core.data;

import java.util.List;

/**
 * Числа правил игры, не привязанные к типу рельефа или юнита. Пока приходят из импорта Civ3,
 * позже — из data/rules/*.json.
 *
 * @param foodPerCitizen      сколько еды за ход съедает один житель
 * @param townMaxSize         наибольший размер посёлка; город крупнее получает прибавки центра
 * @param cityMaxSize         наибольший размер города; крупнее — мегаполис
 * @param minCityDistance     города не ближе стольких шагов друг к другу (2 — не вплотную)
 * @param cityCenterFood      еда клетки под городом, каким бы ни был её рельеф
 * @param cityCenterShields   щиты клетки под посёлком; под городом на один больше, под мегаполисом на два
 * @param cityCenterCommerce  торговля клетки под посёлком; под городом на одну больше, под мегаполисом на две
 * @param capitalCommerce     торговля клетки под столицей, если она больше обычной
 * @param riverCommerce       прибавка торговли клетке, вдоль которой течёт река
 * @param borderRadius        на сколько шагов от нового города простирается его территория
 * @param growthFoodTown      сколько еды нужно накопить посёлку, чтобы вырасти на одного жителя
 * @param growthFoodCity      то же для города
 * @param growthFoodMetropolis то же для мегаполиса
 * @param workRadius          на сколько шагов от города лежат клетки, которые он может обрабатывать
 *                            (без дальних угловых — «толстый крест»)
 * @param riverDefensePercent прибавка к защите, когда нападают через реку
 * @param townDefensePercent  прибавка к защите юнита в посёлке
 * @param cityDefensePercent  то же в городе
 * @param metropolisDefensePercent то же в мегаполисе
 * @param healPerTurn         сколько очков здоровья возвращает юниту ход, проведённый на месте
 * @param experience          уровни боевого опыта от низшего к высшему; пустой список — опыта в игре нет
 * @param startExperience     уровень, с которым юнит появляется на свет: номер в {@code experience}
 * @param techRate            во сколько десятых колб обходится единица цены технологии (240 на
 *                            обычной карте Civ3: технология ценой 3 стоит 72 колбы)
 * @param minResearchTurns    быстрее технологию не изучить, сколько бы науки ни было
 * @param maxResearchTurns    дольше технология не изучается, даже без науки вовсе
 * @param scienceRatePercent  какую долю торговли игрок по умолчанию отдаёт науке; остальное — казне
 * @param jobs                работы рабочих; работы, которой здесь нет, в игре нет
 * @param workerRate          сколько «базовых ходов» работы обычный рабочий вкладывает за ход
 * @param roadMoveDivisor     во сколько раз шаг по дороге дешевле шага по ровной клетке; 1 — дороги не ускоряют
 * @param freshWaterMaxTiles  водоём не больше стольких клеток — пресное озеро, от него можно орошать
 * @param borderFactor        основание порогов культуры: границы города раздвигаются на шаг, когда его
 *                            культура достигает первой, второй, третьей степени этого числа (10, 100,
 *                            1000 при десяти); меньше двух — культура границ не двигает
 * @param maxBorderLevel      больше стольких раз культура границы города не раздвигает
 * @param fortifyDefensePercent  прибавка к защите укрепившегося юнита
 * @param fortressDefensePercent прибавка к защите юнита, стоящего в крепости
 * @param barbarians          числа о варварах; {@link BarbarianParams#NONE} — варваров в игре нет
 * @param mood                числа о настроении жителей; {@link MoodParams#NONE} — настроения в игре нет
 * @param governments         формы правления; пустой список — их в игре нет
 * @param anarchyTurns        сколько ходов длится анархия после революции
 * @param diplomacy           числа о дипломатии; {@link DiplomacyParams#NONE} — сделок и посольств в игре нет
 * @param railroadBonus       сколько еды орошению и щитов шахте прибавляет железная дорога на той же клетке
 * @param victory             условия победы и режимы партии; {@link VictoryParams#NONE} — победы в игре нет
 * @param bombard             числа обстрела и ПВО; {@link BombardParams#NONE} — обстрел бьёт только по юнитам
 * @param vision              обзор и туман войны; {@link VisionParams#NONE} — тумана нет, все видят всё
 * @param optimalCities       оптимальное число городов державы для этого размера мира (OCN в Civ3); ноль —
 *                            не задано
 * @param disease             болезни от рельефа; {@link DiseaseParams#NONE} — болезней в игре нет
 * @param optimalCitiesPercent на сколько процентов оптимального числа городов державы рассчитана коррупция (поле
 *                            уровня сложности DIFF; сто — без поправки). Само {@code optimalCities} ИИ берёт как есть
 * @param upgradeGoldPerShield улучшение юнита стоит столько золотых на каждый щит разницы в цене типов
 *                            («Unit Upgrade Cost» в RULE; в стандартных правилах Civ3 — 3); ноль — даром
 */
public record GameRules(
        int foodPerCitizen,
        int townMaxSize,
        int cityMaxSize,
        int minCityDistance,
        int cityCenterFood,
        int cityCenterShields,
        int cityCenterCommerce,
        int capitalCommerce,
        int riverCommerce,
        int borderRadius,
        int growthFoodTown,
        int growthFoodCity,
        int growthFoodMetropolis,
        int workRadius,
        int riverDefensePercent,
        int townDefensePercent,
        int cityDefensePercent,
        int metropolisDefensePercent,
        int healPerTurn,
        List<ExperienceLevel> experience,
        int startExperience,
        int techRate,
        int minResearchTurns,
        int maxResearchTurns,
        int scienceRatePercent,
        List<JobDef> jobs,
        int workerRate,
        int roadMoveDivisor,
        int freshWaterMaxTiles,
        int borderFactor,
        int maxBorderLevel,
        int fortifyDefensePercent,
        int fortressDefensePercent,
        BarbarianParams barbarians,
        MoodParams mood,
        List<GovernmentDef> governments,
        int anarchyTurns,
        DiplomacyParams diplomacy,
        int railroadBonus,
        VictoryParams victory,
        BombardParams bombard,
        VisionParams vision,
        int optimalCities,
        DiseaseParams disease,
        int upgradeGoldPerShield,
        int optimalCitiesPercent
) {
    /** Правила без поправки оптимального числа городов на сложность (сто процентов). */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn, List<ExperienceLevel> experience,
                     int startExperience, int techRate, int minResearchTurns, int maxResearchTurns,
                     int scienceRatePercent, List<JobDef> jobs, int workerRate, int roadMoveDivisor,
                     int freshWaterMaxTiles, int borderFactor, int maxBorderLevel, int fortifyDefensePercent,
                     int fortressDefensePercent, BarbarianParams barbarians, MoodParams mood,
                     List<GovernmentDef> governments, int anarchyTurns, DiplomacyParams diplomacy, int railroadBonus,
                     VictoryParams victory, BombardParams bombard, VisionParams vision, int optimalCities,
                     DiseaseParams disease, int upgradeGoldPerShield) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, experience, startExperience, techRate, minResearchTurns,
                maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor, freshWaterMaxTiles,
                borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent, barbarians, mood,
                governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision, optimalCities, disease,
                upgradeGoldPerShield, 100);
    }

    /** Те же правила с другой долей оптимального числа городов для коррупции (процент уровня сложности, DIFF). */
    public GameRules withOptimalCitiesPercent(int percent) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision,
                optimalCities, disease, upgradeGoldPerShield, percent);
    }


    /** Те же правила с другой ценой улучшения юнитов. */
    public GameRules withUpgradeCost(int goldPerShield) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision,
                optimalCities, disease, goldPerShield, optimalCitiesPercent);
    }

    /** Те же правила с другим оптимальным числом городов. */
    public GameRules withOptimalCities(int cities) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision,
                cities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Те же правила с другими числами болезней. */
    public GameRules withDisease(DiseaseParams params) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision,
                optimalCities, params, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Те же правила с другими числами обстрела. */
    public GameRules withBombard(BombardParams params) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, params, vision, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Правила без дипломатии. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn, List<ExperienceLevel> experience,
                     int startExperience, int techRate, int minResearchTurns, int maxResearchTurns,
                     int scienceRatePercent, List<JobDef> jobs, int workerRate, int roadMoveDivisor,
                     int freshWaterMaxTiles, int borderFactor, int maxBorderLevel, int fortifyDefensePercent,
                     int fortressDefensePercent, BarbarianParams barbarians, MoodParams mood,
                     List<GovernmentDef> governments, int anarchyTurns) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, experience, startExperience, techRate, minResearchTurns,
                maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor, freshWaterMaxTiles,
                borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent, barbarians, mood,
                governments, anarchyTurns, DiplomacyParams.NONE, 0, VictoryParams.NONE, BombardParams.NONE,
                VisionParams.NONE, 0, DiseaseParams.NONE, 0);
    }

    /** Те же правила с другими числами обзора (туман войны). */
    public GameRules withVision(VisionParams params) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, params, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Те же правила с другими числами о дипломатии. */
    public GameRules withDiplomacy(DiplomacyParams params) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, params, railroadBonus, victory, bombard, vision, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Правила без варваров. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn, List<ExperienceLevel> experience,
                     int startExperience, int techRate, int minResearchTurns, int maxResearchTurns,
                     int scienceRatePercent, List<JobDef> jobs, int workerRate, int roadMoveDivisor,
                     int freshWaterMaxTiles, int borderFactor, int maxBorderLevel, int fortifyDefensePercent,
                     int fortressDefensePercent) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, experience, startExperience, techRate, minResearchTurns,
                maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor, freshWaterMaxTiles,
                borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent, BarbarianParams.NONE,
                MoodParams.NONE, List.of(), 0);
    }

    /** Те же правила с другой прибавкой железной дороги. */
    public GameRules withRailroadBonus(int bonus) {
        return withTail(bonus, victory);
    }

    /** Те же правила с другими условиями победы. */
    public GameRules withVictory(VictoryParams params) {
        return withTail(railroadBonus, params);
    }

    private GameRules withTail(int bonus, VictoryParams params) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, governments, anarchyTurns, diplomacy, bonus, params, bombard, vision, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Те же правила с другими числами о варварах. */
    public GameRules withBarbarians(BarbarianParams params) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                params, mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Те же правила с формами правления. */
    public GameRules withGovernments(List<GovernmentDef> list, int anarchy) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, mood, list, anarchy, diplomacy, railroadBonus, victory, bombard, vision, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Те же правила с другими числами о настроении жителей. */
    public GameRules withMood(MoodParams params) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyDefensePercent, fortressDefensePercent,
                barbarians, params, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Правила, в которых укрепление и крепость защиты не прибавляют. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn, List<ExperienceLevel> experience,
                     int startExperience, int techRate, int minResearchTurns, int maxResearchTurns,
                     int scienceRatePercent, List<JobDef> jobs, int workerRate, int roadMoveDivisor,
                     int freshWaterMaxTiles, int borderFactor, int maxBorderLevel) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, experience, startExperience, techRate, minResearchTurns,
                maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor, freshWaterMaxTiles,
                borderFactor, maxBorderLevel, 0, 0);
    }

    /** Те же правила с другими прибавками укрепления и крепости. */
    public GameRules withFortification(int fortifyPercent, int fortressPercent) {
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood,
                cityCenterShields, cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown,
                growthFoodCity, growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent,
                cityDefensePercent, metropolisDefensePercent, healPerTurn, experience, startExperience, techRate,
                minResearchTurns, maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor,
                freshWaterMaxTiles, borderFactor, maxBorderLevel, fortifyPercent, fortressPercent, barbarians,
                mood, governments, anarchyTurns, diplomacy, railroadBonus, victory, bombard, vision, optimalCities, disease, upgradeGoldPerShield, optimalCitiesPercent);
    }

    /** Правила, в которых культура границ не двигает. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn, List<ExperienceLevel> experience,
                     int startExperience, int techRate, int minResearchTurns, int maxResearchTurns,
                     int scienceRatePercent, List<JobDef> jobs, int workerRate, int roadMoveDivisor,
                     int freshWaterMaxTiles) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, experience, startExperience, techRate, minResearchTurns,
                maxResearchTurns, scienceRatePercent, jobs, workerRate, roadMoveDivisor, freshWaterMaxTiles, 0, 0);
    }

    /** Правила без работ рабочих и без дорог. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn, List<ExperienceLevel> experience,
                     int startExperience, int techRate, int minResearchTurns, int maxResearchTurns,
                     int scienceRatePercent) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, experience, startExperience, techRate, minResearchTurns,
                maxResearchTurns, scienceRatePercent, List.of(), 2, 1, 20);
    }

    /** Правила с наукой по умолчанию: числа стандартной игры Civ3. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn, List<ExperienceLevel> experience,
                     int startExperience) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, experience, startExperience, 240, 4, 50, 50);
    }

    /** Правила без боевого опыта. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius, int riverDefensePercent, int townDefensePercent, int cityDefensePercent,
                     int metropolisDefensePercent, int healPerTurn) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, riverDefensePercent, townDefensePercent, cityDefensePercent,
                metropolisDefensePercent, healPerTurn, List.of(), 0);
    }

    /** Правила без боевых прибавок и без лечения: для расчётов, где бой не важен. */
    public GameRules(int foodPerCitizen, int townMaxSize, int cityMaxSize, int minCityDistance, int cityCenterFood,
                     int cityCenterShields, int cityCenterCommerce, int capitalCommerce, int riverCommerce,
                     int borderRadius, int growthFoodTown, int growthFoodCity, int growthFoodMetropolis,
                     int workRadius) {
        this(foodPerCitizen, townMaxSize, cityMaxSize, minCityDistance, cityCenterFood, cityCenterShields,
                cityCenterCommerce, capitalCommerce, riverCommerce, borderRadius, growthFoodTown, growthFoodCity,
                growthFoodMetropolis, workRadius, 0, 0, 0, 0, 0);
    }

    /** Числа работы или {@code null}, если такой работы в правилах нет. */
    public JobDef job(Job job) {
        for (JobDef def : jobs) {
            if (def.job() == job) {
                return def;
            }
        }
        return null;
    }

    public GameRules {
        bombard = bombard == null ? BombardParams.NONE : bombard;
        vision = vision == null ? VisionParams.NONE : vision;
        disease = disease == null ? DiseaseParams.NONE : disease;
        experience = List.copyOf(experience);
        jobs = List.copyOf(jobs);
        barbarians = barbarians == null ? BarbarianParams.NONE : barbarians;
        mood = mood == null ? MoodParams.NONE : mood;
        governments = governments == null ? List.of() : List.copyOf(governments);
        diplomacy = diplomacy == null ? DiplomacyParams.NONE : diplomacy;
        victory = victory == null ? VictoryParams.NONE : victory;
        if (upgradeGoldPerShield < 0) {
            throw new IllegalArgumentException("Upgrade cost must not be negative: " + upgradeGoldPerShield);
        }
        if (optimalCities < 0) {
            throw new IllegalArgumentException("optimalCities must not be negative: " + optimalCities);
        }
        if (optimalCitiesPercent <= 0) {
            throw new IllegalArgumentException("optimalCitiesPercent must be positive: " + optimalCitiesPercent);
        }
        if (railroadBonus < 0) {
            throw new IllegalArgumentException("Railroad bonus must not be negative: " + railroadBonus);
        }
        if (anarchyTurns < 0 || governments.size() > Byte.MAX_VALUE) {
            throw new IllegalArgumentException("Governments: " + governments.size() + ", anarchy " + anarchyTurns);
        }
        if (roadMoveDivisor < 1 || workerRate < 1) {
            throw new IllegalArgumentException("Worker rate and road divisor must be positive");
        }
        if (!experience.isEmpty() && (startExperience < 0 || startExperience >= experience.size())) {
            throw new IllegalArgumentException("Unknown start experience level " + startExperience);
        }
        if (townMaxSize <= 0 || cityMaxSize < townMaxSize) {
            throw new IllegalArgumentException("City size levels must grow: " + townMaxSize + ", " + cityMaxSize);
        }
        if (minCityDistance < 1 || borderRadius < 0 || workRadius < 1 || workRadius > 2) {
            throw new IllegalArgumentException("Unsupported city geometry: distance " + minCityDistance
                    + ", border " + borderRadius + ", work " + workRadius);
        }
        if (borderFactor < 0 || maxBorderLevel < 0) {
            throw new IllegalArgumentException("Culture borders: factor " + borderFactor + ", levels " + maxBorderLevel);
        }
    }
}
