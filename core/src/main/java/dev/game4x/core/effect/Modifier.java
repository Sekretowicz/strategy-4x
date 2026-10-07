package dev.game4x.core.effect;

/**
 * Модификатор параметра: процент или плоская прибавка. Проценты СКЛАДЫВАЮТСЯ, а затем применяются
 * один раз (как в Civ4): +100% и -50% дают +50%. Это сознательное решение — см. docs/DESIGN.md.
 *
 * <p>Единый формат системы эффектов (источник → условие → параметр → величина): им описаны боевые
 * прибавки юнитов и действие построек; тем же будут описаны технологии, цивики и мэры.
 *
 * @param vs      условие по тегам того, к чему модификатор прикладывается: противника в бою, рельефа клетки
 * @param percent прибавка в процентах
 * @param flat    плоская прибавка; какой из двух величин параметр пользуется, сказано в {@link Stat}
 */
public record Modifier(Stat stat, TagQuery vs, int percent, int flat) {

    /** Процентный модификатор. */
    public Modifier(Stat stat, TagQuery vs, int percent) {
        this(stat, vs, percent, 0);
    }

    public Modifier {
        if (stat == null) {
            throw new IllegalArgumentException("Modifier.stat is required");
        }
        vs = vs == null ? new TagQuery(null, null, null) : vs;
    }
}
