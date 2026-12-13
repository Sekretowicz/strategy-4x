package dev.game4x.gui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class AdvisorScreenTest {
    private static FrameInput click(float x, float y) {
        return new FrameInput((int) x, (int) y, true, true, false, false, false, false);
    }

    private static DomesticPage.City city(int id) {
        return new DomesticPage.City(id, "City" + id, false, false, List.of("1.1", "0.1", "0.1", "0", "0.1", "1", "1"), 0,
                List.of(), "", "", 0, "");
    }

    private AdvisorScreen opened(int cities) {
        AdvisorScreen screen = new AdvisorScreen();
        DomesticPage page = new DomesticPage();
        List<DomesticPage.City> list = new java.util.ArrayList<>();
        for (int i = 0; i < cities; i++) {
            list.add(city(10 + i));
        }
        page.setView(new DomesticPage.View(List.of(), "", List.of(), "", "", "", 30, 0, "", true, "", true, list));
        screen.setPage(AdvisorScreen.DOMESTIC, page);
        screen.open(AdvisorScreen.DOMESTIC);
        return screen;
    }

    @Test
    void headsSwitchAdvisorAndCrossCloses() {
        AdvisorScreen screen = opened(1);
        // Третья голова: x = 6 + 10, y = 242 + 2*62 + 10 (при 1024×768 масштаб 1, смещения нет).
        assertThat(screen.update(click(16, 376), 1024, 768)).containsExactly(new UiAction.AdvisorOpen(2));
        assertThat(screen.update(click(980, 730), 1024, 768)).containsExactly(new UiAction.AdvisorClose());
    }

    @Test
    void escapeCloses() {
        AdvisorScreen screen = opened(1);
        assertThat(screen.update(new FrameInput(0, 0, false, false, false, false, true, false), 1024, 768))
                .containsExactly(new UiAction.AdvisorClose());
    }

    @Test
    void clickOnCityRowOpensItWithScroll() {
        AdvisorScreen screen = opened(12);
        assertThat(screen.update(click(200, 300), 1024, 768)).containsExactly(new UiAction.AdvisorCity(10));
        screen.scroll(2, 200, 1024, 768);
        assertThat(screen.update(click(200, 300), 1024, 768)).containsExactly(new UiAction.AdvisorCity(12));
    }

    @Test
    void sliderTrackSetsRateAndSignStepsIt() {
        AdvisorScreen screen = opened(1);
        // Дорожка науки: y = 101, середина x = 566 + 95 → 50 %.
        assertThat(screen.update(click(661, 101), 1024, 768)).containsExactly(new UiAction.AdvisorRate(true, 50));
        // «+» над дорожкой науки: x = 735 + 5, y = 112 + 6, при доле 30 % становится 40 %.
        assertThat(screen.update(click(740, 118), 1024, 768)).containsExactly(new UiAction.AdvisorRate(true, 40));
    }

    @Test
    void governmentLineStartsRevolution() {
        AdvisorScreen screen = opened(1);
        assertThat(screen.update(click(600, 195), 1024, 768)).containsExactly(new UiAction.AdvisorGovernment());
    }

    @Test
    void closedScreenDoesNothing() {
        assertThat(new AdvisorScreen().update(click(16, 376), 1024, 768)).isEmpty();
    }
}
