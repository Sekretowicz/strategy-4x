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
import dev.game4x.core.mechanics.CityRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.EspionageRules;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BombardRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.mechanics.WorkRules;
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
 * Знание о картинке и тексте, не нужное правилам: значки, цвета, ключи цивилопедии, слова и номера цивилизаций, места рамок технологий.
 */
public final class Civ3Meta {

    private Civ3Meta() {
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
     * Где рамка каждой технологии стоит на экране научного советника (1024×768): левый верхний
     * угол. Это знание о картинке, поэтому в {@code core} оно не попадает.
     */
    public static Map<String, int[]> techPositions(java.nio.file.Path biqFile) {
        return techPositions(BiqFile.read(biqFile));
    }

    public static Map<String, int[]> techPositions(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("TECH");
        String[] ids = Civ3Rules.ids(records, 0, 32, "tech_");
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
        String[] ids = Civ3Rules.ids(records, 0, 32, "tech_");
        Map<String, String> keys = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            keys.put(ids[i], records.get(i).string(32, 32).trim());
        }
        return keys;
    }

    /** Ключ записи цивилопедии каждого типа юнита: по нему клиент находит его картинку в {@code PediaIcons.txt}. */
    public static Map<String, String> unitPediaKeys(BiqFile biq) {
        List<BiqFile.Record> types = biq.section("PRTO");
        String[] ids = Civ3Rules.ids(types, 4, 32, "unit_");
        Map<String, String> keys = new TreeMap<>();
        for (int i = 0; i < types.size(); i++) {
            if (Civ3Rules.original(types, i) == i) {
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
        String[] techIds = Civ3Rules.ids(biq.section("TECH"), 0, 32, "tech_");
        Map<String, List<String>> result = new TreeMap<>();
        for (BiqFile.Record building : biq.section("BLDG")) {
            int tech = building.int32(216);
            if (tech >= 0 && tech < techIds.length) {
                result.computeIfAbsent(techIds[tech], id -> new ArrayList<>()).add(building.string(96, 32).trim());
            }
        }
        return result;
    }

    /** Номер цвета каждой цивилизации: по нему клиент берёт палитру {@code Art/Units/Palettes/ntpNN.pcx}. */
    public static Map<String, Integer> civColors(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, Civ3Rules.RACE_NAME, 40, "civ_", biq);
        Map<String, Integer> colors = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            colors.put(ids[i], records.get(i).int32(Civ3Rules.raceNumbers(biq, records.get(i)) + 28));
        }
        return colors;
    }

    /** Культурная группа каждой цивилизации: по ней клиент берёт листы городов и столбец лиц жителей. */
    public static Map<String, Integer> civCultures(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, Civ3Rules.RACE_NAME, 40, "civ_", biq);
        Map<String, Integer> cultures = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            cultures.put(ids[i], records.get(i).int32(Civ3Rules.raceNumbers(biq, records.get(i))));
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
        String[] ids = ids(records, Civ3Rules.RACE_NAME, 40, "civ_", biq);
        Map<String, String[]> words = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            int text = Civ3Rules.raceText(records.get(i));
            words.put(ids[i], new String[] {records.get(i).string(text + Civ3Rules.RACE_NAME + 40, 40).trim(),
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
        String[] ids = ids(records, Civ3Rules.RACE_NAME, 40, "civ_", biq);
        Map<String, String> keys = new TreeMap<>();
        for (int i = 0; i < records.size(); i++) {
            keys.put(ids[i], records.get(i).string(Civ3Rules.raceText(records.get(i)) + 56, 32).trim());
        }
        return keys;
    }

    /**
     * Номер записи RACE каждой цивилизации: по нему клиент берёт её блок реплик в {@code Text/diplomacy.txt}.
     */
    public static Map<String, Integer> civNumbers(BiqFile biq) {
        List<BiqFile.Record> records = biq.section("RACE");
        String[] ids = ids(records, Civ3Rules.RACE_NAME, 40, "civ_", biq);
        Map<String, Integer> numbers = new TreeMap<>();
        for (int i = 0; i < ids.length; i++) {
            numbers.put(ids[i], i);
        }
        return numbers;
    }

    /** id цивилизаций: как {@code Civ3Rules.ids}, но имя лежит по смещению от блока строк записи. */
    static String[] ids(List<BiqFile.Record> races, int nameOffset, int nameLength, String prefix, BiqFile biq) {
        String[] ids = new String[races.size()];
        Set<String> used = new TreeSet<>();
        for (int r = 0; r < ids.length; r++) {
            String id = races.get(r).string(Civ3Rules.raceText(races.get(r)) + nameOffset, nameLength).trim()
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
        String[] ids = Civ3Rules.ids(types, 4, 32, "unit_");
        Set<String> ranged = new TreeSet<>();
        for (int i = 0; i < types.size(); i++) {
            if ((types.get(i).u8(135) & 0x02) != 0 && Civ3Rules.original(types, i) == i) {
                ranged.add(ids[i]);
            }
        }
        return ranged;
    }

    /** Номер картинки типа юнита в листе {@code units_32.pcx} по id типа. */
    public static Map<String, Integer> unitIcons(BiqFile biq) {
        List<BiqFile.Record> types = biq.section("PRTO");
        String[] ids = Civ3Rules.ids(types, 4, 32, "unit_");
        Map<String, Integer> icons = new TreeMap<>();
        for (int i = 0; i < types.size(); i++) {
            if (Civ3Rules.original(types, i) == i) {
                icons.put(ids[i], types.get(i).int32(88));
            }
        }
        return icons;
    }

    /** Номер картинки ресурса в листе {@code resources.pcx} по id ресурса. */
    public static Map<String, Integer> resourceIcons(BiqFile biq) {
        List<BiqFile.Record> goods = biq.section("GOOD");
        String[] ids = Civ3Rules.ids(goods, 0, 24, "resource_");
        Map<String, Integer> icons = new TreeMap<>();
        for (int r = 0; r < goods.size(); r++) {
            icons.put(ids[r], goods.get(r).int32(68));
        }
        return icons;
    }

}
