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
    public WorldMap map() {
        return world.map();
    }

    public static Civ3Scenario load(Path biqFile) {
        return Civ3WorldBuilder.load(biqFile);
    }

    public static Civ3Scenario from(BiqFile biq) {
        return Civ3WorldBuilder.from(biq);
    }
}
