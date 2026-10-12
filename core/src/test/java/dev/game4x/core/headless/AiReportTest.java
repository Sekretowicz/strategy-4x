package dev.game4x.core.headless;

import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.BarbarianRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.DiplomacyRules;
import dev.game4x.core.rules.MoodRules;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.VictoryRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.SplittableRandom;
import java.util.TreeMap;

/**
 * Отчёт о партии ИИ без окна — для глаз разработчика, не проверка: {@code ./mvnw -pl core test -Dtest=AiReportTest
 * -Ds4x.report=on}. Где игроки ставят города и чем те богаты, что города строят, что достроили, сколько юнитов
 * и какие, как воюют с варварами и друг с другом, кто впереди. Параметры: {@code s4x.reportSeeds} (через запятую),
 * {@code s4x.reportSide} (80), {@code s4x.reportPlayers} (4), {@code s4x.reportTurns} (300), {@code s4x.reportEvery}
 * (50), {@code s4x.reportBarbarians=high} — варваров больше и они злее.
 */
class AiReportTest {

    /** Варвары посильнее: лагерей вдвое больше, появляются раньше и чаще, отряды крупнее, предел выше. */
    static final GameRules HIGH_BARBARIANS = HeadlessFixture.RULES.withBarbarians(new BarbarianParams("warrior",
            "horseman", 300, 25, 5, 5, 3, 3, 4, 14, 35, 60, 8, 6, 15, "galley", 8, 200, 15, 25));

    @Test
    @EnabledIfSystemProperty(named = "s4x.report", matches = "on")
    void report() {
        String seeds = System.getProperty("s4x.reportSeeds", "11,12");
        int side = Integer.getInteger("s4x.reportSide", 80);
        int players = Integer.getInteger("s4x.reportPlayers", 4);
        int turns = Integer.getInteger("s4x.reportTurns", 300);
        int every = Integer.getInteger("s4x.reportEvery", 50);
        boolean high = "high".equals(System.getProperty("s4x.reportBarbarians"));
        for (String seed : seeds.split(",")) {
            long value = Long.parseLong(seed.trim());
            new Game(value, HeadlessFixture.world(value, side, players, 1,
                    high ? HIGH_BARBARIANS : HeadlessFixture.RULES), high ? "high" : "normal", turns, every, false)
                    .play();
        }
    }

    /**
     * Древняя партия ({@code -Ds4x.report=ancient}): Рим, Вавилон, Персия, Греция с уникальными юнитами, карта Civ3
     * «small» (80×80 — на четырёх просторно), варвары злее обычных, между игроками мир навсегда. Идёт, пока игроки
     * расселяются и варвары живы ({@code s4x.reportTurns} — предел, по умолчанию 500).
     */
    @Test
    @EnabledIfSystemProperty(named = "s4x.report", matches = "ancient")
    void ancient() {
        String seeds = System.getProperty("s4x.reportSeeds", "31");
        int side = Integer.getInteger("s4x.reportSide", 80);
        int turns = Integer.getInteger("s4x.reportTurns", 500);
        int every = Integer.getInteger("s4x.reportEvery", 50);
        for (String seed : seeds.split(",")) {
            long value = Long.parseLong(seed.trim());
            new Game(value, HeadlessFixture.ancientWorld(value, side), "restless, peace between players", turns,
                    every, true).play();
        }
    }

    /** Одна партия и всё, что о ней собрано. */
    static final class Game implements MilitaryTrace {
        final long seed;
        final int turns;
        final int every;
        final World world;
        final GridTopology grid;
        final int players;
        /** Достроено за партию: юниты по игроку и типу, постройки по игроку и постройке. */
        final int[][] unitsBuilt;
        final int[][] buildingsBuilt;
        /** Бои: [нападавший][защитник] — сколько и сколько выиграно; варвары — последний номер. */
        final int[][] battles;
        final int[][] battlesWon;
        final int[] huntsPlanned;
        final int[] huntsCleared;
        final int[] huntsDropped;
        final int[] campaignsPlanned;
        final int[] citiesTaken;
        final int[] citiesLost;
        int campsAppeared;
        /** Лагерей пропало (разорены походом, случайным юнитом или ушли под чужие границы). */
        int campsGone;
        /** Сколько рабочих игрок потерял: было в начале хода плюс построено минус осталось. */
        final int[] workersLost;
        /** Из потерянных рабочих: ушли в колонии и взяты в плен (тот же номер юнита у другого владельца). */
        final int[] workersToColonies;
        final int[] workersCaptured;

        /** Остановиться, когда расселение кончилось и варваров не осталось. */
        final boolean untilSettled;
        /** Юниты по игроку и типу: сколько пропало (погибли, взяты в плен, ушли в город или колонию). */
        final int[][] unitsGone;
        /** Построено за текущий отрезок отчёта: юниты по игроку и типу. */
        final int[][] unitsBuiltNow;
        /** Бои с варварами по игроку и типу своего юнита: напал / из них выиграл, защищался / из них выстоял. */
        final int[][] barbarianAttacks;
        final int[][] barbarianAttacksWon;
        final int[][] barbarianDefenses;
        final int[][] barbarianDefensesHeld;
        int lastCityTurn;
        int barbariansGoneTurn = -1;
        int peakCamps;
        int peakBarbarians;

        Game(long seed, World world, String barbarians, int turns, int every, boolean untilSettled) {
            this.seed = seed;
            this.turns = turns;
            this.every = every;
            this.untilSettled = untilSettled;
            this.world = world;
            int side = world.map().grid().width();
            this.grid = world.map().grid();
            this.players = world.playerCount();
            int owners = players + 1;
            unitsBuilt = new int[owners][world.unitTypes().size()];
            buildingsBuilt = new int[owners][world.buildings().size()];
            battles = new int[owners][owners];
            battlesWon = new int[owners][owners];
            huntsPlanned = new int[owners];
            huntsCleared = new int[owners];
            huntsDropped = new int[owners];
            campaignsPlanned = new int[owners];
            citiesTaken = new int[owners];
            citiesLost = new int[owners];
            workersLost = new int[owners];
            workersToColonies = new int[owners];
            workersCaptured = new int[owners];
            int types = world.unitTypes().size();
            unitsGone = new int[owners][types];
            unitsBuiltNow = new int[owners][types];
            barbarianAttacks = new int[owners][types];
            barbarianAttacksWon = new int[owners][types];
            barbarianDefenses = new int[owners][types];
            barbarianDefensesHeld = new int[owners][types];
            System.out.printf("%n######## seed %d, %dx%d, %d players, %s barbarians (limit %d), land %d tiles%n", seed,
                    side, world.map().grid().height(), this.players, barbarians, BarbarianRules.maxUnits(world),
                    world.landTiles());
        }

        void play() {
            Autoplay autoplay = new Autoplay(world, new SplittableRandom(seed), this, true);
            int knownCities = 0;
            int[] cityOwners = new int[0];
            for (int turn = 1; turn <= turns && world.winner() == World.NONE; turn++) {
                int[] campsBefore = campTiles();
                int[] typeBefore = new int[world.unitSlots()];
                int[] ownerBefore = new int[world.unitSlots()];
                for (int unit = 0; unit < world.unitSlots(); unit++) {
                    typeBefore[unit] = world.unitExists(unit) ? world.unitTypeIndex(unit) : -1;
                    ownerBefore[unit] = world.unitExists(unit) ? world.unitOwner(unit) : -1;
                }
                boolean[][] had = new boolean[world.cityCount()][world.buildings().size()];
                int[] tileOf = new int[world.cityCount()];
                for (int city = 0; city < world.cityCount(); city++) {
                    tileOf[city] = world.cityTile(city);
                    for (int b = 0; b < world.buildings().size(); b++) {
                        had[city][b] = world.hasBuilding(city, b);
                    }
                }
                int[] workersBefore = workers();
                int[] builtBefore = workersBuilt();
                int[] coloniesBefore = colonies();
                autoplay.playTurn();
                for (int unit = 0; unit < typeBefore.length; unit++) {
                    if (typeBefore[unit] >= 0 && ownerBefore[unit] < players && (!world.unitExists(unit)
                            || world.unitOwner(unit) != ownerBefore[unit] || world.unitTypeIndex(unit) != typeBefore[unit])) {
                        unitsGone[ownerBefore[unit]][typeBefore[unit]]++;
                    }
                }
                int[] coloniesAfter = colonies();
                for (int player = 0; player < players; player++) {
                    workersToColonies[player] += Math.max(0, coloniesAfter[player] - coloniesBefore[player]);
                }
                for (int unit = 0; unit < typeBefore.length; unit++) {
                    if (world.unitExists(unit) && ownerBefore[unit] >= 0 && ownerBefore[unit] < players
                            && ownerBefore[unit] != world.unitOwner(unit) && typeBefore[unit] == world.unitTypeIndex(unit)
                            && CombatRules.capturable(world.unitDef(unit))) {
                        workersCaptured[ownerBefore[unit]]++;
                    }
                }
                // Новые юниты в своих городах — построены (захваченных и пришедших так не спутать: они не новые).
                for (int unit = 0; unit < world.unitSlots(); unit++) {
                    if (!world.unitExists(unit) || unit < typeBefore.length && typeBefore[unit] == world.unitTypeIndex(unit)
                            && ownerBefore[unit] == world.unitOwner(unit)) {
                        continue;
                    }
                    int city = world.cityAt(world.unitTile(unit));
                    if (city != World.NONE && world.cityOwner(city) == world.unitOwner(unit)) {
                        unitsBuilt[world.unitOwner(unit)][world.unitTypeIndex(unit)]++;
                        unitsBuiltNow[world.unitOwner(unit)][world.unitTypeIndex(unit)]++;
                    }
                }
                for (int city = 0; city < world.cityCount(); city++) {
                    int old = -1;
                    for (int i = 0; i < tileOf.length; i++) {
                        old = tileOf[i] == world.cityTile(city) ? i : old;
                    }
                    for (int b = 0; old >= 0 && b < world.buildings().size(); b++) {
                        if (world.hasBuilding(city, b) && !had[old][b]) {
                            buildingsBuilt[world.cityOwner(city)][b]++;
                        }
                    }
                }
                int[] workersAfter = workers();
                int[] builtAfter = workersBuilt();
                for (int player = 0; player < players; player++) {
                    workersLost[player] += Math.max(0, workersBefore[player] + builtAfter[player] - builtBefore[player]
                            - workersAfter[player]);
                }
                int[] campsAfter = campTiles();
                campsAppeared += missing(campsAfter, campsBefore);
                campsGone += missing(campsBefore, campsAfter);
                for (; knownCities < world.cityCount(); knownCities++) {
                    founded(knownCities);
                    lastCityTurn = world.turn();
                }
                int barbarians = world.unitCountOf(world.barbarianPlayer());
                peakCamps = Math.max(peakCamps, world.campCount());
                peakBarbarians = Math.max(peakBarbarians, barbarians);
                boolean gone = barbarians == 0 && world.campCount() == 0;
                if (gone && barbariansGoneTurn < 0 && peakCamps > 0) {
                    barbariansGoneTurn = world.turn();
                    System.out.printf("  turn %d: no barbarians and no camps left%n", world.turn());
                } else if (!gone && barbariansGoneTurn >= 0) {
                    System.out.printf("  turn %d: barbarians are back (%d units, %d camps)%n", world.turn(),
                            barbarians, world.campCount());
                    barbariansGoneTurn = -1;
                }
                if (turn % every == 0) {
                    table();
                }
                if (untilSettled && barbariansGoneTurn >= 0 && world.turn() - lastCityTurn >= 30 && !settlersLeft()) {
                    System.out.printf("%n  ==== settled and clean: last city on turn %d, barbarians gone since turn %d%n",
                            lastCityTurn, barbariansGoneTurn);
                    break;
                }
            }
            end();
        }

        /** Клетки лагерей сейчас. */
        private int[] campTiles() {
            int[] tiles = new int[world.campCount()];
            for (int camp = 0; camp < tiles.length; camp++) {
                tiles[camp] = world.campTile(camp);
            }
            return tiles;
        }

        /** Сколько клеток из {@code of} нет в {@code in}. */
        private static int missing(int[] of, int[] in) {
            int count = 0;
            for (int tile : of) {
                boolean found = false;
                for (int other : in) {
                    found |= other == tile;
                }
                count += found ? 0 : 1;
            }
            return count;
        }

        /** Есть ли у кого-нибудь поселенец. */
        private boolean settlersLeft() {
            for (int unit = 0; unit < world.unitSlots(); unit++) {
                if (world.unitExists(unit) && world.unitOwner(unit) < players
                        && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                    return true;
                }
            }
            return false;
        }

        /** Колоний у каждого игрока сейчас. */
        private int[] colonies() {
            int[] count = new int[players + 1];
            for (int colony = 0; colony < world.colonyCount(); colony++) {
                count[world.colonyOwner(colony)]++;
            }
            return count;
        }

        /** Рабочих у каждого владельца сейчас. */
        private int[] workers() {
            int[] count = new int[players + 1];
            for (int unit = 0; unit < world.unitSlots(); unit++) {
                if (world.unitExists(unit) && CombatRules.capturable(world.unitDef(unit))) {
                    count[world.unitOwner(unit)]++;
                }
            }
            return count;
        }

        /** Рабочих, построенных каждым игроком с начала партии. */
        private int[] workersBuilt() {
            int[] count = new int[players + 1];
            for (int player = 0; player < players; player++) {
                for (int type = 0; type < world.unitTypes().size(); type++) {
                    count[player] += CombatRules.capturable(world.unitTypes().get(type)) ? unitsBuilt[player][type] : 0;
                }
            }
            return count;
        }

        // ---- События трассы

        @Override
        public void planned(dev.game4x.core.ai.Campaign campaign) {
            campaignsPlanned[campaign.player()]++;
        }

        @Override
        public void captured(dev.game4x.core.ai.Campaign campaign) {
            citiesTaken[campaign.player()]++;
            citiesLost[campaign.enemy()]++;
        }

        @Override
        public void huntPlanned(int player, int camp, int units) {
            huntsPlanned[player]++;
            System.out.printf("  turn %d: %s goes for the camp at %s with %d units%n", world.turn(), civ(player),
                    at(camp), units);
        }

        @Override
        public void huntEnded(int player, int camp, boolean cleared) {
            (cleared ? huntsCleared : huntsDropped)[player]++;
        }

        @Override
        public void battle(int attacker, int attackerType, int attackerOwner, int from, int attackerHp,
                           int attackerFullHp, int defender, int defenderType, int defenderOwner, int tile,
                           int defenderHp, int defenderFullHp, CombatRules.Rounds rounds, boolean won,
                           boolean advanced) {
            battles[attackerOwner][defenderOwner]++;
            battlesWon[attackerOwner][defenderOwner] += won ? 1 : 0;
            int barbarian = world.barbarianPlayer();
            if (defenderOwner == barbarian && attackerOwner < players) {
                barbarianAttacks[attackerOwner][attackerType]++;
                barbarianAttacksWon[attackerOwner][attackerType] += won ? 1 : 0;
            } else if (attackerOwner == barbarian && defenderOwner < players) {
                barbarianDefenses[defenderOwner][defenderType]++;
                barbarianDefensesHeld[defenderOwner][defenderType] += won ? 0 : 1;
            }
        }

        // ---- Отчёт

        private String civ(int player) {
            return WorldCheck.civ(world, player);
        }

        private String at(int tile) {
            return WorldCheck.at(world, tile);
        }

        /** Новый город: где, чем богата округа, далеко ли от своих. */
        private void founded(int city) {
            int tile = world.cityTile(city);
            int owner = world.cityOwner(city);
            int[] area = new int[64];
            int count = grid.area(tile, 2, area);
            int food = 0;
            int shields = 0;
            int commerce = 0;
            int water = 0;
            int resources = 0;
            for (int i = 0; i < count; i++) {
                int t = area[i];
                food += CityRules.food(world, t);
                shields += CityRules.shields(world, t);
                commerce += CityRules.commerce(world, t);
                water += world.map().isWater(t) ? 1 : 0;
                resources += world.map().resourceAt(t) != null ? 1 : 0;
            }
            int nearest = Integer.MAX_VALUE;
            for (int other = 0; other < world.cityCount(); other++) {
                if (other != city && world.cityOwner(other) == owner) {
                    nearest = Math.min(nearest, grid.distance(tile, world.cityTile(other)));
                }
            }
            String terrain = world.map().terrainAt(tile).id();
            System.out.printf("  turn %3d: %-7s founds %-10s at %-6s %-10s area %2d tiles: food %3d shields %3d trade %3d,"
                            + " water %2d, resources %d%s, nearest own %s%n", world.turn(), civ(owner),
                    world.cityName(city), at(tile), terrain, count, food, shields, commerce, water, resources,
                    world.map().rivers().borders(tile) ? ", river" : "",
                    nearest == Integer.MAX_VALUE ? "-" : String.valueOf(nearest));
        }

        /** Сводка по игрокам на этом ходу. */
        private void table() {
            System.out.printf("%n  ==== turn %d: barbarians %d units (limit %d), %d camps; cities %d, ruins %d%n",
                    world.turn(), world.unitCountOf(world.barbarianPlayer()), BarbarianRules.maxUnits(world),
                    world.campCount(), world.cityCount(), world.ruinCount());
            for (int player = 0; player < players; player++) {
                int cities = 0;
                int pop = 0;
                int food = 0;
                int surplus = 0;
                int shields = 0;
                int trade = 0;
                int science = 0;
                int taxes = 0;
                int disorder = 0;
                int starving = 0;
                int entertainers = 0;
                TreeMap<String, Integer> producing = new TreeMap<>();
                TreeMap<String, Integer> buildings = new TreeMap<>();
                for (int city = 0; city < world.cityCount(); city++) {
                    if (world.cityOwner(city) != player) {
                        continue;
                    }
                    cities++;
                    pop += world.cityPopulation(city);
                    food += CityRules.cityFood(world, city);
                    surplus += CityRules.cityFoodSurplus(world, city);
                    shields += CityRules.cityShields(world, city);
                    trade += CityRules.cityCommerce(world, city);
                    science += CityRules.cityScience(world, city);
                    taxes += CityRules.cityTaxes(world, city);
                    disorder += MoodRules.disorder(world, city) ? 1 : 0;
                    starving += CityRules.cityFoodSurplus(world, city) < 0 ? 1 : 0;
                    entertainers += MoodRules.entertainers(MoodRules.mood(world, city));
                    String what = world.cityConstruction(city) != World.NONE
                            ? world.buildings().get(world.cityConstruction(city)).id()
                            : world.cityBuild(city) != World.NONE ? world.unitTypes().get(world.cityBuild(city)).id() : "-";
                    producing.merge(what, 1, Integer::sum);
                    for (int b = 0; b < world.buildings().size(); b++) {
                        if (world.hasBuilding(city, b)) {
                            buildings.merge(world.buildings().get(b).id(), 1, Integer::sum);
                        }
                    }
                }
                TreeMap<String, Integer> units = new TreeMap<>();
                for (int unit = 0; unit < world.unitSlots(); unit++) {
                    if (world.unitExists(unit) && world.unitOwner(unit) == player) {
                        String key = world.unitDef(unit).id();
                        int order = world.unitOrder(unit);
                        units.merge(key, 1, Integer::sum);
                        if (order == UnitOrder.ASSAULT.ordinal() || order == UnitOrder.HUNT.ordinal()) {
                            units.merge("(" + UnitOrder.values()[order].name().toLowerCase() + ")", 1, Integer::sum);
                        }
                    }
                }
                int techs = 0;
                for (int tech = 0; tech < world.techs().size(); tech++) {
                    techs += world.knows(player, tech) ? 1 : 0;
                }
                StringBuilder wars = new StringBuilder();
                for (int other = 0; other < players; other++) {
                    if (other != player && DiplomacyRules.atWar(world, player, other)) {
                        wars.append(' ').append(civ(other));
                    }
                }
                String government = world.playerGovernment(player) < 0 ? "-"
                        : world.rules().governments().get(world.playerGovernment(player)).id();
                System.out.printf("  %-7s %2d cities, pop %3d (avg %.1f), food %3d (+%d, starving %d), shields %3d, trade %3d"
                                + " (sci %d, tax %d), gold %4d (income %+d), techs %d/%d, %s, disorder %d, entertainers %d,"
                                + " score %d%s%n",
                        civ(player), cities, pop, cities == 0 ? 0.0 : pop / (double) cities, food, surplus, starving,
                        shields, trade, science, taxes, world.playerGold(player), ResearchRules.income(world, player),
                        techs, world.techs().size(), government, disorder, entertainers, VictoryRules.score(world, player),
                        wars.length() == 0 ? "" : ", at war with" + wars);
                StringBuilder recent = new StringBuilder();
                for (int type = 0; type < world.unitTypes().size(); type++) {
                    if (unitsBuiltNow[player][type] > 0) {
                        recent.append(' ').append(world.unitTypes().get(type).id()).append('=')
                                .append(unitsBuiltNow[player][type]);
                    }
                    unitsBuiltNow[player][type] = 0;
                }
                System.out.printf("          producing %s%n          buildings %s%n          units %s%n"
                                + "          built since last table:%s%n", producing, buildings, units,
                        recent.length() == 0 ? " none" : recent);
            }
        }

        private void end() {
            System.out.printf("%n  ==== end after turn %d: winner %s%n", world.turn() - 1,
                    world.winner() == World.NONE ? "none" : civ(world.winner()) + " (" + VictoryRules.win(world) + ")");
            table();
            int barbarian = world.barbarianPlayer();
            for (int player = 0; player < players; player++) {
                StringBuilder built = new StringBuilder();
                int total = 0;
                for (int type = 0; type < world.unitTypes().size(); type++) {
                    if (unitsBuilt[player][type] > 0) {
                        built.append(' ').append(world.unitTypes().get(type).id()).append('=').append(unitsBuilt[player][type]);
                        total += unitsBuilt[player][type];
                    }
                }
                StringBuilder raised = new StringBuilder();
                for (int b = 0; b < world.buildings().size(); b++) {
                    if (buildingsBuilt[player][b] > 0) {
                        raised.append(' ').append(world.buildings().get(b).id()).append('=').append(buildingsBuilt[player][b]);
                    }
                }
                int attacks = 0;
                int won = 0;
                for (int other = 0; other < players; other++) {
                    attacks += battles[player][other];
                    won += battlesWon[player][other];
                }
                System.out.printf("  %-7s built %d units:%s, workers lost %d (to colonies %d, captured %d)%n          buildings:%s%n          vs barbarians: attacked %d (won %d),"
                                + " attacked by them %d (they won %d), hunts %d (cleared %d, dropped %d); vs players:"
                                + " attacked %d (won %d), campaigns %d, cities taken %d, lost %d%n",
                        civ(player), total, built, workersLost[player], workersToColonies[player], workersCaptured[player], raised, battles[player][barbarian], battlesWon[player][barbarian],
                        battles[barbarian][player], battlesWon[barbarian][player], huntsPlanned[player],
                        huntsCleared[player], huntsDropped[player], attacks, won, campaignsPlanned[player],
                        citiesTaken[player], citiesLost[player]);
            }
            unitTable();
            cityTable();
            leftovers();
            System.out.printf("  barbarians: peak %d units, %d camps; last city founded on turn %d; barbarians gone %s%n",
                    peakBarbarians, peakCamps, lastCityTurn,
                    barbariansGoneTurn < 0 ? "never" : "since turn " + barbariansGoneTurn);
            System.out.printf("  barbarian camps appeared %d, gone %d (hunts cleared counts per player above); ruins:%n",
                    campsAppeared, campsGone);
            for (int ruin = 0; ruin < world.ruinCount(); ruin++) {
                System.out.printf("    turn %d %s (%s) by %s, kind %d%n", world.ruinTurn(ruin), world.ruinName(ruin),
                        civ(world.ruinVictim(ruin)), world.ruinBy(ruin) < 0 ? "-" : civ(world.ruinBy(ruin)),
                        world.ruinKind(ruin));
            }
        }

        /** По каждому типу юнита: построено, пропало, живо, бои с варварами. */
        private void unitTable() {
            System.out.printf("%n  ==== units by type: built / gone / alive; vs barbarians attacked (won), defended"
                    + " (held)%n");
            for (int player = 0; player < players; player++) {
                int[] alive = new int[world.unitTypes().size()];
                for (int unit = 0; unit < world.unitSlots(); unit++) {
                    if (world.unitExists(unit) && world.unitOwner(unit) == player) {
                        alive[world.unitTypeIndex(unit)]++;
                    }
                }
                System.out.printf("  %s%n", civ(player));
                for (int type = 0; type < alive.length; type++) {
                    if (unitsBuilt[player][type] + unitsGone[player][type] + alive[type] == 0) {
                        continue;
                    }
                    UnitDef def = world.unitTypes().get(type);
                    System.out.printf("    %-10s %d.%d.%d %3d built %3d gone %3d alive; attacked %3d (won %3d),"
                                    + " defended %3d (held %3d)%s%n", def.id(), def.attack(), def.defense(),
                            def.moves(), unitsBuilt[player][type], unitsGone[player][type], alive[type],
                            barbarianAttacks[player][type], barbarianAttacksWon[player][type],
                            barbarianDefenses[player][type], barbarianDefensesHeld[player][type],
                            def.civs().size() == 1 ? "  (unique)" : "");
                }
            }
        }

        /** Что осталось к концу: лагеря (где, сколько при них, ближайшие города) и поселенцы без дела. */
        private void leftovers() {
            System.out.printf("%n  ==== camps left%n");
            for (int camp = 0; camp < world.campCount(); camp++) {
                int tile = world.campTile(camp);
                int guards = 0;
                int stack = world.firstUnitAt(tile);
                for (int unit = stack; unit != World.NONE; unit = world.nextUnit(unit)) {
                    guards++;
                }
                StringBuilder near = new StringBuilder();
                for (int player = 0; player < players; player++) {
                    int best = Integer.MAX_VALUE;
                    for (int city = 0; city < world.cityCount(); city++) {
                        if (world.cityOwner(city) == player
                                && world.continentOf(world.cityTile(city)) == world.continentOf(tile)) {
                            best = Math.min(best, grid.distance(tile, world.cityTile(city)));
                        }
                    }
                    near.append(' ').append(civ(player)).append('=').append(best == Integer.MAX_VALUE ? "-" : best);
                }
                System.out.printf("    camp at %-6s %-10s %d units, nearest city of the same land:%s%n", at(tile),
                        world.map().terrainAt(tile).id(), guards, near);
            }
            for (int unit = 0; unit < world.unitSlots(); unit++) {
                if (world.unitExists(unit) && world.unitOwner(unit) < players
                        && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                    int tile = world.unitTile(unit);
                    System.out.printf("    %s settler at %s (%s), order %s%n", civ(world.unitOwner(unit)), at(tile),
                            world.cityAt(tile) == World.NONE ? "field" : world.cityName(world.cityAt(tile)),
                            UnitOrder.values()[world.unitOrder(unit)]);
                }
            }
        }

        /** Каждый город: размер, урожай, постройки, что строит. */
        private void cityTable() {
            System.out.printf("%n  ==== cities: size, food surplus, shields, trade, founded, buildings, producing%n");
            for (int player = 0; player < players; player++) {
                for (int city = 0; city < world.cityCount(); city++) {
                    if (world.cityOwner(city) != player) {
                        continue;
                    }
                    StringBuilder raised = new StringBuilder();
                    for (int b = 0; b < world.buildings().size(); b++) {
                        if (world.hasBuilding(city, b)) {
                            raised.append(raised.length() == 0 ? "" : ",").append(world.buildings().get(b).id());
                        }
                    }
                    String what = world.cityConstruction(city) != World.NONE
                            ? world.buildings().get(world.cityConstruction(city)).id()
                            : world.cityBuild(city) != World.NONE ? world.unitTypes().get(world.cityBuild(city)).id()
                            : "-";
                    System.out.printf("  %-7s %-11s size %2d food %+3d shields %3d trade %3d turn %3d%s  [%s] -> %s%n",
                            civ(player), world.cityName(city), world.cityPopulation(city),
                            CityRules.cityFoodSurplus(world, city), CityRules.cityShields(world, city),
                            CityRules.cityCommerce(world, city), world.cityFoundedTurn(city),
                            MoodRules.disorder(world, city) ? " DISORDER" : "", raised, what);
                }
            }
        }
    }
}
