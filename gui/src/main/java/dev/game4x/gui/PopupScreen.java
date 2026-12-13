package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Всплывающее окно оригинала (описание — {@link Popup}) поверх любого экрана, раскладка по снимкам: реплика советника справа
 * вверху с его головой, текст, пункты выбора, закладки, строки формы с выпадающими списками, полями ввода и ползунками,
 * флажки, круг согласия и крестик отказа. Забирает весь ввод; закрытие сообщает {@link UiAction.PopupClose}. Очередь окон и
 * ответы ведёт контроллер в {@code desktop}; рисует {@link Render}.
 */
public final class PopupScreen {
    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    private static final int ADVISOR_RIGHT = 1003;
    private static final int ADVISOR_TOP = 110;
    private static final int PLAIN_TOP = 101;
    private static final int PORTRAIT_CELL = 150;
    private static final int PORTRAIT_SHOWN = 108;
    private static final int PORTRAIT_ABOVE = 104;
    private static final int PORTRAIT_FROM_RIGHT = 153;
    private static final int MARGIN = 27;
    private static final int FORM_MARGIN = 5;
    private static final int TITLE_Y = 8;
    private static final int BODY_Y = 26;
    private static final int TITLED_BODY_Y = 60;
    private static final int TABS_Y = 43;
    private static final int TABBED_BODY_Y = 91;
    private static final int TAB_GAP = 20;
    private static final int TEXT_GAP = 12;
    private static final int ITEM_STEP = 26;
    private static final int RADIO = 20;
    private static final int ROW_STEP = 30;
    public static final int COMBO_W = 200;
    public static final int COMBO_H = 24;
    private static final int OPTION_STEP = 18;
    public static final int FIELD_H = 22;
    public static final int SLIDER_PAD = 6;
    public static final int SLIDER_TRACK = 156;
    private static final int KNOB_W = 9;
    private static final int CELL_LABEL_BEFORE = 20;
    private static final int CELL_LABEL_AFTER = 28;
    private static final int OK_W = 19;
    private static final int CANCEL_W = 15;
    private static final int BUTTON_H = 19;
    private static final int BUTTON_GAP = 12;
    private static final int FOOTER_GAP = 8;
    private static final int BOTTOM = 29;
    private static final int OK_FROM_RIGHT = 44;
    private static final int FORM_BOTTOM = 10;
    private static final int FORM_RIGHT = 10;
    private static final int CHECK = 15;
    private static final int CHECK_STEP = 20;
    private static final int CHECK_X = 29;

    private static final int NOTHING = 0;
    private static final int OK = 1 << 16;
    private static final int CANCEL = 2 << 16;
    private static final int ITEM = 3 << 16;
    private static final int TAB = 4 << 16;
    private static final int CHOICE = 5 << 16;
    private static final int CHECKBOX = 6 << 16;
    private static final int OPTION = 7 << 16;
    private static final int FIELD = 8 << 16;
    private static final int SLIDER = 9 << 16;

    private Popup popup;
    private int era;
    private int openChoice = -1;
    private int hover = NOTHING;
    private int pressed = NOTHING;
    private int focus = -1;
    private int dragged = -1;
    private float originX;
    private float originY;
    private float scale = 1;
    private float boxX;
    private float boxY;
    private float boxW;
    private float boxH;
    private float margin;
    private float textY;
    private float itemsY;
    private float rowsY;
    private float firstCellX;
    private float okX;
    private float cancelX;
    private float buttonsY;
    private Render measure;

    public boolean isOpen() {
        return popup != null;
    }

    /** Окно, которое сейчас показано, или {@code null}. */
    public Popup popup() {
        return popup;
    }

    /** Показывает окно (эпоха игрока выбирает строку листа с головой советника). */
    public void show(Popup shown, int playerEra) {
        popup = shown;
        era = playerEra;
        openChoice = -1;
        hover = NOTHING;
        pressed = NOTHING;
        focus = -1;
        dragged = -1;
    }

    public void close() {
        popup = null;
    }

    // ---- Для проверки по кадру и клавиатуры

    public void openChoice(int choice) {
        openChoice = popup != null && choice >= 0 && choice < popup.choices.size() ? choice : -1;
    }

    public void nextTab() {
        if (popup != null && popup.tabs.size() > 1) {
            popup.activeTab = (popup.activeTab + 1) % popup.tabs.size();
        }
    }

    public void focus(int field) {
        focus = popup != null && field >= 0 && field < popup.fields.size() ? field : -1;
    }

    /** Стрелки вверх и вниз перебирают пункты. */
    public void step(int direction) {
        if (popup != null && !popup.items.isEmpty()) {
            popup.activeItem = Math.floorMod(popup.activeItem + direction, popup.items.size());
        }
    }

    /** Знак с клавиатуры: попадает в поле ввода, если набор стоит в нём; Backspace стирает последний знак. */
    public void typed(char character) {
        if (popup == null || focus < 0) {
            return;
        }
        Popup.Cell field = popup.fields.get(focus);
        if (character == '\b') {
            field.text = field.text.isEmpty() ? "" : field.text.substring(0, field.text.length() - 1);
        } else if (character >= ' ' && character != 127 && field.text.length() < field.max) {
            field.text += character;
        }
    }

    // ---- Раскладка

    private void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    private float width(String value) {
        return measure.textWidth(TextRole.POPUP, value);
    }

    private float paragraphHeight(String paragraph) {
        String value = paragraph.startsWith("^") ? paragraph.substring(1) : paragraph;
        if (value.isEmpty()) {
            return measure.lineHeight(TextRole.POPUP);
        }
        return measure.paragraphHeight(TextRole.POPUP, value, boxW - 2 * margin);
    }

    private void arrange(Popup shown) {
        if (shown.dropdownInText) {
            arrangeDropdown(shown);
            return;
        }
        boolean form = !shown.rows.isEmpty();
        boolean tabbed = shown.tabs.size() > 1;
        margin = form ? FORM_MARGIN : MARGIN;
        boxW = shown.width;
        float y = tabbed ? TABBED_BODY_Y : shown.title != null ? TITLED_BODY_Y : BODY_Y;
        textY = y;
        for (String paragraph : shown.text) {
            y += paragraphHeight(paragraph);
        }
        boolean more = !shown.items.isEmpty() || form;
        if (!shown.text.isEmpty() && more) {
            y += TEXT_GAP;
        }
        itemsY = y;
        if (!shown.items.isEmpty()) {
            y += shown.items.size() * ITEM_STEP - (ITEM_STEP - RADIO) + (form ? TEXT_GAP : 0);
        }
        rowsY = y;
        int[] perTab = new int[Math.max(1, shown.tabs.size())];
        float labels = 0;
        for (Popup.Row row : shown.rows) {
            perTab[row.tab]++;
            labels = Math.max(labels, width(row.label));
        }
        int most = 0;
        for (int count : perTab) {
            most = Math.max(most, count);
        }
        y += most * ROW_STEP;
        firstCellX = margin + labels + 5;
        float bottom = form ? FORM_BOTTOM : BOTTOM;
        boxH = Math.max(shown.height, Math.round(y + FOOTER_GAP + shown.checkboxes.size() * CHECK_STEP + BUTTON_H + bottom));
        buttonsY = boxH - bottom - BUTTON_H;
        if (form) {
            cancelX = boxW - FORM_RIGHT - CANCEL_W;
            okX = cancelX - BUTTON_GAP - OK_W;
        } else {
            okX = boxW - OK_FROM_RIGHT - OK_W;
            cancelX = okX + OK_W + BUTTON_GAP;
        }
        if (shown.advisor != Popup.NO_ADVISOR) {
            boxX = ADVISOR_RIGHT - boxW;
            boxY = ADVISOR_TOP;
        } else {
            boxX = Math.round((WIDTH - boxW) / 2);
            boxY = shown.centered || form ? Math.round((HEIGHT - boxH) / 2) : PLAIN_TOP;
        }
    }

    private void arrangeDropdown(Popup shown) {
        margin = MARGIN;
        boxW = shown.width;
        float y = shown.title != null ? TITLED_BODY_Y : BODY_Y;
        textY = y;
        for (String paragraph : shown.text) {
            y += paragraphHeight(paragraph);
        }
        rowsY = y + TEXT_GAP / 2f;
        firstCellX = Math.round((boxW - COMBO_W) / 2f);
        y = rowsY + ROW_STEP + TEXT_GAP / 2f;
        itemsY = y;
        if (!shown.items.isEmpty()) {
            y += shown.items.size() * ITEM_STEP - (ITEM_STEP - RADIO);
        }
        boxH = Math.max(shown.height, Math.round(y + FOOTER_GAP + BUTTON_H + BOTTOM));
        buttonsY = boxH - BOTTOM - BUTTON_H;
        okX = boxW - OK_FROM_RIGHT - OK_W;
        cancelX = okX + OK_W + BUTTON_GAP;
        boxX = shown.advisor != Popup.NO_ADVISOR ? ADVISOR_RIGHT - boxW : Math.round((WIDTH - boxW) / 2);
        boxY = shown.advisor != Popup.NO_ADVISOR ? ADVISOR_TOP : PLAIN_TOP;
    }

    private float tabX(Popup shown, int tab) {
        float x = margin;
        for (int i = 0; i < tab; i++) {
            x += width(shown.tabs.get(i)) + TAB_GAP;
        }
        return x;
    }

    private float rowY(Popup shown, Popup.Row row) {
        int before = 0;
        for (Popup.Row other : shown.rows) {
            if (other == row) {
                break;
            }
            before += other.tab == row.tab ? 1 : 0;
        }
        return rowsY + before * ROW_STEP;
    }

    private float cellX(Popup.Row row, Popup.Cell cell) {
        float x = firstCellX;
        for (Popup.Cell other : row.cells) {
            if (other == cell) {
                break;
            }
            x += other.kind != Popup.LABEL ? COMBO_W : CELL_LABEL_BEFORE + width(other.label) + CELL_LABEL_AFTER;
        }
        return x;
    }

    private static Popup.Row rowOf(Popup shown, Popup.Cell cell) {
        for (Popup.Row row : shown.rows) {
            if (row.cells.contains(cell)) {
                return row;
            }
        }
        throw new IllegalArgumentException("The cell is not in the popup");
    }

    private float checkY(Popup shown, int check) {
        return buttonsY - (shown.checkboxes.size() - check) * CHECK_STEP;
    }

    private int cellAt(Popup shown, List<Popup.Cell> cells, float x, float y) {
        for (int index = 0; index < cells.size(); index++) {
            Popup.Cell cell = cells.get(index);
            Popup.Row row = rowOf(shown, cell);
            float left = cellX(row, cell);
            float top = rowY(shown, row);
            if (row.tab == shown.activeTab && x >= left && x < left + COMBO_W && y >= top && y < top + COMBO_H) {
                return index;
            }
        }
        return -1;
    }

    private int hit(Popup shown, float fx, float fy) {
        float x = fx - boxX;
        float y = fy - boxY;
        if (openChoice >= 0) {
            Popup.Cell cell = shown.choices.get(openChoice);
            Popup.Row row = rowOf(shown, cell);
            float left = cellX(row, cell);
            int option = (int) Math.floor((y - rowY(shown, row) - COMBO_H) / OPTION_STEP);
            return x >= left && x < left + COMBO_W && option >= 0 && option < cell.options.length ? OPTION | option : NOTHING;
        }
        if (y >= buttonsY && y < buttonsY + BUTTON_H) {
            if (x >= okX && x < okX + OK_W) {
                return OK;
            }
            if (shown.cancellable && x >= cancelX && x < cancelX + CANCEL_W) {
                return CANCEL;
            }
        }
        int item = (int) Math.floor((y - itemsY + 3) / ITEM_STEP);
        if (item >= 0 && item < shown.items.size() && x >= margin && x < boxW - margin) {
            return ITEM | item;
        }
        if (shown.tabs.size() > 1 && y >= TABS_Y - 4 && y < TABS_Y + 20) {
            for (int tab = 0; tab < shown.tabs.size(); tab++) {
                float left = tabX(shown, tab);
                if (x >= left && x < left + width(shown.tabs.get(tab))) {
                    return TAB | tab;
                }
            }
        }
        int cell = cellAt(shown, shown.choices, x, y);
        if (cell >= 0) {
            return CHOICE | cell;
        }
        cell = cellAt(shown, shown.fields, x, y);
        if (cell >= 0) {
            return FIELD | cell;
        }
        cell = cellAt(shown, shown.sliders, x, y);
        if (cell >= 0) {
            return SLIDER | cell;
        }
        for (int check = 0; check < shown.checkboxes.size(); check++) {
            float top = checkY(shown, check);
            if (y >= top && y < top + CHECK && x >= CHECK_X && x < CHECK_X + CHECK + 3 + width(shown.checkboxes.get(check))) {
                return CHECKBOX | check;
            }
        }
        return NOTHING;
    }

    // ---- Ввод

    /**
     * Ввод кадра: Enter соглашается, Esc сворачивает раскрытый список, потом отказывается (в окне без крестика — тоже
     * соглашается); щелчки по пунктам, закладкам, спискам, флажкам, полям и ползункам; кнопки срабатывают при отпускании.
     */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight, Render render) {
        List<UiAction> actions = new ArrayList<>();
        if (popup == null) {
            return actions;
        }
        measure = render;
        layout(screenWidth, screenHeight);
        arrange(popup);
        float mx = (input.mouseX() - originX) / scale;
        float my = (input.mouseY() - originY) / scale;
        hover = hit(popup, mx, my);
        if (input.escape()) {
            if (openChoice >= 0) {
                openChoice = -1;
            } else {
                actions.add(new UiAction.PopupClose(!popup.cancellable));
            }
            return actions;
        }
        if (input.enter()) {
            actions.add(new UiAction.PopupClose(true));
            return actions;
        }
        int kind = hover & ~0xFFFF;
        int index = hover & 0xFFFF;
        if (dragged >= 0) {
            // Ползунок идёт за мышью, пока кнопка не отпущена, куда бы курсор ни ушёл.
            if (input.leftDown()) {
                Popup.Cell slider = popup.sliders.get(dragged);
                float along = (mx - boxX - cellX(rowOf(popup, slider), slider) - SLIDER_PAD) / (SLIDER_TRACK - SLIDER_PAD);
                slider.selected = Math.max(0, Math.min(slider.max, Math.round(along * slider.max)));
            } else {
                dragged = -1;
            }
            return actions;
        }
        if (input.leftJustDown()) {
            if (openChoice >= 0) {
                // Пока список раскрыт, щелчок либо выбирает его строку, либо сворачивает его.
                if (kind == OPTION) {
                    popup.choices.get(openChoice).selected = index;
                    actions.add(new UiAction.PlaySound(UiSound.CLICK));
                }
                openChoice = -1;
                return actions;
            }
            pressed = kind == OK || kind == CANCEL ? hover : NOTHING;
            focus = kind == FIELD ? index : -1;
            dragged = kind == SLIDER ? index : -1;
            switch (kind) {
                case ITEM -> popup.activeItem = index;
                case TAB -> popup.activeTab = index;
                case CHOICE -> openChoice = index;
                case CHECKBOX -> popup.toggle(index);
                default -> { }
            }
            if (kind == ITEM || kind == TAB || kind == CHOICE || kind == CHECKBOX || kind == FIELD) {
                actions.add(new UiAction.PlaySound(UiSound.CLICK));
            }
        }
        if (input.leftReleased()) {
            boolean fired = pressed != NOTHING && pressed == hover;
            pressed = NOTHING;
            if (fired) {
                actions.add(new UiAction.PopupClose(kind == OK));
            }
        }
        return actions;
    }

    // ---- Рисование

    private Rect r(float x, float y, float width, float height) {
        return new Rect(originX + (boxX + x) * scale, originY + (boxY + y) * scale, width * scale, height * scale);
    }

    private Label text(TextRole role, TextAlign align, String text, Rect bounds, Tone tone) {
        Label label = new Label(role, align, text);
        label.setBounds(bounds);
        label.setTone(tone);
        return label;
    }

    public void paint(Render render, int screenWidth, int screenHeight, long clockMillis) {
        if (popup == null) {
            return;
        }
        measure = render;
        layout(screenWidth, screenHeight);
        arrange(popup);
        Popup shown = popup;
        Window window = new Window(WindowKind.POPUP);
        window.setBounds(r(0, 0, boxW, boxH));
        // Ширина окна в точках листа нужна рисунку, чтобы знать масштаб.
        window.setVariant(Math.round(boxW), 0);
        if (shown.advisor != Popup.NO_ADVISOR) {
            Picture portrait = new Picture(PictureKind.POPUP_PORTRAIT, shown.advisor, "", -1, era, 0, shown.mood);
            portrait.setBounds(r(boxW - PORTRAIT_FROM_RIGHT, -PORTRAIT_ABOVE, PORTRAIT_CELL, PORTRAIT_SHOWN));
            window.add(portrait);
        }
        if (shown.title != null) {
            window.add(text(TextRole.POPUP_TITLE, TextAlign.CENTER, shown.title, r(0, TITLE_Y, boxW, 24), Tone.BLACK));
        }
        if (shown.tabs.size() > 1) {
            for (int tab = 0; tab < shown.tabs.size(); tab++) {
                window.add(text(TextRole.POPUP, TextAlign.LEFT, shown.tabs.get(tab),
                        r(tabX(shown, tab), TABS_Y, width(shown.tabs.get(tab)) + 2, 18),
                        tab == shown.activeTab || hover == (TAB | tab) ? Tone.LINK : Tone.BLACK));
            }
        }
        float y = textY;
        for (String paragraph : shown.text) {
            boolean middle = paragraph.startsWith("^");
            Label label = text(TextRole.POPUP, middle ? TextAlign.CENTER : TextAlign.LEFT,
                    middle ? paragraph.substring(1) : paragraph, r(margin, y, boxW - 2 * margin, paragraphHeight(paragraph)),
                    Tone.BLACK);
            label.setWrap(true);
            window.add(label);
            y += paragraphHeight(paragraph);
        }
        for (int item = 0; item < shown.items.size(); item++) {
            float top = itemsY + item * ITEM_STEP;
            boolean active = item == shown.activeItem;
            Toggle radio = new Toggle(true, active);
            radio.setBounds(r(margin, top - 3, RADIO, RADIO));
            radio.setState(hover == (ITEM | item), false);
            window.add(radio);
            window.add(text(TextRole.POPUP, TextAlign.LEFT, shown.items.get(item), r(margin + RADIO + 3, top + 1,
                    boxW - margin - RADIO - 3, 18), active ? Tone.LINK : Tone.BLACK));
        }
        for (Popup.Row row : shown.rows) {
            if (row.tab != shown.activeTab) {
                continue;
            }
            float top = rowY(shown, row);
            window.add(text(TextRole.POPUP, TextAlign.LEFT, row.label, r(margin, top + 6, boxW, 18), Tone.BLACK));
            for (Popup.Cell cell : row.cells) {
                float left = cellX(row, cell);
                if (cell.kind == Popup.LABEL) {
                    window.add(text(TextRole.POPUP, TextAlign.LEFT, cell.label, r(left + CELL_LABEL_BEFORE, top + 6,
                            width(cell.label) + 2, 18), Tone.BLACK));
                } else if (cell.kind == Popup.FIELD) {
                    int field = shown.fields.indexOf(cell);
                    Field box = new Field(field == focus);
                    box.setBounds(r(left, top + 1, COMBO_W, FIELD_H));
                    box.setState(hover == (FIELD | field), false);
                    window.add(box);
                    // Набор отмечает мигающая черта; длинный текст показан концом, как в поле с прокруткой.
                    boolean caret = field == focus && clockMillis / 500 % 2 == 0;
                    String typed = cell.text;
                    while (!typed.isEmpty() && width(typed + "|") > COMBO_W - 12) {
                        typed = typed.substring(1);
                    }
                    window.add(text(TextRole.POPUP, TextAlign.LEFT, typed + (caret ? "|" : ""), r(left + 6, top + 6, COMBO_W - 8,
                            18), Tone.BLACK));
                } else if (cell.kind == Popup.SLIDER) {
                    int slider = shown.sliders.indexOf(cell);
                    TrackSlider track = new TrackSlider(cell.selected / (float) Math.max(1, cell.max), slider == dragged);
                    track.setBounds(r(left, top, COMBO_W, COMBO_H));
                    track.setState(hover == (SLIDER | slider), false);
                    window.add(track);
                    window.add(text(TextRole.POPUP, TextAlign.CENTER, Integer.toString(cell.selected),
                            r(left + SLIDER_TRACK + KNOB_W, top + 6, COMBO_W - SLIDER_TRACK - KNOB_W, 18), Tone.BLACK));
                } else {
                    int choice = shown.choices.indexOf(cell);
                    Combo combo = new Combo(choice == openChoice);
                    combo.setBounds(r(left, top, COMBO_W, COMBO_H));
                    combo.setState(hover == (CHOICE | choice), false);
                    window.add(combo);
                    window.add(text(TextRole.POPUP, TextAlign.CENTER, cell.options[cell.selected], r(left, top + 6,
                            COMBO_W - 19, 18), Tone.BLACK));
                }
            }
        }
        for (int check = 0; check < shown.checkboxes.size(); check++) {
            float top = checkY(shown, check);
            Toggle box = new Toggle(false, shown.checked(check));
            box.setBounds(r(CHECK_X, top, CHECK, CHECK));
            box.setState(hover == (CHECKBOX | check), false);
            window.add(box);
            window.add(text(TextRole.POPUP, TextAlign.LEFT, shown.checkboxes.get(check), r(CHECK_X + CHECK + 3, top + 2,
                    boxW - CHECK_X - CHECK - 3, 18), Tone.BLACK));
        }
        Button ok = new Button(ButtonKind.POPUP_OK);
        ok.setBounds(r(okX, buttonsY, OK_W, BUTTON_H));
        ok.setState(hover == OK, pressed == OK);
        window.add(ok);
        if (shown.cancellable) {
            Button cancel = new Button(ButtonKind.POPUP_CANCEL);
            cancel.setBounds(r(cancelX, buttonsY, CANCEL_W, BUTTON_H));
            cancel.setState(hover == CANCEL, pressed == CANCEL);
            window.add(cancel);
        }
        if (openChoice >= 0) {
            Popup.Cell cell = shown.choices.get(openChoice);
            Popup.Row row = rowOf(shown, cell);
            float left = cellX(row, cell);
            float top = rowY(shown, row) + COMBO_H;
            Row backing = new Row(RowKind.OPTION_BOX);
            backing.setBounds(r(left - 1, top, COMBO_W + 2, cell.options.length * OPTION_STEP + 2));
            window.add(backing);
            for (int option = 0; option < cell.options.length; option++) {
                Row line = new Row(RowKind.OPTION);
                line.setBounds(r(left, top + option * OPTION_STEP, COMBO_W, OPTION_STEP));
                line.setState(hover == (OPTION | option), false);
                window.add(line);
                window.add(text(TextRole.POPUP, TextAlign.LEFT, cell.options[option], r(left + 8, top + option * OPTION_STEP + 3,
                        COMBO_W - 8, 16), option == cell.selected ? Tone.LINK : Tone.BLACK));
            }
        }
        window.paintTree(render);
    }
}
