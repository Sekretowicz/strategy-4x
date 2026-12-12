package dev.game4x.gui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EspionageScreenTest {
    private static EspionageScreen.View view(int civs, int cities, String status) {
        List<EspionageScreen.Civ> civList = new ArrayList<>();
        for (int i = 0; i < civs; i++) {
            civList.add(new EspionageScreen.Civ(i + 1, "Civ" + i, true, false));
        }
        List<String> cityList = new ArrayList<>();
        for (int i = 0; i < cities; i++) {
            cityList.add("City" + i);
        }
        return new EspionageScreen.View(civList, 0, false, true, false,
                List.of(new EspionageScreen.Mission("Establish Embassy", true, false, "Open an embassy."),
                        new EspionageScreen.Mission("Plant Spy", false, false, "Need an agency.")),
                "Rome - Assets", "50 Gold", List.of("Spy Experience: Regular"), cityList, -1, "Operational Costs", true, -1,
                List.of("Immediately", "Carefully", "Safely"), false, false, status);
    }

    private static FrameInput click(float x, float y) {
        return new FrameInput((int) x, (int) y, true, true, false, false, false, false);
    }

    private EspionageScreen opened(int civs, int cities) {
        EspionageScreen screen = new EspionageScreen();
        screen.open();
        screen.setView(view(civs, cities, ""));
        return screen;
    }

    @Test
    void clickOnCivRowReportsItsIndex() {
        EspionageScreen screen = opened(3, 2);
        // Вторая строка списка: x = 60, y = 92 + 58 + 10 (при 1024×768 масштаб 1, смещения нет).
        assertThat(screen.update(click(60, 160), 1024, 768)).containsExactly(new UiAction.EspionageCiv(1));
    }

    @Test
    void closedMissionStillReportsClickSoControllerCanExplain() {
        EspionageScreen screen = opened(1, 1);
        // Вторая миссия: y = 161 + 32 + 5.
        assertThat(screen.update(click(410, 198), 1024, 768)).containsExactly(new UiAction.EspionageMission(1));
    }

    @Test
    void closedTypeBoxIsIgnored() {
        EspionageScreen screen = opened(1, 1);
        assertThat(screen.update(click(530, 110), 1024, 768)).isEmpty();
        assertThat(screen.update(click(410, 110), 1024, 768)).containsExactly(new UiAction.EspionageType(false));
    }

    @Test
    void exitButtonsAndEscapeClose() {
        EspionageScreen screen = opened(1, 1);
        assertThat(screen.update(click(965, 735), 1024, 768)).containsExactly(new UiAction.EspionageClose());
        assertThat(screen.update(click(1000, 735), 1024, 768)).containsExactly(new UiAction.EspionageClose());
        assertThat(screen.update(new FrameInput(0, 0, false, false, false, false, true, false), 1024, 768))
                .containsExactly(new UiAction.EspionageClose());
    }

    @Test
    void riskAndExecuteOnlyWhenOffered() {
        EspionageScreen screen = opened(1, 1);
        // Режим риска открыт (risky), «Execute» закрыта.
        assertThat(screen.update(click(735, 560), 1024, 768)).containsExactly(new UiAction.EspionageRisk(1));
        assertThat(screen.update(click(735, 645), 1024, 768)).isEmpty();
    }

    @Test
    void citiesScrollByWheelAndArrow() {
        EspionageScreen screen = opened(1, 20);
        screen.scroll(2, 800, 1024, 768);
        // Первая строка теперь City2.
        assertThat(screen.update(click(730, 110), 1024, 768)).containsExactly(new UiAction.EspionageCity(2));
        // Стрелка вверх возвращает на строку.
        screen.update(click(980, 110), 1024, 768);
        assertThat(screen.update(click(730, 110), 1024, 768)).containsExactly(new UiAction.EspionageCity(1));
    }

    @Test
    void doesNothingWhenClosed() {
        EspionageScreen screen = new EspionageScreen();
        assertThat(screen.update(click(60, 160), 1024, 768)).isEmpty();
    }
}
