package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

/**
 * Постройки городов по правилам Civ3: что город может построить и что построенное ему даёт.
 * Сами щиты копит и тратит {@link CityProduction}; здесь — проверки, суммы эффектов и то, что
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
        /** Часть корабля: в партии нет космической гонки ({@code VictoryParams.Mode.SPACE_RACE}). */
        NO_SPACE_RACE,
        /** Часть корабля: у владельца нет космической программы ({@link BuildingDef#TAG_SPACE_PROGRAM}). */
        NEEDS_SPACE_PROGRAM,
        /** Часть корабля: таких у владельца уже столько, сколько нужно кораблю (с теми, что строятся). */
        PART_DONE,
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
        if (city < 0 || city >= world.cities().count()) {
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
        if (world.cities().hasBuilding(city, building)) {
            return Construct.ALREADY_BUILT;
        }
        int owner = world.cities().owner(city);
        int parts = world.buildingFlat(building, Stat.SPACESHIP);
        if (parts > 0) {
            if (!world.rules().victory().has(VictoryParams.Mode.SPACE_RACE)) {
                return Construct.NO_SPACE_RACE;
            }
            if (!spaceProgram(world, owner)) {
                return Construct.NEEDS_SPACE_PROGRAM;
            }
            int have = 0;
            for (int other = 0; other < world.cities().count(); other++) {
                have += other != city && world.cities().owner(other) == owner && (world.cities().hasBuilding(other, building)
                        || world.cities().construction(other) == building) ? 1 : 0;
            }
            if (have >= parts) {
                return Construct.PART_DONE;
            }
        }
        if (def.kind() != BuildingDef.Kind.IMPROVEMENT) {
            for (int other = 0; other < world.cities().count(); other++) {
                if (world.cities().hasBuilding(other, building)
                        && (def.kind() == BuildingDef.Kind.WONDER || world.cities().owner(other) == owner)) {
                    return Construct.WONDER_BUILT;
                }
            }
            // Чудо держава строит в одном городе: второй город за то же чудо не берётся (отличие от Civ3).
            for (int other = 0; other < world.cities().count(); other++) {
                if (other != city && world.cities().owner(other) == owner && world.cities().construction(other) == building) {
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
        if (tech != World.NONE && !world.players().knows(owner, tech)) {
            return Construct.NO_TECH;
        }
        int obsolete = world.buildingObsoleteTech(building);
        if (obsolete != World.NONE && world.players().knows(owner, obsolete)) {
            return Construct.OBSOLETE;
        }
        int required = world.buildingRequired(building);
        if (required != World.NONE) {
            // Одна — в этом же городе; больше — столько городов игрока должны её иметь.
            int have = 0;
            for (int other = 0; def.requiredCount() > 1 && other < world.cities().count(); other++) {
                have += world.cities().owner(other) == owner && world.cities().hasBuilding(other, required) ? 1 : 0;
            }
            if (def.requiredCount() > 1 ? have < def.requiredCount() : !world.cities().hasBuilding(city, required)) {
                return Construct.NEEDS_BUILDING;
            }
        }
        int tile = world.cities().tile(city);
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
        return world.buildingCost(world.cities().owner(city), building);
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
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        for (int i = 0; i < count; i++) {
            if (world.map().resourceIndex(area[i]) == resource && world.tileOwner(area[i]) == world.cities().owner(city)) {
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
        world.cities().setConstruction(city, building);
        return true;
    }

    // ---- Что постройки дают городу

    /** Сумма процентов, которые действующие в городе постройки ({@link #acts}) дают параметру. */
    public static int percent(World world, int city, Stat stat) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.buildingPercent(building, stat) != 0 && acts(world, city, building)) {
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
     * на воде); чудо вроде Колосса прибавляет торговлю клетке, которая её и так даёт.
     *
     * @param kind 0 — еда, 1 — щиты, 2 — торговля
     */
    public static int tileBonus(World world, int city, int tile, int kind) {
        int terrain = world.map().terrainIndex(tile);
        int[] bonuses = world.tileBonusBuildings();
        int sum = 0;
        for (int n = 0; n < bonuses.length; n++) {
            int bonus = world.tileBonusOf(n, terrain, kind);
            sum += bonus != 0 && acts(world, city, bonuses[n]) ? bonus : 0;
        }
        if (kind == 2 && CityYield.commerce(world, tile) > 0) {
            for (int building = 0; building < world.buildings().size(); building++) {
                int flat = world.buildingFlat(building, Stat.TRADE_TILE_COMMERCE);
                sum += flat != 0 && acts(world, city, building) ? flat : 0;
            }
        }
        return sum;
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
        int owner = world.cities().owner(city);
        for (int building = 0; building < world.buildings().size(); building++) {
            if (!world.cities().hasBuilding(city, building)) {
                continue;
            }
            BuildingDef def = world.buildings().get(building);
            if (def.kind() != BuildingDef.Kind.WONDER || world.wonderBuilder(building) == owner) {
                sum += def.culture();
            }
        }
        return sum;
    }

    /**
     * Сколько золота за ход владелец платит за содержание построек города. Постройку, которую дало чудо, он не
     * содержит; торговые не содержит, если у него есть чудо с {@link BuildingDef#TAG_PAYS_COMMERCIAL_UPKEEP}; при
     * форме правления без содержания построек (анархия, {@code GovernmentDef.buildingUpkeep}) не платит ничего.
     */
    public static int maintenance(World world, int city) {
        int owner = world.cities().owner(city);
        GovernmentDef government = owner < world.playerCount() ? GovernmentRules.of(world, owner) : null;
        if (government != null && !government.buildingUpkeep()) {
            return 0;
        }
        int sum = 0;
        int commercialFree = -1;
        for (int building = 0; building < world.buildings().size(); building++) {
            BuildingDef def = world.buildings().get(building);
            if (!world.cities().hasBuilding(city, building) || def.maintenance() == 0) {
                continue;
            }
            if (def.tags().contains(BuildingDef.TAG_COMMERCIAL) && commercialFree < 0) {
                commercialFree = empireHas(world, world.cities().owner(city), BuildingDef.TAG_PAYS_COMMERCIAL_UPKEEP) ? 1 : 0;
            }
            sum += commercialFree == 1 && def.tags().contains(BuildingDef.TAG_COMMERCIAL) ? 0 : def.maintenance();
        }
        return sum;
    }

    /** Действует ли в городе постройка с такой меткой ({@link #acts}). */
    public static boolean hasTag(World world, int city, String tag) {
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.buildings().get(building).tags().contains(tag) && acts(world, city, building)) {
                return true;
            }
        }
        return false;
    }

    // ---- Чудеса

    /**
     * Действует ли постройка в городе: она в нём стоит (чудо — пока владелец не знает технологии, после которой оно
     * устарело), либо её городу даёт чудо владельца ({@link Stat#GRANTS}, {@link Stat#GRANTS_CONTINENT}: пирамиды —
     * амбар, Великая стена — стены). Как в Civ3, устаревшее чудо культуру даёт, а прочего — нет.
     */
    public static boolean acts(World world, int city, int building) {
        int owner = world.cities().owner(city);
        if (world.cities().hasBuilding(city, building)) {
            return !expired(world, owner, building);
        }
        int[] granters = world.buildingGrantedBy(building);
        for (int i = 0; i < granters.length; i += 2) {
            int home = cityWith(world, owner, granters[i]);
            if (home != World.NONE && (granters[i + 1] == 0
                    || world.continentOf(world.cities().tile(home)) == world.continentOf(world.cities().tile(city)))) {
                return true;
            }
        }
        return false;
    }

    /** Устарело ли чудо для игрока: он знает технологию, после которой чудо не действует. Обычные постройки не устаревают. */
    public static boolean expired(World world, int player, int building) {
        int obsolete = world.buildingObsoleteTech(building);
        return obsolete != World.NONE && world.buildings().get(building).kind() != BuildingDef.Kind.IMPROVEMENT
                && player < world.playerCount() && world.players().knows(player, obsolete);
    }

    /** Город игрока, где стоит и действует (не устарела) постройка, или {@link World#NONE}. */
    public static int cityWith(World world, int player, int building) {
        if (expired(world, player, building)) {
            return World.NONE;
        }
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && world.cities().hasBuilding(city, building)) {
                return city;
            }
        }
        return World.NONE;
    }

    /** Есть ли у игрока действующая постройка с такой меткой: чудеса, что действуют на всю державу. */
    public static boolean empireHas(World world, int player, String tag) {
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.buildings().get(building).tags().contains(tag) && cityWith(world, player, building) != World.NONE) {
                return true;
            }
        }
        return false;
    }

    /** Сумма плоских прибавок параметру от действующих построек игрока, по одной каждого вида (чудеса на всю державу). */
    public static int empireFlat(World world, int player, Stat stat) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            int flat = world.buildingFlat(building, stat);
            sum += flat != 0 && cityWith(world, player, building) != World.NONE ? flat : 0;
        }
        return sum;
    }

    /** Сумма процентов параметру от действующих построек игрока, по одной каждого вида (чудеса на всю державу). */
    public static int empirePercent(World world, int player, Stat stat) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            int percent = world.buildingPercent(building, stat);
            sum += percent != 0 && cityWith(world, player, building) != World.NONE ? percent : 0;
        }
        return sum;
    }

    // ---- Космический корабль

    /**
     * Открыты ли игроку части корабля: у него есть малое чудо с {@link BuildingDef#TAG_SPACE_PROGRAM}, либо великое
     * чудо с ней построил кто угодно (так в Civ3 без дополнений: Apollo Program — великое чудо и открывает части всем).
     */
    public static boolean spaceProgram(World world, int player) {
        for (int building = 0; building < world.buildings().size(); building++) {
            BuildingDef def = world.buildings().get(building);
            if (!def.tags().contains(BuildingDef.TAG_SPACE_PROGRAM)) {
                continue;
            }
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().hasBuilding(city, building)
                        && (def.kind() == BuildingDef.Kind.WONDER || world.cities().owner(city) == player)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Сколько частей корабля нужно всего: сумма {@link Stat#SPACESHIP} по видам; ноль — корабля в правилах нет. */
    public static int spaceshipNeeded(World world) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            sum += world.buildingFlat(building, Stat.SPACESHIP);
        }
        return sum;
    }

    /** Сколько частей корабля у игрока: по каждому виду — городов с ней, но не больше, чем нужно кораблю. */
    public static int spaceshipBuilt(World world, int player) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            int parts = world.buildingFlat(building, Stat.SPACESHIP);
            int have = 0;
            for (int city = 0; parts > 0 && city < world.cities().count(); city++) {
                have += world.cities().owner(city) == player && world.cities().hasBuilding(city, building) ? 1 : 0;
            }
            sum += Math.min(parts, have);
        }
        return sum;
    }

    /**
     * Город уходит от владельца — взят, отдан или разрушен. Если в нём его собственная космическая программа (малое
     * чудо с {@link BuildingDef#TAG_SPACE_PROGRAM}), гибнет весь его корабль: части во всех его городах. Сама
     * программа уйдёт вместе с городом, и её, как всякое малое чудо, можно построить заново в другом городе. Гибель
     * корабля, в котором была хоть одна часть, записывается в журнал мира ({@link World#addSpaceshipLoss}). Звать,
     * пока город ещё у прежнего владельца.
     *
     * @param by кто взял или разрушил город, или {@link World#NONE}
     */
    public static void cityLost(World world, int city, int by) {
        int owner = world.cities().owner(city);
        boolean program = false;
        for (int building = 0; building < world.buildings().size(); building++) {
            BuildingDef def = world.buildings().get(building);
            program |= def.kind() == BuildingDef.Kind.SMALL_WONDER && def.tags().contains(BuildingDef.TAG_SPACE_PROGRAM)
                    && world.cities().hasBuilding(city, building);
        }
        if (!program) {
            return;
        }
        int lost = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.buildingFlat(building, Stat.SPACESHIP) <= 0) {
                continue;
            }
            for (int other = 0; other < world.cities().count(); other++) {
                if (world.cities().owner(other) == owner && world.cities().hasBuilding(other, building)) {
                    world.removeBuilding(other, building);
                    lost++;
                }
            }
        }
        if (lost > 0) {
            world.addSpaceshipLoss(owner, by);
        }
    }

    /** Собран ли корабль игрока: все части во всех нужных числах. */
    public static boolean spaceshipDone(World world, int player) {
        int needed = spaceshipNeeded(world);
        return needed > 0 && spaceshipBuilt(world, player) == needed;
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
        if (!hasTag(world, city, BuildingDef.TAG_SIZE_CITY) && !atFreshWater(world, world.cities().tile(city))) {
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
        int free = world.buildingFlat(building, Stat.FREE_TECHS);
        for (int i = 0; i < free; i++) {
            ResearchRules.grantCurrent(world, world.cities().owner(city));
        }
    }

    /**
     * Город становится столицей своего владельца: прежняя столица перестаёт ею быть и теряет
     * дворец, а этот город его получает (если дворец в правилах есть).
     */
    public static void makeCapital(World world, int city) {
        int owner = world.cities().owner(city);
        for (int other = 0; other < world.cities().count(); other++) {
            if (world.cities().owner(other) == owner && other != city) {
                world.cities().setCapital(other, false);
                removeTagged(world, other, BuildingDef.TAG_CAPITAL);
            }
        }
        world.cities().setCapital(city, true);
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
     * дающие культуру; великие чудеса и всё остальное остаются. Часть корабля разрушается (наше решение: что с ней
     * в Civ3, источники не сходятся).
     */
    public static void captured(World world, int city) {
        for (int building = 0; building < world.buildings().size(); building++) {
            BuildingDef def = world.buildings().get(building);
            boolean lost = def.tags().contains(BuildingDef.TAG_CAPITAL) || def.kind() == BuildingDef.Kind.SMALL_WONDER
                    || def.kind() == BuildingDef.Kind.IMPROVEMENT && def.culture() > 0
                    || world.buildingFlat(building, Stat.SPACESHIP) > 0;
            if (lost) {
                world.removeBuilding(city, building);
            }
        }
    }

    private static void removeTagged(World world, int city, String tag) {
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.cities().hasBuilding(city, building) && world.buildings().get(building).tags().contains(tag)) {
                world.removeBuilding(city, building);
            }
        }
    }
}
