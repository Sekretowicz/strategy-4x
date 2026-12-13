package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Военный советник: слева своя армия, справа — выбранной цивилизации; у каждой страницы свой «View by City | Unit»
 * (гарнизоны городов или число юнитов каждого типа, значки рядом с полосой прокрутки); наведение на значок ставит
 * перекрестье на мини-карте, щелчок показывает юнита на карте. Данные полностью даёт контроллер.
 */
public final class MilitaryPage extends AdvisorPage {
    private static final int ARMY_SHIFT = 445;
    private static final int ROW_Y = 381;
    private static final int ROW_H = 45;
    public static final int ROWS = 6;
    private static final int NAME_X = 113;
    private static final int ICON_X = 185;
    private static final int ICON = 32;
    private static final int ICON_END = 490;
    private static final int BUILD_X = 497;
    public static final int SLOTS = 10;
    private static final int BAR_X = 188;
    private static final int BAR_W = 300;
    private static final int BAR_DY = 18;
    private static final int BAR_H = 9;
    private static final int BAR_END = 12;
    private static final int VIEW_Y = 321;
    private static final int VIEW_CITY_X = 157;
    private static final int VIEW_UNIT_X = 194;
    private static final int ARMY_HEADER_X = 101;
    private static final int ARMY_HEADER_W = 419;
    private static final int RIVAL_HEADER_X = 560;
    private static final int RIVAL_HEADER_W = 396;
    private static final int HEADER_Y = 249;
    private static final int HEADER_H = 40;
    private static final int MENU_X = 608;
    private static final int MENU_Y = 261;
    private static final int MENU_W = 168;
    private static final int MENU_ROW = 17;
    private static final int MENU_ROWS = 28;
    private static final int MAP_X = 79;
    private static final int MAP_Y = 91;
    private static final int MAP_W = 297;
    private static final int MAP_H = 142;

    /** Юнит: номер в мире, тип, владелец и место на мини-карте (доли). */
    public record Unit(int unit, String type, int owner, float mx, float my) {
    }

    /** Строка «по городам»: гарнизон и то, что город строит. */
    public record CityLine(int city, String name, List<Unit> garrison, String buildType, int buildOwner, String buildTurns) {
        public CityLine {
            garrison = List.copyOf(garrison);
        }
    }

    /** Строка «по типам»: название типа и все юниты этого типа. */
    public record TypeLine(String type, String name, List<Unit> units) {
        public TypeLine {
            units = List.copyOf(units);
        }
    }

    /** Одна страница: чья армия, обе раскладки и все юниты (для точек на мини-карте). */
    public record Side(int owner, List<CityLine> cities, List<TypeLine> types, List<Unit> all) {
        public Side {
            cities = List.copyOf(cities);
            types = List.copyOf(types);
            all = List.copyOf(all);
        }
    }

    /** Цивилизация в выпадающем списке. */
    public record Civ(int player, String name) {
    }

    /**
     * @param counters три строки счётчиков (подпись, значение, …) — шесть строк; {@code rival} — {@code null}, если сравнивать не с кем
     * @param atWar    подпись «At War» рядом с правым заголовком
     */
    public record View(String ownHeader, String rivalHeader, List<String> counters, Side own, Side rival, boolean atWar,
                       List<Civ> civs, String rivalName) {
        public View {
            counters = List.copyOf(counters);
            civs = List.copyOf(civs);
        }
    }

    private View view;
    private final boolean[] byUnit = new boolean[2];
    private final int[] scroll = new int[2];
    private final java.util.Map<String, Integer> offsets0 = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> offsets1 = new java.util.HashMap<>();
    private boolean menu;
    private int hoverUnit = -1;

    public MilitaryPage() {
        view = new View("", "", List.of(), new Side(-1, List.of(), List.of(), List.of()), null, false, List.of(), "");
    }

    public void setView(View view) {
        this.view = view;
    }

    public void setByUnit(boolean byUnit) {
        this.byUnit[0] = byUnit;
        this.byUnit[1] = byUnit;
        scroll[0] = 0;
        scroll[1] = 0;
    }

    public void openMenu() {
        menu = true;
    }

    /** Юнит под курсором в последнем кадре или -1: по нему перекрестье и отсюда разговор с оболочкой. */
    public int hoverUnit() {
        return hoverUnit;
    }

    private Side side(int i) {
        return i == 0 ? view.own() : view.rival();
    }

    private int lines(int side) {
        Side s = side(side);
        return s == null ? 0 : byUnit[side] ? s.types().size() : s.cities().size();
    }

    private java.util.Map<String, Integer> offsets(int side) {
        return side == 0 ? offsets0 : offsets1;
    }

    @Override
    public void scroll(int amount, float x) {
        int side = x < RIVAL_HEADER_X - 20 ? 0 : 1;
        scroll[side] = Math.max(0, Math.min(Math.max(0, lines(side) - ROWS), scroll[side] + amount));
    }

    private static int sideAt(float x) {
        return x < RIVAL_HEADER_X - 20 ? 0 : 1;
    }

    private static int rowAt(float y) {
        return (int) Math.floor((y - ROW_Y + ROW_H / 2f) / ROW_H);
    }

    private static float step(int garrison) {
        return Math.min(ICON, (ICON_END - ICON_X - ICON) / (float) Math.max(1, garrison - 1));
    }

    /** Юнит в ячейке строки по её порядковому номеру в видимых строках или -1. */
    private Unit unitAt(int side, int row, float x) {
        Side s = side(side);
        int line = scroll[side] + row;
        if (s == null || row < 0 || row >= ROWS || line >= lines(side) || x < 0) {
            return null;
        }
        if (byUnit[side]) {
            TypeLine type = s.types().get(line);
            int slot = (int) (x / ICON);
            int at = slot < SLOTS ? offsets(side).getOrDefault(type.type(), 0) + slot : Integer.MAX_VALUE;
            return at < type.units().size() && slot >= 0 ? type.units().get(at) : null;
        }
        CityLine city = s.cities().get(line);
        int garrison = city.garrison().size();
        float step = step(garrison);
        if (garrison == 0 || x >= (garrison - 1) * step + ICON) {
            return null;
        }
        return city.garrison().get(Math.min(garrison - 1, (int) (x / step)));
    }

    private int hiddenUnits(int side, int row) {
        int line = scroll[side] + row;
        return byUnit[side] && row >= 0 && row < ROWS && line < lines(side)
                ? side(side).types().get(line).units().size() - SLOTS : 0;
    }

    @Override
    public void update(FrameInput input, AdvisorScreen.Frame frame, float x, float y, List<UiAction> actions) {
        int side = sideAt(x);
        int row = rowAt(y);
        Unit under = menu ? null : unitAt(side, row, x - side * ARMY_SHIFT - ICON_X);
        if (under != null && Math.abs(y - ROW_Y - row * ROW_H) > ICON / 2f) {
            under = null;
        }
        hoverUnit = under == null ? -1 : under.unit();
        if (!input.leftJustDown()) {
            return;
        }
        if (menu) {
            // Щелчок при открытом списке выбирает цивилизацию или просто закрывает его.
            menu = false;
            int item = (int) Math.floor((y - MENU_Y) / MENU_ROW);
            if (x >= MENU_X && x < MENU_X + MENU_W && item >= 0 && item < Math.min(MENU_ROWS, view.civs().size())) {
                actions.add(new UiAction.AdvisorRival(view.civs().get(item).player()));
                scroll[1] = 0;
                offsets1.clear();
            }
            return;
        }
        if (AdvisorScreen.inside(x, y, RIVAL_HEADER_X, HEADER_Y, RIVAL_HEADER_W, HEADER_H)) {
            menu = !view.civs().isEmpty();
            return;
        }
        for (int s = 0; s < 2; s++) {
            int shift = s * ARMY_SHIFT;
            boolean toCity = AdvisorScreen.inside(x, y, shift + VIEW_CITY_X - 4, VIEW_Y - 5, 32, 22);
            if (toCity || AdvisorScreen.inside(x, y, shift + VIEW_UNIT_X - 2, VIEW_Y - 5, 36, 22)) {
                byUnit[s] = !toCity;
                scroll[s] = 0;
                return;
            }
        }
        if (under != null) {
            actions.add(new UiAction.AdvisorUnit(under.unit()));
            return;
        }
        // Полоса прокрутки под строкой типа, юнитов которого больше, чем помещается.
        float bx = x - side * ARMY_SHIFT - BAR_X;
        float by = y - ROW_Y - row * ROW_H - BAR_DY;
        int hidden = hiddenUnits(side, row);
        if (hidden > 0 && bx >= 0 && bx < BAR_W && by >= -3 && by < BAR_H + 2) {
            String type = side(side).types().get(scroll[side] + row).type();
            int current = offsets(side).getOrDefault(type, 0);
            int wanted = bx < BAR_END ? current - 1 : bx >= BAR_W - BAR_END ? current + 1
                    : Math.round((bx - BAR_END) / (BAR_W - 2 * BAR_END) * hidden);
            offsets(side).put(type, Math.max(0, Math.min(hidden, wanted)));
            return;
        }
        // Щелчок по названию своего города открывает его.
        if (!byUnit[0] && side == 0 && row >= 0 && row < ROWS && x >= NAME_X - 6 && x < ICON_X
                && scroll[0] + row < lines(0)) {
            actions.add(new UiAction.AdvisorCity(view.own().cities().get(scroll[0] + row).city()));
        }
    }

    @Override
    public void build(Window window, AdvisorScreen.Frame frame, float x, float y) {
        Minimap map = new Minimap();
        map.setBounds(frame.r(MAP_X, MAP_Y, MAP_W, MAP_H));
        window.add(map);
        List<Unit> all = new ArrayList<>();
        if (view.rival() != null) {
            all.addAll(view.rival().all());
        }
        all.addAll(view.own().all());
        float[] xs = new float[all.size()];
        float[] ys = new float[all.size()];
        int[] owners = new int[all.size()];
        float crossX = -1;
        float crossY = -1;
        for (int i = 0; i < all.size(); i++) {
            xs[i] = all.get(i).mx();
            ys[i] = all.get(i).my();
            owners[i] = all.get(i).owner();
            if (all.get(i).unit() == hoverUnit) {
                crossX = xs[i];
                crossY = ys[i];
            }
        }
        MapOverlay overlay = new MapOverlay(xs, ys, owners, crossX, crossY);
        overlay.setBounds(frame.r(MAP_X, MAP_Y, MAP_W, MAP_H));
        window.add(overlay);
        Tone[] inks = {Tone.LINK, Tone.GOOD, Tone.BAD};
        for (int line = 0; line < view.counters().size(); line++) {
            small(window, frame, view.counters().get(line), 388, 95 + line / 2 * 50 + line % 2 * 19, 150, TextAlign.CENTER,
                    inks[line / 2]);
        }
        small(window, frame, "Available Leader", 586, 113, 167, TextAlign.CENTER, Tone.BLACK);
        text(window, frame, TextRole.ADVISOR_BIG, TextAlign.CENTER, view.ownHeader(), ARMY_HEADER_X, 261, ARMY_HEADER_W,
                Tone.BLACK);
        text(window, frame, TextRole.ADVISOR_BIG, TextAlign.CENTER, view.rivalHeader(), RIVAL_HEADER_X, 261, RIVAL_HEADER_W,
                menu ? Tone.ORANGE : Tone.BLACK);
        if (view.rival() != null && view.atWar()) {
            small(window, frame, "At War", 855, 296, 100, TextAlign.LEFT, Tone.BAD);
        }
        for (int side = 0; side < 2; side++) {
            army(window, frame, side);
        }
        String them = view.rivalName().isEmpty() ? "they" : view.rivalName();
        String[] boxes = {"Captured Units (0 gold)", "Lost Units", "Units " + them + " captured", "Units " + them + " lost"};
        int[] boxX = {134, 318, 587, 771};
        int[] boxW = {183, 165, 183, 165};
        for (int box = 0; box < boxes.length; box++) {
            small(window, frame, boxes[box], boxX[box] + 4, 657, boxW[box] - 8, TextAlign.CENTER, Tone.BLACK);
        }
        if (menu) {
            int count = Math.min(MENU_ROWS, view.civs().size());
            int hover = (int) Math.floor((y - MENU_Y) / MENU_ROW);
            Row backing = new Row(RowKind.BAR);
            backing.setBounds(frame.r(MENU_X - 4, MENU_Y - 3, MENU_W + 8, count * MENU_ROW + 6));
            window.add(backing);
            for (int i = 0; i < count; i++) {
                boolean hot = x >= MENU_X && x < MENU_X + MENU_W && i == hover;
                small(window, frame, view.civs().get(i).name(), MENU_X, MENU_Y + i * MENU_ROW, MENU_W, TextAlign.LEFT,
                        hot ? Tone.ORANGE : Tone.BLACK);
            }
        }
    }

    private void army(Window window, AdvisorScreen.Frame frame, int side) {
        int shift = side * ARMY_SHIFT;
        boolean units = byUnit[side];
        small(window, frame, "View by", shift + 108, VIEW_Y, 50, TextAlign.LEFT, Tone.BLACK);
        small(window, frame, "City", shift + VIEW_CITY_X, VIEW_Y, 30, TextAlign.LEFT, units ? Tone.BLACK : Tone.LINK);
        small(window, frame, "|", shift + 184, VIEW_Y, 8, TextAlign.LEFT, Tone.BLACK);
        small(window, frame, "Unit", shift + VIEW_UNIT_X, VIEW_Y, 30, TextAlign.LEFT, units ? Tone.LINK : Tone.BLACK);
        Side s = side(side);
        if (s == null) {
            return;
        }
        int total = lines(side);
        int shown = Math.max(0, Math.min(ROWS, total - scroll[side]));
        for (int row = 0; row < shown; row++) {
            float y = ROW_Y + row * ROW_H;
            if (units) {
                TypeLine line = s.types().get(scroll[side] + row);
                small(window, frame, "(" + line.units().size() + ")", shift + 78, y - 7, 32, TextAlign.RIGHT, Tone.BLACK);
                small(window, frame, line.name(), shift + NAME_X, y - 7, ICON_X - NAME_X - 4, TextAlign.LEFT, Tone.BLACK);
                for (int slot = 0; slot < Math.min(SLOTS, line.units().size()); slot++) {
                    Picture icon = Picture.unit(line.type(), s.owner());
                    icon.setBounds(frame.r(shift + ICON_X + slot * ICON, y - ICON / 2f, ICON, ICON));
                    window.add(icon);
                }
                int hidden = line.units().size() - SLOTS;
                if (hidden > 0) {
                    float track = BAR_W - 2 * BAR_END;
                    float thumb = Math.max(16, track * SLOTS / line.units().size());
                    int offset = offsets(side).getOrDefault(line.type(), 0);
                    ScrollBar bar = new ScrollBar((track - thumb) * offset / hidden / BAR_W, thumb / BAR_W, BAR_END);
                    bar.setBounds(frame.r(shift + BAR_X, y + BAR_DY, BAR_W, BAR_H));
                    window.add(bar);
                }
                continue;
            }
            CityLine city = s.cities().get(scroll[side] + row);
            small(window, frame, city.name(), shift + NAME_X, y - 7, ICON_X - NAME_X - 4, TextAlign.LEFT, Tone.BLACK);
            float step = step(city.garrison().size());
            for (int slot = 0; slot < city.garrison().size(); slot++) {
                Unit unit = city.garrison().get(slot);
                Picture icon = Picture.unit(unit.type(), unit.owner());
                icon.setBounds(frame.r(shift + ICON_X + slot * step, y - ICON / 2f, ICON, ICON));
                window.add(icon);
            }
            if (!city.buildType().isEmpty()) {
                Picture build = Picture.unit(city.buildType(), city.buildOwner());
                build.setBounds(frame.r(shift + BUILD_X, y - ICON / 2f, ICON, ICON));
                window.add(build);
                small(window, frame, city.buildTurns(), shift + BUILD_X - 40, y - 30, 72, TextAlign.RIGHT, Tone.LINK);
            }
        }
        float arrowX = side == 0 ? 68 : 541;
        small(window, frame, scroll[side] > 0 ? "^" : "", arrowX, ROW_Y - 28, 14, TextAlign.CENTER, Tone.NORMAL);
        small(window, frame, total - scroll[side] > ROWS ? "v" : "", arrowX, ROW_Y + (ROWS - 1) * ROW_H + 12, 14,
                TextAlign.CENTER, Tone.NORMAL);
    }
}
