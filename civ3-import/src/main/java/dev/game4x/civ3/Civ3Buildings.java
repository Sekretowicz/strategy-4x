package dev.game4x.civ3;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Постройки и чудеса из правил файла (секция BLDG) в модели {@code core}.
 *
 * <p>В записи после описания, имени и ключа цивилопедии (64 + 32 + 32 байта) идут числа по четыре
 * байта; смещения ниже — от начала записи. Что постройка делает, в Civ3 записано битами
 * ({@link #IMPROVEMENTS}), а величины этих эффектов зашиты в саму игру — здесь они константы.
 *
 * <p>Берётся то, что уже понимает {@code core}. Коррупции, загрязнения, строя, армий, ядерного оружия,
 * улучшения юнитов и ООН в нём нет: такие эффекты пропускаются, а постройки, которым без них не быть
 * (чудеса, требующие строя, армий или победоносной армии), остаются в списке — на них ссылаются города
 * сценариев, — но без метки «строится в городах».
 *
 * <p>Флаги великих чудес ({@link #WONDER_FLAGS}) сверены по стандартным правилам: какой бит у какого чуда стоит.
 * Не читаются: 0x1 «safe sea travel» (затопления кораблей в ядре нет), 0x40 (Леонардо: улучшения юнитов нет),
 * 0x100 (Манхэттен: ядерного оружия нет), 0x800 (всеобщее избирательное право: усталости от войны нет), 0x2000
 * (ООН: дипломатической победы нет), 0x20000 (стоит на большинстве древних чудес, смысл не найден).
 */
public final class Civ3Buildings {

    private static final int NAME = 64;
    private static final int PEDIA_KEY = 96;
    /** Постройка, чьи довольные лица эта удваивает во всех городах владельца (Оракул — храмы). */
    private static final int DOUBLES_HAPPY_OF = 128;
    private static final int REQUIRED_BUILDING = 140;
    private static final int COST = 144;
    private static final int CULTURE = 148;
    private static final int DEFENSE = 160;
    private static final int MAINTENANCE = 168;
    /** Довольные лица остальным городам владельца и своему городу. */
    private static final int HAPPY_FACES_ALL = 172;
    private static final int HAPPY_FACES = 176;
    private static final int REQUIRED_COUNT = 188;
    /** «Air power»: сила, с которой постройка сбивает бомбящие город самолёты (SAM Missile Battery — 8). */
    private static final int AIR_POWER = 192;
    private static final int PRODUCTION = 204;
    private static final int GOVERNMENT = 208;
    private static final int SPACESHIP_PART = 212;
    private static final int TECH = 216;
    private static final int OBSOLETE_TECH = 220;
    private static final int RESOURCE_1 = 224;
    private static final int RESOURCE_2 = 228;
    private static final int IMPROVEMENTS = 232;
    private static final int CHARACTERISTICS = 236;
    private static final int SMALL_WONDER = 240;
    private static final int ARMIES = 248;
    /** Флаги великих чудес (в редакторе — левая колонка «Wonders and Small Wonders»). */
    private static final int WONDER_FLAGS = 244;
    /** Постройка, которую чудо ставит во все города владельца, и во все города на своём материке. */
    private static final int GAIN_IN_EVERY_CITY = 132;
    private static final int GAIN_ON_CONTINENT = 136;

    /** Биты поля {@link #IMPROVEMENTS}. */
    private static final int CAPITAL = 0x1;
    private static final int VETERAN_LAND = 0x2;
    private static final int MORE_SCIENCE = 0x4;
    private static final int MORE_LUXURY = 0x8;
    private static final int MORE_TAXES = 0x10;
    private static final int FASTER_GROWTH = 0x200;
    private static final int LUXURY_TRADE = 0x400;
    private static final int SIZE_CITY = 0x800;
    private static final int SIZE_METROPOLIS = 0x1000;
    private static final int REPLACES_ITS_KIND = 0x2000;
    private static final int NEAR_WATER = 0x4000;
    private static final int NEAR_RIVER = 0x8000;
    private static final int VETERAN_SEA = 0x20000;
    private static final int VETERAN_AIR = 0x40000;
    /** «Reduces corruption»: стоит ровно на суде и полицейском участке (проверено по conquests.biq). */
    private static final int REDUCES_CORRUPTION_HERE = 0x100;
    private static final int WATER_TRADE = 0x100000;
    private static final int AIR_TRADE = 0x200000;
    private static final int CAPITALIZATION = 0x80000;
    private static final int WATER_SHIELDS = 0x800000;
    private static final int WATER_FOOD = 0x1000000;
    private static final int WATER_COMMERCE = 0x2000000;
    private static final int LOCAL_RESOURCES = 0x80000000;
    /** Биты поля {@link #CHARACTERISTICS}. */
    private static final int COASTAL = 0x1;
    private static final int CONTINENTAL_MOOD = 0x10;
    private static final int WONDER = 0x4;
    private static final int IS_SMALL_WONDER = 0x8;
    /** «Trade installation» и «construction installation»: постройки торговых и трудолюбивых цивилизаций. */
    private static final int TRADE = 0x40;
    private static final int CONSTRUCTION = 0x200;
    /** Бит поля {@link #SMALL_WONDER}: «build spaceship parts» — космическая программа (Apollo Program). */
    private static final int SPACE_PROGRAM = 0x10;
    /** Биты поля {@link #WONDER_FLAGS}. */
    private static final int SHARED_KNOWLEDGE = 0x2;
    private static final int VS_BARBARIANS = 0x4;
    private static final int SHIP_MOVEMENT = 0x8;
    private static final int DOUBLES_RESEARCH = 0x10;
    private static final int TRADE_TILES = 0x20;
    /** «Halves Unit Upgrade Cost» (Leonardo's Workshop в Conquests). */
    private static final int HALF_UPGRADE_COST = 0x40;
    private static final int PAYS_TRADE_MAINTENANCE = 0x80;
    private static final int GROWTH_TWO = 0x200;
    private static final int FREE_ADVANCES = 0x400;
    /** Бит поля {@link #SMALL_WONDER}: «reduces corruption» — второй дворец (Forbidden Palace, Secret Police HQ). */
    private static final int REDUCES_CORRUPTION = 0x20;
    /** Суд и полицейский участок снимают столько процентных пунктов потерь города (в Civ3 — вдвое сокращают расстояние); число наше. */
    private static final int COURTHOUSE_CORRUPTION_PERCENT = 20;
    /** И снижают потолок потерь на 0.1, как в формуле Civ3. */
    private static final int COURTHOUSE_CAP_PERCENT = 10;
    /** Дворец снимает все потери в своём городе. */
    private static final int PALACE_CORRUPTION_PERCENT = 100;
    /** Второй дворец (Forbidden Palace и ему подобные) снижает потолок потерь города на 0.7 (Nwc в Civ3). */
    private static final int SECOND_PALACE_CAP_PERCENT = 70;
    /** Бит поля {@link #SMALL_WONDER}: «allows spy missions» — разведуправление (Intelligence Agency). */
    private static final int SPY_MISSIONS = 0x80;
    /** Бит поля {@link #SMALL_WONDER}: нужна армия, выигравшая бой. */
    private static final int NEEDS_VICTORIOUS_ARMY = 0x400;

    /** Цена в файле — в десятках щитов, прибавка к производству — в четвертях. */
    private static final int COST_UNIT = 10;
    private static final int PRODUCTION_UNIT = 25;
    /**
     * «Богатство»: столько щитов на золотой. По словам игроков, в Civ3 — 8, а с «Экономикой» — 4; число задаётся в
     * редакторе (General Settings), где оно лежит в .biq, не найдено — поэтому константа импортёра, на файле
     * не проверена; удвоения от технологии в ядре нет.
     */
    private static final int SHIELDS_PER_GOLD = 8;
    /** Зашито в игре, в файле нет: библиотека, рынок и им подобные прибавляют половину. */
    private static final int OUTPUT_PERCENT = 50;
    /** Амбар оставляет после роста половину запаса еды. */
    private static final int FOOD_KEPT_PERCENT = 50;
    /** Чудо «удваивает» лица другой постройки. */
    private static final int DOUBLE_PERCENT = 100;
    /** Гавань, платформа и док прибавляют клетке воды по единице. */
    private static final int WATER_BONUS = 1;
    /**
     * Зашито в игре, в файле — только флаги: Магеллан и Великий маяк прибавляют кораблям очко движения, Колосс —
     * единицу торговли клетке, долголетие — второго жителя за рост, теория эволюции — две технологии. Удвоение
     * силы против варваров (Великая стена) и науки города (Коперник, Ньютон) — {@link #DOUBLE_PERCENT}.
     */
    private static final int SHIP_MOVES = 1;
    private static final int TRADE_TILE_BONUS = 1;
    private static final int EXTRA_CITIZENS = 1;
    private static final int FREE_TECHS = 2;

    private Civ3Buildings() {
    }

    static String[] ids(BiqFile biq) {
        return Civ3Scenario.ids(biq.section("BLDG"), NAME, 32, "building_");
    }

    /** Постройки в порядке файла: города сценария ссылаются на них номерами. */
    public static List<BuildingDef> defs(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("BLDG");
        String[] ids = ids(biq);
        String[] techIds = Civ3Scenario.ids(biq.section("TECH"), 0, 32, "tech_");
        String[] resourceIds = Civ3Scenario.ids(biq.section("GOOD"), 0, 24, "resource_");
        TagQuery water = TagQuery.any(TerrainDef.TAG_WATER);
        int[] partCounts = spaceshipParts(biq);
        List<BuildingDef> result = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            BiqFile.Record record = records.get(i);
            int improvements = record.int32(IMPROVEMENTS);
            int characteristics = record.int32(CHARACTERISTICS);

            Set<String> tags = new TreeSet<>();
            tag(tags, improvements, CAPITAL, BuildingDef.TAG_CAPITAL);
            tag(tags, improvements, VETERAN_LAND, BuildingDef.TAG_VETERAN_LAND);
            tag(tags, improvements, VETERAN_SEA, BuildingDef.TAG_VETERAN_SEA);
            tag(tags, improvements, VETERAN_AIR, BuildingDef.TAG_VETERAN_AIR);
            tag(tags, improvements, SIZE_CITY, BuildingDef.TAG_SIZE_CITY);
            tag(tags, improvements, SIZE_METROPOLIS, BuildingDef.TAG_SIZE_METROPOLIS);
            tag(tags, improvements, REPLACES_ITS_KIND, BuildingDef.TAG_EXCLUSIVE);
            tag(tags, improvements, NEAR_WATER, BuildingDef.TAG_NEAR_WATER);
            tag(tags, improvements, NEAR_RIVER, BuildingDef.TAG_RIVER);
            tag(tags, improvements, LOCAL_RESOURCES, BuildingDef.TAG_LOCAL_RESOURCES);
            tag(tags, characteristics, COASTAL, BuildingDef.TAG_COASTAL);
            tag(tags, characteristics, CONTINENTAL_MOOD, BuildingDef.TAG_CONTINENTAL);
            // Группы для скидок цивилизаций; у великого чуда тот же бит — «начинает золотой век этой черте»,
            // скидки ядро чудесам не даёт (в стандартных правилах «construction» стоит только на чудесах).
            tag(tags, characteristics, TRADE, BuildingDef.TAG_COMMERCIAL);
            tag(tags, characteristics, CONSTRUCTION, BuildingDef.TAG_INDUSTRIOUS);
            tag(tags, improvements, LUXURY_TRADE, BuildingDef.TAG_LUXURY_TRADE);
            tag(tags, improvements, WATER_TRADE, BuildingDef.TAG_WATER_TRADE);
            tag(tags, improvements, AIR_TRADE, BuildingDef.TAG_AIR_TRADE);
            tag(tags, record.int32(SMALL_WONDER), REDUCES_CORRUPTION, BuildingDef.TAG_SECOND_PALACE);
            tag(tags, record.int32(SMALL_WONDER), SPY_MISSIONS, BuildingDef.TAG_SPY_MISSIONS);
            tag(tags, record.int32(SMALL_WONDER), SPACE_PROGRAM, BuildingDef.TAG_SPACE_PROGRAM);
            int wonderFlags = record.int32(WONDER_FLAGS);
            tag(tags, wonderFlags, SHARED_KNOWLEDGE, BuildingDef.TAG_SHARED_KNOWLEDGE);
            tag(tags, wonderFlags, PAYS_TRADE_MAINTENANCE, BuildingDef.TAG_PAYS_COMMERCIAL_UPKEEP);
            tag(tags, wonderFlags, HALF_UPGRADE_COST, BuildingDef.TAG_HALF_UPGRADE_COST);
            int part = record.int32(SPACESHIP_PART);
            // Чего в ядре нет, то и построить нельзя: строй, армии; часть корабля без числа в RULE.
            boolean unsupported = part >= partCounts.length || record.int32(GOVERNMENT) >= 0
                    || record.int32(ARMIES) > 0
                    || (record.int32(SMALL_WONDER) & NEEDS_VICTORIOUS_ARMY) != 0;
            // «Богатство» цены не имеет: оно не достраивается, щиты уходят в казну (CityRules).
            if (!unsupported && (record.int32(COST) > 0 || (improvements & CAPITALIZATION) != 0)) {
                tags.add(BuildingDef.TAG_BUILDABLE);
            }

            List<Modifier> modifiers = new ArrayList<>();
            // Дворец: ни коррупции, ни потерь (в Civ3 — отдельное правило для столицы, у нас — обычный эффект постройки).
            if ((improvements & CAPITAL) != 0) {
                modifiers.add(new Modifier(Stat.CORRUPTION, null, -PALACE_CORRUPTION_PERCENT));
                modifiers.add(new Modifier(Stat.CORRUPTION_CAP, null, -PALACE_CORRUPTION_PERCENT));
            }
            if ((improvements & REDUCES_CORRUPTION_HERE) != 0) {
                modifiers.add(new Modifier(Stat.CORRUPTION, null, -COURTHOUSE_CORRUPTION_PERCENT));
                modifiers.add(new Modifier(Stat.CORRUPTION_CAP, null, -COURTHOUSE_CAP_PERCENT));
            }
            // Чудо «reduces corruption» снижает потолок потерь своего города на 70 п. п. (Nwc в формуле Civ3).
            if ((record.int32(SMALL_WONDER) & REDUCES_CORRUPTION) != 0) {
                modifiers.add(new Modifier(Stat.CORRUPTION_CAP, null, -SECOND_PALACE_CAP_PERCENT));
            }
            percent(modifiers, Stat.SHIELDS, record.int32(PRODUCTION) * PRODUCTION_UNIT);
            percent(modifiers, Stat.DEFENSE, record.int32(DEFENSE));
            if (record.int32(AIR_POWER) > 0) {
                modifiers.add(new Modifier(Stat.AIR_DEFENSE, null, 0, record.int32(AIR_POWER)));
            }
            percent(modifiers, Stat.SCIENCE, ((improvements & MORE_SCIENCE) != 0 ? OUTPUT_PERCENT : 0)
                    + ((wonderFlags & DOUBLES_RESEARCH) != 0 ? DOUBLE_PERCENT : 0));
            percent(modifiers, Stat.VS_BARBARIANS, (wonderFlags & VS_BARBARIANS) != 0 ? DOUBLE_PERCENT : 0);
            flat(modifiers, Stat.SHIP_MOVES, (wonderFlags & SHIP_MOVEMENT) != 0 ? SHIP_MOVES : 0);
            flat(modifiers, Stat.TRADE_TILE_COMMERCE, (wonderFlags & TRADE_TILES) != 0 ? TRADE_TILE_BONUS : 0);
            flat(modifiers, Stat.GROWTH_CITIZENS, (wonderFlags & GROWTH_TWO) != 0 ? EXTRA_CITIZENS : 0);
            flat(modifiers, Stat.FREE_TECHS, (wonderFlags & FREE_ADVANCES) != 0 ? FREE_TECHS : 0);
            if (part >= 0) {
                flat(modifiers, Stat.SPACESHIP, Math.max(1, partCounts[part]));
            }
            int everywhere = record.int32(GAIN_IN_EVERY_CITY);
            if (everywhere >= 0 && everywhere < ids.length && everywhere != i) {
                modifiers.add(new Modifier(Stat.GRANTS, TagQuery.any(ids[everywhere]), 0, 0));
            }
            int continent = record.int32(GAIN_ON_CONTINENT);
            if (continent >= 0 && continent < ids.length && continent != i) {
                modifiers.add(new Modifier(Stat.GRANTS_CONTINENT, TagQuery.any(ids[continent]), 0, 0));
            }
            percent(modifiers, Stat.LUXURY, (improvements & MORE_LUXURY) != 0 ? OUTPUT_PERCENT : 0);
            percent(modifiers, Stat.TAXES, (improvements & MORE_TAXES) != 0 ? OUTPUT_PERCENT : 0);
            percent(modifiers, Stat.FOOD_KEPT, (improvements & FASTER_GROWTH) != 0 ? FOOD_KEPT_PERCENT : 0);
            if ((improvements & CAPITALIZATION) != 0) {
                modifiers.add(new Modifier(Stat.WEALTH, null, 0, SHIELDS_PER_GOLD));
            }
            if (record.int32(HAPPY_FACES_ALL) > 0) {
                modifiers.add(new Modifier(Stat.CONTENT_EMPIRE, null, 0, record.int32(HAPPY_FACES_ALL)));
            }
            int doubled = record.int32(DOUBLES_HAPPY_OF);
            if (doubled >= 0 && doubled < ids.length && doubled != i) {
                modifiers.add(new Modifier(Stat.CONTENT_OF, TagQuery.any(ids[doubled]), DOUBLE_PERCENT));
            }
            if ((improvements & WATER_FOOD) != 0) {
                modifiers.add(new Modifier(Stat.TILE_FOOD, water, 0, WATER_BONUS));
            }
            if ((improvements & WATER_SHIELDS) != 0) {
                modifiers.add(new Modifier(Stat.TILE_SHIELDS, water, 0, WATER_BONUS));
            }
            if ((improvements & WATER_COMMERCE) != 0) {
                modifiers.add(new Modifier(Stat.TILE_COMMERCE, water, 0, WATER_BONUS));
            }

            List<String> resources = new ArrayList<>();
            for (int offset : new int[] {RESOURCE_1, RESOURCE_2}) {
                int resource = record.int32(offset);
                if (resource >= 0 && resource < resourceIds.length) {
                    resources.add(resourceIds[resource]);
                }
            }
            int required = record.int32(REQUIRED_BUILDING);
            BuildingDef.Kind kind = (characteristics & WONDER) != 0 ? BuildingDef.Kind.WONDER
                    : (characteristics & IS_SMALL_WONDER) != 0 ? BuildingDef.Kind.SMALL_WONDER
                    : BuildingDef.Kind.IMPROVEMENT;
            result.add(new BuildingDef(ids[i], record.string(NAME, 32).trim(), kind,
                    Math.max(0, record.int32(COST)) * COST_UNIT, Math.max(0, record.int32(MAINTENANCE)),
                    Math.max(0, record.int32(CULTURE)), id(techIds, record.int32(TECH)),
                    id(techIds, record.int32(OBSOLETE_TECH)), required == i ? null : id(ids, required),
                    record.int32(REQUIRED_COUNT), resources, tags, modifiers,
                    Math.max(0, record.int32(HAPPY_FACES))));
        }
        return result;
    }

    /**
     * Ключ записи цивилопедии по id постройки (например {@code BLDG_Granary}): по нему клиент находит
     * её значок в {@code PediaIcons.txt}. Знание о картинке, в {@code core} не попадает.
     */
    public static Map<String, String> pediaKeys(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("BLDG");
        String[] ids = ids(biq);
        Map<String, String> keys = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            keys.put(ids[i], records.get(i).string(PEDIA_KEY, 32).trim());
        }
        return keys;
    }

    /** Постройки, с которыми город записан в сценарии: число и столько же номеров, начиная с {@code listOffset}. */
    static void place(World world, int city, BiqFile.Record record, int listOffset) {
        for (int i = 0; i < record.int32(listOffset); i++) {
            int building = record.int32(listOffset + 4 + 4 * i);
            if (building >= 0 && building < world.buildings().size()) {
                world.addBuilding(city, building);
            }
        }
        // Город с дворцом — столица, что бы ни говорил его собственный флаг.
        if (!world.isCapital(city) && BuildingRules.hasTag(world, city, BuildingDef.TAG_CAPITAL)) {
            BuildingRules.makeCapital(world, city);
        }
    }

    private static void tag(Set<String> tags, int flags, int bit, String tag) {
        if ((flags & bit) != 0) {
            tags.add(tag);
        }
    }

    /**
     * Сколько частей каждого вида нужно кораблю — по номеру части: в RULE после 96 байт число видов, за ним по
     * числу на вид (в стандартных правилах — десять видов по одной). Без секции RULE корабля нет.
     */
    private static int[] spaceshipParts(BiqFile biq) {
        if (!biq.hasSection("RULE") || biq.section("RULE").isEmpty()) {
            return new int[0];
        }
        BiqFile.Record rule = biq.section("RULE").get(0);
        int[] counts = new int[Math.max(0, rule.int32(96))];
        for (int i = 0; i < counts.length; i++) {
            counts[i] = rule.int32(100 + 4 * i);
        }
        return counts;
    }

    private static void flat(List<Modifier> modifiers, Stat stat, int flat) {
        if (flat != 0) {
            modifiers.add(new Modifier(stat, null, 0, flat));
        }
    }

    private static void percent(List<Modifier> modifiers, Stat stat, int percent) {
        if (percent != 0) {
            modifiers.add(new Modifier(stat, null, percent));
        }
    }

    private static String id(String[] ids, int index) {
        return index >= 0 && index < ids.length ? ids[index] : null;
    }
}
