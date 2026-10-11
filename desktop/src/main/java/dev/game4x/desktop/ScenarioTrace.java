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
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.BarbarianRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.MoodRules;
import dev.game4x.core.rules.OccupationRules;
import dev.game4x.core.rules.TransportRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.VictoryRules;
import dev.game4x.core.world.World;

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
 * {@code -Dt.watch=id} (замысел этой цивилизации после каждого её хода: где войска и корабли),
 * {@code -Dt.barbarians=off}, {@code -Dt.overtime=on} (играть и после победы — до {@code t.turns}).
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
    private static final int COUNTERS = 26;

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
    private final int[][] counters;
    private final Map<String, Integer> anomalies = new TreeMap<>();
    private final Map<String, Integer> built = new TreeMap<>();
    private final List<Occupation> occupations = new ArrayList<>();
    private final Map<String, int[]> stuckGroups = new TreeMap<>();
    private int flips;

    private ScenarioTrace(World world) {
        this.world = world;
        this.grid = world.map().grid();
        this.counters = new int[world.playerCount() + 1][COUNTERS];
    }

    public static void main(String[] args) {
        String name = System.getProperty("t.biq");
        if (name == null) {
            System.out.println("usage: -Dt.biq=file.biq [-Dt.turns=N] [-Dt.combatseed=N] [-Dt.military=on]");
            return;
        }
        Path file = scenarioFile(name);
        if (file == null) {
            System.out.println("scenario not found: " + name);
            return;
        }
        Civ3Scenario scenario = Civ3Scenario.load(file);
        System.out.printf("=== %s: %d players, %d cities, %s%n", scenario.title(), scenario.world().playerCount(),
                scenario.world().cityCount(), scenario.world().rules().victory());
        new ScenarioTrace(scenario.world()).run();
    }

    private static Path scenarioFile(String name) {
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

    private void run() {
        int turns = Integer.getInteger("t.turns", 100);
        int report = Integer.getInteger("t.report", 25);
        boolean barbarians = !"off".equals(System.getProperty("t.barbarians"));
        boolean overtime = "on".equals(System.getProperty("t.overtime"));
        SplittableRandom random = new SplittableRandom(Long.getLong("t.combatseed", 1L));
        MilitaryTrace trace = counting("on".equals(System.getProperty("t.military")) ? new MilitaryLog(world)
                : MilitaryTrace.NONE);
        Pathfinder pathfinder = new Pathfinder(grid);
        Pathfinder.Scratch scratch = pathfinder.newScratch();
        Reach reach = new Reach(grid);
        int players = world.playerCount();
        for (int player = 0; player < players; player++) {
            world.setPlayerHuman(player, false);
        }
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
            for (int turn = 0; turn < turns && (overtime || world.winner() == World.NONE); turn++) {
                long started = System.nanoTime();
                long[] before = units();
                for (int player = 0; player < players; player++) {
                    stage = "ai " + civ(player);
                    int[] owners = cityOwners();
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
                stage = "end turn";
                before = units();
                UnitRules.endTurn(world, pathfinder, scratch);
                noteBuilt(before);
                if (barbarians) {
                    stage = "barbarian end";
                    BarbarianRules.endTurn(world, random);
                }
                stage = "occupation";
                int[] holders = cityOwners();
                OccupationRules.endTurn(world, random);
                noteFlips(holders);
                long spent = System.nanoTime() - started;
                total += spent;
                worst = Math.max(worst, spent);
                played++;
                stage = "check";
                check();
                followOccupations();
                if (world.unitSlots() > stuckTile.length) {
                    stuckTile = java.util.Arrays.copyOf(stuckTile, world.unitSlots());
                    stuckOrder = java.util.Arrays.copyOf(stuckOrder, world.unitSlots());
                    stuckFor = java.util.Arrays.copyOf(stuckFor, world.unitSlots());
                }
                for (int unit = 0; unit < world.unitSlots(); unit++) {
                    boolean moving = world.unitExists(unit) && marching(world.unitOrder(unit)) && world.unitJob(unit) == 0;
                    if (moving && stuckTile[unit] == world.unitTile(unit) && stuckOrder[unit] == world.unitOrder(unit)) {
                        if (++stuckFor[unit] >= STUCK_TURNS) {
                            noteStuck(unit, stuckFor[unit]);
                        }
                    } else {
                        stuckTile[unit] = world.unitExists(unit) ? world.unitTile(unit) : World.NONE;
                        stuckOrder[unit] = world.unitExists(unit) ? world.unitOrder(unit) : World.NONE;
                        stuckFor[unit] = 0;
                    }
                }
                if (!decided && world.winner() != World.NONE) {
                    decided = true;
                    System.out.printf("turn %d: %s wins (%s)%n", world.turn(), civ(world.winner()), VictoryRules.win(world));
                }
                if ((turn + 1) % report == 0) {
                    table();
                }
            }
        } catch (RuntimeException error) {
            System.out.printf("!! CRASH on turn %d, stage %s%n", world.turn(), stage);
            error.printStackTrace(System.out);
            anomalies.merge("CRASH", 1, Integer::sum);
        }
        System.out.printf("%n=== finished after %d turns: avg turn %.1f ms, worst %.1f ms%n", played,
                total / 1e6 / Math.max(1, played), worst / 1e6);
        table();
        operations();
        production();
        occupationReport();
        stuckReport();
        System.out.println("--- anomalies: " + anomalies);
        System.out.printf("--- fingerprint %016x%n", fingerprint());
    }

    private static boolean marching(int order) {
        return order == UnitOrder.GO_TO.ordinal() || order == UnitOrder.ASSAULT.ordinal()
                || order == UnitOrder.FERRY.ordinal() || order == UnitOrder.ESCORT.ordinal();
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
            public void bombed(int player, int type, int tile, int stopped, boolean shotDown,
                               boolean interceptorLost, int hits, int kills) {
                counters[player][SORTIES]++;
                counters[player][SORTIE_HITS] += hits;
                counters[player][SORTIE_KILLS] += kills;
                counters[player][PLANES_LOST] += shotDown ? 1 : 0;
                counters[player][INTERCEPTED] += stopped == dev.game4x.core.rules.AirRules.Sortie.INTERCEPTOR ? 1 : 0;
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
            System.out.printf("turn %d: %s has no campaign%n", world.turn(), civ(player));
            return;
        }
        int target = campaign.targetTile();
        int[] troops = new int[4];
        long[] power = new long[4];
        int[] ships = new int[6];
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player || world.unitGoal(unit) != target) {
                continue;
            }
            int order = world.unitOrder(unit);
            boolean atMuster = world.unitTile(unit) == campaign.muster();
            if (order == UnitOrder.ASSAULT.ordinal()) {
                int where = world.unitCarrier(unit) != World.NONE ? 2 : world.unitOrderJob(unit) == 1 ? 3 : atMuster ? 0 : 1;
                troops[where]++;
                power[where] += world.unitDef(unit).attack() > 0 ? CombatRules.attackPower(world, unit) : 0;
            } else if (order == UnitOrder.FERRY.ordinal()) {
                ships[atMuster ? 0 : 1]++;
                ships[4] += world.unitDef(unit).capacity();
            } else if (order == UnitOrder.ESCORT.ordinal()) {
                ships[atMuster ? 2 : 3]++;
            }
        }
        System.out.printf("turn %d: %s -> %s (%s, need %d, muster %s): troops at muster %d (power %d), on the way %d (%d), "
                        + "aboard %d (%d), launched %d (%d); transports at muster %d, elsewhere %d, places %d; escorts at "
                        + "muster %d, elsewhere %d%n", world.turn(), civ(player), world.cityName(campaign.city()),
                campaign.overseas() ? "sea" : "land", campaign.need(), at(campaign.muster()), troops[0], power[0], troops[1],
                power[1], troops[2], power[2], troops[3], power[3], ships[0], ships[1], ships[4], ships[2], ships[3]);
        // Все транспорты и корабли охраны игрока: где стоят и чьему замыслу служат — видно, кто не доходит до порта.
        StringBuilder fleet = new StringBuilder();
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == player
                    && (TransportRules.isTransport(world.unitDef(unit))
                    || world.unitOrder(unit) == UnitOrder.ESCORT.ordinal())) {
                fleet.append(' ').append(world.unitDef(unit).id()).append(" moves ").append(world.unitMoves(unit));
                int goal = world.unitGoal(unit);
                fleet.append(' ').append('#').append(unit).append('@').append(at(world.unitTile(unit))).append(' ')
                        .append(UnitOrder.values()[world.unitOrder(unit)]);
                if (goal != World.NONE && world.cityAt(goal) != World.NONE) {
                    fleet.append("->").append(world.cityName(world.cityAt(goal)));
                }
                fleet.append(" cargo ").append(world.cargoCount(unit)).append(';');
            }
        }
        System.out.printf("         transports:%s%n", fleet);
    }

    // ---- Юниты: потери и постройка

    /** Кто стоит в каждом номере: владелец и тип одним числом; ноль — пусто. */
    private long[] units() {
        long[] result = new long[world.unitSlots()];
        for (int unit = 0; unit < result.length; unit++) {
            if (world.unitExists(unit)) {
                result[unit] = 1L << 40 | (long) world.unitOwner(unit) << 20 | world.unitTypeIndex(unit);
            }
        }
        return result;
    }

    private long now(int unit) {
        return unit < world.unitSlots() && world.unitExists(unit)
                ? 1L << 40 | (long) world.unitOwner(unit) << 20 | world.unitTypeIndex(unit) : 0;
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
                    counters[owner][def.tags().contains(UnitRules.TAG_SEA) ? LOST_SEA : LOST_LAND]++;
                }
            }
        }
    }

    /** Юниты, появившиеся в конце хода: их построили города. */
    private void noteBuilt(long[] before) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            long state = now(unit);
            if (state != 0 && (unit >= before.length || before[unit] != state)) {
                UnitDef def = world.unitDef(unit);
                int owner = world.unitOwner(unit);
                counters[owner][!military(def) ? BUILT_CIVIL : def.tags().contains(UnitRules.TAG_SEA) ? BUILT_SEA
                        : BUILT_LAND]++;
                built.merge(civ(owner) + " " + def.id(), 1, Integer::sum);
            }
        }
    }

    // ---- Захваченные города

    /** Владелец города по клетке: пары «клетка, владелец». */
    private int[] cityOwners() {
        int[] result = new int[world.cityCount() * 2];
        for (int city = 0; city < world.cityCount(); city++) {
            result[city * 2] = world.cityTile(city);
            result[city * 2 + 1] = world.cityOwner(city);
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
            if (city == World.NONE || world.cityOwner(city) == owners[i + 1]) {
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
            taken.name = world.cityName(city);
            taken.turn = world.turn();
            taken.from = owners[i + 1];
            taken.to = world.cityOwner(city);
            taken.population = world.cityPopulation(city);
            taken.happyBefore = happyBuildings(city);
            occupations.add(taken);
        }
    }

    private int happyBuildings(int city) {
        int count = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            count += world.hasBuilding(city, building) && world.buildings().get(building).happy() > 0 ? 1 : 0;
        }
        return count;
    }

    private String building(int city) {
        return world.cityConstruction(city) != World.NONE ? world.buildings().get(world.cityConstruction(city)).id()
                : world.cityBuild(city) != World.NONE ? world.unitTypes().get(world.cityBuild(city)).id() : "nothing";
    }

    private void followOccupations() {
        for (Occupation taken : occupations) {
            if (taken.fate != 0) {
                continue;
            }
            int city = world.cityAt(taken.tile);
            if (city == World.NONE || world.cityOwner(city) != taken.to) {
                taken.fate = city == World.NONE ? 2 : 1;
                taken.fateAge = taken.age;
                continue;
            }
            taken.age++;
            if (taken.age <= OCCUPATION_TURNS && MoodRules.disorder(world, city)) {
                taken.disorderTurns++;
            }
            taken.resisters = Math.max(taken.resisters, world.cityResisters(city));
            taken.resistTurns += world.cityResisters(city) > 0 ? 1 : 0;
            taken.flipRisk = Math.max(taken.flipRisk,
                    OccupationRules.flipRisk(world, city) / (OccupationRules.CHANCE_SCALE / 1000));
            if (taken.age == 2) {
                taken.firstBuild = building(city);
            }
            if (taken.age == OCCUPATION_TURNS) {
                taken.garrison = 0;
                for (int unit = world.firstUnitAt(taken.tile); unit != World.NONE; unit = world.nextUnit(unit)) {
                    taken.garrison += world.unitDef(unit).defense() > 0 ? 1 : 0;
                }
            }
            if (taken.happyBuiltAge < 0 && happyBuildings(city) > taken.happyBefore) {
                taken.happyBuiltAge = taken.age;
            }
        }
    }

    private void occupationReport() {
        System.out.printf("%n--- captured cities: %d%n", occupations.size());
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
            System.out.printf("    turn %3d %-16s %s -> %s size %d%s: %s; resisters %d for %d turns; disorder %d of first "
                            + "%d turns; worst flip risk %d.%d%%; garrison at +%d: %s; first build %s; happy building %s%n",
                    taken.turn, taken.name, civ(taken.from), civ(taken.to), taken.population,
                    taken.flipped ? " (FLIP)" : "", taken.fate == 0 ? "held " + taken.age + " turns"
                            : (taken.fate == 1 ? "RETAKEN" : taken.fate == 3 ? "DEFECTED" : "GONE") + " after "
                            + taken.fateAge, taken.resisters, taken.resistTurns, taken.disorderTurns,
                    Math.min(taken.age, OCCUPATION_TURNS), taken.flipRisk / 10, taken.flipRisk % 10, OCCUPATION_TURNS,
                    taken.garrison < 0 ? "-" : "" + taken.garrison, taken.firstBuild,
                    taken.happyBuiltAge < 0 ? "none (had " + taken.happyBefore + ")" : "after " + taken.happyBuiltAge);
        }
        System.out.printf("    held %d, retaken %d, defected %d, gone %d; with resistance %d; with disorder %d (%d "
                        + "city-turns); empty at +%d: %d of %d; built a happy building: %d; flips in all: %d%n"
                        + "    first builds: %s%n", held, retaken, defected, gone, resisting, disorderly, disorderTurns,
                OCCUPATION_TURNS, unguarded, watched, temples, flips, first);
    }

    // ---- Стоящие группы

    private void noteStuck(int unit, int turns) {
        int goal = world.unitGoal(unit);
        int city = goal >= 0 && goal < grid.tileCount() ? world.cityAt(goal) : World.NONE;
        String key = String.format("%-18s %-7s stage %d at %s -> %s", civ(world.unitOwner(unit)),
                UnitOrder.values()[world.unitOrder(unit)], world.unitOrderJob(unit), at(world.unitTile(unit)),
                city == World.NONE ? (goal >= 0 && goal < grid.tileCount() ? at(goal) : "?")
                        : world.cityName(city) + " of " + civ(world.cityOwner(city)) + " dist "
                        + grid.distance(world.unitTile(unit), goal));
        int[] group = stuckGroups.computeIfAbsent(key, k -> new int[2]);
        group[0] = Math.max(group[0], turns);
        // Юнито-ходы простоя: по одному на юнита за каждый ход сверх порога.
        group[1]++;
    }

    private void stuckReport() {
        int unitTurns = 0;
        for (int[] group : stuckGroups.values()) {
            unitTurns += group[1];
        }
        System.out.printf("%n--- groups standing still with marching orders for %d+ turns: %d groups, %d unit-turns%n",
                STUCK_TURNS, stuckGroups.size(), unitTurns);
        for (Map.Entry<String, int[]> group : stuckGroups.entrySet()) {
            System.out.printf("    %s: up to %d turns, %d unit-turns%n", group.getKey(), group.getValue()[0],
                    group.getValue()[1]);
        }
    }

    // ---- Отчёты

    private String civ(int player) {
        if (player == world.barbarianPlayer()) {
            return "barbarians";
        }
        return world.playerCiv(player) == null ? "player " + player : world.playerCiv(player).id();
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
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && !military(world.unitDef(unit))) {
                civil[world.unitOwner(unit)]++;
                working[world.unitOwner(unit)] += world.unitJob(unit) != 0 ? 1 : 0;
            }
            if (!world.unitExists(unit) || !military(world.unitDef(unit))) {
                continue;
            }
            int owner = world.unitOwner(unit);
            if (world.unitSea(unit)) {
                sea[owner]++;
            } else {
                land[owner]++;
            }
            int order = world.unitOrder(unit);
            idle[owner] += order == UnitOrder.NONE.ordinal() ? 1 : 0;
            campaign[owner] += order == UnitOrder.ASSAULT.ordinal() || order == UnitOrder.FERRY.ordinal()
                    || order == UnitOrder.ESCORT.ordinal() ? 1 : 0;
        }
        System.out.printf("  -- turn %d%n", world.turn());
        for (int player = 0; player < players; player++) {
            if (!world.playerAlive(player) && land[player] + sea[player] == 0) {
                continue;
            }
            int cities = 0;
            int population = 0;
            int disorder = 0;
            for (int city = 0; city < world.cityCount(); city++) {
                if (world.cityOwner(city) == player) {
                    cities++;
                    population += world.cityPopulation(city);
                    disorder += MoodRules.disorder(world, city) ? 1 : 0;
                }
            }
            StringBuilder wars = new StringBuilder();
            for (int other = 0; other < players; other++) {
                if (other != player && world.atWar(player, other) && world.playerAlive(other)) {
                    wars.append(' ').append(civ(other));
                }
            }
            System.out.printf("     %-18s cities %3d pop %4d disorder %2d | land %4d (in campaign %3d, no order %3d) ships %3d civil %3d (working %3d)"
                            + " | attack %6d defense %6d threat %6d resistance %6d | gold %5d pts %5d | war:%s%n",
                    civ(player), cities, population, disorder, land[player], campaign[player], idle[player], sea[player], civil[player], working[player],
                    forces.attack(player) / MilitaryPower.SCALE, forces.defense(player) / MilitaryPower.SCALE,
                    forces.threat(player) / MilitaryPower.SCALE, forces.resistance(player) / MilitaryPower.SCALE,
                    world.playerGold(player), VictoryRules.points(world, player), wars);
        }
        System.out.printf("     barbarians: land %d ships %d camps %d%n", land[players], sea[players], world.campCount());
    }

    private void operations() {
        System.out.printf("%n--- operations by player%n");
        for (int player = 0; player < world.playerCount(); player++) {
            int[] c = counters[player];
            int any = 0;
            for (int value : c) {
                any += value;
            }
            if (any == 0) {
                continue;
            }
            System.out.printf("    %-18s land: planned %2d launched %2d | sea: planned %2d launched %2d (unguarded %d) landed %3d"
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
        System.out.printf("%n--- units built: %s%n", built);
        Map<String, Integer> now = new TreeMap<>();
        for (int city = 0; city < world.cityCount(); city++) {
            now.merge(building(city), 1, Integer::sum);
        }
        System.out.println("--- cities build now: " + now);
    }

    private long fingerprint() {
        long print = 17;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit)) {
                print = 31 * print + unit;
                print = 31 * print + world.unitTypeIndex(unit);
                print = 31 * print + world.unitOwner(unit);
                print = 31 * print + world.unitTile(unit);
                print = 31 * print + world.unitHitPoints(unit);
            }
        }
        for (int city = 0; city < world.cityCount(); city++) {
            print = 31 * print + world.cityOwner(city);
            print = 31 * print + world.cityTile(city);
            print = 31 * print + world.cityPopulation(city);
            print = 31 * print + world.cityShieldStock(city);
        }
        for (int player = 0; player < world.playerCount(); player++) {
            print = 31 * print + world.playerGold(player);
        }
        return print;
    }

    // ---- Инварианты

    private void flag(String kind, String detail) {
        if (anomalies.merge(kind, 1, Integer::sum) <= MAX_PRINT) {
            System.out.printf("  !! turn %d %s: %s%n", world.turn(), kind, detail);
        }
    }

    private String unit(int unit) {
        return world.unitDef(unit).id() + "(" + civ(world.unitOwner(unit)) + ")@" + at(world.unitTile(unit));
    }

    /** То, что должно быть верно после любого хода; нарушение — строка в консоль и счётчик в итоге. */
    private void check() {
        int players = world.playerCount();
        int barbarian = world.barbarianPlayer();
        int[] carried = new int[world.unitSlots()];
        boolean[] listed = new boolean[world.unitSlots()];
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int owner = World.NONE;
            for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
                listed[unit] = true;
                if (!world.unitExists(unit) || world.unitTile(unit) != tile) {
                    flag("stack-broken", at(tile) + " unit " + unit);
                    break;
                }
                if (owner != World.NONE && owner != world.unitOwner(unit)) {
                    flag("mixed-owners-on-tile", at(tile) + ": " + civ(owner) + " and " + civ(world.unitOwner(unit))
                            + (world.cityAt(tile) != World.NONE ? " in " + world.cityName(world.cityAt(tile)) : ""));
                }
                owner = world.unitOwner(unit);
            }
            int city = world.cityAt(tile);
            if (city != World.NONE && owner != World.NONE && owner != world.cityOwner(city)) {
                flag("foreign-unit-in-city", world.cityName(city) + " of " + civ(world.cityOwner(city)) + ": "
                        + civ(owner));
            }
            int tileOwner = world.tileOwner(tile);
            int border = world.tileBorderCity(tile);
            if ((tileOwner == World.NONE) != (border == World.NONE)
                    || border != World.NONE && world.cityOwner(border) != tileOwner) {
                flag("border-mismatch", at(tile));
            }
            int worker = world.tileWorker(tile);
            if (worker != World.NONE && world.cityOwner(worker) != tileOwner) {
                flag("worked-tile-outside-borders", at(tile) + " by " + world.cityName(worker));
            }
            if (world.colonyAt(tile) != World.NONE && tileOwner != World.NONE) {
                flag("colony-inside-borders", at(tile));
            }
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit)) {
                continue;
            }
            int tile = world.unitTile(unit);
            int owner = world.unitOwner(unit);
            if (!listed[unit]) {
                flag("unit-not-in-stack", unit(unit));
            }
            if (owner < players && world.playerDefeated(owner)) {
                flag("unit-of-defeated", unit(unit));
            }
            int hp = world.unitHitPoints(unit);
            int full = world.unitMaxHitPoints(unit);
            if (hp > full || hp < 0 || hp == 0 && full > 0) {
                flag("unit-bad-hp", unit(unit) + " " + hp + "/" + full);
            }
            boolean water = world.map().isWater(tile);
            int carrier = world.unitCarrier(unit);
            if (carrier != World.NONE) {
                if (!world.unitExists(carrier) || world.unitTile(carrier) != tile || world.unitOwner(carrier) != owner) {
                    flag("carrier-elsewhere", unit(unit));
                } else {
                    carried[carrier]++;
                }
            }
            if (world.unitLand(unit) && water && carrier == World.NONE) {
                flag("land-unit-on-water", unit(unit));
            }
            if (world.unitSea(unit) && !water && world.cityAt(tile) == World.NONE) {
                flag("ship-on-land", unit(unit));
            }
        }
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && (carried[unit] != world.cargoCount(unit)
                    || carried[unit] > world.unitDef(unit).capacity())) {
                flag("cargo-mismatch", unit(unit) + " " + carried[unit] + " aboard, stored " + world.cargoCount(unit)
                        + ", capacity " + world.unitDef(unit).capacity());
            }
        }
        for (int city = 0; city < world.cityCount(); city++) {
            int owner = world.cityOwner(city);
            String name = world.cityName(city) + "(" + civ(owner) + ")";
            int population = world.cityPopulation(city);
            if (world.playerDefeated(owner) || world.cityAt(world.cityTile(city)) != city
                    || world.tileOwner(world.cityTile(city)) != owner || population < 1
                    || world.cityFoodStock(city) < 0 || world.cityShieldStock(city) < 0) {
                flag("city-broken", name);
            }
            long mood = MoodRules.mood(world, city);
            int citizens = population - world.cityResisters(city);
            if (MoodRules.happy(mood) + MoodRules.content(mood) + MoodRules.unhappy(mood) + MoodRules.entertainers(mood)
                    != citizens || CityRules.workingCitizens(world, city) + MoodRules.entertainers(mood) != citizens
                    || world.cityResisters(city) > 0 && world.cityNationals(city, world.cityResistNation(city))
                    < world.cityResisters(city)) {
                flag("citizens-mismatch", name);
            }
            int nationals = 0;
            for (int player = 0; player < players; player++) {
                nationals += world.cityNationals(city, player);
            }
            if (nationals != population) {
                flag("nationals-mismatch", name + " " + nationals + " of " + population);
            }
        }
        for (int player = 0; player < players; player++) {
            for (int other = player + 1; other < players; other++) {
                // Зафиксированный сценарием мир не должен нарушаться.
                if (world.relationLocked(player, other) != world.relationLocked(other, player)
                        || world.atWar(player, other) != world.atWar(other, player)) {
                    flag("asymmetric-relation", civ(player) + "/" + civ(other));
                }
            }
        }
        if (barbarian != players) {
            flag("barbarian-index", "" + barbarian);
        }
    }
}
