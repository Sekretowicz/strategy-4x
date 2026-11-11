// Поселенец ради вливания: какие места под город видит планировщик производства у городов державы
// (CitySites.anyNear в радиусе ProductionPlanner.Weights.settleRadius) и дойдёт ли до них поселенец из города.
// Сохранение снимается партией с s4x.turns=<ход> и s4x.save=on. Запуск из корня репозитория:
// java -cp "<classpath playtest>" playtest/results/standard3-war/scripts/SettleCheck.java <файл .save> <держава>
import dev.game4x.core.ai.CitySites;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;
import dev.game4x.playtest.BiqRules;
import dev.game4x.playtest.PlaytestRun;
import java.nio.file.Path;
import java.util.TreeMap;

public class SettleCheck {
    public static void main(String[] args) throws Exception {
        PlaytestRun run = PlaytestRun.resume(Path.of(args[0]), BiqRules.conquests());
        World w = run.world();
        int player = -1;
        for (int p = 0; p < w.playerCount(); p++) {
            if (w.playerCiv(p).id().equalsIgnoreCase(args[1])) {
                player = p;
            }
        }
        Class<?> weights = Class.forName("dev.game4x.core.ai.ProductionPlanner$Weights");
        var field = weights.getDeclaredField("DEFAULT");
        field.setAccessible(true);
        Object def = field.get(null);
        var radiusMethod = weights.getDeclaredMethod("settleRadius");
        radiusMethod.setAccessible(true);
        int radius = (int) radiusMethod.invoke(def);
        int settlerType = -1;
        for (int t = 0; t < w.unitTypes().size(); t++) {
            if (w.unitTypes().get(t).id().equals("settler")) {
                settlerType = t;
            }
        }
        var grid = w.map().grid();
        CitySites sites = new CitySites(w, player);
        Pathfinder pathfinder = new Pathfinder(grid);
        Pathfinder.Scratch scratch = new Pathfinder.Scratch(grid);
        System.out.println("turn " + w.turn() + ", " + args[1] + ": cities " + w.cityCountOf(player) + ", radius " + radius);
        TreeMap<String, Integer> verdict = new TreeMap<>();
        int[] around = new int[(2 * radius + 1) * (2 * radius + 1)];
        for (int city = 0; city < w.cityCount(); city++) {
            if (w.cityOwner(city) != player) {
                continue;
            }
            int home = w.cityTile(city);
            boolean near = sites.anyNear(home, radius);
            int reachable = 0, seen = 0;
            StringBuilder why = new StringBuilder();
            int count = grid.area(home, radius, around);
            int probe = w.addUnit(settlerType, player, home);
            for (int i = 0; i < count; i++) {
                int tile = around[i];
                int score = sites.score(tile);
                if (score == Integer.MIN_VALUE || score < 0 && !near) {
                    continue;
                }
                if (!nearScore(sites, tile)) {
                    continue;
                }
                seen++;
                boolean path = UnitRules.path(w, probe, tile, pathfinder, scratch).length > 0;
                CityRules.FoundCity found = CityRules.canFound(w, player, tile);
                reachable += path && found == CityRules.FoundCity.OK ? 1 : 0;
                if (why.length() < 300) {
                    why.append(" ").append(grid.x(tile)).append(",").append(grid.y(tile)).append(" c")
                            .append(w.continentOf(tile)).append(path ? " path" : " NO-PATH").append(" ").append(found);
                }
            }
            w.removeUnit(probe);
            String key = near ? (reachable > 0 ? "anyNear, reachable" : "anyNear, NONE reachable") : "no site";
            verdict.merge(key, 1, Integer::sum);
            if (near && reachable == 0) {
                System.out.println("  " + w.cityName(city) + " at " + grid.x(home) + "," + grid.y(home) + " c"
                        + w.continentOf(home) + " producing " + w.cityBuild(city) + ": sites " + seen + why);
            }
        }
        System.out.println(verdict);
    }

    /** Место, которое засчитывает anyNear: оценка не ниже порога (тот же вопрос, что в anyNear, по одной клетке). */
    private static boolean nearScore(CitySites sites, int tile) {
        return sites.anyNear(tile, 0);
    }
}
