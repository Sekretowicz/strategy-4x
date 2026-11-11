// Выгрузка правил biq/conquests.biq в JSON для разбора серии (юниты, технологии, постройки, цивилизации, победа).
// Запуск из корня репозитория: java -cp "<classpath модуля playtest>" playtest/results/standard3-101-200/scripts/DumpRules.java > rules.json
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.game4x.core.data.*;
import dev.game4x.playtest.BiqRules;

public class DumpRules {
    public static void main(String[] args) throws Exception {
        BiqRules biq = BiqRules.conquests();
        ObjectMapper m = new ObjectMapper();
        ObjectNode root = m.createObjectNode();
        ArrayNode units = root.putArray("units");
        for (UnitDef u : biq.units()) {
            ObjectNode n = units.addObject();
            n.put("id", u.id()); n.put("cost", u.cost()); n.put("attack", u.attack()); n.put("defense", u.defense());
            n.put("moves", u.moves()); n.put("requiresTech", u.requiresTech()); n.put("range", u.range());
            n.put("capacity", u.capacity()); n.put("bombard", u.bombard());
            n.set("tags", m.valueToTree(new java.util.TreeSet<>(u.tags())));
            n.set("civs", m.valueToTree(u.civs() == null ? null : new java.util.TreeSet<>(u.civs())));
            n.set("upgradesTo", m.valueToTree(u.upgradesTo()));
            n.set("requiresResources", m.valueToTree(u.requiresResources()));
        }
        ArrayNode techs = root.putArray("techs");
        for (TechDef t : biq.techs()) {
            ObjectNode n = techs.addObject();
            n.put("id", t.id()); n.put("era", t.era()); n.put("cost", t.cost()); n.put("optional", t.optional());
            n.set("requires", m.valueToTree(t.requires()));
        }
        ArrayNode buildings = root.putArray("buildings");
        for (BuildingDef b : biq.buildings()) {
            ObjectNode n = buildings.addObject();
            n.put("id", b.id()); n.put("kind", b.kind().name()); n.put("cost", b.cost());
            n.put("requiresTech", b.requiresTech());
            n.set("tags", m.valueToTree(new java.util.TreeSet<>(b.tags())));
        }
        ArrayNode civs = root.putArray("civs");
        for (CivDef c : biq.playableCivs()) {
            ObjectNode n = civs.addObject();
            n.put("id", c.id()); n.set("traits", m.valueToTree(new java.util.TreeSet<>(c.traits())));
        }
        ArrayNode govs = root.putArray("governments");
        for (GovernmentDef gd : biq.rules().governments()) {
            ObjectNode n = govs.addObject();
            n.put("id", gd.id()); n.put("requiresTech", gd.requiresTech()); n.put("start", gd.start());
            n.put("transition", gd.transition());
        }
        root.set("victory", m.valueToTree(biq.rules().victory()));
        ArrayNode modes = root.putArray("victoryModes");
        for (VictoryParams.Mode mode : VictoryParams.Mode.values()) {
            if ((biq.rules().victory().modes() & mode.bit()) != 0) modes.add(mode.name());
        }
        System.out.println(m.writerWithDefaultPrettyPrinter().writeValueAsString(root));
    }
}
