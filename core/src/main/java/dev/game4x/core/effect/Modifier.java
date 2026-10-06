package dev.game4x.core.effect;

/**
 * Процентный модификатор. Модификаторы СКЛАДЫВАЮТСЯ, а затем применяются один раз
 * (как в Civ4): +100% и -50% дают +50%. Это сознательное решение — см. docs/DESIGN.md.
 *
 * <p>Это первый, «боевой» кусок будущей единой системы эффектов. Тот же формат
 * (источник → условие → параметр → величина) будет использоваться для построек,
 * технологий, цивиков и мэров.
 */
public record Modifier(Stat stat, TagQuery vs, int percent) {

    public Modifier {
        if (stat == null) {
            throw new IllegalArgumentException("Modifier.stat is required");
        }
        vs = vs == null ? new TagQuery(null, null, null) : vs;
    }
}
