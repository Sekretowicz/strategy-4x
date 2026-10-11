package dev.game4x.core.data;

import java.util.List;

/**
 * Числа одной работы рабочих.
 *
 * @param turns             объём работы в «базовых ходах рабочего» на клетке с ценой входа 1; на клетке
 *                          подороже объём умножается на цену входа
 * @param requiresTech      id технологии, без которой работа недоступна; {@code null} — не нужна
 * @param requiresResources id ресурсов, которые должны дойти хотя бы до одного города владельца
 */
public record JobDef(Job job, int turns, String requiresTech, List<String> requiresResources) {

    public JobDef {
        requiresResources = requiresResources == null ? List.of() : List.copyOf(requiresResources);
    }

    /** Работа, которой ресурсы не нужны. */
    public JobDef(Job job, int turns, String requiresTech) {
        this(job, turns, requiresTech, List.of());
    }
}
