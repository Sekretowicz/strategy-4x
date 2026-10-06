package dev.game4x.core.world;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;

import java.util.Arrays;
import java.util.List;

/**
 * Изменяемое состояние партии поверх неизменяемой карты: города с их запасами и производством,
 * территория, юниты и номер хода. Казны, построек и дипломатии пока нет.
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
    private static final int MAX_PLAYERS = 127;
    private static final int MAX_CITIES = Short.MAX_VALUE;

    private final WorldMap map;
    private final GameRules rules;
    private final List<UnitDef> unitTypes;
    private final int playerCount;
    private int turn = 1;

    /** Игрок, которому принадлежит клетка, или {@link #NONE}. */
    private final byte[] tileOwner;
    /** Город, в территорию которого входит клетка, или {@link #NONE}. */
    private final short[] tileBorderCity;
    /** Город, стоящий на клетке, или {@link #NONE}. */
    private final short[] tileCity;
    /** Город, жители которого обрабатывают клетку, или {@link #NONE}. */
    private final short[] tileWorker;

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
    /** Сколько очков движения осталось у юнита в этом ходу. */
    private short[] unitMoves = new short[16];
    /** Следующий юнит на той же клетке или {@link #NONE}. */
    private int[] unitNext = new int[16];
    /** Свободные номера юнитов: стек. */
    private int[] freeUnits = new int[16];
    private int freeUnitCount;

    public World(WorldMap map, GameRules rules, int playerCount) {
        this(map, rules, List.of(), playerCount);
    }

    /** @param unitTypes типы юнитов партии; юниты ссылаются на них номером в этом списке */
    public World(WorldMap map, GameRules rules, List<UnitDef> unitTypes, int playerCount) {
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
        int tiles = map.grid().tileCount();
        this.tileOwner = new byte[tiles];
        this.tileBorderCity = new short[tiles];
        this.tileCity = new short[tiles];
        this.tileWorker = new short[tiles];
        Arrays.fill(tileOwner, (byte) NONE);
        Arrays.fill(tileBorderCity, (short) NONE);
        Arrays.fill(tileCity, (short) NONE);
        Arrays.fill(tileWorker, (short) NONE);
        this.tileFirstUnit = new int[tiles];
        Arrays.fill(tileFirstUnit, NONE);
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

    public int playerCount() {
        return playerCount;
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

    public void setCityBuild(int city, int unitType) {
        cityBuild[city] = (short) unitType;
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

    /** Сколько очков движения осталось у юнита в этом ходу. */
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
        if (owner < 0 || owner >= playerCount) {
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
                unitMoves = Arrays.copyOf(unitMoves, size);
                unitNext = Arrays.copyOf(unitNext, size);
            }
            unit = unitSlots++;
        }
        UnitDef def = unitTypes.get(type);
        unitType[unit] = (short) type;
        unitOwner[unit] = (byte) owner;
        unitLevel[unit] = (byte) rules.startExperience();
        unitHitPoints[unit] = (short) unitMaxHitPoints(unit);
        unitMoves[unit] = (short) def.moves();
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
        if (owner < 0 || owner >= playerCount) {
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
        }
        int city = cityCount++;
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
    }

    /** Отмечает, какой город обрабатывает клетку; {@link #NONE} — никакой. */
    public void setTileWorker(int tile, int city) {
        tileWorker[tile] = (short) city;
    }

    /** Передаёт город другому игроку вместе с клетками его территории. Столицей он быть перестаёт. */
    public void setCityOwner(int city, int owner) {
        cityOwner[city] = (byte) owner;
        cityCapital[city >>> 6] &= ~(1L << city);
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
