package dev.game4x.desktop;

import dev.game4x.core.view.MapSnapshot;
import dev.game4x.civ3render.CitizenHeads;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.gui.CityScreen;
import dev.game4x.rendercommon.UnitNames;
import java.util.ArrayList;
import java.util.List;
import dev.game4x.gui.Render;

import java.util.Locale;

/**
 * Что показывает экран города: подписи и числа из снимка мира для {@code gui.CityScreen}. Раскладку и ввод ведёт общий слой
 * {@code gui}; решения игрока (закрыть, перейти к другому городу, производство) исполняет оболочка по его действиям.
 */
final class CityDialog {
    private static final String[] HINTS = {"Happy citizen", "Content citizen", "Unhappy citizen", "Entertainer",
            "Resisting citizen"};
    private static final int BOX_ROWS = 10;
    private final CityScreen screen = new CityScreen();
    private java.util.Map<String, Integer> resourceIcons = java.util.Map.of();

    void setResourceIcons(java.util.Map<String, Integer> icons) {
        resourceIcons = icons;
    }

    /** Открыт ли список производства: подсвечивает кнопку производства. */
    void setProductionOpen(boolean open) {
        screen.setProductionOpen(open);
    }

    /** Закрывает список, когда экран закрыт или сменился город. */
    void closeChooser() {
        screen.closeChooser();
    }

    CityScreen screen() {
        return screen;
    }

    /** Соседний по номеру город того же владельца, по кругу: {@code step} — 1 вперёд или -1 назад. */
    static int neighborCity(MapSnapshot map, int city, int step) {
        int owner = map.cities().cityOwner(city);
        int count = map.cities().cityCount();
        for (int i = 1; i < count; i++) {
            int other = ((city + step * i) % count + count) % count;
            if (map.cities().cityOwner(other) == owner) {
                return other;
            }
        }
        return city;
    }

    private static int siblings(MapSnapshot map, int city) {
        int count = 0;
        for (int other = 0; other < map.cities().cityCount(); other++) {
            count += map.cities().cityOwner(other) == map.cities().cityOwner(city) ? 1 : 0;
        }
        return count;
    }

    private static String turns(int count) {
        return count == 1 ? "1 turn" : count + " turns";
    }

    /** Плашка городов владельца: шапка о державе и карточка на каждый город. */
    private CityScreen.Plaque plaque(MapSnapshot map, int city) {
        int owner = map.cities().cityOwner(city);
        int count = siblings(map, city);
        int culture = 0;
        int cultureGain = 0;
        List<CityScreen.Card> cards = new ArrayList<>();
        for (int other = 0; other < map.cities().cityCount(); other++) {
            if (map.cities().cityOwner(other) != owner) {
                continue;
            }
            culture += map.cities().cityCulture(other);
            cultureGain += map.cities().cityCultureGain(other);
            int surplus = map.cities().cityFoodSurplus(other);
            // Потерь щитов и коррупции в игре нет: вторые числа этих пар — нули.
            List<String> values = List.of((map.cities().cityFood(other) - surplus) + "." + Math.max(0, surplus),
                    map.cities().cityShields(other) + ".0", Integer.toString(map.cities().cityScience(other)), map.cities().cityCommerce(other) + ".0");
            int construction = map.cities().cityConstruction(other);
            int build = map.cities().cityBuild(other);
            String title = "";
            String unit = "";
            String building = "";
            if (construction != MapSnapshot.NONE) {
                building = map.cities().buildings().get(construction).id();
                title = map.cities().buildings().get(construction).name();
            } else if (build != MapSnapshot.NONE) {
                unit = map.units().unitTypes().get(build).id();
                title = UnitNames.display(unit);
            }
            int turns = map.cities().cityBuildTurns(other);
            cards.add(new CityScreen.Card(other, map.cities().cityName(other), "size " + map.cities().cityPopulation(other), values,
                    surplus < 0, title, turns < 0 ? "never" : turns(turns), unit, building, owner, map.players().playerEra(owner)));
        }
        int income = map.players().playerIncome(owner);
        int research = map.players().playerResearch(owner);
        int researchTurns = map.players().playerResearchTurns(owner);
        return new CityScreen.Plaque(map.players().playerName(owner).toUpperCase(java.util.Locale.ROOT) + ":  " + count
                + (count == 1 ? " city" : " cities"),
                map.players().playerGold(owner) + " gold  (" + (income < 0 ? "" : "+") + income + " per turn)",
                "Culture " + culture + "  (+" + cultureGain + " per turn)",
                research == MapSnapshot.NONE ? "No research" : map.players().techs().get(research).name()
                        + (researchTurns < 0 ? "  (never)" : "  (" + turns(researchTurns) + ")"), cards, city);
    }

    /** Строки списка «что строить» для города, чьё производство выбирают: юниты, за ними постройки. */
    private List<CityScreen.ChooserEntry> chooser(MapSnapshot map) {
        int city = screen.chooserCity();
        List<CityScreen.ChooserEntry> list = new ArrayList<>();
        if (city < 0 || city >= map.cities().cityCount()) {
            return list;
        }
        int units = map.units().unitTypes().size();
        int construction = map.cities().cityConstruction(city);
        int current = construction == MapSnapshot.NONE ? map.cities().cityBuild(city) : units + construction;
        for (int item = 0; item < units + map.cities().buildings().size(); item++) {
            boolean offered = item < units ? map.cities().cityCanBuild(city, item) : map.cities().cityCanConstruct(city, item - units);
            if (!offered) {
                continue;
            }
            if (item >= units) {
                var def = map.cities().buildings().get(item - units);
                int turns = map.cities().cityConstructionTurns(city, item - units);
                list.add(new CityScreen.ChooserEntry(item, "", def.id(), def.name(), "", turns < 0 ? "-" : turns(turns),
                        item == current, false));
            } else {
                var def = map.units().unitTypes().get(item);
                int left = map.cities().cityBuildTurns(city, item);
                list.add(new CityScreen.ChooserEntry(item, def.id(), "", UnitNames.display(def.id()),
                        def.attack() + "." + def.defense() + "." + def.moves(), left < 0 ? "-" : turns(left), item == current,
                        true));
            }
        }
        return list;
    }

    private CityScreen.Body body(MapSnapshot map, int city) {
        int owner = map.cities().cityOwner(city);
        int population = map.cities().cityPopulation(city);
        int food = map.cities().cityFood(city);
        int surplus = map.cities().cityFoodSurplus(city);
        int foodStock = map.cities().cityFoodStock(city);
        int foodBox = map.cities().cityGrowthFood(city);
        int shields = map.cities().cityShields(city);
        int commerce = map.cities().cityCommerce(city);
        int build = map.cities().cityBuild(city);
        int construction = map.cities().cityConstruction(city);
        int cost = Math.max(0, map.cities().cityBuildCost(city));
        int culture = map.cities().cityCulture(city);
        int nextBorder = map.cities().cityNextBorderCulture(city);
        int cultureGain = map.cities().cityCultureGain(city);
        List<CityScreen.Strategic> strategic = new ArrayList<>();
        for (int resource = 0; resource < map.resourceTypes().size() && strategic.size() < 9; resource++) {
            if (map.resourceTypes().get(resource).kind() == ResourceDef.Kind.STRATEGIC && map.cities().cityHasResource(city, resource)) {
                Integer icon = resourceIcons.get(map.resourceTypes().get(resource).id());
                strategic.add(new CityScreen.Strategic(icon == null ? -1 : icon, map.resourceTypes().get(resource).name(),
                        map.cities().cityResourceCount(city, resource)));
            }
        }
        List<CityScreen.Citizen> citizens = new ArrayList<>();
        for (int citizen = 0; citizen < population; citizen++) {
            citizens.add(new CityScreen.Citizen(map.cities().citizenNation(city, citizen), CitizenHeads.mood(map, city, citizen),
                    CitizenHeads.gapsBefore(map, city, citizen)));
        }
        List<CityScreen.Improvement> improvements = new ArrayList<>();
        for (int building = 0; building < map.cities().buildings().size(); building++) {
            if (map.cities().cityHasBuilding(city, building)) {
                var def = map.cities().buildings().get(building);
                improvements.add(new CityScreen.Improvement(def.id(), def.name(), def.maintenance(), def.culture(), def.happy()));
            }
        }
        int luxuryFaces = map.cities().cityLuxuryFaces(city);
        int kinds = 0;
        for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
            kinds += map.resourceTypes().get(resource).kind() == ResourceDef.Kind.LUXURY && map.cities().cityHasResource(city, resource) ? 1 : 0;
        }
        boolean market = luxuryFaces > kinds;
        List<CityScreen.Luxury> luxuries = new ArrayList<>();
        int cell = 0;
        for (int resource = 0; resource < map.resourceTypes().size(); resource++) {
            if (map.resourceTypes().get(resource).kind() != ResourceDef.Kind.LUXURY) {
                continue;
            }
            int at = cell++;
            if (map.cities().cityHasResource(city, resource)) {
                // С рынком каждая следующая пара видов даёт на лицо больше.
                luxuries.add(new CityScreen.Luxury(at, map.resourceTypes().get(resource).name(),
                        map.cities().cityResourceCount(city, resource), market ? luxuries.size() / 2 + 1 : 1));
            }
        }
        CityScreen.Product product;
        int left = map.cities().cityBuildTurns(city);
        if (construction != MapSnapshot.NONE) {
            product = new CityScreen.Product(2, map.cities().buildings().get(construction).id(), map.cities().buildings().get(construction).name(),
                    left < 0 ? "No shields" : "Complete in " + turns(left), map.cities().cityShieldStock(city), cost);
        } else if (build == MapSnapshot.NONE) {
            product = new CityScreen.Product(0, "", "", "Nothing to build", 0, 0);
        } else {
            String id = map.units().unitTypes().get(build).id();
            boolean waits = left == 1 && map.units().unitTypes().get(build).populationCost() >= population;
            product = new CityScreen.Product(1, id, UnitNames.display(id),
                    left < 0 ? "No shields" : waits ? "Needs citizens" : "Complete in " + turns(left),
                    map.cities().cityShieldStock(city), cost);
        }
        List<CityScreen.Soldier> garrison = new ArrayList<>();
        for (int unit = map.units().firstUnitAt(map.cities().cityTile(city)); unit != MapSnapshot.NONE && garrison.size() < 13;
                unit = map.units().nextUnit(unit)) {
            int moves = map.units().unitMoves(unit);
            int led = moves <= 0 ? 2 : moves < map.units().unitDef(unit).moves() * map.units().moveScale() ? 1 : 0;
            garrison.add(new CityScreen.Soldier(map.units().unitDef(unit).id(), map.units().unitHitPoints(unit), map.units().unitMaxHitPoints(unit), led));
        }
        int science = map.cities().cityScience(city);
        int taxes = map.cities().cityTaxes(city);
        int rate = map.players().playerScienceRate(owner);
        int luxuryRate = map.players().playerLuxuryRate(owner);
        int luxury = map.cities().cityLuxury(city);
        String growth = surplus > 0 ? "Growth in " + turns((foodBox - foodStock + surplus - 1) / surplus)
                : surplus < 0 ? "Starvation!" : "No growth";
        String mood = map.cities().cityDisorder(city) ? "CIVIL DISORDER" : map.cities().cityCelebrating(city) ? "WE LOVE THE KING DAY" : "";
        return new CityScreen.Body(strategic, cultureGain + " per turn",
                nextBorder > 0 && cultureGain > 0 ? "Expand in " + turns((nextBorder - culture + cultureGain - 1) / cultureGain) : "",
                nextBorder > 0 ? Math.min(1f, culture / (float) nextBorder) : -1,
                "Total: " + culture + (nextBorder > 0 ? "/" + nextBorder : ""), owner, map.players().playerEra(owner), citizens, mood,
                improvements, luxuries, market, "PRODUCTION   " + shields + " per turn", shields, product,
                "FOOD   " + food + " per turn", Math.min(food, food - surplus), surplus, growth, surplus < 0, foodStock, foodBox,
                "COMMERCE   " + commerce + " per turn", taxes, science, luxury,
                taxes + " (" + (100 - rate - luxuryRate) + "%)", science + " (" + rate + "%)", luxury + " (" + luxuryRate + "%)",
                garrison);
    }

    private void refresh(MapSnapshot map, int city) {
        screen.setProductionOpen(screen.chooserOpen() && screen.chooserCity() == city);
        int owner = map.cities().cityOwner(city);
        int founder = map.cities().cityFounder(city);
        int population = map.cities().cityPopulation(city);
        int government = map.players().playerGovernment(owner);
        // Календаря в игре нет — вместо дат номера ходов; основатель назван, только если город с тех пор сменил владельца.
        screen.setView(new CityScreen.View(map.cities().cityName(city),
                "Founded: Turn " + map.cities().cityFoundedTurn(city)
                        + (founder != owner && founder < map.playerCount() ? " by " + map.players().playerName(founder) : ""),
                String.format(Locale.ROOT, "%,d GOLD", map.players().playerGold(owner)),
                String.format(Locale.ROOT, "POP %,d", CityScreen.population(population)),
                government != MapSnapshot.NONE && government < map.players().governments().size()
                        ? map.players().governments().get(government).name().toUpperCase(Locale.ROOT) : "",
                "TURN " + map.turn(), siblings(map, city) > 1, plaque(map, city), body(map, city),
                chooser(map), map.cities().cityOwner(city), map.players().playerEra(map.cities().cityOwner(city))));
        screen.setCitizenHint(citizen -> HINTS[Math.max(0, Math.min(HINTS.length - 1, citizen.mood() == CitizenHeads.HAPPY ? 0
                : citizen.mood() == CitizenHeads.CONTENT ? 1 : citizen.mood() == CitizenHeads.UNHAPPY ? 2
                : citizen.mood() == CitizenHeads.ENTERTAINER ? 3 : 4))] + " (" + map.players().playerName(citizen.nation()) + ")");
        screen.open();
    }

    java.util.List<dev.game4x.gui.UiAction> update(dev.game4x.gui.FrameInput input, int screenWidth, int screenHeight,
                                                   MapSnapshot map, int city) {
        refresh(map, city);
        return screen.update(input, screenWidth, screenHeight);
    }

    void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown, MapSnapshot map, int city) {
        refresh(map, city);
        screen.paint(render, screenWidth, screenHeight, mouseX, mouseYDown);
    }
}
