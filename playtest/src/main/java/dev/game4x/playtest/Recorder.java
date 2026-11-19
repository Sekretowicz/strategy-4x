package dev.game4x.playtest;

import dev.game4x.core.ai.Campaign;
import dev.game4x.core.ai.CitizenOracle;
import dev.game4x.core.ai.CitySites;
import dev.game4x.core.ai.MilitaryPower;
import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.ai.ProductionPlanner;
import dev.game4x.core.ai.WorkerNeed;
import dev.game4x.core.ai.WorkerPlanner;
import dev.game4x.core.ai.Reach;
import dev.game4x.core.ai.UnitRole;
import dev.game4x.core.ai.WarDecision;
import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.MoodRules;
import dev.game4x.core.rules.CorruptionRules;
import dev.game4x.core.rules.GovernmentRules;
import dev.game4x.core.rules.OccupationRules;
import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.rules.TradeRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.VictoryRules;
import dev.game4x.core.view.WorldEvents;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import dev.game4x.core.world.WorldSave;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Всё, что плейтест собирает о партии: замеры метрик раз в несколько ходов, число юнитов каждого типа в те же
 * моменты, ряды по городам, итоги по типам, журнал событий и журнал решений (что построено и почему город
 * взялся за это). Читает мир и планировщики напрямую — это инструмент, а не клиент границы ядра. Слушает события
 * мира и трассу военного ИИ, а после хода каждого игрока сверяет расстановку жителей ({@link #playerMoved}); в
 * мире ничего не меняет.
 * <p>
 * В сохранение партии ({@link PlaytestRun#save}) запись идёт целиком, по полям: все, кроме {@code transient} — ими
 * помечены мир и рабочая память. Новое поле-счётчик сохранится само; поле-ссылку на объект — пометить.
 */
final class Recorder implements MilitaryTrace, WorldEvents {

    /** Доли занятой суши, у которых запоминается ход: «когда заселено». */
    static final int[] CLAIM_MARKS = {25, 50, 75, 90, 95, 100};
    /** Сколько лучших вариантов производства остаётся в записи о решении. */
    private static final int ALTERNATIVES = 3;
    /** Все типы событий журнала (поле {@code type}); каждый, что пишет {@link #event}, здесь — тест это сверяет. */
    static final List<String> EVENT_TYPES = List.of("city_founded", "city_taken", "city_destroyed", "defeated",
            "unit_captured", "tech", "era", "war", "peace", "deal", "deal_broken", "campaign_planned",
            "campaign_launched", "campaign_won", "campaign_abandoned", "convoy_departed", "colonists_sailed",
            "hunt_planned", "camp_cleared", "hunt_dropped", "proposal", "offer", "note");
    /** Все виды записей журнала решений (поле {@code kind}). */
    static final List<String> DECISION_KINDS = List.of("built", "gone", "production", "work");

    /** Сверять ли расстановку жителей точным перебором: это дорого, а на ход партии не влияет. Из спеки. */
    transient boolean checkOracle = true;

    final transient World world;
    final int players;
    /** Владельцев с варварами: их номер — {@code players}. */
    final int owners;
    private final transient GridTopology grid;
    /** Род каждого типа юнита: одна из метрик от SETTLERS до OTHER_UNITS. */
    private final transient Metric[] kind;
    final int land;

    /** Накопительные метрики по игроку. */
    private final int[][] counters;
    /** По владельцу и типу: появилось и пропало; бои — напал, из них победил, защищался, из них выстоял. */
    final int[][] built;
    final int[][] gone;
    final int[][] attacks;
    final int[][] attacksWon;
    final int[][] defenses;
    final int[][] defensesHeld;
    /** Те же бои, но только с варварами. */
    final int[][] barbarianAttacks;
    final int[][] barbarianAttacksWon;
    final int[][] barbarianDefenses;
    final int[][] barbarianDefensesHeld;
    int campsAppeared;
    int campsGone;
    int violations;
    final List<String> firstViolations = new ArrayList<>();
    /** Ход, который сейчас играется (с единицы); после партии — последний сыгранный. */
    int turn;
    /** Ход последнего основанного города: всего и по игроку; ход, на котором занята такая доля суши. */
    int lastCityTurn;
    final int[] lastCityTurnOf;
    final int[] claimTurn = new int[CLAIM_MARKS.length];

    final List<Integer> sampleTurns = new ArrayList<>();
    /** Замеры: [игрок][метрика], [метрика мира], [игрок][тип юнита] — живых и построенных с начала партии. */
    final List<int[][]> samples = new ArrayList<>();
    final List<int[]> globalSamples = new ArrayList<>();
    final List<int[][]> typeSamples = new ArrayList<>();
    final List<int[][]> builtSamples = new ArrayList<>();
    /** Ресурсы: [игрок][ресурс] — клеток с ним в границах игрока и городов, до которых он дошёл по сети. */
    final List<int[][]> resourceTileSamples = new ArrayList<>();
    final List<int[][]> resourceCitySamples = new ArrayList<>();
    /** Что строят города игрока в момент замера: id → число городов. */
    final List<List<Map<String, Integer>>> producingSamples = new ArrayList<>();
    /** Ряды города по его клетке: каждый замер — {жители, излишек еды, щиты, торговля} и что строит. */
    final TreeMap<Integer, List<Object[]>> citySamples = new TreeMap<>();
    final List<Map<String, Object>> events = new ArrayList<>();
    /** Журнал решений: достроенные юниты и постройки и выбор производства с его слагаемыми. */
    final List<Map<String, Object>> decisions = new ArrayList<>();

    /** Состояние на конец прошлого хода — по нему видно, что случилось за ход. */
    private int[] cityTiles = new int[0];
    private int[] cityOwners = new int[0];
    private String[] cityNames = new String[0];
    private int[] cityProduction = new int[0];
    private int[] cityStock = new int[0];
    /** Поле «шахта или орошение» каждой клетки на конец прошлого хода ({@code Job.Layer.FIELD}). */
    private final byte[] fields;
    private final transient CitizenOracle oracle = new CitizenOracle();
    /** Гарнизон города на конец прошлого хода: при переходе города он пропадает раньше, чем это видно. */
    private int[] cityGarrison = new int[0];
    private boolean[][] cityBuildings = new boolean[0][];
    private int[] campTiles = new int[0];
    private final boolean[][] knew;
    /** Эпоха каждого игрока на прошлом ходу: смена пишется событием {@code era}. */
    private final int[] eraOf;
    private final boolean[][] war;
    private final boolean[] defeated;

    /** Игрок-человек в партии из прототипа; {@code World.NONE} — за всех ходит ИИ. */
    int human = World.NONE;
    private final transient Pathfinder pathfinder;
    private final transient Pathfinder.Scratch scratch;
    private final transient Reach reach;
    /**
     * Места под город глазами ИИ в начале хода ({@link CitySites#unreserved}): оценка каждой клетки по игроку,
     * {@code null} — у игрока не было поселенцев. Ею сравниваются место города и место, предложенное ИИ.
     */
    private int[][] siteScores = new int[0][];
    /**
     * Что ИИ предложил поселенцу в первое начало хода, когда тот был (по номеру юнита): место ({@code NO_TILE} —
     * никакого), откуда, на каком ходу, и клетки в досягаемости с ценой места по мерке {@link CitySites#best}
     * (оценка минус путь; {@link CitySites#NO_SITE} — не место). {@code null} в клетках — предложения ещё не было.
     * ИИ сам выбирает место один раз и идёт к нему, поэтому и сравнивается это первое предложение.
     */
    private int[] proposedSite = new int[0];
    private int[] proposedFrom = new int[0];
    private int[] proposedTurn = new int[0];
    private int[][] proposedTiles = new int[0][];
    private int[][] proposedValues = new int[0][];
    /** Поселенцы, пропавшие за ход: номер юнита в момент пропажи, владелец, клетка и номер записи предложения. */
    private int goneCount;
    private int[] goneOwner = new int[4];
    private int[] goneTile = new int[4];
    private int[] goneSite = new int[4];
    private int[] goneFrom = new int[4];
    private int[] goneTurn = new int[4];
    private int[][] goneTiles = new int[4][];
    private int[][] goneValues = new int[4][];
    /** Свободные рабочие человека в начале хода, их клетка и работа, которую им дал бы ИИ (клетка, номер Job). */
    private int[] workers = new int[0];
    private int[] workerFrom = new int[0];
    private int[] workerTaskTile = new int[0];
    private int[] workerTaskJob = new int[0];

    Recorder(World world) {
        this.world = world;
        this.players = world.playerCount();
        this.owners = players + 1;
        this.grid = world.map().grid();
        int types = world.unitTypes().size();
        kind = new Metric[types];
        for (int type = 0; type < types; type++) {
            kind[type] = kind(world.unitTypes().get(type));
        }
        int landTiles = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            landTiles += world.map().isWater(tile) ? 0 : 1;
        }
        land = landTiles;
        counters = new int[owners][Metric.values().length];
        built = new int[owners][types];
        gone = new int[owners][types];
        attacks = new int[owners][types];
        attacksWon = new int[owners][types];
        defenses = new int[owners][types];
        defensesHeld = new int[owners][types];
        barbarianAttacks = new int[owners][types];
        barbarianAttacksWon = new int[owners][types];
        barbarianDefenses = new int[owners][types];
        barbarianDefensesHeld = new int[owners][types];
        lastCityTurnOf = new int[players];
        knew = new boolean[players][world.techs().size()];
        eraOf = new int[players];
        for (int player = 0; player < players; player++) {
            eraOf[player] = ResearchRules.era(world, player);
        }
        war = new boolean[players][players];
        defeated = new boolean[players];
        pathfinder = new Pathfinder(grid);
        scratch = pathfinder.newScratch();
        reach = new Reach(grid);
        fields = new byte[grid.tileCount()];
        for (int tile = 0; tile < fields.length; tile++) {
            fields[tile] = (byte) Job.Layer.FIELD.of(world.tileImprovements(tile));
        }
        remember();
    }

    private static Metric kind(UnitDef def) {
        if (def.tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
            return Metric.SETTLERS;
        }
        if (UnitRole.TERRAFORM.of(def)) {
            return Metric.WORKERS;
        }
        if (def.tags().contains(UnitDef.TAG_SEA)) {
            return Metric.NAVAL;
        }
        if (def.tags().contains(UnitDef.TAG_AIR)) {
            return Metric.OTHER_UNITS;
        }
        if (UnitRole.ARTILLERY.of(def)) {
            return Metric.ARTILLERY;
        }
        boolean offense = UnitRole.OFFENSE.of(def);
        boolean defense = UnitRole.DEFENSE.of(def);
        if (offense && defense) {
            return def.attack() > def.defense() ? Metric.OFFENSE : Metric.DEFENSE;
        }
        return offense ? Metric.OFFENSE : defense ? Metric.DEFENSE : Metric.OTHER_UNITS;
    }

    String kindOf(int type) {
        return kind[type].key();
    }

    // ---- В начале хода

    /**
     * Что предложил бы ИИ до того, как игрок пошёл: место каждому поселенцу и работу каждому свободному рабочему
     * человека. После хода с этим сравнивается сделанное: основанный город ({@code city_founded}) и решения
     * {@code work}. Планировщики спрашиваются заново, в мире ничего не меняется.
     */
    void turnStarting() {
        goneCount = 0;
        siteScores = new int[players][];
        if (proposedSite.length < world.unitSlots()) {
            int slots = world.unitSlots();
            proposedSite = java.util.Arrays.copyOf(proposedSite, slots);
            proposedFrom = java.util.Arrays.copyOf(proposedFrom, slots);
            proposedTurn = java.util.Arrays.copyOf(proposedTurn, slots);
            proposedTiles = java.util.Arrays.copyOf(proposedTiles, slots);
            proposedValues = java.util.Arrays.copyOf(proposedValues, slots);
        }
        // Новым поселенцам — место, как его выбрал бы AiPlayer: с местами, обещанными другим, по порядку номеров.
        CitySites[] sites = new CitySites[players];
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!settler(unit)) {
                continue;
            }
            int owner = world.unitOwner(unit);
            if (siteScores[owner] == null) {
                CitySites fair = CitySites.unreserved(world, owner);
                int[] scores = new int[grid.tileCount()];
                for (int tile = 0; tile < scores.length; tile++) {
                    scores[tile] = world.map().isWater(tile) ? CitySites.NO_SITE : fair.score(tile);
                }
                siteScores[owner] = scores;
            }
            if (proposedTiles[unit] != null) {
                continue;
            }
            sites[owner] = sites[owner] == null ? new CitySites(world, owner) : sites[owner];
            int best = sites[owner].best(unit, reach);
            CitySites.Weights weights = CitySites.Weights.DEFAULT;
            int turnCost = world.cityCountOf(owner) == 0 ? weights.firstCityTurn() : weights.turn();
            int[] tiles = new int[reach.count()];
            int[] values = new int[tiles.length];
            for (int i = 0; i < tiles.length; i++) {
                tiles[i] = reach.tile(i);
                int score = sites[owner].score(tiles[i]);
                values[i] = score == CitySites.NO_SITE || score < weights.minScore() ? CitySites.NO_SITE
                        : score - turnCost * Reach.turns(world, unit, reach.cost(tiles[i]));
            }
            proposedSite[unit] = best;
            proposedFrom[unit] = world.unitTile(unit);
            proposedTurn[unit] = turn;
            proposedTiles[unit] = tiles;
            proposedValues[unit] = values;
            if (best != GridTopology.NO_TILE) {
                sites[owner].reserve(best);
            }
        }
        workers = new int[0];
        if (human == World.NONE) {
            return;
        }
        // Рабочие — по порядку номеров и с бронью клеток, как их раздаёт AiPlayer.
        int[] risk = new int[world.map().grid().tileCount()];
        WorkerPlanner works = new WorkerPlanner(world, human, WorkerPlanner.danger(world, human, reach, risk), risk,
                pathfinder, scratch);
        int count = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            count += idleWorker(unit) ? 1 : 0;
        }
        workers = new int[count];
        workerFrom = new int[count];
        workerTaskTile = new int[count];
        workerTaskJob = new int[count];
        int next = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!idleWorker(unit)) {
                continue;
            }
            WorkerPlanner.Task task = works.choose(unit, reach);
            if (task != null) {
                works.reserve(task.tile());
            }
            workers[next] = unit;
            workerFrom[next] = world.unitTile(unit);
            workerTaskTile[next] = task == null ? GridTopology.NO_TILE : task.tile();
            workerTaskJob[next] = task == null ? 0 : task.job().stored();
            next++;
        }
    }

    private boolean settler(int unit) {
        return world.unitExists(unit) && world.unitOwner(unit) < players
                && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY);
    }

    /** Рабочий человека без приказа и без работы: такому ИИ сам выбрал бы дело. */
    private boolean idleWorker(int unit) {
        return world.unitExists(unit) && world.unitOwner(unit) == human && WorkerPlanner.isWorker(world, unit)
                && !world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)
                && world.unitOrder(unit) == UnitOrder.NONE.ordinal() && world.unitJob(unit) == 0;
    }

    /** Чем за ход занялись свободные рабочие человека — рядом с тем, что им предлагал ИИ. */
    private void worked() {
        for (int i = 0; i < workers.length; i++) {
            int unit = workers[i];
            if (!world.unitExists(unit) || world.unitOwner(unit) != human) {
                continue;
            }
            int tile = world.unitTile(unit);
            int order = world.unitOrder(unit);
            String did;
            int at = tile;
            int job = 0;
            if (world.unitJob(unit) != 0) {
                job = world.unitJob(unit);
                did = name(Job.of(job));
            } else if (world.unitOrderJob(unit) != 0) {
                job = world.unitOrderJob(unit);
                at = world.unitGoal(unit);
                did = name(Job.of(job)) + "_to";
            } else if (order == UnitOrder.GO_TO.ordinal()) {
                at = world.unitGoal(unit);
                did = "go_to";
            } else if (order != UnitOrder.NONE.ordinal()) {
                did = UnitOrder.values()[order].name().toLowerCase(java.util.Locale.ROOT);
            } else {
                did = tile == workerFrom[i] ? "idle" : "moved";
            }
            Map<String, Object> entry = decision("work", human, World.NONE, "unit", world.unitDef(unit).id());
            entry.put("x", grid.x(workerFrom[i]));
            entry.put("y", grid.y(workerFrom[i]));
            entry.put("did", did);
            entry.put("atX", grid.x(at));
            entry.put("atY", grid.y(at));
            int task = workerTaskTile[i];
            if (task == GridTopology.NO_TILE) {
                entry.put("ai", "nothing");
            } else {
                entry.put("ai", name(Job.of(workerTaskJob[i])));
                entry.put("aiX", grid.x(task));
                entry.put("aiY", grid.y(task));
            }
            // Тот же выбор: та же работа на той же клетке — начатая или та, к которой рабочий идёт или уже дошёл
            // (возьмётся на следующем ходу); или оба без дела.
            boolean same = task == GridTopology.NO_TILE ? job == 0 && order == UnitOrder.NONE.ordinal()
                    && tile == workerFrom[i] : at == task && (job == workerTaskJob[i] || job == 0
                    && (order == UnitOrder.GO_TO.ordinal() || order == UnitOrder.NONE.ordinal()));
            entry.put("same", same);
        }
        workers = new int[0];
    }

    private static String name(Job job) {
        return job == null ? "-" : job.name().toLowerCase(java.util.Locale.ROOT);
    }

    // ---- После хода каждого игрока

    /**
     * Ход ИИ игрока только что кончился: расстановка жителей его городов — та, что выбрал ИИ, конец хода её ещё
     * не тронул. Сверяет её с точным перебором ({@link CitizenOracle}).
     */
    void playerMoved(int player) {
        if (!checkOracle) {
            return;
        }
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != player || MoodRules.disorder(world, city)) {
                continue;
            }
            oracle.check(world, city);
            count(player, Metric.ORACLE_CHECKS);
            add(player, Metric.ORACLE_WORSE, oracle.loss() > 0 ? 1 : 0);
            add(player, Metric.ORACLE_LOSS, oracle.loss());
            add(player, Metric.ORACLE_MISSED_GROWTH, oracle.missedGrowth(world, city) ? 1 : 0);
        }
    }

    // ---- После каждого хода

    /** Сравнивает мир с концом прошлого хода и пишет случившееся в журналы. */
    void turnPlayed() {
        boolean[] still = new boolean[cityTiles.length];
        MilitaryPower forces = null;
        for (int city = 0; city < world.cityCount(); city++) {
            int tile = world.cityTile(city);
            int owner = world.cityOwner(city);
            int old = -1;
            for (int i = 0; i < cityTiles.length; i++) {
                old = cityTiles[i] == tile ? i : old;
            }
            if (old < 0) {
                // Основан за ход — тем, кто основал: город мог тут же перейти к другой державе (культурой), и
                // владелец уже не тот (иначе у нового владельца settlers_lost уходил в минус).
                int founder = world.cityFounder(city);
                count(founder, Metric.CITIES_FOUNDED);
                lastCityTurn = turn;
                if (founder < players) {
                    lastCityTurnOf[founder] = turn;
                }
                founded(city, founder);
                if (founder != owner) {
                    count(owner, Metric.CITIES_TAKEN);
                    count(founder, Metric.CITIES_LOST);
                    event("city_taken", "player", label(owner), "from", label(founder), "city", world.cityName(city),
                            "how", world.cityConquered(city) ? "captured" : "defected", "population",
                            world.cityPopulation(city), "garrison", 0, "sameTurn", true);
                }
            } else {
                still[old] = true;
                if (cityOwners[old] != owner) {
                    count(owner, Metric.CITIES_TAKEN);
                    count(cityOwners[old], Metric.CITIES_LOST);
                    event("city_taken", "player", label(owner), "from", label(cityOwners[old]), "city",
                            world.cityName(city), "how", world.cityConquered(city) ? "captured" : "defected",
                            "population", world.cityPopulation(city), "garrison", cityGarrison[old]);
                }
                // Смена, а не достройка: достроенное забирает щиты из ящика, при смене они остаются.
                if (cityOwners[old] == owner && cityProduction[old] != production(city) && cityStock[old] > 0
                        && world.cityShieldStock(city) >= cityStock[old]) {
                    count(owner, Metric.PRODUCTION_SWITCHES);
                }
                for (int building = 0; building < world.buildings().size(); building++) {
                    if (world.hasBuilding(city, building) && !cityBuildings[old][building]) {
                        count(owner, Metric.BUILDINGS_BUILT);
                        decision("built", owner, city, "building", world.buildings().get(building).id());
                    }
                }
            }
            if (owner < players && (old < 0 || cityProduction[old] != production(city))
                    && production(city) != World.NONE) {
                forces = forces == null ? ProductionPlanner.Weights.DEFAULT.forces(world) : forces;
                chose(city, forces);
            }
        }
        for (int old = 0; old < cityTiles.length; old++) {
            if (!still[old]) {
                count(cityOwners[old], Metric.CITIES_LOST);
                event("city_destroyed", "from", label(cityOwners[old]), "city", cityNames[old]);
            }
        }
        for (int camp = 0; camp < world.campCount(); camp++) {
            campsAppeared += contains(campTiles, world.campTile(camp)) ? 0 : 1;
        }
        for (int tile : campTiles) {
            boolean left = false;
            for (int camp = 0; camp < world.campCount(); camp++) {
                left |= world.campTile(camp) == tile;
            }
            campsGone += left ? 0 : 1;
        }
        for (int player = 0; player < players; player++) {
            for (int tech = 0; tech < knew[player].length; tech++) {
                if (!knew[player][tech] && world.knows(player, tech)) {
                    event("tech", "player", label(player), "tech", world.techs().get(tech).id(), "era",
                            world.techs().get(tech).era());
                }
            }
            int era = ResearchRules.era(world, player);
            if (era != eraOf[player]) {
                event("era", "player", label(player), "era", era);
                eraOf[player] = era;
            }
            for (int other = player + 1; other < players; other++) {
                // Войну с выбывшим снимает само выбывание (VictoryRules.defeat): это не мир, её конец — событие defeated.
                boolean out = world.playerDefeated(player) || world.playerDefeated(other);
                if (war[player][other] != world.atWar(player, other) && !(out && !world.atWar(player, other))) {
                    // freeSites — мест под город, которые у игрока ещё есть по мерке решения о войне ИИ; агрессор — на
                    // кого жертва в обиде за войну (AttitudeRules), «-» — не узнать (обид в правилах нет, союз).
                    boolean war = world.atWar(player, other);
                    event(war ? "war" : "peace", "player", label(player), "with",
                            label(other), "freeLandPercent", freeLand() * 100 / Math.max(1, land),
                            "playerFreeSites", freeSites(player), "withFreeSites", freeSites(other),
                            "aggressor", !war ? "-" : aggressor(player, other));
                }
            }
            if (!defeated[player] && world.playerDefeated(player)) {
                event("defeated", "player", label(player));
            }
        }
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int field = Job.Layer.FIELD.of(world.tileImprovements(tile));
            if (field != fields[tile]) {
                int owner = world.tileOwner(tile);
                if (fields[tile] != 0 && field != 0 && owner >= 0 && owner < players) {
                    count(owner, Metric.FIELD_REPLACED);
                }
                fields[tile] = (byte) field;
            }
        }
        int claimed = (land - freeLand()) * 100 / Math.max(1, land);
        for (int mark = 0; mark < CLAIM_MARKS.length; mark++) {
            if (claimTurn[mark] == 0 && claimed >= CLAIM_MARKS[mark]) {
                claimTurn[mark] = turn;
            }
        }
        worked();
        remember();
    }

    /** Кто из двоих начал их войну: на кого другой в обиде за войну; оба или никто — «-». */
    private String aggressor(int player, int other) {
        boolean first = AttitudeRules.grievance(world, other, player, AttitudeParams.Grievance.WAR) > 0;
        boolean second = AttitudeRules.grievance(world, player, other, AttitudeParams.Grievance.WAR) > 0;
        return first == second ? "-" : label(first ? player : other);
    }

    private static boolean contains(int[] tiles, int tile) {
        for (int each : tiles) {
            if (each == tile) {
                return true;
            }
        }
        return false;
    }

    /** Что город строит одним числом: постройки — за типами юнитов; {@code World.NONE} — ничего. */
    private int production(int city) {
        return world.cityConstruction(city) != World.NONE ? world.unitTypes().size() + world.cityConstruction(city)
                : world.cityBuild(city);
    }

    private String productionName(int city) {
        return world.cityConstruction(city) != World.NONE ? world.buildings().get(world.cityConstruction(city)).id()
                : world.cityBuild(city) != World.NONE ? world.unitTypes().get(world.cityBuild(city)).id() : "-";
    }

    int freeLand() {
        int free = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            free += !world.map().isWater(tile) && world.tileOwner(tile) == World.NONE ? 1 : 0;
        }
        return free;
    }

    /** Новый город: где, чем богата округа, далеко ли от своих. */
    private void founded(int city, int owner) {
        int tile = world.cityTile(city);
        int[] area = new int[64];
        int count = grid.area(tile, 2, area);
        int food = 0;
        int shields = 0;
        int commerce = 0;
        int water = 0;
        int resources = 0;
        for (int i = 0; i < count; i++) {
            food += CityRules.food(world, area[i]);
            shields += CityRules.shields(world, area[i]);
            commerce += CityRules.commerce(world, area[i]);
            water += world.map().isWater(area[i]) ? 1 : 0;
            resources += world.map().resourceAt(area[i]) != null ? 1 : 0;
        }
        int nearest = -1;
        for (int other = 0; other < world.cityCount(); other++) {
            if (other != city && world.cityOwner(other) == owner) {
                int distance = grid.distance(tile, world.cityTile(other));
                nearest = nearest < 0 ? distance : Math.min(nearest, distance);
            }
        }
        event("city_founded", "player", label(owner), "city", world.cityName(city), "x", grid.x(tile), "y",
                grid.y(tile), "terrain", world.map().terrainAt(tile).id(), "areaTiles", count, "areaFood", food,
                "areaShields", shields, "areaCommerce", commerce, "areaWater", water, "areaResources", resources,
                "river", world.map().rivers().borders(tile), "nearestOwnCity", nearest);
        site(events.get(events.size() - 1), owner, tile);
    }

    /**
     * Место нового города против того, что ИИ предложил поселенцу, который его основал, в его первый ход: оценка
     * места и предложенного сейчас, в начале хода основания ({@link CitySites#score} без обещанных мест; места,
     * которое с тех пор заняли, нет — {@code aiSiteTaken}), и место основанного по мерке ИИ (оценка минус путь,
     * {@link CitySites#best}) среди мест, до которых поселенец мог дойти в тот ход ({@code siteRank} из
     * {@code sitesInReach}, 1 — предложенное; места дальше досягаемости ранга нет).
     */
    private void site(Map<String, Object> event, int owner, int tile) {
        int gone = -1;
        for (int i = 0; i < goneCount; i++) {
            gone = goneTile[i] == tile && goneOwner[i] == owner ? i : gone;
        }
        if (gone < 0 || owner >= siteScores.length || siteScores[owner] == null) {
            return;
        }
        int[] scores = siteScores[owner];
        event.put("settlerX", grid.x(goneFrom[gone]));
        event.put("settlerY", grid.y(goneFrom[gone]));
        event.put("settlerTurn", goneTurn[gone]);
        if (scores[tile] != CitySites.NO_SITE) {
            event.put("siteScore", scores[tile]);
        }
        int[] tiles = goneTiles[gone];
        int[] values = goneValues[gone];
        int value = CitySites.NO_SITE;
        int sites = 0;
        for (int i = 0; i < tiles.length; i++) {
            value = tiles[i] == tile ? values[i] : value;
            sites += values[i] != CitySites.NO_SITE ? 1 : 0;
        }
        if (value != CitySites.NO_SITE) {
            int rank = 1;
            for (int each : values) {
                rank += each != CitySites.NO_SITE && each > value ? 1 : 0;
            }
            event.put("siteRank", rank);
            event.put("sitesInReach", sites);
        }
        int best = goneSite[gone];
        if (best == GridTopology.NO_TILE) {
            event.put("aiSite", "none");
            return;
        }
        event.put("aiSiteX", grid.x(best));
        event.put("aiSiteY", grid.y(best));
        event.put("aiSiteDistance", grid.distance(tile, best));
        if (best == tile || scores[best] != CitySites.NO_SITE) {
            event.put("aiSiteScore", best == tile ? scores[tile] : scores[best]);
        } else {
            event.put("aiSiteTaken", true);
        }
    }

    /**
     * Город взялся за новое производство: спрашиваем планировщик о том же городе и пишем, из чего сложилась оценка
     * выбранного и что было рядом. Спрашиваем после хода и без нужд военного замысла, поэтому планировщик может
     * назвать лучшим другое ({@code plannerTop}) — тогда выбор сделан замыслом или в других обстоятельствах.
     */
    private void chose(int city, MilitaryPower forces) {
        int owner = world.cityOwner(city);
        boolean building = world.cityConstruction(city) != World.NONE;
        int index = building ? world.cityConstruction(city) : world.cityBuild(city);
        List<Object[]> options = new ArrayList<>();
        ProductionPlanner.Weights weights = ProductionPlanner.Weights.DEFAULT;
        ProductionPlanner.choose(world, city, new CitySites(world, owner), forces, weights,
                (isBuilding, option, turns, terms, score) -> {
                    if (score > 0) {
                        options.add(new Object[] {isBuilding, option, turns, score, terms.clone()});
                    }
                });
        options.sort((a, b) -> Long.compare((long) b[3], (long) a[3]));
        Map<String, Object> entry = decision("production", owner, city, building ? "building" : "unit",
                productionName(city));
        entry.put("cityPopulation", world.cityPopulation(city));
        entry.put("cityShields", CityRules.cityShields(world, city));
        List<Map<String, Object>> alternatives = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) {
            Object[] option = options.get(i);
            boolean chosen = (boolean) option[0] == building && (int) option[1] == index;
            if (chosen) {
                entry.put("rank", i + 1);
                entry.put("turns", option[2]);
                entry.put("score", option[3]);
                entry.put("why", terms((long[]) option[4]));
            }
            if (i < ALTERNATIVES && !chosen) {
                Map<String, Object> other = new LinkedHashMap<>();
                other.put("id", (boolean) option[0] ? world.buildings().get((int) option[1]).id()
                        : world.unitTypes().get((int) option[1]).id());
                other.put("turns", option[2]);
                other.put("score", option[3]);
                other.put("why", terms((long[]) option[4]));
                alternatives.add(other);
            }
        }
        entry.put("options", options.size());
        entry.put("alternatives", alternatives);
    }

    /** Ненулевые слагаемые оценки по именам {@code ProductionPlanner.Term}. */
    private static Map<String, Long> terms(long[] terms) {
        Map<String, Long> named = new LinkedHashMap<>();
        ProductionPlanner.Term[] names = ProductionPlanner.Term.values();
        for (int i = 0; i < names.length && i < terms.length; i++) {
            if (terms[i] != 0) {
                named.put(names[i].name().toLowerCase(java.util.Locale.ROOT), terms[i]);
            }
        }
        return named;
    }

    private void remember() {
        int cities = world.cityCount();
        cityTiles = new int[cities];
        cityOwners = new int[cities];
        cityNames = new String[cities];
        cityProduction = new int[cities];
        cityStock = new int[cities];
        cityGarrison = new int[cities];
        cityBuildings = new boolean[cities][world.buildings().size()];
        for (int city = 0; city < cities; city++) {
            cityTiles[city] = world.cityTile(city);
            cityOwners[city] = world.cityOwner(city);
            cityNames[city] = world.cityName(city);
            cityProduction[city] = production(city);
            cityStock[city] = world.cityShieldStock(city);
            cityGarrison[city] = OccupationRules.garrison(world, city);
            for (int building = 0; building < cityBuildings[city].length; building++) {
                cityBuildings[city][building] = world.hasBuilding(city, building);
            }
        }
        campTiles = new int[world.campCount()];
        for (int camp = 0; camp < campTiles.length; camp++) {
            campTiles[camp] = world.campTile(camp);
        }
        for (int player = 0; player < players; player++) {
            for (int tech = 0; tech < knew[player].length; tech++) {
                knew[player][tech] = world.knows(player, tech);
            }
            for (int other = 0; other < players; other++) {
                war[player][other] = other != player && world.atWar(player, other);
            }
            defeated[player] = world.playerDefeated(player);
        }
    }

    /**
     * Мест под город у игрока по мерке решения о войне; у державы без городов мерки нет ({@code WarDecision.freeSites}
     * отдаёт предел счёта) — {@code null}, а не 2147483647 в событии.
     */
    private Integer freeSites(int player) {
        return world.cityCountOf(player) == 0 ? null : WarDecision.freeSites(world, player, Integer.MAX_VALUE);
    }

    private static int[] each(int cities, java.util.function.IntUnaryOperator of) {
        int[] values = new int[cities];
        for (int city = 0; city < cities; city++) {
            values[city] = of.applyAsInt(city);
        }
        return values;
    }

    void violation(String kind, String detail) {
        violations++;
        if (firstViolations.size() < 20) {
            firstViolations.add("turn " + turn + " " + kind + ": " + detail);
        }
    }

    /** Замер всех метрик на текущий ход. */
    void sample() {
        int[][] now = new int[players][Metric.values().length];
        int[][] byType = new int[players][world.unitTypes().size()];
        int[][] builtNow = new int[players][];
        List<Map<String, Integer>> producing = new ArrayList<>();
        for (int player = 0; player < players; player++) {
            producing.add(new TreeMap<>());
            builtNow[player] = built[player].clone();
        }
        int index = sampleTurns.size();
        int resourceTypes = world.map().resourceTypes().size();
        int[][] resourceTiles = new int[players][resourceTypes];
        int[][] resourceCities = new int[players][resourceTypes];
        int[] workArea = new int[CityRules.MAX_WORK_AREA];
        long[][] danger = new long[players][];
        for (int player = 0; player < players; player++) {
            danger[player] = WorkerPlanner.danger(world, player, new Reach(grid));
        }
        for (int city = 0; city < world.cityCount(); city++) {
            int owner = world.cityOwner(city);
            if (owner >= players) {
                continue;
            }
            now[owner][Metric.FLIP_RISK.ordinal()] += OccupationRules.flipRisk(world, city) > 0 ? 1 : 0;
            long mood = MoodRules.mood(world, city);
            int surplus = CityRules.cityFoodSurplus(world, city);
            int shields = CityRules.cityShields(world, city);
            int commerce = CityRules.cityCommerce(world, city);
            now[owner][Metric.CITIES.ordinal()]++;
            now[owner][Metric.CITIZENS.ordinal()] += world.cityPopulation(city);
            now[owner][Metric.CULTURE.ordinal()] += world.cityCulture(city);
            now[owner][Metric.DISORDER.ordinal()] += MoodRules.disorder(world, city) ? 1 : 0;
            now[owner][Metric.FOOD_SURPLUS.ordinal()] += surplus;
            now[owner][Metric.SHIELDS.ordinal()] += shields;
            now[owner][Metric.COMMERCE.ordinal()] += commerce;
            now[owner][Metric.SCIENCE.ordinal()] += CityRules.cityScience(world, city);
            now[owner][Metric.TAXES.ordinal()] += CityRules.cityTaxes(world, city);
            now[owner][Metric.STARVING.ordinal()] += surplus < 0 ? 1 : 0;
            now[owner][Metric.ENTERTAINERS.ordinal()] += MoodRules.entertainers(mood);
            int areaCount = CityRules.workArea(world, world.cityTile(city), workArea);
            for (int i = 0; i < areaCount; i++) {
                boolean worked = workArea[i] != world.cityTile(city) && world.tileWorker(workArea[i]) == city;
                now[owner][Metric.WORKED_TILES.ordinal()] += worked ? 1 : 0;
                now[owner][Metric.DANGER_TILES.ordinal()] += worked && Bits.get(danger[owner], workArea[i]) ? 1 : 0;
            }
            now[owner][Metric.RAW_TILES.ordinal()] += WorkerNeed.rawWorked(world, city);
            for (int building = 0; building < world.buildings().size(); building++) {
                now[owner][Metric.BUILDINGS.ordinal()] += world.hasBuilding(city, building) ? 1 : 0;
            }
            producing.get(owner).merge(productionName(city), 1, Integer::sum);
            for (int resource = 0; resource < resourceTypes; resource++) {
                resourceCities[owner][resource] += TradeRules.has(world, city, resource) ? 1 : 0;
            }
            List<Object[]> series = citySamples.computeIfAbsent(world.cityTile(city), tile -> new ArrayList<>());
            while (series.size() < index) {
                series.add(null);
            }
            series.add(new Object[] {world.cityPopulation(city), surplus, shields, commerce, productionName(city)});
        }
        int free = 0;
        int sites = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int owner = world.tileOwner(tile);
            if (owner >= 0 && owner < players) {
                now[owner][Metric.TERRITORY.ordinal()]++;
                if (world.map().resourceIndex(tile) != WorldMap.NO_TYPE) {
                    resourceTiles[owner][world.map().resourceIndex(tile)]++;
                }
            }
            if (world.map().isWater(tile)) {
                continue;
            }
            free += owner == World.NONE ? 1 : 0;
            boolean site = false;
            for (int player = 0; player < players && !site; player++) {
                site = CityRules.canFound(world, player, tile) == CityRules.FoundCity.OK;
            }
            sites += site ? 1 : 0;
        }
        for (int player = 0; player < players; player++) {
            now[player][Metric.RAW_PERCENT.ordinal()] = now[player][Metric.RAW_TILES.ordinal()] * 100
                    / Math.max(1, now[player][Metric.WORKED_TILES.ordinal()]);
            now[player][Metric.WORKERS_WANTED.ordinal()] = WorkerNeed.wanted(world, player, danger[player]);
        }
        for (int colony = 0; colony < world.colonyCount(); colony++) {
            if (world.colonyOwner(colony) < players) {
                now[world.colonyOwner(colony)][Metric.COLONIES.ordinal()]++;
            }
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) >= players) {
                continue;
            }
            int owner = world.unitOwner(unit);
            int type = world.unitTypeIndex(unit);
            now[owner][Metric.UNITS.ordinal()]++;
            now[owner][kind[type].ordinal()]++;
            now[owner][Metric.ON_CAMPAIGN.ordinal()] += world.unitOrder(unit) == UnitOrder.ASSAULT.ordinal() ? 1 : 0;
            now[owner][Metric.ON_HUNT.ordinal()] += world.unitOrder(unit) == UnitOrder.HUNT.ordinal() ? 1 : 0;
            byType[owner][type]++;
            if (kind[type] == Metric.WORKERS && world.unitJob(unit) == 0) {
                int at = world.cityAt(world.unitTile(unit));
                now[owner][Metric.WORKERS_IDLE.ordinal()]++;
                now[owner][Metric.WORKERS_IN_CITY.ordinal()] += at != World.NONE ? 1 : 0;
            }
        }
        for (int deal = 0; deal < world.dealSlots(); deal++) {
            if (!world.dealExists(deal)) {
                continue;
            }
            int resources = 0;
            for (long item : world.dealItems(deal)) {
                resources += DealRules.kind(item) == DealRules.Kind.RESOURCE ? 1 : 0;
            }
            for (int side : new int[] {world.dealFirst(deal), world.dealSecond(deal)}) {
                if (side >= 0 && side < players) {
                    now[side][Metric.DEALS.ordinal()]++;
                    now[side][Metric.RESOURCE_DEALS.ordinal()] += resources;
                }
            }
        }
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        for (int player = 0; player < players; player++) {
            now[player][Metric.GOLD.ordinal()] = world.playerGold(player);
            now[player][Metric.GOVERNMENT.ordinal()] = world.playerGovernment(player);
            now[player][Metric.SCIENCE_RATE.ordinal()] = world.playerScienceRate(player);
            for (int type = 0; type < kind.length; type++) {
                now[player][Metric.SETTLERS_LOST.ordinal()] += kind[type] == Metric.SETTLERS ? gone[player][type] : 0;
            }
            now[player][Metric.SETTLERS_LOST.ordinal()] -= counters[player][Metric.CITIES_FOUNDED.ordinal()];
            for (int resource = 0; resource < resourceTypes; resource++) {
                ResourceDef.Kind role = world.map().resourceTypes().get(resource).kind();
                if (resourceCities[player][resource] > 0 && role != ResourceDef.Kind.BONUS) {
                    now[player][(role == ResourceDef.Kind.LUXURY ? Metric.LUXURIES : Metric.STRATEGIC).ordinal()]++;
                }
            }
            now[player][Metric.INCOME.ordinal()] = ResearchRules.income(world, player);
            now[player][Metric.UNIT_SUPPORT.ordinal()] = GovernmentRules.unitSupport(world, player);
            now[player][Metric.ERA.ordinal()] = ResearchRules.era(world, player);
            now[player][Metric.SCORE.ordinal()] = VictoryRules.score(world, player);
            now[player][Metric.ARMY_ATTACK.ordinal()] = (int) (forces.attack(player) / MilitaryPower.SCALE);
            now[player][Metric.ARMY_DEFENSE.ordinal()] = (int) (forces.defense(player) / MilitaryPower.SCALE);
            now[player][Metric.THREAT.ordinal()] = (int) (forces.threat(player) / MilitaryPower.SCALE);
            now[player][Metric.RESISTANCE.ordinal()] = (int) (forces.resistance(player) / MilitaryPower.SCALE);
            for (int tech = 0; tech < world.techs().size(); tech++) {
                now[player][Metric.TECHS.ordinal()] += world.knows(player, tech) ? 1 : 0;
            }
            for (int other = 0; other < players; other++) {
                now[player][Metric.WARS.ordinal()] += other != player && world.atWar(player, other) ? 1 : 0;
            }
            for (int metric = Metric.FIRST_COUNTER.ordinal(); metric < Metric.values().length; metric++) {
                now[player][metric] = counters[player][metric];
            }
        }
        // Коррупция и армия — из мира, поверх счётчиков (эти метрики стоят в конце перечисления, счётчиков у них нет).
        long[] corruptionSum = new long[players];
        long[] wasteSum = new long[players];
        int[] cityCount = new int[players];
        for (int city = 0; city < world.cityCount(); city++) {
            int owner = world.cityOwner(city);
            if (owner < 0 || owner >= players) {
                continue;
            }
            int corruption = CorruptionRules.bp(world, city);
            cityCount[owner]++;
            corruptionSum[owner] += corruption;
            wasteSum[owner] += CorruptionRules.wasteBp(world, city);
            now[owner][Metric.CORRUPTION_MAX.ordinal()] = Math.max(now[owner][Metric.CORRUPTION_MAX.ordinal()],
                    corruption / 100);
            now[owner][Metric.CELEBRATING.ordinal()] += world.cityCelebrating(city) ? 1 : 0;
        }
        for (int player = 0; player < players; player++) {
            if (cityCount[player] > 0) {
                now[player][Metric.CORRUPTION.ordinal()] = (int) (corruptionSum[player] / cityCount[player] / 100);
                now[player][Metric.WASTE.ordinal()] = (int) (wasteSum[player] / cityCount[player] / 100);
            }
            now[player][Metric.ARMY_UNITS.ordinal()] = (int) world.armyUnits(player);
        }
        int[] global = new int[Metric.Global.values().length];
        int barbarian = world.barbarianPlayer();
        global[Metric.Global.CAMPS.ordinal()] = world.campCount();
        global[Metric.Global.BARBARIANS.ordinal()] = world.unitCountOf(barbarian);
        for (int type = 0; type < world.unitTypes().size(); type++) {
            global[Metric.Global.BARBARIANS_SPAWNED.ordinal()] += built[barbarian][type];
            global[Metric.Global.BARBARIANS_GONE.ordinal()] += gone[barbarian][type];
        }
        global[Metric.Global.CAMPS_APPEARED.ordinal()] = campsAppeared;
        global[Metric.Global.CAMPS_GONE.ordinal()] = campsGone;
        global[Metric.Global.LAND.ordinal()] = land;
        global[Metric.Global.FREE_LAND.ordinal()] = free;
        global[Metric.Global.CITY_SITES.ordinal()] = sites;
        global[Metric.Global.CITIES.ordinal()] = world.cityCount();
        global[Metric.Global.RUINS.ordinal()] = world.ruinCount();
        global[Metric.Global.VIOLATIONS.ordinal()] = violations;
        sampleTurns.add(turn);
        samples.add(now);
        globalSamples.add(global);
        typeSamples.add(byType);
        builtSamples.add(builtNow);
        resourceTileSamples.add(resourceTiles);
        resourceCitySamples.add(resourceCities);
        producingSamples.add(producing);
    }

    /** Есть ли у кого-нибудь из игроков поселенец. */
    boolean settlersLeft() {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) < players
                    && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                return true;
            }
        }
        return false;
    }

    /** ИИ {@code ai} пришёл к человеку {@code human} с этой сделкой: событие {@code proposal}. */
    void proposal(int ai, int human, long[] items) {
        event("proposal", "player", label(ai), "to", label(human), "items", items(items));
    }

    /**
     * Игрок {@code player} спросил ИИ {@code ai} о сделке на столе: событие {@code offer}; {@code ask} — что
     * спросил ({@code accept}, {@code counter}, {@code bid}), {@code answer} — ответ ИИ (ступень {@code Verdict}
     * строчными, {@code reply} — встречная сделка или {@code none} — встречной нет), {@code reply} — встречная сделка.
     */
    void offer(int player, int ai, long[] items, String ask, String answer, long[] reply) {
        event("offer", "player", label(player), "to", label(ai), "ask", ask, "items", items(items), "answer", answer,
                "reply", items(reply));
    }

    /** Пункты сделки строками «кто: что» ({@code greece: tech alphabet}, {@code babylon: gold 12}). */
    private List<String> items(long[] items) {
        List<String> out = new ArrayList<>(items.length);
        for (long item : items) {
            int arg = DealRules.arg(item);
            int amount = DealRules.amount(item);
            DealRules.Kind kind = DealRules.kind(item);
            String name = kind.name().toLowerCase(java.util.Locale.ROOT);
            String what = switch (kind) {
                case TECH -> name + " " + world.techs().get(arg).id();
                case GOLD, GOLD_PER_TURN -> name + " " + amount;
                case RESOURCE -> name + " " + world.map().resourceTypes().get(arg).id();
                case CONTACT, ALLIANCE, EMBARGO -> name + " " + label(arg);
                default -> name;
            };
            out.add(label(DealRules.giver(item)) + ": " + what);
        }
        return out;
    }

    /** Комментарий человека к ходу, который сейчас играется: событие {@code note}. */
    void note(String text) {
        event("note", "player", human == World.NONE ? "-" : label(human), "text", text);
    }

    /**
     * Решения игроков рядом с выбором ИИ — по игроку: производство (сколько выборов, сколько совпали с лучшим
     * вариантом планировщика, медиана места выбранного), места городов (сколько основано там, где предлагал ИИ,
     * и средняя оценка места в процентах от предложенного) и работы свободных рабочих человека.
     */
    Map<String, Map<String, Object>> choices() {
        Map<String, Map<String, Object>> choices = new LinkedHashMap<>();
        for (int player = 0; player < players; player++) {
            String label = label(player);
            List<Integer> ranks = new ArrayList<>();
            int production = 0;
            int works = 0;
            int sameWork = 0;
            for (Map<String, Object> entry : decisions) {
                if (!label.equals(entry.get("player"))) {
                    continue;
                }
                if ("production".equals(entry.get("kind"))) {
                    production++;
                    if (entry.get("rank") != null) {
                        ranks.add((Integer) entry.get("rank"));
                    }
                } else if ("work".equals(entry.get("kind"))) {
                    works++;
                    sameWork += Boolean.TRUE.equals(entry.get("same")) ? 1 : 0;
                }
            }
            int founded = 0;
            int compared = 0;
            int sameSite = 0;
            long percent = 0;
            for (Map<String, Object> event : events) {
                if (!"city_founded".equals(event.get("type")) || !label.equals(event.get("player"))) {
                    continue;
                }
                founded++;
                if (event.get("siteScore") != null && event.get("aiSiteScore") != null) {
                    compared++;
                    sameSite += (Integer) event.get("aiSiteDistance") == 0 ? 1 : 0;
                    percent += (long) (Integer) event.get("siteScore") * 100
                            / Math.max(1, (Integer) event.get("aiSiteScore"));
                }
            }
            ranks.sort(null);
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("production", production);
            node.put("productionTopPick", (int) ranks.stream().filter(rank -> rank == 1).count());
            node.put("productionUnranked", production - ranks.size());
            node.put("productionMedianRank", ranks.isEmpty() ? 0 : ranks.get(ranks.size() / 2));
            node.put("citiesFounded", founded);
            node.put("sitesCompared", compared);
            node.put("sitesAsAi", sameSite);
            node.put("siteScorePercentOfAi", compared == 0 ? 0 : (int) (percent / compared));
            if (player == human) {
                node.put("work", works);
                node.put("workAsAi", sameWork);
            }
            choices.put(label, node);
        }
        return choices;
    }

    /** Имя владельца в отчёте: цивилизация игрока или «barbarians». */
    String label(int owner) {
        if (owner < 0 || owner >= players) {
            return "barbarians";
        }
        String id = world.playerCiv(owner).id();
        for (int other = 0; other < players; other++) {
            if (other != owner && world.playerCiv(other).id().equals(id)) {
                return id + "_" + owner;
            }
        }
        return id;
    }

    /**
     * После загрузки сохранения: снятое раньше, чем появились новые счётчики, короче нынешнего списка метрик —
     * недостающие счётчики начинаются с нуля. Состояние городов на конец прошлого хода, которого в старом
     * сохранении нет (массив пуст), снимается с мира: сохранение снято в начале хода, мир тот же, что в конце
     * прошлого (без этого первый ход после загрузки падал — {@code settled4-1.save} без {@code cityStock}).
     */
    void loaded() {
        int cities = cityTiles.length;
        if (cities != world.cityCount()) {
            throw new WorldSave.Mismatch("The saved record knows " + cities + " cities, the world has "
                    + world.cityCount());
        }
        cityOwners = cityOwners.length == cities ? cityOwners : each(cities, world::cityOwner);
        cityProduction = cityProduction.length == cities ? cityProduction : each(cities, this::production);
        cityStock = cityStock.length == cities ? cityStock : each(cities, world::cityShieldStock);
        cityGarrison = cityGarrison.length == cities ? cityGarrison
                : each(cities, city -> OccupationRules.garrison(world, city));
        if (cityNames.length != cities) {
            cityNames = new String[cities];
            for (int city = 0; city < cities; city++) {
                cityNames[city] = world.cityName(city);
            }
        }
        if (cityBuildings.length != cities) {
            cityBuildings = new boolean[cities][world.buildings().size()];
            for (int city = 0; city < cities; city++) {
                for (int building = 0; building < cityBuildings[city].length; building++) {
                    cityBuildings[city][building] = world.hasBuilding(city, building);
                }
            }
        }
        int metrics = Metric.values().length;
        for (int owner = 0; owner < counters.length; owner++) {
            if (counters[owner].length < metrics) {
                counters[owner] = java.util.Arrays.copyOf(counters[owner], metrics);
            }
        }
        // Замеры до сохранения — тоже без новых метрик: в рядах у них ноль.
        for (int[][] sample : samples) {
            for (int owner = 0; owner < sample.length; owner++) {
                if (sample[owner].length < metrics) {
                    sample[owner] = java.util.Arrays.copyOf(sample[owner], metrics);
                }
            }
        }
    }

    private void count(int owner, Metric metric) {
        if (owner >= 0 && owner < owners) {
            counters[owner][metric.ordinal()]++;
        }
    }

    private void add(int owner, Metric metric, int amount) {
        if (owner >= 0 && owner < owners) {
            counters[owner][metric.ordinal()] += amount;
        }
    }

    private void event(String type, Object... pairs) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("turn", turn);
        event.put("type", type);
        for (int i = 0; i < pairs.length; i += 2) {
            event.put((String) pairs[i], pairs[i + 1]);
        }
        events.add(event);
    }

    private Map<String, Object> decision(String kind, int owner, int city, String what, String id) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("turn", turn);
        entry.put("kind", kind);
        entry.put("player", label(owner));
        entry.put("city", city == World.NONE ? "-" : world.cityName(city));
        entry.put(what, id);
        decisions.add(entry);
        return entry;
    }

    // ---- События мира

    @Override
    public void dealSigned(int first, int second, long[] items) {
        count(first, Metric.TRADES);
        count(second, Metric.TRADES);
        for (long item : items) {
            if (DealRules.kind(item) == DealRules.Kind.TECH) {
                int giver = DealRules.giver(item);
                count(giver, Metric.TECHS_GIVEN);
                count(giver == first ? second : first, Metric.TECHS_GOT);
            }
        }
        event("deal", "player", label(first), "with", label(second), "items", items(items));
    }

    @Override
    public void dealEnded(int first, int second, int by, boolean broken) {
        count(first, Metric.DEALS_ENDED);
        count(second, Metric.DEALS_ENDED);
        if (broken) {
            count(by, Metric.DEALS_BROKEN);
            event("deal_broken", "player", label(by), "with", label(by == first ? second : first),
                    "atWar", world.atWar(first, second));
        }
    }

    @Override
    public void unitAdded(int unit) {
        int owner = world.unitOwner(unit);
        if (unit < proposedTiles.length) {
            proposedTiles[unit] = null;
            proposedValues[unit] = null;
        }
        int type = world.unitTypeIndex(unit);
        built[owner][type]++;
        count(owner, Metric.UNITS_BUILT);
        int city = world.cityAt(world.unitTile(unit));
        if (owner < players && city != World.NONE && world.cityOwner(city) == owner) {
            // Юнит появляется раньше, чем город отдаёт за него жителей: это размер города до постройки.
            Map<String, Object> entry = decision("built", owner, city, "unit", world.unitTypes().get(type).id());
            entry.put("cityPopulation", world.cityPopulation(city));
            entry.put("playerCities", world.cityCountOf(owner));
        }
    }

    @Override
    public void unitRemoved(int unit) {
        int owner = world.unitOwner(unit);
        if (unit < proposedTiles.length && proposedTiles[unit] != null) {
            // Предложение уходит с поселенцем: номер юнита может достаться новому.
            if (goneCount == goneTile.length) {
                int size = goneCount * 2;
                goneOwner = java.util.Arrays.copyOf(goneOwner, size);
                goneTile = java.util.Arrays.copyOf(goneTile, size);
                goneSite = java.util.Arrays.copyOf(goneSite, size);
                goneFrom = java.util.Arrays.copyOf(goneFrom, size);
                goneTurn = java.util.Arrays.copyOf(goneTurn, size);
                goneTiles = java.util.Arrays.copyOf(goneTiles, size);
                goneValues = java.util.Arrays.copyOf(goneValues, size);
            }
            goneOwner[goneCount] = owner;
            goneTile[goneCount] = world.unitTile(unit);
            goneSite[goneCount] = proposedSite[unit];
            goneFrom[goneCount] = proposedFrom[unit];
            goneTurn[goneCount] = proposedTurn[unit];
            goneTiles[goneCount] = proposedTiles[unit];
            goneValues[goneCount] = proposedValues[unit];
            goneCount++;
            proposedTiles[unit] = null;
            proposedValues[unit] = null;
        }
        gone[owner][world.unitTypeIndex(unit)]++;
        count(owner, Metric.UNITS_GONE);
        if (owner < players) {
            // Куда делся юнит, видно по месту: в своём городе — влился или распущен, в поле — погиб, основал
            // город или ушёл в колонию (события city_founded и бои — рядом по ходу).
            int tile = world.unitTile(unit);
            Map<String, Object> entry = decision("gone", owner, world.cityAt(tile), "unit", world.unitDef(unit).id());
            entry.put("x", grid.x(tile));
            entry.put("y", grid.y(tile));
        }
    }

    @Override
    public void unitOwnerChanged(int unit, int from, int to) {
        count(from, Metric.UNITS_CAPTURED);
        event("unit_captured", "player", label(to), "from", label(from), "unit", world.unitDef(unit).id());
    }

    // ---- Трасса военного ИИ

    @Override
    public void battle(int attacker, int attackerType, int attackerOwner, int from, int attackerHp,
                       int attackerFullHp, int defender, int defenderType, int defenderOwner, int tile,
                       int defenderHp, int defenderFullHp, CombatRules.Rounds rounds, boolean won, boolean advanced) {
        fought(attackerOwner, defenderOwner, won);
        fought(defenderOwner, attackerOwner, !won);
        attacks[attackerOwner][attackerType]++;
        attacksWon[attackerOwner][attackerType] += won ? 1 : 0;
        defenses[defenderOwner][defenderType]++;
        defensesHeld[defenderOwner][defenderType] += won ? 0 : 1;
        if (defenderOwner >= players) {
            barbarianAttacks[attackerOwner][attackerType]++;
            barbarianAttacksWon[attackerOwner][attackerType] += won ? 1 : 0;
        }
        if (attackerOwner >= players) {
            barbarianDefenses[defenderOwner][defenderType]++;
            barbarianDefensesHeld[defenderOwner][defenderType] += won ? 0 : 1;
        }
    }

    private void fought(int owner, int against, boolean won) {
        if (owner >= players) {
            return;
        }
        boolean barbarian = against >= players;
        count(owner, barbarian ? Metric.BARBARIAN_BATTLES : Metric.PLAYER_BATTLES);
        if (won) {
            count(owner, barbarian ? Metric.BARBARIAN_BATTLES_WON : Metric.PLAYER_BATTLES_WON);
        }
    }

    @Override
    public void bombed(int player, int type, int tile, int stopped, boolean shotDown, boolean interceptorLost,
                       int hits, int kills) {
        count(player, Metric.SORTIES);
        if (stopped == 0) {
            count(player, Metric.SORTIES_HIT);
        }
        if (shotDown) {
            count(player, Metric.PLANES_SHOT_DOWN);
        }
        if (stopped == dev.game4x.core.rules.AirRules.Sortie.INTERCEPTOR) {
            count(player, Metric.AIR_BATTLES);
        }
        if (interceptorLost) {
            count(player, Metric.INTERCEPTORS_LOST);
        }
        if (player >= 0 && player < owners) {
            counters[player][Metric.AIR_KILLS.ordinal()] += kills;
        }
    }

    @Override
    public void bombarded(int player, int type, int tile, int hits, int kills) {
        count(player, Metric.VOLLEYS);
        if (player >= 0 && player < owners) {
            counters[player][Metric.VOLLEY_KILLS.ordinal()] += kills;
        }
    }

    @Override
    public void departed(Campaign campaign, int transports, int escorts, boolean selfEscorting) {
        count(campaign.player(), Metric.CONVOYS);
        campaign("convoy_departed", campaign);
        events.get(events.size() - 1).put("transports", transports);
        events.get(events.size() - 1).put("escorts", escorts);
    }

    @Override
    public void landed(Campaign campaign, int unit, int tile) {
        count(campaign.player(), Metric.LANDINGS);
    }

    @Override
    public void attacked(Campaign campaign, int unit, int tile, boolean fromShip, boolean won) {
        if (fromShip) {
            count(campaign.player(), Metric.SHIP_ATTACKS);
        }
    }

    @Override
    public void colonistsSailed(int player, int ship, int settlers, int site) {
        if (player >= 0 && player < owners) {
            counters[player][Metric.COLONISTS_SAILED.ordinal()] += settlers;
        }
        event("colonists_sailed", "player", label(player), "ship", world.unitDef(ship).id(), "settlers", settlers,
                "x", grid.x(site), "y", grid.y(site));
    }

    @Override
    public void settlerJoined(int player, int city) {
        count(player, Metric.SETTLERS_JOINED);
    }

    /** Замысел с тем, как игрок в этот момент видит свои и чужие силы. */
    private void campaign(String type, Campaign campaign) {
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        int player = campaign.player();
        int enemy = campaign.enemy();
        int city = world.cityAt(campaign.targetTile());
        event(type, "player", label(player), "against", label(enemy), "target",
                city == World.NONE ? "-" : world.cityName(city), "overseas", campaign.overseas(), "need",
                campaign.need(), "ownAttack", forces.attack(player) / MilitaryPower.SCALE,
                "ownDefense", forces.defense(player) / MilitaryPower.SCALE, "enemyAttack",
                enemy < players ? forces.attack(enemy) / MilitaryPower.SCALE : 0, "enemyDefense",
                enemy < players ? forces.defense(enemy) / MilitaryPower.SCALE : 0, "atWar",
                enemy < players && world.atWar(player, enemy), "freeLandPercent",
                freeLand() * 100 / Math.max(1, land));
    }

    @Override
    public void planned(Campaign campaign) {
        count(campaign.player(), Metric.CAMPAIGNS);
        campaign("campaign_planned", campaign);
    }

    @Override
    public void launched(Campaign campaign, int units) {
        campaign("campaign_launched", campaign);
        events.get(events.size() - 1).put("units", units);
    }

    @Override
    public void captured(Campaign campaign) {
        campaign("campaign_won", campaign);
    }

    @Override
    public void abandoned(Campaign campaign) {
        campaign("campaign_abandoned", campaign);
    }

    @Override
    public void huntPlanned(int player, int camp, int units) {
        count(player, Metric.HUNTS);
        event("hunt_planned", "player", label(player), "x", grid.x(camp), "y", grid.y(camp), "units", units);
    }

    @Override
    public void huntEnded(int player, int camp, boolean cleared) {
        count(player, cleared ? Metric.CAMPS_CLEARED : Metric.HUNTS_DROPPED);
        event(cleared ? "camp_cleared" : "hunt_dropped", "player", label(player), "x", grid.x(camp), "y",
                grid.y(camp));
    }
}
