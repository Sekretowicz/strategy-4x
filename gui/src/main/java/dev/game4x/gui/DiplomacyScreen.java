package dev.game4x.gui;

import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DealRules.Kind;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/**
 * Экран переговоров: портрет правителя, под ним разговор, после «предложить сделку» — стол торга: слева то, что может дать
 * собеседник, справа — что может дать игрок, посередине сама сделка. Раскладка — как на снимках Civ3 (экран 1024×768,
 * масштабируется и стоит по центру); она общая для всех рендеров, вид у каждого свой.
 *
 * <p>Здесь раскладка, попадания, наведение и всё, что касается одного интерфейса: раскрытие разделов, прокрутка списков,
 * то, что лежит на столе. Что значат ответы, что собеседник скажет и согласится ли — решает тот, кто экран ведёт
 * (в {@code desktop}: правила торга и ИИ), он же присылает тексты ({@link #setView}) и списки ({@link #setOffers}).
 * Ответ или другое событие игрока приходит как {@link UiAction}.
 */
public final class DiplomacyScreen {

    public static final int WIDTH = 1024;
    public static final int HEIGHT = 768;
    /** Портрет правителя в рамке листа. */
    public static final int PORTRAIT_X = 411;
    public static final int PORTRAIT_Y = 60;
    public static final int PORTRAIT_W = 200;
    public static final int PORTRAIT_H = 240;
    /** Окно разговора: шапка, реплика правителя и ответы игрока, прижатые к низу. */
    private static final int TALK_X = 297;
    private static final int TALK_Y = 326;
    private static final int TALK_W = 438;
    private static final int TALK_BOTTOM = 566;
    private static final int LINE = 17;
    /** Стол торга: верхнее окно с репликой, сама сделка, окно ответов, полоса «New | Active». */
    private static final int DEAL_X = 311;
    private static final int DEAL_Y = 438;
    private static final int DEAL_W = 411;
    private static final int DEAL_H = 102;
    private static final int DEAL_ROW = 17;
    private static final int ANSWERS_BOTTOM = 702;
    private static final int BAR_Y = 722;
    private static final int CLEAR_X = 377;
    private static final int NEW_X = 480;
    private static final int ACTIVE_X = 570;
    /** Списки сторон: левый край каждого, первая строка, ширина, сколько строк входит. */
    private static final int[] SIDE_X = {40, 790};
    private static final int SIDE_Y = 226;
    private static final int SIDE_W = 198;
    private static final int SIDE_ROWS = 22;
    /** Значки разделов: сторона и сдвиг от левого края списка у мелкого (свёрнутый раздел) и крупного (раскрытого). */
    private static final int SMALL_ICON_SIZE = 19;
    private static final int SMALL_ICON_OFFSET = 174;
    private static final int LARGE_ICON_SIZE = 38;
    private static final int LARGE_ICON_OFFSET = 164;
    /** Стрелки прокрутки списков — у внутреннего края каждого. */
    private static final int[] ARROW_X = {262, 744};
    private static final int ARROW_UP_Y = 366;
    private static final int ARROW_DOWN_Y = 590;
    private static final int ARROW_W = 26;
    private static final int ARROW_H = 24;
    private static final int ARROW_ROWS = 5;
    /** Советник справа вверху: голова и окошко с замечанием. */
    private static final int ADVISOR_X = 850;
    private static final int ADVISOR_Y = 6;
    private static final int ADVISOR_CELL = 150;
    private static final int ADVISOR_SHOWN = 108;
    private static final int SPEECH_X = 801;
    private static final int SPEECH_Y = 106;
    private static final int SPEECH_W = 207;
    private static final int SPEECH_H = 102;
    /** Разделов в списке: по числу значков листа. */
    public static final int SECTIONS = 11;

    /** В каком виде экран: закрыт, разговор, стол торга или действующие сделки пары (тот же стол, но с чужими строками). */
    public enum Mode { CLOSED, TALK, TABLE, ACTIVE }

    /** Пункт, который может дать сторона: код пункта, раздел списка и название строки. */
    public record Offer(long item, int section, String label) {
    }

    /** Ответ игрока: что он значит для ведущего экран и как написан. */
    public record Answer(int meaning, String text) {
    }

    /** Строка действующих сделок: номер сделки, пункт, сторона (0 — собеседник, 1 — игрок), сколько ходов до отмены и текст. */
    public record ActiveRow(int deal, long item, int side, int turnsLeft, String text) {
    }

    /**
     * Что экран пишет в этом кадре.
     *
     * @param title      шапка разговора: «China (Polite)»
     * @param reply      реплика собеседника
     * @param advice     замечание советника
     * @param leaderName имя правителя собеседника (подпись над его пунктами в «Active»)
     * @param otherName  название державы собеседника (заглушка портрета)
     * @param tint       цвет державы собеседника (заглушка портрета)
     * @param era        эпоха игрока: голова советника
     * @param otherPlayer номер собеседника
     * @param lastingNote заметка под столом, когда в сделке есть длящиеся пункты («…may be canceled after N turns»)
     * @param answers    ответы игрока сверху вниз
     * @param active     строки действующих сделок
     * @param headings   названия разделов каждой стороны (раздел золота — с казной)
     */
    public record View(String title, String reply, String advice, String leaderName, String otherName, float[] tint,
                       int era, int otherPlayer, String lastingNote, List<Answer> answers, List<ActiveRow> active,
                       String[][] headings) {
    }

    private Mode mode = Mode.CLOSED;
    private int me;
    private int other;
    private List<Offer>[] offers;
    private View view = new View("", "", "", "", "", new float[] {0.5f, 0.5f, 0.5f}, 0, 0, "", List.of(), List.of(),
            new String[2][SECTIONS]);
    private LongFunction<String> tableLabel = item -> "";
    private final List<Long> deal = new ArrayList<>();
    private final int[] expanded = new int[2];
    private final int[] scroll = new int[2];
    /** Рабочее место под строки списка: раздел — {@code -1 - номер}, пункт — номер в {@code offers}. */
    private final int[] rows = new int[256];
    private float originX;
    private float originY;
    private float scale = 1;

    @SuppressWarnings("unchecked")
    public DiplomacyScreen() {
        offers = new List[] {List.of(), List.of()};
    }

    // ---- Состояние, которым управляет ведущий экран

    /** Открывает экран разговором игрока {@code me} с {@code other}; списки и стол пусты. */
    public void open(int me, int other) {
        this.me = me;
        this.other = other;
        mode = Mode.TALK;
        deal.clear();
        expanded[0] = expanded[1] = 0;
        scroll[0] = scroll[1] = 0;
    }

    public void close() {
        mode = Mode.CLOSED;
    }

    public boolean isOpen() {
        return mode != Mode.CLOSED;
    }

    public Mode mode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    /** Что может дать сторона: 0 — собеседник (слева), 1 — игрок (справа). */
    public void setOffers(int side, List<Offer> offered) {
        offers[side] = List.copyOf(offered);
    }

    public Offer offer(int side, int index) {
        return offers[side].get(index);
    }

    public int offerCount(int side) {
        return offers[side].size();
    }

    public void setView(View view) {
        this.view = view;
    }

    /** Как пункт называется на столе. */
    public void setTableLabel(LongFunction<String> tableLabel) {
        this.tableLabel = tableLabel;
    }

    /** Раскрывает раздел списка стороны (0 — собеседника, 1 — игрока). */
    public void expand(int side, int section) {
        expanded[side] |= 1 << section;
    }

    // ---- Стол

    public long[] deal() {
        long[] items = new long[deal.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = deal.get(i);
        }
        return items;
    }

    public int dealSize() {
        return deal.size();
    }

    public long dealItem(int index) {
        return deal.get(index);
    }

    public void setDeal(long[] items) {
        deal.clear();
        for (long item : items) {
            deal.add(item);
        }
    }

    public void clearDeal() {
        deal.clear();
    }

    public void addDeal(long item) {
        deal.add(item);
    }

    public void replaceDeal(int index, long item) {
        deal.set(index, item);
    }

    /** Лежит ли уже на столе такой же пункт: обоюдное соглашение — с любой стороны. */
    public boolean onTable(long item) {
        Kind kind = DealRules.kind(item);
        for (long placed : deal) {
            if (DealRules.kind(placed) == kind && DealRules.arg(placed) == DealRules.arg(item)
                    && (kind.mutual() || DealRules.giver(placed) == DealRules.giver(item))) {
                return true;
            }
        }
        return false;
    }

    // ---- Раскладка

    private void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    /** Прямоугольник в точках фона 1024×768 → точки экрана. */
    private Rect r(float x, float yFromTop, float width, float height) {
        return new Rect(originX + x * scale, originY + yFromTop * scale, width * scale, height * scale);
    }

    private float fx(int mouseX) {
        return (mouseX - originX) / scale;
    }

    private float fy(int mouseYDown) {
        return (mouseYDown - originY) / scale;
    }

    private int answersBottom() {
        return mode == Mode.TALK ? TALK_BOTTOM : ANSWERS_BOTTOM;
    }

    private int answerAt(float fx, float fy) {
        int count = view.answers().size();
        int top = answersBottom() - 12 - count * LINE;
        int row = (int) Math.floor((fy - top) / LINE);
        return fx >= TALK_X && fx < TALK_X + TALK_W && fy >= top && row < count ? row : -1;
    }

    private boolean overBar(float fy) {
        return fy >= BAR_Y - 6 && fy < BAR_Y + 22;
    }

    private static boolean inNew(float fx) {
        return fx >= NEW_X - 8 && fx < NEW_X + 44;
    }

    private static boolean inActive(float fx) {
        return fx >= ACTIVE_X - 8 && fx < ACTIVE_X + 56;
    }

    private static boolean inClear(float fx) {
        return fx >= CLEAR_X - 8 && fx < CLEAR_X + 84;
    }

    /**
     * Строки списка стороны в {@link #rows}: разделы, в которых есть пункты, и под раскрытыми — их пункты.
     *
     * @return сколько строк
     */
    private int listRows(int side) {
        int count = 0;
        for (int section = 0; section < SECTIONS; section++) {
            boolean header = false;
            for (int i = 0; i < offers[side].size() && count < rows.length - 1; i++) {
                if (offers[side].get(i).section() != section) {
                    continue;
                }
                if (!header) {
                    rows[count++] = -1 - section;
                    header = true;
                }
                if ((expanded[side] >>> section & 1) != 0) {
                    rows[count++] = i;
                }
            }
        }
        return count;
    }

    /** Строка списка стороны под точкой фона или -1; сами строки — в {@link #rows} после вызова. */
    private int listRowAt(int side, float fx, float fy) {
        int count = listRows(side);
        int row = (int) Math.floor((fy - SIDE_Y) / LINE) + scroll[side];
        return fx >= SIDE_X[side] && fx < SIDE_X[side] + SIDE_W && fy >= SIDE_Y && row < count
                && row - scroll[side] < SIDE_ROWS ? row : -1;
    }

    /** Пункт на столе под точкой фона (номер в {@link #deal}) или -1. */
    private int dealItemAt(float fx, float fy) {
        if (mode != Mode.TABLE || fy < DEAL_Y + 5 || fx < DEAL_X || fx >= DEAL_X + DEAL_W) {
            return -1;
        }
        int giver = fx < DEAL_X + DEAL_W / 2f ? other : me;
        // Первая строка стола — подписи «We Want» и «We Offer».
        int row = (int) Math.floor((fy - DEAL_Y - 5) / DEAL_ROW) - 1;
        if (row < 0) {
            return -1;
        }
        for (int i = 0; i < deal.size(); i++) {
            if (DealRules.giver(deal.get(i)) == giver && row-- == 0) {
                return i;
            }
        }
        return -1;
    }

    /** Строка действующих сделок под точкой фона (номер в {@code view.active}) или -1. */
    private int activeRowAt(float fx, float fy) {
        int row = (int) Math.floor((fy - DEAL_Y - 5) / DEAL_ROW) - 1;
        if (row < 0 || fx < DEAL_X || fx >= DEAL_X + DEAL_W) {
            return -1;
        }
        int side = fx < DEAL_X + DEAL_W / 2f ? 0 : 1;
        List<ActiveRow> active = view.active();
        for (int i = 0; i < active.size(); i++) {
            if (active.get(i).side() == side && row-- == 0) {
                return i;
            }
        }
        return -1;
    }

    /** Стрелка прокрутки под точкой фона: сторона и направление в {@code {side, direction}} или {@code null}. */
    private int[] arrowAt(float fx, float fy) {
        for (int side = 0; side < 2; side++) {
            if (fx >= ARROW_X[side] && fx < ARROW_X[side] + ARROW_W) {
                if (fy >= ARROW_UP_Y && fy < ARROW_UP_Y + ARROW_H && scroll[side] > 0) {
                    return new int[] {side, -1};
                }
                if (fy >= ARROW_DOWN_Y && fy < ARROW_DOWN_Y + ARROW_H && listRows(side) - scroll[side] > SIDE_ROWS) {
                    return new int[] {side, 1};
                }
            }
        }
        return null;
    }

    private void scrollBy(int side, int amount) {
        scroll[side] = Math.max(0, Math.min(Math.max(0, listRows(side) - SIDE_ROWS), scroll[side] + amount));
    }

    /** Колесо мыши листает список стороны под курсором. */
    public void scroll(int amount, int mouseX, int screenWidth, int screenHeight) {
        if (mode != Mode.TABLE) {
            return;
        }
        layout(screenWidth, screenHeight);
        scrollBy(fx(mouseX) < WIDTH / 2f ? 0 : 1, amount);
    }

    private static boolean isGold(long item) {
        Kind kind = DealRules.kind(item);
        return kind == Kind.GOLD || kind == Kind.GOLD_PER_TURN;
    }

    // ---- Ввод

    /**
     * Разбирает ввод кадра: Esc — назад, левый щелчок — ответ, полоса «New | Active | Clear Table», действующие сделки, стрелки,
     * пункты стола (убрать) и списки (раскрыть раздел, положить пункт); правый щелчок — исправить золото на столе. Что можно
     * разобрать самим (раскрыть раздел, положить пункт, листать), делается здесь; остальное уходит как {@link UiAction}.
     */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight) {
        List<UiAction> actions = new ArrayList<>();
        if (mode == Mode.CLOSED) {
            return actions;
        }
        layout(screenWidth, screenHeight);
        if (input.escape()) {
            actions.add(new UiAction.DialogBack());
            return actions;
        }
        float x = fx(input.mouseX());
        float y = fy(input.mouseY());
        if (input.leftJustDown()) {
            click(x, y, actions);
        } else if (input.rightJustDown()) {
            int placed = dealItemAt(x, y);
            if (placed >= 0 && isGold(deal.get(placed))) {
                actions.add(new UiAction.DialogGoldEdit(placed));
            }
        }
        return actions;
    }

    private void click(float x, float y, List<UiAction> actions) {
        int said = answerAt(x, y);
        if (said >= 0) {
            actions.add(new UiAction.DialogAnswer(view.answers().get(said).meaning()));
            return;
        }
        if (mode == Mode.TALK) {
            return;
        }
        if (overBar(y)) {
            if (mode == Mode.TABLE && inClear(x)) {
                deal.clear();
                actions.add(new UiAction.DialogClearTable());
            } else if (inNew(x)) {
                mode = Mode.TABLE;
            } else if (inActive(x)) {
                mode = Mode.ACTIVE;
            }
            return;
        }
        if (mode == Mode.ACTIVE) {
            int row = activeRowAt(x, y);
            if (row >= 0 && view.active().get(row).turnsLeft() == 0) {
                actions.add(new UiAction.DialogRenegotiate(view.active().get(row).deal()));
            }
            return;
        }
        int[] arrow = arrowAt(x, y);
        if (arrow != null) {
            scrollBy(arrow[0], arrow[1] * ARROW_ROWS);
            return;
        }
        int placed = dealItemAt(x, y);
        if (placed >= 0) {
            deal.remove(placed);
            return;
        }
        for (int side = 0; side < 2; side++) {
            int row = listRowAt(side, x, y);
            if (row < 0) {
                continue;
            }
            if (rows[row] < 0) {
                expanded[side] ^= 1 << (-1 - rows[row]);
                scroll[side] = Math.min(scroll[side], Math.max(0, listRows(side) - SIDE_ROWS));
            } else {
                long item = offers[side].get(rows[row]).item();
                if (isGold(item)) {
                    actions.add(new UiAction.DialogGoldOffer(item));
                } else if (!onTable(item)) {
                    deal.add(item);
                }
            }
            return;
        }
    }

    // ---- Рисование

    private Label label(TextRole role, TextAlign align, String text, Rect bounds) {
        Label label = new Label(role, align, text);
        label.setBounds(bounds);
        return label;
    }

    /**
     * Рисует экран рендером. Наведение считается по курсору.
     *
     * @param blocked над экраном открыто другое окно (сумма золота): строки под курсором не подсвечиваются
     */
    public void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown, boolean blocked) {
        if (mode == Mode.CLOSED) {
            return;
        }
        layout(screenWidth, screenHeight);
        float x = fx(mouseX);
        float y = fy(mouseYDown);
        boolean table = mode != Mode.TALK;
        boolean active = mode == Mode.ACTIVE;
        Window window = new Window(table ? WindowKind.DIPLOMACY_TABLE : WindowKind.DIPLOMACY_TALK);
        window.setBounds(r(0, 0, WIDTH, HEIGHT));
        addPanels(window, table);
        Portrait portrait = new Portrait(view.otherPlayer(), view.otherName(), view.tint());
        portrait.setBounds(r(PORTRAIT_X, PORTRAIT_Y, PORTRAIT_W, PORTRAIT_H));
        window.add(portrait);
        Advisor advisor = new Advisor(view.era(), r(SPEECH_X, SPEECH_Y, SPEECH_W, SPEECH_H), view.advice());
        advisor.setBounds(r(ADVISOR_X, ADVISOR_Y, ADVISOR_CELL, ADVISOR_SHOWN));
        window.add(advisor);
        window.add(label(TextRole.DIALOG_SPEECH, TextAlign.CENTER, view.title(), r(TALK_X, TALK_Y + 6, TALK_W, LINE)));
        Label reply = label(TextRole.DIALOG_SPEECH, TextAlign.LEFT, view.reply(),
                r(TALK_X + 6, TALK_Y + 22, TALK_W - 12, 4 * LINE));
        reply.setWrap(true);
        window.add(reply);
        int count = view.answers().size();
        int hover = blocked ? -1 : answerAt(x, y);
        int top = answersBottom() - 12 - count * LINE;
        for (int i = 0; i < count; i++) {
            Label answer = label(TextRole.DIALOG_CHOICE, TextAlign.LEFT, view.answers().get(i).text(),
                    r(TALK_X + 6, top + i * LINE + 2, TALK_W - 12, LINE));
            answer.setState(i == hover, false);
            window.add(answer);
        }
        if (table) {
            addTable(window, x, y, blocked, active);
        }
        window.paintTree(render);
    }

    /** Рамки окон для рендера, у которого фон не листом: разговор — одно окно, стол — реплика, сделка, ответы и два списка. */
    private void addPanels(Window window, boolean table) {
        int count = view.answers().size();
        int top = answersBottom() - 12 - count * LINE;
        if (!table) {
            window.add(box(TALK_X - 6, TALK_Y - 2, TALK_W + 12, TALK_BOTTOM - TALK_Y + 6));
        } else {
            window.add(box(TALK_X - 6, TALK_Y - 2, TALK_W + 12, DEAL_Y - TALK_Y - 8));
            window.add(box(DEAL_X - 4, DEAL_Y - 2, DEAL_W + 8, DEAL_H + 4));
            window.add(box(TALK_X - 6, top - 4, TALK_W + 12, ANSWERS_BOTTOM - top + 6));
            window.add(box(SIDE_X[0] - 4, SIDE_Y - 4, SIDE_W + 8, SIDE_ROWS * LINE + 8));
            window.add(box(SIDE_X[1] - 4, SIDE_Y - 4, SIDE_W + 8, SIDE_ROWS * LINE + 8));
        }
    }

    private Panel box(int x, int y, int w, int h) {
        Panel box = new Panel(PanelKind.DIALOG_BOX);
        box.setBounds(r(x, y, w, h));
        return box;
    }

    private void addTable(Window window, float x, float y, boolean blocked, boolean active) {
        boolean bar = overBar(y);
        Label newLink = label(TextRole.DIALOG_LINK, TextAlign.LEFT, "New", r(NEW_X, BAR_Y, 40, LINE));
        newLink.setHighlighted(mode == Mode.TABLE);
        newLink.setState(bar && inNew(x), false);
        window.add(newLink);
        Label activeLink = label(TextRole.DIALOG_LINK, TextAlign.LEFT, "Active", r(ACTIVE_X, BAR_Y, 50, LINE));
        activeLink.setHighlighted(active);
        activeLink.setState(bar && inActive(x), false);
        window.add(activeLink);
        // Что игрок получает — слева, что отдаёт — справа: подписи стоят всегда; у действующих сделок они другие.
        window.add(label(TextRole.DIALOG_HEADING, TextAlign.LEFT, active ? view.leaderName() + " Gives" : "We Want",
                r(DEAL_X + 6, DEAL_Y + 5, DEAL_W / 2f - 12, LINE)));
        window.add(label(TextRole.DIALOG_HEADING, TextAlign.RIGHT, active ? "We Give" : "We Offer",
                r(DEAL_X + DEAL_W / 2f + 6, DEAL_Y + 5, DEAL_W / 2f - 12, LINE)));
        boolean lasting = false;
        for (long item : deal) {
            lasting |= DealRules.kind(item).lasting();
        }
        if (active) {
            addActive(window, x, y, blocked);
        } else {
            Label clear = label(TextRole.DIALOG_LINK, TextAlign.LEFT, "Clear Table", r(CLEAR_X, BAR_Y, 90, LINE));
            clear.setState(bar && inClear(x), false);
            window.add(clear);
        }
        if (lasting && !active) {
            window.add(label(TextRole.DIALOG_NOTE, TextAlign.CENTER, view.lastingNote(),
                    r(TALK_X, DEAL_Y + DEAL_H + 22, TALK_W, LINE)));
        }
        for (int side = 0; side < 2; side++) {
            addSide(window, side, x, y, blocked, active);
        }
        if (active) {
            return;
        }
        int hover = blocked ? -1 : dealItemAt(x, y);
        int[] row = new int[2];
        for (int i = 0; i < deal.size(); i++) {
            int side = DealRules.giver(deal.get(i)) == me ? 1 : 0;
            Label placed = label(TextRole.DIALOG_ROW, side == 0 ? TextAlign.LEFT : TextAlign.RIGHT,
                    tableLabel.apply(deal.get(i)),
                    r(DEAL_X + 6 + side * DEAL_W / 2f, DEAL_Y + 5 + ++row[side] * DEAL_ROW, DEAL_W / 2f - 12, DEAL_ROW));
            placed.setState(i == hover, false);
            window.add(placed);
        }
    }

    private void addSide(Window window, int side, float x, float y, boolean blocked, boolean active) {
        // При действующих сделках списки сторон серые: класть на стол нечего.
        int hover = active || blocked ? -1 : listRowAt(side, x, y);
        int count = listRows(side);
        for (int shown = 0; shown < SIDE_ROWS && shown + scroll[side] < count; shown++) {
            int row = shown + scroll[side];
            float rowY = SIDE_Y + shown * LINE;
            if (rows[row] < 0) {
                int section = -1 - rows[row];
                String[] headings = view.headings()[side];
                String name = section < headings.length ? headings[section] : "";
                // Раздел, из которого всё уже на столе, — бледный.
                boolean spent = true;
                for (Offer offer : offers[side]) {
                    spent &= offer.section() != section || onTable(offer.item());
                }
                Label header = label(TextRole.DIALOG_ROW, TextAlign.LEFT, name,
                        r(SIDE_X[side] + 4, rowY + 1, SMALL_ICON_OFFSET - 6, LINE));
                header.setState(row == hover, false);
                header.setDimmed(active || spent && row != hover);
                window.add(header);
                // Раскрытый раздел — с крупным значком, он занимает и строку первого пункта.
                boolean large = (expanded[side] >>> section & 1) != 0;
                int size = large ? LARGE_ICON_SIZE : SMALL_ICON_SIZE;
                Icon icon = new Icon(section, large);
                icon.setBounds(r(SIDE_X[side] + (large ? LARGE_ICON_OFFSET : SMALL_ICON_OFFSET), rowY - 1, size, size));
                window.add(icon);
            } else {
                Offer offer = offers[side].get(rows[row]);
                Label item = label(TextRole.DIALOG_ROW, TextAlign.LEFT, offer.label(),
                        r(SIDE_X[side] + 14, rowY + 1, SMALL_ICON_OFFSET - 26, LINE));
                item.setState(row == hover, false);
                item.setDimmed(active || onTable(offer.item()));
                window.add(item);
            }
        }
        if (scroll[side] > 0) {
            Button up = new Button(ButtonKind.ARROW_UP);
            up.setBounds(r(ARROW_X[side], ARROW_UP_Y, ARROW_W, ARROW_H));
            window.add(up);
        }
        if (count - scroll[side] > SIDE_ROWS) {
            Button down = new Button(ButtonKind.ARROW_DOWN);
            down.setBounds(r(ARROW_X[side], ARROW_DOWN_Y, ARROW_W, ARROW_H));
            window.add(down);
        }
    }

    /**
     * Действующие сделки пары: пока сделка обязательна, перед пунктом в скобках — сколько ходов осталось, и он серый;
     * отслужившую срок можно щёлкнуть — отменить и перезаключить.
     */
    private void addActive(Window window, float x, float y, boolean blocked) {
        int hover = blocked ? -1 : activeRowAt(x, y);
        int[] row = new int[2];
        List<ActiveRow> active = view.active();
        for (int i = 0; i < active.size(); i++) {
            ActiveRow entry = active.get(i);
            int side = entry.side();
            Label line = label(TextRole.DIALOG_ROW, side == 0 ? TextAlign.LEFT : TextAlign.RIGHT, entry.text(),
                    r(DEAL_X + 6 + side * DEAL_W / 2f, DEAL_Y + 5 + ++row[side] * DEAL_ROW, DEAL_W / 2f - 12, DEAL_ROW));
            line.setState(i == hover, false);
            line.setDimmed(entry.turnsLeft() > 0);
            window.add(line);
        }
    }
}
