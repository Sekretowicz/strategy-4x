package dev.game4x.gui;

import java.util.List;

/**
 * Культурный советник: мини-карта, общая культура, список городов (культура, влияние, прирост = постройки + чудеса) и справа
 * страница выбранного города с его постройками. Щелчок по имени открывает город, по остальной строке — страницу справа.
 */
public final class CulturePage extends AdvisorPage {
    private static final int ROW_Y = 335;
    private static final int ROW_H = 45;
    public static final int ROWS = 8;
    private static final int NAME_X = 124;
    public static final int PAGE_ROWS = 20;
    private static final int[] COLUMN_X = {257, 332, 406, 451, 496, 546, 595};
    private static final int MAP_X = 81;
    private static final int MAP_Y = 91;
    private static final int MAP_W = 297;
    private static final int MAP_H = 142;
    private static final int PAGE_X = 724;
    private static final int PAGE_W = 262;
    private static final int METER_W = 73;
    private static final int METER_H = 13;

    /** Здание на странице города: название, культура за ход и чудо ли оно. */
    public record Building(String name, String gain, boolean wonder) {
    }

    /** Город в списке: числа и здания его страницы. */
    public record City(int city, String name, int culture, int influence, int gain, int improvements, int wonders,
                       List<Building> buildings) {
        public City {
            buildings = List.copyOf(buildings);
        }
    }

    public record View(String total, String date, List<City> cities) {
        public View {
            cities = List.copyOf(cities);
        }
    }

    private View view = new View("0", "", List.of());
    private int scroll;
    private int selected = -1;

    public void setView(View view) {
        this.view = view;
        scroll = Math.max(0, Math.min(Math.max(0, view.cities().size() - ROWS), scroll));
        boolean present = false;
        for (City city : view.cities()) {
            present |= city.city() == selected;
        }
        if (!present) {
            selected = view.cities().isEmpty() ? -1 : view.cities().get(0).city();
        }
    }

    @Override
    public void scroll(int amount, float x) {
        scroll = Math.max(0, Math.min(Math.max(0, view.cities().size() - ROWS), scroll + amount));
    }

    private int rowAt(float x, float y) {
        int row = (int) Math.floor((y - ROW_Y + 24) / ROW_H);
        return row >= 0 && row < ROWS && x >= 110 && x < 672 && scroll + row < view.cities().size() ? scroll + row : -1;
    }

    private static boolean onName(float x, float y) {
        float inRow = (y - ROW_Y + 24) % ROW_H;
        return x >= NAME_X - 4 && x < NAME_X + 108 && inRow >= 6 && inRow < 24;
    }

    @Override
    public void update(FrameInput input, AdvisorScreen.Frame frame, float x, float y, List<UiAction> actions) {
        if (!input.leftJustDown()) {
            return;
        }
        int row = rowAt(x, y);
        if (row < 0) {
            return;
        }
        City city = view.cities().get(row);
        if (onName(x, y)) {
            actions.add(new UiAction.AdvisorCity(city.city()));
        } else {
            selected = city.city();
        }
    }

    @Override
    public void build(Window window, AdvisorScreen.Frame frame, float x, float y) {
        Minimap map = new Minimap();
        map.setBounds(frame.r(MAP_X, MAP_Y, MAP_W, MAP_H));
        window.add(map);
        small(window, frame, "Our Total Culture Value:", 493, 114, 187, TextAlign.CENTER, Tone.GOOD);
        small(window, frame, view.total(), 493, 133, 187, TextAlign.CENTER, Tone.GOOD);
        text(window, frame, TextRole.ADVISOR_BIG, TextAlign.CENTER, view.date(), 440, 199, 320, Tone.BLACK);
        small(window, frame, "Cities", NAME_X, 262, 80, TextAlign.LEFT, Tone.BLACK);
        String[] headers = {"Culture", "Influence", "Culture", null, "Improvements", null, "Wonders"};
        Tone[] inks = {Tone.BLACK, Tone.BLACK, Tone.LINK, Tone.BLACK, Tone.GOLD, Tone.BLACK, Tone.ORANGE};
        for (int column = 0; column < headers.length; column++) {
            if (headers[column] != null) {
                small(window, frame, headers[column], COLUMN_X[column] - 50, column == 2 ? 253 : 261, 100,
                        TextAlign.CENTER, inks[column]);
            }
        }
        small(window, frame, "Rating", COLUMN_X[2] - 50, 270, 100, TextAlign.CENTER, Tone.LINK);
        int hover = rowAt(x, y);
        int shown = Math.min(ROWS, Math.max(0, view.cities().size() - scroll));
        for (int i = 0; i < shown; i++) {
            City city = view.cities().get(scroll + i);
            float line = ROW_Y + i * ROW_H;
            Tone nameTone = scroll + i == hover && onName(x, y) ? Tone.BAD : city.city() == selected ? Tone.LINK : Tone.BLACK;
            small(window, frame, city.name(), NAME_X, line - 15, 108, TextAlign.LEFT, nameTone);
            Picture meter = Picture.of(PictureKind.METER);
            meter.setBounds(frame.r(NAME_X, line + 5, METER_W, METER_H));
            window.add(meter);
            String[] values = {String.valueOf(city.culture()), String.valueOf(city.influence()),
                    String.valueOf(city.gain()), "=", String.valueOf(city.improvements()), "+",
                    String.valueOf(city.wonders())};
            for (int column = 0; column < values.length; column++) {
                small(window, frame, values[column], COLUMN_X[column] - 20, line - 7, 40, TextAlign.CENTER, inks[column]);
            }
            if (city.city() == selected) {
                Picture arrow = Picture.of(PictureKind.ARROW_DOT);
                arrow.setBounds(frame.r(671, line + 7, 50, 13));
                window.add(arrow);
            }
        }
        if (view.cities().isEmpty()) {
            text(window, frame, TextRole.ADVISOR_BIG, TextAlign.LEFT, "No cities yet", NAME_X, ROW_Y - 22, 400, Tone.FAINT);
        }
        int more = Math.max(0, view.cities().size() - scroll - ROWS);
        small(window, frame, scroll > 0 ? "^" : "", 92, ROW_Y - 14, 14, TextAlign.CENTER, Tone.NORMAL);
        small(window, frame, more > 0 ? "v" : "", 92, ROW_Y + (ROWS - 1) * ROW_H, 14, TextAlign.CENTER, Tone.NORMAL);
        for (City city : view.cities()) {
            if (city.city() != selected) {
                continue;
            }
            text(window, frame, TextRole.ADVISOR_BIG, TextAlign.CENTER, city.name(), PAGE_X + 20, 258, PAGE_W - 40,
                    Tone.BLACK);
            int listed = Math.min(PAGE_ROWS, city.buildings().size());
            for (int i = 0; i < listed; i++) {
                Building building = city.buildings().get(i);
                Tone tone = building.wonder() ? Tone.ORANGE : Tone.BLACK;
                small(window, frame, building.name(), PAGE_X + 24, 300 + i * 18, PAGE_W - 80, TextAlign.LEFT, tone);
                small(window, frame, building.gain(), PAGE_X + PAGE_W - 60, 300 + i * 18, 36, TextAlign.RIGHT, tone);
            }
            if (city.buildings().size() > PAGE_ROWS) {
                small(window, frame, "+" + (city.buildings().size() - PAGE_ROWS) + " more", PAGE_X + 24,
                        300 + listed * 18, PAGE_W - 48, TextAlign.LEFT, Tone.FAINT);
            }
            if (city.buildings().isEmpty()) {
                small(window, frame, "No improvements in this city.", PAGE_X + 24, 318, PAGE_W - 48, TextAlign.CENTER,
                        Tone.FAINT);
            }
        }
    }
}
