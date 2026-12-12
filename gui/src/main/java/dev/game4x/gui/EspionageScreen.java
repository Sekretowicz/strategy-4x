package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Экран шпионажа по раскладке Civ3 (Play the World, 1024×768, как у переговоров): слева знакомые державы, посередине вид
 * миссии, миссии и «активы», справа города выбранной державы, «Operational Costs», режим риска, «Execute» и «Cancel». Игру
 * (правила шпионажа, кубики, причины отказа) ведёт контроллер в {@code desktop}: он каждый кадр отдаёт {@link View}, экран
 * разбирает ввод в {@link UiAction} и сам листает списки. Рисует {@link Render}: Civ3 листами, своя графика кодом.
 */
public final class EspionageScreen {
    public static final int WIDTH = 1024;
    public static final int HEIGHT = 768;
    public static final int CIV_X = 54;
    public static final int CIV_Y = 92;
    public static final int CIV_STEP = 58;
    public static final int CIV_ROWS = 10;
    public static final int CIV_W = 321;
    public static final int CIV_H = 48;
    /** Значок державы и имя в строке; значки шпиона и посольства (места от угла строки). */
    public static final int FLAG_X = 3;
    public static final int FLAG_Y = 8;
    public static final int FLAG_H = 32;
    public static final int NAME_X = 58;
    public static final int NAME_Y = 17;
    public static final int SPY_X = 226;
    public static final int EMBASSY_X = 254;
    public static final int ICON_Y = 14;
    private static final int SCROLL_X = 12;
    private static final int SCROLL_W = 30;
    private static final int SCROLL_TOP = 94;
    private static final int SCROLL_BOTTOM = 688;
    private static final int ARROW_W = 26;
    private static final int ARROW_H = 24;
    public static final int BAR_W = 256;
    public static final int BAR_H = 24;
    public static final int BOX_W = 24;
    public static final int BOX_H = 23;
    private static final int MID_X = 395;
    private static final int TYPE_Y = 90;
    private static final int TYPE_BOX_Y = 107;
    private static final int[] TYPE_BOX_X = {403, 527};
    private static final int MISSIONS_Y = 137;
    private static final int MISSION_Y = 161;
    private static final int MISSION_STEP = 32;
    private static final int MISSION_BOX_X = 402;
    private static final int LABEL_X = 30;
    private static final int ASSETS_Y = 504;
    private static final int TREASURY_X = 401;
    private static final int TREASURY_Y = 546;
    private static final int TREASURY_W = 212;
    private static final int ASSET_LINES_Y = 576;
    private static final int ASSET_STEP = 23;
    private static final int RIGHT_X = 713;
    private static final int CITY_X = 717;
    private static final int CITY_Y = 107;
    private static final int CITY_STEP = 24;
    public static final int CITY_ROWS = 13;
    private static final int CITY_ARROW_X = 976;
    private static final int COSTS_Y = 500;
    private static final int RISK_BOX_X = 728;
    private static final int RISK_Y = 526;
    private static final int RISK_STEP = 32;
    private static final int EXECUTE_Y = 640;
    private static final int[] ACTION_BOX_X = {728, 858};
    private static final int EXIT_Y = 730;
    private static final int OK_X = 960;
    private static final int OK_W = 19;
    private static final int CANCEL_X = 996;
    private static final int CANCEL_W = 15;
    private static final int EXIT_H = 19;
    private static final int STATUS_Y = 692;
    private static final int LINE = 20;

    /** Держава в списке слева. */
    public record Civ(int player, String name, boolean embassy, boolean spy) {
    }

    /** Миссия в списке посередине: {@code hint} — описание, если открыта, иначе причина закрытия. */
    public record Mission(String name, boolean open, boolean selected, String hint) {
    }

    /**
     * Всё, что экран показывает; контроллер собирает новое каждый кадр.
     *
     * @param target    номер выбранной державы в {@code civs} или -1
     * @param city      номер выбранного города в {@code cities} или -1
     * @param risk      выбранный режим риска (0..2) или -1
     * @param status    строка внизу (итог, причина); пустая — внизу описание миссии под курсором
     */
    public record View(List<Civ> civs, int target, boolean spyType, boolean diplomaticOpen, boolean spyOpen,
                       List<Mission> missions, String assetsTitle, String treasury, List<String> assets,
                       List<String> cities, int city, String costs, boolean risky, int risk, List<String> riskLabels,
                       boolean canExecute, boolean canCancel, String status) {
        public View {
            civs = List.copyOf(civs);
            missions = List.copyOf(missions);
            assets = List.copyOf(assets);
            cities = List.copyOf(cities);
            riskLabels = List.copyOf(riskLabels);
        }
    }

    private View view;
    private boolean open;
    private int civScroll;
    private int cityScroll;
    private int lastTarget = -2;
    private float originX;
    private float originY;
    private float scale = 1;

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = true;
        civScroll = 0;
        cityScroll = 0;
        lastTarget = -2;
    }

    public void close() {
        open = false;
    }

    public void setView(View view) {
        this.view = view;
        if (view.target() != lastTarget) {
            lastTarget = view.target();
            cityScroll = 0;
        }
        civScroll = Math.max(0, Math.min(Math.max(0, view.civs().size() - CIV_ROWS), civScroll));
        cityScroll = Math.max(0, Math.min(Math.max(0, view.cities().size() - CITY_ROWS), cityScroll));
    }

    // ---- Раскладка

    private void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    private Rect r(float x, float yFromTop, float width, float height) {
        return new Rect(originX + x * scale, originY + yFromTop * scale, width * scale, height * scale);
    }

    private float fx(int mouseX) {
        return (mouseX - originX) / scale;
    }

    private float fy(int mouseYDown) {
        return (mouseYDown - originY) / scale;
    }

    private static boolean inside(float fx, float fy, float x, float y, float w, float h) {
        return fx >= x && fx < x + w && fy >= y && fy < y + h;
    }

    private int civRowAt(float x, float y) {
        for (int i = 0; i < CIV_ROWS && civScroll + i < view.civs().size(); i++) {
            if (inside(x, y, CIV_X, CIV_Y + i * CIV_STEP, CIV_W, CIV_H)) {
                return civScroll + i;
            }
        }
        return -1;
    }

    private int missionAt(float x, float y) {
        for (int i = 0; i < view.missions().size(); i++) {
            if (inside(x, y, MISSION_BOX_X, MISSION_Y + i * MISSION_STEP, 260, BOX_H)) {
                return i;
            }
        }
        return -1;
    }

    private int cityRowAt(float x, float y) {
        for (int i = 0; i < CITY_ROWS && cityScroll + i < view.cities().size(); i++) {
            if (inside(x, y, CITY_X, CITY_Y + i * CITY_STEP, BAR_W, BAR_H)) {
                return cityScroll + i;
            }
        }
        return -1;
    }

    private int typeAt(float x, float y) {
        for (int type = 0; type < 2; type++) {
            if (inside(x, y, TYPE_BOX_X[type], TYPE_BOX_Y, BOX_W + 100, BOX_H)) {
                return type;
            }
        }
        return -1;
    }

    private int riskAt(float x, float y) {
        for (int level = 0; level < view.riskLabels().size(); level++) {
            if (inside(x, y, RISK_BOX_X, RISK_Y + level * RISK_STEP, BOX_W + 160, BOX_H)) {
                return level;
            }
        }
        return -1;
    }

    private int actionAt(float x, float y) {
        for (int i = 0; i < 2; i++) {
            if (inside(x, y, ACTION_BOX_X[i], EXECUTE_Y, BOX_W + 80, BOX_H)) {
                return i;
            }
        }
        return -1;
    }

    private void scrollCities(int amount) {
        cityScroll = Math.max(0, Math.min(Math.max(0, view.cities().size() - CITY_ROWS), cityScroll + amount));
    }

    private void scrollCivs(int amount) {
        civScroll = Math.max(0, Math.min(Math.max(0, view.civs().size() - CIV_ROWS), civScroll + amount));
    }

    /** Колесо мыши: над правой панелью листает города, иначе — державы. */
    public void scroll(int amount, int mouseX, int screenWidth, int screenHeight) {
        if (!open || view == null) {
            return;
        }
        layout(screenWidth, screenHeight);
        if (fx(mouseX) >= RIGHT_X) {
            scrollCities(amount);
        } else {
            scrollCivs(amount);
        }
    }

    // ---- Ввод

    /** Esc и щелчок по согласию и крестику закрывают; щелчки по спискам и полям уходят действиями. */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight) {
        List<UiAction> actions = new ArrayList<>();
        if (!open || view == null) {
            return actions;
        }
        layout(screenWidth, screenHeight);
        if (input.escape()) {
            actions.add(new UiAction.EspionageClose());
            return actions;
        }
        if (!input.leftJustDown()) {
            return actions;
        }
        float x = fx(input.mouseX());
        float y = fy(input.mouseY());
        if (inside(x, y, OK_X, EXIT_Y, OK_W, EXIT_H) || inside(x, y, CANCEL_X, EXIT_Y, CANCEL_W, EXIT_H)) {
            actions.add(new UiAction.EspionageClose());
        } else if (inside(x, y, SCROLL_X, SCROLL_TOP, SCROLL_W, 40)) {
            scrollCivs(-1);
        } else if (inside(x, y, SCROLL_X, SCROLL_BOTTOM - 40, SCROLL_W, 40)) {
            scrollCivs(1);
        } else if (civRowAt(x, y) >= 0) {
            actions.add(new UiAction.EspionageCiv(civRowAt(x, y)));
        } else if (typeAt(x, y) >= 0) {
            boolean spy = typeAt(x, y) == 1;
            if (spy ? view.spyOpen() : view.diplomaticOpen()) {
                actions.add(new UiAction.EspionageType(spy));
            }
        } else if (missionAt(x, y) >= 0) {
            actions.add(new UiAction.EspionageMission(missionAt(x, y)));
        } else if (inside(x, y, CITY_ARROW_X, CITY_Y, ARROW_W, ARROW_H)) {
            scrollCities(-1);
        } else if (inside(x, y, CITY_ARROW_X, CITY_Y + CITY_ROWS * CITY_STEP - ARROW_H, ARROW_W, ARROW_H)) {
            scrollCities(1);
        } else if (cityRowAt(x, y) >= 0) {
            actions.add(new UiAction.EspionageCity(cityRowAt(x, y)));
        } else if (view.risky() && riskAt(x, y) >= 0) {
            actions.add(new UiAction.EspionageRisk(riskAt(x, y)));
        } else if (actionAt(x, y) == 0 && view.canExecute()) {
            actions.add(new UiAction.EspionageExecute());
        } else if (actionAt(x, y) == 1 && view.canCancel()) {
            actions.add(new UiAction.EspionageCancelMission());
        }
        return actions;
    }

    // ---- Рисование

    private Label label(TextRole role, TextAlign align, String text, Rect bounds) {
        Label label = new Label(role, align, text);
        label.setBounds(bounds);
        return label;
    }

    private Label text(Window window, TextRole role, String text, float x, float y, boolean dimmed) {
        Label label = label(role, TextAlign.LEFT, text, r(x, y, 280, LINE));
        label.setDimmed(dimmed);
        return window.add(label);
    }

    private void box(Window window, float x, float y, boolean open, boolean on, boolean hover, String text, int w) {
        Checkbox box = new Checkbox(open, on);
        box.setBounds(r(x, y, BOX_W, BOX_H));
        box.setState(open && hover, false);
        window.add(box);
        Label caption = label(TextRole.SCREEN_TEXT, TextAlign.LEFT, text, r(x + LABEL_X, y + 4, w, LINE));
        caption.setDimmed(!open);
        window.add(caption);
    }

    /** Рисует экран; наведение считается по курсору, {@code blocked} — над экраном открыто другое окно. */
    public void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown, boolean blocked) {
        if (!open || view == null) {
            return;
        }
        layout(screenWidth, screenHeight);
        float x = blocked ? -1000 : fx(mouseX);
        float y = blocked ? -1000 : fy(mouseYDown);
        Window window = new Window(WindowKind.ESPIONAGE);
        window.setBounds(r(0, 0, WIDTH, HEIGHT));
        window.add(label(TextRole.SCREEN_TITLE, TextAlign.CENTER, "ESPIONAGE", r(0, 18, WIDTH, 30)));
        paintCivs(window, x, y);
        paintMissions(window, x, y);
        paintAssets(window);
        paintCities(window, x, y);
        paintActions(window, x, y);
        int hovered = missionAt(x, y);
        String line = !view.status().isEmpty() ? view.status() : hovered < 0 ? "" : view.missions().get(hovered).hint();
        window.add(label(TextRole.SCREEN_STATUS, TextAlign.CENTER, line, r(0, STATUS_Y, WIDTH, LINE)));
        Button ok = new Button(ButtonKind.EXIT_OK);
        ok.setBounds(r(OK_X, EXIT_Y, OK_W, EXIT_H));
        ok.setState(inside(x, y, OK_X, EXIT_Y, OK_W, EXIT_H), false);
        window.add(ok);
        Button cancel = new Button(ButtonKind.EXIT_CANCEL);
        cancel.setBounds(r(CANCEL_X, EXIT_Y, CANCEL_W, EXIT_H));
        cancel.setState(inside(x, y, CANCEL_X, EXIT_Y, CANCEL_W, EXIT_H), false);
        window.add(cancel);
        window.paintTree(render);
    }

    private void arrow(Window window, ButtonKind kind, float x, float y) {
        Button arrow = new Button(kind);
        arrow.setBounds(r(x, y, ARROW_W, ARROW_H));
        window.add(arrow);
    }

    private void paintCivs(Window window, float x, float y) {
        int hover = civRowAt(x, y);
        if (civScroll > 0) {
            arrow(window, ButtonKind.ARROW_UP, SCROLL_X + 2, SCROLL_TOP + 2);
        }
        if (civScroll + CIV_ROWS < view.civs().size()) {
            arrow(window, ButtonKind.ARROW_DOWN, SCROLL_X + 2, SCROLL_BOTTOM - 26);
        }
        for (int i = 0; i < CIV_ROWS && civScroll + i < view.civs().size(); i++) {
            Civ civ = view.civs().get(civScroll + i);
            float top = CIV_Y + i * CIV_STEP;
            Row row = new Row(RowKind.CIV);
            row.setBounds(r(CIV_X, top, CIV_W, CIV_H));
            row.setSelected(civScroll + i == view.target());
            row.setState(civScroll + i == hover, false);
            row.setCiv(civ.player(), civ.embassy(), civ.spy());
            window.add(row);
            window.add(label(TextRole.SCREEN_NAME, TextAlign.LEFT, civ.name(), r(CIV_X + NAME_X, top + NAME_Y,
                    CIV_W - 120, LINE)));
        }
    }

    private void paintMissions(Window window, float x, float y) {
        text(window, TextRole.SCREEN_HEADING, "Select Mission Type", MID_X, TYPE_Y, false);
        boolean[] open = {view.diplomaticOpen(), view.spyOpen()};
        String[] names = {"Diplomatic", "Spy"};
        int hoverType = typeAt(x, y);
        for (int type = 0; type < 2; type++) {
            boolean on = view.spyType() == (type == 1);
            box(window, TYPE_BOX_X[type], TYPE_BOX_Y, open[type], on && open[type], hoverType == type, names[type], 100);
        }
        text(window, TextRole.SCREEN_HEADING, "Select Mission", MID_X, MISSIONS_Y, false);
        int hover = missionAt(x, y);
        for (int i = 0; i < view.missions().size(); i++) {
            Mission mission = view.missions().get(i);
            box(window, MISSION_BOX_X, MISSION_Y + i * MISSION_STEP, mission.open(), mission.open() && mission.selected(),
                    i == hover, mission.name(), 230);
        }
    }

    private void paintAssets(Window window) {
        text(window, TextRole.SCREEN_HEADING, view.assetsTitle(), MID_X, ASSETS_Y, false);
        text(window, TextRole.SCREEN_HEADING, "Treasury", MID_X + 8, ASSETS_Y + 21, false);
        Row bar = new Row(RowKind.BAR);
        bar.setBounds(r(TREASURY_X, TREASURY_Y, TREASURY_W, BAR_H));
        window.add(bar);
        text(window, TextRole.SCREEN_ROW, view.treasury(), TREASURY_X + 9, TREASURY_Y + 6, false);
        for (int i = 0; i < view.assets().size(); i++) {
            text(window, TextRole.SCREEN_TEXT, view.assets().get(i), MID_X + 8, ASSET_LINES_Y + i * ASSET_STEP, false);
        }
    }

    private void paintCities(Window window, float x, float y) {
        text(window, TextRole.SCREEN_HEADING, "Select City", RIGHT_X, TYPE_Y, false);
        int hover = cityRowAt(x, y);
        for (int i = 0; i < CITY_ROWS; i++) {
            float top = CITY_Y + i * CITY_STEP;
            int index = cityScroll + i;
            Row row = new Row(RowKind.CITY);
            row.setBounds(r(CITY_X, top, BAR_W, BAR_H));
            row.setEmpty(index >= view.cities().size());
            row.setSelected(index == view.city());
            row.setState(index == hover, false);
            window.add(row);
            if (index < view.cities().size()) {
                Label name = text(window, TextRole.SCREEN_ROW, view.cities().get(index), CITY_X + 11, top + 5, false);
                name.setState(index == hover, false);
            }
        }
        if (cityScroll > 0) {
            arrow(window, ButtonKind.ARROW_UP, CITY_ARROW_X, CITY_Y);
        }
        if (cityScroll + CITY_ROWS < view.cities().size()) {
            arrow(window, ButtonKind.ARROW_DOWN, CITY_ARROW_X, CITY_Y + CITY_ROWS * CITY_STEP - ARROW_H);
        }
    }

    private void paintActions(Window window, float x, float y) {
        text(window, TextRole.SCREEN_HEADING, view.costs(), RIGHT_X, COSTS_Y, false);
        int hoverRisk = riskAt(x, y);
        for (int level = 0; level < view.riskLabels().size(); level++) {
            box(window, RISK_BOX_X, RISK_Y + level * RISK_STEP, view.risky(), view.risky() && level == view.risk(),
                    hoverRisk == level, view.riskLabels().get(level), 180);
        }
        boolean[] open = {view.canExecute(), view.canCancel()};
        String[] names = {"Execute", "Cancel"};
        int hover = actionAt(x, y);
        for (int i = 0; i < 2; i++) {
            box(window, ACTION_BOX_X[i], EXECUTE_Y, open[i], false, hover == i, names[i], 100);
        }
    }
}
