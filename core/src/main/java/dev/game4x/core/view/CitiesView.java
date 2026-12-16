package dev.game4x.core.view;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityBorders;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.OccupationRules;
import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.List;

/**
 * Города в снимке: клетка, владелец, население по национальностям, урожай, настроение, культура, постройки,
 * производство, рабочая округа, урожай клеток. Копия на момент снимка ({@link MapSnapshot#cities()}); у снимка
 * одной карты пустая.
 */
public final class CitiesView {
    private static final int NONE = World.NONE;
    private final int playerCount;
    private final int resourceKinds;
    private final int[] cityTile;
    private final byte[] cityOwner;
    private final short[] cityPopulation;
    /** Жители по национальностям: {@code [city * playerCount + player]}. */
    private final short[] cityNationals;
    private final byte[] citySizeLevel;
    /** Урожай города за ход: по три числа на город — еда, щиты, торговля. */
    private final int[] cityYield;
    /** По три числа на город: запас еды, сколько нужно для роста, излишек еды за ход. */
    private final int[] cityGrowth;
    /** По три числа на город: что строит (номер типа юнита или {@link #NONE}), запас щитов, ходов до готовности. */
    private final int[] cityProduction;
    /** Какие типы юнитов город может строить: бит на пару (город, тип). */
    private final long[] cityCanBuild;
    /** Рабочая округа каждого города: по {@link CityWorkers#MAX_WORK_AREA} номеров клеток, лишние — {@link #NONE}. */
    private final int[] cityArea;
    /** Урожай каждой клетки: три байта — еда, щиты, торговля. */
    private final byte[] tileYield;
    private final String[] cityName;
    private final long[] cityCapital;
    private final int[] cityLuxury;
    /** Материк клетки каждого города: по нему клиент говорит, какого пути городу не хватает до столицы. */
    private final short[] cityContinent;
    /**
     * По восемь чисел на город: счастливые, довольные, недовольные, развлекатели; довольные лица от
     * построек и от войск, счастливые лица от роскоши; признаки (бит 0 — беспорядки, бит 1 — праздник).
     */
    private final short[] cityMood;
    /** Что дошло до города по торговой сети: бит на пару (город, ресурс). */
    private final byte[] cityResources;
    /** По три числа на город: недовольные теснотой, недовольные принудительным трудом, поручения наместнику. */
    private final short[] cityCauses;
    /** По два числа на город: колбы и золото за ход. */
    private final int[] cityMoney;
    /** По три числа на город: культура, сколько раз она раздвинула границы, порог следующего расширения. */
    private final int[] cityCulture;
    /** По два числа на город: игрок-основатель и ход основания. */
    private final int[] cityOrigin;
    private final List<BuildingDef> buildings;
    /** Постройки городов и то, что город может строить: по биту на пару (город, постройка). */
    private final long[] cityBuildings;
    private final long[] cityCanConstruct;
    /**
     * По четыре числа на город: постройка, которую он строит (или {@link #NONE}), цена того, что он
     * строит, культура за ход и содержание построек за ход.
     */
    private final int[] cityWorks;
    /** Цена построек для игрока со скидками его цивилизации: [игрок * построек + постройка]. */
    private final int[] playerBuildingCost;

    private CitiesView(WorldMap map, World world, int playerCount, List<UnitDef> unitTypes, PlayersView players) {
        this.playerCount = playerCount;
        this.resourceKinds = map.resourceTypes().size();
        this.unitTypes = unitTypes;
        int tiles = map.grid().tileCount();
        int cities = world == null ? 0 : world.cities().count();
        this.cityTile = new int[cities];
        this.cityOwner = new byte[cities];
        this.cityPopulation = new short[cities];
        this.cityNationals = new short[cities * playerCount];
        this.citySizeLevel = new byte[cities];
        this.cityYield = new int[cities * 3];
        this.cityGrowth = new int[cities * 3];
        this.cityMoney = new int[cities * 2];
        this.cityLuxury = new int[cities];
        this.cityContinent = new short[cities];
        this.cityMood = new short[cities * 8];
        this.cityResources = new byte[cities * resourceKinds];
        this.cityCauses = new short[cities * 7];
        for (int city = 0; city < cities; city++) {
            for (int resource = 0; resource < resourceKinds; resource++) {
                cityResources[city * resourceKinds + resource] =
                        (byte) TradeRules.sources(world, city, resource);
            }
            int causes = MoodRules.causes(world, city);
            cityCauses[city * 7] = (short) (causes & 0xFFFF);
            cityCauses[city * 7 + 1] = (short) (causes >>> 16);
            cityCauses[city * 7 + 2] = (short) world.cities().governor(city);
            cityCauses[city * 7 + 3] = (short) world.cities().resisters(city);
            cityCauses[city * 7 + 4] = (short) world.cities().resistNation(city);
            // Войной с родиной недовольны те из чужих, кто иначе был бы доволен: рождённые довольными.
            int bornContent = Math.max(0, CityWorkers.workingCitizens(world, city) - (causes & 0xFFFF) - (causes >>> 16));
            cityCauses[city * 7 + 5] = (short) Math.min(bornContent, OccupationRules.aggrieved(world, city));
            cityCauses[city * 7 + 6] = (short) Math.min(1000,
                    OccupationRules.flipRisk(world, city) / (OccupationRules.CHANCE_SCALE / 1000));
        }
        this.cityCulture = new int[cities * 3];
        this.cityOrigin = new int[cities * 2];
        this.buildings = world == null ? List.of() : world.buildings();
        this.cityBuildings = Bits.create(Math.max(1, cities * buildings.size()));
        this.cityCanConstruct = Bits.create(Math.max(1, cities * buildings.size()));
        this.cityWorks = new int[cities * 4];
        this.playerBuildingCost = new int[(playerCount + 1) * buildings.size()];
        for (int i = 0; i < playerBuildingCost.length; i++) {
            playerBuildingCost[i] = world.buildingCost(i / buildings.size(), i % buildings.size());
        }
        this.cityProduction = new int[cities * 3];
        this.cityCanBuild = Bits.create(cities * unitTypes.size());
        this.cityArea = new int[cities * CityWorkers.MAX_WORK_AREA];
        java.util.Arrays.fill(cityArea, NONE);
        this.tileYield = new byte[world == null ? 0 : tiles * 3];
        for (int tile = 0; tile < tiles && world != null; tile++) {
            // Прибавки построек (гавань) — того города, что клетку обрабатывает, иначе того, чья она.
            int home = world.tileWorker(tile) != NONE ? world.tileWorker(tile) : world.tileBorderCity(tile);
            boolean bonus = home != NONE && world.cityAt(tile) == NONE;
            tileYield[tile * 3] = (byte) (CityYield.food(world, tile)
                    + (bonus ? BuildingRules.tileBonus(world, home, tile, 0) : 0));
            tileYield[tile * 3 + 1] = (byte) (CityYield.shields(world, tile)
                    + (bonus ? BuildingRules.tileBonus(world, home, tile, 1) : 0));
            tileYield[tile * 3 + 2] = (byte) (CityYield.commerce(world, tile)
                    + (bonus ? BuildingRules.tileBonus(world, home, tile, 2) : 0));
        }
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        this.cityName = new String[cities];
        this.cityCapital = Bits.create(cities);
        for (int city = 0; city < cities; city++) {
            cityTile[city] = world.cities().tile(city);
            cityOwner[city] = (byte) world.cities().owner(city);
            cityPopulation[city] = (short) world.cities().population(city);
            for (int player = 0; player < playerCount; player++) {
                cityNationals[city * playerCount + player] = (short) world.cities().nationals(city, player);
            }
            citySizeLevel[city] = (byte) (world.cities().population(city) <= world.rules().townMaxSize() ? 0
                    : world.cities().population(city) <= world.rules().cityMaxSize() ? 1 : 2);
            cityYield[city * 3] = CityYield.cityFood(world, city);
            cityYield[city * 3 + 1] = CityYield.cityShields(world, city);
            cityYield[city * 3 + 2] = CityYield.cityCommerce(world, city);
            cityLuxury[city] = CityYield.cityLuxury(world, city);
            cityContinent[city] = (short) world.continentOf(world.cities().tile(city));
            long mood = MoodRules.mood(world, city);
            cityMood[city * 8] = (short) MoodRules.happy(mood);
            cityMood[city * 8 + 1] = (short) MoodRules.content(mood);
            cityMood[city * 8 + 2] = (short) MoodRules.unhappy(mood);
            cityMood[city * 8 + 3] = (short) MoodRules.entertainers(mood);
            cityMood[city * 8 + 4] = (short) MoodRules.buildingFaces(world, city);
            cityMood[city * 8 + 5] = (short) MoodRules.policeFaces(world, city);
            cityMood[city * 8 + 6] = (short) MoodRules.luxuryFaces(world, city);
            cityMood[city * 8 + 7] = (short) ((MoodRules.disorder(world, city) ? 1 : 0)
                    | (TradeRules.connected(world, city) ? 4 : 0)
                    | (MoodRules.celebrating(world, city) ? 2 : 0));
            players.addLuxury(world.cities().owner(city), cityLuxury[city]);
            cityMoney[city * 2] = CityYield.cityScience(world, city);
            cityMoney[city * 2 + 1] = CityYield.cityTaxes(world, city);
            cityCulture[city * 3] = world.cities().culture(city);
            cityCulture[city * 3 + 1] = CityBorders.borderLevel(world, city);
            cityCulture[city * 3 + 2] = CityBorders.nextBorderCulture(world, city);
            cityOrigin[city * 2] = world.cities().founder(city);
            cityOrigin[city * 2 + 1] = world.cities().foundedTurn(city);
            cityGrowth[city * 3] = world.cities().foodStock(city);
            cityGrowth[city * 3 + 1] = CityWorkers.growthFood(world, city);
            cityGrowth[city * 3 + 2] = CityYield.cityFoodSurplus(world, city);
            cityProduction[city * 3] = world.cities().build(city);
            cityProduction[city * 3 + 1] = world.cities().shieldStock(city);
            cityProduction[city * 3 + 2] = CityProduction.turnsToBuild(world, city);
            cityWorks[city * 4] = world.cities().construction(city);
            cityWorks[city * 4 + 1] = CityProduction.buildCost(world, city);
            cityWorks[city * 4 + 2] = BuildingRules.cultureGain(world, city);
            cityWorks[city * 4 + 3] = BuildingRules.maintenance(world, city);
            players.addMaintenance(world.cities().owner(city), cityWorks[city * 4 + 3]);
            for (int building = 0; building < buildings.size(); building++) {
                if (world.cities().hasBuilding(city, building)) {
                    Bits.set(cityBuildings, city * buildings.size() + building);
                }
                if (BuildingRules.canConstruct(world, city, building) == BuildingRules.Construct.OK) {
                    Bits.set(cityCanConstruct, city * buildings.size() + building);
                }
            }
            for (int type = 0; type < unitTypes.size(); type++) {
                if (CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                    Bits.set(cityCanBuild, city * unitTypes.size() + type);
                }
            }
            int areaSize = CityWorkers.workArea(world, world.cities().tile(city), area);
            System.arraycopy(area, 0, cityArea, city * CityWorkers.MAX_WORK_AREA, areaSize);
            cityName[city] = world.cities().name(city);
            if (world.cities().isCapital(city)) {
                Bits.set(cityCapital, city);
            }
        }
    }

    private final List<UnitDef> unitTypes;

    static CitiesView of(WorldMap map, World world, int playerCount, List<UnitDef> unitTypes, PlayersView players) {
        return new CitiesView(map, world, playerCount, unitTypes, players);
    }

    public int cityCount() {
        return cityTile.length;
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


    /** Насколько город велик: 0 — посёлок, 1 — город, 2 — мегаполис. */
    public int citySizeLevel(int city) {
        return citySizeLevel[city];
    }


    /** Еда города за ход: клетка под ним и клетки, которые обрабатывают жители. */
    public int cityFood(int city) {
        return cityYield[city * 3];
    }


    public int cityShields(int city) {
        return cityYield[city * 3 + 1];
    }


    public int cityCommerce(int city) {
        return cityYield[city * 3 + 2];
    }


    /** Торговля города, уходящая на развлечения. */
    public int cityLuxury(int city) {
        return cityLuxury[city];
    }


    /** Сколько жителей города счастливы; так же довольные и недовольные. */
    public int cityHappy(int city) {
        return cityMood[city * 8];
    }


    public int cityContent(int city) {
        return cityMood[city * 8 + 1];
    }


    public int cityUnhappy(int city) {
        return cityMood[city * 8 + 2];
    }


    /** Жители, не занятые на клетках: настроения у них нет, каждый развлекает город. */
    /** Сколько жителей города родом из державы игрока; захваченный город хранит жителей прежнего владельца. */
    public int cityNationals(int city, int player) {
        return cityNationals[city * playerCount + player];
    }


    /**
     * Из чьей державы родом житель города по счёту в ряду лиц (счастливые, довольные, недовольные,
     * развлекатели). Настроение считается на город, а не на жителя, поэтому кто из ряда чужой — условность:
     * чужие занимают самые мрачные лица — сперва недовольных, затем довольных, счастливых и развлекателей.
     */
    public int citizenNation(int city, int citizen) {
        int owner = cityOwner(city);
        int happy = cityHappy(city);
        int content = cityContent(city);
        int unhappy = cityUnhappy(city);
        // Сопротивляющиеся — последние в ряду, и держава у них одна.
        if (citizen >= happy + content + unhappy + cityEntertainers(city) && cityCauses[city * 7 + 4] >= 0) {
            return cityCauses[city * 7 + 4];
        }
        // Место жителя в очереди от самого мрачного лица.
        int rank = citizen < happy ? unhappy + content + citizen
                : citizen < happy + content ? unhappy + citizen - happy
                : citizen < happy + content + unhappy ? citizen - happy - content : citizen;
        for (int player = 0; player < playerCount; player++) {
            if (player != owner) {
                rank -= cityNationals[city * playerCount + player];
                if (rank < 0) {
                    return player;
                }
            }
        }
        return owner;
    }


    public int cityEntertainers(int city) {
        return cityMood[city * 8 + 3];
    }


    /** Довольные лица города от построек и чудес; так же от войск в городе. */
    public int cityBuildingFaces(int city) {
        return cityMood[city * 8 + 4];
    }


    public int cityPoliceFaces(int city) {
        return cityMood[city * 8 + 5];
    }


    /** Счастливые лица города от видов роскоши в границах владельца. */
    public int cityLuxuryFaces(int city) {
        return cityMood[city * 8 + 6];
    }


    /** Беспорядки: недовольных больше, чем счастливых; город не даёт щитов и торговли и не копит еду. */
    public boolean cityDisorder(int city) {
        return (cityMood[city * 8 + 7] & 1) != 0;
    }


    /** Город празднует: недовольных нет, счастливых больше, чем довольных. */
    public boolean cityCelebrating(int city) {
        return (cityMood[city * 8 + 7] & 2) != 0;
    }


    /** Материк, на котором стоит город: номер, общий у городов, между которыми можно пройти посуху. */
    public int cityContinent(int city) {
        return cityContinent[city];
    }


    /** Связан ли город торговой сетью со столицей владельца. */
    public boolean cityConnected(int city) {
        return (cityMood[city * 8 + 7] & 4) != 0;
    }


    /** Дошёл ли ресурс (номер в {@link #resourceTypes()}) до города по торговой сети. */
    public boolean cityHasResource(int city, int resource) {
        return cityResources[city * resourceKinds + resource] != 0;
    }


    /** Сколько источников ресурса в торговой сети города. */
    public int cityResourceCount(int city, int resource) {
        return cityResources[city * resourceKinds + resource];
    }


    /** Сколько жителей города недовольны теснотой — до того, как их успокоили. */
    public int cityCrowded(int city) {
        return cityCauses[city * 7];
    }


    /** Сколько жителей города недовольны принудительным трудом — до того, как их успокоили. */
    public int cityResentful(int city) {
        return cityCauses[city * 7 + 1];
    }


    /** Поручения наместнику города: биты {@code CityGovernor}. */
    public int cityGovernor(int city) {
        return cityCauses[city * 7 + 2];
    }


    /** Сколько жителей города сопротивляется новому владельцу: они не работают, в ряду лиц идут последними. */
    public int cityResisters(int city) {
        return cityCauses[city * 7 + 3];
    }


    /** Сколько жителей города недовольны тем, что владелец воюет с их родиной, — до того, как их успокоили. */
    public int cityAggrieved(int city) {
        return cityCauses[city * 7 + 5];
    }


    /** Шанс в тысячных, что город в этот ход уйдёт к сопернику, при нынешнем гарнизоне. */
    public int cityFlipRisk(int city) {
        return cityCauses[city * 7 + 6];
    }


    /** Колбы города за ход. */
    public int cityScience(int city) {
        return cityMoney[city * 2];
    }


    /** Золото города в казну за ход. */
    public int cityTaxes(int city) {
        return cityMoney[city * 2 + 1];
    }


    /** Культура, накопленная городом. */
    public int cityCulture(int city) {
        return cityCulture[city * 3];
    }


    /** Сколько раз культура раздвинула границы города. */
    public int cityBorderLevel(int city) {
        return cityCulture[city * 3 + 1];
    }


    /** Сколько культуры нужно городу до следующего расширения границ; 0 — границы больше не растут. */
    public int cityNextBorderCulture(int city) {
        return cityCulture[city * 3 + 2];
    }


    /** Игрок, основавший город; после захвата это не владелец. */
    public int cityFounder(int city) {
        return cityOrigin[city * 2];
    }


    /** Ход, на котором город основан. */
    public int cityFoundedTurn(int city) {
        return cityOrigin[city * 2 + 1];
    }


    /** Еда, накопленная городом на рост. */
    public int cityFoodStock(int city) {
        return cityGrowth[city * 3];
    }


    /** Сколько еды нужно накопить городу, чтобы вырасти на одного жителя. */
    public int cityGrowthFood(int city) {
        return cityGrowth[city * 3 + 1];
    }


    /** Излишек еды города за ход после того, как жители поели; отрицательный — голод. */
    public int cityFoodSurplus(int city) {
        return cityGrowth[city * 3 + 2];
    }


    /**
     * Юнит, которого город строит: номер типа в {@link #unitTypes()} или {@link World#NONE} — тогда он
     * строит постройку ({@link #cityConstruction}) или ничего.
     */
    public int cityBuild(int city) {
        return cityProduction[city * 3];
    }


    /** Постройки партии; города ссылаются на них номером. */
    public List<BuildingDef> buildings() {
        return buildings;
    }


    public boolean cityHasBuilding(int city, int building) {
        return Bits.get(cityBuildings, city * buildings.size() + building);
    }


    /** Может ли город сейчас строить постройку. */
    public boolean cityCanConstruct(int city, int building) {
        return Bits.get(cityCanConstruct, city * buildings.size() + building);
    }


    /** Постройка, которую город строит: номер в {@link #buildings()} или {@link World#NONE}. */
    public int cityConstruction(int city) {
        return cityWorks[city * 4];
    }


    /** Цена в щитах того, что город строит, — постройки или юнита; -1 — он ничего не строит. */
    public int cityBuildCost(int city) {
        return cityWorks[city * 4 + 1];
    }


    /** Сколько щитов постройка стоит городу: со скидками цивилизации его владельца. */
    public int cityBuildingCost(int city, int building) {
        return playerBuildingCost[cityOwner(city) * buildings.size() + building];
    }


    /** Через сколько ходов город достроил бы постройку, начни он сейчас; -1 — никогда. */
    public int cityConstructionTurns(int city, int building) {
        return CityProduction.turnsToBuild(cityBuildingCost(city, building), cityShieldStock(city), cityShields(city));
    }


    /** Сколько культуры за ход дают городу его постройки. */
    public int cityCultureGain(int city) {
        return cityWorks[city * 4 + 2];
    }


    /** Сколько золота за ход стоит содержание построек города. */
    public int cityMaintenance(int city) {
        return cityWorks[city * 4 + 3];
    }


    /** Щиты, накопленные городом на то, что он строит. */
    public int cityShieldStock(int city) {
        return cityProduction[city * 3 + 1];
    }


    /** Через сколько ходов город достроит то, что строит; -1 — никогда. */
    public int cityBuildTurns(int city) {
        return cityProduction[city * 3 + 2];
    }


    /** Через сколько ходов город построил бы юнита такого типа, начни он сейчас; -1 — никогда. */
    public int cityBuildTurns(int city, int unitType) {
        return CityProduction.turnsToBuild(unitTypes.get(unitType).cost(), cityShieldStock(city), cityShields(city));
    }


    /** Может ли город строить юнита такого типа. */
    public boolean cityCanBuild(int city, int unitType) {
        return Bits.get(cityCanBuild, city * unitTypes.size() + unitType);
    }


    /**
     * Клетки рабочей округи города, включая его собственную.
     *
     * @param out место под {@link CityWorkers#MAX_WORK_AREA} номеров клеток
     * @return сколько клеток записано
     */
    public int cityWorkArea(int city, int[] out) {
        int count = 0;
        for (int i = 0; i < CityWorkers.MAX_WORK_AREA; i++) {
            int tile = cityArea[city * CityWorkers.MAX_WORK_AREA + i];
            if (tile != NONE) {
                out[count++] = tile;
            }
        }
        return count;
    }


    /** Еда клетки за ход; так же щиты и торговля. У снимка одной карты урожая нет. */
    public int tileFood(int tile) {
        return tileYield.length == 0 ? 0 : tileYield[tile * 3];
    }


    public int tileShields(int tile) {
        return tileYield.length == 0 ? 0 : tileYield[tile * 3 + 1];
    }


    public int tileCommerce(int tile) {
        return tileYield.length == 0 ? 0 : tileYield[tile * 3 + 2];
    }


    public String cityName(int city) {
        return cityName[city];
    }


    public boolean isCapital(int city) {
        return Bits.get(cityCapital, city);
    }
}
