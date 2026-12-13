package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Экран города (раскладка Civ3, рамка 1024×768): рамка тремя полосами вокруг прозрачного окна на карту — верхняя полоса
 * прибита к верху окна, нижняя к низу, окно между ними растёт с окном; шапка с именем города, крестик и стрелки к соседним
 * городам. Карту округи под окном рисует слой карты, остальное — {@link Render}. Данные даёт контроллер ({@link View}).
 */
public final class CityScreen {
    public static final int WIDTH = 1024;
    public static final int HEIGHT = 768;
    /** Окно в рамке, сквозь которое видна карта. */
    public static final int WINDOW_TOP = 92;
    public static final int WINDOW_BOTTOM = 508;
    /** Всё, что в рамке ниже этой строки, прибито к низу окна. */
    public static final int ANCHOR_Y = 120;
    /** С такой высоты окна в пикселях рамка рисуется вдвое крупнее. */
    private static final int DOUBLE_HEIGHT = 2 * 1080;
    private static final int[] ARROW_X = {368, 608};
    private static final int ARROW_Y = 21;
    private static final int ARROW_W = 42;
    private static final int ARROW_H = 47;
    private static final int CLOSE_X = 955;
    private static final int CLOSE_Y = 16;
    private static final int CLOSE_W = 37;
    private static final int CLOSE_H = 44;
    private static final int POPULATION_UNIT = 10_000;

    /** Всё, что показывает шапка; пустая строка — не показывать. */
    public record View(String name, String founded, String gold, String population, String government, String turn,
                       boolean siblings, Plaque plaque) {
    }

    /** Карточка города в плашке: имя, размер, четыре числа, производство. */
    public record Card(int city, String name, String size, List<String> values, boolean starving, String build,
                       String buildTurns, String buildUnit, String buildBuilding, int owner, int era) {
        public Card {
            values = List.copyOf(values);
        }
    }

    /** Плашка городов владельца: шапка о державе и карточки; {@code current} — номер открытого города. */
    public record Plaque(String title, String gold, String culture, String research, List<Card> cards, int current) {
        public Plaque {
            cards = List.copyOf(cards);
        }
    }

    private boolean open;
    private View view = new View("", "", "", "", "", "", false, new Plaque("", "", "", "", List.of(), -1));
    private int listScroll;
    private float scale = 1;
    private float screenH = HEIGHT;
    private float frameX;
    private float drop;
    private boolean closePressed;

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = true;
    }

    public void close() {
        open = false;
    }

    public void setView(View view) {
        this.view = view;
        int index = -1;
        for (int i = 0; i < view.plaque().cards().size(); i++) {
            if (view.plaque().cards().get(i).city() == view.plaque().current()) {
                index = i;
            }
        }
        // Открытый город должен быть виден в плашке.
        if (index >= 0) {
            listScroll = Math.max(index - listRows() + 1, Math.min(listScroll, index));
        }
        listScroll = Math.max(0, Math.min(Math.max(0, view.plaque().cards().size() - listRows()), listScroll));
    }

    // ---- Плашка городов

    private static final int LIST_MIN = 220;
    private static final int LIST_BUILD_W = 132;
    private static final int LIST_PAD = 8;
    private static final int LIST_FIRST_ROW = 98;
    private static final int LIST_ROW = 64;
    private static final int LIST_CARD_H = 60;
    private static final int LIST_CARD_INSET = 4;
    private static final int LIST_ICON = 32;
    private static final int LIST_GRID_Y = 23;
    private static final int LIST_GRID_ROW = 17;
    private static final int LIST_GRID_COLUMNS = 2;
    private static final int LIST_GRID_ICON = 14;
    private static final int LIST_GRID_ICONS_W = 26;

    /** Ширина плашки в точках рамки: всё левое поле; уже {@link #LIST_MIN} её нет. */
    private float listWidth() {
        return frameX < LIST_MIN ? 0 : frameX;
    }

    private int listRows() {
        return Math.max(1, (int) (HEIGHT + drop - LIST_FIRST_ROW - 8) / LIST_ROW);
    }

    /** Прямоугольник плашки: её точки заданы от левого края окна, плашка прибита к верху. */
    private Rect lr(float x, float yFromTop, float width, float height) {
        return new Rect(x * scale, yFromTop * scale, width * scale, height * scale);
    }

    /** Колесо мыши над плашкой листает города. */
    public void scrollList(int amount, int mouseX) {
        if (listWidth() > 0 && mouseX < listWidth() * scale) {
            listScroll = Math.max(0, Math.min(Math.max(0, view.plaque().cards().size() - listRows()), listScroll + amount));
        }
    }

    private int cardAt(int mouseX, int mouseY) {
        float x = mouseX / scale;
        float y = mouseY / scale;
        if (listWidth() == 0 || x >= listWidth() || y < LIST_FIRST_ROW) {
            return -1;
        }
        int row = (int) (y - LIST_FIRST_ROW) / LIST_ROW;
        int index = listScroll + row;
        return row < listRows() && index < view.plaque().cards().size() ? index : -1;
    }

    private boolean overBuild(int mouseX) {
        float x = mouseX / scale;
        return listWidth() > 0 && x >= listWidth() - LIST_CARD_INSET - LIST_PAD - LIST_BUILD_W && x < listWidth();
    }

    private void addPlaque(Window window, int mouseX, int mouseY) {
        float width = listWidth();
        if (width == 0) {
            return;
        }
        Plaque plaque = view.plaque();
        Picture paper = Picture.of(PictureKind.CITY_PLAQUE);
        paper.setBounds(lr(0, 0, width, HEIGHT + drop));
        window.add(paper);
        float cardX = LIST_CARD_INSET;
        float cardW = width - 2 * LIST_CARD_INSET;
        float textX = cardX + LIST_PAD;
        float buildX = cardX + cardW - LIST_PAD - LIST_BUILD_W;
        float cellW = (buildX - 6 - textX) / LIST_GRID_COLUMNS;
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.title(), lr(textX, 9, width - 2 * LIST_PAD, 14), Tone.NORMAL));
        float lineX = textX + 24;
        float lineW = width - 2 * LIST_PAD - 24;
        window.add(icon(CityIcon.CHEST, lr(textX, 26, 16, 16)));
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.gold(), lr(lineX, 29, lineW, 14), Tone.NORMAL));
        window.add(icon(CityIcon.NOTE, lr(textX + 2, 45, 16, 16)));
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.culture(), lr(lineX, 48, lineW, 14), Tone.NORMAL));
        window.add(icon(CityIcon.FLASK, lr(textX + 4, 62, 20, 20)));
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.research(), lr(lineX, 67, lineW, 14), Tone.NORMAL));
        int hover = cardAt(mouseX, mouseY);
        boolean buildHover = overBuild(mouseX);
        CityIcon[] cellIcons = {CityIcon.FOOD, CityIcon.SHIELD, CityIcon.FLASK, CityIcon.COMMERCE};
        CityIcon[] lossIcons = {null, CityIcon.WASTE, null, CityIcon.CORRUPTION};
        int shown = Math.min(listRows(), plaque.cards().size() - listScroll);
        for (int i = 0; i < shown; i++) {
            Card card = plaque.cards().get(listScroll + i);
            float top = LIST_FIRST_ROW + i * LIST_ROW;
            Row row = new Row(RowKind.CITY_CARD);
            row.setBounds(lr(cardX, top, cardW, LIST_CARD_H));
            row.setSelected(card.city() == plaque.current());
            row.setState(listScroll + i == hover, false);
            row.setEmphasis(listScroll + i == hover && buildHover);
            window.add(row);
            float nameW = cardW - 2 * LIST_PAD - 60;
            window.add(label(TextRole.CITY, TextAlign.LEFT, card.name(), lr(textX, top + 6, nameW, 14), Tone.BLACK));
            window.add(label(TextRole.CITY, TextAlign.RIGHT, card.size(), lr(cardX + cardW - LIST_PAD - 60, top + 6, 60, 14),
                    Tone.FAINT));
            for (int cell = 0; cell < cellIcons.length; cell++) {
                float x = textX + cell % LIST_GRID_COLUMNS * cellW;
                float y = top + LIST_GRID_Y + cell / LIST_GRID_COLUMNS * LIST_GRID_ROW;
                // Одиночный значок стоит посередине места под значки, пара — что остаётся и поверх что теряется.
                if (lossIcons[cell] == null) {
                    window.add(icon(cellIcons[cell], lr(x + (LIST_GRID_ICONS_W - LIST_GRID_ICON) / 2f, y, LIST_GRID_ICON,
                            LIST_GRID_ICON)));
                } else {
                    window.add(icon(cellIcons[cell], lr(x, y, LIST_GRID_ICON, LIST_GRID_ICON)));
                    window.add(icon(lossIcons[cell], lr(x + LIST_GRID_ICONS_W - LIST_GRID_ICON, y, LIST_GRID_ICON,
                            LIST_GRID_ICON)));
                }
                window.add(label(TextRole.CITY, TextAlign.LEFT, card.values().get(cell),
                        lr(x + LIST_GRID_ICONS_W + 4, y + 2, cellW - LIST_GRID_ICONS_W - 4, 14),
                        cell == 0 && card.starving() ? Tone.ALERT : Tone.NORMAL));
            }
            // Производство как у советника: значок, справа название и под ним срок.
            float iconTop = top + LIST_GRID_Y + 1;
            float labelX = buildX + LIST_ICON + 4;
            float labelW = LIST_BUILD_W - LIST_ICON - 4;
            if (card.build().isEmpty()) {
                window.add(label(TextRole.CITY, TextAlign.LEFT, "nothing", lr(labelX, iconTop + 10, labelW, 14), Tone.FAINT));
                continue;
            }
            Picture build = !card.buildBuilding().isEmpty() ? Picture.building(card.buildBuilding(), card.owner(), card.era())
                    : Picture.unit(card.buildUnit(), card.owner());
            build.setBounds(lr(buildX, iconTop, LIST_ICON, LIST_ICON));
            window.add(build);
            window.add(label(TextRole.CITY, TextAlign.LEFT, card.build(), lr(labelX, iconTop + 3, labelW, 14), Tone.LINK));
            window.add(label(TextRole.CITY, TextAlign.LEFT, card.buildTurns(), lr(labelX, iconTop + 17, labelW, 14), Tone.LINK));
        }
    }

    private static Picture icon(CityIcon icon, Rect bounds) {
        Picture picture = Picture.cityIcon(icon);
        picture.setBounds(bounds);
        return picture;
    }

    // ---- Раскладка

    /** Пересчитывает раскладку под размер окна; вызывать перед остальными методами кадра. */
    public void layout(int screenWidth, int screenHeight) {
        scale = screenHeight >= DOUBLE_HEIGHT ? 2
                : Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        screenH = screenHeight;
        frameX = Math.max(0, screenWidth / scale - WIDTH) / 2;
        drop = Math.max(0, screenHeight / scale - HEIGHT);
    }

    /** Левый край рамки в точках экрана. */
    public float frameLeft() {
        return frameX * scale;
    }

    public float scale() {
        return scale;
    }

    /** Точка рамки, заданная от её верха, — в точке экрана (Y вниз): то, что ниже якоря, прибито к низу окна. */
    private float screenY(float yFromTop) {
        return (yFromTop >= ANCHOR_Y ? yFromTop + drop : yFromTop) * scale;
    }

    /** Прямоугольник рамки — в точках экрана. */
    public Rect r(float x, float yFromTop, float width, float height) {
        return new Rect((frameX + x) * scale, screenY(yFromTop), width * scale, height * scale);
    }

    /** Середина окна с картой на экране: сюда камера ставит город. */
    public float windowCenterX() {
        return (frameX + WIDTH / 2f) * scale;
    }

    /** Середина окна с картой по вертикали, Y вниз. */
    public float windowCenterY() {
        return (WINDOW_TOP + WINDOW_BOTTOM + drop) / 2f * scale;
    }

    /** Попадает ли точка экрана (Y вниз) в окно с картой. */
    public boolean insideWindow(int x, int y) {
        return x >= frameX * scale && x < (frameX + WIDTH) * scale && y >= WINDOW_TOP * scale
                && y < (WINDOW_BOTTOM + drop) * scale;
    }

    private static boolean inside(Rect r, int x, int y) {
        return x >= r.x() && x < r.right() && y >= r.y() && y < r.bottom();
    }

    // ---- Ввод

    /** Esc и крестик закрывают, стрелки у имени листают города. */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight) {
        List<UiAction> actions = new ArrayList<>();
        if (!open) {
            return actions;
        }
        layout(screenWidth, screenHeight);
        if (input.escape()) {
            actions.add(new UiAction.CityClose());
            return actions;
        }
        Rect close = r(CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H);
        boolean overClose = inside(close, input.mouseX(), input.mouseY());
        if (input.leftJustDown()) {
            closePressed = overClose;
        }
        if (input.leftReleased()) {
            boolean closed = closePressed && overClose;
            closePressed = false;
            if (closed) {
                actions.add(new UiAction.CityClose());
                return actions;
            }
        }
        if (input.leftJustDown() && cardAt(input.mouseX(), input.mouseY()) >= 0) {
            Card card = view.plaque().cards().get(cardAt(input.mouseX(), input.mouseY()));
            if (overBuild(input.mouseX())) {
                actions.add(new UiAction.CityProduction(card.city()));
            } else if (card.city() != view.plaque().current()) {
                actions.add(new UiAction.CityPick(card.city()));
            }
            return actions;
        }
        if (input.leftJustDown() && view.siblings()) {
            for (int arrow = 0; arrow < ARROW_X.length; arrow++) {
                if (inside(r(ARROW_X[arrow], ARROW_Y, ARROW_W, ARROW_H), input.mouseX(), input.mouseY())) {
                    actions.add(new UiAction.CityStep(arrow == 0 ? -1 : 1));
                }
            }
        }
        return actions;
    }

    // ---- Рисование

    private Label label(TextRole role, TextAlign align, String text, Rect bounds, Tone tone) {
        Label label = new Label(role, align, text);
        label.setBounds(bounds);
        label.setTone(tone);
        return label;
    }

    public void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown) {
        if (!open) {
            return;
        }
        layout(screenWidth, screenHeight);
        Window window = new Window(WindowKind.CITY);
        window.setBounds(new Rect(frameX * scale, 0, WIDTH * scale, screenHeight));
        Button close = new Button(ButtonKind.CITY_CLOSE);
        close.setBounds(r(CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H));
        close.setState(inside(close.bounds(), mouseX, mouseYDown), closePressed);
        window.add(close);
        if (view.siblings()) {
            for (int arrow = 0; arrow < ARROW_X.length; arrow++) {
                Button step = new Button(ButtonKind.CITY_STEP);
                step.setCommand(arrow == 0 ? -1 : 1);
                step.setBounds(r(ARROW_X[arrow], ARROW_Y, ARROW_W, ARROW_H));
                step.setState(inside(step.bounds(), mouseX, mouseYDown), closePressed);
                window.add(step);
            }
        }
        addPlaque(window, mouseX, mouseYDown);
        window.add(label(TextRole.CITY_TITLE, TextAlign.CENTER, view.name(), r(303, 6, 407, 24), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.CENTER, view.founded(), r(410, 33, 200, 14), Tone.FAINT));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.gold(), r(425, 48, 95, 14), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.population(), r(425, 64, 95, 14), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.government(), r(524, 48, 90, 14), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.turn(), r(524, 64, 90, 14), Tone.NORMAL));
        window.paintTree(render);
    }

    /** Население по правилу оригинала: единица на сумму 1..размер. */
    public static int population(int size) {
        return POPULATION_UNIT * size * (size + 1) / 2;
    }
}
