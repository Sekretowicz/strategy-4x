// Держава без городов с поселенцем: есть ли на карте хоть одна клетка, где она может основать город
// (CityRules.canFound == OK), и где они — на одном материке с поселенцем или за морем. Причины отказа по всей суше.
// Сохранение снимается партией с s4x.turns=<ход> и s4x.save=on. Запуск из корня репозитория:
// java -cp "<classpath playtest>" playtest/results/standard3-v4/scripts/GhostSites.java <файл .save> <держава>
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;
import dev.game4x.playtest.BiqRules;
import dev.game4x.playtest.PlaytestRun;
import java.nio.file.Path;
import java.util.TreeMap;

public class GhostSites {
    public static void main(String[] args) throws Exception {
        PlaytestRun run = PlaytestRun.resume(Path.of(args[0]), BiqRules.conquests());
        World w = run.world();
        int player = -1;
        for (int p = 0; p < w.playerCount(); p++) {
            if (w.playerCiv(p).id().equalsIgnoreCase(args[1])) {
                player = p;
            }
        }
        var grid = w.map().grid();
        System.out.println("turn " + w.turn() + ", " + args[1] + ": cities " + w.cityCountOf(player));
        java.util.Set<Integer> home = new java.util.TreeSet<>();
        for (int u = 0; u < w.unitSlots(); u++) {
            if (w.unitExists(u) && w.unitOwner(u) == player) {
                int t = w.unitTile(u);
                System.out.println("  unit " + w.unitDef(u).id() + " at " + grid.x(t) + "," + grid.y(t)
                        + " continent " + w.continentOf(t) + " order " + w.unitOrder(u)
                        + (w.unitDef(u).tags().contains(UnitRules.TAG_FOUNDS_CITY)
                        ? " canFoundHere " + CityRules.canFound(w, player, t) : ""));
                home.add(w.continentOf(t));
            }
        }
        TreeMap<String, Integer> reasons = new TreeMap<>();
        int ok = 0, okHome = 0;
        for (int t = 0; t < grid.tileCount(); t++) {
            if (w.continentOf(t) < 0) {
                continue;
            }
            CityRules.FoundCity f = CityRules.canFound(w, player, t);
            reasons.merge(f.name(), 1, Integer::sum);
            if (f == CityRules.FoundCity.OK) {
                ok++;
                if (home.contains(w.continentOf(t))) {
                    okHome++;
                    if (okHome <= 10) {
                        System.out.println("  OK on its continent: " + grid.x(t) + "," + grid.y(t));
                    }
                } else if (ok - okHome <= 5) {
                    System.out.println("  OK overseas: " + grid.x(t) + "," + grid.y(t) + " continent " + w.continentOf(t));
                }
            }
        }
        System.out.println("land tiles by canFound: " + reasons + "; OK " + ok + " (on its continent " + okHome + ")");
    }
}
