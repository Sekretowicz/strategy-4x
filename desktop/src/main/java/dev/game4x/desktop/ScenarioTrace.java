package dev.game4x.desktop;

import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.civ3.Civ3Scenario;
import dev.game4x.core.ai.AiPlayer;
import dev.game4x.core.ai.BarbarianAi;
import dev.game4x.core.ai.Campaign;
import dev.game4x.core.ai.MilitaryAi;
import dev.game4x.core.ai.MilitaryPower;
import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.ai.ProductionPlanner;
import dev.game4x.core.ai.Reach;
import dev.game4x.core.ai.TargetPlanner;
import dev.game4x.core.ai.UnitRole;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.headless.WorldCheck;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BarbarianRules;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.OccupationRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.mechanics.UnitTurn;
import dev.game4x.core.mechanics.VictoryRules;
import dev.game4x.core.world.WorldEvents;
import dev.game4x.core.world.World;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;

/**
 * Прогон сценария {@code .biq} без окна: за всех игроков ходит ИИ, порядок хода — как в прототипе
 * (игроки, варвары, конец хода). После каждого хода проверяются инварианты мира, а в конце печатается
 * отчёт о войне: замыслы и их исходы, потери и постройка войск, оценки армий, судьба захваченных
 * городов (сопротивление, беспорядки, шанс перехода к сопернику, гарнизон, что в них строят), десанты и бои на море, группы, стоящие на месте.
 *
 * <p>Параметры: {@code -Dt.biq=имя.biq} (путь либо имя из {@code Conquests/Conquests} или
 * {@code Conquests/Scenarios}), {@code -Dt.turns=N}, {@code -Dt.combatseed=N}, {@code -Dt.report=N}
 * (таблица игроков раз в N ходов), {@code -Dt.military=on} (каждое военное решение строкой),
 * {@code -Dt.watch=id} (замысел этой цивилизации после каждого её хода: где войска и корабли; с
 * {@code -Dt.production=on} — ещё и выбор производства каждого её города перед ходом со слагаемыми оценки),
 * {@code -Dt.units=on} (в таблице игроков — юниты каждого типа), {@code -Dt.cities=N} (таблица городов раз в N ходов и в
 * конце: размер, щиты, гарнизон, расстояние до чужой границы, защита и чужая атака рядом), {@code -Dt.barbarians=off}, {@code -Dt.overtime=on} (играть и после победы — до {@code t.turns}).
 * Инструмент разработчика: {@code ./mvnw -q -pl desktop -am compile exec:java
 * "-Dexec.mainClass=dev.game4x.desktop.ScenarioTrace" "-Dt.biq=9 WWII in the Pacific.biq" "-Dt.turns=50"}.
 */
public final class ScenarioTrace {

    /** Сколько ходов подряд группа с приказом идти стоит на месте, чтобы попасть в отчёт. */
    private static final int STUCK_TURNS = 15;
    /** Сколько первых ходов после захвата считаются беспорядки и на каком ходу смотрится гарнизон. */
    private static final int OCCUPATION_TURNS = 10;
    private static final int MAX_PRINT = 4;

    // Счётчики военного ИИ по игроку.
    private static final int PLANNED_LAND = 0;
    private static final int PLANNED_SEA = 1;
    private static final int LAUNCHED_LAND = 2;
    private static final int LAUNCHED_SEA = 3;
    private static final int CAPTURED = 4;
    private static final int ABANDONED = 5;
    private static final int WON = 6;
    private static final int LOST = 7;
    private static final int LANDED = 8;
    private static final int HUNT_WON = 9;
    private static final int HUNT_LOST = 10;
    private static final int UNGUARDED = 11;
    private static final int BUILT_LAND = 12;
    private static final int BUILT_SEA = 13;
    private static final int BUILT_CIVIL = 14;
    private static final int LOST_LAND = 15;
    private static final int LOST_SEA = 16;
    private static final int BOMBARDS = 17;
    private static final int BOMBARD_HITS = 18;
    private static final int BOMBARD_KILLS = 19;
    private static final int SORTIES = 20;
    private static final int SORTIE_HITS = 21;
    private static final int SORTIE_KILLS = 22;
    private static final int PLANES_LOST = 23;
    private static final int INTERCEPTED = 24;
    private static final int INTERCEPTORS_DOWNED = 25;
    private static final int BUILT_TRANSPORT = 26;
    /** Юнито-ходы простоя групп с приказом идти (сверх {@link #STUCK_TURNS}). */
    private static final int STUCK = 27;
    private static final int BUILT_AIR = 28;
    /** Самолёты, построенные в городах у воды, и боевые корабли. */
    private static final int BUILT_AIR_COAST = 29;
    private static final int BUILT_WARSHIP = 30;
    /** Вылеты с палубы: база — клетка в море. */
    private static final int DECK_SORTIES = 31;
    private static final int COUNTERS = 32;

    /**
     * Чем кончилась партия — для серии ({@link ScenarioBench}).
     *
     * @param winner  победитель ({@code none} — никто)
     * @param victory как победил
     * @param civs    цивилизации игроков по номеру
     * @param metrics число по имени метрики, по номеру игрока; порядок метрик — порядок вывода
     */
    record Outcome(String winner, String victory, int turn, long fingerprint, List<String> civs,
                   Map<String, int[]> metrics) {
    }

    /** Захваченный город: что с ним стало при новом владельце. */
    private static final class Occupation {
        int tile;
        String name;
        int turn;
        int from;
        int to;
        int population;
        int age;
        int disorderTurns;
        int garrison = -1;
        int happyBefore;
        int happyBuiltAge = -1;
        /** Сколько жителей сопротивлялось после захвата и сколько ходов сопротивление длилось. */
        int resisters;
        int resistTurns;
        /** Наибольший шанс перехода к сопернику за ход, в тысячных, и взят ли город переходом, а не штурмом. */
        int flipRisk;
        boolean flipped;
        String firstBuild;
        /** Чем кончилось: 0 — держится, 1 — отбит, 2 — снесён или пропал, 3 — сам ушёл к сопернику. */
        int fate;
        int fateAge;
    }

    private final World world;
    private final GridTopology grid;
    private final PrintStream out;
    private final int[][] counters;
    private final Map<String, Integer> anomalies = new TreeMap<>();
    private final Map<String, Integer> built = new TreeMap<>();
    /** Сколько самолётов построил каждый город: «держава город (у воды или нет)». */
    private final Map<String, Integer> planeCities = new TreeMap<>();
    private final List<Occupation> occupations = new ArrayList<>();
    private final Map<String, int[]> stuckGroups = new TreeMap<>();
    private int flips;
    /** Журнал дипломатии: войны, мир, сделки (кроме обмена технологиями и роскошью) — строкой на событие. */
    private final List<String> diplomacy = new ArrayList<>();
    /** Кто с кем воевал на конце прошлого хода: [игрок × игроки + другой]. */
    private boolean[] warBefore;
    /** По игрокам: сделок подписано, пунктов союза в них, войн, где он — первый в паре и объявил её сам. */
    private int[] deals;
    private int[] alliances;
    /** Сколько технологий и ресурсов игрок получил по сделкам. */
    private int[] techsGot;
    private int[] resourcesGot;

    private ScenarioTrace(World world, PrintStream out) {
        this.world = world;
        this.grid = world.map().grid();
        this.out = out;
        this.counters = new int[world.playerCount() + 1][COUNTERS];
    }

    public static void main(String[] args) {
        String name = System.getProperty("t.biq");
        if (name == null) {
            System.out.println("usage: -Dt.biq=file.biq|ww2 [-Dt.turns=N] [-Dt.combatseed=N] [-Dt.military=on]"
                    + " | -Dt.seeds=1-5 [-Dt.out=dir] [-Dt.compare=dir]");
            return;
        }
        Path file = scenarioFile(name);
        if (file == null) {
            System.out.println("scenario not found: " + name);
            return;
        }
        if (System.getProperty("t.seeds") != null) {
            ScenarioBench.run(file);
            return;
        }
        play(file, Long.getLong("t.combatseed", 1L), System.out);
    }

    /** Одна партия сценария с этим seed боя; отчёт — в {@code out}. */
    static Outcome play(Path file, long seed, PrintStream out) {
        Civ3Scenario scenario = Civ3Scenario.load(file);
        out.printf("=== %s: %d players, %d cities, combat seed %d, %s%n", scenario.title(),
                scenario.world().playerCount(), scenario.world().cities().count(), seed, scenario.world().rules().victory());
        return new ScenarioTrace(scenario.world(), out).run(seed);
    }

    /** Короткие имена сценариев-бенчмарков. */
    private static final Map<String, String> ALIASES = Map.of("ww2", "9 WWII in the Pacific.biq",
            "napoleon", "8 MP Napoleonic Europe.biq");

    static Path scenarioFile(String alias) {
        String name = ALIASES.getOrDefault(alias, alias);
        Path direct = Path.of(name);
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        var civ3 = Civ3Install.fromLocalProperties(Path.of("local.properties"))
                .or(() -> Civ3Install.fromLocalProperties(Path.of("..", "local.properties")));
        for (String folder : new String[] {"Conquests", "Scenarios"}) {
            var found = civ3.map(install -> install.root().resolve("Conquests").resolve(folder).resolve(name))
                    .filter(Files::isRegularFile);
            if (found.isPresent()) {
                return found.get();
            }
        }
        return null;
    }

    // ---- Прогон

    private Outcome run(long seed) {
        int turns = Integer.getInteger("t.turns", 100);
        int report = Integer.getInteger("t.report", 25);
        int cityTable = Integer.getInteger("t.cities", 0);
        boolean barbarians = !"off".equals(System.getProperty("t.barbarians"));
        boolean overtime = "on".equals(System.getProperty("t.overtime"));
        boolean production = "on".equals(System.getProperty("t.production"));
        SplittableRandom random = new SplittableRandom(seed);
        MilitaryTrace trace = counting("on".equals(System.getProperty("t.military")) ? new MilitaryLog(world)
                : MilitaryTrace.NONE);
        Pathfinder pathfinder = new Pathfinder(grid);
        Pathfinder.Scratch scratch = pathfinder.newScratch();
        Reach reach = new Reach(grid);
        int players = world.playerCount();
        for (int player = 0; player < players; player++) {
            world.players().setPlayerHuman(player, false);
        }
        deals = new int[players];
        alliances = new int[players];
        techsGot = new int[players];
        resourcesGot = new int[players];
        warBefore = wars();
        world.setEvents(WorldEvents.both(world.events(), new WorldEvents() {
            @Override
            public void dealSigned(int first, int second, long[] items) {
                noteDeal(first, second, items);
            }
        }));
        check();
        // Застрявшие: клетка, приказ и сколько ходов юнит так стоит.
        int[] stuckTile = new int[0];
        int[] stuckOrder = new int[0];
        int[] stuckFor = new int[0];
        long total = 0;
        long worst = 0;
        int played = 0;
        boolean decided = false;
        String stage = "start";
        try {
            for (int turn = 0; turn < turns && (overtime || world.victory().winner() == World.NONE); turn++) {
                long started = System.nanoTime();
                long[] before = units();
                for (int player = 0; player < players; player++) {
                    stage = "ai " + civ(player);
                    int[] owners = cityOwners();
                    if (production && civ(player).equals(System.getProperty("t.watch"))) {
                        for (int city = 0; city < world.cities().count(); city++) {
                            if (world.cities().owner(city) == player) {
                                AiTrace.explainProduction(world, city, world.turn(), true);
                            }
                        }
                    }
                    AiPlayer.playTurn(world, player, pathfinder, scratch, reach, random, trace);
                    if (civ(player).equals(System.getProperty("t.watch"))) {
                        watch(player);
                    }
                    noteCaptures(owners);
                }
                if (barbarians) {
                    stage = "barbarian ai";
                    BarbarianAi.playTurn(world, pathfinder, scratch, random);
                }
                noteLosses(before);
                stage = "disease";
                dev.game4x.core.mechanics.DiseaseRules.endTurn(world, random);
                stage = "end turn";
                before = units();
                UnitTurn.endTurn(world, pathfinder, scratch);
                noteBuilt(before);
                if (barbarians) {
                    stage = "barbarian end";
                    BarbarianRules.endTurn(world, random);
                }
                stage = "occupation";
                int[] holders = cityOwners();
                OccupationRules.endTurn(world, random);
                dev.game4x.core.diplomacy.EspionageRules.endTurn(world, random);
                noteFlips(holders);
                long spent = System.nanoTime() - started;
                total += spent;
                worst = Math.max(worst, spent);
                played++;
                stage = "check";
                check();
                followOccupations();
                noteWars();
                if (world.units().slots() > stuckTile.length) {
                    stuckTile = java.util.Arrays.copyOf(stuckTile, world.units().slots());
                    stuckOrder = java.util.Arrays.copyOf(stuckOrder, world.units().slots());
                    stuckFor = java.util.Arrays.copyOf(stuckFor, world.units().slots());
                }
                for (int unit = 0; unit < world.units().slots(); unit++) {
                    boolean moving = world.units().exists(unit) && marching(world.units().order(unit)) && world.units().job(unit) == 0;
                    if (moving && stuckTile[unit] == world.units().tile(unit) && stuckOrder[unit] == world.units().order(unit)) {
                        if (++stuckFor[unit] >= STUCK_TURNS) {
                            noteStuck(unit, stuckFor[unit]);
                        }
                    } else {
                        stuckTile[unit] = world.units().exists(unit) ? world.units().tile(unit) : World.NONE;
                        stuckOrder[unit] = world.units().exists(unit) ? world.units().order(unit) : World.NONE;
                        stuckFor[unit] = 0;
                    }
                }
                if (!decided && world.victory().winner() != World.NONE) {
                    decided = true;
                    out.printf("turn %d: %s wins (%s)%n", world.turn(), civ(world.victory().winner()), VictoryRules.win(world));
                }
                if ((turn + 1) % report == 0) {
                    table();
                    if ("on".equals(System.getProperty("t.trades"))) {
                        tradeProbe();
                    }
                }
                if (cityTable > 0 && (turn + 1) % cityTable == 0) {
                    cityTable();
                }
            }
        } catch (RuntimeException error) {
            out.printf("!! CRASH on turn %d, stage %s%n", world.turn(), stage);
            error.printStackTrace(out);
            anomalies.merge("CRASH", 1, Integer::sum);
        }
        if (cityTable > 0 && played % cityTable != 0) {
            cityTable();
        }
        out.printf("%n=== finished after %d turns: avg turn %.1f ms, worst %.1f ms%n", played,
                total / 1e6 / Math.max(1, played), worst / 1e6);
        table();
        operations();
        production();
        occupationReport();
        stuckReport();
        out.println("--- diplomacy (wars, peace, deals without tech and luxury swaps):");
        for (String line : diplomacy) {
            out.println("  " + line);
        }
        out.println("--- anomalies: " + anomalies);
        long print = fingerprint();
        out.printf("--- fingerprint %016x%n", print);
        return outcome(print);
    }

    private Outcome outcome(long print) {
        int players = world.playerCount();
        List<String> civs = new ArrayList<>();
        for (int player = 0; player < players; player++) {
            civs.add(civ(player));
        }
        Map<String, int[]> metrics = new java.util.LinkedHashMap<>();
        int[] cities = metric(metrics, "cities");
        int[] population = metric(metrics, "population");
        int[] points = metric(metrics, "points");
        int[] gold = metric(metrics, "gold");
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            if (owner >= 0 && owner < players) {
                cities[owner]++;
                population[owner] += world.cities().population(city);
            }
        }
        for (int player = 0; player < players; player++) {
            points[player] = VictoryRules.points(world, player);
            gold[player] = world.players().playerGold(player);
        }
        int[] taken = metric(metrics, "cities_taken");
        int[] lost = metric(metrics, "cities_lost");
        for (Occupation occupation : occupations) {
            if (occupation.to < players) {
                taken[occupation.to]++;
            }
            if (occupation.from < players) {
                lost[occupation.from]++;
            }
        }
        String[] names = {"land_planned", "land_launched", "sea_planned", "sea_launched", "landed", "abandoned",
                "assaults_won", "assaults_lost", "sea_hunts_won", "sea_hunts_lost", "sorties", "land_built", "land_lost",
                "ships_built", "warships_built", "ships_lost", "transports_built", "planes_built", "planes_built_coast",
                "planes_lost", "deck_sorties", "bombards", "bombard_hits",
                "civil_built", "stuck_unit_turns"};
        int[] index = {PLANNED_LAND, LAUNCHED_LAND, PLANNED_SEA, LAUNCHED_SEA, LANDED, ABANDONED, WON, LOST, HUNT_WON,
                HUNT_LOST, SORTIES, BUILT_LAND, LOST_LAND, BUILT_SEA, BUILT_WARSHIP, LOST_SEA, BUILT_TRANSPORT, BUILT_AIR, BUILT_AIR_COAST,
                PLANES_LOST, DECK_SORTIES, BOMBARDS,
                BOMBARD_HITS, BUILT_CIVIL, STUCK};
        for (int i = 0; i < names.length; i++) {
            int[] values = metric(metrics, names[i]);
            for (int player = 0; player < players; player++) {
                values[player] = counters[player][index[i]];
            }
        }
        int[] dealt = metric(metrics, "deals");
        int[] allied = metric(metrics, "alliances");
        System.arraycopy(deals, 0, dealt, 0, players);
        System.arraycopy(alliances, 0, allied, 0, players);
        System.arraycopy(techsGot, 0, metric(metrics, "techs_got"), 0, players);
        System.arraycopy(resourcesGot, 0, metric(metrics, "resources_got"), 0, players);
        int winner = world.victory().winner();
        return new Outcome(winner == World.NONE ? "none" : civ(winner),
                winner == World.NONE ? "-" : String.valueOf(VictoryRules.win(world)), world.turn(), print, civs, metrics);
    }

    /** Войны всех пар сейчас. */
    private boolean[] wars() {
        int players = world.playerCount();
        boolean[] now = new boolean[players * players];
        for (int player = 0; player < players; player++) {
            for (int other = 0; other < players; other++) {
                now[player * players + other] = world.diplomacy().atWar(player, other);
            }
        }
        return now;
    }

    /** Пары, начавшие или кончившие войну за этот ход, — в журнал дипломатии. */
    private void noteWars() {
        int players = world.playerCount();
        boolean[] now = wars();
        for (int player = 0; player < players; player++) {
            for (int other = player + 1; other < players; other++) {
                boolean war = now[player * players + other];
                if (war != warBefore[player * players + other]) {
                    diplomacy.add(String.format("turn %d: %s %s - %s", world.turn(), war ? "WAR " : "peace",
                            civ(player), civ(other)));
                }
            }
        }
        warBefore = now;
    }

    /** Подписанная сделка — в журнал, кроме обмена технологиями, золотом и ресурсами (их сотни). */
    private void noteDeal(int first, int second, long[] items) {
        deals[first]++;
        deals[second]++;
        StringBuilder line = new StringBuilder();
        boolean notable = false;
        for (long item : items) {
            DealRules.Kind kind = DealRules.kind(item);
            notable |= kind != DealRules.Kind.TECH && kind != DealRules.Kind.GOLD && kind != DealRules.Kind.RESOURCE
                    && kind != DealRules.Kind.GOLD_PER_TURN || "on".equals(System.getProperty("t.trades"));
            int taker = DealRules.giver(item) == first ? second : first;
            techsGot[taker] += kind == DealRules.Kind.TECH ? 1 : 0;
            resourcesGot[taker] += kind == DealRules.Kind.RESOURCE ? 1 : 0;
            if (kind == DealRules.Kind.ALLIANCE) {
                alliances[first]++;
                alliances[second]++;
            }
            String name = kind.name().toLowerCase(java.util.Locale.ROOT);
            String what = switch (kind) {
                case TECH -> name + " " + world.techs().get(DealRules.arg(item)).id();
                case RESOURCE -> name + " " + world.map().resourceTypes().get(DealRules.arg(item)).id();
                case GOLD, GOLD_PER_TURN -> name + " " + DealRules.amount(item);
                case CONTACT, ALLIANCE, EMBARGO -> name + " vs " + civ(DealRules.arg(item));
                default -> name;
            };
            line.append(line.isEmpty() ? "" : ", ").append(civ(DealRules.giver(item))).append(": ").append(what);
        }
        if (notable) {
            diplomacy.add(String.format("turn %d: deal %s + %s: %s", world.turn(), civ(first), civ(second), line));
        }
    }

    /** Что мешает торговать сейчас ({@code t.trades}): по паре — причины отказа по ресурсам и ответ ИИ по технологиям. */
    private void tradeProbe() {
        int players = world.playerCount();
        out.printf("--- trades on turn %d:%n", world.turn());
        for (int resource = 0; resource < world.map().resourceTypes().size(); resource++) {
            var def = world.map().resourceTypes().get(resource);
            if (def.kind() != dev.game4x.core.data.ResourceDef.Kind.STRATEGIC) {
                continue;
            }
            StringBuilder line = new StringBuilder(def.id());
            for (int player = 0; player < players; player++) {
                int capital = dev.game4x.core.diplomacy.DiplomacyRules.capital(world, player);
                line.append(String.format(" | %s spare=%d has=%s worth=%d", civ(player),
                        dev.game4x.core.mechanics.TradeRules.exportable(world, player, resource),
                        capital != World.NONE && dev.game4x.core.mechanics.TradeRules.has(world, capital, resource),
                        dev.game4x.core.ai.DealAi.worth(world, (player + 1) % players, player,
                                DealRules.item(DealRules.Kind.RESOURCE, (player + 1) % players, resource, 0))));
            }
            out.println(line);
        }
        for (int giver = 0; giver < players; giver++) {
            for (int taker = 0; taker < players; taker++) {
                if (giver == taker || !world.playerAlive(giver) || !world.playerAlive(taker)) {
                    continue;
                }
                Map<String, Integer> reasons = new java.util.TreeMap<>();
                for (int resource = 0; resource < world.map().resourceTypes().size(); resource++) {
                    long item = DealRules.item(DealRules.Kind.RESOURCE, giver, resource, 0);
                    reasons.merge("res " + DealRules.canOffer(world, giver, taker, item), 1, Integer::sum);
                }
                for (int tech = 0; tech < world.techs().size(); tech++) {
                    long item = DealRules.item(DealRules.Kind.TECH, giver, tech, 0);
                    DealRules.Offer offer = DealRules.canOffer(world, giver, taker, item);
                    String key = offer != DealRules.Offer.OK ? "tech " + offer
                            : "tech " + dev.game4x.core.ai.DealAi.judge(world, giver, taker, new long[] {item});
                    reasons.merge(key, 1, Integer::sum);
                }
                out.printf("%s -> %s: war=%s embassy=%s linked=%s %s%n", civ(giver), civ(taker),
                        world.diplomacy().atWar(giver, taker),
                        dev.game4x.core.diplomacy.DiplomacyRules.embassyBetween(world, giver, taker),
                        dev.game4x.core.mechanics.TradeRules.linked(world, giver, taker), reasons);
            }
        }
    }

    private int[] metric(Map<String, int[]> metrics, String name) {
        int[] values = new int[world.playerCount()];
        metrics.put(name, values);
        return values;
    }

    private static boolean marching(int order) {
        return order == UnitOrder.GO_TO.ordinal() || order == UnitOrder.ASSAULT.ordinal()
                || order == UnitOrder.FERRY.ordinal() || order == UnitOrder.ESCORT.ordinal()
                || order == UnitOrder.HUNT.ordinal();
    }

    /** Трасса, которая считает решения по игрокам и передаёт их дальше. */
    private MilitaryTrace counting(MilitaryTrace next) {
        return new MilitaryTrace() {
            @Override
            public void planned(Campaign campaign) {
                counters[campaign.player()][campaign.overseas() ? PLANNED_SEA : PLANNED_LAND]++;
                next.planned(campaign);
            }

            @Override
            public void launched(Campaign campaign, int units) {
                counters[campaign.player()][campaign.overseas() ? LAUNCHED_SEA : LAUNCHED_LAND]++;
                next.launched(campaign, units);
            }

            @Override
            public void departed(Campaign campaign, int transports, int escorts, boolean selfEscorting) {
                counters[campaign.player()][UNGUARDED] += escorts == 0 && !selfEscorting ? 1 : 0;
                next.departed(campaign, transports, escorts, selfEscorting);
            }

            @Override
            public void sailed(Campaign campaign, int transport, int cargo, int escorts, boolean alone) {
                next.sailed(campaign, transport, cargo, escorts, alone);
            }

            @Override
            public void landed(Campaign campaign, int unit, int tile) {
                counters[campaign.player()][LANDED]++;
                next.landed(campaign, unit, tile);
            }

            @Override
            public void attacked(Campaign campaign, int unit, int tile, boolean fromShip, boolean won) {
                counters[campaign.player()][won ? WON : LOST]++;
                next.attacked(campaign, unit, tile, fromShip, won);
            }

            @Override
            public void hunted(int player, int ship, int tile, boolean won) {
                counters[player][won ? HUNT_WON : HUNT_LOST]++;
                next.hunted(player, ship, tile, won);
            }

            @Override
            public void bombarded(int player, int type, int tile, int hits, int kills) {
                counters[player][BOMBARDS]++;
                counters[player][BOMBARD_HITS] += hits;
                counters[player][BOMBARD_KILLS] += kills;
                next.bombarded(player, type, tile, hits, kills);
            }

            @Override
            public void sortie(int plane, int type, int owner, int base, int target, int fullHp,
                               AirRules.Sortie sortie, boolean returns, int fighterType, int fighterOwner,
                               int fighterFullHp) {
                counters[owner][DECK_SORTIES] += world.map().isWater(base) ? 1 : 0;
                next.sortie(plane, type, owner, base, target, fullHp, sortie, returns, fighterType, fighterOwner,
                        fighterFullHp);
            }

            @Override
            public void bombed(int player, int type, int tile, int stopped, boolean shotDown,
                               boolean interceptorLost, int hits, int kills) {
                counters[player][SORTIES]++;
                counters[player][SORTIE_HITS] += hits;
                counters[player][SORTIE_KILLS] += kills;
                counters[player][PLANES_LOST] += shotDown ? 1 : 0;
                counters[player][INTERCEPTED] += stopped == dev.game4x.core.mechanics.AirRules.Sortie.INTERCEPTOR ? 1 : 0;
                counters[player][INTERCEPTORS_DOWNED] += interceptorLost ? 1 : 0;
                next.bombed(player, type, tile, stopped, shotDown, interceptorLost, hits, kills);
            }

            @Override
            public void captured(Campaign campaign) {
                counters[campaign.player()][CAPTURED]++;
                next.captured(campaign);
            }

            @Override
            public void abandoned(Campaign campaign) {
                counters[campaign.player()][ABANDONED]++;
                next.abandoned(campaign);
            }
        };
    }

    /** Замысел игрока после его хода: где войска и корабли и чего не хватает, чтобы выступить. */
    private void watch(int player) {
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).current(world, player);
        if (campaign == null || campaign.city() == World.NONE) {
            out.printf("turn %d: %s has no campaign%n", world.turn(), civ(player));
            return;
        }
        int target = campaign.targetTile();
        int[] troops = new int[4];
        long[] power = new long[4];
        int[] ships = new int[6];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player || world.units().goal(unit) != target) {
                continue;
            }
            int order = world.units().order(unit);
            boolean atMuster = world.units().tile(unit) == campaign.muster();
            if (order == UnitOrder.ASSAULT.ordinal()) {
                int where = world.units().carrier(unit) != World.NONE ? 2 : world.units().orderJob(unit) == 1 ? 3 : atMuster ? 0 : 1;
                troops[where]++;
                power[where] += world.units().def(unit).attack() > 0 ? CombatRules.attackPower(world, unit) : 0;
            } else if (order == UnitOrder.FERRY.ordinal()) {
                ships[atMuster ? 0 : 1]++;
                ships[4] += world.units().def(unit).capacity();
            } else if (order == UnitOrder.ESCORT.ordinal()) {
                ships[atMuster ? 2 : 3]++;
            }
        }
        out.printf("turn %d: %s -> %s (%s, need %d, muster %s): troops at muster %d (power %d), on the way %d (%d), "
                        + "aboard %d (%d), launched %d (%d); transports at muster %d, elsewhere %d, places %d; escorts at "
                        + "muster %d, elsewhere %d%n", world.turn(), civ(player), world.cities().name(campaign.city()),
                campaign.overseas() ? "sea" : "land", campaign.need(), at(campaign.muster()), troops[0], power[0], troops[1],
                power[1], troops[2], power[2], troops[3], power[3], ships[0], ships[1], ships[4], ships[2], ships[3]);
        // Все транспорты и боевые корабли игрока: где стоят и чьему замыслу служат — видно, кто не доходит до порта и
        // кто стоит рядом без дела.
        StringBuilder fleet = new StringBuilder();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            UnitDef def = world.units().exists(unit) ? world.units().def(unit) : null;
            if (def != null && world.units().owner(unit) == player && (TransportRules.isTransport(def)
                    || def.tags().contains(UnitTags.TAG_SEA) && def.attack() > 0)) {
                fleet.append(' ').append(world.units().def(unit).id()).append(" moves ").append(world.units().moves(unit));
                int goal = world.units().goal(unit);
                fleet.append(' ').append('#').append(unit).append('@').append(at(world.units().tile(unit))).append(' ')
                        .append(UnitOrder.values()[world.units().order(unit)]);
                if (goal != World.NONE && world.cityAt(goal) != World.NONE) {
                    fleet.append("->").append(world.cities().name(world.cityAt(goal)));
                }
                fleet.append(" cargo ").append(world.units().cargoCount(unit)).append(';');
            }
        }
        out.printf("         transports:%s%n", fleet);
        // Самолёты: где стоят и на каком авианосце — видно, кто сидит без дела и почему палуба пуста.
        StringBuilder air = new StringBuilder();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().air(unit)) {
                air.append(' ').append(world.units().def(unit).id()).append(" #").append(unit).append('@')
                        .append(at(world.units().tile(unit)));
                if (world.units().carrier(unit) != World.NONE) {
                    air.append(" deck #").append(world.units().carrier(unit));
                }
                air.append(AirRules.patrolling(world, unit) ? " patrol;" : ";");
            }
        }
        out.printf("         planes:%s%n", air);
    }

    // ---- Юниты: потери и постройка

    /** Кто стоит в каждом номере: владелец и тип одним числом; ноль — пусто. */
    private long[] units() {
        long[] result = new long[world.units().slots()];
        for (int unit = 0; unit < result.length; unit++) {
            if (world.units().exists(unit)) {
                result[unit] = 1L << 40 | (long) world.units().owner(unit) << 20 | world.units().type(unit);
            }
        }
        return result;
    }

    private long now(int unit) {
        return unit < world.units().slots() && world.units().exists(unit)
                ? 1L << 40 | (long) world.units().owner(unit) << 20 | world.units().type(unit) : 0;
    }

    private static boolean military(UnitDef def) {
        return def.attack() > 0 || def.defense() > 0;
    }

    /** Военные юниты, пропавшие за ходы игроков и варваров. */
    private void noteLosses(long[] before) {
        for (int unit = 0; unit < before.length; unit++) {
            if (before[unit] != 0 && before[unit] != now(unit)) {
                UnitDef def = world.unitTypes().get((int) (before[unit] & 0xFFFFF));
                int owner = (int) (before[unit] >>> 20 & 0xFFFFF);
                if (military(def)) {
                    counters[owner][def.tags().contains(UnitTags.TAG_SEA) ? LOST_SEA : LOST_LAND]++;
                }
            }
        }
    }

    /** Юниты, появившиеся в конце хода: их построили города. */
    private void noteBuilt(long[] before) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            long state = now(unit);
            if (state != 0 && (unit >= before.length || before[unit] != state)) {
                UnitDef def = world.units().def(unit);
                int owner = world.units().owner(unit);
                counters[owner][!military(def) ? BUILT_CIVIL : def.tags().contains(UnitTags.TAG_SEA) ? BUILT_SEA
                        : def.tags().contains(UnitTags.TAG_AIR) ? BUILT_AIR : BUILT_LAND]++;
                counters[owner][BUILT_TRANSPORT] += TransportRules.isTransport(def) ? 1 : 0;
                counters[owner][BUILT_WARSHIP] += def.tags().contains(UnitTags.TAG_SEA) && military(def)
                        && !TransportRules.isTransport(def) ? 1 : 0;
                built.merge(civ(owner) + " " + def.id(), 1, Integer::sum);
                if (def.tags().contains(UnitTags.TAG_AIR) && military(def)) {
                    boolean coast = coastal(world.units().tile(unit));
                    counters[owner][BUILT_AIR_COAST] += coast ? 1 : 0;
                    int city = world.cityAt(world.units().tile(unit));
                    planeCities.merge(civ(owner) + " " + (city == World.NONE ? "?" : world.cities().name(city))
                            + (coast ? " (coast)" : " (inland)"), 1, Integer::sum);
                }
            }
        }
    }

    /** Есть ли вода рядом с клеткой. */
    private boolean coastal(int tile) {
        int[] neighbors = grid.neighborTable();
        for (int d = 0; d < grid.directions(); d++) {
            int next = neighbors[tile * grid.directions() + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next)) {
                return true;
            }
        }
        return false;
    }

    // ---- Захваченные города

    /** Владелец города по клетке: пары «клетка, владелец». */
    private int[] cityOwners() {
        int[] result = new int[world.cities().count() * 2];
        for (int city = 0; city < world.cities().count(); city++) {
            result[city * 2] = world.cities().tile(city);
            result[city * 2 + 1] = world.cities().owner(city);
        }
        return result;
    }

    /** Города, ушедшие к сопернику сами в конце хода. */
    private void noteFlips(int[] owners) {
        noteCaptures(owners, true);
    }

    private void noteCaptures(int[] owners) {
        noteCaptures(owners, false);
    }

    private void noteCaptures(int[] owners, boolean flipped) {
        for (int i = 0; i < owners.length; i += 2) {
            int city = world.cityAt(owners[i]);
            if (city == World.NONE || world.cities().owner(city) == owners[i + 1]) {
                continue;
            }
            for (Occupation old : occupations) {
                if (old.fate == 0 && old.tile == owners[i]) {
                    old.fate = flipped ? 3 : 1;
                    old.fateAge = old.age;
                }
            }
            flips += flipped ? 1 : 0;
            Occupation taken = new Occupation();
            taken.flipped = flipped;
            taken.tile = owners[i];
            taken.name = world.cities().name(city);
            taken.turn = world.turn();
            taken.from = owners[i + 1];
            taken.to = world.cities().owner(city);
            taken.population = world.cities().population(city);
            taken.happyBefore = happyBuildings(city);
            occupations.add(taken);
        }
    }

    private int happyBuildings(int city) {
        int count = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            count += world.cities().hasBuilding(city, building) && world.buildings().get(building).happy() > 0 ? 1 : 0;
        }
        return count;
    }

    private String building(int city) {
        return world.cities().construction(city) != World.NONE ? world.buildings().get(world.cities().construction(city)).id()
                : world.cities().build(city) != World.NONE ? world.unitTypes().get(world.cities().build(city)).id() : "nothing";
    }

    private void followOccupations() {
        for (Occupation taken : occupations) {
            if (taken.fate != 0) {
                continue;
            }
            int city = world.cityAt(taken.tile);
            if (city == World.NONE || world.cities().owner(city) != taken.to) {
                taken.fate = city == World.NONE ? 2 : 1;
                taken.fateAge = taken.age;
                continue;
            }
            taken.age++;
            if (taken.age <= OCCUPATION_TURNS && MoodRules.disorder(world, city)) {
                taken.disorderTurns++;
            }
            taken.resisters = Math.max(taken.resisters, world.cities().resisters(city));
            taken.resistTurns += world.cities().resisters(city) > 0 ? 1 : 0;
            taken.flipRisk = Math.max(taken.flipRisk,
                    OccupationRules.flipRisk(world, city) / (OccupationRules.CHANCE_SCALE / 1000));
            if (taken.age == 2) {
                taken.firstBuild = building(city);
            }
            if (taken.age == OCCUPATION_TURNS) {
                taken.garrison = 0;
                for (int unit = world.units().firstAt(taken.tile); unit != World.NONE; unit = world.units().next(unit)) {
                    taken.garrison += world.units().def(unit).defense() > 0 ? 1 : 0;
                }
            }
            if (taken.happyBuiltAge < 0 && happyBuildings(city) > taken.happyBefore) {
                taken.happyBuiltAge = taken.age;
            }
        }
    }

    private void occupationReport() {
        out.printf("%n--- captured cities: %d%n", occupations.size());
        int held = 0;
        int retaken = 0;
        int gone = 0;
        int disorderly = 0;
        int disorderTurns = 0;
        int watched = 0;
        int unguarded = 0;
        int temples = 0;
        int resisting = 0;
        int defected = 0;
        Map<String, Integer> first = new TreeMap<>();
        for (Occupation taken : occupations) {
            held += taken.fate == 0 ? 1 : 0;
            retaken += taken.fate == 1 ? 1 : 0;
            gone += taken.fate == 2 ? 1 : 0;
            disorderly += taken.disorderTurns > 0 ? 1 : 0;
            disorderTurns += taken.disorderTurns;
            watched += taken.garrison >= 0 ? 1 : 0;
            unguarded += taken.garrison == 0 ? 1 : 0;
            temples += taken.happyBuiltAge >= 0 ? 1 : 0;
            if (taken.firstBuild != null) {
                first.merge(taken.firstBuild, 1, Integer::sum);
            }
            resisting += taken.resisters > 0 ? 1 : 0;
            defected += taken.fate == 3 ? 1 : 0;
            out.printf("    turn %3d %-16s %s -> %s size %d%s: %s; resisters %d for %d turns; disorder %d of first "
                            + "%d turns; worst flip risk %d.%d%%; garrison at +%d: %s; first build %s; happy building %s%n",
                    taken.turn, taken.name, civ(taken.from), civ(taken.to), taken.population,
                    taken.flipped ? " (FLIP)" : "", taken.fate == 0 ? "held " + taken.age + " turns"
                            : (taken.fate == 1 ? "RETAKEN" : taken.fate == 3 ? "DEFECTED" : "GONE") + " after "
                            + taken.fateAge, taken.resisters, taken.resistTurns, taken.disorderTurns,
                    Math.min(taken.age, OCCUPATION_TURNS), taken.flipRisk / 10, taken.flipRisk % 10, OCCUPATION_TURNS,
                    taken.garrison < 0 ? "-" : "" + taken.garrison, taken.firstBuild,
                    taken.happyBuiltAge < 0 ? "none (had " + taken.happyBefore + ")" : "after " + taken.happyBuiltAge);
        }
        out.printf("    held %d, retaken %d, defected %d, gone %d; with resistance %d; with disorder %d (%d "
                        + "city-turns); empty at +%d: %d of %d; built a happy building: %d; flips in all: %d%n"
                        + "    first builds: %s%n", held, retaken, defected, gone, resisting, disorderly, disorderTurns,
                OCCUPATION_TURNS, unguarded, watched, temples, flips, first);
    }

    // ---- Стоящие группы

    private void noteStuck(int unit, int turns) {
        int goal = world.units().goal(unit);
        int city = goal >= 0 && goal < grid.tileCount() ? world.cityAt(goal) : World.NONE;
        String key = String.format("%-18s %-7s stage %d at %s -> %s", civ(world.units().owner(unit)),
                UnitOrder.values()[world.units().order(unit)], world.units().orderJob(unit), at(world.units().tile(unit)),
                city == World.NONE ? (goal >= 0 && goal < grid.tileCount() ? at(goal) : "?")
                        : world.cities().name(city) + " of " + civ(world.cities().owner(city)) + " dist "
                        + grid.distance(world.units().tile(unit), goal));
        int[] group = stuckGroups.computeIfAbsent(key, k -> new int[2]);
        group[0] = Math.max(group[0], turns);
        // Юнито-ходы простоя: по одному на юнита за каждый ход сверх порога.
        group[1]++;
        counters[world.units().owner(unit)][STUCK]++;
    }

    private void stuckReport() {
        int unitTurns = 0;
        for (int[] group : stuckGroups.values()) {
            unitTurns += group[1];
        }
        out.printf("%n--- groups standing still with marching orders for %d+ turns: %d groups, %d unit-turns%n",
                STUCK_TURNS, stuckGroups.size(), unitTurns);
        for (Map.Entry<String, int[]> group : stuckGroups.entrySet()) {
            out.printf("    %s: up to %d turns, %d unit-turns%n", group.getKey(), group.getValue()[0],
                    group.getValue()[1]);
        }
    }

    // ---- Отчёты

    private String civ(int player) {
        if (player == world.barbarianPlayer()) {
            return "barbarians";
        }
        return world.players().playerCiv(player) == null ? "player " + player : world.players().playerCiv(player).id();
    }

    private String at(int tile) {
        return grid.x(tile) + "," + grid.y(tile);
    }

    /** Игроки сейчас: города, войска, оценки армий, с кем война. */
    private void table() {
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        int players = world.playerCount();
        int[] land = new int[players + 1];
        int[] sea = new int[players + 1];
        int[] idle = new int[players + 1];
        int[] campaign = new int[players + 1];
        int[] civil = new int[players + 1];
        int[] working = new int[players + 1];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && !military(world.units().def(unit))) {
                civil[world.units().owner(unit)]++;
                working[world.units().owner(unit)] += world.units().job(unit) != 0 ? 1 : 0;
            }
            if (!world.units().exists(unit) || !military(world.units().def(unit))) {
                continue;
            }
            int owner = world.units().owner(unit);
            if (world.units().sea(unit)) {
                sea[owner]++;
            } else {
                land[owner]++;
            }
            int order = world.units().order(unit);
            idle[owner] += order == UnitOrder.NONE.ordinal() ? 1 : 0;
            campaign[owner] += order == UnitOrder.ASSAULT.ordinal() || order == UnitOrder.FERRY.ordinal()
                    || order == UnitOrder.ESCORT.ordinal() ? 1 : 0;
        }
        out.printf("  -- turn %d%n", world.turn());
        for (int player = 0; player < players; player++) {
            if (!world.playerAlive(player) && land[player] + sea[player] == 0) {
                continue;
            }
            int cities = 0;
            int population = 0;
            int disorder = 0;
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().owner(city) == player) {
                    cities++;
                    population += world.cities().population(city);
                    disorder += MoodRules.disorder(world, city) ? 1 : 0;
                }
            }
            StringBuilder wars = new StringBuilder();
            for (int other = 0; other < players; other++) {
                if (other != player && world.diplomacy().atWar(player, other) && world.playerAlive(other)) {
                    wars.append(' ').append(civ(other));
                }
            }
            out.printf("     %-18s cities %3d pop %4d disorder %2d | land %4d (in campaign %3d, no order %3d) ships %3d civil %3d (working %3d)"
                            + " | attack %6d defense %6d threat %6d resistance %6d | gold %5d pts %5d | war:%s%n",
                    civ(player), cities, population, disorder, land[player], campaign[player], idle[player], sea[player], civil[player], working[player],
                    forces.attack(player) / MilitaryPower.SCALE, forces.defense(player) / MilitaryPower.SCALE,
                    forces.threat(player) / MilitaryPower.SCALE, forces.resistance(player) / MilitaryPower.SCALE,
                    world.players().playerGold(player), VictoryRules.points(world, player), wars);
            if ("on".equals(System.getProperty("t.units"))) {
                out.printf("        units:%s%n", unitTypes(player));
            }
        }
        out.printf("     barbarians: land %d ships %d camps %d%n", land[players], sea[players], world.barbarians().campCount());
    }

    /**
     * Каждый город сейчас — строкой {@code city} с полями через табуляцию: владелец, имя, клетка, размер, щиты в ход,
     * гарнизон (бойцы владельца на клетке города, годные в гарнизон, из них с ролью защитника, и их
     * типы), расстояние до ближайшей чужой клетки и до клетки того, с кем война (до {@link #BORDER_SEARCH}, дальше —
     * {@code -}), защита клетки и чужая атака рядом — то, с чем сравнивает {@link ProductionPlanner}, — и что город
     * строит.
     */
    private void cityTable() {
        ProductionPlanner.Weights weights = ProductionPlanner.Weights.DEFAULT;
        int[] around = new int[(2 * BORDER_SEARCH + 1) * (2 * BORDER_SEARCH + 1)];
        out.printf("  -- cities on turn %d%n", world.turn());
        out.println("city\tturn\towner\tname\tat\tsize\tshields\tgarrison\tdefenders\tborder\twar_border\tdefense\tattack_near\tbuilds\tguards");
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            if (owner < 0 || owner >= world.playerCount()) {
                continue;
            }
            int tile = world.cities().tile(city);
            int garrison = 0;
            int defenders = 0;
            Map<String, Integer> guards = new TreeMap<>();
            for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
                if (world.units().owner(unit) == owner && UnitRole.garrison(world.units().def(unit))) {
                    garrison++;
                    defenders += UnitRole.DEFENSE.of(world.units().def(unit)) ? 1 : 0;
                    guards.merge(world.units().def(unit).id(), 1, Integer::sum);
                }
            }
            int border = Integer.MAX_VALUE;
            int war = Integer.MAX_VALUE;
            int count = grid.area(tile, BORDER_SEARCH, around);
            for (int i = 0; i < count; i++) {
                int other = world.tileOwner(around[i]);
                if (other != World.NONE && other != owner) {
                    border = Math.min(border, grid.distance(tile, around[i]));
                    war = world.diplomacy().atWar(owner, other) ? Math.min(war, grid.distance(tile, around[i])) : war;
                }
            }
            int building = world.cities().construction(city);
            String builds = building != World.NONE ? world.buildings().get(building).id()
                    : world.cities().build(city) != World.NONE ? world.unitTypes().get(world.cities().build(city)).id() : "-";
            out.printf("city\t%d\t%s\t%s\t%s\t%d\t%d\t%d\t%d\t%s\t%s\t%d\t%d\t%s\t%s%n", world.turn(), civ(owner),
                    world.cities().name(city), at(tile), world.cities().population(city), CityYield.cityShields(world, city),
                    garrison, defenders, border == Integer.MAX_VALUE ? "-" : String.valueOf(border),
                    war == Integer.MAX_VALUE ? "-" : String.valueOf(war),
                    CombatRules.defensePower(world, tile), MilitaryPower.attackNear(world, owner, tile,
                            weights.threatRadius(), weights.peaceThreatPercent()), builds, guards);
        }
    }

    /** Дальше стольких клеток чужую границу таблица городов не ищет. */
    private static final int BORDER_SEARCH = 30;

    /** Юниты игрока по типам, по убыванию числа: « musketman 12, frigate 3». */
    private String unitTypes(int player) {
        Map<String, Integer> counts = new TreeMap<>();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player) {
                counts.merge(world.units().def(unit).id(), 1, Integer::sum);
            }
        }
        StringBuilder line = new StringBuilder();
        counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(entry -> line.append(' ').append(entry.getKey()).append(' ').append(entry.getValue()).append(','));
        return line.isEmpty() ? " none" : line.substring(0, line.length() - 1);
    }

    private void operations() {
        out.printf("%n--- operations by player%n");
        for (int player = 0; player < world.playerCount(); player++) {
            int[] c = counters[player];
            int any = 0;
            for (int value : c) {
                any += value;
            }
            if (any == 0) {
                continue;
            }
            out.printf("    %-18s land: planned %2d launched %2d | sea: planned %2d launched %2d (unguarded %d) landed %3d"
                            + " | cities taken %2d, abandoned %2d | assaults won %3d lost %3d | sea hunts won %3d lost %3d"
                            + " | bombards %3d (hits %3d, kills %2d)"
                            + " | sorties %3d (hits %3d, kills %2d, planes lost %2d, intercepted %2d, interceptors downed %2d)"
                            + " | built land %3d ships %3d civil %3d | lost land %3d ships %3d%n", civ(player),
                    c[PLANNED_LAND], c[LAUNCHED_LAND], c[PLANNED_SEA], c[LAUNCHED_SEA], c[UNGUARDED], c[LANDED],
                    c[CAPTURED], c[ABANDONED], c[WON], c[LOST], c[HUNT_WON], c[HUNT_LOST], c[BOMBARDS], c[BOMBARD_HITS],
                    c[BOMBARD_KILLS], c[SORTIES], c[SORTIE_HITS], c[SORTIE_KILLS], c[PLANES_LOST], c[INTERCEPTED],
                    c[INTERCEPTORS_DOWNED], c[BUILT_LAND], c[BUILT_SEA],
                    c[BUILT_CIVIL], c[LOST_LAND], c[LOST_SEA]);
        }
    }

    private void production() {
        out.printf("%n--- units built: %s%n", built);
        out.printf("--- planes built by city: %s%n", planeCities);
        Map<String, Integer> now = new TreeMap<>();
        for (int city = 0; city < world.cities().count(); city++) {
            now.merge(building(city), 1, Integer::sum);
        }
        out.println("--- cities build now: " + now);
    }

    private long fingerprint() {
        long print = 17;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit)) {
                print = 31 * print + unit;
                print = 31 * print + world.units().type(unit);
                print = 31 * print + world.units().owner(unit);
                print = 31 * print + world.units().tile(unit);
                print = 31 * print + world.units().hitPoints(unit);
            }
        }
        for (int city = 0; city < world.cities().count(); city++) {
            print = 31 * print + world.cities().owner(city);
            print = 31 * print + world.cities().tile(city);
            print = 31 * print + world.cities().population(city);
            print = 31 * print + world.cities().shieldStock(city);
        }
        for (int player = 0; player < world.playerCount(); player++) {
            print = 31 * print + world.players().playerGold(player);
        }
        return print;
    }

    // ---- Инварианты

    private void flag(String kind, String detail) {
        if (anomalies.merge(kind, 1, Integer::sum) <= MAX_PRINT) {
            out.printf("  !! turn %d %s: %s%n", world.turn(), kind, detail);
        }
    }

    /** То, что должно быть верно после любого хода; нарушение — строка в консоль и счётчик в итоге. */
    private void check() {
        WorldCheck.check(world, this::flag);
    }
}
