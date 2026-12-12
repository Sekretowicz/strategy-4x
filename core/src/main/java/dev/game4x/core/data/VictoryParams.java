package dev.game4x.core.data;

/**
 * Условия победы и режимы партии: что включено и с какими числами. Что из этого следует, решает
 * {@code core.mechanics.VictoryRules}.
 *
 * @param modes                       включённые режимы: биты {@link Mode#bit()}
 * @param turnLimit                   после стольких ходов партия кончается, побеждает лучший по очкам
 *                                    победы (если они включены) или по счёту; 0 — предела нет
 * @param pointLimit                  столько очков победы приносят победу; 0 — предела нет
 * @param citiesLost                  в режиме «выбывание» держава выбывает, потеряв столько городов
 * @param cityCulture                 культура одного города, приносящая культурную победу; 0 — так не победить
 * @param civCulture                  культура всей державы, приносящая культурную победу; 0 — так не победить
 * @param dominationLandPercent       доля суши мира в своих границах для победы господством
 * @param dominationPopulationPercent доля населения мира для неё же
 * @param wonderPoints                очков победы за великое чудо — на каждые сто щитов его цены
 * @param unitPoints                  за побеждённого чужого юнита — на каждые десять щитов его цены
 * @param techPoints                  за изученную технологию — на единицу её цены
 * @param cityPoints                  за взятый город — на каждого его жителя
 * @param locationPoints              за ход, который свой юнит с защитой простоял на точке победы
 * @param coalition                   побеждают союзами: показатели держав, навсегда связанных миром,
 *                                    складываются, и победу получают все разом
 */
public record VictoryParams(
        int modes,
        int turnLimit,
        int pointLimit,
        int citiesLost,
        int cityCulture,
        int civCulture,
        int dominationLandPercent,
        int dominationPopulationPercent,
        int wonderPoints,
        int unitPoints,
        int techPoints,
        int cityPoints,
        int locationPoints,
        boolean coalition
) {
    /** Режим партии: способ победить или способ выбыть. */
    public enum Mode {
        /** Господство: доля суши и населения мира. */
        DOMINATION,
        /** Завоевание: в живых не осталось соперников. */
        CONQUEST,
        /** Культура: одного города или всей державы. */
        CULTURE,
        /** Очки победы: за точки победы, взятые города, побеждённых юнитов, технологии и чудеса. */
        VICTORY_POINTS,
        /** Выбывание: держава, потерявшая заданное число городов, выбывает. */
        ELIMINATION,
        /** Цареубийство: держава выбывает, потеряв короля. */
        REGICIDE,
        /** Массовое цареубийство: держава выбывает, потеряв всех королей. */
        MASS_REGICIDE,
        /** Космическая гонка: побеждает собравший космический корабль; без режима части корабля не строятся. */
        SPACE_RACE;

        public int bit() {
            return 1 << ordinal();
        }
    }

    /** Победы в игре нет: никто не выбывает и не выигрывает. */
    public static final VictoryParams NONE = new VictoryParams(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);

    public VictoryParams {
        if (turnLimit < 0 || pointLimit < 0 || citiesLost < 0 || cityCulture < 0 || civCulture < 0
                || dominationLandPercent < 0 || dominationLandPercent > 100
                || dominationPopulationPercent < 0 || dominationPopulationPercent > 100) {
            throw new IllegalArgumentException("Victory limits out of range");
        }
    }

    /** Набор режимов одним числом для первого параметра. */
    public static int modes(Mode... modes) {
        int bits = 0;
        for (Mode mode : modes) {
            bits |= mode.bit();
        }
        return bits;
    }

    public boolean has(Mode mode) {
        return (modes & mode.bit()) != 0;
    }

    /** Есть ли в партии что считать: включён хоть один режим или предел ходов. */
    public boolean enabled() {
        return modes != 0 || turnLimit > 0;
    }
}
