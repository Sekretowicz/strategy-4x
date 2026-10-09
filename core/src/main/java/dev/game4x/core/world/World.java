package dev.game4x.core.world;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.mapgen.Regions;
import dev.game4x.core.util.Bits;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Изменяемое состояние партии поверх неизменяемой карты: города с их запасами и производством,
 * территория, постройки, юниты, игроки с казной и технологиями, лагеря варваров, номер хода.
 * Дипломатии пока нет. Варвары владеют юнитами под номером {@link #barbarianPlayer()} — следующим
 * за последним игроком.
 *
 * <p>Всё — параллельные массивы. Города нумеруются с нуля в порядке основания; данные города
 * лежат по его номеру. Данные клетки (чья территория, какой город на ней стоит и какой её
 * обрабатывает) — по номеру клетки. Юниты тоже лежат по номеру; номер погибшего юнита
 * освобождается и позже достаётся новому. Юниты одной клетки связаны в список: у клетки —
 * первый юнит, у юнита — следующий.
 *
 * <p>Менять состояние можно только через правила ({@code core.rules}) и только последовательно;
 * клиент читает его через {@code core.view.MapSnapshot}.
 */
public final class World {

    /** «Никто» в массивах клеток: ничья территория, нет города. */
    public static final int NONE = -1;
    /** Лагерь восстал: орда уже в нём и выступит в ближайший ход варваров. */
    public static final int CAMP_RISEN = -1;
    /** Тип линии варваров ещё ни разу не сверялся: отличается и от типа, и от {@link #NONE}. */
    public static final int NOT_SEEN = -2;
    /** Игроков не больше стольких: владелец хранится байтом, и ещё один номер занят варварами. */
    private static final int MAX_PLAYERS = 126;
    private static final int MAX_CITIES = Short.MAX_VALUE;

    private final WorldMap map;
    private final GameRules rules;
    private final List<UnitDef> unitTypes;
    private final int playerCount;
    private int turn = 1;

    private final List<TechDef> techs;
    /** Цивилизация игрока; {@code null} — безымянный игрок, которому доступно всё. */
    private final CivDef[] playerCiv;
    private final int[] playerGold;
    /** Доля торговли игрока, идущая в науку, в процентах. */
    private final byte[] playerScienceRate;
    /** Доля торговли игрока, идущая на развлечения, в процентах. */
    private final byte[] playerLuxuryRate;
    /** Технология, которую игрок изучает: номер в {@link #techs} или {@link #NONE}. */
    private final short[] playerResearch;
    /** Колбы, накопленные на изучаемую технологию, и сколько ходов она уже изучается. */
    private final int[] playerBeakers;
    private final short[] playerResearchTurns;
    /** Известные технологии: бит на пару (игрок, технология). */
    private final long[] playerTechs;
    /** Сколько городов игрок уже основал: по этому счёту берётся имя следующего. */
    private final short[] playerCitiesFounded;
    /** Технология, нужная типу юнита: номер в {@link #techs} или {@link #NONE}; по номеру типа. */
    private final short[] unitTypeTech;
    /** Тип, в который улучшается тип юнита: номер в {@link #unitTypes} или {@link #NONE}; по номеру типа. */
    private final short[] unitTypeUpgrade;

    /** Игрок, которому принадлежит клетка, или {@link #NONE}. */
    private final byte[] tileOwner;
    /** Город, в территорию которого входит клетка, или {@link #NONE}. */
    private final short[] tileBorderCity;
    /** Город, стоящий на клетке, или {@link #NONE}. */
    private final short[] tileCity;
    /** Город, жители которого обрабатывают клетку, или {@link #NONE}. */
    private final short[] tileWorker;
    /** Улучшения клетки: 16 бит, разбитых на поля, см. {@code Job}; ноль — улучшений нет. */
    private final short[] tileImprovements;
    /** Работа, которая идёт на клетке: номер {@code Job} плюс один; ноль — никакая. */
    private final byte[] tileJob;
    /** Сколько работы в «базовых ходах рабочего» уже вложено в работу на клетке. */
    private final short[] tileJobProgress;
    /** Пресная вода — озёра: бит на клетку; от неё и от рек можно орошать. */
    private final long[] freshWater;

    private int cityCount;
    private int[] cityTile = new int[16];
    private byte[] cityOwner = new byte[16];
    private short[] cityPopulation = new short[16];
    private String[] cityName = new String[16];
    /** Столица ли город: бит на город. */
    private long[] cityCapital = new long[1];
    /** Еда, накопленная городом на рост. */
    private int[] cityFoodStock = new int[16];
    /** Щиты, накопленные городом на то, что он строит. */
    private int[] cityShieldStock = new int[16];
    /** Что город строит: номер типа юнита в {@link #unitTypes} или {@link #NONE}. */
    private short[] cityBuild = new short[16];
    /** Культура, накопленная городом: по ней раздвигаются его границы. */
    private int[] cityCulture = new int[16];
    /** Постройка, которую город строит вместо юнита: номер в {@link #buildings} или {@link #NONE}. */
    private short[] cityConstruction = new short[16];
    /** Постройки городов: бит на пару (город, постройка). */
    private long[] cityBuildings;

    private final List<BuildingDef> buildings;
    /** По номеру постройки: нужная технология, устаревание, нужная постройка — номера или {@link #NONE}. */
    private final short[] buildingTech;
    private final short[] buildingObsolete;
    private final short[] buildingRequires;
    /** Нужные постройке ресурсы: номера в списке ресурсов карты. */
    private final int[][] buildingResources;
    /** Сумма процентов постройки по параметру: {@code [stat.ordinal() * buildings + building]}. */
    private final short[] buildingPercent;
    /** Постройки, прибавляющие урожай клеткам, и сами прибавки: {@code [(n * terrains + terrain) * 3 + kind]}. */
    /** Постройки, дающие довольные лица другим городам владельца, и по числу лиц на каждую. */
    private final int[] contentEmpireBuildings;
    private final short[] contentEmpire;
    /** По постройке: кто прибавляет её довольным лицам, парами «постройка, процент». */
    private final int[][] contentBoosters;
    /** Материк клетки: номер области суши. */
    private final Regions land;
    /** Виды роскоши в границах игрока, бит на пару (игрок, ресурс); пересчитываются, когда границы менялись. */
    private final long[] playerLuxuries;
    private final short[] playerLuxuryCount;
    private boolean luxuriesStale = true;
    private final int[] tileBonusBuildings;
    private final byte[] tileBonus;

    /** Первый юнит на клетке или {@link #NONE}. */
    private final int[] tileFirstUnit;
    /** Сколько номеров юнитов занято или было занято: данные юнитов лежат в {@code [0, unitSlots)}. */
    private int unitSlots;
    /** Тип юнита — номер в {@link #unitTypes}; {@link #NONE} — номер свободен. */
    private short[] unitType = new short[16];
    private byte[] unitOwner = new byte[16];
    private int[] unitTile = new int[16];
    private short[] unitHitPoints = new short[16];
    /** Уровень боевого опыта: номер в {@code rules.experience()}. */
    private byte[] unitLevel = new byte[16];
    /** Работа, которой занят юнит: номер {@code Job} плюс один; ноль — свободен. */
    private byte[] unitJob = new byte[16];
    /** Сколько мелких очков движения осталось у юнита в этом ходу, см. {@link #moveScale()}. */
    private short[] unitMoves = new short[16];
    /** Постоянный приказ юнита: номер {@code UnitOrder}; ноль — приказа нет. */
    private byte[] unitOrder = new byte[16];
    /** Работа приказа «тянуть до клетки»: номер {@code Job} плюс один; у прочих приказов ноль. */
    private byte[] unitOrderJob = new byte[16];
    /** Клетка, к которой юнит идёт по приказу, или {@link #NONE}. */
    private int[] unitGoal = new int[16];
    /** Следующий юнит на той же клетке или {@link #NONE}. */
    private int[] unitNext = new int[16];
    /** Свободные номера юнитов: стек. */
    private int[] freeUnits = new int[16];
    private int freeUnitCount;

    /** Типы, с которых начинаются линии юнитов варваров: номера в {@link #unitTypes} или {@link #NONE}. */
    private final short barbarianBasicType;
    private final short barbarianAdvancedType;
    /** Лагеря варваров: клетка по номеру лагеря. Номера идут подряд; место убранного занимает последний. */
    private int campCount;
    private int[] campTile = new int[8];
    /** Сколько ходов лагерь уже копит на следующего юнита. */
    private short[] campStock = new short[8];
    /** Восстание лагеря: ходов до него, ноль — не ждёт, {@link #CAMP_RISEN} — поднялся и ещё не выступил. */
    private byte[] campUprising = new byte[8];
    /** Какими типами варвары воевали на прошлом ходу, по линиям; {@link #NOT_SEEN} — ещё не смотрели. */
    private final short[] barbarianSeenType = {NOT_SEEN, NOT_SEEN};
    /** Стоит ли на клетке лагерь: бит на клетку. */
    private final long[] campTiles;

    public World(WorldMap map, GameRules rules, int playerCount) {
        this(map, rules, List.of(), playerCount);
    }

    /** @param unitTypes типы юнитов партии; юниты ссылаются на них номером в этом списке */
    public World(WorldMap map, GameRules rules, List<UnitDef> unitTypes, int playerCount) {
        this(map, rules, unitTypes, List.of(), Arrays.asList(new CivDef[playerCount < 0 ? 0 : playerCount]),
                List.of(), playerCount);
    }

    /**
     * @param techs   технологии партии; игроки и типы юнитов ссылаются на них номером в этом списке
     * @param players цивилизация каждого игрока; {@code null} в списке — безымянный игрок
     */
    public World(WorldMap map, GameRules rules, List<UnitDef> unitTypes, List<TechDef> techs, List<CivDef> players) {
        this(map, rules, unitTypes, techs, players, List.of(), players.size());
    }

    /** @param buildings постройки партии; города ссылаются на них номером в этом списке */
    public World(WorldMap map, GameRules rules, List<UnitDef> unitTypes, List<TechDef> techs, List<CivDef> players,
                 List<BuildingDef> buildings) {
        this(map, rules, unitTypes, techs, players, buildings, players.size());
    }

    private World(WorldMap map, GameRules rules, List<UnitDef> unitTypes, List<TechDef> techs, List<CivDef> players,
                  List<BuildingDef> buildings, int playerCount) {
        if (playerCount < 0 || playerCount > MAX_PLAYERS) {
            throw new IllegalArgumentException("Player count must be in 0.." + MAX_PLAYERS + ", got " + playerCount);
        }
        if (unitTypes.size() > Short.MAX_VALUE) {
            throw new IllegalArgumentException("Too many unit types");
        }
        this.map = map;
        this.rules = rules;
        this.unitTypes = List.copyOf(unitTypes);
        this.playerCount = playerCount;
        this.techs = List.copyOf(techs);
        // Данные игроков — с запасом на варваров: их номер идёт сразу за последним игроком.
        int owners = playerCount + 1;
        this.playerCiv = Arrays.copyOf(players.toArray(new CivDef[0]), owners);
        this.playerGold = new int[owners];
        this.playerScienceRate = new byte[owners];
        Arrays.fill(playerScienceRate, (byte) rules.scienceRatePercent());
        this.playerLuxuryRate = new byte[owners];
        this.playerResearch = new short[owners];
        Arrays.fill(playerResearch, (short) NONE);
        this.playerBeakers = new int[owners];
        this.playerResearchTurns = new short[owners];
        this.playerTechs = Bits.create(Math.max(1, owners * techs.size()));
        this.playerCitiesFounded = new short[owners];
        this.barbarianBasicType = (short) unitTypeIndex(unitTypes, rules.barbarians().basicUnit());
        this.barbarianAdvancedType = (short) unitTypeIndex(unitTypes, rules.barbarians().advancedUnit());
        this.unitTypeTech = new short[unitTypes.size()];
        this.unitTypeUpgrade = new short[unitTypes.size()];
        for (int type = 0; type < unitTypes.size(); type++) {
            unitTypeTech[type] = (short) techIndex(unitTypes.get(type).requiresTech());
            unitTypeUpgrade[type] = (short) NONE;
            List<String> upgrades = unitTypes.get(type).upgradesTo();
            for (int other = 0; !upgrades.isEmpty() && other < unitTypes.size(); other++) {
                if (other != type && unitTypes.get(other).id().equals(upgrades.get(0))) {
                    unitTypeUpgrade[type] = (short) other;
                    break;
                }
            }
        }
        for (int player = 0; player < playerCount; player++) {
            for (String id : playerCiv[player] == null ? List.<String>of() : playerCiv[player].startTechs()) {
                int tech = techIndex(id);
                if (tech != NONE) {
                    learn(player, tech);
                }
            }
        }
        int tiles = map.grid().tileCount();
        this.tileOwner = new byte[tiles];
        this.tileBorderCity = new short[tiles];
        this.tileCity = new short[tiles];
        this.tileWorker = new short[tiles];
        Arrays.fill(tileOwner, (byte) NONE);
        Arrays.fill(tileBorderCity, (short) NONE);
        Arrays.fill(tileCity, (short) NONE);
        Arrays.fill(tileWorker, (short) NONE);
        this.tileImprovements = new short[tiles];
        this.tileJob = new byte[tiles];
        this.tileJobProgress = new short[tiles];
        this.freshWater = Bits.create(tiles);
        Regions water = Regions.label(map.grid(), map::isWater);
        for (int tile = 0; tile < tiles; tile++) {
            int region = water.regionOf(tile);
            if (region != Regions.NONE && water.sizeOf(region) <= rules.freshWaterMaxTiles()) {
                Bits.set(freshWater, tile);
            }
        }
        this.land = Regions.label(map.grid(), tile -> !map.isWater(tile));
        this.playerLuxuries = Bits.create(Math.max(1, owners * map.resourceTypes().size()));
        this.playerLuxuryCount = new short[owners];
        this.tileFirstUnit = new int[tiles];
        Arrays.fill(tileFirstUnit, NONE);
        this.campTiles = Bits.create(tiles);

        if (buildings.size() > Short.MAX_VALUE) {
            throw new IllegalArgumentException("Too many buildings");
        }
        this.buildings = List.copyOf(buildings);
        int count = buildings.size();
        int terrains = map.terrainTypes().size();
        this.buildingTech = new short[count];
        this.buildingObsolete = new short[count];
        this.buildingRequires = new short[count];
        this.buildingResources = new int[count][];
        this.buildingPercent = new short[Stat.values().length * count];
        int[] withTileBonus = new int[count];
        int withTileBonusCount = 0;
        this.contentEmpire = new short[count];
        this.contentBoosters = new int[count][];
        int[] withContentEmpire = new int[count];
        int withContentEmpireCount = 0;
        for (int building = 0; building < count; building++) {
            BuildingDef def = buildings.get(building);
            buildingTech[building] = (short) techIndex(def.requiresTech());
            buildingObsolete[building] = (short) techIndex(def.obsoleteTech());
            buildingRequires[building] = (short) buildingIndex(def.requiresBuilding());
            int[] resources = new int[def.requiresResources().size()];
            int found = 0;
            for (String id : def.requiresResources()) {
                for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
                    if (map.resourceTypes().get(resource).id().equals(id)) {
                        resources[found++] = resource;
                        break;
                    }
                }
            }
            buildingResources[building] = Arrays.copyOf(resources, found);
            boolean tileBonuses = false;
            for (Modifier modifier : def.modifiers()) {
                buildingPercent[modifier.stat().ordinal() * count + building] += (short) modifier.percent();
                tileBonuses |= tileKind(modifier.stat()) >= 0 && modifier.flat() != 0;
                contentEmpire[building] += (short) (modifier.stat() == Stat.CONTENT_EMPIRE ? modifier.flat() : 0);
            }
            if (contentEmpire[building] != 0) {
                withContentEmpire[withContentEmpireCount++] = building;
            }
            // Кто прибавляет лицам этой постройки: условие сверяется с её метками и id.
            Set<String> names = new HashSet<>(def.tags());
            names.add(def.id());
            int[] boosters = new int[0];
            for (int other = 0; def.happy() > 0 && other < count; other++) {
                for (Modifier modifier : buildings.get(other).modifiers()) {
                    if (modifier.stat() == Stat.CONTENT_OF && modifier.percent() != 0 && modifier.vs().matches(names)) {
                        boosters = Arrays.copyOf(boosters, boosters.length + 2);
                        boosters[boosters.length - 2] = other;
                        boosters[boosters.length - 1] = modifier.percent();
                    }
                }
            }
            contentBoosters[building] = boosters;
            if (tileBonuses) {
                withTileBonus[withTileBonusCount++] = building;
            }
        }
        this.contentEmpireBuildings = Arrays.copyOf(withContentEmpire, withContentEmpireCount);
        this.tileBonusBuildings = Arrays.copyOf(withTileBonus, withTileBonusCount);
        this.tileBonus = new byte[withTileBonusCount * terrains * 3];
        for (int n = 0; n < withTileBonusCount; n++) {
            for (Modifier modifier : buildings.get(tileBonusBuildings[n]).modifiers()) {
                int kind = tileKind(modifier.stat());
                for (int terrain = 0; kind >= 0 && terrain < terrains; terrain++) {
                    if (modifier.vs().matches(map.terrainTypes().get(terrain).tags())) {
                        tileBonus[(n * terrains + terrain) * 3 + kind] += (byte) modifier.flat();
                    }
                }
            }
        }
        this.cityBuildings = Bits.create(Math.max(1, cityTile.length * count));
        Arrays.fill(cityConstruction, (short) NONE);
    }

    private static int unitTypeIndex(List<UnitDef> unitTypes, String id) {
        for (int type = 0; id != null && type < unitTypes.size(); type++) {
            if (unitTypes.get(type).id().equals(id)) {
                return type;
            }
        }
        return NONE;
    }

    /** Какой урожай клетки меняет параметр: 0 — еду, 1 — щиты, 2 — торговлю; -1 — не урожай клетки. */
    private static int tileKind(Stat stat) {
        return switch (stat) {
            case TILE_FOOD -> 0;
            case TILE_SHIELDS -> 1;
            case TILE_COMMERCE -> 2;
            default -> -1;
        };
    }

    // ---- Постройки

    public List<BuildingDef> buildings() {
        return buildings;
    }

    /** Номер постройки по id или {@link #NONE}, если такой нет (или id — {@code null}). */
    public int buildingIndex(String id) {
        for (int building = 0; id != null && building < buildings.size(); building++) {
            if (buildings.get(building).id().equals(id)) {
                return building;
            }
        }
        return NONE;
    }

    /** Технология, нужная постройке: номер в {@link #techs()} или {@link #NONE}. */
    public int buildingTech(int building) {
        return buildingTech[building];
    }

    /** Технология, после которой постройку уже не начать, или {@link #NONE}. */
    public int buildingObsoleteTech(int building) {
        return buildingObsolete[building];
    }

    /** Постройка, которая нужна раньше этой: номер в {@link #buildings()} или {@link #NONE}. */
    public int buildingRequired(int building) {
        return buildingRequires[building];
    }

    /** Ресурсы, нужные постройке: номера в списке ресурсов карты; массив не менять. */
    public int[] buildingResources(int building) {
        return buildingResources[building];
    }

    /** Сумма процентов, которые постройка даёт параметру. */
    public int buildingPercent(int building, Stat stat) {
        return buildingPercent[stat.ordinal() * buildings.size() + building];
    }

    /** Постройки, дающие довольные лица другим городам владельца; массив не менять. */
    public int[] contentEmpireBuildings() {
        return contentEmpireBuildings;
    }

    /** Сколько довольных лиц постройка даёт каждому другому городу владельца. */
    public int buildingContentEmpire(int building) {
        return contentEmpire[building];
    }

    /** Кто прибавляет довольным лицам постройки: пары «номер постройки, процент»; массив не менять. */
    public int[] buildingContentBoosters(int building) {
        return contentBoosters[building];
    }

    public boolean hasBuilding(int city, int building) {
        return Bits.get(cityBuildings, city * buildings.size() + building);
    }

    public void addBuilding(int city, int building) {
        Bits.set(cityBuildings, city * buildings.size() + building);
    }

    public void removeBuilding(int city, int building) {
        Bits.clear(cityBuildings, city * buildings.size() + building);
    }

    /**
     * Сколько постройки города прибавляют урожаю клетки с таким рельефом.
     *
     * @param terrain номер типа рельефа, дающего клетке урожай
     * @param kind    0 — еда, 1 — щиты, 2 — торговля
     */
    public int cityTileBonus(int city, int terrain, int kind) {
        int sum = 0;
        int terrains = map.terrainTypes().size();
        for (int n = 0; n < tileBonusBuildings.length; n++) {
            if (hasBuilding(city, tileBonusBuildings[n])) {
                sum += tileBonus[(n * terrains + terrain) * 3 + kind];
            }
        }
        return sum;
    }

    /** Постройка, которую город строит: номер в {@link #buildings()} или {@link #NONE} (тогда он строит юнита). */
    public int cityConstruction(int city) {
        return cityConstruction[city];
    }

    /** Город берётся за постройку; юнита он при этом строить перестаёт. */
    public void setCityConstruction(int city, int building) {
        cityConstruction[city] = (short) building;
        if (building != NONE) {
            cityBuild[city] = (short) NONE;
        }
    }

    public List<UnitDef> unitTypes() {
        return unitTypes;
    }

    /** Номер текущего хода, с единицы. */
    public int turn() {
        return turn;
    }

    public void advanceTurn() {
        turn++;
    }

    public WorldMap map() {
        return map;
    }

    public GameRules rules() {
        return rules;
    }

    /** Число игроков партии; варвары в него не входят. */
    public int playerCount() {
        return playerCount;
    }

    // ---- Варвары

    /**
     * Номер, под которым юнитами владеют варвары: следующий за последним игроком. Он есть всегда,
     * даже если варваров в правилах нет; перебор {@code player < playerCount()} его не задевает.
     */
    public int barbarianPlayer() {
        return playerCount;
    }

    /** Тип, с которого начинается пешая линия варваров: номер в {@link #unitTypes()} или {@link #NONE}. */
    public int barbarianBasicType() {
        return barbarianBasicType;
    }

    /** Тип, с которого начинается вторая линия варваров, или {@link #NONE}. */
    public int barbarianAdvancedType() {
        return barbarianAdvancedType;
    }

    public int campCount() {
        return campCount;
    }

    /** Клетка лагеря. Номер лагеря непостоянен: после {@link #removeCamp} его может занять другой. */
    public int campTile(int camp) {
        return campTile[camp];
    }

    /** Номер лагеря на клетке или {@link #NONE}. */
    public int campAt(int tile) {
        if (!Bits.get(campTiles, tile)) {
            return NONE;
        }
        int camp = 0;
        while (campTile[camp] != tile) {
            camp++;
        }
        return camp;
    }

    /**
     * Заводит лагерь без проверки правил и без юнитов.
     *
     * @return номер нового лагеря
     */
    public int addCamp(int tile) {
        if (Bits.get(campTiles, tile)) {
            throw new IllegalStateException("Tile " + map.grid().posAt(tile) + " already has a camp");
        }
        if (campCount == campTile.length) {
            campTile = Arrays.copyOf(campTile, campCount * 2);
            campStock = Arrays.copyOf(campStock, campCount * 2);
            campUprising = Arrays.copyOf(campUprising, campCount * 2);
        }
        Bits.set(campTiles, tile);
        campTile[campCount] = tile;
        campStock[campCount] = 0;
        campUprising[campCount] = 0;
        return campCount++;
    }

    /** Убирает лагерь; его номер достаётся последнему из оставшихся. */
    public void removeCamp(int camp) {
        Bits.clear(campTiles, campTile[camp]);
        campCount--;
        campTile[camp] = campTile[campCount];
        campStock[camp] = campStock[campCount];
        campUprising[camp] = campUprising[campCount];
    }

    /** Сколько ходов лагерь уже копит на следующего юнита. */
    public int campStock(int camp) {
        return campStock[camp];
    }

    public void setCampStock(int camp, int turns) {
        campStock[camp] = (short) turns;
    }

    /** Восстание лагеря: ходов до него; ноль — не ждёт; {@link #CAMP_RISEN} — поднялся и ещё не выступил. */
    public int campUprising(int camp) {
        return campUprising[camp];
    }

    public void setCampUprising(int camp, int turns) {
        campUprising[camp] = (byte) turns;
    }

    /**
     * Каким типом варвары воевали на прошлом ходу: по смене типа видно, что они получили новый.
     *
     * @param line 0 — пешая линия, 1 — вторая
     * @return номер типа, {@link #NONE} — линии пока нет, {@link #NOT_SEEN} — ещё не сверялись
     */
    public int barbarianSeenType(int line) {
        return barbarianSeenType[line];
    }

    public void setBarbarianSeenType(int line, int type) {
        barbarianSeenType[line] = (short) type;
    }

    /** Жив ли игрок: есть ли у него хотя бы город или юнит. Обходит все юниты — не для частых вызовов. */
    public boolean playerAlive(int player) {
        for (int city = 0; city < cityCount; city++) {
            if (cityOwner[city] == player) {
                return true;
            }
        }
        for (int unit = 0; unit < unitSlots; unit++) {
            if (unitType[unit] != NONE && unitOwner[unit] == player) {
                return true;
            }
        }
        return false;
    }

    // ---- Игроки и технологии

    public List<TechDef> techs() {
        return techs;
    }

    /** Номер технологии по id или {@link #NONE}, если такой нет (или id — {@code null}). */
    public int techIndex(String id) {
        for (int tech = 0; id != null && tech < techs.size(); tech++) {
            if (techs.get(tech).id().equals(id)) {
                return tech;
            }
        }
        return NONE;
    }

    /** Цивилизация игрока или {@code null} у безымянного игрока. */
    public CivDef playerCiv(int player) {
        return playerCiv[player];
    }

    public int playerGold(int player) {
        return playerGold[player];
    }

    public void setPlayerGold(int player, int gold) {
        playerGold[player] = gold;
    }

    /** Доля торговли игрока, идущая в науку, в процентах. */
    public int playerScienceRate(int player) {
        return playerScienceRate[player];
    }

    public void setPlayerScienceRate(int player, int percent) {
        playerScienceRate[player] = (byte) percent;
    }

    /** Доля торговли игрока, идущая на развлечения, в процентах. */
    public int playerLuxuryRate(int player) {
        return playerLuxuryRate[player];
    }

    public void setPlayerLuxuryRate(int player, int percent) {
        playerLuxuryRate[player] = (byte) percent;
    }

    /** Технология, которую игрок изучает: номер в {@link #techs()} или {@link #NONE}. */
    public int playerResearch(int player) {
        return playerResearch[player];
    }

    public void setPlayerResearch(int player, int tech) {
        playerResearch[player] = (short) tech;
    }

    /** Колбы, накопленные на изучаемую технологию. */
    public int playerBeakers(int player) {
        return playerBeakers[player];
    }

    public void setPlayerBeakers(int player, int beakers) {
        playerBeakers[player] = beakers;
    }

    /** Сколько ходов игрок уже изучает нынешнюю технологию. */
    public int playerResearchTurns(int player) {
        return playerResearchTurns[player];
    }

    public void setPlayerResearchTurns(int player, int turns) {
        playerResearchTurns[player] = (short) turns;
    }

    public boolean knows(int player, int tech) {
        return Bits.get(playerTechs, player * techs.size() + tech);
    }

    /** Игрок узнаёт технологию. */
    public void learn(int player, int tech) {
        Bits.set(playerTechs, player * techs.size() + tech);
    }

    /** Технология, нужная типу юнита: номер в {@link #techs()} или {@link #NONE}. */
    public int unitTypeTech(int unitType) {
        return unitTypeTech[unitType];
    }

    /** Тип, в который улучшается тип юнита: номер в {@link #unitTypes()} или {@link #NONE}. */
    public int unitTypeUpgrade(int unitType) {
        return unitTypeUpgrade[unitType];
    }

    /** Сколько городов игрок основал за партию. */
    public int playerCitiesFounded(int player) {
        return playerCitiesFounded[player];
    }

    public void countCityFounded(int player) {
        playerCitiesFounded[player]++;
    }

    // ---- Клетки

    /** Игрок, которому принадлежит клетка, или {@link #NONE}. */
    public int tileOwner(int tile) {
        return tileOwner[tile];
    }

    /** Город, в территорию которого входит клетка, или {@link #NONE}. */
    public int tileBorderCity(int tile) {
        return tileBorderCity[tile];
    }

    /** Город, стоящий на клетке, или {@link #NONE}. */
    public int cityAt(int tile) {
        return tileCity[tile];
    }

    /** Город, жители которого обрабатывают клетку, или {@link #NONE}. Клетка под городом сюда не входит. */
    public int tileWorker(int tile) {
        return tileWorker[tile];
    }

    /**
     * Улучшения клетки: запись в 16 бит, разбитая на поля, см. {@code Job}. Есть ли на клетке
     * улучшение — {@code job.in(запись)}.
     */
    public int tileImprovements(int tile) {
        return tileImprovements[tile] & 0xFFFF;
    }

    /** @param improvements запись улучшений, собранная из {@code Job.code()} и {@code Job.addTo} */
    public void setTileImprovements(int tile, int improvements) {
        tileImprovements[tile] = (short) improvements;
    }

    /** Работа, которая идёт на клетке: номер {@code Job} плюс один; ноль — никакая. */
    public int tileJob(int tile) {
        return tileJob[tile];
    }

    /** Сколько работы уже вложено в работу на клетке. */
    public int tileJobProgress(int tile) {
        return tileJobProgress[tile];
    }

    public void setTileJob(int tile, int job, int progress) {
        tileJob[tile] = (byte) job;
        tileJobProgress[tile] = (short) progress;
    }

    /** Материк клетки: номер, общий у клеток суши, между которыми можно пройти посуху; у воды — -1. */
    public int continentOf(int tile) {
        return land.regionOf(tile);
    }

    /** Сколько видов роскоши лежит в границах игрока. */
    public int playerLuxuryCount(int player) {
        countLuxuries();
        return playerLuxuryCount[player];
    }

    /** Лежит ли такой вид роскоши (номер в списке ресурсов карты) в границах игрока. */
    public boolean playerHasLuxury(int player, int resource) {
        countLuxuries();
        return Bits.get(playerLuxuries, player * map.resourceTypes().size() + resource);
    }

    private void countLuxuries() {
        if (!luxuriesStale) {
            return;
        }
        luxuriesStale = false;
        Arrays.fill(playerLuxuries, 0L);
        Arrays.fill(playerLuxuryCount, (short) 0);
        int types = map.resourceTypes().size();
        for (int tile = 0; tile < tileOwner.length; tile++) {
            int resource = map.resourceIndex(tile);
            if (tileOwner[tile] == (byte) NONE || resource == WorldMap.NO_TYPE
                    || map.resourceTypes().get(resource).kind() != ResourceDef.Kind.LUXURY) {
                continue;
            }
            int bit = tileOwner[tile] * types + resource;
            if (!Bits.get(playerLuxuries, bit)) {
                Bits.set(playerLuxuries, bit);
                playerLuxuryCount[tileOwner[tile]]++;
            }
        }
    }

    /** Пресное ли озеро эта клетка. */
    public boolean freshWater(int tile) {
        return Bits.get(freshWater, tile);
    }

    /** Во сколько раз очки движения в мире мельче очков из описания юнита: шаг по дороге стоит одно мелкое. */
    public int moveScale() {
        return rules.roadMoveDivisor();
    }

    // ---- Города

    public int cityCount() {
        return cityCount;
    }

    public int cityTile(int city) {
        return cityTile[city];
    }

    public int cityOwner(int city) {
        return cityOwner[city];
    }

    public int cityPopulation(int city) {
        return cityPopulation[city];
    }

    public String cityName(int city) {
        return cityName[city];
    }

    public boolean isCapital(int city) {
        return (cityCapital[city >>> 6] & 1L << city) != 0;
    }

    /** Еда, накопленная городом на рост. */
    public int cityFoodStock(int city) {
        return cityFoodStock[city];
    }

    public void setCityFoodStock(int city, int food) {
        cityFoodStock[city] = food;
    }

    /** Щиты, накопленные городом на то, что он строит. */
    public int cityShieldStock(int city) {
        return cityShieldStock[city];
    }

    public void setCityShieldStock(int city, int shields) {
        cityShieldStock[city] = shields;
    }

    /** Что город строит: номер типа юнита в {@link #unitTypes()} или {@link #NONE}. */
    public int cityBuild(int city) {
        return cityBuild[city];
    }

    /** Город берётся за юнита; постройку, если строил её, бросает. */
    public void setCityBuild(int city, int unitType) {
        cityBuild[city] = (short) unitType;
        cityConstruction[city] = (short) NONE;
    }

    /** Культура, накопленная городом. */
    public int cityCulture(int city) {
        return cityCulture[city];
    }

    /** Меняет только число; границы по культуре раздвигает {@code CityRules.setCulture}. */
    public void setCityCulture(int city, int culture) {
        cityCulture[city] = culture;
    }

    // ---- Юниты

    /** Верхняя граница номеров юнитов; среди номеров меньше неё бывают свободные, см. {@link #unitExists}. */
    public int unitSlots() {
        return unitSlots;
    }

    public boolean unitExists(int unit) {
        return unit >= 0 && unit < unitSlots && unitType[unit] != NONE;
    }

    /** Номер типа юнита в {@link #unitTypes()}. */
    public int unitTypeIndex(int unit) {
        return unitType[unit];
    }

    public UnitDef unitDef(int unit) {
        return unitTypes.get(unitType[unit]);
    }

    public int unitOwner(int unit) {
        return unitOwner[unit];
    }

    public int unitTile(int unit) {
        return unitTile[unit];
    }

    public int unitHitPoints(int unit) {
        return unitHitPoints[unit];
    }

    /** Уровень боевого опыта юнита: номер в {@code rules().experience()}; без опыта в правилах — ноль. */
    public int unitLevel(int unit) {
        return unitLevel[unit];
    }

    /** Меняет уровень опыта; здоровье не трогает. */
    public void setUnitLevel(int unit, int level) {
        unitLevel[unit] = (byte) level;
    }

    /**
     * Полное здоровье юнита: у типа записано здоровье юнита стартового уровня, а каждый уровень
     * опыта выше или ниже сдвигает его на разницу между уровнями.
     */
    public int unitMaxHitPoints(int unit) {
        int base = unitTypes.get(unitType[unit]).hitPoints();
        if (rules.experience().isEmpty()) {
            return base;
        }
        return Math.max(1, base + rules.experience().get(unitLevel[unit]).hitPoints()
                - rules.experience().get(rules.startExperience()).hitPoints());
    }

    /** Работа, которой занят юнит: номер {@code Job} плюс один; ноль — свободен. */
    public int unitJob(int unit) {
        return unitJob[unit];
    }

    public void setUnitJob(int unit, int job) {
        unitJob[unit] = (byte) job;
    }

    /** Постоянный приказ юнита: номер {@code UnitOrder}; ноль — приказа нет. */
    public int unitOrder(int unit) {
        return unitOrder[unit];
    }

    /** Клетка, к которой юнит идёт по приказу, или {@link #NONE}. */
    public int unitGoal(int unit) {
        return unitGoal[unit];
    }

    /** Работа приказа «тянуть до клетки»: номер {@code Job} плюс один; у прочих приказов ноль. */
    public int unitOrderJob(int unit) {
        return unitOrderJob[unit];
    }

    /**
     * Записывает приказ юнита без проверки правил.
     *
     * @param order номер {@code UnitOrder}
     * @param goal  клетка-цель или {@link #NONE}
     * @param job   работа, которую юнит тянет до цели: номер {@code Job} плюс один, или ноль
     */
    public void setUnitOrder(int unit, int order, int goal, int job) {
        unitOrder[unit] = (byte) order;
        unitGoal[unit] = goal;
        unitOrderJob[unit] = (byte) job;
    }

    /**
     * Сколько очков движения осталось у юнита в этом ходу — в мелких очках: одно очко из описания
     * юнита равно {@link #moveScale()} мелким.
     */
    public int unitMoves(int unit) {
        return unitMoves[unit];
    }

    /** Первый юнит на клетке или {@link #NONE}; остальные — по {@link #nextUnit}. */
    public int firstUnitAt(int tile) {
        return tileFirstUnit[tile];
    }

    /** Следующий юнит на той же клетке или {@link #NONE}. */
    public int nextUnit(int unit) {
        return unitNext[unit];
    }

    /**
     * Заводит юнита без проверки правил: полное здоровье и полный запас движения.
     *
     * @return номер нового юнита
     */
    public int addUnit(int type, int owner, int tile) {
        if (type < 0 || type >= unitTypes.size()) {
            throw new IllegalArgumentException("Unknown unit type " + type);
        }
        if (owner < 0 || owner > playerCount) {
            throw new IllegalArgumentException("Unknown player " + owner);
        }
        int unit;
        if (freeUnitCount > 0) {
            unit = freeUnits[--freeUnitCount];
        } else {
            if (unitSlots == unitType.length) {
                int size = unitSlots * 2;
                unitType = Arrays.copyOf(unitType, size);
                unitOwner = Arrays.copyOf(unitOwner, size);
                unitTile = Arrays.copyOf(unitTile, size);
                unitHitPoints = Arrays.copyOf(unitHitPoints, size);
                unitLevel = Arrays.copyOf(unitLevel, size);
                unitJob = Arrays.copyOf(unitJob, size);
                unitMoves = Arrays.copyOf(unitMoves, size);
                unitOrder = Arrays.copyOf(unitOrder, size);
                unitOrderJob = Arrays.copyOf(unitOrderJob, size);
                unitGoal = Arrays.copyOf(unitGoal, size);
                unitNext = Arrays.copyOf(unitNext, size);
            }
            unit = unitSlots++;
        }
        UnitDef def = unitTypes.get(type);
        unitType[unit] = (short) type;
        unitOwner[unit] = (byte) owner;
        unitLevel[unit] = (byte) rules.startExperience();
        unitHitPoints[unit] = (short) unitMaxHitPoints(unit);
        unitMoves[unit] = (short) (def.moves() * moveScale());
        unitJob[unit] = 0;
        unitOrder[unit] = 0;
        unitOrderJob[unit] = 0;
        unitGoal[unit] = NONE;
        link(unit, tile);
        return unit;
    }

    /** Убирает юнита из мира; его номер освобождается. */
    public void removeUnit(int unit) {
        unlink(unit);
        unitType[unit] = (short) NONE;
        if (freeUnitCount == freeUnits.length) {
            freeUnits = Arrays.copyOf(freeUnits, freeUnitCount * 2);
        }
        freeUnits[freeUnitCount++] = unit;
    }

    /** Переставляет юнита на клетку, не трогая его очков движения. */
    public void setUnitTile(int unit, int tile) {
        unlink(unit);
        link(unit, tile);
    }

    public void setUnitHitPoints(int unit, int hitPoints) {
        unitHitPoints[unit] = (short) hitPoints;
    }

    public void setUnitMoves(int unit, int moves) {
        unitMoves[unit] = (short) moves;
    }

    /** Ставит юнита в конец списка клетки: первым остаётся тот, кто пришёл раньше. */
    private void link(int unit, int tile) {
        unitTile[unit] = tile;
        unitNext[unit] = NONE;
        int last = tileFirstUnit[tile];
        if (last == NONE) {
            tileFirstUnit[tile] = unit;
            return;
        }
        while (unitNext[last] != NONE) {
            last = unitNext[last];
        }
        unitNext[last] = unit;
    }

    private void unlink(int unit) {
        int tile = unitTile[unit];
        if (tileFirstUnit[tile] == unit) {
            tileFirstUnit[tile] = unitNext[unit];
            return;
        }
        int previous = tileFirstUnit[tile];
        while (unitNext[previous] != unit) {
            previous = unitNext[previous];
        }
        unitNext[previous] = unitNext[unit];
    }

    /** Сколько городов у игрока. */
    public int cityCountOf(int player) {
        int count = 0;
        for (int city = 0; city < cityCount; city++) {
            count += cityOwner[city] == player ? 1 : 0;
        }
        return count;
    }

    // ---- Изменение состояния: только для правил из core.rules.

    /**
     * Заводит город без каких-либо проверок и без территории.
     *
     * @return номер нового города
     */
    public int addCity(int tile, int owner, int population, String name, boolean capital) {
        if (owner < 0 || owner > playerCount) {
            throw new IllegalArgumentException("Unknown player " + owner);
        }
        if (tileCity[tile] != NONE) {
            throw new IllegalStateException("Tile " + map.grid().posAt(tile) + " already has a city");
        }
        if (cityCount == MAX_CITIES) {
            throw new IllegalStateException("Too many cities");
        }
        if (cityCount == cityTile.length) {
            int size = cityCount * 2;
            cityTile = Arrays.copyOf(cityTile, size);
            cityOwner = Arrays.copyOf(cityOwner, size);
            cityPopulation = Arrays.copyOf(cityPopulation, size);
            cityName = Arrays.copyOf(cityName, size);
            cityCapital = Arrays.copyOf(cityCapital, (size + 63) >>> 6);
            cityFoodStock = Arrays.copyOf(cityFoodStock, size);
            cityShieldStock = Arrays.copyOf(cityShieldStock, size);
            cityBuild = Arrays.copyOf(cityBuild, size);
            cityCulture = Arrays.copyOf(cityCulture, size);
            cityConstruction = Arrays.copyOf(cityConstruction, size);
            cityBuildings = Arrays.copyOf(cityBuildings, (Math.max(1, size * buildings.size()) + 63) >>> 6);
        }
        int city = cityCount++;
        cityConstruction[city] = (short) NONE;
        cityTile[city] = tile;
        cityOwner[city] = (byte) owner;
        cityPopulation[city] = (short) population;
        cityName[city] = name;
        cityBuild[city] = (short) NONE;
        if (capital) {
            cityCapital[city >>> 6] |= 1L << city;
        }
        tileCity[tile] = (short) city;
        return city;
    }

    /** Отдаёт клетку в территорию города (и его владельца). */
    public void claimTile(int tile, int city) {
        tileOwner[tile] = cityOwner[city];
        tileBorderCity[tile] = (short) city;
        luxuriesStale = true;
    }

    /** Отмечает, какой город обрабатывает клетку; {@link #NONE} — никакой. */
    public void setTileWorker(int tile, int city) {
        tileWorker[tile] = (short) city;
    }

    /** Передаёт город другому игроку вместе с клетками его территории. Столицей он быть перестаёт. */
    public void setCityOwner(int city, int owner) {
        cityOwner[city] = (byte) owner;
        cityCapital[city >>> 6] &= ~(1L << city);
        luxuriesStale = true;
        for (int tile = 0; tile < tileBorderCity.length; tile++) {
            if (tileBorderCity[tile] == city) {
                tileOwner[tile] = (byte) owner;
            }
        }
    }

    public void setCapital(int city, boolean capital) {
        if (capital) {
            cityCapital[city >>> 6] |= 1L << city;
        } else {
            cityCapital[city >>> 6] &= ~(1L << city);
        }
    }

    public void setCityPopulation(int city, int population) {
        cityPopulation[city] = (short) population;
    }
}
