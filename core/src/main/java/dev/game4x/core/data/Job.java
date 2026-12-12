package dev.game4x.core.data;

/**
 * Работа, которую рабочий делает на клетке, и улучшение, которое после неё остаётся.
 *
 * <p>Улучшения клетки хранятся одним числом в 16 бит, разбитым на поля ({@link Layer}): в каждом
 * поле — номер одного улучшения или ноль. Улучшения одного поля друг друга исключают сами собой
 * (шахта и орошение), улучшения разных полей уживаются (дорога, шахта и крепость на одной клетке).
 *
 * <pre>
 * биты  0–1   транспорт: 0 нет, 1 дорога, 2 железная дорога, 3 — в запасе
 * биты  2–6   поле: 1 шахта, 2 орошение, до 31
 * биты  7–11  сооружение: 1 крепость, 2 колония, 3 аэродром, до 31
 * биты 12–15  свободны (порча клетки: загрязнение, воронки)
 * </pre>
 *
 * <p>Вырубка леса и расчистка джунглей и болот улучшения не оставляют: они снимают покров клетки
 * ({@link TerrainDef#clearedBy} говорит, какая работа какой покров снимает). Поля в записи улучшений у них
 * нет ({@link #layer()} — {@code null}), но место на клетке своё ({@link #slot()}).
 *
 * <p>Что у работы своего, записано здесь же, а не разбросано по правилам: метка типа юнита,
 * который её умеет, какой урожай клетки улучшение прибавляет, в каком оно поле и под каким
 * номером. Новая работа — новая строка здесь, её числа в {@link JobDef} и, если у неё есть
 * действие сверх урожая, правило в {@code core.mechanics}.
 */
public enum Job {
    ROAD("work_road", Yield.COMMERCE, Layer.TRANSPORT, 1),
    MINE("work_mine", Yield.SHIELDS, Layer.FIELD, 1),
    IRRIGATION("work_irrigation", Yield.FOOD, Layer.FIELD, 2),
    /** Крепость: урожая не даёт, прибавляет защиту тем, кто в ней стоит. */
    FORTRESS("work_fortress", Yield.NONE, Layer.STRUCTURE, 1),
    /**
     * Колония: ставится на ресурс вне чьих-либо границ и отдаёт его в торговую сеть владельца;
     * рабочий уходит в неё. Чья колония, хранит мир ({@code World.colonyAt}).
     */
    COLONY("work_colony", Yield.NONE, Layer.STRUCTURE, 2),
    /**
     * Железная дорога: кладётся поверх дороги и считается за неё. Шаг по ней ничего не стоит, шахте и
     * орошению на той же клетке она прибавляет урожай ({@code GameRules.railroadBonus}).
     */
    RAILROAD("work_railroad", Yield.NONE, Layer.TRANSPORT, 2),
    /**
     * Аэродром: база авиации вне города ({@code AirRules}). Ставится на своей или ничьей суше; рабочий
     * уходит в него, как в колонию.
     */
    AIRFIELD("work_airfield", Yield.NONE, Layer.STRUCTURE, 3),
    /** Вырубка леса: покров уходит, ближайший город владельца получает щиты ({@link JobDef#shields}). */
    CLEAR_FOREST("work_clear_forest", Yield.NONE, null, 0),
    /** Расчистка джунглей и болот (в Civ3 — «Clear Wetlands»): покров уходит. */
    CLEAR_WETLANDS("work_clear_wetlands", Yield.NONE, null, 0);

    /**
     * Сколько работ может идти на клетке разом: по одной на каждое поле записи улучшений и одна — снятие
     * покрова. Дорогу и шахту строят одновременно, шахту и орошение — нет.
     */
    public static final int SLOTS = Layer.values().length + 1;

    /** Какой урожай клетки улучшение прибавляет; сколько — записано у рельефа. */
    public enum Yield {
        NONE,
        FOOD,
        SHIELDS,
        COMMERCE
    }

    /** Поле в записи улучшений клетки: в нём помещается одно улучшение. Порядок — от младших битов. */
    public enum Layer {
        /**
         * Пути сообщения. Номера здесь — уровни: путь с большим номером заменяет меньший и считается
         * за него (железная дорога — тоже дорога).
         */
        TRANSPORT(0, 2, true),
        /** То, чем возделана клетка: шахта, орошение. */
        FIELD(2, 5, false),
        /** То, что на клетке построено: крепость. */
        STRUCTURE(7, 5, false);

        private static final Layer[] VALUES = values();

        private final int shift;
        private final int mask;
        private final boolean levels;

        Layer(int shift, int bits, boolean levels) {
            this.shift = shift;
            this.mask = (1 << bits) - 1 << shift;
            this.levels = levels;
        }

        /** Номер улучшения, записанного в этом поле; ноль — поле пусто. */
        public int of(int improvements) {
            return (improvements & mask) >>> shift;
        }

        /** Запись улучшений клетки с очищенным этим полем. */
        public int clear(int improvements) {
            return improvements & ~mask;
        }
    }

    private static final Job[] VALUES = values();

    private final String tag;
    private final Yield yield;
    private final Layer layer;
    private final int number;

    Job(String tag, Yield yield, Layer layer, int number) {
        this.tag = tag;
        this.yield = yield;
        this.layer = layer;
        this.number = number;
    }

    /** Работа по номеру, под которым она хранится в мире (номер в списке плюс один); ноль — {@code null}. */
    public static Job of(int stored) {
        return stored <= 0 || stored > VALUES.length ? null : VALUES[stored - 1];
    }

    /** Номер, под которым работа хранится в мире: ноль занят под «никакой». */
    public int stored() {
        return ordinal() + 1;
    }

    /** Метка типа юнита, который умеет эту работу. */
    public String tag() {
        return tag;
    }

    public Yield yield() {
        return yield;
    }

    /** Поле записи улучшений, в котором лежит это улучшение; {@code null} — работа улучшения не оставляет. */
    public Layer layer() {
        return layer;
    }

    /**
     * Место работы на клетке, от нуля до {@link #SLOTS}: работы с одним местом друг друга вытесняют, с разными —
     * идут одновременно.
     */
    public int slot() {
        return layer == null ? SLOTS - 1 : layer.ordinal();
    }

    /**
     * Запись клетки, на которой есть только это улучшение. Записи улучшений из разных полей можно
     * складывать через {@code |}.
     */
    public int code() {
        return layer == null ? 0 : number << layer.shift;
    }

    /** Есть ли это улучшение в записи улучшений клетки. */
    public boolean in(int improvements) {
        if (layer == null) {
            return false;
        }
        int found = layer.of(improvements);
        return layer.levels ? found >= number : found == number;
    }

    /** Запись улучшений клетки после того, как на ней появилось это: прежнее из того же поля вытеснено. */
    public int addTo(int improvements) {
        return layer == null ? improvements : layer.clear(improvements) | code();
    }

    /**
     * Запись улучшений клетки после разорения: пропадает одно улучшение — из старшего непустого поля,
     * то есть сначала сооружение, потом возделанное поле, последней дорога. В поле с уровнями пропадает
     * один уровень: от железной дороги остаётся дорога.
     */
    /**
     * Запись улучшений клетки после попадания обстрела: как после разорения, но сооружение (крепость,
     * колония, аэродром) обстрелу не поддаётся — пропадает возделанное поле, потом уровень пути.
     */
    public static int bombed(int improvements) {
        int structure = improvements & Layer.STRUCTURE.mask;
        return pillaged(improvements & ~Layer.STRUCTURE.mask) | structure;
    }

    public static int pillaged(int improvements) {
        for (int i = Layer.VALUES.length - 1; i >= 0; i--) {
            Layer layer = Layer.VALUES[i];
            int found = layer.of(improvements);
            if (found != 0) {
                return layer.clear(improvements) | (layer.levels ? found - 1 << layer.shift : 0);
            }
        }
        return improvements;
    }
}
