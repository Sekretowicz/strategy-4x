package dev.game4x.gui;

import java.util.List;

/**
 * Внутренний советник: доходы и траты, ползунки науки и развлечений, форма правления, список городов с числами, жителями
 * и тем, что город строит. Раскладка снята с оригинала; тексты и числа готовит контроллер ({@link View}).
 */
public final class DomesticPage extends AdvisorPage {
    public static final int RATE_STEP = 10;
    private static final int ROW_Y = 282;
    private static final int ROW_H = 45;
    public static final int ROWS = 9;
    private static final int SLIDER_X = 566;
    private static final int SLIDER_W = 190;
    private static final int[] SLIDER_TRACK_Y = {101, 146};
    private static final int MINUS_X = 563;
    private static final int PLUS_X = 735;
    private static final int[] MINUS_Y = {116, 130};
    private static final int[] PLUS_Y = {112, 126};
    private static final int SIGN_W = 11;
    private static final int MINUS_H = 5;
    private static final int PLUS_H = 12;
    /** Середины столбцов чисел: еда, щиты, торговля, содержание, жители, наука, казна. */
    private static final int[] COLUMN_X = {252, 300, 347, 405, 455, 498, 541};
    private static final int HEAD_GAP = 8;

    /** Житель в строке города: нация, настроение и сколько промежутков между кучками перед ним. */
    public record Citizen(int nation, int mood, int gapsBefore) {
    }

    /**
     * Город в списке: числа семи столбцов, цвета заданы ролью — голод красный.
     *
     * @param starving   излишек еды отрицателен
     * @param buildTitle что строит (пусто — «nothing»), {@code buildUnit} — id типа юнита, если строит юнит
     */
    public record City(int city, String name, boolean disorder, boolean starving, List<String> values, int era,
                       List<Citizen> citizens, String buildTitle, String buildUnit, int owner, String buildTurns) {
        public City {
            values = List.copyOf(values);
            citizens = List.copyOf(citizens);
        }
    }

    /**
     * Всё, что показывает страница.
     *
     * @param sources     строки «From cities: +N»…
     * @param costs       строки «-N: Science»…
     * @param researchOff нет изучаемой технологии
     * @param governmentOff нет форм правления
     */
    public record View(List<String> sources, String income, List<String> costs, String expenses, String treasury,
                       String netGain, int scienceRate, int luxuryRate, String research, boolean researchOff,
                       String government, boolean governmentOff, List<City> cities) {
        public View {
            sources = List.copyOf(sources);
            costs = List.copyOf(costs);
            cities = List.copyOf(cities);
        }
    }

    private View view = new View(List.of(), "", List.of(), "", "", "", 0, 0, "", true, "", true, List.of());
    private int scroll;

    public void setView(View view) {
        this.view = view;
        scroll = Math.max(0, Math.min(Math.max(0, view.cities().size() - ROWS), scroll));
    }

    @Override
    public void scroll(int amount, float x) {
        scroll = Math.max(0, Math.min(Math.max(0, view.cities().size() - ROWS), scroll + amount));
    }

    private static int signAt(int slider, float x, float y) {
        if (AdvisorScreen.inside(x, y, MINUS_X - 4, MINUS_Y[slider] - 5, SIGN_W + 8, MINUS_H + 10)) {
            return -1;
        }
        return AdvisorScreen.inside(x, y, PLUS_X - 4, PLUS_Y[slider] - 2, SIGN_W + 8, PLUS_H + 4) ? 1 : 0;
    }

    @Override
    public void update(FrameInput input, AdvisorScreen.Frame frame, float x, float y, List<UiAction> actions) {
        // Ползунки: щелчок по дорожке ставит ручку, «−» и «+» двигают на шаг; зажатой мышью ручку можно тянуть.
        if (input.leftDown()) {
            for (int slider = 0; slider < 2; slider++) {
                int current = slider == 0 ? view.scienceRate() : view.luxuryRate();
                if (AdvisorScreen.inside(x, y, SLIDER_X - 10, SLIDER_TRACK_Y[slider] - 8, SLIDER_W + 20, 16)) {
                    int steps = 100 / RATE_STEP;
                    int value = Math.max(0, Math.min(steps, Math.round((x - SLIDER_X) / SLIDER_W * steps))) * RATE_STEP;
                    actions.add(new UiAction.AdvisorRate(slider == 0, value));
                    return;
                }
                int sign = input.leftJustDown() ? signAt(slider, x, y) : 0;
                if (sign != 0) {
                    actions.add(new UiAction.AdvisorRate(slider == 0, Math.max(0, Math.min(100, current + sign * RATE_STEP))));
                    return;
                }
            }
        }
        if (!input.leftJustDown()) {
            return;
        }
        if (AdvisorScreen.inside(x, y, 556, 186, 250, 20)) {
            actions.add(new UiAction.AdvisorGovernment());
            return;
        }
        int row = (int) Math.floor((y - ROW_Y) / ROW_H);
        if (y >= ROW_Y && row >= 0 && row < ROWS && x > 76 && x < 972 && scroll + row < view.cities().size()) {
            actions.add(new UiAction.AdvisorCity(view.cities().get(scroll + row).city()));
        }
    }

    @Override
    public void build(Window window, AdvisorScreen.Frame frame, float x, float y) {
        int hoverRow = AdvisorScreen.inside(x, y, 76, ROW_Y, 896, ROWS * ROW_H) ? (int) ((y - ROW_Y) / ROW_H) : -1;
        for (int i = 0; i < ROWS && scroll + i < view.cities().size(); i++) {
            Row line = new Row(RowKind.LINE);
            line.setBounds(frame.r(76, ROW_Y + i * ROW_H, 896, ROW_H));
            line.setState(i == hoverRow, false);
            window.add(line);
        }
        for (int i = 0; i < view.sources().size(); i++) {
            small(window, frame, view.sources().get(i), 80, 98 + i * 16, 128, TextAlign.RIGHT, Tone.NORMAL);
        }
        small(window, frame, view.income(), 250, 106, 120, TextAlign.LEFT, Tone.GOOD);
        for (int i = 0; i < view.costs().size(); i++) {
            small(window, frame, view.costs().get(i), 384, 90 + i * 16, 160, TextAlign.LEFT, Tone.NORMAL);
        }
        small(window, frame, view.expenses(), 250, 154, 120, TextAlign.LEFT, Tone.BAD);
        small(window, frame, view.treasury(), 92, 197, 148, TextAlign.LEFT, Tone.FAINT);
        small(window, frame, view.netGain(), 250, 197, 110, TextAlign.LEFT, Tone.NORMAL);
        int[] rates = {view.scienceRate(), view.luxuryRate()};
        for (int slider = 0; slider < 2; slider++) {
            Slider knob = new Slider(slider == 0, rates[slider], signAt(slider, x, y));
            knob.setBounds(frame.r(SLIDER_X, SLIDER_TRACK_Y[slider] - 17, SLIDER_W, 34));
            window.add(knob);
            small(window, frame, rates[slider] + "%", 757, SLIDER_TRACK_Y[slider] - 6, 30, TextAlign.CENTER, Tone.NORMAL);
        }
        small(window, frame, view.research(), SLIDER_X + 12, 116, SLIDER_W - 24, TextAlign.CENTER,
                view.researchOff() ? Tone.FAINT : Tone.NORMAL);
        small(window, frame, "Government", 560, 192, 90, TextAlign.LEFT, Tone.NORMAL);
        small(window, frame, view.government(), 658, 192, 140, TextAlign.LEFT, view.governmentOff() ? Tone.FAINT : Tone.LINK);
        small(window, frame, "Cities", 116, 256, 100, TextAlign.LEFT, Tone.NORMAL);
        // Значки шапки: у парных чисел два значка внахлёст — что теряется и что остаётся.
        header(window, frame, CityIcon.EATEN, COLUMN_X[0] - 18, 254, 17);
        header(window, frame, CityIcon.FOOD, COLUMN_X[0] - 7, 250, 22);
        header(window, frame, CityIcon.WASTE, COLUMN_X[1] - 15, 249, 22);
        header(window, frame, CityIcon.SHIELD, COLUMN_X[1] - 3, 252, 22);
        header(window, frame, CityIcon.CORRUPTION, COLUMN_X[2] - 18, 248, 22);
        header(window, frame, CityIcon.COMMERCE, COLUMN_X[2] - 6, 252, 22);
        header(window, frame, CityIcon.UPKEEP, COLUMN_X[3] - 10, 252, 20);
        header(window, frame, CityIcon.FACE, COLUMN_X[4] - 14, 253, 17);
        header(window, frame, CityIcon.FACE, COLUMN_X[4] - 1, 253, 17);
        header(window, frame, CityIcon.FLASK, COLUMN_X[5] - 8, 247, 26);
        header(window, frame, CityIcon.CHEST, COLUMN_X[6] - 13, 249, 24);
        small(window, frame, "Population", 640, 256, 180, TextAlign.CENTER, Tone.NORMAL);
        small(window, frame, "Producing", 870, 256, 100, TextAlign.CENTER, Tone.NORMAL);
        Tone[] inks = {Tone.BAD, Tone.LINK, Tone.BLACK, Tone.BAD, Tone.LINK, Tone.PURPLE, Tone.GOLD};
        int shown = Math.min(ROWS, Math.max(0, view.cities().size() - scroll));
        for (int i = 0; i < shown; i++) {
            City city = view.cities().get(scroll + i);
            float top = ROW_Y + i * ROW_H + 26;
            small(window, frame, city.name(), 111, top, 120, TextAlign.LEFT, city.disorder() ? Tone.ALERT : Tone.BLACK);
            for (int column = 0; column < city.values().size(); column++) {
                Tone tone = column == 0 && city.starving() ? Tone.ALERT : inks[column];
                small(window, frame, city.values().get(column), COLUMN_X[column] - 22, top, 44, TextAlign.CENTER, tone);
            }
            int population = city.citizens().size();
            float step = Math.min(30, (210f - 3 * HEAD_GAP) / Math.max(1, population));
            for (int c = 0; c < population; c++) {
                Citizen citizen = city.citizens().get(c);
                Picture head = Picture.citizen(citizen.nation(), city.era(), c, citizen.mood());
                head.setBounds(frame.r(606 + c * step + HEAD_GAP * citizen.gapsBefore(), top - 16, 40, 40));
                window.add(head);
            }
            if (!city.buildUnit().isEmpty()) {
                Picture unit = Picture.unit(city.buildUnit(), city.owner());
                unit.setBounds(frame.r(858, top - 10, 32, 32));
                window.add(unit);
            }
            if (city.buildTitle().isEmpty()) {
                small(window, frame, "nothing", 895, top, 80, TextAlign.LEFT, Tone.FAINT);
            } else {
                small(window, frame, city.buildTitle(), city.buildUnit().isEmpty() ? 860 : 895, top - 8, 115,
                        TextAlign.LEFT, Tone.LINK);
                small(window, frame, city.buildTurns(), 895, top + 6, 80, TextAlign.LEFT, Tone.LINK);
            }
        }
        if (view.cities().isEmpty()) {
            text(window, frame, TextRole.ADVISOR_BIG, TextAlign.LEFT, "No cities yet", 90, ROW_Y + 14, 400, Tone.FAINT);
        }
        int more = Math.max(0, view.cities().size() - scroll - ROWS);
        if (more > 0 || scroll > 0) {
            small(window, frame, scroll > 0 ? "^" : "", 962, ROW_Y + 6, 14, TextAlign.CENTER, Tone.NORMAL);
            small(window, frame, more > 0 ? "v" : "", 962, ROW_Y + ROWS * ROW_H - 18, 14, TextAlign.CENTER, Tone.NORMAL);
            small(window, frame, (scroll + 1) + "-" + (scroll + shown) + " of " + view.cities().size(), 760, 704, 200,
                    TextAlign.RIGHT, Tone.FAINT);
        }
    }

    private static void header(Window window, AdvisorScreen.Frame frame, CityIcon icon, float x, float y, float height) {
        Picture picture = Picture.cityIcon(icon);
        picture.setBounds(frame.r(x, y, height, height));
        window.add(picture);
    }
}
