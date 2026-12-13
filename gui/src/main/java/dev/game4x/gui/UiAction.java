package dev.game4x.gui;

/**
 * Что экран просит у оболочки после кадра ввода. Ввод разбирает общий слой, поэтому рендеры его не видят:
 * оболочка исполняет действия сама.
 */
public sealed interface UiAction {

    /** Проиграть сигнал интерфейса. */
    record PlaySound(UiSound sound) implements UiAction {
    }

    /**
     * Экран закрылся по этому кадру ввода. Нажатие, закрывшее экран, ни карте, ни меню не достаётся
     * ({@code consumedRightClick}: правый щелчок оболочка должна забыть).
     */
    record Closed(boolean consumedRightClick) implements UiAction {
    }

    /**
     * Выбрана строка меню: {@code action} и {@code value} — то, что при сборке меню положил в строку тот, кто его собрал;
     * {@code left}, {@code top} — левый верхний угол меню (там встаёт окно, открытое из него). Меню уже закрыто.
     */
    record MenuPicked(int action, int value, int left, int top) implements UiAction {
    }

    /** Нажата кнопка верхней панели ({@code button} — её номер): мышь нажата и отпущена на ней. */
    record ButtonPressed(int button) implements UiAction {
    }

    /** Выбрана строка выпадающего списка кнопки {@code button}; список уже закрыт. */
    record ListItemChosen(int button, int item) implements UiAction {
    }

    /** Нажата кнопка нижней панели: мышь нажата и отпущена на ней ({@code command} — номер из {@link Commands}). */
    record CommandPressed(int command) implements UiAction {
    }

    /**
     * Курсор над мини-картой при зажатой мыши: точка, на которую указывает курсор, в долях карты ({@code fx} слева направо,
     * {@code fy} сверху вниз, от 0 до 1). Камера идёт следом.
     */
    record MinimapPointed(float fx, float fy) implements UiAction {
    }

    /** Игрок выбрал ответ в переговорах ({@code meaning} — то, что положил в него тот, кто собрал ответы). */
    record DialogAnswer(int meaning) implements UiAction {
    }

    /** «Clear Table»: стол очищен, собеседник должен ответить. */
    record DialogClearTable() implements UiAction {
    }

    /** Щелчок по золоту в списке стороны: спросить сумму ({@code item} — пункт списка с наибольшей суммой). */
    record DialogGoldOffer(long item) implements UiAction {
    }

    /** Правый щелчок по золоту на столе: исправить сумму пункта {@code index}. */
    record DialogGoldEdit(int index) implements UiAction {
    }

    /** Щелчок по отслужившей срок сделке в «Active»: отменить и перезаключить. */
    record DialogRenegotiate(int deal) implements UiAction {
    }

    /** Esc в переговорах: со стола — назад к разговору, из разговора — прочь. */
    record DialogBack() implements UiAction {
    }

    /** Щелчок по державе в списке экрана шпионажа ({@code index} — номер в списке). */
    record EspionageCiv(int index) implements UiAction {
    }

    /** Выбран вид миссии: шпионская или дипломатическая (он открыт). */
    record EspionageType(boolean spy) implements UiAction {
    }

    /** Щелчок по миссии ({@code index} — номер в правилах): выбрать, если открыта, иначе сказать, почему закрыта. */
    record EspionageMission(int index) implements UiAction {
    }

    /** Щелчок по городу в списке ({@code index} — номер в списке). */
    record EspionageCity(int index) implements UiAction {
    }

    /** Выбран режим риска ({@code level} — 0 «Immediately», 1 «Carefully», 2 «Safely»). */
    record EspionageRisk(int level) implements UiAction {
    }

    /** «Execute» (миссия готова). */
    record EspionageExecute() implements UiAction {
    }

    /** «Cancel» (миссия выбрана): снять выбор. */
    record EspionageCancelMission() implements UiAction {
    }

    /** Согласие или крестик внизу справа: закрыть экран. */
    record EspionageClose() implements UiAction {
    }

    /** Крестик или Esc на экране советника. */
    record AdvisorClose() implements UiAction {
    }

    /** Голова слева: открыть этого советника ({@code advisor} — 0..5). */
    record AdvisorOpen(int advisor) implements UiAction {
    }

    /** Внутренний советник: щелчок по городу в списке ({@code city} — номер в мире). */
    record AdvisorCity(int city) implements UiAction {
    }

    /** Внутренний советник: щелчок по строке «Government» — революция. */
    record AdvisorGovernment() implements UiAction {
    }

    /** Внутренний советник: ползунок {@code science} поставлен на {@code percent}; {@code drag} — ручку тянут мышью. */
    record AdvisorRate(boolean science, int percent) implements UiAction {
    }

    /** Культурный советник: щелчок по строке города — показать справа его страницу. */
    record AdvisorPick(int city) implements UiAction {
    }

    /** Научный советник: щелчок по технологии, которой ещё нет ({@code tech} — номер в правилах). */
    record AdvisorTech(int tech) implements UiAction {
    }

    /** Военный советник: щелчок по значку юнита — показать его на карте ({@code unit} — номер в мире). */
    record AdvisorUnit(int unit) implements UiAction {
    }

    /** Военный советник: выбрана цивилизация для сравнения армий. */
    record AdvisorRival(int player) implements UiAction {
    }

    /** Внешний советник: двойной щелчок по правителю — начать переговоры с {@code player}. */
    record AdvisorTalk(int player) implements UiAction {
    }

    /** Экран города: крестик или Esc. */
    record CityClose() implements UiAction {
    }

    /** Экран города: перейти к соседнему городу владельца ({@code step} -1 или 1). */
    record CityStep(int step) implements UiAction {
    }

    /** Экран города: щелчок по карточке — открыть этот город. */
    record CityPick(int city) implements UiAction {
    }

    /** Экран города: щелчок по производству в карточке — открыть список «что строить» для {@code city}. */
    record CityProduction(int city) implements UiAction {
    }

    /** Экран города: кнопка производства — открыть список «что строить». */
    record CityChooser() implements UiAction {
    }

    /** Экран города: наместник (0) или ускорение (1). */
    record CityActionPressed(int action) implements UiAction {
    }

    /** Экран города: щелчок по голове жителя ({@code citizen} — номер слева направо). */
    record CityCitizen(int citizen) implements UiAction {
    }

    /** Экран города: в списке выбрана строка {@code item} (номер как в {@code MapSnapshot}: юниты, затем постройки) для {@code city}. */
    record CityBuild(int city, int item) implements UiAction {
    }

    /** Всплывающее окно: закрыто; {@code ok} — согласие (круг, Enter), а не отказ (крестик, Esc). */
    record PopupClose(boolean ok) implements UiAction {
    }
}
