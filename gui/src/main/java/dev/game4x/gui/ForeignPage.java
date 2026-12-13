package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Внешний советник: правители по кругу (сверху сам игрок, остальные знакомые по сторонам), между выделенными и прочими линии
 * соглашений, справа панель, где виды соглашений включают и выключают; вторая закладка — торговля. Щелчок по правителю
 * выделяет его (с Shift — добавляет к выделенным), двойной щелчок начинает переговоры.
 */
public final class ForeignPage extends AdvisorPage {
    public static final int TREATIES = 0;
    public static final int TRADES = 1;
    public static final int WAR = 0;
    public static final int PEACE = 1;
    public static final int PROTECTION = 2;
    public static final int PASSAGE = 3;
    public static final int ALLIANCE = 4;
    public static final int LOCKED = 5;
    public static final int ACTIVE = 0;
    public static final int POTENTIAL = 1;
    public static final int EMBARGO = 2;
    public static final int SLOTS = 8;
    private static final String[] TABS = {"Treaties", "Trades", "Details"};
    private static final int[] TAB_X = {6, 78, 153};
    private static final String[][] ROWS = {{"War", "Peace", "Mutual Protection", "Right of Passage", "Military Alliance",
            "Locked Alliance"}, {"Active", "Potential", "Embargo"}};
    private static final Tone[][] ROW_TONES = {{Tone.RED, Tone.BLUE, Tone.TEAL, Tone.GREEN, Tone.ORANGE, Tone.GREY},
            {Tone.BLUE, Tone.YELLOW, Tone.ORANGE}};
    private static final int[] PAIRED = {ALLIANCE, EMBARGO};
    private static final int AGAINST = 7;
    private static final int CENTER_X = 421;
    private static final int CENTER_Y = 407;
    private static final int RADIUS = 251;
    private static final int HEAD = 115;
    private static final int[] SLOT_TURN = {0, 7, 1, 6, 2, 5, 3, 4};
    private static final int PANEL_X = 737;
    private static final int PANEL_Y = 291;
    private static final int ROW_Y = 332;
    private static final int ROW_STEP = 33;
    private static final int CHECK_X = 746;
    private static final int CHECK = 15;
    private static final int SAMPLE_LEFT = 770;
    private static final int SAMPLE_RIGHT = 950;
    private static final int ALL_Y = 538;
    private static final double DOUBLE_CLICK_NANOS = 0.4e9;

    /** Правитель на месте круга: держава, подпись, настроение (0 доволен, 1 спокоен, 2 зол) и эпоха. */
    public record Head(int player, String label, int mood, int era) {
    }

    /**
     * Что показывает страница.
     *
     * @param heads   по местам круга ({@link #SLOTS}); {@code null} — место пусто
     * @param links   для каждой закладки и пары мест {@code [a][b]} (a &lt; b): бит на строку панели, что их соединяет
     * @param against то же для ordered-пар: есть ли у {@code a} с кем-то соглашение против {@code b} ({@code [tab][a][b]})
     */
    public record View(List<Head> heads, int hidden, int[][][] links, boolean[][][] against) {
        public View {
            heads = new ArrayList<>(heads);
        }
    }

    private View view = new View(new ArrayList<>(), 0, new int[2][SLOTS][SLOTS], new boolean[2][SLOTS][SLOTS]);
    /** Выделенные игроки — бит на номер игрока. */
    private long selected;
    private int tab = TREATIES;
    private final int[] shown = {1 << WAR | 1 << PEACE, 1 << ACTIVE | 1 << POTENTIAL};
    private int lastSlot = -1;
    private long lastClick;
    private boolean shift;

    public void setView(View view) {
        this.view = view;
    }

    /** Страницу открыли заново: выделен только сам игрок. */
    public void open(int player) {
        selected = 1L << player;
    }

    public void select(int player) {
        selected |= 1L << player;
    }

    public void setTab(int opened) {
        tab = opened;
    }

    public void toggle(int row) {
        shown[tab] ^= 1 << row;
    }

    public void setShift(boolean shift) {
        this.shift = shift;
    }

    private boolean isSelected(int player) {
        return (selected >>> player & 1) != 0;
    }

    private static float slotX(int slot) {
        return CENTER_X + RADIUS * (float) Math.sin(SLOT_TURN[slot] * Math.PI / 4);
    }

    private static float slotY(int slot) {
        return CENTER_Y - RADIUS * (float) Math.cos(SLOT_TURN[slot] * Math.PI / 4);
    }

    private Head head(int slot) {
        return slot < view.heads().size() ? view.heads().get(slot) : null;
    }

    private int slotAt(float x, float y) {
        for (int slot = 0; slot < SLOTS; slot++) {
            float dx = x - slotX(slot);
            float dy = y - slotY(slot);
            if (head(slot) != null && dx * dx + dy * dy <= HEAD * HEAD / 4f) {
                return slot;
            }
        }
        return -1;
    }

    private int rowAt(float x, float y) {
        int row = (int) Math.floor((y - ROW_Y) / ROW_STEP);
        return x >= CHECK_X - 2 && x < SAMPLE_RIGHT + 6 && y >= ROW_Y && row < ROWS[tab].length ? row : -1;
    }

    private static int tabAt(float x, float y) {
        return y < PANEL_Y || y >= PANEL_Y + 20 || x < PANEL_X || x >= PANEL_X + 148 ? -1 : x < PANEL_X + 74 ? TREATIES : TRADES;
    }

    @Override
    public void update(FrameInput input, AdvisorScreen.Frame frame, float x, float y, List<UiAction> actions) {
        if (!input.leftJustDown()) {
            return;
        }
        int slot = slotAt(x, y);
        long now = System.nanoTime();
        boolean twice = slot > 0 && slot == lastSlot && now - lastClick < DOUBLE_CLICK_NANOS;
        lastSlot = slot;
        lastClick = now;
        if (slot >= 0) {
            if (twice) {
                lastSlot = -1;
                actions.add(new UiAction.AdvisorTalk(head(slot).player()));
                return;
            }
            long bit = 1L << head(slot).player();
            selected = shift ? selected ^ bit : bit;
            return;
        }
        int row = rowAt(x, y);
        if (tabAt(x, y) >= 0) {
            tab = tabAt(x, y);
        } else if (row >= 0) {
            toggle(row);
        } else if (y >= ALL_Y && y < ALL_Y + 20 && x >= 740 && x < 820) {
            shown[tab] = (1 << ROWS[tab].length) - 1;
        } else if (y >= ALL_Y && y < ALL_Y + 20 && x >= 900 && x < 960) {
            shown[tab] = 0;
        }
    }

    /** Какие линии открытой закладки соединяют двоих на местах {@code a} &lt; {@code b}. */
    private int links(int a, int b) {
        int mask = view.links()[tab][a][b];
        Head first = head(a);
        Head second = head(b);
        if ((isSelected(first.player()) && view.against()[tab][a][b]) || (isSelected(second.player()) && view.against()[tab][b][a])) {
            mask |= 1 << AGAINST;
        }
        int visible = shown[tab] | ((shown[tab] >>> PAIRED[tab] & 1) << AGAINST);
        return mask & visible;
    }

    private Segment segment(AdvisorScreen.Frame frame, float x1, float y1, float x2, float y2, boolean dashed, int row) {
        // Концы — в точках экрана, чтобы рендер рисовал без пересчёта.
        Rect a = frame.r(x1, y1, 0, 0);
        Rect b = frame.r(x2, y2, 0, 0);
        return new Segment(a.x(), a.y(), b.x(), b.y(), dashed, tab, row);
    }

    @Override
    public void build(Window window, AdvisorScreen.Frame frame, float x, float y) {
        int hover = slotAt(x, y);
        for (int a = 0; a < SLOTS; a++) {
            for (int b = a + 1; b < SLOTS; b++) {
                Head first = head(a);
                Head second = head(b);
                if (first == null || second == null || !isSelected(first.player()) && !isSelected(second.player())) {
                    continue;
                }
                int links = links(a, b);
                // Несколько соглашений пары идут рядом: линии сдвинуты поперёк, вся связка — по середине.
                int count = Integer.bitCount(links);
                float nx = -(slotY(b) - slotY(a));
                float ny = slotX(b) - slotX(a);
                float length = (float) Math.sqrt(nx * nx + ny * ny);
                int index = 0;
                for (int kind = 0; kind <= AGAINST; kind++) {
                    if ((links >>> kind & 1) == 0) {
                        continue;
                    }
                    float shift = (index++ - (count - 1) / 2f) * 5;
                    window.add(segment(frame, slotX(a) + nx / length * shift, slotY(a) + ny / length * shift,
                            slotX(b) + nx / length * shift, slotY(b) + ny / length * shift, kind == PAIRED[tab],
                            kind == AGAINST ? PAIRED[tab] : kind));
                }
            }
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            Head who = head(slot);
            if (who == null) {
                continue;
            }
            if (isSelected(who.player())) {
                Picture ring = new Picture(PictureKind.SELECT_RING, 0, "", who.player(), 0, 0, 0);
                ring.setBounds(frame.r(slotX(slot) - HEAD / 2f - 4, slotY(slot) - HEAD / 2f - 4, HEAD + 8, HEAD + 8));
                window.add(ring);
            }
            Picture head = new Picture(PictureKind.LEADER_HEAD, 0, who.label(), who.player(), who.era(), 0, who.mood());
            head.setBounds(frame.r(slotX(slot) - HEAD / 2f, slotY(slot) - HEAD / 2f, HEAD, HEAD));
            window.add(head);
            // Подпись под головой, в цвете державы; у правителя под курсором — ярче.
            Label label = new Label(TextRole.ADVISOR, TextAlign.LEFT, who.label());
            label.setBounds(frame.r(slotX(slot) - HEAD / 2f, slotY(slot) + HEAD / 2f + 8, 112, 30));
            label.setWrap(true);
            label.setTone(slot == 0 ? Tone.FAINT : Tone.PLAYER);
            label.setPlayer(who.player());
            label.setHighlighted(slot == hover && slot > 0);
            window.add(label);
        }
        if (view.hidden() > 0) {
            small(window, frame, "+" + view.hidden() + " more not shown", 90, 690, 300, TextAlign.LEFT, Tone.FAINT);
        }
        Picture panel = new Picture(PictureKind.FOREIGN_PANEL, tab, "", -1, 0, 0, 0);
        panel.setBounds(frame.r(PANEL_X, PANEL_Y, 222, 236));
        window.add(panel);
        int overTab = tabAt(x, y);
        for (int i = 0; i < TABS.length; i++) {
            small(window, frame, TABS[i], PANEL_X + TAB_X[i], PANEL_Y + 4, 60, TextAlign.LEFT,
                    i == tab ? Tone.LINK : i == overTab ? Tone.NORMAL : i > TRADES ? Tone.FAINT : Tone.BLACK);
        }
        String[] names = ROWS[tab];
        int hoverRow = rowAt(x, y);
        for (int row = 0; row < names.length; row++) {
            boolean on = (shown[tab] >>> row & 1) != 0;
            float top = ROW_Y + row * ROW_STEP;
            Checkbox box = new Checkbox(true, on).forAdvisor();
            box.setBounds(frame.r(CHECK_X, top, CHECK, CHECK));
            box.setState(row == hoverRow, false);
            window.add(box);
            Label name = small(window, frame, names[row], SAMPLE_LEFT, top + 1, SAMPLE_RIGHT - SAMPLE_LEFT, TextAlign.CENTER,
                    ROW_TONES[tab][row]);
            name.setHighlighted(true);
        }
        small(window, frame, "With", SAMPLE_LEFT, ROW_Y + PAIRED[tab] * ROW_STEP + 12, 30, TextAlign.LEFT, Tone.ORANGE);
        small(window, frame, "Against", SAMPLE_RIGHT - 64, ROW_Y + PAIRED[tab] * ROW_STEP + 12, 64, TextAlign.RIGHT,
                Tone.ORANGE);
        boolean overAll = y >= ALL_Y && y < ALL_Y + 20;
        small(window, frame, "Select All", 745, ALL_Y + 2, 80, TextAlign.LEFT,
                overAll && x >= 740 && x < 820 ? Tone.LINK : Tone.BLACK);
        small(window, frame, "All Off", 880, ALL_Y + 2, 72, TextAlign.RIGHT,
                overAll && x >= 900 && x < 960 ? Tone.LINK : Tone.BLACK);
    }

    /** Образцы линий по сторонам от подписи: ширина подписей нужна, а мерить текст может только рендер. */
    @Override
    public void addMeasured(Window window, AdvisorScreen.Frame frame, Render render) {
        String[] names = ROWS[tab];
        float middle = (SAMPLE_LEFT + SAMPLE_RIGHT) / 2f;
        for (int row = 0; row < names.length; row++) {
            float y = ROW_Y + row * ROW_STEP + 8;
            float gap = render.textWidth(TextRole.ADVISOR, names[row]) / frame.scale() / 2 + 6;
            window.add(segment(frame, SAMPLE_LEFT, y, middle - gap, y, row == PAIRED[tab], row));
            window.add(segment(frame, middle + gap, y, SAMPLE_RIGHT, y, false, row));
        }
    }
}
