package dev.game4x.desktop;

import dev.game4x.civ3render.CitizenHeads;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.gui.AdvisorScreen;
import dev.game4x.gui.CulturePage;
import dev.game4x.gui.DomesticPage;
import dev.game4x.gui.FrameInput;
import dev.game4x.gui.Render;
import dev.game4x.gui.UiAction;
import dev.game4x.rendercommon.UnitNames;

import java.util.ArrayList;
import java.util.List;

/**
 * Что говорят и показывают советники: числа, подписи и реплики из снимка мира для страниц {@code gui.AdvisorScreen}.
 * Раскладку и ввод ведёт общий слой {@code gui}; решения игрока (город, революция, ползунки) исполняет оболочка по
 * действиям, которые возвращает {@link #update}.
 */
final class AdvisorDialog {
    private static final int HAPPY = 0;
    private static final int SAD = 2;
    private static final int SURPRISED = 3;
    private static final int ERAS = 4;

    private final AdvisorScreen screen = new AdvisorScreen();
    private final DomesticPage domestic = new DomesticPage();
    private final CulturePage culture = new CulturePage();

    AdvisorDialog() {
        screen.setPage(AdvisorScreen.DOMESTIC, domestic);
        screen.setPage(AdvisorScreen.CULTURE, culture);
    }

    boolean isOpen() {
        return screen.isOpen();
    }

    int kind() {
        return screen.kind();
    }

    void open(int advisor) {
        screen.open(advisor);
    }

    void close() {
        screen.close();
    }

    void scroll(int amount, int mouseX, int screenWidth, int screenHeight) {
        screen.scroll(amount, mouseX, screenWidth, screenHeight);
    }

    private void refresh(MapSnapshot map, int player) {
        int era = Math.min(ERAS - 1, map.playerEra(player));
        int mood = HAPPY;
        String remark = "";
        if (screen.kind() == AdvisorScreen.DOMESTIC) {
            domestic.setView(domesticView(map, player));
            int cities = 0;
            int starving = 0;
            for (int city = 0; city < map.cityCount(); city++) {
                if (map.cityOwner(city) == player) {
                    cities++;
                    starving += map.cityFoodSurplus(city) < 0 ? 1 : 0;
                }
            }
            mood = cities == 0 || starving > 0 ? SAD : HAPPY;
            remark = cities == 0 ? "We have no cities yet. Let us found one."
                    : starving > 0 ? starving + (starving == 1 ? " of our cities is" : " of our cities are") + " starving!"
                    : "Our cities are doing well.";
        }
        if (screen.kind() == AdvisorScreen.CULTURE) {
            culture.setView(cultureView(map, player));
            int gain = 0;
            int total = 0;
            for (int city = 0; city < map.cityCount(); city++) {
                if (map.cityOwner(city) == player) {
                    gain += map.cityCultureGain(city);
                    total += map.cityCulture(city);
                }
            }
            remark = gain > 0 ? "Our culture grows by " + gain + " every turn."
                    : total == 0 ? "Our people have no culture to boast of yet. Build temples and libraries!"
                    : "Our culture is known, but nothing adds to it: we have no temples or libraries.";
        }
        screen.setFace(new AdvisorScreen.Face(mood, era, remark));
    }

    private static String turns(int turns) {
        return turns < 0 ? "(never)" : "(" + turns + (turns == 1 ? " turn)" : " turns)");
    }

    private DomesticPage.View domesticView(MapSnapshot map, int player) {
        int income = map.playerIncome(player) + map.playerScience(player);
        int luxury = map.playerLuxury(player);
        // Как в оригинале: доход — вся торговля городов, наука — первая из трат.
        List<String> sources = List.of("From cities: +" + income, "From taxmen: +0", "From other civs: +0",
                "From interest: +0");
        List<String> costs = List.of("-" + map.playerScience(player) + ": Science", "-" + luxury + ": Entertainment",
                "-0: Corruption", "-0: Maintenance", "-0: Unit costs", "-0: To other civs");
        int research = map.playerResearch(player);
        // Под ползунком науки — изучаемая технология и срок при нынешней доле.
        String researchText = research == MapSnapshot.NONE ? "No research"
                : map.techs().get(research).name() + " " + turns(map.playerResearchTurns(player));
        int government = map.playerGovernment(player);
        int anarchy = map.playerAnarchy(player);
        String governmentText = government == MapSnapshot.NONE ? "none in these rules"
                : map.governments().get(government).name() + (anarchy > 0 ? " (" + anarchy + " more turns)" : "");
        List<DomesticPage.City> cities = new ArrayList<>();
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) != player) {
                continue;
            }
            int surplus = map.cityFoodSurplus(city);
            // Потерь щитов и коррупции в игре нет: первые числа этих пар — нули.
            List<String> values = List.of((map.cityFood(city) - surplus) + "." + Math.max(0, surplus),
                    "0." + map.cityShields(city), "0." + map.cityCommerce(city), Integer.toString(map.cityMaintenance(city)),
                    map.cityHappy(city) + "." + map.cityContent(city), Integer.toString(map.cityScience(city)),
                    Integer.toString(map.cityTaxes(city)));
            List<DomesticPage.Citizen> citizens = new ArrayList<>();
            for (int citizen = 0; citizen < map.cityPopulation(city); citizen++) {
                citizens.add(new DomesticPage.Citizen(map.citizenNation(city, citizen),
                        CitizenHeads.mood(map, city, citizen), CitizenHeads.gapsBefore(map, city, citizen)));
            }
            int build = map.cityBuild(city);
            int turns = map.cityBuildTurns(city);
            String title = "";
            String unit = "";
            if (map.cityConstruction(city) != MapSnapshot.NONE) {
                title = map.buildings().get(map.cityConstruction(city)).name();
            } else if (build != MapSnapshot.NONE) {
                unit = map.unitTypes().get(build).id();
                title = UnitNames.display(unit);
            }
            cities.add(new DomesticPage.City(city, map.cityName(city), map.cityDisorder(city), surplus < 0, values,
                    map.playerEra(player), citizens, title, unit, player, turns(turns)));
        }
        return new DomesticPage.View(sources, "Income: " + income, costs,
                "Expenses: " + (map.playerScience(player) + luxury), "Treasury: " + map.playerGold(player) + " Gold",
                "Net Gain:+" + map.playerIncome(player), map.playerScienceRate(player), map.playerLuxuryRate(player),
                researchText, research == MapSnapshot.NONE, governmentText, government == MapSnapshot.NONE, cities);
    }

    /** Сколько культуры за ход дают городу его чудеса, великие и малые. */
    private static int wonderCulture(MapSnapshot map, int city) {
        int sum = 0;
        for (int building = 0; building < map.buildings().size(); building++) {
            var def = map.buildings().get(building);
            if (def.kind() != BuildingDef.Kind.IMPROVEMENT && map.cityHasBuilding(city, building)) {
                sum += def.culture();
            }
        }
        return sum;
    }

    private CulturePage.View cultureView(MapSnapshot map, int player) {
        List<CulturePage.City> cities = new ArrayList<>();
        int total = 0;
        for (int city = 0; city < map.cityCount(); city++) {
            if (map.cityOwner(city) != player) {
                continue;
            }
            total += map.cityCulture(city);
            List<CulturePage.Building> buildings = new ArrayList<>();
            for (int building = 0; building < map.buildings().size(); building++) {
                if (map.cityHasBuilding(city, building)) {
                    var def = map.buildings().get(building);
                    buildings.add(new CulturePage.Building(def.name(), def.culture() > 0 ? "+" + def.culture() : "",
                            def.kind() != BuildingDef.Kind.IMPROVEMENT));
                }
            }
            int wonders = wonderCulture(map, city);
            cities.add(new CulturePage.City(city, map.cityName(city), map.cityCulture(city),
                    map.cityBorderLevel(city) + 1, map.cityCultureGain(city), map.cityCultureGain(city) - wonders,
                    wonders, buildings));
        }
        // Летосчисления в игре нет: вместо даты — номер хода.
        return new CulturePage.View(String.valueOf(total), "Current Date: Turn " + map.turn(), cities);
    }

    List<UiAction> update(FrameInput input, int screenWidth, int screenHeight, MapSnapshot map, int player) {
        if (!screen.isOpen()) {
            return List.of();
        }
        refresh(map, player);
        return screen.update(input, screenWidth, screenHeight);
    }

    void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown, MapSnapshot map, int player) {
        if (!screen.isOpen()) {
            return;
        }
        refresh(map, player);
        screen.paint(render, screenWidth, screenHeight, mouseX, mouseYDown);
    }
}
