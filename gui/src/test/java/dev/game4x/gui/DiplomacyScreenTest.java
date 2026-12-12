package dev.game4x.gui;

import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Раскладка и ввод переговоров; числа — в точках фона 1024×768 (при экране 1024×768 масштаб 1, начало в углу). */
class DiplomacyScreenTest {

    private static final int ME = 1;
    private static final int OTHER = 2;
    private static final long TECH_A = DealRules.item(Kind.TECH, OTHER, 3, 0);
    private static final long TECH_B = DealRules.item(Kind.TECH, OTHER, 4, 0);
    private static final long MY_TECH = DealRules.item(Kind.TECH, ME, 5, 0);
    private static final long GOLD = DealRules.item(Kind.GOLD, OTHER, DealRules.NO_ARG, 80);

    private static DiplomacyScreen.View view(int answers, List<DiplomacyScreen.ActiveRow> active) {
        List<DiplomacyScreen.Answer> list = IntStream.range(0, answers)
                .mapToObj(i -> new DiplomacyScreen.Answer(10 + i, "answer " + i)).toList();
        String[][] headings = new String[2][DiplomacyScreen.SECTIONS];
        for (int side = 0; side < 2; side++) {
            for (int section = 0; section < DiplomacyScreen.SECTIONS; section++) {
                headings[side][section] = "heading " + section;
            }
        }
        return new DiplomacyScreen.View("China (Polite)", "Greetings.", "advice", "Mao", "China",
                new float[] {1, 0, 0}, 2, OTHER, "note", list, active, headings);
    }

    private static DiplomacyScreen screen(DiplomacyScreen.Mode mode, int answers) {
        DiplomacyScreen screen = new DiplomacyScreen();
        screen.open(ME, OTHER);
        screen.setMode(mode);
        screen.setView(view(answers, List.of()));
        screen.setTableLabel(item -> "item " + DealRules.arg(item));
        screen.setOffers(0, List.of(new DiplomacyScreen.Offer(TECH_A, 8, "Bronze"), new DiplomacyScreen.Offer(TECH_B, 8, "Iron"),
                new DiplomacyScreen.Offer(GOLD, 7, "Lump Sum")));
        screen.setOffers(1, List.of(new DiplomacyScreen.Offer(MY_TECH, 8, "Pottery")));
        return screen;
    }

    private static FrameInput click(int x, int y) {
        return new FrameInput(x, y, true, true, false, false, false, false);
    }

    private static List<UiAction> clickAt(DiplomacyScreen screen, int x, int y) {
        return screen.update(click(x, y), 1024, 768);
    }

    @Test
    void answersStickToTheBottomOfTheTalkWindowAndAreClickable() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TALK, 3);

        // top = 566 − 12 − 3·17 = 503
        assertThat(clickAt(screen, 300, 505)).containsExactly(new UiAction.DialogAnswer(10));
        assertThat(clickAt(screen, 300, 503 + 17 * 2 + 3)).containsExactly(new UiAction.DialogAnswer(12));
        assertThat(clickAt(screen, 296, 505)).as("left of the window").isEmpty();
        assertThat(clickAt(screen, 300, 502)).as("above the answers").isEmpty();
        assertThat(clickAt(screen, 300, 503 + 51)).as("below the last answer").isEmpty();
    }

    @Test
    void talkModeIgnoresEverythingExceptAnswers() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TALK, 1);

        assertThat(clickAt(screen, 480, 725)).as("the New link").isEmpty();
        assertThat(screen.mode()).isEqualTo(DiplomacyScreen.Mode.TALK);
    }

    @Test
    void answersSitHigherOnTheTable() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 2);

        // top = 702 − 12 − 2·17 = 656
        assertThat(clickAt(screen, 300, 658)).containsExactly(new UiAction.DialogAnswer(10));
        assertThat(clickAt(screen, 300, 656 + 17 + 2)).containsExactly(new UiAction.DialogAnswer(11));
    }

    @Test
    void barSwitchesBetweenNewAndActiveAndClearsTheTable() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 0);
        screen.addDeal(TECH_A);

        clickAt(screen, 570, 725);
        assertThat(screen.mode()).isEqualTo(DiplomacyScreen.Mode.ACTIVE);
        clickAt(screen, 480, 725);
        assertThat(screen.mode()).isEqualTo(DiplomacyScreen.Mode.TABLE);
        assertThat(clickAt(screen, 377, 725)).containsExactly(new UiAction.DialogClearTable());
        assertThat(screen.dealSize()).isZero();
        assertThat(clickAt(screen, 377, 700)).as("above the bar").isEmpty();
    }

    @Test
    void clearTableOnlyWorksOnTheNewTable() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.ACTIVE, 0);

        assertThat(clickAt(screen, 377, 725)).isEmpty();
    }

    @Test
    void clickingAHeaderExpandsItsSectionAndClickingAnItemPutsItOnTheTable() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 0);

        // Левый список (собеседник): разделы 7 (золото) и 8 (технологии); строка 0 — заголовок раздела 7.
        assertThat(clickAt(screen, 45, 230)).isEmpty();
        // Раздел 7 раскрыт: строка 1 — его золото (пункт), строка 2 — заголовок раздела 8.
        assertThat(clickAt(screen, 45, 226 + 17 * 2 + 3)).as("header of section 8").isEmpty();
        // Раздел 8 раскрыт: строки 3 и 4 — «Bronze», «Iron».
        assertThat(clickAt(screen, 45, 226 + 17 * 3 + 3)).isEmpty();
        assertThat(screen.dealSize()).isEqualTo(1);
        assertThat(screen.dealItem(0)).isEqualTo(TECH_A);
        // Тот же пункт второй раз не кладётся.
        clickAt(screen, 45, 226 + 17 * 3 + 3);
        assertThat(screen.dealSize()).isEqualTo(1);
        // Золото спрашивает сумму, а не ложится само.
        assertThat(clickAt(screen, 45, 226 + 17 + 3)).containsExactly(new UiAction.DialogGoldOffer(GOLD));
    }

    @Test
    void rightListBelongsToThePlayer() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 0);

        clickAt(screen, 795, 230);
        clickAt(screen, 795, 226 + 17 + 3);

        assertThat(screen.dealSize()).isEqualTo(1);
        assertThat(screen.dealItem(0)).isEqualTo(MY_TECH);
    }

    @Test
    void clickingAnItemOnTheTableTakesItBackGoldIsEditedWithTheRightButton() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 0);
        long myGold = DealRules.item(Kind.GOLD, ME, DealRules.NO_ARG, 30);
        screen.addDeal(TECH_A);
        screen.addDeal(myGold);

        // Колонка собеседника слева (x < 516), игрока справа; первая строка стола — подписи: строки с y ≥ 443 + 17.
        assertThat(screen.update(new FrameInput(700, 462, false, false, false, true, false, false), 1024, 768))
                .containsExactly(new UiAction.DialogGoldEdit(1));
        assertThat(screen.update(new FrameInput(320, 462, false, false, false, true, false, false), 1024, 768))
                .as("right click on a non-gold item does nothing").isEmpty();
        clickAt(screen, 320, 462);
        assertThat(screen.dealSize()).isEqualTo(1);
        assertThat(screen.dealItem(0)).isEqualTo(myGold);
    }

    @Test
    void activeDealsCanBeRenegotiatedOnlyWhenTheirTermIsServed() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.ACTIVE, 0);
        screen.setView(view(0, List.of(new DiplomacyScreen.ActiveRow(7, TECH_A, 0, 0, "Bronze"),
                new DiplomacyScreen.ActiveRow(8, MY_TECH, 1, 5, "(5) Pottery"))));

        assertThat(clickAt(screen, 320, 462)).containsExactly(new UiAction.DialogRenegotiate(7));
        assertThat(clickAt(screen, 700, 462)).as("5 turns left").isEmpty();
    }

    @Test
    void scrollingIsClampedAndArrowsPageBy5() {
        DiplomacyScreen screen = new DiplomacyScreen();
        screen.open(ME, OTHER);
        screen.setMode(DiplomacyScreen.Mode.TABLE);
        screen.setView(view(0, List.of()));
        // 30 разделов-строк быть не может (разделов 11), поэтому раскрываем всё: 11 заголовков + 40 пунктов.
        List<DiplomacyScreen.Offer> many = new ArrayList<>();
        for (int section = 0; section < DiplomacyScreen.SECTIONS; section++) {
            for (int i = 0; i < 4; i++) {
                many.add(new DiplomacyScreen.Offer(DealRules.item(Kind.TECH, OTHER, section * 4 + i, 0), section, "x"));
            }
            screen.expand(0, section);
        }
        screen.setOffers(0, many);

        // Всего 11 + 44 = 55 строк, вмещается 22: прокрутка до 33.
        screen.scroll(100, 100, 1024, 768);
        screen.scroll(-3, 100, 1024, 768);
        // Стрелка вниз (x 262, y 590): до края ещё 3 строки, шаг 5 упирается в предел.
        clickAt(screen, 270, 595);
        clickAt(screen, 270, 595);
        assertThat(clickAt(screen, 270, 370)).as("up arrow answers").isEmpty();
        // Колесо над правым списком листает правый (он пуст — предел 0).
        screen.scroll(5, 800, 1024, 768);
    }

    @Test
    void escapeAsksToGoBack() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 0);

        assertThat(screen.update(new FrameInput(0, 0, false, false, false, false, true, false), 1024, 768))
                .containsExactly(new UiAction.DialogBack());
    }

    @Test
    void layoutFollowsTheScaleAndTheLetterbox() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TALK, 3);

        // Экран 512×384: масштаб 0,5. Ответ 0 в фоне (300, 505) → экран (150, 252).
        assertThat(screen.update(click(150, 252), 512, 384)).containsExactly(new UiAction.DialogAnswer(10));
        // Экран 1024×900: масштаб 1, поля сверху и снизу по 66.
        assertThat(screen.update(click(300, 505 + 66), 1024, 900)).containsExactly(new UiAction.DialogAnswer(10));
        assertThat(screen.update(click(300, 505), 1024, 900)).as("without the letterbox offset it is another row")
                .isNotEqualTo(List.of(new UiAction.DialogAnswer(10)));
    }

    @Test
    void closedScreenIgnoresInput() {
        DiplomacyScreen screen = new DiplomacyScreen();

        assertThat(screen.update(click(300, 505), 1024, 768)).isEmpty();
    }

    @Test
    void paintsTheTalkWindowWithPortraitAdvisorAndTexts() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TALK, 2);
        List<String> painted = new ArrayList<>();
        List<Label> labels = new ArrayList<>();

        screen.paint(recorder(painted, labels), 1024, 768, 300, 525, false);

        assertThat(painted).containsExactly("window:DIPLOMACY_TALK", "box", "portrait:2", "advisor:2",
                "label:DIALOG_SPEECH:China (Polite)", "label:DIALOG_SPEECH:Greetings.", "label:DIALOG_CHOICE:answer 0",
                "label:DIALOG_CHOICE:answer 1");
        assertThat(labels.get(1).wrap()).as("reply wraps").isTrue();
        assertThat(labels.get(2).hovered()).as("answer under the cursor").isTrue();
        assertThat(labels.get(3).hovered()).isFalse();
    }

    @Test
    void blockedHoverShowsNoHighlight() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TALK, 2);
        List<Label> labels = new ArrayList<>();

        screen.paint(recorder(new ArrayList<>(), labels), 1024, 768, 300, 525, true);

        assertThat(labels).noneMatch(Label::hovered);
    }

    @Test
    void tableShowsListsDealRowsAndDimsWhatIsAlreadyOnTheTable() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 0);
        screen.expand(0, 8);
        screen.addDeal(TECH_A);
        List<String> painted = new ArrayList<>();
        List<Label> labels = new ArrayList<>();

        screen.paint(recorder(painted, labels), 1024, 768, 0, 0, false);

        assertThat(painted).contains("label:DIALOG_LINK:New", "label:DIALOG_LINK:Active", "label:DIALOG_LINK:Clear Table",
                "label:DIALOG_HEADING:We Want", "label:DIALOG_HEADING:We Offer", "icon:7:false", "icon:8:true",
                "label:DIALOG_ROW:Bronze", "label:DIALOG_ROW:item 3");
        Label bronze = labels.stream().filter(l -> l.text().equals("Bronze")).findFirst().orElseThrow();
        Label iron = labels.stream().filter(l -> l.text().equals("Iron")).findFirst().orElseThrow();
        assertThat(bronze.dimmed()).as("already on the table").isTrue();
        assertThat(iron.dimmed()).isFalse();
        Label newLink = labels.stream().filter(l -> l.text().equals("New")).findFirst().orElseThrow();
        assertThat(newLink.highlighted()).isTrue();
    }

    @Test
    void lastingDealsShowTheNote() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.TABLE, 0);
        List<Label> labels = new ArrayList<>();

        screen.paint(recorder(new ArrayList<>(), labels), 1024, 768, 0, 0, false);
        assertThat(labels).noneMatch(l -> l.role() == TextRole.DIALOG_NOTE);

        screen.addDeal(DealRules.item(Kind.GOLD_PER_TURN, ME, DealRules.NO_ARG, 5));
        labels.clear();
        screen.paint(recorder(new ArrayList<>(), labels), 1024, 768, 0, 0, false);
        assertThat(labels).anyMatch(l -> l.role() == TextRole.DIALOG_NOTE && l.text().equals("note"));
    }

    @Test
    void activeModeGreysTheListsAndLabelsColumnsDifferently() {
        DiplomacyScreen screen = screen(DiplomacyScreen.Mode.ACTIVE, 0);
        screen.setView(view(0, List.of(new DiplomacyScreen.ActiveRow(7, TECH_A, 0, 3, "(3) Bronze"))));
        screen.expand(0, 8);
        List<Label> labels = new ArrayList<>();

        screen.paint(recorder(new ArrayList<>(), labels), 1024, 768, 0, 0, false);

        assertThat(labels.stream().filter(l -> l.role() == TextRole.DIALOG_HEADING).map(Label::text))
                .containsExactly("Mao Gives", "We Give");
        assertThat(labels.stream().filter(l -> l.text().equals("Iron")).findFirst().orElseThrow().dimmed()).isTrue();
        assertThat(labels.stream().filter(l -> l.text().equals("(3) Bronze")).findFirst().orElseThrow().dimmed()).isTrue();
        assertThat(labels).noneMatch(l -> l.text().equals("Clear Table"));
    }

    private static Render recorder(List<String> painted, List<Label> labels) {
        return new StubRender() {
            @Override public void paint(Window window) { painted.add("window:" + window.kind()); }
            @Override public void paint(Panel panel) { painted.add("box"); }
            @Override public void paint(Portrait portrait) { painted.add("portrait:" + portrait.player()); }
            @Override public void paint(Advisor advisor) { painted.add("advisor:" + advisor.era()); }
            @Override public void paint(Icon icon) { painted.add("icon:" + icon.section() + ":" + icon.large()); }
            @Override public void paint(Button button) { painted.add("button:" + button.kind()); }
            @Override public void paint(Label label) {
                painted.add("label:" + label.role() + ":" + label.text());
                labels.add(label);
            }
        };
    }
}
