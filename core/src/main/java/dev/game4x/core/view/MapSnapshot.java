package dev.game4x.core.view;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CorruptionRules;
import dev.game4x.corruption.Breakdown;
import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.rules.MoodRules;
import dev.game4x.core.rules.OccupationRules;
import dev.game4x.core.rules.TradeRules;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.rules.VictoryRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.List;

/**
 * Граница ядра: то, что видит клиент (рендер, консоль, ИИ). Клиент читает карту только отсюда,
 * а не из {@code core.world}.
 *
 * <p>Снимок показывает всю карту целиком, а туман войны — отдельно: что каждый игрок разведал и видит
 * сейчас ({@link #explored}, {@link #visible}), что помнит о скрытых клетках ({@link #knownImprovements},
 * {@link #knownOwner}) и последние увиденные им города ({@link #rememberedCityAt}). Прятать скрытое — дело
 * клиента: рисовать туман и не показывать чужое под ним.
 */
public final class MapSnapshot {

    /** Номер типа, которого у клетки нет: ровная клетка без высоты, открытая без покрова. */
    public static final int NO_TYPE = WorldMap.NO_TYPE;

    /** «Никто»: ничья клетка, нет города. */
    public static final int NONE = World.NONE;

    private final WorldMap map;
    /** Копии состояния мира на момент снимка; у снимка одной карты — пустые. */
    private final byte[] tileOwner;
    private final short[] tileCity;
    private final short[] tileWorker;
    /** Улучшения клетки (запись в 16 бит, см. {@code Job}). */
    private final short[] tileImprovements;
    private final byte[] unitJob;
    /** Постоянный приказ юнита (номер {@code UnitOrder}) и клетка-цель приказа или {@link #NONE}. */
    private final byte[] unitOrder;
    private final int[] unitGoal;
    private final int moveScale;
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
    private final long[] playerUnitTypes;
    /** Рабочая округа каждого города: по {@link CityRules#MAX_WORK_AREA} номеров клеток, лишние — {@link #NONE}. */
    private final int[] cityArea;
    /** Урожай каждой клетки: три байта — еда, щиты, торговля. */
    private final byte[] tileYield;
    private final String[] cityName;
    private final long[] cityCapital;
    private final int playerCount;
    private final int turn;
    private final List<TechDef> techs;
    private final String[] playerName;
    private final String[] playerLeader;
    /** По шесть чисел на игрока: казна, доход, наука за ход, доля науки, изучаемая технология, ходов до неё. */
    private final int[] playerState;
    /** По два бита на пару (игрок, технология): известна; можно изучать. */
    private final long[] playerTechs;
    /** Ходов до технологии, начни игрок изучать её сейчас: по числу на пару (игрок, технология). */
    private final short[] techTurns;
    /** Место технологии в очереди исследований игрока, с единицы; 0 — не в очереди. */
    private final short[] techQueue;
    private final int[] techCosts;
    private final int[] playerBeakers;
    private final byte[] playerEra;
    /** По два числа на игрока: доля развлечений и сколько торговли на них уходит за ход. */
    private final int[] playerLuxury;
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
    /** По два числа на колонию: клетка и владелец. */
    private final int[] colonies;
    private final List<GovernmentDef> governments;
    /** По два числа на игрока: форма правления (номер в {@link #governments()} или {@link #NONE}) и ходы анархии. */
    private final byte[] playerGovernment;
    /** Коррупция города: разбивка слагаемых, потолок и итог (торговля). */
    private final Breakdown[] cityCorruption;
    /** По два числа на город: потерянные торговля и щиты за ход; по доле waste в десятитысячных — {@link #cityWasteBp}. */
    private final int[] cityLost;
    private final short[] cityWaste;
    /** Сколько торговли каждая держава теряет на коррупцию за ход. */
    private final int[] playerCorruptionLost;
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
    private final int[] playerMaintenance;
    private final List<UnitDef> unitTypes;
    /** Копии данных юнитов по номеру юнита; тип {@link #NONE} — номер свободен. */
    private final short[] unitType;
    private final byte[] unitOwner;
    private final byte[] unitNation;
    private final int[] unitTile;
    private final short[] unitHitPoints;
    /** По два байта на юнита: полное здоровье и уровень опыта. */
    private final byte[] unitExperience;
    private final List<String> experienceNames;
    private final short[] unitMoves;
    private final int[] unitNext;
    /** Корабль, на борту которого юнит, или {@link #NONE}. */
    private final int[] unitCarrier;
    private final int[] tileFirstUnit;
    /** Клетки лагерей варваров. */
    private final int[] campTile;
    /** Победа: клетки точек победы и кто их держит; по игроку — очки, счёт и биты {@code OUT_*}. */
    private final int[] victoryTile;
    private final byte[] victoryHolder;
    private final int[] playerPoints;
    private final int[] playerScore;
    /** Части космического корабля по игроку и сколько их нужно всего (ноль — корабля в правилах нет). */
    private final int[] playerSpaceship;
    private final int spaceshipNeeded;
    private final byte[] playerOutcome;
    private final VictoryParams victory;
    private final byte win;
    private final int winner;
    private final int turnsLeft;
    private static final int OUT_DEFEATED = 1;
    private static final int OUT_WON = 2;
    private static final int OUT_IN_GAME = 4;
    /** Отношения по паре игроков {@code [player * playerCount + other]}: биты {@code REL_*}. */
    private final byte[] relations;
    /** Отношение игрока к другому в очках ({@code AttitudeRules.attitude}) и его ярлык: {@code [player * playerCount + other]}. */
    private final short[] attitude;
    private final byte[] attitudeLevel;
    /** Действующие сделки подряд: стороны, сколько ходов ещё обязательна, пункты (см. {@code DealRules.item}). */
    private final byte[] dealFirst;
    private final byte[] dealSecond;
    private final short[] dealTurnsLeft;
    private final long[][] dealItems;
    /** Номер сделки в мире: по нему её отменяют ({@code DealRules.cancel}). */
    private final int[] dealNumber;

    private static final int REL_CONTACT = 1;
    private static final int REL_WAR = 2;
    /** Посольство игрока у другого (направленное). */
    private static final int REL_EMBASSY = 4;
    private static final int REL_PASSAGE = 8;
    private static final int REL_PROTECTION = 16;
    /** Игрок срывал сделку с другим (направленное). */
    private static final int REL_BROKE = 32;
    /** Война или мир пары заданы сценарием навсегда. */
    private static final int REL_LOCKED = 64;

    /** Обзор: есть ли туман; бит на пару (игрок, клетка) — разведана, видна сейчас. */
    private final boolean fog;
    private final long[] explored;
    private final long[] visible;
    /** Что игрок знает о клетке: улучшения и владелец (видимой — настоящие, скрытой — запомненные). */
    private final short[] knownImprovements;
    private final byte[] knownOwner;
    /** Запомненные города по возрастанию ключа {@code player * tiles + tile}. */
    private final int[] memoryKey;
    private final byte[] memoryOwner;
    private final short[] memorySize;
    private final byte[] memorySizeLevel;
    private final String[] memoryName;

    private MapSnapshot(WorldMap map, World world) {
        this.map = map;
        int tileCount = map.grid().tileCount();
        this.fog = world != null && world.fog();
        int players = fog ? world.playerCount() : 0;
        this.explored = Bits.create(players * tileCount);
        this.visible = Bits.create(players * tileCount);
        this.knownImprovements = new short[players * tileCount];
        this.knownOwner = new byte[players * tileCount];
        for (int player = 0; player < players; player++) {
            for (int tile = 0, at = player * tileCount; tile < tileCount; tile++, at++) {
                if (world.explored(player, tile)) {
                    Bits.set(explored, at);
                }
                if (world.visible(player, tile)) {
                    Bits.set(visible, at);
                }
                knownImprovements[at] = (short) world.knownImprovements(player, tile);
                knownOwner[at] = (byte) world.knownOwner(player, tile);
            }
        }
        int memories = fog ? world.cityMemoryCount() : 0;
        long[] order = new long[memories];
        for (int memory = 0; memory < memories; memory++) {
            order[memory] = (long) (world.cityMemoryPlayer(memory) * tileCount + world.cityMemoryTile(memory)) << 32
                    | memory;
        }
        java.util.Arrays.sort(order);
        this.memoryKey = new int[memories];
        this.memoryOwner = new byte[memories];
        this.memorySize = new short[memories];
        this.memorySizeLevel = new byte[memories];
        this.memoryName = new String[memories];
        for (int n = 0; n < memories; n++) {
            int memory = (int) order[n];
            memoryKey[n] = (int) (order[n] >>> 32);
            memoryOwner[n] = (byte) world.cityMemoryOwner(memory);
            memorySize[n] = (short) world.cityMemorySize(memory);
            memorySizeLevel[n] = (byte) (memorySize[n] <= world.rules().townMaxSize() ? 0
                    : memorySize[n] <= world.rules().cityMaxSize() ? 1 : 2);
            memoryName[n] = world.cityMemoryName(memory);
        }
        this.campTile = new int[world == null ? 0 : world.campCount()];
        for (int camp = 0; camp < campTile.length; camp++) {
            campTile[camp] = world.campTile(camp);
        }
        int tiles = map.grid().tileCount();
        int cities = world == null ? 0 : world.cityCount();
        this.playerCount = world == null ? 0 : world.playerCount();
        this.victory = world == null ? VictoryParams.NONE : world.rules().victory();
        this.victoryTile = world == null ? new int[0] : world.victoryLocations().clone();
        this.victoryHolder = new byte[victoryTile.length];
        for (int i = 0; i < victoryTile.length; i++) {
            victoryHolder[i] = (byte) VictoryRules.holder(world, victoryTile[i]);
        }
        this.playerPoints = new int[playerCount];
        this.playerScore = new int[playerCount];
        this.playerOutcome = new byte[playerCount];
        this.playerSpaceship = new int[playerCount];
        this.spaceshipNeeded = world == null ? 0 : BuildingRules.spaceshipNeeded(world);
        for (int player = 0; player < playerCount; player++) {
            playerSpaceship[player] = spaceshipNeeded == 0 ? 0 : BuildingRules.spaceshipBuilt(world, player);
            playerPoints[player] = VictoryRules.points(world, player);
            playerScore[player] = VictoryRules.score(world, player);
            playerOutcome[player] = (byte) ((world.playerDefeated(player) ? OUT_DEFEATED : 0)
                    | (VictoryRules.won(world, player) ? OUT_WON : 0)
                    | (VictoryRules.inGame(world, player) ? OUT_IN_GAME : 0));
        }
        this.win = (byte) (world == null ? 0 : VictoryRules.win(world).ordinal());
        this.winner = world == null ? World.NONE : world.winner();
        this.turnsLeft = world == null ? -1 : VictoryRules.turnsLeft(world);
        this.relations = new byte[playerCount * playerCount];
        this.attitude = new short[playerCount * playerCount];
        this.attitudeLevel = new byte[playerCount * playerCount];
        for (int player = 0; player < playerCount; player++) {
            for (int other = 0; other < playerCount; other++) {
                if (other != player) {
                    relations[player * playerCount + other] = (byte) (
                            (world.hasContact(player, other) ? REL_CONTACT : 0)
                            | (world.atWar(player, other) ? REL_WAR : 0)
                            | (world.hasEmbassy(player, other) ? REL_EMBASSY : 0)
                            | (DiplomacyRules.rightOfPassage(world, player, other) ? REL_PASSAGE : 0)
                            | (DiplomacyRules.mutualProtection(world, player, other) ? REL_PROTECTION : 0)
                            | (world.brokeDeal(player, other) ? REL_BROKE : 0)
                            | (world.relationLocked(player, other) ? REL_LOCKED : 0));
                    attitude[player * playerCount + other] = (short) AttitudeRules.attitude(world, player, other);
                    attitudeLevel[player * playerCount + other] =
                            (byte) AttitudeRules.level(world, player, other).ordinal();
                }
            }
        }
        int deals = 0;
        for (int deal = 0; world != null && deal < world.dealSlots(); deal++) {
            deals += world.dealExists(deal) ? 1 : 0;
        }
        this.dealFirst = new byte[deals];
        this.dealSecond = new byte[deals];
        this.dealTurnsLeft = new short[deals];
        this.dealItems = new long[deals][];
        this.dealNumber = new int[deals];
        for (int deal = 0, n = 0; n < deals; deal++) {
            if (world.dealExists(deal)) {
                dealNumber[n] = deal;
                dealFirst[n] = (byte) world.dealFirst(deal);
                dealSecond[n] = (byte) world.dealSecond(deal);
                dealTurnsLeft[n] = (short) DealRules.turnsLeft(world, deal);
                dealItems[n++] = world.dealItems(deal).clone();
            }
        }
        this.turn = world == null ? 0 : world.turn();
        this.techs = world == null ? List.of() : world.techs();
        this.playerName = new String[playerCount];
        this.playerLeader = new String[playerCount];
        this.playerState = new int[playerCount * 6];
        this.playerTechs = Bits.create(Math.max(1, playerCount * techs.size() * 2));
        this.techTurns = new short[playerCount * techs.size()];
        this.techQueue = new short[playerCount * techs.size()];
        this.techCosts = new int[techs.size()];
        this.playerBeakers = new int[playerCount];
        this.playerEra = new byte[playerCount];
        this.playerLuxury = new int[playerCount * 2];
        for (int tech = 0; tech < techs.size(); tech++) {
            techCosts[tech] = ResearchRules.cost(world, tech);
        }
        for (int player = 0; player < playerCount; player++) {
            playerName[player] = world.playerCiv(player) == null ? "Player " + (player + 1)
                    : world.playerCiv(player).name();
            playerLeader[player] = world.playerCiv(player) == null ? "" : world.playerCiv(player).leader();
            int research = world.playerResearch(player);
            playerBeakers[player] = world.playerBeakers(player);
            playerEra[player] = (byte) ResearchRules.era(world, player);
            playerLuxury[player * 2] = world.playerLuxuryRate(player);
            playerState[player * 6] = world.playerGold(player);
            playerState[player * 6 + 1] = ResearchRules.income(world, player);
            playerState[player * 6 + 2] = ResearchRules.science(world, player);
            playerState[player * 6 + 3] = world.playerScienceRate(player);
            playerState[player * 6 + 4] = research;
            playerState[player * 6 + 5] = research == NONE ? 0 : ResearchRules.turnsLeft(world, player, research);
            for (int i = 0, place = 0; i < world.researchQueueLength(player); i++) {
                int tech = world.researchQueued(player, i);
                if (!world.knows(player, tech)) {
                    techQueue[player * techs.size() + tech] = (short) ++place;
                }
            }
            for (int tech = 0; tech < techs.size(); tech++) {
                int at = (player * techs.size() + tech) * 2;
                if (world.knows(player, tech)) {
                    Bits.set(playerTechs, at);
                } else if (ResearchRules.canResearch(world, player, tech)) {
                    Bits.set(playerTechs, at + 1);
                    techTurns[player * techs.size() + tech] = (short) ResearchRules.turnsLeft(world, player, tech);
                }
            }
        }
        this.unitTypes = world == null ? List.of() : world.unitTypes();
        this.playerUnitTypes = Bits.create(Math.max(1, playerCount * unitTypes.size()));
        for (int player = 0; player < playerCount; player++) {
            for (int type = 0; type < unitTypes.size(); type++) {
                if (CityRules.availableTo(world, player, type)) {
                    Bits.set(playerUnitTypes, player * unitTypes.size() + type);
                }
            }
        }
        int units = world == null ? 0 : world.unitSlots();
        this.unitType = new short[units];
        this.unitOwner = new byte[units];
        this.unitTile = new int[units];
        this.unitHitPoints = new short[units];
        this.unitExperience = new byte[units * 2];
        this.experienceNames = world == null ? List.of()
                : world.rules().experience().stream().map(dev.game4x.core.data.ExperienceLevel::name).toList();
        this.unitMoves = new short[units];
        this.unitNext = new int[units];
        this.unitCarrier = new int[units];
        this.unitNation = new byte[units];
        this.tileFirstUnit = new int[map.grid().tileCount()];
        for (int unit = 0; unit < units; unit++) {
            boolean exists = world.unitExists(unit);
            unitType[unit] = (short) (exists ? world.unitTypeIndex(unit) : NONE);
            unitOwner[unit] = (byte) (exists ? world.unitOwner(unit) : NONE);
            unitNation[unit] = (byte) (exists ? world.unitNation(unit) : NONE);
            unitTile[unit] = exists ? world.unitTile(unit) : NONE;
            unitHitPoints[unit] = (short) (exists ? world.unitHitPoints(unit) : 0);
            unitExperience[unit * 2] = (byte) (exists ? world.unitMaxHitPoints(unit) : 0);
            unitExperience[unit * 2 + 1] = (byte) (exists ? world.unitLevel(unit) : 0);
            unitMoves[unit] = (short) (exists ? world.unitMoves(unit) : 0);
            unitNext[unit] = exists ? world.nextUnit(unit) : NONE;
            unitCarrier[unit] = exists ? world.unitCarrier(unit) : NONE;
        }
        for (int tile = 0; tile < tileFirstUnit.length; tile++) {
            tileFirstUnit[tile] = world == null ? NONE : world.firstUnitAt(tile);
        }
        this.tileOwner = new byte[tiles];
        this.tileCity = new short[tiles];
        this.tileWorker = new short[tiles];
        this.tileImprovements = new short[world == null ? 0 : tiles];
        this.unitJob = new byte[units];
        this.unitOrder = new byte[units];
        this.unitGoal = new int[units];
        this.moveScale = world == null ? 1 : world.moveScale();
        for (int tile = 0; tile < tiles && world != null; tile++) {
            tileImprovements[tile] = (short) world.tileImprovements(tile);
        }
        for (int unit = 0; unit < units; unit++) {
            unitJob[unit] = (byte) (world.unitExists(unit) ? world.unitJob(unit) : 0);
            unitOrder[unit] = (byte) (world.unitExists(unit) ? world.unitOrder(unit) : 0);
            unitGoal[unit] = world.unitExists(unit) ? world.unitGoal(unit) : NONE;
        }
        this.cityTile = new int[cities];
        this.cityOwner = new byte[cities];
        this.cityPopulation = new short[cities];
        this.cityNationals = new short[cities * playerCount];
        this.citySizeLevel = new byte[cities];
        this.cityYield = new int[cities * 3];
        this.cityGrowth = new int[cities * 3];
        this.cityMoney = new int[cities * 2];
        this.cityCorruption = new Breakdown[cities];
        this.cityLost = new int[cities * 2];
        this.cityWaste = new short[cities];
        this.playerCorruptionLost = new int[playerCount];
        this.cityLuxury = new int[cities];
        this.cityContinent = new short[cities];
        this.cityMood = new short[cities * 8];
        this.cityResources = new byte[cities * map.resourceTypes().size()];
        this.cityCauses = new short[cities * 7];
        for (int city = 0; city < cities; city++) {
            for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
                cityResources[city * map.resourceTypes().size() + resource] =
                        (byte) TradeRules.sources(world, city, resource);
            }
            int causes = MoodRules.causes(world, city);
            cityCauses[city * 7] = (short) (causes & 0xFFFF);
            cityCauses[city * 7 + 1] = (short) (causes >>> 16);
            cityCauses[city * 7 + 2] = (short) world.cityGovernor(city);
            cityCauses[city * 7 + 3] = (short) world.cityResisters(city);
            cityCauses[city * 7 + 4] = (short) world.cityResistNation(city);
            // Войной с родиной недовольны те из чужих, кто иначе был бы доволен: рождённые довольными.
            int bornContent = Math.max(0, CityRules.workingCitizens(world, city) - (causes & 0xFFFF) - (causes >>> 16));
            cityCauses[city * 7 + 5] = (short) Math.min(bornContent, OccupationRules.aggrieved(world, city));
            cityCauses[city * 7 + 6] = (short) Math.min(1000,
                    OccupationRules.flipRisk(world, city) / (OccupationRules.CHANCE_SCALE / 1000));
        }
        this.governments = world == null ? List.of() : world.rules().governments();
        this.playerGovernment = new byte[playerCount * 2];
        for (int player = 0; player < playerCount; player++) {
            playerGovernment[player * 2] = (byte) world.playerGovernment(player);
            playerGovernment[player * 2 + 1] = (byte) world.playerAnarchy(player);
        }
        this.colonies = new int[world == null ? 0 : world.colonyCount() * 2];
        for (int colony = 0; colony * 2 < colonies.length; colony++) {
            colonies[colony * 2] = world.colonyTile(colony);
            colonies[colony * 2 + 1] = world.colonyOwner(colony);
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
        this.playerMaintenance = new int[playerCount];
        this.cityProduction = new int[cities * 3];
        this.cityCanBuild = Bits.create(cities * unitTypes.size());
        this.cityArea = new int[cities * CityRules.MAX_WORK_AREA];
        java.util.Arrays.fill(cityArea, NONE);
        this.tileYield = new byte[world == null ? 0 : tiles * 3];
        for (int tile = 0; tile < tiles && world != null; tile++) {
            // Прибавки построек (гавань) — того города, что клетку обрабатывает, иначе того, чья она.
            int home = world.tileWorker(tile) != NONE ? world.tileWorker(tile) : world.tileBorderCity(tile);
            boolean bonus = home != NONE && world.cityAt(tile) == NONE;
            tileYield[tile * 3] = (byte) (CityRules.food(world, tile)
                    + (bonus ? BuildingRules.tileBonus(world, home, tile, 0) : 0));
            tileYield[tile * 3 + 1] = (byte) (CityRules.shields(world, tile)
                    + (bonus ? BuildingRules.tileBonus(world, home, tile, 1) : 0));
            tileYield[tile * 3 + 2] = (byte) (CityRules.commerce(world, tile)
                    + (bonus ? BuildingRules.tileBonus(world, home, tile, 2) : 0));
        }
        int[] area = new int[CityRules.MAX_WORK_AREA];
        this.cityName = new String[cities];
        this.cityCapital = Bits.create(cities);
        for (int tile = 0; tile < tiles; tile++) {
            tileOwner[tile] = (byte) (world == null ? NONE : world.tileOwner(tile));
            tileCity[tile] = (short) (world == null ? NONE : world.cityAt(tile));
            tileWorker[tile] = (short) (world == null ? NONE : world.tileWorker(tile));
        }
        for (int city = 0; city < cities; city++) {
            cityTile[city] = world.cityTile(city);
            cityOwner[city] = (byte) world.cityOwner(city);
            cityPopulation[city] = (short) world.cityPopulation(city);
            for (int player = 0; player < playerCount; player++) {
                cityNationals[city * playerCount + player] = (short) world.cityNationals(city, player);
            }
            citySizeLevel[city] = (byte) (world.cityPopulation(city) <= world.rules().townMaxSize() ? 0
                    : world.cityPopulation(city) <= world.rules().cityMaxSize() ? 1 : 2);
            cityYield[city * 3] = CityRules.cityFood(world, city);
            cityYield[city * 3 + 1] = CityRules.cityShields(world, city);
            cityYield[city * 3 + 2] = CityRules.cityCommerce(world, city);
            cityLuxury[city] = CityRules.cityLuxury(world, city);
            cityContinent[city] = (short) world.continentOf(world.cityTile(city));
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
                    | (MoodRules.celebration(world, city) ? 2 : 0));
            playerLuxury[world.cityOwner(city) * 2 + 1] += cityLuxury[city];
            cityCorruption[city] = CorruptionRules.breakdown(world, city);
            cityLost[city * 2] = CityRules.commerceLost(world, city);
            cityLost[city * 2 + 1] = CityRules.shieldsLost(world, city);
            cityWaste[city] = (short) Math.min(Short.MAX_VALUE, CorruptionRules.wasteBp(world, city));
            if (world.cityOwner(city) < playerCount) {
                playerCorruptionLost[world.cityOwner(city)] += cityLost[city * 2];
            }
            cityMoney[city * 2] = CityRules.cityScience(world, city);
            cityMoney[city * 2 + 1] = CityRules.cityTaxes(world, city);
            cityCulture[city * 3] = world.cityCulture(city);
            cityCulture[city * 3 + 1] = CityRules.borderLevel(world, city);
            cityCulture[city * 3 + 2] = CityRules.nextBorderCulture(world, city);
            cityOrigin[city * 2] = world.cityFounder(city);
            cityOrigin[city * 2 + 1] = world.cityFoundedTurn(city);
            cityGrowth[city * 3] = world.cityFoodStock(city);
            cityGrowth[city * 3 + 1] = CityRules.growthFood(world, city);
            cityGrowth[city * 3 + 2] = CityRules.cityFoodSurplus(world, city);
            cityProduction[city * 3] = world.cityBuild(city);
            cityProduction[city * 3 + 1] = world.cityShieldStock(city);
            cityProduction[city * 3 + 2] = CityRules.turnsToBuild(world, city);
            cityWorks[city * 4] = world.cityConstruction(city);
            cityWorks[city * 4 + 1] = CityRules.buildCost(world, city);
            cityWorks[city * 4 + 2] = BuildingRules.cultureGain(world, city);
            cityWorks[city * 4 + 3] = BuildingRules.maintenance(world, city);
            playerMaintenance[world.cityOwner(city)] += cityWorks[city * 4 + 3];
            for (int building = 0; building < buildings.size(); building++) {
                if (world.hasBuilding(city, building)) {
                    Bits.set(cityBuildings, city * buildings.size() + building);
                }
                if (BuildingRules.canConstruct(world, city, building) == BuildingRules.Construct.OK) {
                    Bits.set(cityCanConstruct, city * buildings.size() + building);
                }
            }
            for (int type = 0; type < unitTypes.size(); type++) {
                if (CityRules.canBuild(world, city, type) == CityRules.Build.OK) {
                    Bits.set(cityCanBuild, city * unitTypes.size() + type);
                }
            }
            int areaSize = CityRules.workArea(world, world.cityTile(city), area);
            System.arraycopy(area, 0, cityArea, city * CityRules.MAX_WORK_AREA, areaSize);
            cityName[city] = world.cityName(city);
            if (world.isCapital(city)) {
                Bits.set(cityCapital, city);
            }
        }
    }

    /** Снимок одной карты, без городов и территории. */
    public static MapSnapshot of(WorldMap map) {
        return new MapSnapshot(map, null);
    }

    /**
     * Снимок мира на этот момент: карта общая (она неизменяема), города и территория копируются,
     * поэтому дальнейшие изменения мира в снимке не видны.
     */
    public static MapSnapshot of(World world) {
        return new MapSnapshot(world.map(), world);
    }

    // ---- Дипломатия

    private boolean relation(int player, int other, int bit) {
        return player != other && (relations[player * playerCount + other] & bit) != 0;
    }

    /** Знакомы ли игроки (варвары в снимке дипломатии не участвуют). */
    public boolean hasContact(int player, int other) {
        return relation(player, other, REL_CONTACT);
    }

    /** Записана ли война между игроками; с варварами воюют все и всегда. */
    public boolean atWar(int player, int other) {
        return relation(player, other, REL_WAR);
    }

    /** Есть ли у игрока посольство в столице другого. */
    public boolean hasEmbassy(int player, int host) {
        return relation(player, host, REL_EMBASSY);
    }

    public boolean rightOfPassage(int player, int other) {
        return relation(player, other, REL_PASSAGE);
    }

    public boolean mutualProtection(int player, int other) {
        return relation(player, other, REL_PROTECTION);
    }

    /** Помнит ли другой, что игрок сорвал с ним сделку до срока (обида ещё не сошла). */
    public boolean brokeDeal(int player, int other) {
        return relation(player, other, REL_BROKE);
    }

    /** Отношение игрока к другому в очках: выше нуля — хорошее; к себе — ноль. */
    public int attitude(int player, int other) {
        return player == other ? 0 : attitude[player * playerCount + other];
    }

    /** Ярлык отношения игрока к другому; к себе — {@link AttitudeRules.Level#CAUTIOUS}. */
    public AttitudeRules.Level attitudeLevel(int player, int other) {
        return player == other ? AttitudeRules.Level.CAUTIOUS
                : AttitudeRules.Level.values()[attitudeLevel[player * playerCount + other]];
    }

    /** Заданы ли отношения пары сценарием навсегда: ни войны объявить, ни помириться. */
    public boolean relationLocked(int player, int other) {
        return relation(player, other, REL_LOCKED);
    }

    /** Союзники ли двое против цели. */
    public boolean allied(int player, int other, int target) {
        for (int deal = 0; deal < dealFirst.length; deal++) {
            if ((dealFirst[deal] == player && dealSecond[deal] == other
                    || dealFirst[deal] == other && dealSecond[deal] == player)) {
                for (long item : dealItems[deal]) {
                    if (DealRules.kind(item) == DealRules.Kind.ALLIANCE && DealRules.arg(item) == target) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Сколько действующих сделок; в снимке они идут подряд, без пропусков. */
    public int dealCount() {
        return dealFirst.length;
    }

    /** Номер сделки в мире — для отмены. */
    public int dealNumber(int deal) {
        return dealNumber[deal];
    }

    /** Первая сторона сделки — предложившая. */
    public int dealFirst(int deal) {
        return dealFirst[deal];
    }

    public int dealSecond(int deal) {
        return dealSecond[deal];
    }

    /** Сколько ходов сделка ещё обязательна; ноль — её можно отменить без срыва. */
    public int dealTurnsLeft(int deal) {
        return dealTurnsLeft[deal];
    }

    public int dealItemCount(int deal) {
        return dealItems[deal].length;
    }

    /** Действующий пункт сделки; разбирать — {@code DealRules.kind/giver/arg/amount}. */
    public long dealItem(int deal, int index) {
        return dealItems[deal][index];
    }

    // ---- Ход и юниты

    /** Номер хода, с единицы; 0 у снимка одной карты. */
    public int turn() {
        return turn;
    }

    /** Типы юнитов партии; юниты ссылаются на них номером. */
    public List<UnitDef> unitTypes() {
        return unitTypes;
    }

    /** Верхняя граница номеров юнитов; среди них бывают свободные, см. {@link #unitExists}. */
    public int unitSlots() {
        return unitType.length;
    }

    public boolean unitExists(int unit) {
        return unit >= 0 && unit < unitType.length && unitType[unit] != NONE;
    }

    public UnitDef unitDef(int unit) {
        return unitTypes.get(unitType[unit]);
    }

    /** Номер типа юнита в {@link #unitTypes()}. */
    public int unitTypeIndex(int unit) {
        return unitType[unit];
    }

    public int unitOwner(int unit) {
        return unitOwner[unit];
    }

    /** Национальность юнита: держава, в которой он появился; у захваченного она не владельца. */
    public int unitNation(int unit) {
        return unitNation[unit];
    }

    /**
     * Номер, под которым юнитами владеют варвары: следующий за последним игроком. Данных игрока
     * (имя, казна, наука) под этим номером в снимке нет.
     */
    public int barbarianPlayer() {
        return playerCount;
    }

    /** Сколько в мире лагерей варваров. */
    public int campCount() {
        return campTile.length;
    }

    /** Клетка лагеря по его номеру в этом снимке. */
    public int campTile(int camp) {
        return campTile[camp];
    }

    // ---- Победа

    /** Условия победы и режимы партии. */
    public VictoryParams victory() {
        return victory;
    }

    public int victoryLocationCount() {
        return victoryTile.length;
    }

    /** Клетка точки победы по её номеру. */
    public int victoryLocationTile(int location) {
        return victoryTile[location];
    }

    /** Кто держит точку победы: игрок, чей юнит с защитой на ней стоит, или {@link World#NONE}. */
    public int victoryLocationHolder(int location) {
        return victoryHolder[location];
    }

    /** Очки победы игрока вместе с союзниками по коалиции. */
    public int playerPoints(int player) {
        return playerPoints[player];
    }

    /** Сколько частей космического корабля у игрока: по каждому виду не больше нужного. */
    public int playerSpaceship(int player) {
        return playerSpaceship[player];
    }

    /** Сколько частей нужно кораблю; ноль — корабля в правилах нет. */
    public int spaceshipNeeded() {
        return spaceshipNeeded;
    }

    /** Счёт игрока вместе с союзниками по коалиции: им решается победа по времени без очков победы. */
    public int playerScore(int player) {
        return playerScore[player];
    }

    /** Выбыл ли игрок из партии. */
    public boolean playerDefeated(int player) {
        return (playerOutcome[player] & OUT_DEFEATED) != 0;
    }

    /** В партии ли игрок: был в ней и не выбыл. */
    public boolean playerInGame(int player) {
        return (playerOutcome[player] & OUT_IN_GAME) != 0;
    }

    /** Выиграл ли игрок: он победитель или в одной коалиции с ним. */
    public boolean playerWon(int player) {
        return (playerOutcome[player] & OUT_WON) != 0;
    }

    /** Чем выиграна партия; {@link VictoryRules.Win#NONE} — она ещё идёт. */
    public VictoryRules.Win win() {
        return VictoryRules.Win.values()[win];
    }

    /** Победитель партии или {@link World#NONE}. */
    public int winner() {
        return winner;
    }

    /** Сколько ходов осталось до предела; -1 — предела нет. */
    public int turnsLeft() {
        return turnsLeft;
    }

    public int unitTile(int unit) {
        return unitTile[unit];
    }

    /** Работа, которой занят юнит, или {@code null}, если он свободен. */
    public Job unitJob(int unit) {
        return Job.of(unitJob[unit]);
    }

    /** Постоянный приказ юнита; {@link UnitOrder#NONE} — приказа нет. */
    public UnitOrder unitOrder(int unit) {
        return UnitOrder.values()[unitOrder[unit]];
    }

    /** Клетка, к которой юнит идёт по приказу, или {@link #NONE}. */
    public int unitGoal(int unit) {
        return unitGoal[unit];
    }

    /** Есть ли на клетке улучшение. */
    public boolean hasImprovement(int tile, Job job) {
        return tileImprovements.length > 0 && job.in(tileImprovements[tile] & 0xFFFF);
    }

    /** Во сколько раз очки из {@link #unitMoves} мельче очков движения из описания юнита. */
    public int moveScale() {
        return moveScale;
    }

    public int unitMaxHitPoints(int unit) {
        return unitExperience[unit * 2] & 0xFF;
    }

    /** Название уровня боевого опыта юнита; пустая строка, если опыта в правилах нет. */
    public String unitLevelName(int unit) {
        int level = unitExperience[unit * 2 + 1];
        return level < experienceNames.size() ? experienceNames.get(level) : "";
    }

    public int unitHitPoints(int unit) {
        return unitHitPoints[unit];
    }

    /** Сколько очков движения осталось у юнита в этом ходу. */
    public int unitMoves(int unit) {
        return unitMoves[unit];
    }

    /** Первый юнит на клетке или {@link #NONE}; остальные — по {@link #nextUnit}. */
    public int firstUnitAt(int tile) {
        return tileFirstUnit[tile];
    }

    public int nextUnit(int unit) {
        return unitNext[unit];
    }

    /** Корабль, на борту которого юнит, или {@link #NONE}: груз стоит на клетке корабля, в его стопке. */
    public int unitCarrier(int unit) {
        return unitCarrier[unit];
    }

    // ---- Обзор: туман войны

    /** Есть ли в партии туман войны. Без него {@link #explored} и {@link #visible} — всегда да. */
    public boolean fog() {
        return fog;
    }

    private boolean tracked(int player) {
        return fog && player >= 0 && player < playerCount;
    }

    /** Разведал ли игрок клетку. Без тумана, для варваров и «никого» — да. */
    public boolean explored(int player, int tile) {
        return !tracked(player) || Bits.get(explored, player * map.grid().tileCount() + tile);
    }

    /** Видит ли игрок клетку сейчас. Без тумана, для варваров и «никого» — да. */
    public boolean visible(int player, int tile) {
        return !tracked(player) || Bits.get(visible, player * map.grid().tileCount() + tile);
    }

    /**
     * Улучшения клетки (запись {@code Job}), какими их знает игрок: на видимой — настоящие, на скрытой —
     * какими он их видел последний раз, на неразведанной — никаких.
     */
    public int knownImprovements(int player, int tile) {
        if (!tracked(player)) {
            return tileImprovements.length == 0 ? 0 : tileImprovements[tile] & 0xFFFF;
        }
        return knownImprovements[player * map.grid().tileCount() + tile] & 0xFFFF;
    }

    /** Знает ли игрок об улучшении на клетке (см. {@link #knownImprovements}). */
    public boolean knowsImprovement(int player, int tile, Job job) {
        return job.in(knownImprovements(player, tile));
    }

    /** Чья клетка, насколько знает игрок: на скрытой — чьей была, когда он её видел; не знает — {@link #NONE}. */
    public int knownOwner(int player, int tile) {
        return tracked(player) ? knownOwner[player * map.grid().tileCount() + tile] : tileOwner[tile];
    }

    /**
     * Город, который игрок помнит на скрытой клетке: номер записи для {@code rememberedCity*} или {@link #NONE}.
     * На видимой клетке памяти нет — там настоящий город ({@link #cityAt}); на скрытой настоящий город
     * игроку не виден: он мог вырасти, перейти к другому или исчезнуть.
     */
    public int rememberedCityAt(int player, int tile) {
        if (!tracked(player)) {
            return NONE;
        }
        int at = java.util.Arrays.binarySearch(memoryKey, player * map.grid().tileCount() + tile);
        return at < 0 ? NONE : at;
    }

    /** Сколько записей о запомненных городах у всех игроков; записи упорядочены по игроку и клетке. */
    public int rememberedCityCount() {
        return memoryKey.length;
    }

    /** Чья это память. */
    public int rememberedCityPlayer(int memory) {
        return memoryKey[memory] / map.grid().tileCount();
    }

    public int rememberedCityTile(int memory) {
        return memoryKey[memory] % map.grid().tileCount();
    }

    /** Чьим город был, когда игрок видел его последний раз. */
    public int rememberedCityOwner(int memory) {
        return memoryOwner[memory];
    }

    /** Размер города, когда игрок видел его последний раз. */
    public int rememberedCitySize(int memory) {
        return memorySize[memory];
    }

    /** Ступень размера запомненного города, как {@link #citySizeLevel}: посёлок, город, мегаполис. */
    public int rememberedCitySizeLevel(int memory) {
        return memorySizeLevel[memory];
    }

    public String rememberedCityName(int memory) {
        return memoryName[memory];
    }

    // ---- Города и территория

    public int playerCount() {
        return playerCount;
    }

    /** Игрок, которому принадлежит клетка, или {@link #NONE}. */
    public int tileOwner(int tile) {
        return tileOwner[tile];
    }

    /** Город, стоящий на клетке, или {@link #NONE}. */
    public int cityAt(int tile) {
        return tileCity[tile];
    }

    /** Город, жители которого обрабатывают клетку, или {@link #NONE}. */
    public int tileWorker(int tile) {
        return tileWorker[tile];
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

    /**
     * Коррупция города (потеря торговли): слагаемые от расстояния до дворца, размера державы и армии, снятое
     * постройками, потолок, итог в десятитысячных и слово уровня («Nuisance», «Rampant»).
     */
    public Breakdown cityCorruption(int city) {
        return cityCorruption[city];
    }

    /** Сколько торговли город теряет на коррупцию за ход. */
    public int cityCommerceLost(int city) {
        return cityLost[city * 2];
    }

    /** Сколько щитов город теряет на waste за ход. */
    public int cityShieldsLost(int city) {
        return cityLost[city * 2 + 1];
    }

    /** Доля waste города в десятитысячных; от коррупции отличается только праздником. */
    public int cityWasteBp(int city) {
        return cityWaste[city];
    }

    /** Сколько торговли держава теряет на коррупцию во всех городах за ход. */
    public int playerCorruptionLost(int player) {
        return playerCorruptionLost[player];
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
        return cityResources[city * map.resourceTypes().size() + resource] != 0;
    }

    /** Сколько источников ресурса в торговой сети города. */
    public int cityResourceCount(int city, int resource) {
        return cityResources[city * map.resourceTypes().size() + resource];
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

    /** Формы правления партии. */
    public List<GovernmentDef> governments() {
        return governments;
    }

    /** Форма правления игрока: номер в {@link #governments()} или {@link #NONE}. */
    public int playerGovernment(int player) {
        return playerGovernment[player * 2];
    }

    /** Сколько ходов анархии осталось игроку. */
    public int playerAnarchy(int player) {
        return playerGovernment[player * 2 + 1];
    }

    public int colonyCount() {
        return colonies.length / 2;
    }

    public int colonyTile(int colony) {
        return colonies[colony * 2];
    }

    public int colonyOwner(int colony) {
        return colonies[colony * 2 + 1];
    }

    /** Доля торговли игрока, идущая на развлечения, в процентах. */
    public int playerLuxuryRate(int player) {
        return playerLuxury[player * 2];
    }

    /** Сколько торговли игрока уходит на развлечения за ход. */
    public int playerLuxury(int player) {
        return playerLuxury[player * 2 + 1];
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

    public List<TechDef> techs() {
        return techs;
    }

    /** Название цивилизации игрока; у безымянного — «Player N». */
    public String playerName(int player) {
        return playerName[player];
    }

    /** Эпоха игрока, с нуля: по ней выглядят его города и жители. */
    public int playerEra(int player) {
        return playerEra[player];
    }

    /** Имя правителя цивилизации игрока; пустая строка у безымянного игрока. */
    public String playerLeader(int player) {
        return playerLeader[player];
    }

    /** Сколько колб стоит технология. */
    public int techCost(int tech) {
        return techCosts[tech];
    }

    /** Колбы, накопленные игроком на изучаемую технологию. */
    public int playerBeakers(int player) {
        return playerBeakers[player];
    }

    public int playerGold(int player) {
        return playerState[player * 6];
    }

    /** Золото в казну за ход: налоги всех городов игрока за вычетом содержания построек. */
    public int playerIncome(int player) {
        return playerState[player * 6 + 1];
    }

    /** Колбы за ход со всех городов игрока. */
    public int playerScience(int player) {
        return playerState[player * 6 + 2];
    }

    /** Доля торговли игрока, идущая в науку, в процентах. */
    public int playerScienceRate(int player) {
        return playerState[player * 6 + 3];
    }

    /** Технология, которую игрок изучает: номер в {@link #techs()} или {@link #NONE}. */
    public int playerResearch(int player) {
        return playerState[player * 6 + 4];
    }

    /** Через сколько ходов игрок доучит то, что изучает; 0 — ничего не изучает. */
    public int playerResearchTurns(int player) {
        return playerState[player * 6 + 5];
    }

    public boolean playerKnows(int player, int tech) {
        return Bits.get(playerTechs, (player * techs.size() + tech) * 2);
    }

    /** Может ли игрок сейчас изучать технологию. */
    public boolean playerCanResearch(int player, int tech) {
        return Bits.get(playerTechs, (player * techs.size() + tech) * 2 + 1);
    }

    /**
     * Место технологии в очереди исследований игрока: 1 — следующая после изучаемой; 0 — не в очереди.
     */
    public int techQueuePlace(int player, int tech) {
        return techQueue[player * techs.size() + tech];
    }

    /** Через сколько ходов игрок изучил бы технологию, которую может изучать. */
    public int techTurns(int player, int tech) {
        return techTurns[player * techs.size() + tech];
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
     * Юнит, которого город строит: номер типа в {@link #unitTypes()} или {@link #NONE} — тогда он
     * строит постройку ({@link #cityConstruction}) или ничего.
     */
    public int cityBuild(int city) {
        return cityProduction[city * 3];
    }

    // ---- Постройки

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

    /** Постройка, которую город строит: номер в {@link #buildings()} или {@link #NONE}. */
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
        return CityRules.turnsToBuild(cityBuildingCost(city, building), cityShieldStock(city), cityShields(city));
    }

    /** Сколько культуры за ход дают городу его постройки. */
    public int cityCultureGain(int city) {
        return cityWorks[city * 4 + 2];
    }

    /** Сколько золота за ход стоит содержание построек города. */
    public int cityMaintenance(int city) {
        return cityWorks[city * 4 + 3];
    }

    /** Сколько золота за ход игрок платит за содержание построек; из {@link #playerIncome} оно уже вычтено. */
    public int playerMaintenance(int player) {
        return playerMaintenance[player];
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
        return CityRules.turnsToBuild(unitTypes.get(unitType).cost(), cityShieldStock(city), cityShields(city));
    }

    /** Положен ли тип юнита игроку: строится в городах и доступен его цивилизации; технология не учтена. */
    public boolean playerUnitAvailable(int player, int unitType) {
        return Bits.get(playerUnitTypes, player * unitTypes.size() + unitType);
    }

    /** Может ли город строить юнита такого типа. */
    public boolean cityCanBuild(int city, int unitType) {
        return Bits.get(cityCanBuild, city * unitTypes.size() + unitType);
    }

    /**
     * Клетки рабочей округи города, включая его собственную.
     *
     * @param out место под {@link CityRules#MAX_WORK_AREA} номеров клеток
     * @return сколько клеток записано
     */
    public int cityWorkArea(int city, int[] out) {
        int count = 0;
        for (int i = 0; i < CityRules.MAX_WORK_AREA; i++) {
            int tile = cityArea[city * CityRules.MAX_WORK_AREA + i];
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

    public GridTopology grid() {
        return map.grid();
    }

    /** Типы рельефа карты; клетки ссылаются на них номером. */
    public List<TerrainDef> terrainTypes() {
        return map.terrainTypes();
    }

    // ---- По номеру клетки ({@code grid().indexOf}): без объектов, для обхода всей карты.

    /** Номер типа грунта клетки в {@link #terrainTypes()}. */
    public int groundIndex(int tile) {
        return map.groundIndex(tile);
    }

    /** Номер типа высоты клетки (холмы, горы) или {@link #NO_TYPE}. */
    public int reliefIndex(int tile) {
        return map.reliefIndex(tile);
    }

    /** Номер типа покрова клетки (лес, джунгли, болото) или {@link #NO_TYPE}. */
    public int coverIndex(int tile) {
        return map.coverIndex(tile);
    }

    /** Самое заметное в клетке: покров, иначе высота, иначе грунт. */
    public int terrainIndex(int tile) {
        return map.terrainIndex(tile);
    }

    public TerrainDef groundAt(int tile) {
        return map.groundAt(tile);
    }

    /** Тип высоты клетки или {@code null}. */
    public TerrainDef reliefAt(int tile) {
        return map.reliefAt(tile);
    }

    /** Тип покрова клетки или {@code null}. */
    public TerrainDef coverAt(int tile) {
        return map.coverAt(tile);
    }

    public TerrainDef terrainAt(int tile) {
        return map.terrainAt(tile);
    }

    public boolean isWater(int tile) {
        return map.isWater(tile);
    }

    /** Стоимость входа на клетку с учётом грунта, высоты и покрова. */
    public int moveCost(int tile) {
        return map.moveCost(tile);
    }

    public boolean impassable(int tile) {
        return map.impassable(tile);
    }

    /** Можно ли основать город на клетке. */
    public boolean allowsCity(int tile) {
        return map.allowsCity(tile);
    }

    /** Признаки клетки маской, см. {@link TileFeature#maskOf}. */
    public int features(int tile) {
        return map.features(tile);
    }

    /** Маска сторон клетки, вдоль которых течёт река; нумерация сторон — {@code CornerTopology}. */
    public int riverSides(int tile) {
        return map.rivers().sides(tile);
    }

    /** Ресурсы карты; клетки ссылаются на них номером. */
    public List<ResourceDef> resourceTypes() {
        return map.resourceTypes();
    }

    /** Номер ресурса клетки в {@link #resourceTypes()} или {@link #NO_TYPE}. */
    public int resourceIndex(int tile) {
        return map.resourceIndex(tile);
    }

    /** Ресурс клетки или {@code null}. */
    public ResourceDef resourceAt(int tile) {
        return map.resourceAt(tile);
    }

    public int startCount() {
        return map.startCount();
    }

    /** Клетка стартовой позиции игрока с данным номером. */
    public int startTile(int player) {
        return map.startTile(player);
    }

    // ---- По позиции.

    /** Самое заметное в клетке: покров, иначе высота, иначе грунт. */
    public TerrainDef terrainAt(TilePos pos) {
        return map.terrainAt(pos);
    }

    /** Грунт клетки: что лежит под лесом, холмами и горами. */
    public TerrainDef baseTerrainAt(TilePos pos) {
        return map.baseTerrainAt(pos);
    }

    public boolean hasFeature(TilePos pos, TileFeature feature) {
        return map.hasFeature(pos, feature);
    }

    /** Есть ли река на границе между двумя клетками. */
    public boolean hasRiver(TilePos first, TilePos second) {
        return map.rivers().between(first, second);
    }
}
