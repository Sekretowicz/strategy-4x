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
                       boolean siblings) {
    }

    private boolean open;
    private View view = new View("", "", "", "", "", "", false);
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
