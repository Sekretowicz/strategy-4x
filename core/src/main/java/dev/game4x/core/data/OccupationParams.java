package dev.game4x.core.data;

/**
 * Числа правил о захваченных городах и чужих жителях: сопротивление, недовольство войной с родиной,
 * ассимиляция и переход города к сопернику. Пока приходят из импорта Civ3 (секция CULT и уровень
 * сложности), позже — из data/rules/*.json.
 *
 * <p>Отношение жителей к культуре захватчика — ступени {@link #culturePercent}: первая, чей порог
 * «культура владельца города к культуре их державы, в процентах» выполнен; не выполнен ни один — последняя.
 *
 * @param culturePercent  пороги ступеней по убыванию: культура владельца в процентах от культуры их державы
 * @param resistPercent   шанс жителя начать сопротивляться при захвате, по ступеням
 * @param keepPercent     шанс сопротивляющегося не сдаться, когда его усмиряют, по ступеням
 * @param quelledPerUnit  скольких сопротивляющихся за ход может усмирить один юнит гарнизона
 * @param motherCountry   недовольны ли жители, с чьей державой владелец города воюет
 * @param flipDistance    знаменатель шанса перехода города при равном расстоянии до столиц; ноль — города
 *                        не переходят
 * @param flipSpread      во сколько раз, самое большее, расстояние до столиц меняет знаменатель в обе стороны
 */
public record OccupationParams(int[] culturePercent, int[] resistPercent, int[] keepPercent, int quelledPerUnit,
                               boolean motherCountry, int flipDistance, int flipSpread) {

    /** Захват проходит без последствий: ни сопротивления, ни переходов. */
    public static final OccupationParams NONE = new OccupationParams(new int[0], new int[0], new int[0], 0, false,
            0, 1);

    public OccupationParams {
        culturePercent = culturePercent.clone();
        resistPercent = resistPercent.clone();
        keepPercent = keepPercent.clone();
        if (culturePercent.length != resistPercent.length || culturePercent.length != keepPercent.length) {
            throw new IllegalArgumentException("Culture steps must have a resist and a keep chance each");
        }
        if (quelledPerUnit < 0 || flipDistance < 0 || flipSpread < 1) {
            throw new IllegalArgumentException("Occupation numbers must not be negative");
        }
    }

    /** Бывает ли сопротивление при захвате. */
    public boolean resistance() {
        return culturePercent.length > 0;
    }

    /** Есть ли у захвата хоть какие-то последствия. */
    public boolean active() {
        return resistance() || motherCountry || flipDistance > 0;
    }

    @Override
    public int[] culturePercent() {
        return culturePercent.clone();
    }

    @Override
    public int[] resistPercent() {
        return resistPercent.clone();
    }

    @Override
    public int[] keepPercent() {
        return keepPercent.clone();
    }

    /** Ступень отношения по культурам владельца города и державы его жителей. */
    public int step(long ownerCulture, long theirCulture) {
        // У кого культуры нет вовсе, того презирают, как бы мало её ни было у другого.
        if (ownerCulture > 0) {
            for (int i = 0; i < culturePercent.length; i++) {
                if (ownerCulture * 100 >= theirCulture * culturePercent[i]) {
                    return i;
                }
            }
        }
        return culturePercent.length - 1;
    }

    /** Шанс начать сопротивляться на ступени — без копии массива. */
    public int resist(int step) {
        return resistPercent[step];
    }

    /** Шанс не сдаться на ступени — без копии массива. */
    public int keep(int step) {
        return keepPercent[step];
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof OccupationParams params && java.util.Arrays.equals(culturePercent, params.culturePercent)
                && java.util.Arrays.equals(resistPercent, params.resistPercent)
                && java.util.Arrays.equals(keepPercent, params.keepPercent) && quelledPerUnit == params.quelledPerUnit
                && motherCountry == params.motherCountry && flipDistance == params.flipDistance
                && flipSpread == params.flipSpread;
    }

    @Override
    public int hashCode() {
        return java.util.Arrays.hashCode(resistPercent) * 31 + flipDistance;
    }
}
