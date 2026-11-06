// Материки карт серии: для каждого seed строит мир спеки (как PlaytestRun до первого хода) и пишет
// по материку размер (клеток суши) и список клеток "x,y" в JSON. Нужен, чтобы отнести города к материкам:
// отчёт партии материков не пишет. Запуск из корня репозитория:
// java -cp "<classpath playtest>" .../DumpMaps.java standard3 101,102,... > maps.json
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import dev.game4x.core.world.World;
import dev.game4x.playtest.BiqRules;
import dev.game4x.playtest.PlaytestRun;
import dev.game4x.playtest.PlaytestSpec;
import java.nio.file.Path;

public class DumpMaps {
    public static void main(String[] args) throws Exception {
        BiqRules biq = BiqRules.conquests();
        PlaytestSpec spec = PlaytestSpec.load(Path.of("playtest/specs/" + args[0] + ".json"));
        ObjectMapper m = new ObjectMapper();
        ObjectNode root = m.createObjectNode();
        for (String s : args[1].split(",")) {
            long seed = Long.parseLong(s.trim());
            PlaytestRun run = PlaytestRun.start(spec, seed, biq, World.NONE);
            World w = run.world();
            var grid = w.map().grid();
            ObjectNode g = root.putObject(s.trim());
            ObjectNode tiles = g.putObject("tiles");   // "x,y" -> материк
            java.util.TreeMap<Integer, Integer> sizes = new java.util.TreeMap<>();
            for (int t = 0; t < grid.tileCount(); t++) {
                int c = w.continentOf(t);
                if (c < 0) continue;
                tiles.put(grid.x(t) + "," + grid.y(t), c);
                sizes.merge(c, 1, Integer::sum);
            }
            ObjectNode sz = g.putObject("sizes");
            sizes.forEach((k, v) -> sz.put(String.valueOf(k), v));
        }
        System.out.println(m.writeValueAsString(root));
    }
}
