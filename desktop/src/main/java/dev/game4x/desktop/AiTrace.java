package dev.game4x.desktop;

import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.ai.AiPlayer;
import dev.game4x.core.ai.MilitaryPower;
import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.ai.ProductionPlanner;
import dev.game4x.core.ai.CitySites;
import dev.game4x.core.ai.Reach;
import dev.game4x.core.ai.UnitRole;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.mechanics.UnitTurn;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Path;
import java.util.SplittableRandom;

/**
 * Прогон ИИ без окна на карте из генератора: печатает, где игроки основали города, а для одной
 * цивилизации ({@code -Dt.civ=russia}) — двенадцать лучших мест каждого её поселенца с оценками, а с
 * {@code -Dt.production=on} — ещё и каждую смену производства в её городах со слагаемыми оценки, а с
 * {@code -Dt.military=on} — военные решения всех игроков: цели, выступления, плавания, высадки, бои
 * и захваты (кубики боёв — {@code -Dt.combatseed=N}). Число материков — {@code -Dt.continents=N},
 * сторона карты — {@code -Dt.side=N}. С {@code -Dt.timing=on} вместо основанных городов печатается время
 * ходов: ИИ всех игроков и конец хода порознь.
 * Инструмент разработчика: {@code ./mvnw -q -pl desktop -am compile exec:java
 * "-Dexec.mainClass=dev.game4x.desktop.AiTrace" "-Dt.seed=7" "-Dt.turns=90"}.
 */
public final class AiTrace {

    /** Имя цивилизации игрока; без правил Civ3 у игроков цивилизаций нет — тогда номер. */
    private static String civName(World world, int player) {
        return world.players().playerCiv(player) == null ? "player " + player : world.players().playerCiv(player).id();
    }

    public static void main(String[] args) {
        long seed = Long.getLong("t.seed", 7);
        int turns = Integer.getInteger("t.turns", 90);
        String watch = System.getProperty("t.civ", "russia");
        boolean production = "on".equals(System.getProperty("t.production"));
        SplittableRandom combat = new SplittableRandom(Long.getLong("t.combatseed", 1L));
        var civ3 = Civ3Install.fromLocalProperties(Path.of("local.properties"))
                .or(() -> Civ3Install.fromLocalProperties(Path.of("..", "local.properties")));
        GeneratedMap maps = new GeneratedMap(civ3);
        MapGenParams params = MapGenParams.builder(seed).continents(Integer.getInteger("t.continents", 1))
                .landPercent(40).islandsPercent(100).waterBodiesPercent(125).hillsPercent(14).mountainsPercent(6)
                .wetness(20).temperature(-20).bonusResourcesPercent(100).players(Integer.getInteger("t.players", 4))
                .build();
        int side = Integer.getInteger("t.side", 80);
        WorldMap map = maps.create(side, side, true, false, params);
        World world = maps.createWorld(map, seed);
        GridTopology grid = map.grid();
        MilitaryTrace military = "on".equals(System.getProperty("t.military")) ? new MilitaryLog(world)
                : MilitaryTrace.NONE;
        for (int player = 0; player < map.startCount(); player++) {
            for (int type = 0; type < world.unitTypes().size(); type++) {
                String id = world.unitTypes().get(type).id();
                if (id.equals("settler") || id.equals("worker")) {
                    world.addUnit(type, player, map.startTile(player));
                }
            }
        }
        Pathfinder pathfinder = new Pathfinder(grid);
        Pathfinder.Scratch scratch = pathfinder.newScratch();
        Reach reach = new Reach(grid);
        int known = 0;
        boolean timing = "on".equals(System.getProperty("t.timing"));
        long aiNanos = 0;
        long endNanos = 0;
        long worstNanos = 0;
        for (int turn = 0; turn < turns; turn++) {
            long started = System.nanoTime();
            for (int player = 0; player < world.playerCount(); player++) {
                boolean watched = world.players().playerCiv(player) != null && world.players().playerCiv(player).id().equals(watch);
                for (int unit = 0; watched && unit < world.units().slots(); unit++) {
                    if (world.units().exists(unit) && world.units().owner(unit) == player
                            && world.units().def(unit).tags().contains(UnitTags.TAG_FOUNDS_CITY)
                            && world.units().order(unit) != UnitOrder.GO_TO.ordinal()) {
                        explain(world, player, unit, reach, turn);
                    }
                }
                for (int city = 0; watched && production && city < world.cities().count(); city++) {
                    if (world.cities().owner(city) == player) {
                        explainProduction(world, city, turn);
                    }
                }
                AiPlayer.playTurn(world, player, pathfinder, scratch, reach, combat, military);
            }
            long planned = System.nanoTime();
            dev.game4x.core.mechanics.DiseaseRules.endTurn(world, combat);
            UnitTurn.endTurn(world, pathfinder, scratch);
            dev.game4x.core.mechanics.OccupationRules.endTurn(world, combat);
            dev.game4x.core.diplomacy.EspionageRules.endTurn(world, combat);
            long ended = System.nanoTime();
            aiNanos += planned - started;
            endNanos += ended - planned;
            worstNanos = Math.max(worstNanos, ended - started);
            if (timing && (turn + 1) % 25 == 0) {
                int units = 0;
                for (int unit = 0; unit < world.units().slots(); unit++) {
                    units += world.units().exists(unit) ? 1 : 0;
                }
                System.out.printf("timing turn %d: %d cities, %d units, this turn ai %.2f ms, end %.2f ms%n", turn + 1,
                        world.cities().count(), units, (planned - started) / 1e6, (ended - planned) / 1e6);
            }
            for (; !timing && known < world.cities().count(); known++) {
                int tile = world.cities().tile(known);
                System.out.printf("turn %d: %s founds %s at %d,%d%s%s%n", turn, civName(world, world.cities().owner(known)),
                        world.cities().name(known), grid.x(tile), grid.y(tile), map.rivers().borders(tile) ? " river" : "",
                        water(world, tile));
            }
        }
        if (timing) {
            System.out.printf("timing total: ai %.0f ms, end of turn %.0f ms, worst turn %.2f ms over %d turns%n",
                    aiNanos / 1e6, endNanos / 1e6, worstNanos / 1e6, turns);
            // Отпечаток итогового мира: ускорение не должно его менять.
            long print = 17;
            for (int unit = 0; unit < world.units().slots(); unit++) {
                if (world.units().exists(unit)) {
                    print = 31 * print + unit;
                    print = 31 * print + world.units().type(unit);
                    print = 31 * print + world.units().owner(unit);
                    print = 31 * print + world.units().tile(unit);
                    print = 31 * print + world.units().hitPoints(unit);
                    print = 31 * print + world.units().order(unit);
                    print = 31 * print + world.units().goal(unit);
                }
            }
            for (int city = 0; city < world.cities().count(); city++) {
                print = 31 * print + world.cities().owner(city);
                print = 31 * print + world.cities().tile(city);
                print = 31 * print + world.cities().population(city);
                print = 31 * print + world.cities().shieldStock(city);
            }
            System.out.printf("timing fingerprint: %016x%n", print);
        }
        // Итог: размер каждого города и сколько в нём стоит бойцов.
        for (int player = 0; player < world.playerCount(); player++) {
            StringBuilder line = new StringBuilder(civName(world, player)).append(':');
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().owner(city) != player) {
                    continue;
                }
                int guards = 0;
                for (int unit = world.units().firstAt(world.cities().tile(city)); unit != World.NONE; unit = world.units().next(unit)) {
                    guards += world.units().def(unit).defense() > 0 ? 1 : 0;
                }
                line.append(' ').append(world.cities().population(city)).append('/').append(guards);
            }
            System.out.println("sizes/guards " + line);
        }
    }

    private static String water(World world, int tile) {
        GridTopology grid = world.map().grid();
        boolean lake = false;
        boolean sea = false;
        for (int d = 0; d < grid.directions(); d++) {
            int next = grid.neighborTable()[tile * grid.directions() + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next)) {
                lake |= world.freshWater(next);
                sea |= !world.freshWater(next);
            }
        }
        return (lake ? " lake" : "") + (sea ? " sea" : "");
    }

    /**
     * Что город выбрал бы строить и почему: шесть лучших вариантов со сроком, оценкой и слагаемыми.
     * Печатается, только когда выбор расходится с тем, что город строит сейчас, или всегда ({@code always}).
     */
    private static void explainProduction(World world, int city, int turn) {
        explainProduction(world, city, turn, false);
    }

    static void explainProduction(World world, int city, int turn, boolean always) {
        int player = world.cities().owner(city);
        ProductionPlanner.Weights weights = ProductionPlanner.Weights.DEFAULT;
        java.util.List<String> lines = new java.util.ArrayList<>();
        java.util.List<Long> scores = new java.util.ArrayList<>();
        ProductionPlanner.Choice choice = ProductionPlanner.choose(world, city, new CitySites(world, player),
                weights.forces(world), weights, (building, index, turns, terms, score) -> {
                    if (score <= 0) {
                        return;
                    }
                    StringBuilder line = new StringBuilder(String.format("    %-18s turns %3d score %6d ",
                            building ? world.buildings().get(index).id() : world.unitTypes().get(index).id(),
                            turns, score));
                    for (ProductionPlanner.Term term : ProductionPlanner.Term.values()) {
                        if (terms[term.ordinal()] != 0) {
                            line.append(' ').append(term.name().toLowerCase()).append('=').append(terms[term.ordinal()]);
                        }
                    }
                    lines.add(line.toString());
                    scores.add(score);
                });
        if (!always && choice.building() == world.cities().construction(city)
                && (choice.building() != World.NONE || choice.unitType() == world.cities().build(city))) {
            return;
        }
        int now = world.cities().construction(city);
        // Гарнизон и чужая атака рядом — то, из чего планировщик считает нехватку защиты.
        int garrison = 0;
        StringBuilder guards = new StringBuilder();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().tile(unit) == world.cities().tile(city)
                    && UnitRole.garrison(world.units().def(unit))) {
                garrison++;
                guards.append(' ').append(world.units().def(unit).id());
            }
        }
        System.out.printf("turn %d: %s (size %d, %d shields, %d of %s, garrison %d:%s, defense %d vs attack near %d)"
                        + " picks %s%n", turn, world.cities().name(city),
                world.cities().population(city), CityYield.cityShields(world, city), world.cities().shieldStock(city),
                now != World.NONE ? world.buildings().get(now).id()
                        : world.cities().build(city) != World.NONE ? world.unitTypes().get(world.cities().build(city)).id() : "nothing",
                garrison, guards, CombatRules.defensePower(world, world.cities().tile(city)),
                MilitaryPower.attackNear(world, player, world.cities().tile(city), weights.threatRadius(),
                        weights.peaceThreatPercent()),
                choice.building() != World.NONE ? world.buildings().get(choice.building()).id()
                        : choice.unitType() != World.NONE ? world.unitTypes().get(choice.unitType()).id() : "nothing");
        // Устойчиво по убыванию оценки: при равенстве раньше тот, кого планировщик увидел раньше.
        Integer[] order = new Integer[lines.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> Long.compare(scores.get(b), scores.get(a)));
        for (int i = 0; i < Math.min(6, order.length); i++) {
            System.out.println(lines.get(order[i]));
        }
    }

    /** Десять лучших мест для поселенца: оценка места, ходы пути, итог. */
    private static void explain(World world, int player, int unit, Reach reach, int turn) {
        GridTopology grid = world.map().grid();
        CitySites sites = new CitySites(world, player);
        int chosen = sites.best(unit, reach);
        int from = world.units().tile(unit);
        System.out.printf("turn %d: settler at %d,%d picks %s%n", turn, grid.x(from), grid.y(from),
                chosen == GridTopology.NO_TILE ? "nothing" : grid.x(chosen) + "," + grid.y(chosen));
        int count = reach.count();
        int[] tiles = new int[count];
        long[] keys = new long[count];
        int found = 0;
        for (int i = 0; i < count; i++) {
            int tile = reach.tile(i);
            int score = sites.score(tile);
            if (score != CitySites.NO_SITE) {
                int turnsTo = Reach.turns(world, unit, reach.cost(tile));
                keys[found] = ((long) (100000 - (score - 6 * turnsTo)) << 32) | found;
                tiles[found++] = tile;
            }
        }
        java.util.Arrays.sort(keys, 0, found);
        for (int i = 0; i < Math.min(12, found); i++) {
            int tile = tiles[(int) keys[i]];
            int turnsTo = Reach.turns(world, unit, reach.cost(tile));
            System.out.printf("    %d,%d score %d turns %d net %d%s%s can=%s%n", grid.x(tile), grid.y(tile),
                    sites.score(tile), turnsTo, sites.score(tile) - 6 * turnsTo,
                    world.map().rivers().borders(tile) ? " river" : "", water(world, tile),
                    CityFounding.canFound(world, player, tile));
        }
    }
}
