package dev.game4x.core.world;

import dev.game4x.core.view.WorldEvents;
import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VisionParams;
import dev.game4x.core.grid.GridTopology;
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
 * территория, постройки, юниты, игроки с казной и технологиями, знакомства, посольства и сделки
 * игроков, лагеря варваров, номер хода.
 * Варвары владеют юнитами под номером {@link #barbarianPlayer()} — следующим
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
 *
 * <p>Сохранение ({@link WorldSave}) пишет все поля, кроме {@code transient}: ими помечено то, что конструктор
 * выводит из правил и карты, и рабочая память. Новое поле состояния сохранится само; новое выведенное — пометить
 * {@code transient}, иначе загрузка возьмёт его из файла, а не из нынешних правил.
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

    private final transient WorldMap map;
    private final transient GameRules rules;
    private final transient List<UnitDef> unitTypes;
    private final int playerCount;
    private int turn = 1;

    private final transient List<TechDef> techs;
    /** Цивилизация игрока; {@code null} — безымянный игрок, которому доступно всё. */
    private final transient CivDef[] playerCiv;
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
    /** Очередь исследований игрока: по {@code techs.size()} мест на игрока, занято первых {@link #playerQueueLength}. */
    private final short[] playerQueue;
    private final short[] playerQueueLength;
    /** Известные технологии: бит на пару (игрок, технология). */
    private final long[] playerTechs;
    /** Сколько городов игрок уже основал: по этому счёту берётся имя следующего. */
    private final short[] playerCitiesFounded;
    /** Технология, нужная типу юнита: номер в {@link #techs} или {@link #NONE}; по номеру типа. */
    private final transient short[] unitTypeTech;
    /** Ресурсы, нужные типу юнита: номера в списке ресурсов карты. */
    private final transient int[][] unitTypeResources;
    /** Тип, в который улучшается тип юнита: номер в {@link #unitTypes} или {@link #NONE}; по номеру типа. */
    private final transient short[] unitTypeUpgrade;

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
    /**
     * Работы, которые идут на клетке, по месту ({@code Job.slot}, {@code Job.SLOTS} на клетку: номер
     * {@code tile * SLOTS + slot}): номер {@code Job} плюс один; ноль — никакая.
     */
    private final byte[] tileJob;
    /** Сколько работы в «базовых ходах рабочего» уже вложено в каждую работу клетки; номера — как у {@link #tileJob}. */
    private final short[] tileJobProgress;
    /** Пресная вода — озёра: бит на клетку; от неё и от рек можно орошать. */
    private final transient long[] freshWater;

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
    /** Кто построил великое чудо — по номеру постройки; у прочих построек и у непостроенных — {@link #NONE}. */
    private final byte[] wonderBuilder;
    /** Постройка, которую город строит вместо юнита: номер в {@link #buildings} или {@link #NONE}. */
    private short[] cityConstruction = new short[16];
    /** Постройки городов: бит на пару (город, постройка). */
    private long[] cityBuildings;

    private final transient List<BuildingDef> buildings;
    /** По номеру постройки: нужная технология, устаревание, нужная постройка — номера или {@link #NONE}. */
    private final transient short[] buildingTech;
    private final transient short[] buildingObsolete;
    private final transient short[] buildingRequires;
    /** Нужные постройке ресурсы: номера в списке ресурсов карты. */
    private final transient int[][] buildingResources;
    /** Сумма процентов постройки по параметру: {@code [stat.ordinal() * buildings + building]}. */
    private final transient short[] buildingPercent;
    /** Цена постройки для игрока со скидками его цивилизации: [игрок * построек + постройка]. */
    private final transient int[] playerBuildingCost;
    /** Пороги культуры для границ у игрока, в процентах от обычных. */
    private final transient short[] playerBorderPercent;
    /** Постройки, прибавляющие урожай клеткам, и сами прибавки: {@code [(n * terrains + terrain) * 3 + kind]}. */
    /** Постройки, дающие довольные лица другим городам владельца, и по числу лиц на каждую. */
    private final transient int[] contentEmpireBuildings;
    private final transient short[] contentEmpire;
    /** По постройке: кто прибавляет её довольным лицам, парами «постройка, процент». */
    private final transient int[][] contentBoosters;
    /** Сумма плоских прибавок постройки по параметру: {@code [stat.ordinal() * buildings + building]}. */
    private final transient int[] buildingFlat;
    /**
     * По постройке: какие чудеса дают её городам владельца, парами «чудо, 1 — только на его материке, 0 — везде»
     * ({@link Stat#GRANTS}, {@link Stat#GRANTS_CONTINENT}).
     */
    private final transient int[][] buildingGrantedBy;
    /** Материк клетки: номер области суши. */
    private final transient Regions land;
    /** Водоём клетки: номер области воды. */
    private final transient Regions water;
    /** Форма правления игрока (номер в правилах) и сколько ходов анархии ему осталось. */
    private final byte[] playerGovernment;
    private final byte[] playerAnarchy;
    /** Кто с кем воюет: бит на пару игроков, отмечены обе стороны. Хранилище для DiplomacyRules. */
    private final long[] wars;
    /** Кто с кем знаком: бит на пару игроков, отмечены обе стороны. */
    /** Отношения пары заданы сценарием и не меняются: ни объявить войну, ни помириться. */
    private final long[] lockedRelations;
    /**
     * Союзники сценария: бит на пару, отмечены обе стороны. Мир между ними тоже зафиксирован ({@link #lockedRelations}),
     * но не всякий зафиксированный мир — союз: мир партии без войн ({@code PlaytestSpec.peace}) союзом не делает.
     */
    private final long[] scenarioAllies;
    /**
     * С чем ИИ последний раз сам приходил к человеку: отпечаток сделки на направленную пару {@code [ai * owners + human]}
     * (ноль — не приходил) и ход ({@code proposalTurn}). Хранилище для {@code DealAi.proposal}.
     */
    private final long[] proposalPrint;
    private final int[] proposalTurn;
    private final long[] contacts;
    /** Ходит ли за игрока человек: бит на игрока. ИИ сам договаривается только с компьютерными игроками. */
    private final long[] playerHuman;
    /** Посольства: бит на направленную пару {@code [player * owners + host]} — посольство игрока в столице host. */
    private final long[] embassies;
    /** Внедрённые шпионы: бит на направленную пару {@code [player * owners + host]} — шпион игрока у host. */
    private final long[] spies;
    /** Провалил внедрение к host и пока не может пытаться снова: бит на направленную пару, как {@link #spies}. */
    private final long[] spyBars;
    /**
     * Обиды в сотых долях очка отношения: {@code [(вид * owners + обиженный) * owners + обидчик]}, вид —
     * {@link AttitudeParams.Grievance}. Хранилище для {@code AttitudeRules}.
     */
    private final int[] grievances;
    /** Расположение по видам ({@link AttitudeParams.Favor}) на направленную пару, в сотых очка. */
    private final int[] favors;
    /**
     * Счёт идущей (или последней) войны пары: {@code [игрок * owners + другой]}. Ход начала — один на пару; прочее —
     * от лица первого: клеток в его границах на начало войны, сухопутных юнитов второго, им убитых, городов второго,
     * им взятых, и им разрушенных. Начинается заново с каждой войной. Хранилище для {@code WarRules}. Ход последней
     * перемены ({@code warChangeTurn}) — тоже один на пару: начало войны или последний взятый либо разрушенный город.
     */
    private final int[] warSince;
    private final int[] warChangeTurn;
    private final int[] warTilesAtStart;
    private final int[] warKills;
    private final int[] warCaptures;
    private final int[] warRazed;
    /**
     * История войн пары за всю партию, с новой войной не сбрасывается: {@code [игрок * owners + другой]}. Сколько
     * войн у пары было (одно число на пару, записано с обеих сторон), ход последнего мира (тоже на пару; ноль — мира
     * после войны ещё не было) и сколько второму первый причинил за все войны: городов взял силой, разрушил,
     * сухопутных юнитов убил. Это постоянная память ущерба: она не тает и на отношение не влияет. Хранилище для
     * {@code WarRules}; читает ИИ ({@code core.ai.WarDecision}: реванш, лёгкая добыча, вражда за ущерб).
     */
    private final int[] warsEver;
    private final int[] warPeaceTurn;
    private final int[] warCapturesEver;
    private final int[] warRazedEver;
    private final int[] warKillsEver;
    /**
     * Что пару связывало за всю партию: {@code [игрок * owners + другой]}, с обеих сторон. Сколько раз подписывала
     * союз против кого-то, мир и обмен (сделку, где дали обе стороны). Память: не тает и с концом сделки не
     * сбрасывается. Хранилище для {@code WarRules}; читает ИИ ({@code core.ai.WarDecision}: с соратником, с тем, с кем
     * мирились и торговали, воюют неохотнее).
     */
    private final int[] alliancesEver;
    private final int[] peacesEver;
    private final int[] tradesEver;
    /**
     * Действующие сделки по номеру: стороны, ход подписания и пункты, которые действуют, пока сделка жива
     * (см. {@code DealRules}). Сторона {@link #NONE} — номер свободен; свободный номер достаётся следующей сделке.
     */
    private int dealSlots;
    private byte[] dealFirst = new byte[4];
    private byte[] dealSecond = new byte[4];
    private int[] dealSigned = new int[4];
    private long[][] dealItems = new long[4][];
    /**
     * Что дошло до города по торговой сети: число источников на пару (город, ресурс) и число видов
     * роскоши на город.
     * Считают правила ({@code TradeRules}), здесь это только хранится; устаревает, когда меняются дороги,
     * границы, города или колонии.
     */
    private byte[] cityResources = new byte[0];
    private short[] cityLuxuries = new short[16];
    /** Торговая сеть города по последнему пересчёту: номер города, с которого начался её разлив. */
    private int[] cityNetworks = new int[0];
    private boolean tradeStale = true;
    /** Кэш коррупции устарел: менялись города, постройки, столицы или технологии ({@code CorruptionRules}). Не сохраняется. */
    private transient boolean corruptionStale = true;
    private transient int[] corruptionDistance = new int[0];
    private transient int[] corruptionReduction = new int[0];
    private transient int[] corruptionCapReduction = new int[0];
    private transient int[] corruptionWonders = new int[0];
    /** Сколько раз менялся список городов: растёт, когда город появляется или стирается. */
    private int cityVersion;
    /** Колонии: клетка и владелец; номер колонии непостоянен. */
    private int colonyCount;
    private int[] colonyTile = new int[4];
    private byte[] colonyOwner = new byte[4];
    /** Наместник города: что он делает за игрока, биты {@link CityGovernor}; у игрока — для новых городов. */
    private byte[] cityGovernor = new byte[16];
    private final byte[] playerGovernor;
    /** Сколько ходов город ещё помнит принудительный труд. */
    private short[] cityResentment = new short[16];
    /** Празднует ли город («We Love the King Day»): состояние, зафиксированное в конце хода; по нему считаются эффекты праздника. */
    private byte[] cityCelebrating = new byte[16];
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
    /** Руины: разрушенные города по порядку разрушения — клетка, жертва, разрушитель, добыча, ход, как именно. */
    /**
     * Погибшие космические корабли по порядку: чей и кто его погубил ({@link #NONE} — никто, город пропал сам). По
     * этому журналу клиент сообщает о гибели корабля.
     */
    private int spaceshipLossCount;
    private int[] spaceshipLossVictim = new int[4];
    private int[] spaceshipLossBy = new int[4];
    private int ruinCount;
    private int[] ruinTile = new int[4];
    private int[] ruinVictim = new int[4];
    private int[] ruinBy = new int[4];
    private int[] ruinLoot = new int[4];
    private int[] ruinTurn = new int[4];
    private byte[] ruinKind = new byte[4];
    private String[] ruinName = new String[4];
    /** Город разрушен при взятии: он был в одного жителя. */
    public static final int RUIN_DESTROYED = 0;
    /** Город снесён тем, кто его взял, по своему решению. */
    public static final int RUIN_RAZED = 1;
    /** Город пропал вместе со своей державой или оставлен владельцем. */
    public static final int RUIN_FALLEN = 2;
    /** Кто основал город и на каком ходу: при захвате не меняются. */
    private byte[] cityFounder = new byte[16];
    private int[] cityFoundedTurn = new int[16];
    private final transient int[] tileBonusBuildings;
    private final transient byte[] tileBonus;

    /** Ресурсы, нужные работе: номера в списке ресурсов карты; по номеру {@code Job}. */
    private final transient int[][] jobResources;
    /** Сколько клеток с железной дорогой: пока их нет, поиску пути не о чем беспокоиться. */
    private int railroadTiles;

    /**
     * Победа и выбывание — хранилище для {@code VictoryRules}. По игроку: очки победы, сумма счёта по
     * ходам, потерянные города, живые и потерянные короли; биты — выбыл ли и был ли вообще в партии
     * (имел город или юнита).
     */
    private final int[] playerPoints;
    private final long[] playerScore;
    private final short[] playerCitiesLost;
    private final short[] playerKings;
    private final short[] playerKingsLost;
    private final long[] playerDefeated;
    private final long[] playerSeen;
    /** Король ли тип юнита: бит на тип. */
    private final transient long[] unitTypeKing;
    /** Стихия типа юнита: бит на тип — корабль ({@code sea}) и летающий ({@code air}); остальные сухопутные. */
    private final transient long[] unitTypeSea;
    private final transient long[] unitTypeAir;
    /** Точки победы: бит на клетку и список клеток по порядку номеров. */
    private final long[] victoryTiles;
    private int[] victoryTileList = new int[0];
    /** Победитель партии или {@link #NONE}, и чем он победил (номер, который понимает {@code VictoryRules}). */
    private int winner = NONE;
    private byte winKind;

    /** Первый юнит на клетке или {@link #NONE}. */
    private final int[] tileFirstUnit;
    /** Сколько номеров юнитов занято или было занято: данные юнитов лежат в {@code [0, unitSlots)}. */
    private int unitSlots;
    /** Тип юнита — номер в {@link #unitTypes}; {@link #NONE} — номер свободен. */
    private short[] unitType = new short[16];
    private byte[] unitOwner = new byte[16];
    /** Национальность юнита: держава, в которой он появился; захват и передача её не меняют. */
    private byte[] unitNation = new byte[16];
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
    /** Ход, когда приказ юнита, его цель или работа сменились последний раз. */
    private int[] unitOrderTurn = new int[16];
    /** Следующий юнит на той же клетке или {@link #NONE}. */
    private int[] unitNext = new int[16];
    /** Корабль, на борту которого юнит, или {@link #NONE}. Груз стоит на клетке корабля, в той же стопке. */
    private int[] unitCarrier = new int[16];
    /**
     * Путь, проложенный юниту по приказу идти ({@code UnitRules}), и номер клетки в нём, где юнит стоит;
     * {@code null} — пути нет. Смена приказа или цели его стирает.
     */
    private int[][] unitPath = new int[16][];
    private int[] unitPathAt = new int[16];
    /** Сколько юнитов у владельца (варвары — под своим номером): считается при каждом появлении и уходе юнита. */
    private final int[] playerUnits;
    /** Численность армии державы: юниты с атакой (для коррупции от армии); ведётся при каждой смене юнитов. */
    private final long[] playerArmy;
    /** Сколько клеток суши на карте. */
    private final transient int landTiles;
    /** Свободные номера юнитов: стек. */
    private int[] freeUnits = new int[16];
    private int freeUnitCount;

    /** Типы, с которых начинаются линии юнитов варваров: номера в {@link #unitTypes} или {@link #NONE}. */
    private final transient short barbarianBasicType;
    private final transient short barbarianAdvancedType;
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

    // ---- Обзор (туман войны). Без тумана ({@code VisionParams.NONE}) массивы пустые и не ведутся.
    private final transient VisionParams vision;
    /** Высота клетки для обзора: наибольшая из высот её грунта, высоты и покрова. */
    private final byte[] tileHeight;
    /**
     * Сколько смотрящих игрока (юнитов, городов, клеток территории) видят клетку: {@code [player * tiles + tile]}.
     * Счётчик, а не бит: со снятием одного смотрящего клетка видна, пока её видит другой.
     */
    private final short[] sight;
    /** Разведанные клетки: бит на пару (игрок, клетка); раз разведанная, клетка остаётся разведанной. */
    private final long[] explored;
    /** Что игрок помнит о клетке, которую сейчас не видит: улучшения и чья она. Записывается, когда клетка скрылась. */
    private final short[] seenImprovements;
    private final byte[] seenOwner;
    /** Есть ли у игрока память о городе на клетке: бит на пару (игрок, клетка). */
    private final long[] cityMemoryBits;
    /** Помнимые города — параллельные массивы; номер непостоянен (удалённую запись заменяет последняя). */
    private int cityMemoryCount;
    private byte[] cityMemoryPlayer = new byte[4];
    private int[] cityMemoryTile = new int[4];
    private byte[] cityMemoryOwner = new byte[4];
    private short[] cityMemorySize = new short[4];
    private String[] cityMemoryName = new String[4];
    private final transient long[] unitTypeRadar;
    /** Рабочая память обзора: клетки области вокруг смотрящего. */
    private final transient int[] sightArea;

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
        // Своя копия карты: рабочие снимают с неё покров, а исходная годится для другой партии.
        this.map = map.ownCopy();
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
        this.playerQueue = new short[owners * techs.size()];
        this.playerQueueLength = new short[owners];
        this.playerTechs = Bits.create(Math.max(1, owners * techs.size()));
        this.playerCitiesFounded = new short[owners];
        this.barbarianBasicType = (short) unitTypeIndex(unitTypes, rules.barbarians().basicUnit());
        this.barbarianAdvancedType = (short) unitTypeIndex(unitTypes, rules.barbarians().advancedUnit());
        this.unitTypeTech = new short[unitTypes.size()];
        this.unitTypeUpgrade = new short[unitTypes.size()];
        this.unitTypeResources = new int[unitTypes.size()][];
        for (int type = 0; type < unitTypes.size(); type++) {
            unitTypeTech[type] = (short) techIndex(unitTypes.get(type).requiresTech());
            unitTypeResources[type] = resourceIndexes(map, unitTypes.get(type).requiresResources());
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
        this.tileJob = new byte[tiles * Job.SLOTS];
        this.tileJobProgress = new short[tiles * Job.SLOTS];
        this.freshWater = Bits.create(tiles);
        this.water = Regions.label(map.grid(), map::isWater);
        for (int tile = 0; tile < tiles; tile++) {
            int region = water.regionOf(tile);
            if (region != Regions.NONE && water.sizeOf(region) <= rules.freshWaterMaxTiles()) {
                Bits.set(freshWater, tile);
            }
        }
        this.land = Regions.label(map.grid(), tile -> !map.isWater(tile));
        int dry = 0;
        for (int tile = 0; tile < tiles; tile++) {
            dry += map.isWater(tile) ? 0 : 1;
        }
        this.landTiles = dry;
        this.playerUnits = new int[owners];
        this.playerArmy = new long[owners];
        this.playerGovernment = new byte[owners];
        this.playerAnarchy = new byte[owners];
        this.wars = Bits.create(owners * owners);
        this.lockedRelations = Bits.create(owners * owners);
        this.scenarioAllies = Bits.create(owners * owners);
        this.proposalPrint = new long[owners * owners];
        this.proposalTurn = new int[owners * owners];
        this.contacts = Bits.create(owners * owners);
        this.playerHuman = Bits.create(owners);
        this.embassies = Bits.create(owners * owners);
        this.spies = Bits.create(owners * owners);
        this.spyBars = Bits.create(owners * owners);
        this.grievances = new int[AttitudeParams.Grievance.COUNT * owners * owners];
        this.favors = new int[AttitudeParams.Favor.COUNT * owners * owners];
        this.warSince = new int[owners * owners];
        this.warChangeTurn = new int[owners * owners];
        this.warTilesAtStart = new int[owners * owners];
        this.warKills = new int[owners * owners];
        this.warCaptures = new int[owners * owners];
        this.warRazed = new int[owners * owners];
        this.warsEver = new int[owners * owners];
        this.warPeaceTurn = new int[owners * owners];
        this.warCapturesEver = new int[owners * owners];
        this.warRazedEver = new int[owners * owners];
        this.warKillsEver = new int[owners * owners];
        this.alliancesEver = new int[owners * owners];
        this.peacesEver = new int[owners * owners];
        this.tradesEver = new int[owners * owners];
        int startGovernment = NONE;
        for (int government = 0; government < rules.governments().size() && startGovernment == NONE; government++) {
            startGovernment = rules.governments().get(government).start() ? government : NONE;
        }
        Arrays.fill(playerGovernment, (byte) startGovernment);
        this.playerGovernor = new byte[owners];
        Arrays.fill(playerGovernor, (byte) CityGovernor.DEFAULT);
        this.tileFirstUnit = new int[tiles];
        Arrays.fill(tileFirstUnit, NONE);
        this.jobResources = new int[Job.values().length][];
        for (Job job : Job.values()) {
            JobDef def = rules.job(job);
            int[] needed = new int[def == null ? 0 : def.requiresResources().size()];
            int found = 0;
            for (int i = 0; i < needed.length; i++) {
                for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
                    if (map.resourceTypes().get(resource).id().equals(def.requiresResources().get(i))) {
                        needed[found++] = resource;
                        break;
                    }
                }
            }
            jobResources[job.ordinal()] = Arrays.copyOf(needed, found);
        }
        this.playerPoints = new int[owners];
        this.playerScore = new long[owners];
        this.playerCitiesLost = new short[owners];
        this.playerKings = new short[owners];
        this.playerKingsLost = new short[owners];
        this.playerDefeated = Bits.create(owners);
        this.playerSeen = Bits.create(owners);
        this.unitTypeKing = Bits.create(Math.max(1, unitTypes.size()));
        this.unitTypeSea = Bits.create(Math.max(1, unitTypes.size()));
        this.unitTypeAir = Bits.create(Math.max(1, unitTypes.size()));
        for (int type = 0; type < unitTypes.size(); type++) {
            if (unitTypes.get(type).tags().contains(UnitDef.TAG_KING)) {
                Bits.set(unitTypeKing, type);
            }
            if (unitTypes.get(type).tags().contains(UnitDef.TAG_SEA)) {
                Bits.set(unitTypeSea, type);
            }
            if (unitTypes.get(type).tags().contains(UnitDef.TAG_AIR)) {
                Bits.set(unitTypeAir, type);
            }
        }
        this.victoryTiles = Bits.create(tiles);
        this.campTiles = Bits.create(tiles);
        this.vision = rules.vision();
        boolean fog = vision.fog();
        this.tileHeight = new byte[fog ? tiles : 0];
        for (int tile = 0; fog && tile < tiles; tile++) {
            tileHeight[tile] = (byte) Math.max(height(map.groundAt(tile)),
                    Math.max(height(map.reliefAt(tile)), height(map.coverAt(tile))));
        }
        int known = fog ? playerCount * tiles : 0;
        this.sight = new short[known];
        this.explored = Bits.create(known);
        this.seenImprovements = new short[known];
        this.seenOwner = new byte[known];
        Arrays.fill(seenOwner, (byte) NONE);
        this.cityMemoryBits = Bits.create(known);
        int reach = fog ? vision.maxReach() : 0;
        this.sightArea = new int[(2 * reach + 1) * (2 * reach + 1)];
        this.unitTypeRadar = Bits.create(Math.max(1, unitTypes.size()));
        for (int type = 0; type < unitTypes.size(); type++) {
            if (unitTypes.get(type).tags().contains(UnitDef.TAG_RADAR)) {
                Bits.set(unitTypeRadar, type);
            }
        }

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
        this.playerBuildingCost = new int[owners * count];
        this.playerBorderPercent = new short[owners];
        for (int player = 0; player < owners; player++) {
            int percent = 100;
            for (Modifier modifier : playerCiv[player] == null ? List.<Modifier>of() : playerCiv[player].modifiers()) {
                percent += modifier.stat() == Stat.BORDER_CULTURE ? modifier.percent() : 0;
            }
            playerBorderPercent[player] = (short) Math.max(10, percent);
        }
        int[] withTileBonus = new int[count];
        int withTileBonusCount = 0;
        this.contentEmpire = new short[count];
        this.contentBoosters = new int[count][];
        this.buildingFlat = new int[Stat.values().length * count];
        this.buildingGrantedBy = new int[count][];
        int[] withContentEmpire = new int[count];
        int withContentEmpireCount = 0;
        for (int building = 0; building < count; building++) {
            BuildingDef def = buildings.get(building);
            buildingTech[building] = (short) techIndex(def.requiresTech());
            buildingObsolete[building] = (short) techIndex(def.obsoleteTech());
            buildingRequires[building] = (short) buildingIndex(def.requiresBuilding());
            buildingResources[building] = resourceIndexes(map, def.requiresResources());
            Set<String> costNames = new HashSet<>(def.tags()); // order-free: only matched against
            costNames.add(def.id());
            for (int player = 0; player < owners; player++) {
                int percent = 100;
                // Великим чудесам скидок не бывает: метка черты у чуда значит другое (золотой век).
                for (Modifier modifier : playerCiv[player] == null || def.kind() == BuildingDef.Kind.WONDER
                        ? List.<Modifier>of() : playerCiv[player].modifiers()) {
                    if (modifier.stat() == Stat.BUILDING_COST && modifier.vs().matches(costNames)) {
                        percent += modifier.percent();
                    }
                }
                // Скидки сложены и приложены один раз; дешевле десятой доли постройка не бывает.
                playerBuildingCost[player * count + building] = def.cost() <= 0 ? def.cost()
                        : Math.max(1, def.cost() * Math.max(10, percent) / 100);
            }
            boolean tileBonuses = false;
            for (Modifier modifier : def.modifiers()) {
                buildingPercent[modifier.stat().ordinal() * count + building] += (short) modifier.percent();
                tileBonuses |= tileKind(modifier.stat()) >= 0 && modifier.flat() != 0;
                contentEmpire[building] += (short) (modifier.stat() == Stat.CONTENT_EMPIRE ? modifier.flat() : 0);
                buildingFlat[modifier.stat().ordinal() * count + building] += modifier.flat();
            }
            if (contentEmpire[building] != 0) {
                withContentEmpire[withContentEmpireCount++] = building;
            }
            // Кто прибавляет лицам этой постройки: условие сверяется с её метками и id.
            Set<String> names = new HashSet<>(def.tags()); // order-free: only matched against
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
            // Чьи чудеса ставят эту постройку во все города владельца: условие сверяется с её метками и id.
            int[] granters = new int[0];
            for (int other = 0; other < count; other++) {
                for (Modifier modifier : other == building ? List.<Modifier>of() : buildings.get(other).modifiers()) {
                    boolean everywhere = modifier.stat() == Stat.GRANTS;
                    if ((everywhere || modifier.stat() == Stat.GRANTS_CONTINENT) && modifier.vs().matches(names)) {
                        granters = Arrays.copyOf(granters, granters.length + 2);
                        granters[granters.length - 2] = other;
                        granters[granters.length - 1] = everywhere ? 0 : 1;
                    }
                }
            }
            buildingGrantedBy[building] = granters;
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
        this.cityPastCulture = new int[cityTile.length * (playerCount + 1)];
        this.cityNationals = new short[cityTile.length * (playerCount + 1)];
        this.wonderBuilder = new byte[count];
        Arrays.fill(wonderBuilder, (byte) NONE);
    }

    private int height(TerrainDef type) {
        return type == null ? 0 : vision.heights().getOrDefault(type.id(), 0);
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

    /** Цена постройки в щитах для игрока: со скидками его цивилизации ({@link Stat#BUILDING_COST}). */
    public int buildingCost(int player, int building) {
        return playerBuildingCost[player * buildings.size() + building];
    }

    /** Пороги культуры, раздвигающие границы городов игрока, в процентах от обычных ({@link Stat#BORDER_CULTURE}). */
    public int borderCulturePercent(int player) {
        return playerBorderPercent[player];
    }

    /** Постройки, дающие довольные лица другим городам владельца; массив не менять. */
    public int[] contentEmpireBuildings() {
        return contentEmpireBuildings;
    }

    /** Сколько довольных лиц постройка даёт каждому другому городу владельца. */
    public int buildingContentEmpire(int building) {
        return contentEmpire[building];
    }

    /** Сумма плоских прибавок, которые постройка даёт параметру. */
    public int buildingFlat(int building, Stat stat) {
        return buildingFlat[stat.ordinal() * buildings.size() + building];
    }

    /**
     * Какие чудеса дают постройку городам своего владельца: пары «чудо, 1 — только на материке чуда, 0 — везде»;
     * массив не менять.
     */
    public int[] buildingGrantedBy(int building) {
        return buildingGrantedBy[building];
    }

    /** Постройки, прибавляющие урожай клеткам; массив не менять. */
    public int[] tileBonusBuildings() {
        return tileBonusBuildings;
    }

    /**
     * Сколько {@code n}-я из {@link #tileBonusBuildings} прибавляет урожаю клетки с таким рельефом.
     *
     * @param kind 0 — еда, 1 — щиты, 2 — торговля
     */
    public int tileBonusOf(int n, int terrain, int kind) {
        return tileBonus[(n * map.terrainTypes().size() + terrain) * 3 + kind];
    }

    /** Кто прибавляет довольным лицам постройки: пары «номер постройки, процент»; массив не менять. */
    public int[] buildingContentBoosters(int building) {
        return contentBoosters[building];
    }

    public boolean hasBuilding(int city, int building) {
        return Bits.get(cityBuildings, city * buildings.size() + building);
    }

    /** Ставит постройку в город; великое чудо запоминает строителем нынешнего владельца города. */
    public void addBuilding(int city, int building) {
        Bits.set(cityBuildings, city * buildings.size() + building);
        if (buildings.get(building).kind() == BuildingDef.Kind.WONDER) {
            wonderBuilder[building] = cityOwner[city];
        }
        tradeStale = true;
        corruptionStale = true;
    }

    /** Кто построил великое чудо; {@link #NONE} — его не строили или это не великое чудо. */
    public int wonderBuilder(int building) {
        return wonderBuilder[building];
    }

    public void removeBuilding(int city, int building) {
        Bits.clear(cityBuildings, city * buildings.size() + building);
        tradeStale = true;
        corruptionStale = true;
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

    // ---- Победа и выбывание: хранилище для VictoryRules

    /** Очки победы игрока. */
    public int playerPoints(int player) {
        return playerPoints[player];
    }

    public void addPlayerPoints(int player, int points) {
        playerPoints[player] += points;
    }

    /** Сумма счёта игрока по всем прошедшим ходам; счёт партии — она же, делённая на число ходов. */
    public long playerScore(int player) {
        return playerScore[player];
    }

    public void addPlayerScore(int player, int score) {
        playerScore[player] += score;
    }

    /** Сколько городов у игрока отобрали. */
    public int playerCitiesLost(int player) {
        return playerCitiesLost[player];
    }

    public void countCityLost(int player) {
        playerCitiesLost[player]++;
    }

    /** Сколько у игрока королей сейчас. */
    public int playerKings(int player) {
        return playerKings[player];
    }

    /** Сколько королей игрок потерял. */
    public int playerKingsLost(int player) {
        return playerKingsLost[player];
    }

    /** Выбыл ли игрок из партии. */
    public boolean playerDefeated(int player) {
        return Bits.get(playerDefeated, player);
    }

    public void setPlayerDefeated(int player) {
        Bits.set(playerDefeated, player);
    }

    /** Был ли игрок в партии вообще: имел ли когда-нибудь город или юнита. */
    public boolean playerSeen(int player) {
        return Bits.get(playerSeen, player);
    }

    /** Точка ли победы эта клетка. */
    public boolean victoryLocation(int tile) {
        return Bits.get(victoryTiles, tile);
    }

    /** Клетки точек победы по порядку номеров. Не менять. */
    public int[] victoryLocations() {
        return victoryTileList;
    }

    /** Отмечает клетку точкой победы. */
    public void addVictoryLocation(int tile) {
        if (Bits.get(victoryTiles, tile)) {
            return;
        }
        Bits.set(victoryTiles, tile);
        int at = victoryTileList.length;
        victoryTileList = Arrays.copyOf(victoryTileList, at + 1);
        while (at > 0 && victoryTileList[at - 1] > tile) {
            victoryTileList[at] = victoryTileList[at - 1];
            at--;
        }
        victoryTileList[at] = tile;
    }

    /** Победитель партии или {@link #NONE}: партия ещё идёт. */
    public int winner() {
        return winner;
    }

    /** Чем победил победитель: номер, который понимает {@code VictoryRules}. */
    public int winKind() {
        return winKind;
    }

    public void setWinner(int player, int kind) {
        winner = player;
        winKind = (byte) kind;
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

    /** Сколько технологий стоит в очереди исследований игрока после изучаемой. */
    public int researchQueueLength(int player) {
        return playerQueueLength[player];
    }

    /** Технология на месте {@code index} очереди исследований игрока (0 — следующая). */
    public int researchQueued(int player, int index) {
        return playerQueue[player * techs.size() + index];
    }

    /** Заменяет очередь исследований игрока первыми {@code count} технологиями из {@code queue}. */
    public void setResearchQueue(int player, int[] queue, int count) {
        for (int i = 0; i < count; i++) {
            playerQueue[player * techs.size() + i] = (short) queue[i];
        }
        playerQueueLength[player] = (short) count;
    }

    public boolean knows(int player, int tech) {
        return Bits.get(playerTechs, player * techs.size() + tech);
    }

    /** Игрок узнаёт технологию. */
    public void learn(int player, int tech) {
        Bits.set(playerTechs, player * techs.size() + tech);
        tradeStale = true;
        corruptionStale = true;
    }

    /** Технология, нужная типу юнита: номер в {@link #techs()} или {@link #NONE}. */
    public int unitTypeTech(int unitType) {
        return unitTypeTech[unitType];
    }

    /** Ресурсы, без которых тип юнита не построить: номера в списке ресурсов карты; не менять. */
    public int[] unitTypeResources(int unitType) {
        return unitTypeResources[unitType];
    }

    /** Номера ресурсов карты по их id; id, которых на карте нет, пропускаются. */
    private static int[] resourceIndexes(WorldMap map, List<String> ids) {
        int[] resources = new int[ids.size()];
        int found = 0;
        for (String id : ids) {
            for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
                if (map.resourceTypes().get(resource).id().equals(id)) {
                    resources[found++] = resource;
                    break;
                }
            }
        }
        return Arrays.copyOf(resources, found);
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
        railroadTiles += (Job.RAILROAD.in(improvements) ? 1 : 0)
                - (Job.RAILROAD.in(tileImprovements[tile] & 0xFFFF) ? 1 : 0);
        tileImprovements[tile] = (short) improvements;
        tradeStale = true;
        corruptionStale = true;
    }

    /** Есть ли в мире хоть одна клетка с железной дорогой: шаг по ней ничего не стоит. */
    public boolean hasRailroads() {
        return railroadTiles > 0;
    }

    /** Ресурсы, без которых работу не начать: номера в списке ресурсов карты. Не менять. */
    public int[] jobResources(Job job) {
        return jobResources[job.ordinal()];
    }

    /** Работа, которая идёт на клетке на месте {@code slot} ({@code Job.slot}): номер {@code Job} плюс один; ноль — никакая. */
    public int tileJob(int tile, int slot) {
        return tileJob[tile * Job.SLOTS + slot];
    }

    /** Сколько уже вложено в работу на месте {@code slot} клетки. */
    public int tileJobProgress(int tile, int slot) {
        return tileJobProgress[tile * Job.SLOTS + slot];
    }

    public void setTileJob(int tile, int slot, int job, int progress) {
        tileJob[tile * Job.SLOTS + slot] = (byte) job;
        tileJobProgress[tile * Job.SLOTS + slot] = (short) progress;
    }

    /**
     * Снимает покров клетки: лес вырублен, джунгли или болото расчищены. Если покров был выше остального рельефа
     * клетки, обзор пересчитывается: с неё и через неё теперь видно иначе.
     */
    public void clearCover(int tile) {
        map.clearCover(tile);
        if (tileHeight.length > 0) {
            int height = Math.max(height(map.groundAt(tile)), height(map.reliefAt(tile)));
            if (height != tileHeight[tile]) {
                tileHeight[tile] = (byte) height;
                rebuildVision();
            }
        }
    }

    /** Материк клетки: номер, общий у клеток суши, между которыми можно пройти посуху; у воды — -1. */
    public int continentOf(int tile) {
        return land.regionOf(tile);
    }

    /** Водоём клетки: номер, общий у клеток воды, между которыми можно проплыть; у суши — -1. */
    public int waterBodyOf(int tile) {
        return water.regionOf(tile);
    }

    /** Форма правления игрока: номер в {@code rules().governments()} или {@link #NONE}, если их в правилах нет. */
    public int playerGovernment(int player) {
        return playerGovernment[player];
    }

    public void setPlayerGovernment(int player, int government) {
        playerGovernment[player] = (byte) government;
    }

    /** Сколько ходов анархии осталось игроку. */
    public int playerAnarchy(int player) {
        return playerAnarchy[player];
    }

    public void setPlayerAnarchy(int player, int turns) {
        playerAnarchy[player] = (byte) Math.max(0, Math.min(Byte.MAX_VALUE, turns));
    }

    /** Записана ли война между игроками. О варварах здесь ничего нет: с ними воюют все и всегда. */
    public boolean atWar(int player, int other) {
        return Bits.get(wars, player * (playerCount + 1) + other);
    }

    /** Записывает войну или мир между двумя игроками — для обеих сторон разом. */
    public void setWar(int player, int other, boolean war) {
        int owners = playerCount + 1;
        if (war) {
            Bits.set(wars, player * owners + other);
            Bits.set(wars, other * owners + player);
        } else {
            Bits.clear(wars, player * owners + other);
            Bits.clear(wars, other * owners + player);
        }
    }

    /** Зафиксированы ли отношения пары: война или мир между ними заданы сценарием навсегда. */
    public boolean relationLocked(int player, int other) {
        return Bits.get(lockedRelations, player * (playerCount + 1) + other);
    }

    /** Фиксирует нынешние отношения двух игроков — для обеих сторон разом. */
    public void lockRelation(int player, int other) {
        int owners = playerCount + 1;
        Bits.set(lockedRelations, player * owners + other);
        Bits.set(lockedRelations, other * owners + player);
    }

    /** Союзники ли игроки по сценарию (их мир при этом зафиксирован — {@link #relationLocked}). */
    public boolean scenarioAllied(int player, int other) {
        return Bits.get(scenarioAllies, player * (playerCount + 1) + other);
    }

    /** Отмечает игроков союзниками сценария — для обеих сторон разом. */
    public void setScenarioAllies(int player, int other) {
        int owners = playerCount + 1;
        Bits.set(scenarioAllies, player * owners + other);
        Bits.set(scenarioAllies, other * owners + player);
    }

    /** Отпечаток сделки, с которой ИИ {@code ai} последний раз сам приходил к {@code human}; ноль — не приходил. */
    public long proposalPrint(int ai, int human) {
        return proposalPrint[ai * (playerCount + 1) + human];
    }

    /** Ход, когда ИИ {@code ai} последний раз сам приходил к {@code human}. */
    public int proposalTurn(int ai, int human) {
        return proposalTurn[ai * (playerCount + 1) + human];
    }

    /** Запоминает, с чем ИИ {@code ai} пришёл к {@code human} в этот ход. */
    public void setProposal(int ai, int human, long print) {
        proposalPrint[ai * (playerCount + 1) + human] = print;
        proposalTurn[ai * (playerCount + 1) + human] = turn;
    }

    // ---- Дипломатия: хранилище для DiplomacyRules и DealRules

    /** Ходит ли за игрока человек; по умолчанию — нет. */
    public boolean playerHuman(int player) {
        return Bits.get(playerHuman, player);
    }

    public void setPlayerHuman(int player, boolean human) {
        if (human) {
            Bits.set(playerHuman, player);
        } else {
            Bits.clear(playerHuman, player);
        }
    }

    /** Знакомы ли игроки. */
    public boolean hasContact(int player, int other) {
        return Bits.get(contacts, player * (playerCount + 1) + other);
    }

    /** Записывает знакомство двух игроков — для обеих сторон разом. */
    public void setContact(int player, int other) {
        int owners = playerCount + 1;
        Bits.set(contacts, player * owners + other);
        Bits.set(contacts, other * owners + player);
    }

    /** Есть ли у игрока посольство в столице другого. */
    public boolean hasEmbassy(int player, int host) {
        return Bits.get(embassies, player * (playerCount + 1) + host);
    }

    public void setEmbassy(int player, int host) {
        Bits.set(embassies, player * (playerCount + 1) + host);
    }

    /** Обида {@code holder} на {@code offender} вида {@code kind} ({@link AttitudeParams.Grievance}) в сотых очка. */
    public int grievance(int kind, int holder, int offender) {
        return grievances[(kind * (playerCount + 1) + holder) * (playerCount + 1) + offender];
    }

    public void setGrievance(int kind, int holder, int offender, int hundredths) {
        grievances[(kind * (playerCount + 1) + holder) * (playerCount + 1) + offender] = Math.max(0, hundredths);
    }

    /** Расположение {@code holder} к {@code subject} вида {@code kind} ({@link AttitudeParams.Favor}) в сотых очка. */
    public int favor(int kind, int holder, int subject) {
        return favors[(kind * (playerCount + 1) + holder) * (playerCount + 1) + subject];
    }

    public void setFavor(int kind, int holder, int subject, int hundredths) {
        favors[(kind * (playerCount + 1) + holder) * (playerCount + 1) + subject] = Math.max(0, hundredths);
    }

    /** Ход, когда началась война пары (идущая или последняя); ноль — не воевали. */
    public int warSince(int player, int other) {
        return warSince[player * (playerCount + 1) + other];
    }

    /** Ход последней перемены в войне пары: её начало или последний взятый либо разрушенный город любой стороной. */
    public int warChangeTurn(int player, int other) {
        return warChangeTurn[player * (playerCount + 1) + other];
    }

    /** Сколько клеток было в границах {@code player} на начало войны с {@code other}. */
    public int warTilesAtStart(int player, int other) {
        return warTilesAtStart[player * (playerCount + 1) + other];
    }

    /** Сколько сухопутных юнитов {@code other} убил {@code player} за эту войну. */
    public int warKills(int player, int other) {
        return warKills[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} взял {@code player} за эту войну. */
    public int warCaptures(int player, int other) {
        return warCaptures[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} разрушил {@code player} за эту войну. */
    public int warRazed(int player, int other) {
        return warRazed[player * (playerCount + 1) + other];
    }

    /** Новая война пары: ход начала и клетки сторон на её начало; прочий счёт — с нуля. */
    public void startWarRecord(int player, int other, int tilesOfPlayer, int tilesOfOther) {
        int owners = playerCount + 1;
        int forward = player * owners + other;
        int back = other * owners + player;
        warSince[forward] = turn;
        warSince[back] = turn;
        warChangeTurn[forward] = turn;
        warChangeTurn[back] = turn;
        warTilesAtStart[forward] = tilesOfPlayer;
        warTilesAtStart[back] = tilesOfOther;
        warKills[forward] = 0;
        warKills[back] = 0;
        warCaptures[forward] = 0;
        warCaptures[back] = 0;
        warRazed[forward] = 0;
        warRazed[back] = 0;
        warsEver[forward]++;
        warsEver[back]++;
    }

    /** Пара помирилась: ход мира для истории войн. */
    public void endWarRecord(int player, int other) {
        int owners = playerCount + 1;
        warPeaceTurn[player * owners + other] = turn;
        warPeaceTurn[other * owners + player] = turn;
    }

    /** Сколько войн было у пары за партию, включая идущую. */
    public int warsEver(int player, int other) {
        return warsEver[player * (playerCount + 1) + other];
    }

    /** Ход последнего мира пары; ноль — мира после войны ещё не было. */
    public int warPeaceTurn(int player, int other) {
        return warPeaceTurn[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} взял силой {@code player} за все войны партии. */
    public int warCapturesEver(int player, int other) {
        return warCapturesEver[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} разрушил {@code player} за все войны партии. */
    public int warRazedEver(int player, int other) {
        return warRazedEver[player * (playerCount + 1) + other];
    }

    /** Сколько сухопутных юнитов {@code other} убил {@code player} за все войны партии. */
    public int warKillsEver(int player, int other) {
        return warKillsEver[player * (playerCount + 1) + other];
    }

    /** Сколько раз пара подписывала союз против кого-то за партию. */
    public int alliancesEver(int player, int other) {
        return alliancesEver[player * (playerCount + 1) + other];
    }

    /** Сколько раз пара подписывала мир за партию. */
    public int peacesEver(int player, int other) {
        return peacesEver[player * (playerCount + 1) + other];
    }

    /** Сколько обменов пара подписала за партию. */
    public int tradesEver(int player, int other) {
        return tradesEver[player * (playerCount + 1) + other];
    }

    /** Пара подписала союз против кого-то: в память соратничества. */
    public void addAllianceRecord(int player, int other) {
        addPairRecord(alliancesEver, player, other);
    }

    /** Пара подписала мир. */
    public void addPeaceRecord(int player, int other) {
        addPairRecord(peacesEver, player, other);
    }

    /** Пара подписала обмен. */
    public void addTradeRecord(int player, int other) {
        addPairRecord(tradesEver, player, other);
    }

    private void addPairRecord(int[] record, int player, int other) {
        int owners = playerCount + 1;
        record[player * owners + other]++;
        record[other * owners + player]++;
    }

    public void addWarKill(int player, int other) {
        warKills[player * (playerCount + 1) + other]++;
        warKillsEver[player * (playerCount + 1) + other]++;
    }

    public void addWarCapture(int player, int other) {
        warCaptures[player * (playerCount + 1) + other]++;
        warCapturesEver[player * (playerCount + 1) + other]++;
        markWarChange(player, other);
    }

    public void addWarRazed(int player, int other) {
        warRazed[player * (playerCount + 1) + other]++;
        warRazedEver[player * (playerCount + 1) + other]++;
        markWarChange(player, other);
    }

    private void markWarChange(int player, int other) {
        warChangeTurn[player * (playerCount + 1) + other] = turn;
        warChangeTurn[other * (playerCount + 1) + player] = turn;
    }

    /** Помнит ли {@code victim} сорванную игроком сделку: обида за срыв ещё не сошла. */
    public boolean brokeDeal(int breaker, int victim) {
        return grievance(AttitudeParams.Grievance.BROKEN_DEAL.ordinal(), victim, breaker) > 0;
    }

    /** Внедрён ли у {@code host} шпион игрока. */
    public boolean hasSpy(int player, int host) {
        return Bits.get(spies, player * (playerCount + 1) + host);
    }

    public void setSpy(int player, int host, boolean planted) {
        if (planted) {
            Bits.set(spies, player * (playerCount + 1) + host);
        } else {
            Bits.clear(spies, player * (playerCount + 1) + host);
        }
    }

    /** Закрыта ли игроку новая попытка внедрить шпиона к {@code host} после провала. */
    public boolean spyBarred(int player, int host) {
        return Bits.get(spyBars, player * (playerCount + 1) + host);
    }

    public void setSpyBarred(int player, int host, boolean barred) {
        if (barred) {
            Bits.set(spyBars, player * (playerCount + 1) + host);
        } else {
            Bits.clear(spyBars, player * (playerCount + 1) + host);
        }
    }

    /** Помнит ли {@code victim}, что ловил шпионов или дипломатов игрока: обида за это ещё не сошла. */
    public boolean caughtSpying(int player, int victim) {
        return grievance(AttitudeParams.Grievance.CAUGHT_SPYING.ordinal(), victim, player) > 0;
    }

    /** Верхняя граница номеров сделок; среди номеров меньше неё бывают свободные, см. {@link #dealExists}. */
    public int dealSlots() {
        return dealSlots;
    }

    public boolean dealExists(int deal) {
        return deal >= 0 && deal < dealSlots && dealFirst[deal] != NONE;
    }

    /** Первая сторона сделки — та, что её предложила. */
    public int dealFirst(int deal) {
        return dealFirst[deal];
    }

    public int dealSecond(int deal) {
        return dealSecond[deal];
    }

    /** Ход, на котором сделка подписана. */
    public int dealSigned(int deal) {
        return dealSigned[deal];
    }

    /** Действующие пункты сделки; массив не менять. */
    public long[] dealItems(int deal) {
        return dealItems[deal];
    }

    /**
     * Записывает сделку без проверки правил; торговая сеть после этого пересчитывается.
     *
     * @return номер сделки: первый свободный
     */
    public int addDeal(int first, int second, long[] items) {
        int deal = 0;
        while (deal < dealSlots && dealFirst[deal] != NONE) {
            deal++;
        }
        if (deal == dealSlots) {
            if (dealSlots == dealFirst.length) {
                int size = dealSlots * 2;
                dealFirst = Arrays.copyOf(dealFirst, size);
                dealSecond = Arrays.copyOf(dealSecond, size);
                dealSigned = Arrays.copyOf(dealSigned, size);
                dealItems = Arrays.copyOf(dealItems, size);
            }
            dealSlots++;
        }
        dealFirst[deal] = (byte) first;
        dealSecond[deal] = (byte) second;
        dealSigned[deal] = turn;
        dealItems[deal] = items.clone();
        tradeStale = true;
        corruptionStale = true;
        return deal;
    }

    /** Убирает сделку; её номер освобождается. */
    public void removeDeal(int deal) {
        dealFirst[deal] = (byte) NONE;
        dealSecond[deal] = (byte) NONE;
        dealItems[deal] = null;
        tradeStale = true;
        corruptionStale = true;
    }

    // ---- Торговая сеть: хранилище для TradeRules

    /** Пора ли пересчитать, что до каких городов дошло. */
    /**
     * Номер состава городов: меняется, когда город появляется или стирается. По нему расчёты,
     * зависящие только от мест городов, узнают, что их пора повторить.
     */
    public int cityVersion() {
        return cityVersion;
    }

    public boolean tradeStale() {
        return tradeStale;
    }

    /**
     * Записывает пересчитанную торговую сеть.
     *
     * @param resources источников ресурса в сети города: {@code [city * число видов ресурсов + ресурс]};
     *                  с обменом между игроками может быть меньше нуля
     * @param luxuries  сколько видов роскоши дошло до каждого города
     * @param networks  сеть каждого города: номер города, с которого начался её разлив
     */
    public void setTrade(byte[] resources, short[] luxuries, int[] networks) {
        cityResources = resources;
        cityLuxuries = luxuries;
        cityNetworks = networks;
        tradeStale = false;
    }

    /** Устарел ли кэш коррупции. */
    public boolean corruptionStale() {
        return corruptionStale;
    }

    /**
     * Кладёт пересчитанный кэш коррупции ({@code CorruptionRules}): по городу — расстояние до ближайшего центра (минус
     * один — центров нет), сколько пунктов потерь и потолка снимают постройки города (в десятитысячных); по игроку — число
     * его чудес против коррупции. Массивы хранятся как есть.
     */
    public void setCorruptionCache(int[] distance, int[] reduction, int[] capReduction, int[] wonders) {
        corruptionDistance = distance;
        corruptionReduction = reduction;
        corruptionCapReduction = capReduction;
        corruptionWonders = wonders;
        corruptionStale = false;
    }

    public int cityCorruptionDistance(int city) {
        return corruptionDistance[city];
    }

    public int cityCorruptionReduction(int city) {
        return corruptionReduction[city];
    }

    public int cityCorruptionCapReduction(int city) {
        return corruptionCapReduction[city];
    }

    public int playerCorruptionWonders(int player) {
        return corruptionWonders[player];
    }

    /** Дошёл ли ресурс до города, по последнему пересчёту. */
    public boolean cityResource(int city, int resource) {
        return cityResources[city * map.resourceTypes().size() + resource] > 0;
    }

    /** Сколько источников ресурса в торговой сети города, по последнему пересчёту. */
    public int cityResourceCount(int city, int resource) {
        return Math.max(0, cityResources[city * map.resourceTypes().size() + resource]);
    }

    /**
     * То же с учётом обмена без нижней границы: свои источники плюс полученные минус отданные. Меньше
     * нуля — отдано больше, чем есть.
     */
    public int cityResourceBalance(int city, int resource) {
        return cityResources[city * map.resourceTypes().size() + resource];
    }

    /** Торговая сеть города, по последнему пересчёту: у городов одной сети номер одинаков. */
    public int cityNetwork(int city) {
        return cityNetworks[city];
    }

    /** Сколько видов роскоши дошло до города, по последнему пересчёту. */
    public int cityLuxuries(int city) {
        return cityLuxuries[city];
    }

    // ---- Колонии

    public int colonyCount() {
        return colonyCount;
    }

    /** Клетка колонии. Номер колонии непостоянен: после {@link #removeColony} его может занять другая. */
    public int colonyTile(int colony) {
        return colonyTile[colony];
    }

    public int colonyOwner(int colony) {
        return colonyOwner[colony];
    }

    /** Номер колонии на клетке или {@link #NONE}. */
    public int colonyAt(int tile) {
        for (int colony = 0; colony < colonyCount; colony++) {
            if (colonyTile[colony] == tile) {
                return colony;
            }
        }
        return NONE;
    }

    /** Заводит колонию без проверки правил. */
    public int addColony(int tile, int owner) {
        if (colonyCount == colonyTile.length) {
            colonyTile = Arrays.copyOf(colonyTile, colonyCount * 2);
            colonyOwner = Arrays.copyOf(colonyOwner, colonyCount * 2);
        }
        colonyTile[colonyCount] = tile;
        colonyOwner[colonyCount] = (byte) owner;
        tradeStale = true;
        corruptionStale = true;
        return colonyCount++;
    }

    /** Убирает колонию; её номер достаётся последней из оставшихся. */
    public void removeColony(int colony) {
        colonyCount--;
        colonyTile[colony] = colonyTile[colonyCount];
        colonyOwner[colony] = colonyOwner[colonyCount];
        tradeStale = true;
        corruptionStale = true;
    }

    // ---- Наместник и память о принуждении

    /** Что наместник делает в городе за игрока: биты {@link CityGovernor}. */
    public int cityGovernor(int city) {
        return cityGovernor[city];
    }

    public void setCityGovernor(int city, int flags) {
        cityGovernor[city] = (byte) flags;
    }

    /** С какими поручениями наместнику появляются новые города игрока. */
    public int playerGovernor(int player) {
        return playerGovernor[player];
    }

    public void setPlayerGovernor(int player, int flags) {
        playerGovernor[player] = (byte) flags;
    }

    /** Празднует ли город: состояние на конец прошлого хода ({@code MoodRules.updateCelebration}). */
    public boolean cityCelebrating(int city) {
        return cityCelebrating[city] != 0;
    }

    /** Меняет состояние праздника города и сообщает слушателю о начале и конце. */
    public void setCityCelebrating(int city, boolean celebrating) {
        if (cityCelebrating(city) == celebrating) {
            return;
        }
        cityCelebrating[city] = (byte) (celebrating ? 1 : 0);
        if (celebrating) {
            events.celebrationStarted(city);
        } else {
            events.celebrationEnded(city);
        }
    }

    /** Сколько ходов город ещё помнит принудительный труд; ноль — обиды нет. */
    public int cityResentment(int city) {
        return cityResentment[city];
    }

    public void setCityResentment(int city, int turns) {
        cityResentment[city] = (short) Math.min(Short.MAX_VALUE, Math.max(0, turns));
    }

    /** Сколько жителей города сопротивляется новому владельцу: они не работают и не едят. */
    public int cityResisters(int city) {
        return cityUnrest[city] & 0xFF;
    }

    /** Держава сопротивляющихся жителей (прежний владелец города); {@link #NONE} — сопротивления нет и не ждут. */
    public int cityResistNation(int city) {
        return (cityUnrest[city] >>> 8 & 0xFF) - 1;
    }

    /** Нынешнему владельцу город достался силой, а не перешёл сам и не основан им. */
    public boolean cityConquered(int city) {
        return cityLoot[city] > 0;
    }

    /** Сколько золота взял из казны прежнего владельца тот, кто захватил город; ноль — города не брали. */
    public int cityLoot(int city) {
        return Math.max(0, cityLoot[city] - 1);
    }

    /** У кого нынешний владелец отнял город; {@link #NONE} — город не взят силой. */
    public int cityTakenFrom(int city) {
        return cityLoot[city] > 0 ? cityTakenFrom[city] : NONE;
    }

    /**
     * Записывает, как город достался владельцу.
     *
     * @param loot добыча захватившего; {@link #NONE} — город перешёл сам, без боя
     * @param from у кого город взят
     */
    public void setCityLoot(int city, int loot, int from) {
        cityLoot[city] = loot < 0 ? 0 : loot + 1;
        cityTakenFrom[city] = (byte) from;
    }

    /**
     * Запоминает разрушенный город: руины остаются в мире насовсем, по порядку разрушения.
     *
     * @param victim чей это был город (у кого его отняли, если разрушил захватчик)
     * @param by     кто разрушил; {@link #NONE} — никто: город пропал с державой
     * @param loot   сколько золота взял разрушитель из казны жертвы
     * @param kind   {@link #RUIN_DESTROYED}, {@link #RUIN_RAZED} или {@link #RUIN_FALLEN}
     */
    public void addRuin(int tile, String name, int victim, int by, int loot, int kind) {
        if (ruinCount == ruinTile.length) {
            int size = ruinCount * 2;
            ruinTile = Arrays.copyOf(ruinTile, size);
            ruinVictim = Arrays.copyOf(ruinVictim, size);
            ruinBy = Arrays.copyOf(ruinBy, size);
            ruinLoot = Arrays.copyOf(ruinLoot, size);
            ruinTurn = Arrays.copyOf(ruinTurn, size);
            ruinKind = Arrays.copyOf(ruinKind, size);
            ruinName = Arrays.copyOf(ruinName, size);
        }
        ruinTile[ruinCount] = tile;
        ruinVictim[ruinCount] = victim;
        ruinBy[ruinCount] = by;
        ruinLoot[ruinCount] = loot;
        ruinTurn[ruinCount] = turn();
        ruinKind[ruinCount] = (byte) kind;
        ruinName[ruinCount] = name;
        ruinCount++;
    }

    /** Сколько городов разрушено за партию; номер руин постоянен. */
    /** Записывает гибель космического корабля игрока {@code victim}; {@code by} — кто погубил, или {@link #NONE}. */
    public void addSpaceshipLoss(int victim, int by) {
        if (spaceshipLossCount == spaceshipLossVictim.length) {
            spaceshipLossVictim = Arrays.copyOf(spaceshipLossVictim, spaceshipLossCount * 2);
            spaceshipLossBy = Arrays.copyOf(spaceshipLossBy, spaceshipLossCount * 2);
        }
        spaceshipLossVictim[spaceshipLossCount] = victim;
        spaceshipLossBy[spaceshipLossCount] = by;
        spaceshipLossCount++;
    }

    /** Сколько космических кораблей погибло за партию. */
    public int spaceshipLossCount() {
        return spaceshipLossCount;
    }

    /** Чей корабль погиб: номер записи журнала — от 0 до {@link #spaceshipLossCount}. */
    public int spaceshipLossVictim(int loss) {
        return spaceshipLossVictim[loss];
    }

    /** Кто погубил корабль, или {@link #NONE}. */
    public int spaceshipLossBy(int loss) {
        return spaceshipLossBy[loss];
    }

    public int ruinCount() {
        return ruinCount;
    }

    public int ruinTile(int ruin) {
        return ruinTile[ruin];
    }

    public String ruinName(int ruin) {
        return ruinName[ruin];
    }

    /** Чей это был город. */
    public int ruinVictim(int ruin) {
        return ruinVictim[ruin];
    }

    /** Кто его разрушил; {@link #NONE} — никто. */
    public int ruinBy(int ruin) {
        return ruinBy[ruin];
    }

    public int ruinLoot(int ruin) {
        return ruinLoot[ruin];
    }

    public int ruinTurn(int ruin) {
        return ruinTurn[ruin];
    }

    public int ruinKind(int ruin) {
        return ruinKind[ruin];
    }

    /** Город взят в этом ходу: кто из жителей станет сопротивляться, решится в конце хода. */
    public boolean cityUnsettled(int city) {
        return (cityUnrest[city] & 1 << 16) != 0;
    }

    /**
     * Записывает сопротивление в городе.
     *
     * @param nation    держава сопротивляющихся; {@link #NONE} — никакая
     * @param resisters сколько жителей сопротивляется: не больше жителей этой державы в городе
     * @param unsettled город только что взят, и сопротивление ещё не определено
     */
    public void setCityResistance(int city, int nation, int resisters, boolean unsettled) {
        int most = nation == NONE ? 0 : Math.min(0xFF, cityNationals(city, nation));
        cityUnrest[city] = Math.max(0, Math.min(most, resisters)) | (nation + 1) << 8 | (unsettled ? 1 << 16 : 0);
    }

    /** Игрок, основавший город: захват его не меняет. */
    public int cityFounder(int city) {
        return cityFounder[city];
    }

    /** Ход, на котором город основан; у городов сценария — ход его начала. */
    public int cityFoundedTurn(int city) {
        return cityFoundedTurn[city];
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

    /** Сколько культуры город накопил при этом игроке, когда тот им владел в последний раз; ноль — не владел. */
    public int cityPastCulture(int city, int player) {
        return cityPastCulture[city * (playerCount + 1) + player];
    }

    public void setCityPastCulture(int city, int player, int culture) {
        cityPastCulture[city * (playerCount + 1) + player] = culture;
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

    /** Корабль ли юнит (метка типа {@link UnitDef#TAG_SEA}): то же, что спросить метку, но без поиска в наборе. */
    public boolean unitSea(int unit) {
        return Bits.get(unitTypeSea, unitType[unit]);
    }

    /** Летающий ли юнит (метка типа {@link UnitDef#TAG_AIR}). */
    public boolean unitAir(int unit) {
        return Bits.get(unitTypeAir, unitType[unit]);
    }

    /** Сухопутный ли юнит: не корабль и не летающий. */
    public boolean unitLand(int unit) {
        return !Bits.get(unitTypeSea, unitType[unit]) && !Bits.get(unitTypeAir, unitType[unit]);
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
     * опыта выше или ниже сдвигает его на разницу между уровнями. У гражданского юнита (атака и защита
     * нулевые) здоровья нет вовсе — ноль: в бою ему нечего терять, он гибнет без единого раунда.
     */
    public int unitMaxHitPoints(int unit) {
        UnitDef def = unitTypes.get(unitType[unit]);
        if (def.attack() <= 0 && def.defense() <= 0) {
            return 0;
        }
        int base = def.hitPoints();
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
     * Ход, с которого приказ юнита, его цель и работа (у замыслов ИИ — стадия) не менялись: по нему видно, сколько
     * приказ ждёт без продвижения.
     */
    public int unitOrderTurn(int unit) {
        return unitOrderTurn[unit];
    }

    /**
     * Записывает приказ юнита без проверки правил.
     *
     * @param order номер {@code UnitOrder}
     * @param goal  клетка-цель или {@link #NONE}
     * @param job   работа, которую юнит тянет до цели: номер {@code Job} плюс один, или ноль
     */
    public void setUnitOrder(int unit, int order, int goal, int job) {
        if (unitOrder[unit] != order || unitGoal[unit] != goal) {
            unitPath[unit] = null;
        }
        if (unitOrder[unit] != order || unitGoal[unit] != goal || unitOrderJob[unit] != (byte) job) {
            unitOrderTurn[unit] = turn;
        }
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
                unitNation = Arrays.copyOf(unitNation, size);
                unitTile = Arrays.copyOf(unitTile, size);
                unitHitPoints = Arrays.copyOf(unitHitPoints, size);
                unitLevel = Arrays.copyOf(unitLevel, size);
                unitJob = Arrays.copyOf(unitJob, size);
                unitMoves = Arrays.copyOf(unitMoves, size);
                unitOrder = Arrays.copyOf(unitOrder, size);
                unitOrderJob = Arrays.copyOf(unitOrderJob, size);
                unitGoal = Arrays.copyOf(unitGoal, size);
                unitOrderTurn = Arrays.copyOf(unitOrderTurn, size);
                unitNext = Arrays.copyOf(unitNext, size);
                unitCarrier = Arrays.copyOf(unitCarrier, size);
                unitPath = Arrays.copyOf(unitPath, size);
                unitPathAt = Arrays.copyOf(unitPathAt, size);
            }
            unit = unitSlots++;
        }
        UnitDef def = unitTypes.get(type);
        unitType[unit] = (short) type;
        unitOwner[unit] = (byte) owner;
        playerUnits[owner]++;
        playerArmy[owner] += armyCount(type);
        unitNation[unit] = (byte) owner;
        // Варвары — всегда низший уровень опыта.
        unitLevel[unit] = (byte) (owner == playerCount ? 0 : rules.startExperience());
        unitHitPoints[unit] = (short) unitMaxHitPoints(unit);
        unitMoves[unit] = (short) (def.moves() * moveScale());
        unitJob[unit] = 0;
        unitOrder[unit] = 0;
        unitOrderJob[unit] = 0;
        unitGoal[unit] = NONE;
        unitOrderTurn[unit] = turn;
        unitCarrier[unit] = NONE;
        unitPath[unit] = null;
        Bits.set(playerSeen, owner);
        playerKings[owner] += (short) (Bits.get(unitTypeKing, type) ? 1 : 0);
        link(unit, tile);
        unitSight(unit, owner, tile, 1);
        events.unitAdded(unit);
        return unit;
    }

    /**
     * Убирает юнита из мира; его номер освобождается. Груз убранного корабля на воде пропадает вместе
     * с ним (на воде без корабля сухопутному стоять негде), а в городе сходит на берег.
     */
    public void removeUnit(int unit) {
        events.unitRemoved(unit);
        int tile = unitTile[unit];
        boolean water = map.isWater(tile);
        for (int other = tileFirstUnit[tile]; other != NONE; ) {
            int next = unitNext[other];
            if (unitCarrier[other] == unit) {
                unitCarrier[other] = NONE;
                if (water) {
                    removeUnit(other);
                }
            }
            other = next;
        }
        unlink(unit);
        unitSight(unit, unitOwner[unit], tile, -1);
        unitCarrier[unit] = NONE;
        if (Bits.get(unitTypeKing, unitType[unit])) {
            playerKings[unitOwner[unit]]--;
            playerKingsLost[unitOwner[unit]]++;
        }
        playerUnits[unitOwner[unit]]--;
        playerArmy[unitOwner[unit]] -= armyCount(unitType[unit]);
        unitPath[unit] = null;
        unitType[unit] = (short) NONE;
        if (freeUnitCount == freeUnits.length) {
            freeUnits = Arrays.copyOf(freeUnits, freeUnitCount * 2);
        }
        freeUnits[freeUnitCount++] = unit;
    }

    /**
     * Меняет тип юнита без проверки правил (улучшение устаревшего): опыт, приказ, очки движения остаются, урон —
     * тот же в очках здоровья, но не ниже одного; обзор пересчитывается по новому типу (радар).
     */
    public void setUnitType(int unit, int type) {
        if (type < 0 || type >= unitTypes.size()) {
            throw new IllegalArgumentException("Unknown unit type " + type);
        }
        int lost = unitMaxHitPoints(unit) - unitHitPoints[unit];
        int owner = unitOwner[unit];
        int tile = unitTile[unit];
        unitSight(unit, owner, tile, -1);
        playerKings[owner] -= (short) (Bits.get(unitTypeKing, unitType[unit]) ? 1 : 0);
        playerArmy[owner] += armyCount(type) - armyCount(unitType[unit]);
        unitType[unit] = (short) type;
        playerKings[owner] += (short) (Bits.get(unitTypeKing, type) ? 1 : 0);
        int max = unitMaxHitPoints(unit);
        unitHitPoints[unit] = (short) (max == 0 ? 0 : Math.max(1, max - lost));
        unitSight(unit, owner, tile, 1);
    }

    /** Корабль, на борту которого юнит, или {@link #NONE}. Груз стоит на клетке своего корабля. */
    public int unitCarrier(int unit) {
        return unitCarrier[unit];
    }

    /**
     * Сажает юнита на корабль или ({@link #NONE}) снимает с него без проверки правил. Клетку юнита не
     * меняет: корабль должен стоять там же.
     */
    public void setUnitCarrier(int unit, int carrier) {
        unitCarrier[unit] = carrier;
    }

    /** Сколько юнитов на борту корабля. */
    public int cargoCount(int carrier) {
        int count = 0;
        for (int unit = tileFirstUnit[unitTile[carrier]]; unit != NONE; unit = unitNext[unit]) {
            count += unitCarrier[unit] == carrier ? 1 : 0;
        }
        return count;
    }

    /** Переставляет юнита на клетку, не трогая его очков движения. */
    public void setUnitTile(int unit, int tile) {
        int from = unitTile[unit];
        unlink(unit);
        link(unit, tile);
        if (from != tile) {
            // Сперва новый обзор, потом снять старый: общие клетки не мигают «скрылась — показалась».
            unitSight(unit, unitOwner[unit], tile, 1);
            unitSight(unit, unitOwner[unit], from, -1);
            events.unitMoved(unit, from, tile);
        }
    }

    /** Кому мир сообщает о событиях ({@link WorldEvents}); по умолчанию — никому. */
    public void setEvents(WorldEvents events) {
        this.events = events == null ? WorldEvents.NONE : events;
    }

    /** Слушатель событий мира: правила сообщают ему о том, что мир сам не замечает (снятый покров). */
    public WorldEvents events() {
        return events;
    }

    private transient WorldEvents events = WorldEvents.NONE;

    /** Передаёт юнита другому игроку без проверки правил; национальность остаётся прежней. */
    public void setUnitOwner(int unit, int owner) {
        events.unitOwnerChanged(unit, unitOwner[unit], owner);
        if (Bits.get(unitTypeKing, unitType[unit])) {
            playerKings[unitOwner[unit]]--;
            playerKingsLost[unitOwner[unit]]++;
            playerKings[owner]++;
        }
        Bits.set(playerSeen, owner);
        playerUnits[unitOwner[unit]]--;
        playerUnits[owner]++;
        playerArmy[unitOwner[unit]] -= armyCount(unitType[unit]);
        playerArmy[owner] += armyCount(unitType[unit]);
        int previous = unitOwner[unit];
        unitOwner[unit] = (byte) owner;
        if (previous != owner) {
            unitSight(unit, owner, unitTile[unit], 1);
            unitSight(unit, previous, unitTile[unit], -1);
        }
    }

    /** Путь юнита по приказу идти: клетки от начала до цели; {@code null} — не проложен. Массив не менять. */
    public int[] unitPath(int unit) {
        return unitPath[unit];
    }

    /** Номер клетки пути, на которой юнит стоял, когда путь записывали. */
    public int unitPathAt(int unit) {
        return unitPathAt[unit];
    }

    /** Запоминает путь юнита; {@code null} — забыть. Массив хранится как есть: после передачи его не менять. */
    public void setUnitPath(int unit, int[] path, int at) {
        unitPath[unit] = path;
        unitPathAt[unit] = at;
    }

    /** Сколько юнитов у владельца; номер варваров — {@link #barbarianPlayer()}. */
    public int unitCountOf(int owner) {
        return playerUnits[owner];
    }

    /**
     * Численность армии державы: сколько у неё юнитов с атакой (все, что в городах и на кораблях тоже); щиты и цена
     * не в счёте. Невоенные (рабочие, поселенцы) не считаются. От неё растёт коррупция ({@code CorruptionRules}).
     */
    public long armyUnits(int owner) {
        return playerArmy[owner];
    }

    /** Приводит массив праздника к длине массивов городов (для сохранений, в которых его ещё не было). */
    void resizeCelebration() {
        cityCelebrating = Arrays.copyOf(cityCelebrating, cityResentment.length);
    }

    /** Считает численность армий всех держав заново по юнитам (для сохранений, в которых её ещё не было). */
    void rebuildArmy() {
        Arrays.fill(playerArmy, 0);
        for (int unit = 0; unit < unitSlots; unit++) {
            if (unitExists(unit)) {
                playerArmy[unitOwner[unit]] += armyCount(unitType[unit]);
            }
        }
    }

    private long armyCount(int type) {
        return unitTypes.get(type).attack() > 0 ? 1 : 0;
    }

    /** Сколько клеток суши на карте. */
    public int landTiles() {
        return landTiles;
    }

    /** Национальность юнита: держава, в которой он появился. У захваченного рабочего она не владельца. */
    public int unitNation(int unit) {
        return unitNation[unit];
    }

    public void setUnitNation(int unit, int nation) {
        unitNation[unit] = (byte) nation;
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
            cityGovernor = Arrays.copyOf(cityGovernor, size);
            cityResentment = Arrays.copyOf(cityResentment, size);
            cityCelebrating = Arrays.copyOf(cityCelebrating, size);
            cityUnrest = Arrays.copyOf(cityUnrest, size);
            cityLoot = Arrays.copyOf(cityLoot, size);
            cityTakenFrom = Arrays.copyOf(cityTakenFrom, size);
            cityFounder = Arrays.copyOf(cityFounder, size);
            cityFoundedTurn = Arrays.copyOf(cityFoundedTurn, size);
            cityPastCulture = Arrays.copyOf(cityPastCulture, size * (playerCount + 1));
            cityNationals = Arrays.copyOf(cityNationals, size * (playerCount + 1));
            cityBuildings = Arrays.copyOf(cityBuildings, (Math.max(1, size * buildings.size()) + 63) >>> 6);
        }
        int city = cityCount++;
        cityVersion++;
        cityConstruction[city] = (short) NONE;
        cityTile[city] = tile;
        cityOwner[city] = (byte) owner;
        cityPopulation[city] = (short) population;
        Arrays.fill(cityNationals, city * (playerCount + 1), (city + 1) * (playerCount + 1), (short) 0);
        cityNationals[city * (playerCount + 1) + owner] = (short) population;
        cityName[city] = name;
        cityBuild[city] = (short) NONE;
        cityGovernor[city] = playerGovernor[owner];
        cityResentment[city] = 0;
        cityCelebrating[city] = 0;
        cityUnrest[city] = 0;
        cityLoot[city] = 0;
        cityFounder[city] = (byte) owner;
        cityFoundedTurn[city] = turn();
        tradeStale = true;
        corruptionStale = true;
        Bits.set(playerSeen, owner);
        if (capital) {
            cityCapital[city >>> 6] |= 1L << city;
        }
        tileCity[tile] = (short) city;
        look(owner, tile, vision.cityRadius(), false, 1);
        return city;
    }

    /**
     * Стирает город с карты без проверки правил: его клетки становятся ничьими (и жители других городов с них
     * уходят), постройки пропадают.
     * Номер стёртого города достаётся последнему — номера городов после этого непостоянны.
     */
    public void removeCity(int city) {
        cityVersion++;
        int last = cityCount - 1;
        int owners = playerCount + 1;
        int count = buildings.size();
        tileCity[cityTile[city]] = (short) NONE;
        // Обзор снимается, когда города уже нет: владелец запомнит пустую клетку.
        look(cityOwner[city], cityTile[city], vision.cityRadius(), false, -1);
        for (int tile = 0; tile < tileBorderCity.length; tile++) {
            if (tileBorderCity[tile] == city) {
                int owner = tileOwner[tile];
                tileBorderCity[tile] = (short) NONE;
                tileOwner[tile] = (byte) NONE;
                // Клетку в его границах мог обрабатывать и соседний город того же владельца: ничью — не может.
                tileWorker[tile] = (short) NONE;
                look(owner, tile, vision.radius(), false, -1);
            }
            if (tileWorker[tile] == city) {
                tileWorker[tile] = (short) NONE;
            }
        }
        if (city != last) {
            cityTile[city] = cityTile[last];
            cityOwner[city] = cityOwner[last];
            cityPopulation[city] = cityPopulation[last];
            cityName[city] = cityName[last];
            setCapital(city, isCapital(last));
            cityFoodStock[city] = cityFoodStock[last];
            cityShieldStock[city] = cityShieldStock[last];
            cityBuild[city] = cityBuild[last];
            cityCulture[city] = cityCulture[last];
            cityConstruction[city] = cityConstruction[last];
            cityGovernor[city] = cityGovernor[last];
            cityResentment[city] = cityResentment[last];
            cityCelebrating[city] = cityCelebrating[last];
            cityUnrest[city] = cityUnrest[last];
            cityLoot[city] = cityLoot[last];
            cityTakenFrom[city] = cityTakenFrom[last];
            cityFounder[city] = cityFounder[last];
            cityFoundedTurn[city] = cityFoundedTurn[last];
            System.arraycopy(cityPastCulture, last * owners, cityPastCulture, city * owners, owners);
            System.arraycopy(cityNationals, last * owners, cityNationals, city * owners, owners);
            for (int building = 0; building < count; building++) {
                if (Bits.get(cityBuildings, last * count + building)) {
                    Bits.set(cityBuildings, city * count + building);
                } else {
                    Bits.clear(cityBuildings, city * count + building);
                }
            }
            tileCity[cityTile[city]] = (short) city;
            for (int tile = 0; tile < tileBorderCity.length; tile++) {
                if (tileBorderCity[tile] == last) {
                    tileBorderCity[tile] = (short) city;
                }
                if (tileWorker[tile] == last) {
                    tileWorker[tile] = (short) city;
                }
            }
        }
        // Освободившийся номер должен достаться следующему городу чистым.
        setCapital(last, false);
        cityName[last] = null;
        cityFoodStock[last] = 0;
        cityShieldStock[last] = 0;
        cityUnrest[last] = 0;
        cityLoot[last] = 0;
        cityCulture[last] = 0;
        Arrays.fill(cityPastCulture, last * owners, (last + 1) * owners, 0);
        Arrays.fill(cityNationals, last * owners, (last + 1) * owners, (short) 0);
        for (int building = 0; building < count; building++) {
            Bits.clear(cityBuildings, last * count + building);
        }
        cityCount--;
        tradeStale = true;
        corruptionStale = true;
    }

    /** Отдаёт клетку в территорию города (и его владельца). */
    public void claimTile(int tile, int city) {
        int previous = tileOwner[tile];
        tileOwner[tile] = cityOwner[city];
        if (previous != cityOwner[city]) {
            look(cityOwner[city], tile, vision.radius(), false, 1);
            look(previous, tile, vision.radius(), false, -1);
        }
        tileBorderCity[tile] = (short) city;
        tradeStale = true;
        corruptionStale = true;
    }

    /** Отмечает, какой город обрабатывает клетку; {@link #NONE} — никакой. */
    public void setTileWorker(int tile, int city) {
        tileWorker[tile] = (short) city;
    }

    /** Передаёт город другому игроку вместе с клетками его территории. Столицей он быть перестаёт. */
    public void setCityOwner(int city, int owner) {
        int previous = cityOwner[city];
        cityOwner[city] = (byte) owner;
        cityCapital[city >>> 6] &= ~(1L << city);
        tradeStale = true;
        corruptionStale = true;
        if (previous != owner) {
            look(owner, cityTile[city], vision.cityRadius(), false, 1);
        }
        for (int tile = 0; tile < tileBorderCity.length; tile++) {
            if (tileBorderCity[tile] == city) {
                int was = tileOwner[tile];
                tileOwner[tile] = (byte) owner;
                if (was != owner) {
                    look(owner, tile, vision.radius(), false, 1);
                    look(was, tile, vision.radius(), false, -1);
                }
            }
        }
        if (previous != owner) {
            look(previous, cityTile[city], vision.cityRadius(), false, -1);
        }
    }

    public void setCapital(int city, boolean capital) {
        corruptionStale = true;
        if (capital) {
            cityCapital[city >>> 6] |= 1L << city;
        } else {
            cityCapital[city >>> 6] &= ~(1L << city);
        }
    }

    /**
     * Меняет население города и вместе с ним счёт национальностей: новые жители — державы владельца,
     * убывают сперва чужие (из самой многочисленной чужой национальности), потом свои.
     */
    public void setCityPopulation(int city, int population) {
        while (cityPopulation[city] > population) {
            removeCitizen(city);
        }
        if (population > cityPopulation[city]) {
            addCitizens(city, cityOwner[city], population - cityPopulation[city]);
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
        if (cityResisters(city) > 0) {
            // Сопротивляющиеся убывают первыми.
            from = cityResistNation(city);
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
    public int cityNationals(int city, int player) {
        return cityNationals[city * (playerCount + 1) + player];
    }

    // ---- Отпечаток

    /** Части отпечатка: игроки, клетки, города, юниты, отношения и сделки, остальное (лагеря, колонии, руины, победа). */
    public static final int PRINT_PLAYERS = 0;
    public static final int PRINT_TILES = 1;
    public static final int PRINT_CITIES = 2;
    public static final int PRINT_UNITS = 3;
    public static final int PRINT_RELATIONS = 4;
    public static final int PRINT_OTHER = 5;
    public static final int PRINT_PARTS = 6;

    /**
     * Отпечаток всего состояния партии, влияющего на игру: два мира с одним отпечатком дальше играют одинаково
     * (с одинаковым генератором). Свободные номера юнитов и сделок в него не входят, а порядок номеров
     * свободных юнитов — входит: от него зависят номера новых. Ничего не выделяет.
     */
    public long fingerprint() {
        long hash = 0x5EED;
        for (int part = 0; part < PRINT_PARTS; part++) {
            hash = mix(hash, fingerprint(part));
        }
        return hash;
    }

    /** Отпечаток одной части состояния ({@code PRINT_*}): по нему видно, где разошлись два мира. */
    public long fingerprint(int part) {
        long hash = part + 1;
        int owners = playerCount + 1;
        switch (part) {
            case PRINT_PLAYERS -> {
                for (int player = 0; player < owners; player++) {
                    hash = mix(hash, playerCiv[player] == null ? 0 : playerCiv[player].id().hashCode());
                    hash = mix(hash, playerGold[player]);
                    hash = mix(hash, playerScienceRate[player] << 8 | playerLuxuryRate[player] & 0xFF);
                    hash = mix(hash, playerResearch[player]);
                    hash = mix(hash, playerBeakers[player]);
                    hash = mix(hash, playerResearchTurns[player]);
                    for (int i = 0; i < playerQueueLength[player]; i++) {
                        hash = mix(hash, playerQueue[player * techs.size() + i]);
                    }
                    hash = mix(hash, playerCitiesFounded[player]);
                    hash = mix(hash, playerGovernment[player] << 8 | playerAnarchy[player] & 0xFF);
                    hash = mix(hash, playerGovernor[player]);
                    hash = mix(hash, playerPoints[player]);
                    hash = mix(hash, playerScore[player]);
                    hash = mix(hash, playerCitiesLost[player]);
                    hash = mix(hash, (long) playerKings[player] << 16 | playerKingsLost[player] & 0xFFFF);
                }
                hash = mix(hash, playerTechs);
                hash = mix(hash, playerHuman);
                hash = mix(hash, playerDefeated);
                hash = mix(hash, playerSeen);
            }
            case PRINT_TILES -> {
                for (int tile = 0; tile < tileOwner.length; tile++) {
                    hash = mix(hash, (long) tileOwner[tile] << 48 | (long) (tileBorderCity[tile] & 0xFFFF) << 32
                            | (long) (tileCity[tile] & 0xFFFF) << 16 | tileWorker[tile] & 0xFFFF);
                    hash = mix(hash, (long) tileImprovements[tile] << 32 | map.coverIndex(tile) & 0xFFFF);
                    for (int at = tile * Job.SLOTS; at < (tile + 1) * Job.SLOTS; at++) {
                        hash = mix(hash, (tileJob[at] & 0xFF) << 16 | tileJobProgress[at] & 0xFFFF);
                    }
                    hash = mix(hash, tileFirstUnit[tile]);
                }
                hash = mix(hash, railroadTiles);
            }
            case PRINT_CITIES -> {
                hash = mix(hash, cityCount);
                hash = mix(hash, cityVersion);
                int count = buildings.size();
                for (int city = 0; city < cityCount; city++) {
                    hash = mix(hash, cityTile[city]);
                    hash = mix(hash, (long) cityOwner[city] << 32 | cityPopulation[city] & 0xFFFF);
                    hash = mix(hash, cityName[city] == null ? 0 : cityName[city].hashCode());
                    hash = mix(hash, isCapital(city) ? 1 : 0);
                    hash = mix(hash, cityFoodStock[city]);
                    hash = mix(hash, cityShieldStock[city]);
                    hash = mix(hash, (long) cityBuild[city] << 32 | cityConstruction[city] & 0xFFFF);
                    hash = mix(hash, cityCulture[city]);
                    hash = mix(hash, (long) cityGovernor[city] << 32 | (long) cityCelebrating[city] << 16 | cityResentment[city] & 0xFFFF);
                    hash = mix(hash, cityUnrest[city]);
                    hash = mix(hash, (long) cityLoot[city] << 8 | cityTakenFrom[city] & 0xFF);
                    hash = mix(hash, (long) cityFoundedTurn[city] << 8 | cityFounder[city] & 0xFF);
                    hash = mix(hash, cityLuxuries.length > city ? cityLuxuries[city] : 0);
                    for (int player = 0; player < owners; player++) {
                        hash = mix(hash, (long) cityPastCulture[city * owners + player] << 16
                                | cityNationals[city * owners + player] & 0xFFFF);
                    }
                    long built = 0;
                    for (int building = 0; building < count; building++) {
                        built = Bits.get(cityBuildings, city * count + building) ? built * 31 + building + 1 : built;
                    }
                    hash = mix(hash, built);
                }
                int resources = Math.min(cityResources.length, cityCount * map.resourceTypes().size());
                for (int i = 0; i < resources; i++) {
                    hash = mix(hash, cityResources[i]);
                }
                hash = mix(hash, tradeStale ? 1 : 0);
                for (int building = 0; building < count; building++) {
                    hash = mix(hash, wonderBuilder[building]);
                }
            }
            case PRINT_UNITS -> {
                hash = mix(hash, unitSlots);
                for (int unit = 0; unit < unitSlots; unit++) {
                    if (unitType[unit] == NONE) {
                        continue;
                    }
                    hash = mix(hash, (long) unit << 32 | (long) (unitType[unit] & 0xFFFF) << 16 | (unitOwner[unit] & 0xFF) << 8
                            | unitNation[unit] & 0xFF);
                    hash = mix(hash, (long) unitTile[unit] << 32 | (long) (unitHitPoints[unit] & 0xFFFF) << 16
                            | unitMoves[unit] & 0xFFFF);
                    hash = mix(hash, (long) (unitLevel[unit] & 0xFF) << 24 | (unitJob[unit] & 0xFF) << 16
                            | (unitOrder[unit] & 0xFF) << 8 | unitOrderJob[unit] & 0xFF);
                    hash = mix(hash, (long) unitGoal[unit] << 32 | unitNext[unit] & 0xFFFFFFFFL);
                    hash = mix(hash, (long) unitCarrier[unit] << 32 | unitOrderTurn[unit] & 0xFFFFFFFFL);
                    if (unitPath[unit] != null) {
                        hash = mix(hash, unitPathAt[unit]);
                        hash = mix(hash, unitPath[unit]);
                    }
                }
                for (int i = 0; i < freeUnitCount; i++) {
                    hash = mix(hash, freeUnits[i]);
                }
            }
            case PRINT_RELATIONS -> {
                hash = mix(hash, wars);
                hash = mix(hash, lockedRelations);
                hash = mix(hash, scenarioAllies);
                hash = mix(hash, proposalPrint);
                hash = mix(hash, proposalTurn);
                hash = mix(hash, contacts);
                hash = mix(hash, embassies);
                hash = mix(hash, spies);
                hash = mix(hash, spyBars);
                hash = mix(hash, grievances);
                hash = mix(hash, favors);
                hash = mix(hash, warSince);
                hash = mix(hash, warChangeTurn);
                hash = mix(hash, warTilesAtStart);
                hash = mix(hash, warKills);
                hash = mix(hash, warCaptures);
                hash = mix(hash, warRazed);
                hash = mix(hash, warsEver);
                hash = mix(hash, warPeaceTurn);
                hash = mix(hash, warCapturesEver);
                hash = mix(hash, warRazedEver);
                hash = mix(hash, warKillsEver);
                hash = mix(hash, alliancesEver);
                hash = mix(hash, peacesEver);
                hash = mix(hash, tradesEver);
                hash = mix(hash, dealSlots);
                for (int deal = 0; deal < dealSlots; deal++) {
                    if (dealFirst[deal] == NONE) {
                        continue;
                    }
                    hash = mix(hash, (long) deal << 32 | (dealFirst[deal] & 0xFF) << 8 | dealSecond[deal] & 0xFF);
                    hash = mix(hash, dealSigned[deal]);
                    hash = mix(hash, dealItems[deal]);
                }
            }
            case PRINT_OTHER -> {
                hash = mix(hash, turn);
                hash = mix(hash, (long) winner << 8 | winKind & 0xFF);
                hash = mix(hash, campCount);
                for (int camp = 0; camp < campCount; camp++) {
                    hash = mix(hash, (long) campTile[camp] << 32 | (campStock[camp] & 0xFFFF) << 8
                            | campUprising[camp] & 0xFF);
                }
                hash = mix(hash, (long) barbarianSeenType[0] << 16 | barbarianSeenType[1] & 0xFFFF);
                hash = mix(hash, colonyCount);
                for (int colony = 0; colony < colonyCount; colony++) {
                    hash = mix(hash, (long) colonyTile[colony] << 8 | colonyOwner[colony] & 0xFF);
                }
                hash = mix(hash, spaceshipLossCount);
                for (int loss = 0; loss < spaceshipLossCount; loss++) {
                    hash = mix(hash, (long) spaceshipLossVictim[loss] << 32 | spaceshipLossBy[loss] & 0xFFFFFFFFL);
                }
                hash = mix(hash, ruinCount);
                for (int ruin = 0; ruin < ruinCount; ruin++) {
                    hash = mix(hash, ruinTile[ruin]);
                    hash = mix(hash, (long) ruinVictim[ruin] << 32 | ruinBy[ruin] & 0xFFFFFFFFL);
                    hash = mix(hash, (long) ruinLoot[ruin] << 32 | ruinTurn[ruin] & 0xFFFFFFFFL);
                    hash = mix(hash, ruinKind[ruin]);
                    hash = mix(hash, ruinName[ruin] == null ? 0 : ruinName[ruin].hashCode());
                }
                hash = mix(hash, victoryTileList);
            }
            default -> throw new IllegalArgumentException("Unknown fingerprint part " + part);
        }
        return hash;
    }

    private static long mix(long hash, long value) {
        hash = (hash ^ value) * 0x9E3779B97F4A7C15L;
        return hash ^ hash >>> 29;
    }

    private static long mix(long hash, long[] values) {
        hash = mix(hash, values.length);
        for (long value : values) {
            hash = mix(hash, value);
        }
        return hash;
    }

    private static long mix(long hash, int[] values) {
        hash = mix(hash, values.length);
        for (int value : values) {
            hash = mix(hash, value);
        }
        return hash;
    }

    // ---- Обзор: туман войны

    /** Есть ли в партии туман войны ({@code GameRules.vision}); без него каждый видит всю карту. */
    public boolean fog() {
        return sight.length > 0;
    }

    /** Видит ли игрок клетку сейчас. Без тумана и для варваров — всегда. */
    public boolean visible(int player, int tile) {
        return !tracked(player) || sight[player * tileCount() + tile] > 0;
    }

    /** Разведал ли игрок клетку: хоть раз видел её или получил её на карте. Без тумана и для варваров — всегда. */
    public boolean explored(int player, int tile) {
        return !tracked(player) || Bits.get(explored, player * tileCount() + tile);
    }

    /** Сколько смотрящих игрока видят клетку сейчас; без тумана — ноль. Для проверок и отладки. */
    public int sightCount(int player, int tile) {
        return tracked(player) ? sight[player * tileCount() + tile] : 0;
    }

    /**
     * Улучшения клетки, какими игрок их знает: видимой — настоящие, разведанной и скрытой — запомненные, когда
     * она скрылась; неразведанной — ноль.
     */
    public int knownImprovements(int player, int tile) {
        if (visible(player, tile)) {
            return tileImprovements[tile];
        }
        return explored(player, tile) ? seenImprovements[player * tileCount() + tile] : 0;
    }

    /** Чья клетка, насколько это знает игрок (как {@link #knownImprovements}); не знает — {@link #NONE}. */
    public int knownOwner(int player, int tile) {
        if (visible(player, tile)) {
            return tileOwner[tile];
        }
        return explored(player, tile) ? seenOwner[player * tileCount() + tile] : NONE;
    }

    /** Сколько записей о запомненных городах у всех игроков; номер записи непостоянен. */
    public int cityMemoryCount() {
        return cityMemoryCount;
    }

    /** Чья это память о городе. */
    public int cityMemoryPlayer(int memory) {
        return cityMemoryPlayer[memory];
    }

    public int cityMemoryTile(int memory) {
        return cityMemoryTile[memory];
    }

    /** Чьим был город, когда игрок видел его последний раз. */
    public int cityMemoryOwner(int memory) {
        return cityMemoryOwner[memory];
    }

    public int cityMemorySize(int memory) {
        return cityMemorySize[memory];
    }

    public String cityMemoryName(int memory) {
        return cityMemoryName[memory];
    }

    /**
     * Запись о городе, который игрок помнит на клетке, или {@link #NONE}. Память есть только о скрытых клетках:
     * город на видимой клетке игрок видит сам.
     */
    public int cityMemoryAt(int player, int tile) {
        if (!tracked(player) || !Bits.get(cityMemoryBits, player * tileCount() + tile)) {
            return NONE;
        }
        for (int memory = 0; memory < cityMemoryCount; memory++) {
            if (cityMemoryPlayer[memory] == player && cityMemoryTile[memory] == tile) {
                return memory;
            }
        }
        return NONE;
    }

    /**
     * Игрок узнаёт клетку от другого (обмен картами): она становится разведанной, а память о ней — тем, что
     * знает {@code source}: видит он её — настоящим, нет — его памятью. Клетку, которую игрок видит сам, не трогает.
     */
    public void learnTile(int player, int tile, int source) {
        if (!tracked(player) || visible(player, tile) || !explored(source, tile)) {
            return;
        }
        int at = player * tileCount() + tile;
        Bits.set(explored, at);
        forgetCity(player, tile);
        if (visible(source, tile) || !tracked(source)) {
            remember(player, tile);
            return;
        }
        int from = source * tileCount() + tile;
        seenImprovements[at] = seenImprovements[from];
        seenOwner[at] = seenOwner[from];
        int memory = cityMemoryAt(source, tile);
        if (memory != NONE) {
            addCityMemory(player, tile, cityMemoryOwner[memory], cityMemorySize[memory], cityMemoryName[memory]);
        }
    }

    /**
     * Пересчитывает, кто что видит, с нуля по юнитам, городам и территории. Обзор ведётся по ходу дела
     * (шаг юнита, город, граница), поэтому нужен только для проверки: итог должен совпасть с тем, что был.
     * Клетки, которые скрылись или показались при пересчёте, разведываются и запоминаются как обычно.
     */
    public void rebuildVision() {
        if (!fog()) {
            return;
        }
        short[] before = sight.clone();
        Arrays.fill(sight, (short) 0);
        // Пересчёт без побочных действий: разведку и память правим ниже по разнице.
        rebuilding = true;
        for (int unit = 0; unit < unitSlots; unit++) {
            if (unitExists(unit)) {
                unitSight(unit, unitOwner[unit], unitTile[unit], 1);
            }
        }
        for (int city = 0; city < cityCount; city++) {
            look(cityOwner[city], cityTile[city], vision.cityRadius(), false, 1);
        }
        for (int tile = 0; tile < tileOwner.length; tile++) {
            look(tileOwner[tile], tile, vision.radius(), false, 1);
        }
        rebuilding = false;
        int tiles = tileCount();
        for (int at = 0; at < sight.length; at++) {
            if (before[at] > 0 && sight[at] == 0) {
                remember(at / tiles, at % tiles);
            } else if (before[at] == 0 && sight[at] > 0) {
                Bits.set(explored, at);
                forgetCity(at / tiles, at % tiles);
            }
        }
    }

    private transient boolean rebuilding;

    private int tileCount() {
        return tileOwner.length;
    }

    /** Ведётся ли обзор игрока: есть туман и это игрок, а не варвары и не «никто». */
    private boolean tracked(int player) {
        return sight.length > 0 && player >= 0 && player < playerCount;
    }

    /** Обзор юнита на клетке: прибавить ({@code delta} = 1) или снять (-1). */
    private void unitSight(int unit, int owner, int tile, int delta) {
        look(owner, tile, vision.radius(), Bits.get(unitTypeRadar, unitType[unit]), delta);
    }

    /**
     * Смотрящий игрока на клетке {@code at} видит клетки в {@code radius} шагов; с возвышенности — ещё кольцо,
     * если между ними есть клетка ниже; с радаром — на {@code radarRadius}, сквозь рельеф. Снятие ({@code delta}
     * = -1) обходит ровно те же клетки, что прибавление: карта неизменна.
     */
    private void look(int player, int at, int radius, boolean radar, int delta) {
        if (!tracked(player)) {
            return;
        }
        GridTopology grid = map.grid();
        int height = tileHeight[at];
        int radarRadius = radar ? vision.radarRadius() : 0;
        int reach = Math.max(height > 0 ? radius + 1 : radius, radarRadius);
        int count = grid.area(at, reach, sightArea);
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int row = player * tileCount();
        for (int i = 0; i < count; i++) {
            int tile = sightArea[i];
            int distance = grid.distance(at, tile);
            boolean seen = distance <= radius || distance <= radarRadius;
            for (int d = 0; !seen && height > 0 && distance == radius + 1 && d < directions; d++) {
                int between = neighbors[tile * directions + d];
                seen = between == at || between != GridTopology.NO_TILE && tileHeight[between] < height
                        && grid.distance(at, between) == radius;
            }
            if (seen) {
                touch(row + tile, player, tile, delta);
            }
        }
    }

    private void touch(int index, int player, int tile, int delta) {
        if (delta > 0) {
            if (sight[index]++ == 0 && !rebuilding) {
                Bits.set(explored, index);
                forgetCity(player, tile);
            }
        } else if (--sight[index] == 0 && !rebuilding) {
            remember(player, tile);
        }
    }

    /** Клетка скрылась от игрока: он запоминает её такой, какой видел последней. */
    private void remember(int player, int tile) {
        int at = player * tileCount() + tile;
        seenImprovements[at] = tileImprovements[tile];
        seenOwner[at] = tileOwner[tile];
        forgetCity(player, tile);
        int city = tileCity[tile];
        if (city != NONE) {
            addCityMemory(player, tile, cityOwner[city], cityPopulation[city], cityName[city]);
        }
    }

    private void addCityMemory(int player, int tile, int owner, int size, String name) {
        if (cityMemoryCount == cityMemoryTile.length) {
            int length = cityMemoryCount * 2;
            cityMemoryPlayer = Arrays.copyOf(cityMemoryPlayer, length);
            cityMemoryTile = Arrays.copyOf(cityMemoryTile, length);
            cityMemoryOwner = Arrays.copyOf(cityMemoryOwner, length);
            cityMemorySize = Arrays.copyOf(cityMemorySize, length);
            cityMemoryName = Arrays.copyOf(cityMemoryName, length);
        }
        int memory = cityMemoryCount++;
        cityMemoryPlayer[memory] = (byte) player;
        cityMemoryTile[memory] = tile;
        cityMemoryOwner[memory] = (byte) owner;
        cityMemorySize[memory] = (short) size;
        cityMemoryName[memory] = name;
        Bits.set(cityMemoryBits, player * tileCount() + tile);
    }

    private void forgetCity(int player, int tile) {
        int memory = cityMemoryAt(player, tile);
        if (memory == NONE) {
            return;
        }
        Bits.clear(cityMemoryBits, player * tileCount() + tile);
        int last = --cityMemoryCount;
        cityMemoryPlayer[memory] = cityMemoryPlayer[last];
        cityMemoryTile[memory] = cityMemoryTile[last];
        cityMemoryOwner[memory] = cityMemoryOwner[last];
        cityMemorySize[memory] = cityMemorySize[last];
        cityMemoryName[memory] = cityMemoryName[last];
        cityMemoryName[last] = null;
    }
}
