package dev.game4x.civ3;

import dev.game4x.core.ai.UnitRole;
import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.BarbarianScale;
import dev.game4x.core.data.BombardParams;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.data.DiseaseParams;
import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.BargainParams;
import dev.game4x.core.data.EspionageParams;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.data.BuildFocus;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.OccupationParams;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.data.VisionParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.EspionageRules;
import dev.game4x.core.rules.AirRules;
import dev.game4x.core.rules.BombardRules;
import dev.game4x.core.rules.TransportRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Сценарий Civ3, переведённый в модель {@code core}. Всё, что знает о формате оригинала,
 * остаётся в этом модуле; наружу выходят только типы ядра.
 *
 * <p>Пока импортируются типы рельефа, ресурсы, числа правил, карта (рельеф, признаки клеток,
 * реки, ресурсы, стартовые позиции), типы юнитов, города (с накопленной культурой) и юниты с их владельцами. Улучшения
 * клеток в файле есть, но в {@code core} их из сценария ещё не берут; постройки читает {@link Civ3Buildings}.
 *
 * @param title         название сценария; пустое, если автор его не задал
 * @param world         карта и расставленные автором города
 * @param resourceIcons номер картинки в листе {@code resources.pcx} для id каждого ресурса:
 *                      знание о графике, которому в {@code core} не место
 * @param unitIcons     номер картинки в листе {@code units_32.pcx} для id каждого типа юнита
 * @param rangedUnits   id типов, которые нападают, не сходя с места (стрелки, орудия); остальные
 *                      перед боем подбегают к цели
 * @param civColors     номер цвета цивилизации (палитры {@code ntpNN.pcx}) по её id
 * @param civCultures   культурная группа цивилизации по её id (0 — американская, 1 — европейская,
 *                      2 — средиземноморская, 3 — ближневосточная, 4 — азиатская): по ней выбираются
 *                      вид городов и лица жителей
 * @param techPositions место рамки технологии на экране научного советника по её id: {@code {x, y}}
 * @param techPediaKeys ключ записи цивилопедии по id технологии (например {@code TECH_Alphabet}):
 *                      по нему в {@code PediaIcons.txt} находится значок
 * @param unitPediaKeys ключ записи цивилопедии по id типа юнита (например {@code PRTO_Warrior})
 * @param techBuildings ключи цивилопедии построек и чудес, которые открывает технология, по её id:
 *                      экран науки рисует их значки в рамке технологии
 * @param buildingPediaKeys ключ записи цивилопедии по id постройки (например {@code BLDG_Granary})
 * @param civWords      слова для сообщений советников по id цивилизации: {@code {народ во множественном
 *                      числе («Romans»), титул правителя («Caesar»)}}
 * @param civPediaKeys  ключ записи цивилопедии по id цивилизации (например {@code RACE_Americans}): по нему
 *                      в {@code PediaIcons.txt} находятся портреты правителя
 * @param civNumbers    номер записи RACE по id цивилизации: блок её реплик в {@code Text/diplomacy.txt}
 * @param eraResearchers как народ зовёт учёных в каждой эпохе ({@link #eraResearchers(BiqFile)})
 */
public record Civ3Scenario(String title, World world, Map<String, Integer> resourceIcons,
                           Map<String, Integer> unitIcons, Set<String> rangedUnits, Map<String, Integer> civColors,
                           Map<String, Integer> civCultures, Map<String, int[]> techPositions,
                           Map<String, String> techPediaKeys, Map<String, String> unitPediaKeys,
                           Map<String, List<String>> techBuildings, Map<String, String> buildingPediaKeys,
                           List<String> eraPediaKeys, Map<String, String[]> civWords,
                           Map<String, String> civPediaKeys, Map<String, Integer> civNumbers,
                           List<List<String>> eraResearchers) {

    /** Бит умений типа юнита (поле 132 PRTO): возит только авиацию. */
    private static final int CARRIES_AIR = 1 << 8;
    /**
     * Биты тех же умений о ракетах, обстреле и обзоре и метки, которые они дают: пары «номер бита, метка».
     * Бит 5 — «Radar» (в редакторе он шестой в списке умений, после «All Terrain as Roads»): по разбору
     * сообщества юнит видит на две клетки сквозь рельеф; на сценариях не сверено.
     */
    private static final Object[] ABILITY_TAGS = {3, BombardRules.TAG_ONE_SHOT, 23, TransportRules.TAG_TACTICAL,
            24, TransportRules.TAG_CARRIES_MISSILES, 27, BombardRules.TAG_LETHAL_LAND, 28, BombardRules.TAG_LETHAL_SEA,
            21, AirRules.TAG_STEALTH, 5, UnitDef.TAG_RADAR};
    /**
     * Задания авиации — поле 176 PRTO: бит 0 — бомбёжка, 1 — разведка, 2 — перехват, 3 — перелёт, 4 — точная
     * бомбёжка (в стандартных правилах истребитель 0x0F, бомбардировщик 0x09, вертолёт 0x0A).
     */
    private static final int MISSION_BOMBING = 0x01;
    private static final int MISSION_INTERCEPT = 0x04;
    /** Зашито в игру: сила ПВО юнита в формуле — десятая часть числа типа, стреляют не больше четырёх. */
    private static final int FLAK_DIVISOR = 10;
    private static final int FLAK_UNITS = 4;
    /** Во сколько радиусов действия самолёт перелетает с базы на базу: зашито в игру (Conquests). */
    private static final int REBASE_RANGES = 3;
    /** Очки здоровья обычного юнита Civ3; тип юнита может прибавлять к ним. */
    private static final int REGULAR_HIT_POINTS = 3;
    /** Прибавки к защите в стандартных правилах Civ3 — на случай файла без раздела правил. */
    private static final int DEFAULT_RIVER_DEFENSE = 25;
    private static final int DEFAULT_CITY_DEFENSE = 50;
    private static final int DEFAULT_METROPOLIS_DEFENSE = 100;
    private static final int DEFAULT_FORTIFY_DEFENSE = 25;
    private static final int DEFAULT_FORTRESS_DEFENSE = 50;
    /** В Civ3 юнит, простоявший ход на месте, возвращает одно очко здоровья; в файле этого числа нет. */
    private static final int HEAL_PER_TURN = 1;
    /** Шансы повышения после победы в тысячных, от низшего уровня; построенный юнит — «обычный», второй уровень. */
    private static final int[] PROMOTION_PERMILLE = {500, 250, 125};
    private static final int REGULAR_LEVEL = 1;
    /** Зашито в игре, в файле нет: обычный рабочий вкладывает 2 базовых хода за ход; озеро — водоём до 20 клеток. */
    private static final int WORKER_RATE = 2;
    private static final int FRESH_WATER_MAX_TILES = 20;
    private static final int DEFAULT_ROAD_MOVES = 3;
    /** Тип владельца города или юнита в файле: цивилизация (а не игрок сценария). */
    private static final long OWNER_CIVILIZATION = 2;
    private static final long OWNER_PLAYER = 3;
    /** Наука стандартной игры: на обычной карте единица цены технологии — 24 колбы, срок — от 4 до 50 ходов. */
    private static final int STANDARD_WORLD_SIZE = 2;
    private static final int DEFAULT_TECH_RATE = 240;
    private static final int DEFAULT_MIN_RESEARCH_TURNS = 4;
    private static final int DEFAULT_MAX_RESEARCH_TURNS = 50;
    /** В начале игры Civ3 половина торговли идёт в науку; в файле этого числа нет. */
    private static final int SCIENCE_RATE_PERCENT = 50;

    /**
     * Числа правил, которые в Civ3 зашиты в саму игру, а не записаны в файл: города не вплотную,
     * клетка под городом даёт 2 еды, 1 щит и 1 торговлю (под столицей — 4), река прибавляет
     * торговлю, новый город владеет клетками на шаг вокруг и обрабатывает «толстый крест».
     */
    private static final int MIN_CITY_DISTANCE = 2;
    private static final int CITY_CENTER_FOOD = 2;
    private static final int CITY_CENTER_SHIELDS = 1;
    private static final int CITY_CENTER_COMMERCE = 1;
    private static final int CAPITAL_COMMERCE = 4;
    private static final int RIVER_COMMERCE = 1;
    private static final int BORDER_RADIUS = 1;
    private static final int WORK_RADIUS = 2;
    /** Ёмкость «амбара» по размеру города: столько еды нужно накопить, чтобы вырасти. */
    private static final int GROWTH_FOOD_TOWN = 20;
    private static final int GROWTH_FOOD_CITY = 40;
    private static final int GROWTH_FOOD_METROPOLIS = 60;
    /**
     * Защита построек и жителей от обстрела — два числа секции RULE подряд («building / citizen defensive
     * bonus»; в стандартных правилах оба 16). Без секции RULE обстрел бьёт только по юнитам.
     */
    private static BombardParams bombard(BiqFile biq) {
        List<BiqFile.Record> rules = biq.section("RULE");
        if (rules.isEmpty()) {
            return BombardParams.NONE;
        }
        BiqFile.Record rule = rules.get(0);
        int numbers = 100 + 4 * rule.int32(96);
        // Следом, через «деньги по умолчанию», — шансы перехвата: обычного самолёта и невидимки (50 и 5).
        return new BombardParams(Math.max(0, rule.int32(numbers + 68)), Math.max(0, rule.int32(numbers + 72)),
                Math.clamp(rule.int32(numbers + 80), 0, 100), Math.clamp(rule.int32(numbers + 84), 0, 100),
                FLAK_DIVISOR, FLAK_UNITS);
    }

    /**
     * Сила ПВО типа юнита — последнее число записи PRTO. Перед ним три списка переменной длины (телепорты
     * юнитов, цели невидимки, телепорты построек), поэтому место считается: без списков это байт 251
     * (зенитка 2, Mobile SAM 4, эсминец 1, линкор 2, AEGIS 3).
     */
    private static int airDefense(BiqFile.Record type) {
        int offset = 218;
        offset += 4 + 4 * Math.max(0, type.int32(offset));
        offset += 8;
        offset += 4 + 4 * Math.max(0, type.int32(offset));
        offset += 4;
        offset += 4 + 4 * Math.max(0, type.int32(offset));
        offset += 9;
        return offset + 4 <= type.length() ? Math.max(0, type.int32(offset)) : 0;
    }

    /** Значения стандартных правил на случай файла без секции RULE. */
    private static final int DEFAULT_FOOD_PER_CITIZEN = 2;
    private static final int DEFAULT_TOWN_MAX_SIZE = 6;
    private static final int DEFAULT_CITY_MAX_SIZE = 12;
    private static final int DEFAULT_BORDER_FACTOR = 10;
    private static final int DEFAULT_BORDER_LEVELS = 6;
    private static final int DEFAULT_FOREST_SHIELDS = 10;

    public WorldMap map() {
        return world.map();
    }

    /**
     * Типы рельефа Civ3 по номерам. Номера зашиты в игру, а имена в сценарии можно менять,
     * поэтому id даём сами.
     */
    private static final String[] TERRAIN_IDS = {
            "desert", "plains", "grassland", "tundra", "flood_plain", "hills", "mountains",
            "forest", "jungle", "marsh", "volcano", "coast", "sea", "ocean"
    };
    private static final int FIRST_WATER_TERRAIN = 11;
    /** Сдвиги к соседям через сторону клетки в порядке битов рек: СВ, ЮВ, ЮЗ, СЗ. */
    public static Civ3Scenario load(Path biqFile) {
        return from(BiqFile.read(biqFile));
    }

    public static Civ3Scenario from(BiqFile biq) {
        if (!biq.hasSection("TILE") || !biq.hasSection("WMAP")) {
            throw new IllegalArgumentException("BIQ file has rules only, no map");
        }
        List<TerrainDef> terrains = terrainTypes(biq);
        WorldMap map = map(biq, terrains, resourceTypes(biq));
        // Оптимальное число городов — по размеру карты сценария, а не «обычного» мира.
        GameRules rules = gameRules(biq);
        rules = rules.withOptimalCities(optimalCities(biq, map.grid().width(), map.grid().height()))
                .withOptimalCitiesPercent(optimalCitiesPercent(biq));
        return new Civ3Scenario(biq.title(), world(biq, map, rules, unitTypes(biq), techs(biq), civs(biq)),
                resourceIcons(biq), unitIcons(biq), rangedUnits(biq), civColors(biq), civCultures(biq),
                techPositions(biq), techPediaKeys(biq), unitPediaKeys(biq), techBuildings(biq),
                Civ3Buildings.pediaKeys(biq), eraPediaKeys(biq), civWords(biq), civPediaKeys(biq),
                civNumbers(biq), eraResearchers(biq));
    }

    /**
     * Ключ записи цивилопедии каждой эпохи по порядку ({@code ERAS_Industrial_Age}): им кончаются ключи
     * картинок, которые у юнита или постройки в разные эпохи разные.
     */
    public static List<String> eraPediaKeys(BiqFile biq) {
        List<String> keys = new ArrayList<>();
        for (BiqFile.Record era : biq.section("ERAS")) {
            keys.add(era.string(64, 32).trim());
        }
        return keys;
    }

    /**
     * Как народ зовёт своих учёных в каждой эпохе ({@code $WISEMEN} в {@code script.txt}): до пяти имён записи ERAS
     * (строки по 32 байта за названием и ключом цивилопедии); пустые не берутся.
     */
    public static List<List<String>> eraResearchers(BiqFile biq) {
        List<List<String>> names = new ArrayList<>();
        for (BiqFile.Record era : biq.section("ERAS")) {
            List<String> those = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                String name = era.string(96 + 32 * i, 32).trim();
                if (!name.isEmpty()) {
                    those.add(name);
                }
            }
            names.add(List.copyOf(those));
        }
        return names;
    }

    /**
     * Типы юнитов из правил файла. Берётся то, что уже понимает {@code core}: цена, атака, защита,
     * ход, род войск (суша, море, воздух), умение основать город, цена в жителях, нужная
     * технология, цивилизации, которым юнит доступен, вместимость корабля и «морская пехота».
     */
    public static List<UnitDef> unitTypes(BiqFile biq) {
        List<BiqFile.Record> types = biq.section("PRTO");
        String[] ids = ids(types, 4, 32, "unit_");
        String[] techIds = ids(biq.section("TECH"), 0, 32, "tech_");
        String[] civIds = ids(biq.section("RACE"), RACE_NAME, 40, "civ_", biq);
        String[] resourceIds = ids(biq.section("GOOD"), 0, 24, "resource_");
        // Роли ИИ («AI strategy») — биты поля 136. У типа с несколькими ролями в файле по записи-копии
        // на каждую роль сверх первой: у нас тип один и ролей у него несколько, копии в список не идут.
        int[] strategies = new int[types.size()];
        for (int i = 0; i < types.size(); i++) {
            strategies[original(types, i)] |= types.get(i).int32(136);
        }
        List<UnitDef> result = new ArrayList<>(types.size());
        for (int i = 0; i < types.size(); i++) {
            if (original(types, i) != i) {
                continue;
            }
            BiqFile.Record type = types.get(i);
            Set<String> tags = new TreeSet<>();
            for (int n = 0; n < AI_ROLES.length; n++) {
                if (AI_ROLES[n] != null && (strategies[i] >>> n & 1) != 0) {
                    tags.add(AI_ROLES[n].tag());
                }
            }
            switch (type.int32(152)) {
                case 1 -> tags.add(UnitRules.TAG_SEA);
                case 2 -> tags.add(UnitRules.TAG_AIR);
                default -> {
                }
            }
            // Приказы, доступные юниту, — битовые флаги; «основать город» — второй бит девятого байта.
            if ((type.u8(172) & 0x02) != 0) {
                tags.add(UnitRules.TAG_FOUNDS_CITY);
            }
            // Работы рабочих — биты приказов в том же байте: дорога, шахта, орошение.
            if ((type.u8(172) & 0x04) != 0) {
                tags.add(WorkRules.TAG_ROAD);
            }
            if ((type.u8(172) & 0x20) != 0) {
                tags.add(WorkRules.TAG_MINE);
            }
            if ((type.u8(172) & 0x40) != 0) {
                tags.add(WorkRules.TAG_IRRIGATION);
            }
            if ((type.u8(172) & 0x10) != 0) {
                tags.add(WorkRules.TAG_FORTRESS);
            }
            if ((type.u8(172) & 0x01) != 0) {
                tags.add(WorkRules.TAG_COLONY);
            }
            if ((type.u8(172) & 0x08) != 0) {
                tags.add(WorkRules.TAG_RAILROAD);
            }
            // Вырубить лес и расчистить джунгли (с болотами) — старший бит того же байта и младший следующего.
            if ((type.u8(172) & 0x80) != 0) {
                tags.add(WorkRules.TAG_CLEAR_FOREST);
            }
            if ((type.u8(173) & 0x01) != 0) {
                tags.add(WorkRules.TAG_CLEAR_WETLANDS);
            }
            // «Построить аэродром» — шестой бит следующего байта приказов (за «влиться в город»).
            if ((type.u8(173) & 0x20) != 0) {
                tags.add(WorkRules.TAG_AIRFIELD);
            }
            // Король — бит 29 умений типа: в режимах цареубийства его гибель выбивает державу из партии.
            if ((type.u8(135) & 0x20) != 0) {
                tags.add(UnitDef.TAG_KING);
            }
            // «Влиться в город» — пятый бит следующего байта тех же приказов рабочих.
            if ((type.u8(173) & 0x10) != 0) {
                tags.add(UnitRules.TAG_JOINS_CITY);
            }
            // Умения типа (поле 132): «морская пехота» — нападает с борта — шестой бит (в стандартных
            // правилах он только у Marine).
            if ((type.u8(132) & 0x40) != 0) {
                tags.add(UnitRules.TAG_AMPHIBIOUS);
            }
            // «Возит только авиацию» — восьмой бит тех же умений: в стандартных правилах он только у Carrier.
            if ((type.int32(132) & CARRIES_AIR) != 0) {
                tags.add(TransportRules.TAG_CARRIES_AIR);
            }
            // Ракеты — те же умения: бит 3 — «крылатая ракета» (расходуется обстрелом; в «WWII» это и
            // камикадзе), 23 — тактическая ракета, 24 — «возит только тактические ракеты» (в стандартных
            // правилах только атомная подлодка), 27 и 28 — обстрел убивает сухопутных и топит корабли.
            // Бит 5 — радар: обзор на две клетки.
            tags.addAll(abilityTags(type.int32(132)));
            if (type.int32(152) == 2 && (type.int32(176) & MISSION_BOMBING) != 0) {
                tags.add(AirRules.TAG_BOMBS);
            }
            if (type.int32(152) == 2 && (type.int32(176) & MISSION_INTERCEPT) != 0) {
                tags.add(AirRules.TAG_INTERCEPTS);
            }
            // Особые действия — поле перед приказами рабочих; «разорить» — четвёртый бит.
            if ((type.u8(168) & 0x08) != 0) {
                tags.add(UnitRules.TAG_PILLAGE);
            }
            // «Upgrade Unit» — девятый бит тех же действий: в стандартных правилах стоит ровно у типов с «Upgrades To».
            if ((type.u8(169) & 0x01) != 0) {
                tags.add(UnitRules.TAG_UPGRADES);
            }
            // Кому юнит доступен — биты 140..143 по номеру цивилизации (нулевая — варвары). Армии,
            // лидеры и короли в городах не строятся.
            int available = type.int32(140);
            Set<String> civs = new TreeSet<>();
            boolean everyone = true;
            for (int civ = 1; civ < civIds.length && civ < 32; civ++) {
                if ((available >>> civ & 1) != 0) {
                    civs.add(civIds[civ]);
                } else {
                    everyone = false;
                }
            }
            boolean special = (type.u8(134) & 0x0C) != 0 || (type.u8(135) & 0x20) != 0;
            if (type.int32(80) > 0 && !civs.isEmpty() && !special) {
                tags.add(UnitRules.TAG_BUILDABLE);
            }
            int tech = type.int32(112);
            int upgrade = type.int32(116);
            // Три ресурса, без которых юнита не построить (поля 120..128: легионеру — железо, рыцарю — железо и
            // лошади); -1 — не нужен.
            List<String> needs = new ArrayList<>();
            for (int offset = 120; offset <= 128; offset += 4) {
                int resource = type.int32(offset);
                if (resource >= 0 && resource < resourceIds.length && !needs.contains(resourceIds[resource])) {
                    needs.add(resourceIds[resource]);
                }
            }
            upgrade = upgrade >= 0 && upgrade < ids.length ? original(types, upgrade) : -1;
            result.add(new UnitDef(ids[i], type.int32(80), type.int32(92), type.int32(84),
                    type.int32(108), REGULAR_HIT_POINTS + Math.max(0, type.int32(160)), tags,
                    upgrade >= 0 && upgrade < ids.length && upgrade != i ? List.of(ids[upgrade]) : List.of(),
                    List.of(), Math.max(0, type.int32(100)), tech >= 0 && tech < techIds.length ? techIds[tech] : null,
                    everyone ? Set.of() : civs,
                    // Вместимость (поле 76): галера 2, каравелла 3, транспорт 6, авианосец 4 самолёта,
                    // атомная подлодка — одна тактическая ракета.
                    type.int32(152) == 1 ? Math.max(0, type.int32(76)) : 0,
                    // Радиус действия авиации — поле 96 (истребитель 8, бомбардировщик 9, тяжёлый — 12);
                    // перелёт с базы на базу в Conquests — не дальше трёх радиусов, число зашито в игру.
                    type.int32(152) == 2 ? Math.max(0, type.int32(96)) : 0,
                    type.int32(152) == 2 ? REBASE_RANGES * Math.max(0, type.int32(96)) : 0,
                    // Обстрел: сила (поле 68), дальность (72), выстрелов за обстрел (104). У крылатой ракеты
                    // 16 / 4 / 3, у артиллерии 12 / 2 / 2, у линкора 8 / 2 / 2.
                    Math.max(0, type.int32(68)), Math.max(0, type.int32(72)), Math.max(0, type.int32(104)),
                    airDefense(type), needs));
        }
        return result;
    }

    /**
     * Номер исходной записи типа юнита: у записи-копии, заведённой в файле ради ещё одной роли ИИ
     * (поле 156), — номер записи, которую она повторяет; у остальных — свой.
     */
    private static int original(List<BiqFile.Record> types, int index) {
        int source = types.get(index).int32(156);
        return source >= 0 && source < types.size() && source != index ? source : index;
    }

    /**
     * Номер типа юнита в списке {@link #unitTypes} по номеру его записи в файле: копии указывают на
     * тот же тип, что и исходная запись.
     */
    private static int[] unitTypeIndex(BiqFile biq) {
        List<BiqFile.Record> types = biq.section("PRTO");
        int[] index = new int[types.size()];
        int next = 0;
        for (int i = 0; i < index.length; i++) {
            index[i] = original(types, i) == i ? next++ : -1;
        }
        for (int i = 0; i < index.length; i++) {
            if (index[i] < 0) {
                index[i] = index[original(types, i)];
            }
        }
        return index;
    }

    /** Роли ИИ по номеру бита «AI strategy»; {@code null} — роль, которой в {@code core} пока нет. */
    private static final UnitRole[] AI_ROLES = {UnitRole.OFFENSE, UnitRole.DEFENSE, UnitRole.ARTILLERY,
            UnitRole.EXPLORE, null, null, null, null, UnitRole.NAVAL_POWER, null, UnitRole.NAVAL_TRANSPORT, null,
            UnitRole.TERRAFORM, UnitRole.SETTLE};

    /**
     * Метки технологии по битам флагов TECH (int32 по смещению 100 записи); {@code null} — бит не читаем.
     * Номера сняты дампом conquests.biq: 0 — посольства, 8 — пакт о взаимной защите, 9 — право прохода,
     * 10 — военные союзы, 11 — эмбарго, 13 и 14 — торговля через море и океан, 15 — торговля картами,
     * 16 — торговля контактами.
     */
    static final String[] TECH_FLAG_TAGS = new String[17];

    static {
        TECH_FLAG_TAGS[0] = TechDef.TAG_EMBASSY;
        TECH_FLAG_TAGS[3] = TechDef.TAG_CURES_DISEASE;
        TECH_FLAG_TAGS[8] = TechDef.TAG_PROTECTION;
        TECH_FLAG_TAGS[9] = TechDef.TAG_PASSAGE;
        TECH_FLAG_TAGS[10] = TechDef.TAG_ALLIANCE;
        TECH_FLAG_TAGS[11] = TechDef.TAG_EMBARGO;
        TECH_FLAG_TAGS[13] = TechDef.TAG_SEA_TRADE;
        TECH_FLAG_TAGS[14] = TechDef.TAG_OCEAN_TRADE;
        TECH_FLAG_TAGS[15] = TechDef.TAG_MAP_TRADE;
        TECH_FLAG_TAGS[16] = TechDef.TAG_CONTACT_TRADE;
    }

    /** Метки типа юнита по битам умений (поле 132 PRTO) из {@link #ABILITY_TAGS}. */
    static Set<String> abilityTags(int abilities) {
        Set<String> tags = new TreeSet<>();
        for (int n = 0; n < ABILITY_TAGS.length; n += 2) {
            if ((abilities >>> (Integer) ABILITY_TAGS[n] & 1) != 0) {
                tags.add((String) ABILITY_TAGS[n + 1]);
            }
        }
        return tags;
    }

    /** Метки технологии по её флагам TECH: торговля через море и океан и дипломатия. */
    static Set<String> techTags(int flags) {
        Set<String> tags = new TreeSet<>();
        for (int bit = 0; bit < TECH_FLAG_TAGS.length; bit++) {
            if (TECH_FLAG_TAGS[bit] != null && (flags & 1 << bit) != 0) {
                tags.add(TECH_FLAG_TAGS[bit]);
            }
        }
        return tags;
    }

    /** Технологии из правил файла: цена, эпоха, что требуют, обязательны ли для смены эпохи. */
    public static List<TechDef> techs(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("TECH");
        String[] ids = ids(records, 0, 32, "tech_");
        List<TechDef> result = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            BiqFile.Record tech = records.get(i);
            List<String> requires = new ArrayList<>();
            for (int offset = 84; offset <= 96; offset += 4) {
                int required = tech.int32(offset);
                if (required >= 0 && required < ids.length && required != i) {
                    requires.add(ids[required]);
                }
            }
            Set<String> tags = techTags(tech.int32(100));
            result.add(new TechDef(ids[i], tech.string(0, 32).trim(), tech.int32(64), tech.int32(68), requires,
                    (tech.u8(102) & 0x02) != 0, tags));
        }
        return result;
    }

    /**
     * Где рамка каждой технологии стоит на экране научного советника (1024×768): левый верхний
     * угол. Это знание о картинке, поэтому в {@code core} оно не попадает.
     */
    public static Map<String, int[]> techPositions(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("TECH");
        String[] ids = ids(records, 0, 32, "tech_");
        Map<String, int[]> positions = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            positions.put(ids[i], new int[] {records.get(i).int32(76), records.get(i).int32(80)});
        }
        return positions;
    }

    /**
     * Ключ записи цивилопедии каждой технологии: по нему клиент находит её значок в
     * {@code PediaIcons.txt}. Знание о картинке, в {@code core} не попадает.
     */
    public static Map<String, String> techPediaKeys(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("TECH");
        String[] ids = ids(records, 0, 32, "tech_");
        Map<String, String> keys = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            keys.put(ids[i], records.get(i).string(32, 32).trim());
        }
        return keys;
    }

    /** Ключ записи цивилопедии каждого типа юнита: по нему клиент находит его картинку в {@code PediaIcons.txt}. */
    public static Map<String, String> unitPediaKeys(BiqFile biq) {
        List<BiqFile.Record> types = biq.section("PRTO");
        String[] ids = ids(types, 4, 32, "unit_");
        Map<String, String> keys = new TreeMap<>();
        for (int i = 0; i < types.size(); i++) {
            if (original(types, i) == i) {
                keys.put(ids[i], types.get(i).string(36, 32).trim());
            }
        }
        return keys;
    }

    /**
     * Какие постройки и чудеса открывает каждая технология: ключи их записей цивилопедии
     * (например {@code BLDG_Granary}) в порядке файла. Самих построек в {@code core} ещё нет —
     * это нужно только экрану науки, чтобы нарисовать их значки.
     */
    public static Map<String, List<String>> techBuildings(BiqFile biq) {
        String[] techIds = ids(biq.section("TECH"), 0, 32, "tech_");
        Map<String, List<String>> result = new TreeMap<>();
        for (BiqFile.Record building : biq.section("BLDG")) {
            int tech = building.int32(216);
            if (tech >= 0 && tech < techIds.length) {
                result.computeIfAbsent(techIds[tech], id -> new ArrayList<>()).add(building.string(96, 32).trim());
            }
        }
        return result;
    }

    /** Смещение имени цивилизации в записи RACE зависит от числа её городов и лидеров, см. {@link #raceText}. */
    private static final int RACE_NAME = 128;
    private static final String[] TRAITS = {CivDef.MILITARISTIC, CivDef.COMMERCIAL, CivDef.EXPANSIONIST, "scientific",
            "religious", CivDef.INDUSTRIOUS, "agricultural", "seafaring"};
    /**
     * Что черты меняют числом — наши правила, не оригинала: торговые и трудолюбивые строят «свои» постройки
     * за полцены, границы экспансионистов раздвигаются на 0,8 обычной культуры (8, 80, 800).
     */
    private static final int TRAIT_BUILDING_COST_PERCENT = -50;
    private static final int EXPANSIONIST_BORDER_PERCENT = -20;
    private static final int COMMERCIAL_OCN_PERCENT = 25;

    private static List<Modifier> traitModifiers(Set<String> traits) {
        List<Modifier> modifiers = new ArrayList<>();
        if (traits.contains(CivDef.COMMERCIAL)) {
            modifiers.add(new Modifier(Stat.BUILDING_COST, TagQuery.any(BuildingDef.TAG_COMMERCIAL),
                    TRAIT_BUILDING_COST_PERCENT));
            // Торговая цивилизация терпит на четверть больше городов до платы за размер (c = 0.25 в формуле Civ3).
            modifiers.add(new Modifier(Stat.CORRUPTION_OCN, null, COMMERCIAL_OCN_PERCENT));
        }
        if (traits.contains(CivDef.INDUSTRIOUS)) {
            modifiers.add(new Modifier(Stat.BUILDING_COST, TagQuery.any(BuildingDef.TAG_INDUSTRIOUS),
                    TRAIT_BUILDING_COST_PERCENT));
        }
        if (traits.contains(CivDef.EXPANSIONIST)) {
            modifiers.add(new Modifier(Stat.BORDER_CULTURE, null, EXPANSIONIST_BORDER_PERCENT));
        }
        return modifiers;
    }

    /** Где в записи RACE начинается блок строк: после списков названий городов и имён лидеров. */
    private static int raceText(BiqFile.Record race) {
        int leaders = 4 + 24 * race.int32(0);
        return leaders + 4 + 32 * race.int32(leaders);
    }

    /** Где в записи RACE начинаются числа: после блока строк и файлов по эпохам. */
    private static int raceNumbers(BiqFile biq, BiqFile.Record race) {
        return raceText(race) + 208 + 520 * biq.section("ERAS").size();
    }

    /**
     * Цивилизации из правил файла: названия, правитель, черты, города, начальные технологии.
     * Нулевая запись — варвары; она в списке есть, чтобы номера совпадали с номерами в файле.
     */
    public static List<CivDef> civs(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, RACE_NAME, 40, "civ_", biq);
        String[] techIds = ids(biq.section("TECH"), 0, 32, "tech_");
        List<CivDef> result = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            BiqFile.Record race = records.get(i);
            int text = raceText(race);
            int numbers = raceNumbers(biq, race);
            List<String> cities = new ArrayList<>();
            for (int city = 0; city < race.int32(0); city++) {
                cities.add(race.string(4 + 24 * city, 24).trim());
            }
            Set<String> traits = new TreeSet<>();
            for (int bit = 0; bit < TRAITS.length; bit++) {
                if ((race.u8(numbers + 52) >>> bit & 1) != 0) {
                    traits.add(TRAITS[bit]);
                }
            }
            List<String> startTechs = new ArrayList<>();
            for (int offset = 36; offset <= 48; offset += 4) {
                int tech = race.int32(numbers + offset);
                if (tech >= 0 && tech < techIds.length) {
                    startTechs.add(techIds[tech]);
                }
            }
            // «Build never» и «build often» — два набора флагов подряд, биты в порядке BuildFocus.
            result.add(new CivDef(ids[i], race.string(text + 128, 40).trim(), race.string(text + 88, 40).trim(),
                    race.string(text, 32).trim(), traits, cities, startTechs, buildFocus(race.int32(numbers + 64)),
                    buildFocus(race.int32(numbers + 60)), traitModifiers(traits)));
        }
        return result;
    }

    /** Метки воды: глубину торговая сеть спрашивает у технологий игрока. */
    private static Set<String> waterTags(String id) {
        return switch (id) {
            case "sea" -> Set.of(TerrainDef.TAG_WATER, TerrainDef.TAG_SEA);
            case "ocean" -> Set.of(TerrainDef.TAG_WATER, TerrainDef.TAG_OCEAN);
            default -> Set.of(TerrainDef.TAG_WATER);
        };
    }

    private static Set<BuildFocus> buildFocus(int flags) {
        Set<BuildFocus> result = EnumSet.noneOf(BuildFocus.class);
        for (BuildFocus focus : BuildFocus.values()) {
            if ((flags >>> focus.ordinal() & 1) != 0) {
                result.add(focus);
            }
        }
        return result;
    }

    /** Номер цвета каждой цивилизации: по нему клиент берёт палитру {@code Art/Units/Palettes/ntpNN.pcx}. */
    public static Map<String, Integer> civColors(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, RACE_NAME, 40, "civ_", biq);
        Map<String, Integer> colors = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            colors.put(ids[i], records.get(i).int32(raceNumbers(biq, records.get(i)) + 28));
        }
        return colors;
    }

    /** Культурная группа каждой цивилизации: по ней клиент берёт листы городов и столбец лиц жителей. */
    public static Map<String, Integer> civCultures(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, RACE_NAME, 40, "civ_", biq);
        Map<String, Integer> cultures = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            cultures.put(ids[i], records.get(i).int32(raceNumbers(biq, records.get(i))));
        }
        return cultures;
    }

    /**
     * Слова цивилизации для сообщений советников: народ во множественном числе (строка за названием), титул
     * правителя (строка за его именем) и прилагательное («Roman»: 40 байт со смещения 88, за ключом цивилопедии) —
     * все из блока строк записи RACE.
     */
    public static Map<String, String[]> civWords(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, RACE_NAME, 40, "civ_", biq);
        Map<String, String[]> words = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            int text = raceText(records.get(i));
            words.put(ids[i], new String[] {records.get(i).string(text + RACE_NAME + 40, 40).trim(),
                    records.get(i).string(text + 32, 24).trim(), records.get(i).string(text + 88, 40).trim()});
        }
        return words;
    }

    /**
     * Ключ записи цивилопедии каждой цивилизации ({@code RACE_Americans}): по нему клиент находит портреты
     * её правителя в {@code PediaIcons.txt}. Знание о картинке, в {@code core} не попадает.
     */
    public static Map<String, String> civPediaKeys(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, RACE_NAME, 40, "civ_", biq);
        Map<String, String> keys = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            keys.put(ids[i], records.get(i).string(raceText(records.get(i)) + 56, 32).trim());
        }
        return keys;
    }

    /**
     * Номер записи RACE каждой цивилизации: по нему клиент берёт её блок реплик в {@code Text/diplomacy.txt}.
     */
    public static Map<String, Integer> civNumbers(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, RACE_NAME, 40, "civ_", biq);
        Map<String, Integer> numbers = new TreeMap<>();
        for (int i = 0; i < ids.length; i++) {
            numbers.put(ids[i], i);
        }
        return numbers;
    }

    /** id цивилизаций: как {@link #ids(List, int, int, String)}, но имя лежит по смещению от блока строк записи. */
    private static String[] ids(List<BiqFile.Record> races, int nameOffset, int nameLength, String prefix, BiqFile biq) {
        String[] ids = new String[races.size()];
        Set<String> used = new TreeSet<>();
        for (int r = 0; r < ids.length; r++) {
            String id = races.get(r).string(raceText(races.get(r)) + nameOffset, nameLength).trim()
                    .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
            if (id.isEmpty() || id.equals("_") || !used.add(id)) {
                id = prefix + r;
                used.add(id);
            }
            ids[r] = id;
        }
        return ids;
    }

    /**
     * Типы юнитов с признаком «анимация дальнего боя» (второй бит байта 135): нападая, они не
     * сходят с места. Это знание о картинке, поэтому в {@code core} оно не попадает.
     */
    public static Set<String> rangedUnits(BiqFile biq) {
        List<BiqFile.Record> types = biq.section("PRTO");
        String[] ids = ids(types, 4, 32, "unit_");
        Set<String> ranged = new TreeSet<>();
        for (int i = 0; i < types.size(); i++) {
            if ((types.get(i).u8(135) & 0x02) != 0 && original(types, i) == i) {
                ranged.add(ids[i]);
            }
        }
        return ranged;
    }

    /** Номер картинки типа юнита в листе {@code units_32.pcx} по id типа. */
    public static Map<String, Integer> unitIcons(BiqFile biq) {
        List<BiqFile.Record> types = biq.section("PRTO");
        String[] ids = ids(types, 4, 32, "unit_");
        Map<String, Integer> icons = new TreeMap<>();
        for (int i = 0; i < types.size(); i++) {
            if (original(types, i) == i) {
                icons.put(ids[i], types.get(i).int32(88));
            }
        }
        return icons;
    }

    /** Цена улучшения юнита, когда в файле нет RULE: как в стандартных правилах, 3 золотых за щит разницы. */
    private static final int DEFAULT_UPGRADE_COST = 3;

    /** Числа правил: что записано в файле — оттуда, остальное — как зашито в Civ3. */
    public static GameRules gameRules(BiqFile biq) {
        int foodPerCitizen = DEFAULT_FOOD_PER_CITIZEN;
        int townMaxSize = DEFAULT_TOWN_MAX_SIZE;
        int cityMaxSize = DEFAULT_CITY_MAX_SIZE;
        int riverDefense = DEFAULT_RIVER_DEFENSE;
        int townDefense = 0;
        int cityDefense = DEFAULT_CITY_DEFENSE;
        int metropolisDefense = DEFAULT_METROPOLIS_DEFENSE;
        int fortifyDefense = DEFAULT_FORTIFY_DEFENSE;
        int fortressDefense = DEFAULT_FORTRESS_DEFENSE;
        List<BiqFile.Record> rules = biq.section("RULE");
        if (!rules.isEmpty()) {
            BiqFile.Record rule = rules.get(0);
            // После трёх названий размеров города — число частей космического корабля и по числу на каждую.
            int numbers = 100 + 4 * rule.int32(96);
            foodPerCitizen = rule.int32(numbers + 96);
            townMaxSize = rule.int32(numbers + 144);
            cityMaxSize = rule.int32(numbers + 148);
            riverDefense = rule.int32(numbers + 100);
            townDefense = rule.int32(numbers + 132);
            cityDefense = rule.int32(numbers + 136);
            metropolisDefense = rule.int32(numbers + 140);
            fortifyDefense = rule.int32(numbers + 156);
            fortressDefense = rule.int32(numbers + 28);
        }
        // Уровни опыта: имя, здоровье и шанс отступления — из файла; шансы повышения в файле не
        // записаны, в игре они зашиты: 1/2, 1/4, 1/8 от низшего уровня к высшему.
        List<ExperienceLevel> experience = new ArrayList<>();
        List<BiqFile.Record> levels = biq.section("EXPR");
        for (int i = 0; i < levels.size(); i++) {
            BiqFile.Record level = levels.get(i);
            experience.add(new ExperienceLevel(level.string(0, 32), level.int32(32), level.int32(36),
                    i + 1 < levels.size() && i < PROMOTION_PERMILLE.length ? PROMOTION_PERMILLE[i] : 0));
        }
        // Цена технологий зависит от размера карты; берётся «обычная» (третья запись размеров мира).
        List<BiqFile.Record> sizes = biq.section("WSIZ");
        int techRate = sizes.size() > STANDARD_WORLD_SIZE ? sizes.get(STANDARD_WORLD_SIZE).int32(4) : DEFAULT_TECH_RATE;
        int minResearch = DEFAULT_MIN_RESEARCH_TURNS;
        int maxResearch = DEFAULT_MAX_RESEARCH_TURNS;
        int borderFactor = DEFAULT_BORDER_FACTOR;
        int borderLevels = DEFAULT_BORDER_LEVELS;
        int upgradeCost = DEFAULT_UPGRADE_COST;
        if (!rules.isEmpty()) {
            BiqFile.Record rule = rules.get(0);
            int numbers = 100 + 4 * rule.int32(96);
            // После названий уровней культуры (по 64 байта): множители границ, будущие технологии,
            // золотой век, наибольший и наименьший срок изучения технологии.
            int tail = numbers + 164 + 64 * rule.int32(numbers + 160);
            // Второй множитель — основание порогов культуры (10: границы растут на 10, 100, 1000);
            // расширений не больше, чем названий уровней культуры.
            if (rule.int32(tail + 4) >= 2 && rule.int32(numbers + 160) > 0) {
                borderFactor = rule.int32(tail + 4);
                borderLevels = rule.int32(numbers + 160);
            }
            // Последнее число записи — «Unit Upgrade Cost»: золотых за щит разницы в цене типов (за юнитом-флагом).
            if (tail + 32 <= rule.length() && rule.int32(tail + 28) >= 0) {
                upgradeCost = rule.int32(tail + 28);
            }
            int max = rule.int32(tail + 16);
            int min = rule.int32(tail + 20);
            if (min >= 1 && max >= min && max <= 1000) {
                minResearch = min;
                maxResearch = max;
            }
        }
        // Работы рабочих: объём в базовых ходах и нужная технология; работу узнаём по её приказу.
        String[] techIds = ids(biq.section("TECH"), 0, 32, "tech_");
        String[] resourceIds = ids(biq.section("GOOD"), 0, 24, "resource_");
        List<JobDef> jobs = new ArrayList<>();
        // Сколько щитов даёт вырубка леса — число секции RULE («forest value in shields», в стандартных правилах 10).
        int forestShields = rules.isEmpty() ? DEFAULT_FOREST_SHIELDS
                : Math.max(0, rules.get(0).int32(100 + 4 * rules.get(0).int32(96) + 44));
        for (BiqFile.Record work : biq.section("TFRM")) {
            Job job = job(work);
            int tech = work.int32(68);
            // Два ресурса, без которых работу не начать (железной дороге — железо и уголь); -1 — не нужен.
            List<String> needs = new ArrayList<>();
            for (int offset = 72; offset <= 76; offset += 4) {
                int resource = work.int32(offset);
                if (resource >= 0 && resource < resourceIds.length) {
                    needs.add(resourceIds[resource]);
                }
            }
            if (job != null) {
                jobs.add(new JobDef(job, work.int32(64), tech >= 0 && tech < techIds.length ? techIds[tech] : null,
                        needs, job == Job.CLEAR_FOREST ? forestShields : 0));
            }
        }
        // Колонии среди работ в файле нет: в оригинале рабочий ставит её сразу, технология не нужна.
        jobs.add(new JobDef(Job.COLONY, 1, null));
        int roadMoves = rules.isEmpty() ? DEFAULT_ROAD_MOVES
                : Math.max(1, rules.get(0).int32(100 + 4 * rules.get(0).int32(96) + 116));
        return new GameRules(foodPerCitizen, townMaxSize, cityMaxSize, MIN_CITY_DISTANCE, CITY_CENTER_FOOD,
                CITY_CENTER_SHIELDS, CITY_CENTER_COMMERCE, CAPITAL_COMMERCE, RIVER_COMMERCE, BORDER_RADIUS,
                GROWTH_FOOD_TOWN, GROWTH_FOOD_CITY, GROWTH_FOOD_METROPOLIS, WORK_RADIUS,
                riverDefense, townDefense, cityDefense, metropolisDefense, HEAL_PER_TURN, experience,
                Math.min(REGULAR_LEVEL, Math.max(0, experience.size() - 1)),
                techRate > 0 ? techRate : DEFAULT_TECH_RATE, minResearch, maxResearch, SCIENCE_RATE_PERCENT,
                jobs, WORKER_RATE, roadMoves, FRESH_WATER_MAX_TILES, borderFactor, borderLevels,
                fortifyDefense, fortressDefense).withBarbarians(barbarians(biq)).withMood(mood(biq))
                .withGovernments(governments(biq), ANARCHY_TURNS).withDiplomacy(DIPLOMACY.withMissions(missions(biq)))
                .withRailroadBonus(RAILROAD_BONUS).withVictory(victory(biq)).withBombard(bombard(biq))
                .withVision(VISION).withOptimalCities(optimalCities(biq, 0, 0))
                .withOptimalCitiesPercent(optimalCitiesPercent(biq))
                .withDisease(DiseaseParams.standard()).withUpgradeCost(upgradeCost);
    }

    /**
     * Оптимальное число городов (OCN) для мира такого размера: карта размера, записанного в файле (WSIZ), берёт
     * число своей записи, любая другая — оценку {@link #estimateOptimalCities}. Нулевой размер — «обычный» мир,
     * как цена технологий (ноль — в файле размеров нет).
     */
    /**
     * Размер мира из файла (запись WSIZ): название, ширина и высота в координатах карты, сколько держав по
     * умолчанию, расстояние между их стартами, оптимальное число городов (OCN) и множитель цены технологий.
     */
    public record WorldSize(String name, int width, int height, int civs, int civDistance, int optimalCities,
                            int techRate) {
    }

    /**
     * Размеры мира файла по порядку записей WSIZ (в стандартных правилах — Tiny, Small, Standard, Large, Huge).
     * Запись: OCN, цена технологий, 24 байта запаса, название (32), высота, расстояние между державами, число
     * держав, ширина.
     */
    public static List<WorldSize> worldSizes(BiqFile biq) {
        List<WorldSize> sizes = new ArrayList<>();
        for (BiqFile.Record size : biq.section("WSIZ")) {
            sizes.add(new WorldSize(size.string(32, 32).trim(), size.int32(76), size.int32(64), size.int32(72),
                    size.int32(68), size.int32(0), size.int32(4)));
        }
        return sizes;
    }

    /**
     * Стартовые юниты правил (секция RULE): «Start Unit 1» и «Start Unit 2» — у каждой державы, «Scout» — ещё и у
     * экспансионистов ({@link CivDef#EXPANSIONIST}). Пустое поле (-1) пропускается.
     *
     * @param units id типов, которые получает каждая держава, по порядку полей
     * @param scout id разведчика экспансионистов; {@code null} — поля нет
     */
    public record StartUnits(List<String> units, String scout) {
        public StartUnits {
            units = List.copyOf(units);
        }
    }

    /** Стартовые юниты из RULE: после списка частей корабля — разведчик (+108), «Start Unit 1/2» (+120, +124). */
    public static StartUnits startUnits(BiqFile biq) {
        List<BiqFile.Record> rules = biq.section("RULE");
        if (rules.isEmpty()) {
            return new StartUnits(List.of(), null);
        }
        BiqFile.Record rule = rules.get(0);
        int numbers = 100 + 4 * rule.int32(96);
        String[] ids = ids(biq.section("PRTO"), 4, 32, "unit_");
        List<String> units = new ArrayList<>();
        for (int field : new int[] {numbers + 120, numbers + 124}) {
            int type = rule.int32(field);
            if (type >= 0 && type < ids.length) {
                units.add(ids[type]);
            }
        }
        int scout = rule.int32(numbers + 108);
        return new StartUnits(units, scout >= 0 && scout < ids.length ? ids[scout] : null);
    }

    public static int optimalCities(BiqFile biq, int width, int height) {
        List<BiqFile.Record> sizes = biq.section("WSIZ");
        if (width <= 0 || height <= 0) {
            return sizes.size() > STANDARD_WORLD_SIZE ? Math.max(0, sizes.get(STANDARD_WORLD_SIZE).int32(0)) : 0;
        }
        for (BiqFile.Record size : sizes) {
            // Высота и ширина мира — в конце записи, после названия.
            if (size.int32(76) == width && size.int32(64) == height) {
                return Math.max(0, size.int32(0));
            }
        }
        return estimateOptimalCities(width, height);
    }

    /**
     * Оценка оптимального числа городов (OCN) для мира нестандартного размера. Эвристика, а не механика
     * оригинала: прямая по площади {@code ширина * высота}, подобранная так, чтобы пять размеров стандартных
     * правил совпали точно — 60x60 → 14, 80x80 → 17, 100x100 → 20, 130x130 → 28, 160x160 → 36. Запас подбора мал
     * (100x100 даёт 20,98, 130x130 — 28,02), поэтому числа не округлять.
     */
    public static int estimateOptimalCities(int width, int height) {
        return (int) (((long) width * height + 10560) / 980);
    }

    /**
     * Обзор по Civ3. В файле этих чисел нет — зашиты в игру; разбор сообщества (REFERENCE_CIV3_MECHANICS.md,
     * «Обзор и туман войны»): юнит видит на клетку, с холмов и гор — на клетку дальше, через горы не видно,
     * с гор видно через холмы (высоты 1 и 2); радар — на две клетки. Обзор города (одна клетка) — догадка:
     * его и так перекрывает обзор территории. Вулкан считаем горой.
     */
    static final VisionParams VISION = new VisionParams(1, 1, 2, Map.of("hills", 1, "mountains", 2, "volcano", 2));

    /** Железная дорога прибавляет единицу еды орошению и единицу щитов шахте: в файле этого нет, зашито в игру. */
    private static final int RAILROAD_BONUS = 1;

    /** Флаги условий победы и правил в GAME по номеру бита; остальные биты {@code core} пока не понимает. */
    private static final VictoryParams.Mode[] VICTORY_FLAGS = new VictoryParams.Mode[14];

    static {
        VICTORY_FLAGS[0] = VictoryParams.Mode.DOMINATION;
        VICTORY_FLAGS[1] = VictoryParams.Mode.SPACE_RACE;
        VICTORY_FLAGS[3] = VictoryParams.Mode.CONQUEST;
        VICTORY_FLAGS[4] = VictoryParams.Mode.CULTURE;
        VICTORY_FLAGS[10] = VictoryParams.Mode.ELIMINATION;
        VICTORY_FLAGS[11] = VictoryParams.Mode.REGICIDE;
        VICTORY_FLAGS[12] = VictoryParams.Mode.MASS_REGICIDE;
        VICTORY_FLAGS[13] = VictoryParams.Mode.VICTORY_POINTS;
    }

    /**
     * Условия победы из секции GAME. После списка играбельных цивилизаций — флаги условий (бит 0 —
     * господство, 1 — космос, 2 — дипломатия, 3 — завоевание, 4 — культура, 10 — выбывание, 11 и 12 —
     * цареубийство и массовое, 13 — очки победы, 14 — «захват принцессы», 16 — победа чудесами, 17 —
     * «реликвии»), одиннадцатым числом после них — предел ходов. За списком союзов — пределы и цены
     * очков победы: предел очков, число городов для выбывания, культура города и державы, доли суши и
     * населения для господства, очки за чудо, юнита, технологию, город и точку победы. После таблицы
     * войн союзов — признак коалиционной победы. Дипломатия, победа чудесами, принцессы и реликвии не
     * читаются: в {@code core} их нет.
     */
    public static VictoryParams victory(BiqFile biq) {
        if (biq.section("GAME").isEmpty()) {
            return VictoryParams.NONE;
        }
        BiqFile.Record game = biq.section("GAME").get(0);
        int flags = game.int32(12 + 4 * game.int32(8));
        int modes = 0;
        for (int bit = 0; bit < VICTORY_FLAGS.length; bit++) {
            if (VICTORY_FLAGS[bit] != null && (flags >>> bit & 1) != 0) {
                modes |= VICTORY_FLAGS[bit].bit();
            }
        }
        int turnLimit = game.int32(12 + 4 * game.int32(8) + 4 * 11);
        int limits = gameAlliances(game) + 4 * game.int32(8);
        boolean coalition = game.int32(limits + 53 + 256 * ALLIANCES + 4 * ALLIANCES * ALLIANCES) == 1;
        return new VictoryParams(modes, Math.max(0, turnLimit), Math.max(0, game.int32(limits)),
                Math.max(0, game.int32(limits + 4)), Math.max(0, game.int32(limits + 8)),
                Math.max(0, game.int32(limits + 12)), percent(game.int32(limits + 16)),
                percent(game.int32(limits + 20)), game.int32(limits + 24), game.int32(limits + 28),
                game.int32(limits + 32), game.int32(limits + 36), game.int32(limits + 40), coalition);
    }

    private static int percent(int value) {
        return Math.max(0, Math.min(100, value));
    }

    /**
     * Числа о дипломатии. В файле их нет: срок сделки (20 ходов) зашит в игру, остальное — наши
     * заглушки (цена посольства в оригинале считается по неизвестной формуле, цены ИИ — своя модель). Числа
     * шпионажа — оригинала по статье ({@code docs/REFERENCE_CIV3_MECHANICS.md}, «Шпионаж»): наценка за осторожность
     * +50% и ×2, шансы не попасться дипломату и обычному шпиону, 80% успеха, внедрение — 50%, запрет после провала
     * снимается с шансом 1/3 за ход. Ветеранов-шпионов в ядре нет, их строка таблицы не нужна. Обиды и ярлыки
     * отношения — наши ({@code data/rules/attitude.json}), числа торга — {@code data/rules/bargain.json}.
     */
    static final DiplomacyParams DIPLOMACY = new DiplomacyParams(20, 50, 100, 20, 30, 150, 200, 100, 150, 50, 50,
            60, 75, 40).withEspionage(new EspionageParams(new int[] {100, 150, 200}, new int[] {40, 55, 65},
            new int[] {60, 75, 85}, 80, 50, 3)).withAttitude(AttitudeParams.standard())
            .withBargain(BargainParams.standard());

    /** id миссий по порядку записей ESPN: в оригинале их ровно девять, и смысл записи задан её местом. */
    private static final String[] MISSION_IDS = {EspionageRules.MISSION_EMBASSY,
            EspionageRules.MISSION_INVESTIGATE_CITY, EspionageRules.MISSION_STEAL_TECH, EspionageRules.MISSION_STEAL_MAP,
            EspionageRules.MISSION_PLANT_SPY, EspionageRules.MISSION_STEAL_PLANS, EspionageRules.MISSION_PROPAGANDA,
            EspionageRules.MISSION_SABOTAGE, EspionageRules.MISSION_EXPOSE_SPY};

    /**
     * Миссии дипломатов и шпионов из секции ESPN. Запись 232 байта: описание (128), имя (64), ключ цивилопедии
     * (32), кто проводит (бит 0 — дипломаты, бит 1 — шпионы), базовая цена; сверено по {@code conquests.biq}.
     */
    static List<MissionDef> missions(BiqFile biq) {
        List<BiqFile.Record> records = biq.hasSection("ESPN") ? biq.section("ESPN") : List.of();
        List<MissionDef> result = new ArrayList<>();
        for (int i = 0; i < records.size() && i < MISSION_IDS.length; i++) {
            BiqFile.Record record = records.get(i);
            int performers = record.int32(224);
            result.add(new MissionDef(MISSION_IDS[i], record.string(128, 64).trim(), record.string(0, 128).trim(),
                    Math.max(0, record.int32(228)), (performers & 1) != 0, (performers & 2) != 0));
        }
        return result;
    }

    /**
     * Сколько ходов длится анархия. В оригинале срок случаен (от одного до восьми ходов); у нас он
     * постоянный — число наше.
     */
    private static final int ANARCHY_TURNS = 4;

    /**
     * Формы правления из секции GOVT. В записи: признак начальной формы, признак переходной (анархия),
     * дальше название (64 байта с 24-го); после списка отношений к другим формам (по 12 байт с 396-го)
     * идут способ ускорения (0 — нельзя, 1 — принудительный труд, 2 — за золото), ассимиляция,
     * призыв, предел военной полиции, число титулов и нужная технология.
     */
    public static List<GovernmentDef> governments(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("GOVT");
        String[] ids = ids(records, 24, 64, "government_");
        String[] techIds = ids(biq.section("TECH"), 0, 32, "tech_");
        List<GovernmentDef> result = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            BiqFile.Record record = records.get(i);
            int tail = 396 + 12 * record.int32(392);
            int tech = record.int32(tail + 20);
            GovernmentDef.Hurry hurry = switch (record.int32(tail)) {
                case 1 -> GovernmentDef.Hurry.LABOR;
                case 2 -> GovernmentDef.Hurry.GOLD;
                default -> GovernmentDef.Hurry.NONE;
            };
            // Отношения к другим формам правления — по 12 байт: третье число — поправка к шансу сопротивления
            // в городе, взятом у державы с той формой. После списка: способ ускорения, ассимиляция, призыв, полиция.
            int[] resistance = new int[record.int32(392)];
            for (int other = 0; other < resistance.length; other++) {
                resistance[other] = record.int32(396 + 12 * other + 8);
            }
            result.add(new GovernmentDef(ids[i], record.string(24, 64).trim(),
                    tech >= 0 && tech < techIds.length ? techIds[tech] : null, hurry,
                    Math.max(0, record.int32(tail + 12)), record.int32(0) == 1, record.int32(4) == 1,
                    Math.max(0, Math.min(100, record.int32(tail + 4))), resistance, unitSupport(record, tail),
                    // Третье число записи — «требует содержания построек»: у анархии ноль.
                    record.int32(8) != 0,
                    // Тип коррупции записи GOVT — смещение 376 (перед числом форм правления): 0 Minimal, 1 Nuisance,
                    // 2 Problematic, 3 Rampant, 4 Wasteful, 5 Communal. Числа набора — наши (data/corruption).
                    corruptionPreset(record.int32(CORRUPTION_TYPE)), celebration(ids[i])));
        }
        return result;
    }

    /**
     * Содержание юнитов из записи GOVT: после чисел о ресурсах, науке и рабочих (44 байта от конца списка отношений) —
     * бесплатных на державу, на посёлок, город и мегаполис и цена юнита сверх них в золоте. В {@code conquests.biq}:
     * деспотия 0 / 4 / 4 / 4 и 1, монархия 0 / 2 / 4 / 8 и 1, республика 0 / 1 / 3 / 4 и 2, демократия — все
     * платные по 1, феодализм 0 / 5 / 2 / 1 и 3; у анархии бесплатных на державу −1 — флаг «все бесплатны».
     * Запись короче — юниты бесплатны.
     */
    static GovernmentDef.UnitSupport unitSupport(BiqFile.Record record, int tail) {
        if (record.length() < tail + 64) {
            return GovernmentDef.UnitSupport.FREE;
        }
        return new GovernmentDef.UnitSupport(record.int32(tail + 44), Math.max(0, record.int32(tail + 48)),
                Math.max(0, record.int32(tail + 52)), Math.max(0, record.int32(tail + 56)),
                Math.max(0, record.int32(tail + 60)));
    }

    /** Уровень сложности, с которого берётся число довольных жителей: «Regent», средний. */
    private static final int DIFFICULTY = 2;
    /** Довольных на среднем уровне, когда в файле уровней нет. */
    private static final int DEFAULT_CONTENT_CITIZENS = 2;
    /** Предел военной полиции при деспотии, когда в файле нет форм правления. */
    private static final int DEFAULT_MILITARY_POLICE = 2;
    /** С какого размера город празднует: в оригинале зашито в игру. */
    private static final int CELEBRATION_SIZE = 6;
    /**
     * Принудительный труд, способ ускорения при начальной форме правления: житель даёт стройке 20
     * щитов, и город помнит его 20 ходов. Оба числа в оригинале зашиты в игру.
     */
    private static final int HURRY_SHIELDS = 20;
    private static final dev.game4x.corruption.Table CORRUPTION = dev.game4x.corruption.Table.standard();
    /** Смещение типа коррупции в записи GOVT. Сверено по известным формам: деспотизм — Rampant, коммунизм — Communal, демократия — Minimal. */
    private static final int CORRUPTION_TYPE = 376;
    /** Типы коррупции записи GOVT по номеру и имена наборов {@code data/corruption/presets.json}. */
    private static final String[] CORRUPTION_TYPES = {"minimal", "nuisance", "problematic", "rampant", "wasteful",
            "communal"};
    /** Поле уровня сложности DIFF: процент от оптимального числа городов (OCN), на который рассчитана коррупция. */
    private static final int DIFFICULTY_OPTIMAL_CITIES_PERCENT = 104;

    /**
     * Что праздник даёт городу при форме правления: монархия, коммунизм и фашизм — щит клетке, уже дающей щиты;
     * республика и демократия — торговлю клетке, уже дающей торговлю. НЕ из файла (поля записи GOVT не опознаны) и не
     * сверено с оригиналом — по памяти об игре; в данных формы правления, поэтому правится без кода.
     */
    static List<Modifier> celebration(String governmentId) {
        return switch (governmentId) {
            case "monarchy", "communism", "fascism" -> List.of(new Modifier(Stat.SHIELD_TILE_SHIELDS, null, 0, 1));
            case "republic", "democracy" -> List.of(new Modifier(Stat.TRADE_TILE_COMMERCE, null, 0, 1));
            default -> List.of();
        };
    }

    /** Набор коррупции по типу записи GOVT; неизвестный номер — «problematic». */
    static String corruptionPreset(int type) {
        String name = type >= 0 && type < CORRUPTION_TYPES.length ? CORRUPTION_TYPES[type] : "problematic";
        CORRUPTION.preset(name);
        return name;
    }

    /** Процент оптимального числа городов выбранного уровня сложности (DIFF); без уровней — сто. */
    static int optimalCitiesPercent(BiqFile biq) {
        List<BiqFile.Record> levels = biq.section("DIFF");
        return levels.size() > DIFFICULTY ? Math.max(1, levels.get(DIFFICULTY).int32(DIFFICULTY_OPTIMAL_CITIES_PERCENT))
                : 100;
    }

    private static final int RESENTMENT_TURNS = 20;
    /** За золото недостающий щит стоит два золотых (с пустым ящиком — четыре); тоже зашито в игру. */
    private static final int HURRY_GOLD = 2;

    /**
     * Числа о настроении жителей. Уровней сложности и форм правления в игре пока нет, поэтому
     * довольных рождается как на среднем уровне, а предел военной полиции — как при начальной форме
     * правления (деспотии). Сколько развлечений даёт развлекатель — из записи жителя-развлекателя.
     */
    static MoodParams mood(BiqFile biq) {
        List<BiqFile.Record> levels = biq.section("DIFF");
        int content = levels.size() > DIFFICULTY ? levels.get(DIFFICULTY).int32(64) : DEFAULT_CONTENT_CITIZENS;
        int police = DEFAULT_MILITARY_POLICE;
        for (BiqFile.Record government : biq.section("GOVT")) {
            // Первое число записи — «с этой формы правления игрок начинает»; после списка отношений
            // к другим формам (по 12 байт) идут способ ускорения, ассимиляция, призыв и полиция.
            if (government.int32(0) == 1) {
                police = Math.max(0, government.int32(396 + 12 * government.int32(392) + 12));
                break;
            }
        }
        int entertainer = 1;
        for (BiqFile.Record citizen : biq.section("CTZN")) {
            if (citizen.int32(104) > 0) {
                entertainer = citizen.int32(104);
                break;
            }
        }
        return new MoodParams(Math.max(0, content), police, entertainer, CELEBRATION_SIZE, HURRY_SHIELDS,
                RESENTMENT_TURNS, HURRY_GOLD).withOccupation(occupation(biq));
    }

    /**
     * Знаменатель шанса перехода города: разработчики назвали только границы (500–8000) и среднее (2000);
     * как он зависит от расстояний до столиц — догадка сообщества (см. REFERENCE_CIV3_MECHANICS.md).
     */
    private static final int FLIP_DISTANCE = 2000;
    private static final int FLIP_SPREAD = 4;

    /**
     * Числа о захваченных городах: ступени отношения к чужой культуре из секции CULT (после имени — шанс
     * пропаганды, порог «ваша культура к их, в процентах», то же дробью, шансы начать и продолжить
     * сопротивление) и «скольких усмиряет юнит» — последнее число уровня сложности.
     */
    static OccupationParams occupation(BiqFile biq) {
        List<BiqFile.Record> opinions = biq.section("CULT");
        if (opinions.isEmpty()) {
            return OccupationParams.NONE;
        }
        int[] culture = new int[opinions.size()];
        int[] resist = new int[opinions.size()];
        int[] keep = new int[opinions.size()];
        for (int i = 0; i < culture.length; i++) {
            culture[i] = opinions.get(i).int32(68);
            resist[i] = opinions.get(i).int32(80);
            keep[i] = opinions.get(i).int32(84);
        }
        List<BiqFile.Record> levels = biq.section("DIFF");
        int quelled = levels.size() > DIFFICULTY && levels.get(DIFFICULTY).length() >= 120
                ? Math.max(0, levels.get(DIFFICULTY).int32(116)) : 1;
        return new OccupationParams(culture, resist, keep, quelled, true, FLIP_DISTANCE, FLIP_SPREAD);
    }

    // Прежние числа варваров. Теперь их выводит из агрессивности BarbarianScale (data/rules/barbarians.json);
    // на уровне Roaming шкала даёт ровно их — это проверяет тест. Оставлены для сверки.
    /** Золото за разорённый лагерь: в оригинале зашито в игру (и в текст сообщения). */
    @Deprecated
    static final int CAMP_GOLD = 25;
    // Остальные числа варваров — наши: в оригинале их механика другая, см. DESIGN.md.
    @Deprecated
    static final int CAMPS_PERCENT = 150;
    @Deprecated
    static final int CAMP_SPACING = 6;
    @Deprecated
    static final int FIRST_CAMP_TURN = 10;
    @Deprecated
    static final int CAMP_TURNS = 8;
    @Deprecated
    static final int CAMP_UNIT_TURNS = 5;
    @Deprecated
    static final int RAID_SIZE = 3;
    @Deprecated
    static final int RAID_RANGE = 12;
    @Deprecated
    static final int ADVANCED_PERCENT = 35;
    @Deprecated
    static final int UPRISING_PERCENT = 35;
    @Deprecated
    static final int UPRISING_SIZE = 6;
    @Deprecated
    static final int UPRISING_DELAY = 8;
    @Deprecated
    static final int SACK_GOLD_PERCENT = 10;
    @Deprecated
    static final int SHIP_TURNS = 12;
    @Deprecated
    static final int SHIPS_PERCENT = 100;
    /** Предел числа варваров: столько на игрока и ещё по одному на столько клеток суши (наши числа). */
    @Deprecated
    static final int UNITS_PER_PLAYER = 6;
    @Deprecated
    static final int LAND_TILES_PER_UNIT = 50;

    /** Ступени активности варваров в WCHR по порядку, начиная с нуля, — точки шкалы агрессивности. */
    private static final int[] BARBARIAN_LEVELS = {BarbarianScale.SEDENTARY, BarbarianScale.ROAMING,
            BarbarianScale.RESTLESS, BarbarianScale.RAGING};

    /**
     * Агрессивность варваров ({@link BarbarianScale}) по ступени активности из WCHR: отрицательная —
     * «No Barbarians» ({@link BarbarianScale#NONE}), 0..3 — Sedentary, Roaming, Restless, Raging. Больших
     * значений в сценариях не встречалось; они считаются Raging.
     */
    static int barbarianAggression(int activity) {
        if (activity < 0) {
            return BarbarianScale.NONE;
        }
        return BARBARIAN_LEVELS[Math.min(activity, BARBARIAN_LEVELS.length - 1)];
    }

    /**
     * Числа о варварах. Из файла берутся ступень активности (WCHR) — по ней агрессивность, из которой
     * числа выводит {@link BarbarianScale#standard()}, — и начальные типы двух линий: сухопутные типы, которые
     * правила отдают варварам (нулевой бит доступности), — самый дешёвый и следующий по цене; в
     * стандартных правилах это воин и всадник. Начальный корабль — самый дешёвый морской тип,
     * умеющий нападать: отданный варварам, а если такого нет (в стандартных правилах бит стоит только
     * у сухопутных) — любой.
     */
    static BarbarianParams barbarians(BiqFile biq) {
        // Активность варваров — в секции WCHR, четвёртым числом (после климата и «выбранной» активности):
        // -1 — «No Barbarians», дальше Sedentary, Roaming, Restless, Raging. Сверено на сценариях Conquests:
        // у «WWII in the Pacific» и «New Alliances» -1, у остальных 1 или 2.
        // Без WCHR — опорный уровень Roaming, как было до шкалы.
        List<BiqFile.Record> world = biq.section("WCHR");
        int aggression = !world.isEmpty() && world.get(0).length() >= 16
                ? barbarianAggression(world.get(0).int32(12)) : BarbarianScale.ROAMING;
        if (aggression == BarbarianScale.NONE) {
            return BarbarianParams.NONE;
        }
        List<BiqFile.Record> types = biq.section("PRTO");
        String[] ids = ids(types, 4, 32, "unit_");
        int basic = -1;
        int advanced = -1;
        int naval = -1;
        for (int i = 0; i < types.size(); i++) {
            BiqFile.Record type = types.get(i);
            if (original(types, i) == i && type.int32(152) == 1 && type.int32(92) > 0 && (naval < 0
                    || (type.int32(140) & 1) > (types.get(naval).int32(140) & 1)
                    || (type.int32(140) & 1) == (types.get(naval).int32(140) & 1)
                    && type.int32(80) < types.get(naval).int32(80))) {
                naval = i;
            }
            // Только свои записи (не копии ради роли ИИ), сухопутные, умеющие нападать.
            if (original(types, i) != i || (type.int32(140) & 1) == 0 || type.int32(152) != 0
                    || type.int32(92) <= 0) {
                continue;
            }
            if (basic < 0 || type.int32(80) < types.get(basic).int32(80)) {
                advanced = basic;
                basic = i;
            } else if (advanced < 0 || type.int32(80) < types.get(advanced).int32(80)) {
                advanced = i;
            }
        }
        if (basic < 0) {
            return BarbarianParams.NONE;
        }
        return BarbarianScale.standard().params(aggression, ids[basic], advanced < 0 ? null : ids[advanced],
                naval < 0 ? null : ids[naval]);
    }

    /**
     * Мир сценария: города и юниты стоят там, где их поставил автор, без проверки правил.
     * Игроков в {@code core} ещё нет, поэтому владельцы просто нумеруются в порядке первого
     * упоминания; игроков не меньше, чем стартовых позиций.
     */
    private static World world(BiqFile biq, WorldMap map, GameRules rules, List<UnitDef> unitTypes,
                               List<TechDef> techs, List<CivDef> civs) {
        List<BiqFile.Record> cities = biq.section("CITY");
        List<BiqFile.Record> units = biq.section("UNIT");
        List<Long> owners = new ArrayList<>();
        int[] cityOwner = new int[cities.size()];
        for (int i = 0; i < cities.size(); i++) {
            BiqFile.Record city = cities.get(i);
            // После списка построек переменной длины: культура, владелец, размер, координаты.
            int tail = 34 + 4 * city.int32(30);
            cityOwner[i] = ownerIndex(owners, city.int32(26), city.int32(tail + 4));
        }
        int[] unitOwner = new int[units.size()];
        for (int i = 0; i < units.size(); i++) {
            unitOwner[i] = ownerIndex(owners, units.get(i).int32(32), units.get(i).int32(40));
        }
        // Владелец «цивилизация» (тип 2) называет её номером, владелец «игрок» (тип 3) — запись LEAD,
        // где записаны его цивилизация, начальные технологии и казна. У прочих цивилизация неизвестна.
        List<BiqFile.Record> leads = biq.section("LEAD");
        List<CivDef> players = new ArrayList<>();
        int count = Math.max(owners.size(), map.startCount());
        int[] lead = new int[count];
        int[] playerCiv = new int[count];
        for (int player = 0; player < count; player++) {
            long key = player < owners.size() ? owners.get(player) : 0;
            int number = (int) key;
            lead[player] = key >>> 32 == OWNER_PLAYER && number >= 0 && number < leads.size() ? number : -1;
            int civ = key >>> 32 == OWNER_CIVILIZATION ? number
                    : lead[player] >= 0 ? leads.get(number).int32(leadNumbers(leads.get(number)) + 16) : -1;
            players.add(civ >= 0 && civ < civs.size() ? civs.get(civ) : null);
            playerCiv[player] = civ;
            // Владельцу-цивилизации запись игрока находится по номеру цивилизации в ней.
            for (int other = 0; lead[player] < 0 && civ >= 0 && other < leads.size(); other++) {
                if (leads.get(other).int32(leadNumbers(leads.get(other)) + 16) == civ) {
                    lead[player] = other;
                }
            }
        }
        World world = new World(map, rules, unitTypes, techs, players, Civ3Buildings.defs(biq));
        for (int player = 0; player < count; player++) {
            if (lead[player] < 0) {
                continue;
            }
            BiqFile.Record record = leads.get(lead[player]);
            int techList = 52 + 8 * record.int32(48) + 4;
            for (int i = 0; i < record.int32(techList); i++) {
                int tech = record.int32(techList + 4 + 4 * i);
                if (tech >= 0 && tech < techs.size()) {
                    world.learn(player, tech);
                }
            }
            // Игрок, начинающий не с первой эпохи, знает все технологии прежних эпох.
            int startEra = record.int32(leadNumbers(record) + 4);
            for (int tech = 0; tech < techs.size(); tech++) {
                if (techs.get(tech).era() < startEra) {
                    world.learn(player, tech);
                }
            }
            world.setPlayerGold(player, Math.max(0, record.int32(leadNumbers(record) + 8)));
            // «Starts with Embassies»: посольства у всех держав сценария, а с ними и знакомство.
            if (startsWithEmbassies(record)) {
                for (int other = 0; other < count; other++) {
                    if (other != player) {
                        world.setContact(player, other);
                        world.setEmbassy(player, other);
                    }
                }
            }
        }
        lockAlliances(biq, world, playerCiv);
        improveTiles(biq, world);
        for (int i = 0; i < cities.size(); i++) {
            BiqFile.Record city = cities.get(i);
            int tail = 34 + 4 * city.int32(30);
            int tile = map.grid().indexOf(city.int32(tail + 12), city.int32(tail + 16));
            if (tile == GridTopology.NO_TILE || world.cityAt(tile) != World.NONE) {
                continue;
            }
            int placed = CityRules.place(world, cityOwner[i], tile, Math.max(1, city.int32(tail + 8)),
                    city.string(2, 24), city.u8(1) != 0);
            world.setCityCulture(placed, Math.max(0, city.int32(tail)));
            Civ3Buildings.place(world, placed, city, 30);
        }
        // Границы по культуре раздвигаются у всех городов разом, кольцо за кольцом: иначе город,
        // записанный в файле раньше, забрал бы клетки под боком у соседа.
        for (int radius = rules.borderRadius() + 1, widest = radius; radius <= widest; radius++) {
            for (int city = 0; city < world.cityCount(); city++) {
                int reach = CityRules.borderRadius(world, city);
                widest = Math.max(widest, reach);
                if (reach >= radius) {
                    CityRules.claimBorders(world, city, radius);
                }
            }
        }
        int[] typeIndex = unitTypeIndex(biq);
        for (int i = 0; i < units.size(); i++) {
            BiqFile.Record unit = units.get(i);
            int type = unit.int32(44);
            int tile = map.grid().indexOf(unit.int32(52), unit.int32(56));
            if (tile != GridTopology.NO_TILE && type >= 0 && type < typeIndex.length) {
                world.addUnit(typeIndex[type], unitOwner[i], tile);
            }
        }
        // Самолёты сценария в море стоят на авианосцах: кто на чьей палубе, в файле не записано — садятся
        // по порядку на свои авианосцы той же клетки.
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitAir(unit)
                    && !AirRules.base(world, world.unitOwner(unit), world.unitTile(unit))) {
                int deck = TransportRules.carrierFor(world, unit, world.unitTile(unit));
                if (deck != World.NONE) {
                    world.setUnitCarrier(unit, deck);
                }
            }
        }
        return world;
    }

    /**
     * Улучшения клеток и точки победы сценария. Улучшения — биты числа с 29-го байта записи клетки:
     * 1 — дорога, 2 — железная дорога, 4 — шахта, 8 — орошение, 16 — крепость; хижины, загрязнение,
     * 1 << 29 — аэродром; хижины, загрязнение, лагеря, баррикады и радары не читаются — в {@code core} их нет. Точка победы — ноль
     * в коротком числе с 23-го байта (у остальных клеток там -1).
     */
    private static void improveTiles(BiqFile biq, World world) {
        List<BiqFile.Record> tiles = biq.section("TILE");
        for (int tile = 0; tile < tiles.size(); tile++) {
            BiqFile.Record record = tiles.get(tile);
            if (world.map().isWater(tile)) {
                continue;
            }
            int overlays = record.int32(29);
            int improvements = 0;
            for (int bit = 0; bit < TILE_OVERLAYS.length; bit++) {
                if ((overlays >>> bit & 1) != 0) {
                    improvements = TILE_OVERLAYS[bit].addTo(improvements);
                }
            }
            // Аэродром — бит 29 (в «WWII in the Pacific» таких клеток две); рядом биты баррикады (28), радара
            // (30) и заставы (31) — их в core нет.
            if ((overlays >>> 29 & 1) != 0) {
                improvements = Job.AIRFIELD.addTo(improvements);
            }
            if (improvements != 0) {
                world.setTileImprovements(tile, improvements);
            }
            if (record.u8(23) == 0 && record.u8(24) == 0) {
                world.addVictoryLocation(tile);
            }
        }
    }

    /** Улучшения клетки по номеру бита; дорога раньше железной, чтобы та её перекрыла. */
    private static final Job[] TILE_OVERLAYS = {Job.ROAD, Job.RAILROAD, Job.MINE, Job.IRRIGATION, Job.FORTRESS};

    /** Союзов в сценарии пять, нулевой — «ни в каком». */
    private static final int ALLIANCES = 5;

    /**
     * Где в записи GAME список «в каком союзе цивилизация»: после списка играбельных цивилизаций,
     * флагов победы, десяти чисел о времени и расстановке, двух таблиц шкалы времени по семь чисел,
     * каталогов поиска (5200 байт) и ещё одного числа.
     */
    private static int gameAlliances(BiqFile.Record game) {
        return 12 + 4 * game.int32(8) + 4 * 11 + 4 * 14 + 5200 + 4;
    }

    /**
     * Номер союза каждой цивилизации по номеру записи RACE; 0 — ни в каком. В GAME союзы записаны
     * по порядку списка играбельных цивилизаций.
     */
    static int[] civAlliances(BiqFile biq) {
        int[] result = new int[biq.section("RACE").size()];
        if (biq.section("GAME").isEmpty()) {
            return result;
        }
        BiqFile.Record game = biq.section("GAME").get(0);
        int list = gameAlliances(game);
        for (int i = 0; i < game.int32(8); i++) {
            int civ = game.int32(12 + 4 * i);
            int alliance = game.int32(list + 4 * i);
            if (civ >= 0 && civ < result.length && alliance > 0 && alliance < ALLIANCES) {
                result[civ] = alliance;
            }
        }
        return result;
    }

    /** Названия союзов сценария по номеру; у нулевого («ни в каком») названия нет. */
    public static List<String> allianceNames(BiqFile biq) {
        List<String> names = new ArrayList<>();
        if (!biq.section("GAME").isEmpty()) {
            BiqFile.Record game = biq.section("GAME").get(0);
            int text = gameAlliances(game) + 4 * game.int32(8) + 53;
            for (int i = 0; i < ALLIANCES; i++) {
                names.add(game.string(text + 256 * i, 256).trim());
            }
        }
        return names;
    }

    /** Воюют ли два союза сценария: таблица пять на пять сразу за названиями союзов. */
    static boolean alliancesAtWar(BiqFile biq, int alliance, int other) {
        BiqFile.Record game = biq.section("GAME").get(0);
        int table = gameAlliances(game) + 4 * game.int32(8) + 53 + 256 * ALLIANCES;
        return game.int32(table + 4 * (alliance * ALLIANCES + other)) != 0;
    }

    /**
     * Фиксированные союзы сценария: члены одного союза навсегда в мире, члены воюющих союзов навсегда
     * воюют — и те и другие знакомы с начала партии. Остальные пары свободны.
     */
    private static void lockAlliances(BiqFile biq, World world, int[] playerCiv) {
        int[] alliances = civAlliances(biq);
        for (int player = 0; player < playerCiv.length; player++) {
            int mine = playerCiv[player] >= 0 && playerCiv[player] < alliances.length ? alliances[playerCiv[player]] : 0;
            for (int other = player + 1; mine > 0 && other < playerCiv.length; other++) {
                int theirs = playerCiv[other] >= 0 && playerCiv[other] < alliances.length
                        ? alliances[playerCiv[other]] : 0;
                boolean war = theirs > 0 && theirs != mine && alliancesAtWar(biq, mine, theirs);
                if (theirs == mine || war) {
                    if (war) {
                        DiplomacyRules.lock(world, player, other, true);
                    } else {
                        DiplomacyRules.allyForever(world, player, other);
                    }
                    world.setContact(player, other);
                }
            }
        }
    }

    /**
     * Где в записи игрока сценария (LEAD) начинаются числа после двух списков переменной длины —
     * стартовых юнитов и начальных технологий: сложность, эпоха, казна, строй, цивилизация, цвет.
     */
    private static int leadNumbers(BiqFile.Record lead) {
        int techList = 52 + 8 * lead.int32(48) + 4;
        return techList + 4 + 4 * lead.int32(techList);
    }

    /**
     * Флаг «Starts with Embassies» записи LEAD — байт после цвета, «пропустить первый ход» и ещё одного
     * числа (сверено по сценариям Conquests: в «Napoleonic Europe» и «WWII in the Pacific» стоит у всех).
     */
    static boolean startsWithEmbassies(BiqFile.Record lead) {
        int flag = leadNumbers(lead) + 32;
        return flag < lead.length() && lead.u8(flag) != 0;
    }

    /** Номер игрока для владельца из файла: тип владельца (цивилизация или игрок) и его номер там. */
    private static int ownerIndex(List<Long> owners, int ownerType, int owner) {
        long key = (long) ownerType << 32 | owner & 0xFFFFFFFFL;
        if (!owners.contains(key)) {
            owners.add(key);
        }
        return owners.indexOf(key);
    }

    /**
     * Ресурсы из правил файла. Где ресурс встречается, в Civ3 записано у типов рельефа, а не
     * у самого ресурса: собираем по ним.
     */
    public static List<ResourceDef> resourceTypes(BiqFile biq) {
        List<BiqFile.Record> goods = biq.section("GOOD");
        List<BiqFile.Record> terrains = biq.section("TERR");
        String[] ids = ids(goods, 0, 24, "resource_");
        List<ResourceDef> result = new ArrayList<>(goods.size());
        for (int r = 0; r < goods.size(); r++) {
            BiqFile.Record good = goods.get(r);
            Set<String> where = new TreeSet<>();
            for (int t = 0; t < terrains.size() && t < TERRAIN_IDS.length; t++) {
                // После числа ресурсов — битовая маска «какой ресурс бывает на этом рельефе».
                if (r < terrains.get(t).int32(0) && (terrains.get(t).u8(4 + r / 8) >> (r % 8) & 1) != 0) {
                    where.add(TERRAIN_IDS[t]);
                }
            }
            ResourceDef.Kind kind = switch (good.int32(56)) {
                case 1 -> ResourceDef.Kind.LUXURY;
                case 2 -> ResourceDef.Kind.STRATEGIC;
                default -> ResourceDef.Kind.BONUS;
            };
            result.add(new ResourceDef(ids[r], good.string(0, 24), kind,
                    good.int32(76), good.int32(80), good.int32(84), Math.max(0, good.int32(60)), where));
        }
        return result;
    }

    /** Номер картинки ресурса в листе {@code resources.pcx} по id ресурса. */
    public static Map<String, Integer> resourceIcons(BiqFile biq) {
        List<BiqFile.Record> goods = biq.section("GOOD");
        String[] ids = ids(goods, 0, 24, "resource_");
        Map<String, Integer> icons = new TreeMap<>();
        for (int r = 0; r < goods.size(); r++) {
            icons.put(ids[r], goods.get(r).int32(68));
        }
        return icons;
    }

    /**
     * id записей — из их имён: в файле своих id нет. Одинаковые или пустые имена получают id
     * из приставки и номера.
     */
    static String[] ids(List<BiqFile.Record> records, int nameOffset, int nameLength, String prefix) {
        String[] ids = new String[records.size()];
        Set<String> used = new TreeSet<>();
        for (int r = 0; r < ids.length; r++) {
            String id = records.get(r).string(nameOffset, nameLength).trim().toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "_");
            if (id.isEmpty() || id.equals("_") || !used.add(id)) {
                id = prefix + r;
                used.add(id);
            }
            ids[r] = id;
        }
        return ids;
    }

    /** Работа, которой у нас соответствует запись TFRM: узнаём по её приказу; {@code null} — такой работы нет. */
    private static Job job(BiqFile.Record work) {
        return switch (work.string(80, 32).trim()) {
            case "Build Road" -> Job.ROAD;
            case "Build Railroad" -> Job.RAILROAD;
            case "Build Mine" -> Job.MINE;
            case "Irrigate" -> Job.IRRIGATION;
            case "Build Fortress" -> Job.FORTRESS;
            case "Build Airfield" -> Job.AIRFIELD;
            case "Clear Forest" -> Job.CLEAR_FOREST;
            case "Clear Wetlands" -> Job.CLEAR_WETLANDS;
            default -> null;
        };
    }

    /** Типы рельефа из правил файла; работает и для файлов без карты. */
    public static List<TerrainDef> terrainTypes(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("TERR");
        if (records.isEmpty()) {
            throw new IllegalArgumentException("BIQ file has no terrain types (TERR)");
        }
        List<BiqFile.Record> works = biq.section("TFRM");
        List<TerrainDef> result = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            BiqFile.Record r = records.get(i);
            // После числа ресурсов идёт битовая маска «какой ресурс бывает на этом рельефе».
            int resources = r.int32(0);
            int text = 4 + (resources + 7) / 8;
            int numbers = text + 64;
            String id = i < TERRAIN_IDS.length ? TERRAIN_IDS[i] : "terrain_" + i;
            TerrainAxis axis = TerrainAxis.ofStandardId(id);
            // Своя работа рельефа — номер записи TFRM (у леса — вырубка, у джунглей и болота — расчистка, у лугов —
            // посадка леса). Нам из них нужны те, что снимают покров.
            int work = r.int32(numbers + 32);
            Job own = work >= 0 && work < works.size() ? job(works.get(work)) : null;
            Job clearedBy = axis == TerrainAxis.COVER && own != null && own.layer() == null ? own : null;
            // Флаги C3C в байте после имён ориентира: бит 2 — рельеф болеет (джунгли, болото, пойма), бит 3 — болезнь
            // проходит с технологией (пойма). Сила болезни — следом; у всех типов 50, но без флага не действует.
            int disease = r.u8(numbers + 153);
            int diseasePercent = (disease & 4) != 0 ? Math.max(0, r.int32(numbers + 157)) : 0;
            Set<String> tags = new TreeSet<>(i >= FIRST_WATER_TERRAIN && i < TERRAIN_IDS.length ? waterTags(id)
                    : r.u8(numbers + 40) == 0 ? Set.of(TerrainDef.TAG_NO_CITIES) : Set.of());
            if (diseasePercent > 0 && (disease & 8) != 0) {
                tags.add(TerrainDef.TAG_CURABLE_DISEASE);
            }
            result.add(new TerrainDef(
                    id,
                    axis,
                    r.string(text, 32),
                    r.int32(numbers + 16),
                    r.u8(numbers + 42) != 0,
                    r.int32(numbers + 20),
                    r.int32(numbers + 24),
                    r.int32(numbers + 28),
                    r.int32(numbers + 12),
                    // Флаг «можно ли строить города» у воды не нужен: на воде их нет и так.
                    tags,
                    // Прибавки от орошения, шахты и дороги; ноль — такую работу здесь не сделать.
                    r.int32(numbers), r.int32(numbers + 4), r.int32(numbers + 8), clearedBy, diseasePercent));
        }
        return result;
    }

    private static WorldMap map(BiqFile biq, List<TerrainDef> terrains, List<ResourceDef> resources) {
        BiqFile.Record wmap = biq.section("WMAP").get(0);
        // Поля после списка ресурсов карты переменной длины.
        int fixed = 4 + 4 * wmap.int32(0);
        int height = wmap.int32(fixed + 4);
        int width = wmap.int32(fixed + 24);
        int flags = wmap.u8(fixed + 160);
        boolean wrapX = (flags & 1) != 0;
        // Заворот по Y возможен только при чётной высоте; иначе флаг игнорируется.
        boolean wrapY = (flags & 2) != 0 && height % 2 == 0;
        DiamondGrid grid = new DiamondGrid(width, height, wrapX, wrapY);

        // Тайлы лежат построчно, по width / 2 в строке — в том же порядке, что нумерует DiamondGrid.
        List<BiqFile.Record> tiles = biq.section("TILE");
        if (tiles.size() != grid.tileCount()) {
            throw new IllegalArgumentException(
                    "Map is " + width + "x" + height + " but has " + tiles.size() + " tiles");
        }
        short[] terrain = new short[tiles.size()];
        short[] baseTerrain = new short[tiles.size()];
        byte[] features = new byte[tiles.size()];
        byte[] riverSides = new byte[tiles.size()];
        byte[] resource = new byte[tiles.size()];
        int[] flaggedStarts = new int[tiles.size()];
        int flaggedStartCount = 0;
        for (int i = 0; i < terrain.length; i++) {
            BiqFile.Record tile = tiles.get(i);
            // Первый байт тайла — реки: биты 1, 3, 5, 7 — на сторонах к северо-востоку, юго-востоку,
            // юго-западу и северо-западу, в том же порядке, что стороны клетки в core. Остальные биты
            // (река касается угла) выводятся из этих.
            int rivers = tile.u8(0);
            for (int side = 0; side < CornerTopology.SIDES; side++) {
                riverSides[i] |= (byte) ((rivers >> (2 * side + 1) & 1) << side);
            }
            // Старшая половина байта — рельеф клетки, младшая — что лежит под ним.
            int packed = tile.u8(34);
            terrain[i] = (short) (packed >> 4);
            baseTerrain[i] = (short) (packed & 0x0F);
            // Номер ресурса; -1 — нет. Номера за пределами списка ресурсов пропускаем.
            int good = tile.int32(2);
            resource[i] = good >= 0 && good < resources.size() ? (byte) good : WorldMap.NONE;
            int bonuses = tile.u8(39);
            if ((bonuses & 0x08) != 0) {
                flaggedStarts[flaggedStartCount++] = i;
            }
            if ((bonuses & 0x10) != 0) {
                features[i] |= TileFeature.maskOf(TileFeature.SNOW_CAPPED);
            }
            if ((bonuses & 0x20) != 0) {
                features[i] |= TileFeature.maskOf(TileFeature.PINE_FOREST);
            }
        }
        if ((flags & 4) != 0) {
            // Полярные шапки в Civ3 — свойство карты: лёд лежит на воде в двух крайних строках.
            for (int i = 0; i < terrain.length; i++) {
                int y = grid.y(i);
                if ((y < 2 || y >= height - 2) && terrains.get(terrain[i]).isWater()) {
                    features[i] |= TileFeature.maskOf(TileFeature.SEA_ICE);
                }
            }
        }
        // Стартовые позиции записаны отдельной секцией; в старых файлах — только флагом клетки.
        List<BiqFile.Record> locations = biq.section("SLOC");
        int[] starts = new int[locations.size()];
        int startCount = 0;
        for (BiqFile.Record location : locations) {
            int tile = grid.indexOf(location.int32(8), location.int32(12));
            if (tile != GridTopology.NO_TILE) {
                starts[startCount++] = tile;
            }
        }
        starts = startCount > 0 ? Arrays.copyOf(starts, startCount) : Arrays.copyOf(flaggedStarts, flaggedStartCount);
        return new WorldMap(grid, terrains, terrain, baseTerrain, features, Rivers.ofSides(grid, riverSides))
                .withResources(resources, resource)
                .withStarts(starts);
    }
}
