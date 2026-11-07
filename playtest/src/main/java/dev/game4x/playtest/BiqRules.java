package dev.game4x.playtest;

import dev.game4x.civ3.BiqFile;
import dev.game4x.civ3.Civ3Buildings;
import dev.game4x.civ3.Civ3Scenario;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.world.World;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Правила партии из {@code biq/conquests.biq} — единственный источник игровых данных плейтеста. Файла нет, он
 * не тот (контрольная сумма) или в нём нет нужной секции — исключение, а не запасные данные. Всё, что плейтест
 * называет по имени (цивилизации, юниты, технологии, постройки), ищется здесь; чего в файле нет, того нет и в
 * партии: {@link UnknownName} перечисляет, что есть. {@link #verify(World)} проверяет, что мир собран из этих
 * же объектов.
 */
public final class BiqRules {

    /** Путь к файлу правил от корня репозитория. */
    public static final String FILE = "biq/conquests.biq";
    /** SHA-256 файла стандартных правил Conquests: другой файл правилами плейтеста не считается. */
    public static final String SHA256 = "1bd610ab1420217f7d64a9214b60c0bc7686e4781a0d6e66590171535495609c";
    /** Секции, без которых правила неполны: юниты, цивилизации, технологии, постройки, формы правления... */
    private static final String[] REQUIRED = {"PRTO", "RACE", "TECH", "BLDG", "GOVT", "TERR", "GOOD", "RULE"};

    /** В файле нет того, что назвал плейтест. */
    public static final class UnknownName extends IllegalArgumentException {
        UnknownName(String kind, String name, List<String> known) {
            super("No " + kind + " \"" + name + "\" in " + FILE + ". It has: " + String.join(", ", known));
        }
    }

    private final Path file;
    private final String sha256;
    private final Map<String, Integer> sections = new LinkedHashMap<>();
    private final List<TerrainDef> terrains;
    private final List<ResourceDef> resources;
    private final List<UnitDef> units;
    private final List<TechDef> techs;
    /** Все цивилизации файла; нулевая — варвары, игрокам она не достаётся. */
    private final List<CivDef> civs;
    private final List<BuildingDef> buildings;
    private final GameRules rules;
    private final BiqFile biq;

    private BiqRules(Path file, byte[] bytes) {
        this.file = file;
        this.sha256 = sha256(bytes);
        if (!sha256.equals(SHA256)) {
            throw new IllegalStateException(file + " is not the stock Conquests rules file: SHA-256 " + sha256
                    + ", expected " + SHA256);
        }
        BiqFile biq = BiqFile.parse(bytes);
        this.biq = biq;
        for (String name : biq.sectionNames()) {
            sections.put(name, biq.section(name).size());
        }
        for (String name : REQUIRED) {
            if (biq.section(name).isEmpty()) {
                throw new IllegalStateException(file + " has no " + name + " section: " + sections);
            }
        }
        this.terrains = Civ3Scenario.terrainTypes(biq);
        this.resources = Civ3Scenario.resourceTypes(biq);
        this.units = Civ3Scenario.unitTypes(biq);
        this.techs = Civ3Scenario.techs(biq);
        this.civs = Civ3Scenario.civs(biq);
        this.buildings = Civ3Buildings.defs(biq);
        this.rules = Civ3Scenario.gameRules(biq);
        require("terrain types", terrains.size());
        require("resources", resources.size());
        require("unit types", units.size());
        require("techs", techs.size());
        require("civilizations besides barbarians", civs.size() - 1);
        require("buildings", buildings.size());
    }

    /** Стандартные правила Conquests из репозитория; каталог ищется вверх от рабочего. */
    public static BiqRules conquests() {
        Path dir = Path.of("").toAbsolutePath();
        for (Path at = dir; at != null; at = at.getParent()) {
            Path file = at.resolve(FILE);
            if (Files.isRegularFile(file)) {
                try {
                    return new BiqRules(file, Files.readAllBytes(file));
                } catch (IOException e) {
                    throw new IllegalStateException("Cannot read " + file, e);
                }
            }
        }
        throw new IllegalStateException(FILE + " not found in " + dir + " or above: playtests run only on it");
    }

    private void require(String what, int count) {
        if (count <= 0) {
            throw new IllegalStateException(file + " gave no " + what);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Path file() {
        return file;
    }

    public String sha256() {
        return sha256;
    }

    /** Число записей в каждой секции файла. */
    public Map<String, Integer> sections() {
        return sections;
    }

    public List<TerrainDef> terrains() {
        return terrains;
    }

    public List<ResourceDef> resources() {
        return resources;
    }

    public List<UnitDef> units() {
        return units;
    }

    public List<TechDef> techs() {
        return techs;
    }

    public List<BuildingDef> buildings() {
        return buildings;
    }

    public GameRules rules() {
        return rules;
    }

    /** Оптимальное число городов (OCN) карты такого размера: из записи размеров мира файла, а без записи — оценка. */
    public int optimalCities(int width, int height) {
        return Civ3Scenario.optimalCities(biq, width, height);
    }

    /** Размеры мира файла (WSIZ): Tiny … Huge в стандартных правилах. */
    public List<Civ3Scenario.WorldSize> worldSizes() {
        return Civ3Scenario.worldSizes(biq);
    }

    /** Стартовые юниты файла (RULE): общие для всех и разведчик экспансионистов. */
    public Civ3Scenario.StartUnits startUnits() {
        return Civ3Scenario.startUnits(biq);
    }

    /** Цивилизации, которые достаются игрокам (без варваров). */
    public List<CivDef> playableCivs() {
        return civs.subList(1, civs.size());
    }

    /** Цивилизация по id или названию («rome», «Rome»). */
    public CivDef civ(String name) {
        for (CivDef civ : playableCivs()) {
            if (same(civ.id(), name) || same(civ.name(), name)) {
                return civ;
            }
        }
        throw new UnknownName("civilization", name, names(playableCivs(), CivDef::id));
    }

    /** Тип юнита по id («legionary», «Legionary»). */
    public UnitDef unit(String name) {
        return units.get(unitIndex(name));
    }

    /** Номер типа юнита в списке правил — им мир называет типы. */
    public int unitIndex(String name) {
        for (int type = 0; type < units.size(); type++) {
            if (same(units.get(type).id(), name)) {
                return type;
            }
        }
        throw new UnknownName("unit type", name, names(units, UnitDef::id));
    }

    public TechDef tech(String name) {
        for (TechDef tech : techs) {
            if (same(tech.id(), name) || same(tech.name(), name)) {
                return tech;
            }
        }
        throw new UnknownName("tech", name, names(techs, TechDef::id));
    }

    public BuildingDef building(String name) {
        for (BuildingDef building : buildings) {
            if (same(building.id(), name)) {
                return building;
            }
        }
        throw new UnknownName("building", name, names(buildings, BuildingDef::id));
    }

    /** Типы юнитов, положенные только части цивилизаций, среди них — {@code civ}: её уникальные юниты. */
    public List<UnitDef> uniqueUnits(CivDef civ) {
        List<UnitDef> unique = new ArrayList<>();
        for (UnitDef unit : units) {
            if (unit.civs().contains(civ.id()) && unit.civs().size() < playableCivs().size() / 2) {
                unique.add(unit);
            }
        }
        return unique;
    }

    /**
     * Мир собран из данных файла: списки типов юнитов, технологий и построек — те же объекты, цивилизация
     * каждого игрока — одна из цивилизаций файла, числа правил — из файла, кроме названных в {@code allowed}
     * (правила, которые подменила спека: они и записаны в отчёте).
     *
     * @throws IllegalStateException если что-то в мире взято не отсюда
     */
    public void verify(World world, GameRules allowed) {
        if (!world.unitTypes().equals(units)) {
            throw new IllegalStateException("World unit types are not the ones from " + FILE);
        }
        if (!world.techs().equals(techs)) {
            throw new IllegalStateException("World techs are not the ones from " + FILE);
        }
        if (!world.buildings().equals(buildings)) {
            throw new IllegalStateException("World buildings are not the ones from " + FILE);
        }
        if (!world.rules().equals(allowed)) {
            throw new IllegalStateException("World rules are not the ones derived from " + FILE);
        }
        for (int player = 0; player < world.playerCount(); player++) {
            CivDef civ = world.playerCiv(player);
            boolean found = false;
            for (CivDef known : playableCivs()) {
                found |= known == civ;
            }
            if (!found) {
                throw new IllegalStateException("Player " + player + " civilization "
                        + (civ == null ? "null" : civ.id()) + " is not from " + FILE);
            }
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitDef(unit) != units.get(world.unitTypeIndex(unit))) {
                throw new IllegalStateException("Unit " + unit + " type is not from " + FILE);
            }
        }
        if (!world.map().terrainTypes().equals(terrains) || !world.map().resourceTypes().equals(resources)) {
            throw new IllegalStateException("Map terrain or resource types are not the ones from " + FILE);
        }
    }

    /** Сравнение имён без регистра, пробелов и знаков: «Iron Working» = «iron_working». */
    private static boolean same(String known, String asked) {
        return known != null && asked != null && plain(known).equals(plain(asked));
    }

    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
    }

    private static <T> List<String> names(List<T> list, Function<T, String> name) {
        List<String> names = new ArrayList<>();
        for (T each : list) {
            names.add(name.apply(each));
        }
        return names;
    }
}
