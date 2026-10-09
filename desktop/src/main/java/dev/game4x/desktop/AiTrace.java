package dev.game4x.desktop;

import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.ai.AiPlayer;
import dev.game4x.core.ai.CitySites;
import dev.game4x.core.ai.Reach;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Path;

/**
 * Прогон ИИ без окна на карте из генератора: печатает, где игроки основали города, а для одной
 * цивилизации ({@code -Dt.civ=russia}) — двенадцать лучших мест каждого её поселенца с оценками.
 * Инструмент разработчика: {@code ./mvnw -q -pl desktop -am compile exec:java
 * "-Dexec.mainClass=dev.game4x.desktop.AiTrace" "-Dt.seed=7" "-Dt.turns=90"}.
 */
public final class AiTrace {

    public static void main(String[] args) {
        long seed = Long.getLong("t.seed", 7);
        int turns = Integer.getInteger("t.turns", 90);
        String watch = System.getProperty("t.civ", "russia");
        var civ3 = Civ3Install.fromLocalProperties(Path.of("local.properties"))
                .or(() -> Civ3Install.fromLocalProperties(Path.of("..", "local.properties")));
        GeneratedMap maps = new GeneratedMap(civ3);
        MapGenParams params = MapGenParams.builder(seed).continents(Integer.getInteger("t.continents", 1))
                .landPercent(40).islandsPercent(100).waterBodiesPercent(125).hillsPercent(14).mountainsPercent(6)
                .wetness(20).temperature(-20).bonusResourcesPercent(100).players(Integer.getInteger("t.players", 4))
                .build();
        WorldMap map = maps.create(80, 80, true, false, params);
        World world = maps.createWorld(map, seed);
        GridTopology grid = map.grid();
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
        for (int turn = 0; turn < turns; turn++) {
            for (int player = 0; player < world.playerCount(); player++) {
                boolean watched = world.playerCiv(player) != null && world.playerCiv(player).id().equals(watch);
                for (int unit = 0; watched && unit < world.unitSlots(); unit++) {
                    if (world.unitExists(unit) && world.unitOwner(unit) == player
                            && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)
                            && world.unitOrder(unit) != UnitOrder.GO_TO.ordinal()) {
                        explain(world, player, unit, reach, turn);
                    }
                }
                AiPlayer.playTurn(world, player, pathfinder, scratch, reach);
            }
            UnitRules.endTurn(world, pathfinder, scratch);
            for (; known < world.cityCount(); known++) {
                int tile = world.cityTile(known);
                System.out.printf("turn %d: %s founds %s at %d,%d%s%s%n", turn, world.playerCiv(world.cityOwner(known)).id(),
                        world.cityName(known), grid.x(tile), grid.y(tile), map.rivers().borders(tile) ? " river" : "",
                        water(world, tile));
            }
        }
        // Итог: размер каждого города и сколько в нём стоит бойцов.
        for (int player = 0; player < world.playerCount(); player++) {
            StringBuilder line = new StringBuilder(world.playerCiv(player).id()).append(':');
            for (int city = 0; city < world.cityCount(); city++) {
                if (world.cityOwner(city) != player) {
                    continue;
                }
                int guards = 0;
                for (int unit = world.firstUnitAt(world.cityTile(city)); unit != World.NONE; unit = world.nextUnit(unit)) {
                    guards += world.unitDef(unit).defense() > 0 ? 1 : 0;
                }
                line.append(' ').append(world.cityPopulation(city)).append('/').append(guards);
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

    /** Десять лучших мест для поселенца: оценка места, ходы пути, итог. */
    private static void explain(World world, int player, int unit, Reach reach, int turn) {
        GridTopology grid = world.map().grid();
        CitySites sites = new CitySites(world, player);
        int chosen = sites.best(unit, reach);
        int from = world.unitTile(unit);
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
                    CityRules.canFound(world, player, tile));
        }
    }
}
