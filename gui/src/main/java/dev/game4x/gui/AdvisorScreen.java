package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Экраны советников (раскладка Civ3, 1024×768): оболочка — фон по виду советника, столбик голов-закладок слева, голова
 * с репликой справа вверху, крестик. Что внутри, рисует и разбирает страница ({@link AdvisorPage}); данные страницам
 * дают контроллеры в {@code desktop}. Рисует {@link Render}: Civ3 листами, своя графика кодом.
 */
public final class AdvisorScreen {
    public static final int WIDTH = 1024;
    public static final int HEIGHT = 768;
    public static final int NONE = -1;
    public static final int DOMESTIC = 0;
    public static final int TRADE = 1;
    public static final int MILITARY = 2;
    public static final int FOREIGN = 3;
    public static final int CULTURE = 4;
    public static final int SCIENCE = 5;
    public static final int KINDS = 6;
    private static final String[] TITLES = {"DOMESTIC ADVISOR", "TRADE ADVISOR", "MILITARY ADVISOR", "FOREIGN ADVISOR",
            "CULTURAL ADVISOR", "SCIENCE ADVISOR"};

    private static final int CLOSE_X = 975;
    private static final int CLOSE_Y = 726;
    private static final int CLOSE_W = 28;
    private static final int CLOSE_H = 34;
    private static final int TAB_X = 6;
    private static final int TAB_Y = 242;
    private static final int TAB_STEP = 62;
    private static final int TAB_SIZE = 56;
    private static final int FACE_X = 850;
    private static final int FACE_Y = 6;
    private static final int FACE_W = 150;
    private static final int FACE_H = 108;
    private static final int SPEECH_X = 801;
    private static final int SPEECH_Y = 106;
    private static final int SPEECH_W = 207;
    private static final int SPEECH_H = 132;

    /** Что видно оболочке: какая реплика и какое лицо у советника и в какой эпохе игрок. */
    public record Face(int mood, int era, String remark) {
    }

    private int kind = NONE;
    private final AdvisorPage[] pages = new AdvisorPage[KINDS];
    private Face face = new Face(0, 0, "");
    private int tipShown = -1;
    private float tipAtX;
    private float tipAtY;
    private boolean pediaHover;
    private float originX;
    private float originY;
    private float scale = 1;

    public void setPage(int advisor, AdvisorPage page) {
        pages[advisor] = page;
    }

    public AdvisorPage page(int advisor) {
        return pages[advisor];
    }

    public boolean isOpen() {
        return kind != NONE;
    }

    public int kind() {
        return kind;
    }

    public void open(int advisor) {
        kind = advisor;
    }

    public void close() {
        kind = NONE;
    }

    /** Shift зажат: щелчок по правителю у внешнего советника добавляет его к выделенным. */
    public void setShift(boolean shift) {
        if (pages[FOREIGN] instanceof ForeignPage foreign) {
            foreign.setShift(shift);
        }
    }

    public void setFace(Face face) {
        this.face = face;
    }

    /** Над местом с подписью ли курсор: оболочка ставит указатель цивилопедии. */
    public boolean pediaHover() {
        return kind != NONE && pediaHover;
    }

    /**
     * Подпись места под курсором — белая табличка в тонкой рамке: встаёт чуть выше точки, где курсор вошёл в это место, и
     * стоит там, пока он его не покинет.
     */
    private void addTip(Window window, Frame frame, AdvisorPage page, float x, float y, Render render) {
        int found = -1;
        List<AdvisorPage.TipZone> zones = page.tips();
        for (int i = 0; i < zones.size(); i++) {
            AdvisorPage.TipZone zone = zones.get(i);
            if (inside(x, y, zone.x(), zone.y(), zone.width(), zone.height())) {
                found = i;
            }
        }
        if (found != tipShown) {
            tipShown = found;
            tipAtX = x;
            tipAtY = y;
        }
        pediaHover = found >= 0;
        if (found < 0) {
            return;
        }
        String text = zones.get(found).text();
        float width = render.textWidth(TextRole.ADVISOR, text) / frame.scale() + 8;
        float left = Math.max(70, Math.min(WIDTH - 70 - width, tipAtX - 45));
        Tooltip tip = new Tooltip(text);
        tip.setBounds(frame.r(left, tipAtY - 22, width, 15));
        window.add(tip);
    }

    // ---- Раскладка (используют и страницы)

    void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    public Frame frame() {
        return new Frame(originX, originY, scale);
    }

    /** Преобразование точек фона 1024×768 в точки экрана и обратно. */
    public record Frame(float originX, float originY, float scale) {
        public Rect r(float x, float yFromTop, float width, float height) {
            return new Rect(originX + x * scale, originY + yFromTop * scale, width * scale, height * scale);
        }

        public float fx(int mouseX) {
            return (mouseX - originX) / scale;
        }

        public float fy(int mouseYDown) {
            return (mouseYDown - originY) / scale;
        }
    }

    public static boolean inside(float x, float y, float left, float top, float width, float height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    // ---- Ввод

    /**
     * Разбирает ввод кадра: крестик и Esc закрывают, голова слева открывает советника, остальное — страница.
     * Страница сообщает действия сама; «раскрыть другого советника» оболочка делает сама через {@link UiAction.AdvisorOpen}.
     */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight) {
        List<UiAction> actions = new ArrayList<>();
        if (kind == NONE) {
            return actions;
        }
        layout(screenWidth, screenHeight);
        Frame frame = frame();
        if (input.escape()) {
            actions.add(new UiAction.AdvisorClose());
            return actions;
        }
        float x = frame.fx(input.mouseX());
        float y = frame.fy(input.mouseY());
        if (input.leftJustDown()) {
            if (inside(x, y, CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H)) {
                actions.add(new UiAction.AdvisorClose());
                return actions;
            }
            for (int tab = 0; tab < KINDS; tab++) {
                if (inside(x, y, TAB_X, TAB_Y + tab * TAB_STEP, TAB_SIZE, TAB_SIZE)) {
                    actions.add(new UiAction.AdvisorOpen(tab));
                    return actions;
                }
            }
        }
        AdvisorPage page = pages[kind];
        if (page != null) {
            page.update(input, frame, x, y, actions);
        }
        return actions;
    }

    /** Колесо мыши: листает страницу. */
    public void scroll(int amount, int mouseX, int screenWidth, int screenHeight) {
        if (kind == NONE || pages[kind] == null) {
            return;
        }
        layout(screenWidth, screenHeight);
        pages[kind].scroll(amount, frame().fx(mouseX));
    }

    // ---- Рисование

    public void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown) {
        if (kind == NONE) {
            return;
        }
        layout(screenWidth, screenHeight);
        Frame frame = frame();
        float x = frame.fx(mouseX);
        float y = frame.fy(mouseYDown);
        Window window = new Window(WindowKind.ADVISOR);
        AdvisorPage page = pages[kind];
        window.setVariant(kind, page == null ? 0 : page.backgroundVariant());
        window.setBounds(frame.r(0, 0, WIDTH, HEIGHT));
        Label title = new Label(TextRole.SCREEN_TITLE, TextAlign.CENTER, TITLES[kind]);
        title.setBounds(frame.r(0, 18, WIDTH, 30));
        window.add(title);
        for (int tab = 0; tab < KINDS; tab++) {
            Button head = new Button(ButtonKind.ADVISOR_TAB);
            head.setCommand(tab);
            head.setHighlighted(tab == kind);
            head.setBounds(frame.r(TAB_X, TAB_Y + tab * TAB_STEP, TAB_SIZE, TAB_SIZE));
            head.setState(inside(x, y, TAB_X, TAB_Y + tab * TAB_STEP, TAB_SIZE, TAB_SIZE), false);
            window.add(head);
        }
        Button exit = new Button(ButtonKind.ADVISOR_EXIT);
        exit.setBounds(frame.r(CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H));
        exit.setState(inside(x, y, CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H), false);
        window.add(exit);
        AdvisorFace advisorFace = new AdvisorFace(kind, face.mood(), face.era(), face.remark(),
                frame.r(SPEECH_X, SPEECH_Y, SPEECH_W, SPEECH_H));
        advisorFace.setBounds(frame.r(FACE_X, FACE_Y, FACE_W, FACE_H));
        window.add(advisorFace);
        if (page != null) {
            page.clearTips();
            page.build(window, frame, x, y);
            page.addMeasured(window, frame, render);
            addTip(window, frame, page, x, y, render);
        }
        window.paintTree(render);
    }
}
