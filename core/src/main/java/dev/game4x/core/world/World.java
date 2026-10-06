package dev.game4x.core.world;

import dev.game4x.core.data.GameRules;

import java.util.Arrays;

/**
 * Изменяемое состояние партии поверх неизменяемой карты: города и территория. Юнитов, ходов
 * и казны пока нет.
 *
 * <p>Всё — параллельные массивы. Города нумеруются с нуля в порядке основания; данные города
 * лежат по его номеру. Данные клетки (чья территория, какой город на ней стоит и какой её
 * обрабатывает) — по номеру клетки.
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
    private final int playerCount;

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

    public World(WorldMap map, GameRules rules, int playerCount) {
        if (playerCount < 0 || playerCount > MAX_PLAYERS) {
            throw new IllegalArgumentException("Player count must be in 0.." + MAX_PLAYERS + ", got " + playerCount);
        }
        this.map = map;
        this.rules = rules;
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
        }
        int city = cityCount++;
        cityTile[city] = tile;
        cityOwner[city] = (byte) owner;
        cityPopulation[city] = (short) population;
        cityName[city] = name;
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

    public void setCityPopulation(int city, int population) {
        cityPopulation[city] = (short) population;
    }
}
