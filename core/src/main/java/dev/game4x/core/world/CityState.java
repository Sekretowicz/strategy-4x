package dev.game4x.core.world;

import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.util.Bits;

import java.util.Arrays;

/**
 * Города: параллельные массивы по номеру города — клетка, владелец, население, запасы, постройки, национальности,
 * сопротивление захваченного города. Территорию, обзор и торговлю здесь не трогают: заводит и стирает города
 * {@link World} ({@code addCity}/{@code removeCity}), тут — только строки массивов. Номера городов непостоянны:
 * стёртого заменяет последний ({@link #moveRow}).
 */
public final class CityState {
    private static final int NONE = World.NONE;
    private final int playerCount;
    private final int buildingCount;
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
    /** Что город строит: номер типа юнита в {@code unitTypes} или {@code NONE}. */
    private short[] cityBuild = new short[16];
    /** Культура, накопленная городом при нынешнем владельце: по ней раздвигаются его границы. */
    private int[] cityCulture = new int[16];
    /**
     * Культура, которую город накопил при каждом из прежних владельцев: на пару (город, игрок), строка
     * города — {@code playerCount + 1} чисел. Вернёт город прежний владелец — вернётся и его культура.
     */
    private int[] cityPastCulture;
    /**
     * Жители города по национальностям: на пару (город, игрок) — сколько жителей родом из его державы;
     * строка города — {@code playerCount + 1} чисел, их сумма равна населению. Захват города их не меняет.
     */
    private short[] cityNationals;
    /** Постройка, которую город строит вместо юнита: номер в {@code buildings} или {@code NONE}. */
    private short[] cityConstruction = new short[16];
    /** Постройки городов: бит на пару (город, постройка). */
    private long[] cityBuildings;
    /** Наместник города: что он делает за игрока, биты {@link CityGovernor}; у игрока — для новых городов. */
    private byte[] cityGovernor = new byte[16];
    /** Сколько ходов город ещё помнит принудительный труд. */
    private short[] cityResentment = new short[16];
    /**
     * Сопротивление в захваченном городе одним числом: младшие 8 бит — сколько жителей сопротивляется,
     * следующие 8 — их держава плюс один (ноль — никакая), бит 16 — город взят в этом ходу и жители ещё
     * не решили, сопротивляться ли.
     */
    private int[] cityUnrest = new int[16];
    /** Последняя смена владельца силой: добыча плюс один; ноль — города не брали или он перешёл сам. */
    private int[] cityLoot = new int[16];
    /** У кого город взят силой; смысл имеет, пока {@code cityLoot} не ноль. */
    private byte[] cityTakenFrom = new byte[16];
    /** Кто основал город и на каком ходу: при захвате не меняются. */
    private byte[] cityFounder = new byte[16];
    private int[] cityFoundedTurn = new int[16];

    CityState(int playerCount, int buildingCount) {
        this.playerCount = playerCount;
        this.buildingCount = buildingCount;
        this.cityBuildings = Bits.create(Math.max(1, cityTile.length * buildingCount));
        Arrays.fill(cityConstruction, (short) NONE);
        this.cityPastCulture = new int[cityTile.length * (playerCount + 1)];
        this.cityNationals = new short[cityTile.length * (playerCount + 1)];
    }

    /** Растит массивы, если все номера заняты. */
    void growIfFull() {
        if (cityCount != cityTile.length) {
            return;
        }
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
        cityGovernor = Arrays.copyOf(cityGovernor, size);
        cityResentment = Arrays.copyOf(cityResentment, size);
        cityUnrest = Arrays.copyOf(cityUnrest, size);
        cityLoot = Arrays.copyOf(cityLoot, size);
        cityTakenFrom = Arrays.copyOf(cityTakenFrom, size);
        cityFounder = Arrays.copyOf(cityFounder, size);
        cityFoundedTurn = Arrays.copyOf(cityFoundedTurn, size);
        cityPastCulture = Arrays.copyOf(cityPastCulture, size * (playerCount + 1));
        cityNationals = Arrays.copyOf(cityNationals, size * (playerCount + 1));
        cityBuildings = Arrays.copyOf(cityBuildings, (Math.max(1, size * buildingCount) + 63) >>> 6);
    }

    /** Заводит строку нового города; возвращает его номер. Массивы должны быть выращены ({@link #growIfFull}). */
    int open(int tile, int owner, int population, String name, boolean capital, int governor, int turn) {
        int city = cityCount++;
        cityConstruction[city] = (short) NONE;
        cityTile[city] = tile;
        cityOwner[city] = (byte) owner;
        cityPopulation[city] = (short) population;
        Arrays.fill(cityNationals, city * (playerCount + 1), (city + 1) * (playerCount + 1), (short) 0);
        cityNationals[city * (playerCount + 1) + owner] = (short) population;
        cityName[city] = name;
        cityBuild[city] = (short) NONE;
        cityGovernor[city] = (byte) governor;
        cityResentment[city] = 0;
        cityUnrest[city] = 0;
        cityLoot[city] = 0;
        cityFounder[city] = (byte) owner;
        cityFoundedTurn[city] = turn;
        if (capital) {
            cityCapital[city >>> 6] |= 1L << city;
        }
        return city;
    }

    /** Строка {@code from} переезжает на место {@code to}. */
    void moveRow(int to, int from) {
        int owners = playerCount + 1;
        cityTile[to] = cityTile[from];
        cityOwner[to] = cityOwner[from];
        cityPopulation[to] = cityPopulation[from];
        cityName[to] = cityName[from];
        setCapital(to, isCapital(from));
        cityFoodStock[to] = cityFoodStock[from];
        cityShieldStock[to] = cityShieldStock[from];
        cityBuild[to] = cityBuild[from];
        cityCulture[to] = cityCulture[from];
        cityConstruction[to] = cityConstruction[from];
        cityGovernor[to] = cityGovernor[from];
        cityResentment[to] = cityResentment[from];
        cityUnrest[to] = cityUnrest[from];
        cityLoot[to] = cityLoot[from];
        cityTakenFrom[to] = cityTakenFrom[from];
        cityFounder[to] = cityFounder[from];
        cityFoundedTurn[to] = cityFoundedTurn[from];
        System.arraycopy(cityPastCulture, from * owners, cityPastCulture, to * owners, owners);
        System.arraycopy(cityNationals, from * owners, cityNationals, to * owners, owners);
        for (int building = 0; building < buildingCount; building++) {
            if (Bits.get(cityBuildings, from * buildingCount + building)) {
                Bits.set(cityBuildings, to * buildingCount + building);
            } else {
                Bits.clear(cityBuildings, to * buildingCount + building);
            }
        }
    }

    /** Освобождает последнюю строку: она должна достаться следующему городу чистой. */
    void dropLast() {
        int owners = playerCount + 1;
        int last = cityCount - 1;
        setCapital(last, false);
        cityName[last] = null;
        cityFoodStock[last] = 0;
        cityShieldStock[last] = 0;
        cityUnrest[last] = 0;
        cityLoot[last] = 0;
        cityCulture[last] = 0;
        Arrays.fill(cityPastCulture, last * owners, (last + 1) * owners, 0);
        Arrays.fill(cityNationals, last * owners, (last + 1) * owners, (short) 0);
        for (int building = 0; building < buildingCount; building++) {
            Bits.clear(cityBuildings, last * buildingCount + building);
        }
        cityCount--;
    }

    /** Город переходит другому игроку; столицей он быть перестаёт. */
    void reassign(int city, int owner) {
        cityOwner[city] = (byte) owner;
        cityCapital[city >>> 6] &= ~(1L << city);
    }

    /** Ставит или снимает постройку в городе: только бит, без побочных действий. */
    void setBuilding(int city, int building, boolean built) {
        if (built) {
            Bits.set(cityBuildings, city * buildingCount + building);
        } else {
            Bits.clear(cityBuildings, city * buildingCount + building);
        }
    }

    /** Часть отпечатка мира по городу (без торговой сети). */
    long mixCity(long hash, int city, int owners) {
        hash = World.mix(hash, cityTile[city]);
        hash = World.mix(hash, (long) cityOwner[city] << 32 | cityPopulation[city] & 0xFFFF);
        hash = World.mix(hash, cityName[city] == null ? 0 : cityName[city].hashCode());
        hash = World.mix(hash, isCapital(city) ? 1 : 0);
        hash = World.mix(hash, cityFoodStock[city]);
        hash = World.mix(hash, cityShieldStock[city]);
        hash = World.mix(hash, (long) cityBuild[city] << 32 | cityConstruction[city] & 0xFFFF);
        hash = World.mix(hash, cityCulture[city]);
        hash = World.mix(hash, (long) cityGovernor[city] << 32 | cityResentment[city] & 0xFFFF);
        hash = World.mix(hash, cityUnrest[city]);
        hash = World.mix(hash, (long) cityLoot[city] << 8 | cityTakenFrom[city] & 0xFF);
        return World.mix(hash, (long) cityFoundedTurn[city] << 8 | cityFounder[city] & 0xFF);
    }

    /** Остаток отпечатка по городу: прежняя культура, национальности и постройки (после торговых видов роскоши). */
    long mixCityTail(long hash, int city, int owners) {
        for (int player = 0; player < owners; player++) {
            hash = World.mix(hash, (long) cityPastCulture[city * owners + player] << 16
                    | cityNationals[city * owners + player] & 0xFFFF);
        }
        long built = 0;
        for (int building = 0; building < buildingCount; building++) {
            built = Bits.get(cityBuildings, city * buildingCount + building) ? built * 31 + building + 1 : built;
        }
        return World.mix(hash, built);
    }

    public int count() {
        return cityCount;
    }


    public int tile(int city) {
        return cityTile[city];
    }


    public int owner(int city) {
        return cityOwner[city];
    }


    public int population(int city) {
        return cityPopulation[city];
    }


    public String name(int city) {
        return cityName[city];
    }


    public boolean isCapital(int city) {
        return (cityCapital[city >>> 6] & 1L << city) != 0;
    }


    /** Еда, накопленная городом на рост. */
    public int foodStock(int city) {
        return cityFoodStock[city];
    }


    public void setFoodStock(int city, int food) {
        cityFoodStock[city] = food;
    }


    /** Щиты, накопленные городом на то, что он строит. */
    public int shieldStock(int city) {
        return cityShieldStock[city];
    }


    public void setShieldStock(int city, int shields) {
        cityShieldStock[city] = shields;
    }


    /** Что город строит: номер типа юнита в {@code unitTypes()} или {@code NONE}. */
    public int build(int city) {
        return cityBuild[city];
    }


    /** Город берётся за юнита; постройку, если строил её, бросает. */
    public void setBuild(int city, int unitType) {
        cityBuild[city] = (short) unitType;
        cityConstruction[city] = (short) NONE;
    }


    /** Культура, накопленная городом. */
    public int culture(int city) {
        return cityCulture[city];
    }


    /** Меняет только число; границы по культуре раздвигает {@code CityBorders.setCulture}. */
    public void setCulture(int city, int culture) {
        cityCulture[city] = culture;
    }


    /** Сколько культуры город накопил при этом игроке, когда тот им владел в последний раз; ноль — не владел. */
    public int pastCulture(int city, int player) {
        return cityPastCulture[city * (playerCount + 1) + player];
    }


    public void setPastCulture(int city, int player, int culture) {
        cityPastCulture[city * (playerCount + 1) + player] = culture;
    }


    /** Постройка, которую город строит: номер в {@code buildings()} или {@code NONE} (тогда он строит юнита). */
    public int construction(int city) {
        return cityConstruction[city];
    }


    /** Город берётся за постройку; юнита он при этом строить перестаёт. */
    public void setConstruction(int city, int building) {
        cityConstruction[city] = (short) building;
        if (building != NONE) {
            cityBuild[city] = (short) NONE;
        }
    }


    /** Что наместник делает в городе за игрока: биты {@link CityGovernor}. */
    public int governor(int city) {
        return cityGovernor[city];
    }


    public void setGovernor(int city, int flags) {
        cityGovernor[city] = (byte) flags;
    }


    /** Сколько ходов город ещё помнит принудительный труд; ноль — обиды нет. */
    public int resentment(int city) {
        return cityResentment[city];
    }


    public void setResentment(int city, int turns) {
        cityResentment[city] = (short) Math.min(Short.MAX_VALUE, Math.max(0, turns));
    }


    /** Сколько жителей города сопротивляется новому владельцу: они не работают и не едят. */
    public int resisters(int city) {
        return cityUnrest[city] & 0xFF;
    }


    /** Держава сопротивляющихся жителей (прежний владелец города); {@code NONE} — сопротивления нет и не ждут. */
    public int resistNation(int city) {
        return (cityUnrest[city] >>> 8 & 0xFF) - 1;
    }


    /** Нынешнему владельцу город достался силой, а не перешёл сам и не основан им. */
    public boolean conquered(int city) {
        return cityLoot[city] > 0;
    }


    /** Сколько золота взял из казны прежнего владельца тот, кто захватил город; ноль — города не брали. */
    public int loot(int city) {
        return Math.max(0, cityLoot[city] - 1);
    }


    /** У кого нынешний владелец отнял город; {@code NONE} — город не взят силой. */
    public int takenFrom(int city) {
        return cityLoot[city] > 0 ? cityTakenFrom[city] : NONE;
    }


    /**
     * Записывает, как город достался владельцу.
     *
     * @param loot добыча захватившего; {@code NONE} — город перешёл сам, без боя
     * @param from у кого город взят
     */
    public void setLoot(int city, int loot, int from) {
        cityLoot[city] = loot < 0 ? 0 : loot + 1;
        cityTakenFrom[city] = (byte) from;
    }


    /** Город взят в этом ходу: кто из жителей станет сопротивляться, решится в конце хода. */
    public boolean unsettled(int city) {
        return (cityUnrest[city] & 1 << 16) != 0;
    }


    /**
     * Записывает сопротивление в городе.
     *
     * @param nation    держава сопротивляющихся; {@code NONE} — никакая
     * @param resisters сколько жителей сопротивляется: не больше жителей этой державы в городе
     * @param unsettled город только что взят, и сопротивление ещё не определено
     */
    public void setResistance(int city, int nation, int resisters, boolean unsettled) {
        int most = nation == NONE ? 0 : Math.min(0xFF, nationals(city, nation));
        cityUnrest[city] = Math.max(0, Math.min(most, resisters)) | (nation + 1) << 8 | (unsettled ? 1 << 16 : 0);
    }


    /** Игрок, основавший город: захват его не меняет. */
    public int founder(int city) {
        return cityFounder[city];
    }


    /** Ход, на котором город основан; у городов сценария — ход его начала. */
    public int foundedTurn(int city) {
        return cityFoundedTurn[city];
    }


    public boolean hasBuilding(int city, int building) {
        return Bits.get(cityBuildings, city * buildingCount + building);
    }


    public void setCapital(int city, boolean capital) {
        if (capital) {
            cityCapital[city >>> 6] |= 1L << city;
        } else {
            cityCapital[city >>> 6] &= ~(1L << city);
        }
    }


    /**
     * Город теряет жителя: сперва чужого (из самой многочисленной чужой национальности), потом своего.
     *
     * @return национальность ушедшего
     */
    public int removeCitizen(int city) {
        int owners = playerCount + 1;
        int row = city * owners;
        int owner = cityOwner[city];
        int from = owner;
        if (resisters(city) > 0) {
            // Сопротивляющиеся убывают первыми.
            from = resistNation(city);
            cityUnrest[city]--;
        } else {
            for (int player = 0; player < owners; player++) {
                if (player != owner && cityNationals[row + player] > (from == owner ? 0 : cityNationals[row + from])) {
                    from = player;
                }
            }
        }
        cityNationals[row + from]--;
        cityPopulation[city]--;
        return from;
    }


    /** В городе прибавляется жителей этой национальности. */
    public void addCitizens(int city, int nation, int count) {
        cityNationals[city * (playerCount + 1) + nation] += (short) count;
        cityPopulation[city] += (short) count;
    }


    /** Чужой житель города становится своим: национальность меняется на державу владельца. */
    public void assimilate(int city, int nation) {
        int row = city * (playerCount + 1);
        if (nation != cityOwner[city] && cityNationals[row + nation] > 0) {
            cityNationals[row + nation]--;
            cityNationals[row + cityOwner[city]]++;
        }
    }


    /** Сколько жителей города родом из державы игрока. */
    public int nationals(int city, int player) {
        return cityNationals[city * (playerCount + 1) + player];
    }


    /**
     * Меняет население города и вместе с ним счёт национальностей: новые жители — державы владельца,
     * убывают сперва чужие (из самой многочисленной чужой национальности), потом свои.
     */
    public void setPopulation(int city, int population) {
        while (cityPopulation[city] > population) {
            removeCitizen(city);
        }
        if (population > cityPopulation[city]) {
            addCitizens(city, cityOwner[city], population - cityPopulation[city]);
        }
    }
}
