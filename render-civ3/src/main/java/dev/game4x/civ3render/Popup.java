package dev.game4x.civ3render;

import dev.game4x.assets.civ3.Civ3Script;

import java.util.ArrayList;
import java.util.List;

/**
 * Описание всплывающего окна в стиле Civ3: что в нём есть и что игрок в нём выбрал. Рисует его
 * и принимает ввод {@link PopupWindow}. Собирается цепочкой:
 *
 * <pre>
 * // Реплика советника
 * Popup.text("We cannot hurry Intelligence Agency.").title("Domestic Advisor").advisor(Popup.DOMESTIC, Popup.SAD);
 * // Выбор одного из пунктов
 * Popup.text("Set mobilization level to...").width(648).items("Normalcy", "War-Time");
 * // Форма с закладками, выпадающими списками и флажком
 * Popup.titled("City Governor").height(619).cancellable()
 *         .tab("General")
 *         .row("Emphasize Food").choice(0, "No", "Yes").label("in").choice(0, "This City", "All Cities")
 *         .tab("Production")
 *         .row("Build Wonders").choice(0, "Never", "Sometimes", "Often")
 *         .checkbox("Default Setting for New Cities", false);
 * // Окно из Text/script.txt оригинала
 * Popup.of(script.popup("HURRY_CANNOT").orElseThrow(), "Intelligence Agency");
 * </pre>
 *
 * <p>В строке формы бывают ещё поле ввода ({@code .field("text", 24)}) и ползунок ({@code .slider(10, 50)}).
 * После закрытия выбранное читается отсюда же: {@link #item()}, {@link #choice(int)},
 * {@link #field(int)}, {@link #slider(int)}, {@link #checked(int)}.
 */
public final class Popup {

    public static final int NO_ADVISOR = -1;
    /** Советники — в порядке экранов {@link dev.game4x.gui.AdvisorScreen}. */
    public static final int DOMESTIC = 0;
    public static final int TRADE = 1;
    public static final int MILITARY = 2;
    public static final int FOREIGN = 3;
    public static final int CULTURE = 4;
    public static final int SCIENCE = 5;
    /** Настроения — столбцы листов {@code SmallHeads/popup*.pcx}. */
    public static final int HAPPY = 0;
    public static final int ANGRY = 1;
    public static final int SAD = 2;
    public static final int SURPRISED = 3;
    /** Ширина окна, когда она не задана: такова реплика советника в оригинале. */
    public static final int DEFAULT_WIDTH = 374;
    /**
     * Во сколько раз окно шире числа {@code #xs} из {@code script.txt}. Снято с одного окна
     * ({@code #xs 400} — 648 точек при экране 1024×768), так что это догадка.
     */
    private static final float SCRIPT_WIDTH_FACTOR = 1.62f;
    private static final String[] ADVISOR_TITLES = {"Domestic Advisor", "Trade Advisor", "Military Advisor",
            "Foreign Advisor", "Cultural Advisor", "Science Advisor"};

    /** Виды ячеек строки формы. */
    public static final int LABEL = 0;
    public static final int CHOICE = 1;
    public static final int FIELD = 2;
    public static final int SLIDER = 3;

    /**
     * Ячейка строки формы: подпись ({@code label}), выпадающий список ({@code options} и
     * {@code selected}), поле ввода ({@code text}, не длиннее {@code max} знаков) или ползунок
     * ({@code selected} от 0 до {@code max}).
     */
    public static final class Cell {
         final int kind;
         final String label;
         final String[] options;
         final int max;
         int selected;
         String text;

         private Cell(int kind, String label, String[] options, int selected, String text, int max) {
            this.kind = kind;
            this.label = label;
            this.options = options;
            this.selected = selected;
            this.text = text;
            this.max = max;
        }
    }

    /** Строка формы: подпись слева и ячейки за ней; принадлежит закладке {@code tab}. */
    public static final class Row {
         final int tab;
         final String label;
        final List<Cell> cells = new ArrayList<>();

         private Row(int tab, String label) {
            this.tab = tab;
            this.label = label;
        }
    }

    public String title;
    public int advisor = NO_ADVISOR;
    public int mood = HAPPY;
    public int width = DEFAULT_WIDTH;
    /** Наименьшая высота; обычно окно само берёт высоту по содержимому. */
    public int height;
    public boolean centered;
    public boolean cancellable;
    /** Единственный выпадающий список стоит посреди текста, а не в форме ({@link #dropdown}). */
    public boolean dropdownInText;
    /** Абзацы текста; абзац по центру начинается с {@code ^}. */
    public final List<String> text = new ArrayList<>();
    public final List<String> items = new ArrayList<>();
    public final List<String> tabs = new ArrayList<>();
    public final List<Row> rows = new ArrayList<>();
    public final List<String> checkboxes = new ArrayList<>();
    /** Выпадающие списки всех строк в порядке добавления: по этому номеру их читает {@link #choice}. */
    public final List<Cell> choices = new ArrayList<>();
    /** Поля ввода и ползунки — так же, по порядку добавления: {@link #field(int)}, {@link #slider(int)}. */
    public final List<Cell> fields = new ArrayList<>();
    public final List<Cell> sliders = new ArrayList<>();
    private final List<Integer> itemIds = new ArrayList<>();
    private long checkedMask;
    /** Выбранный пункт (номер в {@link #items}) и открытая закладка. */
    public int activeItem;
    public int activeTab;

    private Popup() {
    }

    /** Окно с текстом; строки можно разделять {@code \n}. */
    public static Popup text(String... paragraphs) {
        Popup popup = new Popup();
        for (String paragraph : paragraphs) {
            popup.text.addAll(List.of(paragraph.split("\n", -1)));
        }
        return popup;
    }

    /** Окно с заголовком и без текста: форма. */
    public static Popup titled(String title) {
        return new Popup().title(title);
    }

    /**
     * Окно из {@code Text/script.txt}.
     *
     * @param args подстановки по номерам: {@code $CITY1} — {@code args[1]}
     */
    public static Popup of(Civ3Script.Popup script, String... args) {
        Popup popup = new Popup();
        for (String line : script.text()) {
            popup.text.add(Civ3Script.plain(Civ3Script.fill(line, args)));
        }
        for (int i = 0; i < script.items().size(); i++) {
            popup.items.add(Civ3Script.plain(Civ3Script.fill(script.items().get(i), args)));
            popup.itemIds.add(script.itemIds().get(i));
        }
        popup.activeItem = Math.max(0, Math.min(script.items().size() - 1, script.active()));
        popup.centered = script.centered();
        if (script.width() > 0) {
            popup.width = Math.round(script.width() * SCRIPT_WIDTH_FACTOR);
        }
        int advisor = List.of("domestic", "trade", "military", "foreign", "cultural", "science")
                .indexOf(script.advisor());
        if (advisor >= 0) {
            popup.advisor(advisor, Math.max(0, List.of("happy", "angry", "sad", "surprised").indexOf(script.mood())));
        }
        if (!script.caption().isEmpty()) {
            popup.title = Civ3Script.plain(Civ3Script.fill(script.caption(), args));
        }
        return popup;
    }

    public Popup title(String value) {
        title = value;
        return this;
    }

    /** Реплика советника: его портрет над окном, а без своего заголовка — и его должность в заголовке. */
    public Popup advisor(int kind, int withMood) {
        advisor = kind;
        mood = withMood;
        if (title == null) {
            title = ADVISOR_TITLES[kind];
        }
        return this;
    }

    public Popup width(int pixels) {
        width = pixels;
        return this;
    }

    public Popup height(int pixels) {
        height = pixels;
        return this;
    }

    /** Окно посередине экрана, а не у его верха. */
    public Popup centered() {
        centered = true;
        return this;
    }

    /** Рядом с кнопкой согласия появляется крестик отказа; Esc тогда отказывается, а не соглашается. */
    public Popup cancellable() {
        cancellable = true;
        return this;
    }

    /** Пункты, из которых выбирается один. */
    public Popup items(String... labels) {
        for (String label : labels) {
            itemIds.add(items.size());
            items.add(label);
        }
        return this;
    }

    public Popup active(int item) {
        activeItem = item;
        return this;
    }

    /** Новая закладка: строки, добавленные после, видны только на ней. */
    public Popup tab(String name) {
        tabs.add(name);
        return this;
    }

    /** Новая строка формы с подписью слева; ячейки добавляют {@link #choice} и {@link #label}. */
    public Popup row(String label) {
        rows.add(new Row(Math.max(0, tabs.size() - 1), label));
        return this;
    }

    /** Выпадающий список в последней строке. */
    public Popup choice(int selected, String... options) {
        Cell cell = new Cell(CHOICE, null, options.clone(), selected, null, 0);
        rows.get(rows.size() - 1).cells.add(cell);
        choices.add(cell);
        return this;
    }

    /**
     * Выпадающий список посреди текста, как {@code $DROPLINK} в {@code script.txt}: под текстом по середине, над
     * пунктами; читается {@code choice(0)}. Окно остаётся репликой, а не формой.
     */
    public Popup dropdown(int selected, String... options) {
        dropdownInText = true;
        return row("").choice(selected, options);
    }

    /** Подпись между ячейками последней строки. */
    public Popup label(String value) {
        rows.get(rows.size() - 1).cells.add(new Cell(LABEL, value, null, 0, null, 0));
        return this;
    }

    /** Поле ввода текста в последней строке. */
    public Popup field(String text, int maxLength) {
        Cell cell = new Cell(FIELD, null, null, 0, text, maxLength);
        rows.get(rows.size() - 1).cells.add(cell);
        fields.add(cell);
        return this;
    }

    /** Ползунок от 0 до {@code max} в последней строке; справа от него — его значение. */
    public Popup slider(int value, int max) {
        Cell cell = new Cell(SLIDER, null, null, value, null, max);
        rows.get(rows.size() - 1).cells.add(cell);
        sliders.add(cell);
        return this;
    }

    /** Флажок у нижнего края окна; виден на всех закладках. */
    public Popup checkbox(String label, boolean checked) {
        if (checked) {
            checkedMask |= 1L << checkboxes.size();
        }
        checkboxes.add(label);
        return this;
    }

    /**
     * Что означает выбранный пункт: его номер, а у окна из {@code script.txt} — номер с учётом
     * {@code #itemindex}. Без пунктов — 0.
     */
    public int item() {
        return items.isEmpty() ? 0 : itemIds.get(activeItem);
    }

    /** Выбранная строка выпадающего списка; списки считаются в порядке добавления. */
    public int choice(int index) {
        return choices.get(index).selected;
    }

    /** Текст поля ввода; поля считаются в порядке добавления. */
    public String field(int index) {
        return fields.get(index).text;
    }

    /** Значение ползунка; ползунки считаются в порядке добавления. */
    public int slider(int index) {
        return sliders.get(index).selected;
    }

    public boolean checked(int index) {
        return (checkedMask >>> index & 1) != 0;
    }

    public void toggle(int index) {
        checkedMask ^= 1L << index;
    }
}
