package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.gui.Popup;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Optional;

/**
 * Всплывающее окно Civ3 поверх любого экрана: рисует {@link Popup} и принимает его ввод. Пока окно
 * открыто, остальной интерфейс ввода не получает; окна, показанные при открытом, ждут очереди.
 *
 * <p>Собирается из листов оригинала: пергамент — {@code Art/PopUpandMenuBackground.pcx}, кайма —
 * края девяти кусков {@code Art/popupborders.pcx} (углы как есть, стороны повторами), кнопки согласия и отказа — {@code X-o_ALLstates-sprite.pcx},
 * переключатели пунктов — {@code buttonsFINAL.pcx}, флажки — {@code 3checkboxes-USE.pcx}, выпадающий
 * список — {@code interface/comboTopBar.pcx} и {@code comboButtons.pcx}, портрет советника —
 * {@code SmallHeads/popup*.pcx}. Во всех листах три состояния идут в ряд: обычное, под курсором,
 * выбранное.
 *
 * <p>Раскладка снята с трёх снимков оригинала (реплика советника, выбор из пунктов, окно
 * губернатора города); координаты — в точках экрана 1024×768, который стоит по центру окна
 * программы, как у экрана города. Раскрытый выпадающий список в снимки не попал и нарисован
 * по догадке; поле ввода и ползунок — тоже: листов оригинала для них нет, их рисует код.
 * Набор в поле приходит через {@link #typed} — его зовёт обработчик {@code keyTyped} игры.
 *
 * <p>Клавиши: Enter соглашается, Esc отказывается (а в окне без крестика — тоже соглашается),
 * стрелки вверх и вниз перебирают пункты.
 */
public final class PopupWindow implements Disposable {

    /** Кому сообщить, что окно закрыто; выбранное читается из самого {@link Popup}. */
    public interface Answer {
        /** @param ok игрок согласился (кнопка с кругом, Enter), а не отказался (крестик, Esc) */
        void closed(Popup popup, boolean ok);
    }

    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    /** Куски рамки в листе: левые края столбцов и верхние края рядов; между кусками — разделители. */
    private static final int[] FRAME_X = {251, 313, 375};
    private static final int[] FRAME_Y = {1, 46, 91};
    private static final int FRAME_W = 61;
    private static final int FRAME_H = 44;
    /** Толщина каймы у внешних краёв кусков; остальное в них — пергамент. */
    private static final int BORDER = 4;
    /** Реплика советника висит справа вверху под его портретом; прочие окна — посередине по ширине. */
    private static final int ADVISOR_RIGHT = 1003;
    private static final int ADVISOR_TOP = 110;
    private static final int PLAIN_TOP = 101;
    /** Портрет: ячейка листа, показанная часть и на сколько она выше рамки (низ уходит за неё). */
    private static final int PORTRAIT_CELL = 150;
    private static final int PORTRAIT_TOP = 42;
    private static final int PORTRAIT_SHOWN = 108;
    private static final int PORTRAIT_ABOVE = 104;
    private static final int PORTRAIT_FROM_RIGHT = 153;
    /** Поля слева и справа: у окна с текстом и у формы. */
    private static final int MARGIN = 27;
    private static final int FORM_MARGIN = 5;
    /** Верх содержимого от верха рамки: под заголовком и без него; закладки — между заголовком и строками. */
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
    /** Выпадающий список: полоса из трёх кусков по {@link #COMBO_PIECE} и кнопка со стрелкой на её правом краю. */
    private static final int COMBO_W = 200;
    private static final int COMBO_H = 24;
    private static final int COMBO_PIECE = 84;
    private static final int COMBO_BUTTON_W = 19;
    private static final int COMBO_BUTTON_H = 20;
    private static final int OPTION_STEP = 18;
    /**
     * Поле ввода и ползунок занимают место выпадающего списка; листов для них нет — рисует код.
     * Ползунок: дорожка от {@link #SLIDER_PAD} до {@link #SLIDER_TRACK}, правее — его значение.
     */
    private static final int FIELD_H = 22;
    private static final int SLIDER_PAD = 6;
    private static final int SLIDER_TRACK = 156;
    private static final int KNOB_W = 9;
    private static final int KNOB_H = 18;
    private static final int CELL_LABEL_BEFORE = 20;
    private static final int CELL_LABEL_AFTER = 28;
    /** Кнопки внизу справа: круг согласия и крестик отказа. */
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

    /** Что под курсором: вид в старших битах, номер — в младших. */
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

    private static final Color INK = Color.BLACK;
    private static final Color ACTIVE = new Color(0.13f, 0.47f, 0.71f, 1);
    private static final Color PAPER = new Color(0.97f, 0.94f, 0.82f, 1);
    private static final Color FRAME = new Color(0.03f, 0.29f, 0.17f, 1);
    private static final Color OPTION_HOVER = new Color(0.93f, 0.62f, 0.20f, 1);
    private static final String[] PORTRAITS = {"DOMESTIC", "TRADE", "MILITARY", "FOREIGN", "CULTURE", "SCIENCE"};

    private final Optional<Civ3Install> civ3;
    private final Optional<Texture> borders;
    private final Optional<Texture> paper;
    private final Optional<Texture> buttons;
    private final Optional<Texture> radios;
    private final Optional<Texture> checks;
    private final Optional<Texture> comboBar;
    private final Optional<Texture> comboButton;
    /** Листы портретов грузятся, когда советник впервые заговорит. */
    @SuppressWarnings("unchecked")
    private final Optional<Texture>[] portraits = new Optional[PORTRAITS.length];
    private final BitmapFont font;
    private final BitmapFont titleFont;
    private final boolean ownsTitleFont;
    private final SoundPlayer sounds;
    private final GlyphLayout glyphs = new GlyphLayout();

    private final ArrayDeque<Popup> waiting = new ArrayDeque<>();
    private final ArrayDeque<Answer> waitingAnswers = new ArrayDeque<>();
    private Popup popup;
    private Answer answer;
    /** Раскрытый выпадающий список (номер в {@link Popup#choices}) или -1. */
    private int openChoice = -1;
    private int hover = NOTHING;
    /** Кнопка, на которой нажата мышь: срабатывает, если отпущена на ней же. */
    private int pressed = NOTHING;
    /** Поле, в которое идёт набор с клавиатуры (номер в {@link Popup#fields}), и ползунок, который тянут; -1 — нет. */
    private int focus = -1;
    private int dragged = -1;

    /** Экран 1024×768 в окне программы: левый нижний угол и масштаб; считается в {@link #layout}. */
    private float originX;
    private float originY;
    private float scale = 1;
    /** Раскладка открытого окна в точках экрана 1024×768, Y — от верха; считается в {@link #arrange}. */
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

    public PopupWindow(Optional<Civ3Install> civ3, BitmapFont font, SoundPlayer sounds) {
        this.civ3 = civ3;
        this.font = font;
        this.sounds = sounds;
        borders = load("Art/popupborders.pcx");
        paper = load("Art/PopUpandMenuBackground.pcx");
        buttons = load("Art/X-o_ALLstates-sprite.pcx");
        radios = load("Art/buttonsFINAL.pcx");
        checks = load("Art/3checkboxes-USE.pcx");
        comboBar = load("Art/interface/comboTopBar.pcx");
        comboButton = load("Art/interface/comboButtons.pcx");
        BitmapFont title = null;
        for (String file : dev.game4x.rendercommon.Fonts.FILES) {
            if (Files.isRegularFile(Path.of(file))) {
                FreeTypeFontGenerator generator = new FreeTypeFontGenerator(Gdx.files.absolute(file));
                FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
                parameter.size = 23;
                title = generator.generateFont(parameter);
                generator.dispose();
                break;
            }
        }
        ownsTitleFont = title != null;
        titleFont = ownsTitleFont ? title : font;
    }

    private Optional<Texture> load(String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Показывает окно; если одно уже открыто — после него. */
    public void show(Popup shown, Answer whenClosed) {
        if (popup == null) {
            popup = shown;
            answer = whenClosed;
        } else {
            waiting.add(shown);
            waitingAnswers.add(whenClosed);
        }
    }

    /** Окно, о закрытии которого никому знать не нужно. */
    public void show(Popup shown) {
        show(shown, (closed, ok) -> { });
    }

    public boolean isOpen() {
        return popup != null;
    }

    /** Раскрывает выпадающий список открытого окна: для проверки по кадру. */
    public void openChoice(int choice) {
        openChoice = popup != null && choice >= 0 && choice < popup.choices.size() ? choice : -1;
    }

    /** Выбирает пункт открытого окна и соглашается: для проверки по кадру. */
    public void choose(int item) {
        if (popup != null && item >= 0 && item < popup.items.size()) {
            popup.activeItem = item;
            close(true);
        }
    }

    /** Открывает следующую закладку открытого окна: для проверки по кадру. */
    public void nextTab() {
        if (popup != null && popup.tabs.size() > 1) {
            popup.activeTab = (popup.activeTab + 1) % popup.tabs.size();
        }
    }

    /** Ставит набор с клавиатуры в поле открытого окна: для проверки по кадру. */
    public void focus(int field) {
        focus = popup != null && field >= 0 && field < popup.fields.size() ? field : -1;
    }

    /**
     * Знак с клавиатуры (событие {@code keyTyped}): попадает в поле ввода, если набор стоит в нём.
     * Backspace стирает последний знак; знаки, которых нет в шрифте, пропускаются.
     */
    public void typed(char character) {
        if (popup == null || focus < 0) {
            return;
        }
        Popup.Cell field = popup.fields.get(focus);
        if (character == '\b') {
            field.text = field.text.isEmpty() ? "" : field.text.substring(0, field.text.length() - 1);
        } else if (character >= ' ' && character != 127 && field.text.length() < field.max
                && font.getData().hasGlyph(character)) {
            field.text += character;
        }
    }

    private void close(boolean ok) {
        Popup closed = popup;
        Answer told = answer;
        popup = waiting.poll();
        answer = waitingAnswers.poll();
        openChoice = -1;
        focus = -1;
        dragged = -1;
        hover = NOTHING;
        pressed = NOTHING;
        sounds.ui(ok ? SoundPlayer.CLICK : SoundPlayer.CANCEL);
        told.closed(closed, ok);
    }

    /**
     * Ввод открытого окна; вызывать раз в кадр, пока {@link #isOpen}.
     *
     * @param mouseYDown   от верхнего края окна программы
     * @param leftJustDown левая кнопка мыши нажата в этом кадре
     * @param leftReleased отпущена в этом кадре
     */
    public void update(int mouseX, int mouseYDown, int screenWidth, int screenHeight, boolean leftJustDown,
                boolean leftReleased) {
        if (popup == null) {
            return;
        }
        layout(screenWidth, screenHeight);
        arrange(popup);
        hover = hit(popup, (mouseX - originX) / scale, HEIGHT - (screenHeight - mouseYDown - originY) / scale);
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            // Esc сначала сворачивает раскрытый список, потом закрывает окно.
            if (openChoice >= 0) {
                openChoice = -1;
            } else {
                close(!popup.cancellable);
            }
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ENTER) || Gdx.input.isKeyJustPressed(Input.Keys.NUMPAD_ENTER)) {
            close(true);
            return;
        }
        if (!popup.items.isEmpty()) {
            int step = (Gdx.input.isKeyJustPressed(Input.Keys.DOWN) ? 1 : 0) - (Gdx.input.isKeyJustPressed(Input.Keys.UP) ? 1 : 0);
            popup.activeItem = Math.floorMod(popup.activeItem + step, popup.items.size());
        }
        int kind = hover & ~0xFFFF;
        int index = hover & 0xFFFF;
        if (dragged >= 0) {
            // Ползунок идёт за мышью, пока кнопка не отпущена, куда бы курсор ни ушёл.
            if (Gdx.input.isButtonPressed(Input.Buttons.LEFT)) {
                Popup.Cell slider = popup.sliders.get(dragged);
                float along = ((mouseX - originX) / scale - boxX - cellX(rowOf(popup, slider), slider) - SLIDER_PAD)
                        / (SLIDER_TRACK - SLIDER_PAD);
                slider.selected = Math.max(0, Math.min(slider.max, Math.round(along * slider.max)));
            } else {
                dragged = -1;
            }
            return;
        }
        if (leftJustDown) {
            if (openChoice >= 0) {
                // Пока список раскрыт, щелчок либо выбирает его строку, либо сворачивает его.
                if (kind == OPTION) {
                    popup.choices.get(openChoice).selected = index;
                    sounds.ui(SoundPlayer.CLICK);
                }
                openChoice = -1;
                return;
            }
            pressed = kind == OK || kind == CANCEL ? hover : NOTHING;
            // Щелчок мимо поля ввода убирает из него набор.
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
                sounds.ui(SoundPlayer.CLICK);
            }
        }
        if (leftReleased) {
            boolean fired = pressed != NOTHING && pressed == hover;
            pressed = NOTHING;
            if (fired) {
                close(kind == OK);
            }
        }
    }

    /** Положение экрана 1024×768 в окне программы. */
    private void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    private float sx(float x) {
        return originX + x * scale;
    }

    private float sy(float yFromTop) {
        return originY + (HEIGHT - yFromTop) * scale;
    }

    /** Раскладывает окно: где его части и какой оно высоты. */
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
            labels = Math.max(labels, width(font, row.label));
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

    /**
     * Раскладка окна с выпадающим списком посреди текста ({@link Popup#dropdown}): текст, под ним список по
     * середине, ниже пункты; поля и кнопка — как у реплики, а не как у формы.
     */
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

    private float width(BitmapFont with, String value) {
        glyphs.setText(with, value);
        return glyphs.width;
    }

    private float paragraphHeight(String paragraph) {
        String value = paragraph.startsWith("^") ? paragraph.substring(1) : paragraph;
        if (value.isEmpty()) {
            return font.getLineHeight();
        }
        glyphs.setText(font, value, Color.WHITE, boxW - 2 * margin, Align.left, true);
        return glyphs.height + font.getLineHeight() - font.getCapHeight();
    }

    /** Левый край закладки от левого края рамки. */
    private float tabX(Popup shown, int tab) {
        float x = margin;
        for (int i = 0; i < tab; i++) {
            x += width(font, shown.tabs.get(i)) + TAB_GAP;
        }
        return x;
    }

    /** Верх строки формы от верха рамки: строки каждой закладки считаются со своей первой. */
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

    /** Левый край ячейки строки от левого края рамки. */
    private float cellX(Popup.Row row, Popup.Cell cell) {
        float x = firstCellX;
        for (Popup.Cell other : row.cells) {
            if (other == cell) {
                break;
            }
            x += other.kind != Popup.LABEL ? COMBO_W : CELL_LABEL_BEFORE + width(font, other.label) + CELL_LABEL_AFTER;
        }
        return x;
    }

    /** Строка, в которой стоит ячейка. */
    private static Popup.Row rowOf(Popup shown, Popup.Cell cell) {
        for (Popup.Row row : shown.rows) {
            if (row.cells.contains(cell)) {
                return row;
            }
        }
        throw new IllegalArgumentException("The cell is not in the popup");
    }

    /** Что в окне под точкой экрана 1024×768. */
    private int hit(Popup shown, float fx, float fy) {
        float x = fx - boxX;
        float y = fy - boxY;
        if (openChoice >= 0) {
            Popup.Cell cell = shown.choices.get(openChoice);
            Popup.Row row = rowOf(shown, cell);
            float left = cellX(row, cell);
            int option = (int) Math.floor((y - rowY(shown, row) - COMBO_H) / OPTION_STEP);
            return x >= left && x < left + COMBO_W && option >= 0 && option < cell.options.length
                    ? OPTION | option : NOTHING;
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
                if (x >= left && x < left + width(font, shown.tabs.get(tab))) {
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
            if (y >= top && y < top + CHECK && x >= CHECK_X
                    && x < CHECK_X + CHECK + 3 + width(font, shown.checkboxes.get(check))) {
                return CHECKBOX | check;
            }
        }
        return NOTHING;
    }

    /** Номер ячейки из списка (выпадающих списков, полей или ползунков) под точкой окна или -1. */
    private int cellAt(Popup shown, java.util.List<Popup.Cell> cells, float x, float y) {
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

    private float checkY(Popup shown, int check) {
        return buttonsY - (shown.checkboxes.size() - check) * CHECK_STEP;
    }

    /**
     * Открытое окно поверх уже нарисованного кадра.
     *
     * @param era эпоха игрока: строка листа с портретом советника
     */
    public void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, int era) {
        if (popup == null) {
            return;
        }
        Popup shown = popup;
        layout(screenWidth, screenHeight);
        arrange(shown);
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        batch.begin();
        batch.setColor(Color.WHITE);
        if (shown.advisor != Popup.NO_ADVISOR) {
            drawPortrait(batch, shown, era);
        }
        batch.end();
        if (borders.isEmpty()) {
            // Без листа рамки — гладкий пергамент с зелёной каймой.
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            shapes.setColor(FRAME);
            shapes.rect(sx(boxX), sy(boxY + boxH), boxW * scale, boxH * scale);
            shapes.setColor(PAPER);
            shapes.rect(sx(boxX + 2), sy(boxY + boxH - 2), (boxW - 4) * scale, (boxH - 4) * scale);
            shapes.end();
        }

        batch.begin();
        borders.ifPresent(texture -> drawFrame(batch, texture));
        batch.end();
        drawFieldsAndSliders(shapes, shown);
        batch.begin();
        if (shown.title != null) {
            titleFont.setColor(INK);
            titleFont.draw(batch, shown.title, sx(boxX), sy(boxY + TITLE_Y), boxW * scale, Align.center, false);
            titleFont.setColor(Color.WHITE);
        }
        if (shown.tabs.size() > 1) {
            for (int tab = 0; tab < shown.tabs.size(); tab++) {
                 text(batch, shown.tabs.get(tab), tabX(shown, tab), TABS_Y, 0, Align.left,
                        tab == shown.activeTab || hover == (TAB | tab) ? ACTIVE : INK);
            }
        }
        float y = textY;
        for (String paragraph : shown.text) {
            boolean middle = paragraph.startsWith("^");
            font.setColor(INK);
            font.draw(batch, middle ? paragraph.substring(1) : paragraph, sx(boxX + margin), sy(boxY + y),
                    (boxW - 2 * margin) * scale, middle ? Align.center : Align.left, true);
            y += paragraphHeight(paragraph);
        }
        font.setColor(Color.WHITE);
        for (int item = 0; item < shown.items.size(); item++) {
            float top = itemsY + item * ITEM_STEP;
            boolean active = item == shown.activeItem;
            int state = active ? 2 : hover == (ITEM | item) ? 1 : 0;
            sprite(batch, radios, margin, top - 3, 1 + state * (RADIO + 1), 1, RADIO, RADIO, active ? "(o)" : "( )");
            text(batch, shown.items.get(item), margin + RADIO + 3, top + 1, 0, Align.left, active ? ACTIVE : INK);
        }
        for (Popup.Row row : shown.rows) {
            if (row.tab != shown.activeTab) {
                continue;
            }
            float top = rowY(shown, row);
            text(batch, row.label, margin, top + 6, 0, Align.left, INK);
            for (Popup.Cell cell : row.cells) {
                float left = cellX(row, cell);
                if (cell.kind == Popup.LABEL) {
                    text(batch, cell.label, left + CELL_LABEL_BEFORE, top + 6, 0, Align.left, INK);
                } else if (cell.kind == Popup.FIELD) {
                    // Набор отмечает мигающая черта после текста.
                    boolean caret = shown.fields.indexOf(cell) == focus && System.currentTimeMillis() / 500 % 2 == 0;
                    // Длинный текст не лезет за рамку поля: видно его конец, как в поле ввода с прокруткой.
                    String typed = cell.text;
                    while (!typed.isEmpty() && width(font, typed + "|") > COMBO_W - 12) {
                        typed = typed.substring(1);
                    }
                    text(batch, typed + (caret ? "|" : ""), left + 6, top + 6, 0, Align.left, INK);
                } else if (cell.kind == Popup.SLIDER) {
                     text(batch, Integer.toString(cell.selected), left + SLIDER_TRACK + KNOB_W, top + 6,
                            COMBO_W - SLIDER_TRACK - KNOB_W, Align.center, INK);
                } else {
                    int choice = shown.choices.indexOf(cell);
                    drawCombo(batch, left, top, choice == openChoice ? 2 : hover == (CHOICE | choice) ? 1 : 0);
                    text(batch, cell.options[cell.selected], left, top + 6, COMBO_W - COMBO_BUTTON_W, Align.center, INK);
                }
            }
        }
        for (int check = 0; check < shown.checkboxes.size(); check++) {
            float top = checkY(shown, check);
            int state = shown.checked(check) ? 2 : hover == (CHECKBOX | check) ? 1 : 0;
            sprite(batch, checks, CHECK_X, top, 1 + state * (CHECK + 1), 1, CHECK, CHECK, shown.checked(check) ? "[x]" : "[ ]");
            text(batch, shown.checkboxes.get(check), CHECK_X + CHECK + 3, top + 2, 0, Align.left, INK);
        }
        sprite(batch, buttons, okX, buttonsY, 1 + buttonState(OK) * 36, 1, OK_W, BUTTON_H, "OK");
        if (shown.cancellable) {
            sprite(batch, buttons, cancelX, buttonsY, 21 + buttonState(CANCEL) * 36, 1, CANCEL_W, BUTTON_H, "X");
        }
        batch.end();

        if (openChoice >= 0) {
            drawOptions(shapes, batch, shown);
        }
    }

    /** Рамки полей ввода и дорожки с движками ползунков открытой закладки. */
    private void drawFieldsAndSliders(ShapeRenderer shapes, Popup shown) {
        if (shown.fields.isEmpty() && shown.sliders.isEmpty()) {
            return;
        }
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (Popup.Row row : shown.rows) {
            if (row.tab != shown.activeTab) {
                continue;
            }
            float top = rowY(shown, row);
            for (Popup.Cell cell : row.cells) {
                float left = boxX + cellX(row, cell);
                if (cell.kind == Popup.FIELD) {
                    int field = shown.fields.indexOf(cell);
                    shapes.setColor(field == focus ? ACTIVE : hover == (FIELD | field) ? OPTION_HOVER : FRAME);
                    shapes.rect(sx(left), sy(boxY + top + 1 + FIELD_H), COMBO_W * scale, FIELD_H * scale);
                    shapes.setColor(Color.WHITE);
                    shapes.rect(sx(left + 1), sy(boxY + top + FIELD_H), (COMBO_W - 2) * scale, (FIELD_H - 2) * scale);
                } else if (cell.kind == Popup.SLIDER) {
                    int slider = shown.sliders.indexOf(cell);
                    float middle = boxY + top + COMBO_H / 2f;
                    shapes.setColor(FRAME);
                    shapes.rect(sx(left + SLIDER_PAD), sy(middle + 1), (SLIDER_TRACK - SLIDER_PAD) * scale, 2 * scale);
                    float knob = left + SLIDER_PAD + (SLIDER_TRACK - SLIDER_PAD) * cell.selected / (float) Math.max(1, cell.max);
                    shapes.rect(sx(knob - KNOB_W / 2f), sy(middle + KNOB_H / 2f), KNOB_W * scale, KNOB_H * scale);
                    shapes.setColor(slider == dragged ? ACTIVE : hover == (SLIDER | slider) ? OPTION_HOVER : PAPER);
                    shapes.rect(sx(knob - KNOB_W / 2f + 1), sy(middle + KNOB_H / 2f - 1), (KNOB_W - 2) * scale,
                            (KNOB_H - 2) * scale);
                }
            }
        }
        shapes.end();
    }

    /** Состояние кнопки для листа: 0 — обычная, 1 — под курсором, 2 — нажата. */
    private int buttonState(int button) {
        return hover != button ? 0 : pressed == button ? 2 : 1;
    }

    private void drawPortrait(SpriteBatch batch, Popup shown, int era) {
        if (portraits[shown.advisor] == null) {
            portraits[shown.advisor] = load("Art/SmallHeads/popup" + PORTRAITS[shown.advisor] + ".pcx");
        }
        portraits[shown.advisor].ifPresent(texture -> {
            int row = Math.max(0, Math.min(era, (texture.getHeight() - PORTRAIT_TOP - PORTRAIT_SHOWN) / PORTRAIT_CELL));
            batch.draw(texture, sx(boxX + boxW - PORTRAIT_FROM_RIGHT), sy(boxY - PORTRAIT_ABOVE + PORTRAIT_SHOWN),
                    PORTRAIT_CELL * scale, PORTRAIT_SHOWN * scale, shown.mood * PORTRAIT_CELL,
                    PORTRAIT_TOP + row * PORTRAIT_CELL, PORTRAIT_CELL, PORTRAIT_SHOWN, false, false);
        });
    }

    /**
     * Пергамент на всё окно и кайма по его краю: полоски шириной {@link #BORDER} с внешних краёв
     * кусков рамки — углы как есть, стороны повторами. Без листа пергамента окно заполняет
     * средний кусок рамки.
     */
    private void drawFrame(SpriteBatch batch, Texture texture) {
        if (paper.isPresent()) {
            tile(batch, paper.get(), 0, 0, paper.get().getWidth(), paper.get().getHeight(), 0, 0, boxW, boxH);
        } else {
            tile(batch, texture, FRAME_X[1], FRAME_Y[1], FRAME_W, FRAME_H, 0, 0, boxW, boxH);
        }
        int right = FRAME_X[2] + FRAME_W - BORDER;
        int bottom = FRAME_Y[2] + FRAME_H - BORDER;
        tile(batch, texture, FRAME_X[1], FRAME_Y[0], FRAME_W, BORDER, 0, 0, boxW, BORDER);
        tile(batch, texture, FRAME_X[1], bottom, FRAME_W, BORDER, 0, boxH - BORDER, boxW, BORDER);
        tile(batch, texture, FRAME_X[0], FRAME_Y[1], BORDER, FRAME_H, 0, 0, BORDER, boxH);
        tile(batch, texture, right, FRAME_Y[1], BORDER, FRAME_H, boxW - BORDER, 0, BORDER, boxH);
        tile(batch, texture, FRAME_X[0], FRAME_Y[0], BORDER, BORDER, 0, 0, BORDER, BORDER);
        tile(batch, texture, right, FRAME_Y[0], BORDER, BORDER, boxW - BORDER, 0, BORDER, BORDER);
        tile(batch, texture, FRAME_X[0], bottom, BORDER, BORDER, 0, boxH - BORDER, BORDER, BORDER);
        tile(batch, texture, right, bottom, BORDER, BORDER, boxW - BORDER, boxH - BORDER, BORDER, BORDER);
    }

    /** Заполняет область окна ({@code x}, {@code y} — от его левого верхнего угла) повторами вырезки листа, обрезая крайние. */
    private void tile(SpriteBatch batch, Texture texture, int sourceX, int sourceY, int sourceW, int sourceH,
                      float x, float y, float width, float height) {
        for (float dy = 0; dy < height; dy += sourceH) {
            int partH = (int) Math.min(sourceH, height - dy);
            for (float dx = 0; dx < width; dx += sourceW) {
                int partW = (int) Math.min(sourceW, width - dx);
                batch.draw(texture, sx(boxX + x + dx), sy(boxY + y + dy + partH), partW * scale, partH * scale,
                        sourceX, sourceY, partW, partH, false, false);
            }
        }
    }

    /** Полоса выпадающего списка: левый и правый куски листа по краям, средний — между ними; справа кнопка. */
    private void drawCombo(SpriteBatch batch, float left, float top, int state) {
        comboBar.ifPresent(texture -> {
            float middle = COMBO_W - 2 * COMBO_PIECE;
            for (float dx = 0; dx < middle; dx += COMBO_PIECE) {
                int part = (int) Math.min(COMBO_PIECE, middle - dx);
                batch.draw(texture, sx(boxX + left + COMBO_PIECE + dx), sy(boxY + top + COMBO_H), part * scale,
                        COMBO_H * scale, 86, 0, part, COMBO_H, false, false);
            }
            batch.draw(texture, sx(boxX + left), sy(boxY + top + COMBO_H), COMBO_PIECE * scale, COMBO_H * scale,
                    1, 0, COMBO_PIECE, COMBO_H, false, false);
            batch.draw(texture, sx(boxX + left + COMBO_W - COMBO_PIECE), sy(boxY + top + COMBO_H),
                    COMBO_PIECE * scale, COMBO_H * scale, 171, 0, COMBO_PIECE, COMBO_H, false, false);
        });
         sprite(batch, comboButton, left + COMBO_W - COMBO_BUTTON_W - 2, top + 2, 1 + state * (COMBO_BUTTON_W + 1), 1,
                COMBO_BUTTON_W, COMBO_BUTTON_H, "v");
    }

    /** Строки раскрытого списка под его полосой. */
    private void drawOptions(ShapeRenderer shapes, SpriteBatch batch, Popup shown) {
        Popup.Cell cell = shown.choices.get(openChoice);
        Popup.Row row = rowOf(shown, cell);
        float left = cellX(row, cell);
        float top = rowY(shown, row) + COMBO_H;
        float height = cell.options.length * OPTION_STEP;
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(Color.BLACK);
        shapes.rect(sx(boxX + left - 1), sy(boxY + top + height + 1), (COMBO_W + 2) * scale, (height + 2) * scale);
        shapes.setColor(Color.WHITE);
        shapes.rect(sx(boxX + left), sy(boxY + top + height), COMBO_W * scale, height * scale);
        if ((hover & ~0xFFFF) == OPTION) {
            shapes.setColor(OPTION_HOVER);
            shapes.rect(sx(boxX + left), sy(boxY + top + ((hover & 0xFFFF) + 1) * OPTION_STEP), COMBO_W * scale,
                    OPTION_STEP * scale);
        }
        shapes.end();
        batch.begin();
        for (int option = 0; option < cell.options.length; option++) {
             text(batch, cell.options[option], left + 8, top + option * OPTION_STEP + 3, 0, Align.left,
                    option == cell.selected ? ACTIVE : INK);
        }
        batch.end();
    }

    /** Вырезка листа в рамке окна; без листа — подпись на её месте. */
    private void sprite(SpriteBatch batch, Optional<Texture> sheet, float x, float y, int sourceX, int sourceY,
                        int width, int height, String otherwise) {
        if (sheet.isPresent()) {
            batch.draw(sheet.get(), sx(boxX + x), sy(boxY + y + height), width * scale, height * scale, sourceX,
                    sourceY, width, height, false, false);
        } else {
            text(batch, otherwise, x, y + 2, 0, Align.left, INK);
        }
    }

    /** Строка текста; {@code x}, {@code y} — от левого верхнего угла рамки окна. */
    private void text(SpriteBatch batch, String value, float x, float y, float width, int align, Color color) {
        font.setColor(color);
        font.draw(batch, value, sx(boxX + x), sy(boxY + y), width * scale, align, false);
        font.setColor(Color.WHITE);
    }

    @Override
    public void dispose() {
        borders.ifPresent(Texture::dispose);
        paper.ifPresent(Texture::dispose);
        buttons.ifPresent(Texture::dispose);
        radios.ifPresent(Texture::dispose);
        checks.ifPresent(Texture::dispose);
        comboBar.ifPresent(Texture::dispose);
        comboButton.ifPresent(Texture::dispose);
        for (Optional<Texture> portrait : portraits) {
            if (portrait != null) {
                portrait.ifPresent(Texture::dispose);
            }
        }
        if (ownsTitleFont) {
            titleFont.dispose();
        }
    }
}
