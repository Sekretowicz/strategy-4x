package dev.game4x.core.rules;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

/**
 * Постройки городов по правилам Civ3: что город может построить и что построенное ему даёт.
 * Сами щиты копит и тратит {@link CityRules}; здесь — проверки, суммы эффектов и то, что
 * происходит с постройками, когда город достроил одну из них или сменил владельца.
 *
 * <p>Проверки и суммы — чистые функции от состояния мира. Мир меняют {@link #setConstruction},
 * {@link #complete}, {@link #makeCapital} и {@link #captured}; вызывать их можно лишь последовательно.
 */
public final class BuildingRules {

    /** Почему город не может строить постройку; {@link #OK} — может. */
    public enum Construct {
        OK,
        /** Такого города нет. */
        NO_CITY,
        /** Такой постройки нет. */
        UNKNOWN_BUILDING,
        /** Эту постройку в городах не строят: нет метки {@link BuildingDef#TAG_BUILDABLE} или цены. */
        NOT_BUILDABLE,
        /** В городе она уже есть. */
        ALREADY_BUILT,
        /** Чудо уже построено: великое — кем-то в мире, малое — этим игроком. */
        WONDER_BUILT,
        /** Это чудо (великое или малое) уже строит другой город того же владельца: держава строит его в одном. */
        WONDER_IN_PROGRESS,
        /** Владелец города не знает нужной технологии. */
        NO_TECH,
        /** Владелец знает технологию, после которой постройку уже не начинают. */
        OBSOLETE,
        /** Нет постройки, которая нужна раньше этой (или их мало у игрока). */
        NEEDS_BUILDING,
        /** Строится только в городе у воды. */
        NEEDS_COAST,
        /** Строится только в городе у реки. */
        NEEDS_RIVER,
        /** Строится только в городе у реки или у воды. */
        NEEDS_WATER,
        /** В округе города нет нужного ресурса. */
        NEEDS_RESOURCE,
        /**
         * Второй дворец ({@link BuildingDef#TAG_SECOND_PALACE}) временно не строится нигде: он нужен против
         * коррупции, а её в ядре нет. Вернуть вместе с механикой коррупции.
         */
        DISABLED
    }

    private BuildingRules() {
    }

    // ---- Что можно строить

    /** Может ли город строить постройку. */
    public static Construct canConstruct(World world, int city, int building) {
        if (city < 0 || city >= world.cityCount()) {
            return Construct.NO_CITY;
        }
        if (building < 0 || building >= world.buildings().size()) {
            return Construct.UNKNOWN_BUILDING;
        }
        BuildingDef def = world.buildings().get(building);
        // У «богатства» цены нет: оно не достраивается, а переводит щиты в казну.
        if (def.cost() <= 0 && shieldsPerGold(world, building) == 0 || !def.tags().contains(BuildingDef.TAG_BUILDABLE)) {
            return Construct.NOT_BUILDABLE;
        }
        if (world.hasBuilding(city, building)) {
            return Construct.ALREADY_BUILT;
        }
        int owner = world.cityOwner(city);
        if (def.kind() != BuildingDef.Kind.IMPROVEMENT) {
            for (int other = 0; other < world.cityCount(); other++) {
                if (world.hasBuilding(other, building)
                        && (def.kind() == BuildingDef.Kind.WONDER || world.cityOwner(other) == owner)) {
                    return Construct.WONDER_BUILT;
                }
            }
            // Чудо держава строит в одном городе: второй город за то же чудо не берётся (отличие от Civ3).
            for (int other = 0; other < world.cityCount(); other++) {
                if (other != city && world.cityOwner(other) == owner && world.cityConstruction(other) == building) {
                    return Construct.WONDER_IN_PROGRESS;
                }
            }
        }
        if (def.tags().contains(BuildingDef.TAG_SECOND_PALACE)) {
            // TODO(коррупция): все чудеса с меткой второго дворца отключены, пока в ядре нет коррупции, — без неё они
            // дают только культуру, а ИИ строил их в единственном городе десятки ходов и не расселялся. Когда займёмся
            // коррупцией — включить по правилам C3C (docs/design/cities-buildings.md: не в городе с дворцом, не раньше
            // половины оптимального числа городов).
            return Construct.DISABLED;
        }
        int tech = world.buildingTech(building);
        if (tech != World.NONE && !world.knows(owner, tech)) {
            return Construct.NO_TECH;
        }
        int obsolete = world.buildingObsoleteTech(building);
        if (obsolete != World.NONE && world.knows(owner, obsolete)) {
            return Construct.OBSOLETE;
        }
        int required = world.buildingRequired(building);
        if (required != World.NONE) {
            // Одна — в этом же городе; больше — столько городов игрока должны её иметь.
            int have = 0;
            for (int other = 0; def.requiredCount() > 1 && other < world.cityCount(); other++) {
                have += world.cityOwner(other) == owner && world.hasBuilding(other, required) ? 1 : 0;
            }
            if (def.requiredCount() > 1 ? have < def.requiredCount() : !world.hasBuilding(city, required)) {
                return Construct.NEEDS_BUILDING;
            }
        }
        int tile = world.cityTile(city);
        boolean river = world.map().rivers().borders(tile);
        if (def.tags().contains(BuildingDef.TAG_COASTAL) && !atWater(world, tile)) {
            return Construct.NEEDS_COAST;
        }
        if (def.tags().contains(BuildingDef.TAG_RIVER) && !river) {
            return Construct.NEEDS_RIVER;
        }
        if (def.tags().contains(BuildingDef.TAG_NEAR_WATER) && !river && !atWater(world, tile)) {
            return Construct.NEEDS_WATER;
        }
        if (def.tags().contains(BuildingDef.TAG_LOCAL_RESOURCES)) {
            for (int resource : world.buildingResources(building)) {
                if (!resourceInArea(world, city, resource)) {
                    return Construct.NEEDS_RESOURCE;
                }
            }
        }
        return Construct.OK;
    }

    /**
     * Сколько щитов постройка стоит городу: цена из определения со скидками цивилизации владельца
     * ({@link Stat#BUILDING_COST}).
     */
    public static int cost(World world, int city, int building) {
        return world.buildingCost(world.cityOwner(city), building);
    }

    static boolean atWater(World world, int tile) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next)) {
                return true;
            }
        }
        return false;
    }

    /** Лежит ли ресурс в рабочей округе города на территории его владельца. */
    private static boolean resourceInArea(World world, int city, int resource) {
        int[] area = new int[CityRules.MAX_WORK_AREA];
        int count = CityRules.workArea(world, world.cityTile(city), area);
        for (int i = 0; i < count; i++) {
            if (world.map().resourceIndex(area[i]) == resource && world.tileOwner(area[i]) == world.cityOwner(city)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Город начинает строить постройку вместо того, что строил; накопленные щиты остаются.
     *
     * @return {@code false}, если строить её нельзя (почему — {@link #canConstruct}); тогда ничего не меняется
     */
    public static boolean setConstruction(World world, int city, int building) {
        if (canConstruct(world, city, building) != Construct.OK) {
            return false;
        }
        world.setCityConstruction(city, building);
        return true;
    }

    // ---- Что постройки дают городу

    /** Сумма процентов, которые постройки города дают параметру. */
    public static int percent(World world, int city, Stat stat) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.hasBuilding(city, building)) {
                sum += world.buildingPercent(building, stat);
            }
        }
        return sum;
    }

    /** Величина, увеличенная на проценты построек города; проценты сложены и приложены один раз. */
    static int boosted(World world, int city, Stat stat, int value) {
        return value * (100 + percent(world, city, stat)) / 100;
    }

    /**
     * Сколько постройки города прибавляют урожаю клетки, когда он её обрабатывает (гавань — еду
     * на воде).
     *
     * @param kind 0 — еда, 1 — щиты, 2 — торговля
     */
    public static int tileBonus(World world, int city, int tile, int kind) {
        return world.cityTileBonus(city, world.map().terrainIndex(tile), kind);
    }

    /**
     * Сколько щитов стоит золотой, если город строит эту постройку; ноль — это не «богатство»
     * ({@link Stat#WEALTH}).
     */
    public static int shieldsPerGold(World world, int building) {
        for (Modifier modifier : world.buildings().get(building).modifiers()) {
            if (modifier.stat() == Stat.WEALTH && modifier.flat() > 0) {
                return modifier.flat();
            }
        }
        return 0;
    }

    /**
     * Сколько культуры за ход дают городу его постройки. Великое чудо, как в Civ3, даёт культуру только
     * тому, кто его построил: в захваченном городе оно стоит и действует, но культуры завоевателю не
     * приносит, а отвоевавшему город строителю — снова приносит.
     */
    public static int cultureGain(World world, int city) {
        int sum = 0;
        int owner = world.cityOwner(city);
        for (int building = 0; building < world.buildings().size(); building++) {
            if (!world.hasBuilding(city, building)) {
                continue;
            }
            BuildingDef def = world.buildings().get(building);
            if (def.kind() != BuildingDef.Kind.WONDER || world.wonderBuilder(building) == owner) {
                sum += def.culture();
            }
        }
        return sum;
    }

    /** Сколько золота за ход владелец платит за содержание построек города. */
    public static int maintenance(World world, int city) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            sum += world.hasBuilding(city, building) ? world.buildings().get(building).maintenance() : 0;
        }
        return sum;
    }

    /** Есть ли в городе постройка с такой меткой. */
    public static boolean hasTag(World world, int city, String tag) {
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.hasBuilding(city, building) && world.buildings().get(building).tags().contains(tag)) {
                return true;
            }
        }
        return false;
    }

    /**
     * До какого размера город может вырасти, как в Civ3: посёлку нужен акведук (или пресная вода —
     * река либо озеро рядом), чтобы стать городом, городу — больница, чтобы стать мегаполисом.
     * В правилах без построек рост ничем не ограничен.
     */
    public static int maxPopulation(World world, int city) {
        GameRules rules = world.rules();
        if (world.buildings().isEmpty()) {
            return Short.MAX_VALUE;
        }
        if (!hasTag(world, city, BuildingDef.TAG_SIZE_CITY) && !atFreshWater(world, world.cityTile(city))) {
            return rules.townMaxSize();
        }
        return hasTag(world, city, BuildingDef.TAG_SIZE_METROPOLIS) ? Short.MAX_VALUE : rules.cityMaxSize();
    }

    private static boolean atFreshWater(World world, int tile) {
        if (world.map().rivers().borders(tile)) {
            return true;
        }
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.freshWater(next)) {
                return true;
            }
        }
        return false;
    }

    /**
     * С каким уровнем опыта юнит такого типа выходит из города: казармы (гавань, аэропорт) дают
     * уровень выше начального.
     */
    public static int unitLevel(World world, int city, int unitType) {
        GameRules rules = world.rules();
        UnitDef def = world.unitTypes().get(unitType);
        String tag = def.tags().contains(UnitRules.TAG_SEA) ? BuildingDef.TAG_VETERAN_SEA
                : def.tags().contains(UnitRules.TAG_AIR) ? BuildingDef.TAG_VETERAN_AIR : BuildingDef.TAG_VETERAN_LAND;
        boolean fights = def.attack() > 0 || def.defense() > 0;
        return fights && rules.startExperience() + 1 < rules.experience().size() && hasTag(world, city, tag)
                ? rules.startExperience() + 1 : rules.startExperience();
    }

    // ---- Изменение мира

    /**
     * Город достроил постройку. Дворец делает город столицей и исчезает из прежней; электростанция
     * сносит ту, что стояла до неё.
     */
    public static void complete(World world, int city, int building) {
        if (world.buildings().get(building).tags().contains(BuildingDef.TAG_CAPITAL)) {
            makeCapital(world, city);
        }
        if (world.buildings().get(building).tags().contains(BuildingDef.TAG_EXCLUSIVE)) {
            removeTagged(world, city, BuildingDef.TAG_EXCLUSIVE);
        }
        world.addBuilding(city, building);
    }

    /**
     * Город становится столицей своего владельца: прежняя столица перестаёт ею быть и теряет
     * дворец, а этот город его получает (если дворец в правилах есть).
     */
    public static void makeCapital(World world, int city) {
        int owner = world.cityOwner(city);
        for (int other = 0; other < world.cityCount(); other++) {
            if (world.cityOwner(other) == owner && other != city) {
                world.setCapital(other, false);
                removeTagged(world, other, BuildingDef.TAG_CAPITAL);
            }
        }
        world.setCapital(city, true);
        if (!hasTag(world, city, BuildingDef.TAG_CAPITAL)) {
            for (int building = 0; building < world.buildings().size(); building++) {
                if (world.buildings().get(building).tags().contains(BuildingDef.TAG_CAPITAL)) {
                    world.addBuilding(city, building);
                    break;
                }
            }
        }
    }

    /**
     * Город захвачен. Как в Civ3, новому владельцу не достаются дворец, малые чудеса и постройки,
     * дающие культуру; великие чудеса и всё остальное остаются.
     */
    public static void captured(World world, int city) {
        for (int building = 0; building < world.buildings().size(); building++) {
            BuildingDef def = world.buildings().get(building);
            boolean lost = def.tags().contains(BuildingDef.TAG_CAPITAL) || def.kind() == BuildingDef.Kind.SMALL_WONDER
                    || def.kind() == BuildingDef.Kind.IMPROVEMENT && def.culture() > 0;
            if (lost) {
                world.removeBuilding(city, building);
            }
        }
    }

    private static void removeTagged(World world, int city, String tag) {
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.hasBuilding(city, building) && world.buildings().get(building).tags().contains(tag)) {
                world.removeBuilding(city, building);
            }
        }
    }
}
