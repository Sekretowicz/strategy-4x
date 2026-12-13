package dev.game4x.desktop;

import dev.game4x.core.view.MapSnapshot;
import dev.game4x.gui.CityScreen;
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
                "TURN " + map.turn(), siblings(map, city) > 1));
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
