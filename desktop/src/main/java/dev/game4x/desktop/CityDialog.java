package dev.game4x.desktop;

import dev.game4x.core.view.MapSnapshot;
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
    private final CityScreen screen = new CityScreen();

    CityScreen screen() {
        return screen;
    }

    private static int siblings(MapSnapshot map, int city) {
        int count = 0;
        for (int other = 0; other < map.cityCount(); other++) {
            count += map.cityOwner(other) == map.cityOwner(city) ? 1 : 0;
        }
        return count;
    }

    private static String turns(int count) {
        return count == 1 ? "1 turn" : count + " turns";
    }

    /** Плашка городов владельца: шапка о державе и карточка на каждый город. */
    private CityScreen.Plaque plaque(MapSnapshot map, int city) {
        int owner = map.cityOwner(city);
        int count = siblings(map, city);
        int culture = 0;
        int cultureGain = 0;
        List<CityScreen.Card> cards = new ArrayList<>();
        for (int other = 0; other < map.cityCount(); other++) {
            if (map.cityOwner(other) != owner) {
                continue;
            }
            culture += map.cityCulture(other);
            cultureGain += map.cityCultureGain(other);
            int surplus = map.cityFoodSurplus(other);
            // Потерь щитов и коррупции в игре нет: вторые числа этих пар — нули.
            List<String> values = List.of((map.cityFood(other) - surplus) + "." + Math.max(0, surplus),
                    map.cityShields(other) + ".0", Integer.toString(map.cityScience(other)), map.cityCommerce(other) + ".0");
            int construction = map.cityConstruction(other);
            int build = map.cityBuild(other);
            String title = "";
            String unit = "";
            String building = "";
            if (construction != MapSnapshot.NONE) {
                building = map.buildings().get(construction).id();
                title = map.buildings().get(construction).name();
            } else if (build != MapSnapshot.NONE) {
                unit = map.unitTypes().get(build).id();
                title = UnitNames.display(unit);
            }
            int turns = map.cityBuildTurns(other);
            cards.add(new CityScreen.Card(other, map.cityName(other), "size " + map.cityPopulation(other), values,
                    surplus < 0, title, turns < 0 ? "never" : turns(turns), unit, building, owner, map.playerEra(owner)));
        }
        int income = map.playerIncome(owner);
        int research = map.playerResearch(owner);
        int researchTurns = map.playerResearchTurns(owner);
        return new CityScreen.Plaque(map.playerName(owner).toUpperCase(java.util.Locale.ROOT) + ":  " + count
                + (count == 1 ? " city" : " cities"),
                map.playerGold(owner) + " gold  (" + (income < 0 ? "" : "+") + income + " per turn)",
                "Culture " + culture + "  (+" + cultureGain + " per turn)",
                research == MapSnapshot.NONE ? "No research" : map.techs().get(research).name()
                        + (researchTurns < 0 ? "  (never)" : "  (" + turns(researchTurns) + ")"), cards, city);
    }

    private void refresh(MapSnapshot map, int city) {
        int owner = map.cityOwner(city);
        int founder = map.cityFounder(city);
        int population = map.cityPopulation(city);
        int government = map.playerGovernment(owner);
        // Календаря в игре нет — вместо дат номера ходов; основатель назван, только если город с тех пор сменил владельца.
        screen.setView(new CityScreen.View(map.cityName(city),
                "Founded: Turn " + map.cityFoundedTurn(city)
                        + (founder != owner && founder < map.playerCount() ? " by " + map.playerName(founder) : ""),
                String.format(Locale.ROOT, "%,d GOLD", map.playerGold(owner)),
                String.format(Locale.ROOT, "POP %,d", CityScreen.population(population)),
                government != MapSnapshot.NONE && government < map.governments().size()
                        ? map.governments().get(government).name().toUpperCase(Locale.ROOT) : "",
                "TURN " + map.turn(), siblings(map, city) > 1, plaque(map, city)));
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
