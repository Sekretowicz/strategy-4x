package dev.game4x.core.data;

import java.util.List;

/**
 * Числа одной работы рабочих.
 *
 * @param turns             объём работы в «базовых ходах рабочего» на клетке с ценой входа 1; на клетке
 *                          подороже объём умножается на цену входа
 * @param requiresTech      id технологии, без которой работа недоступна; {@code null} — не нужна
 * @param requiresResources id ресурсов, которые должны дойти хотя бы до одного города владельца
 * @param shields           сколько щитов законченная работа отдаёт ближайшему городу владельца рабочего (вырубка
 *                          леса; в Civ3 — «forest value in shields» правил); 0 — не отдаёт
 */
public record JobDef(Job job, int turns, String requiresTech, List<String> requiresResources, int shields) {

    public JobDef {
        requiresResources = requiresResources == null ? List.of() : List.copyOf(requiresResources);
        shields = Math.max(0, shields);
    }

    /** Работа, которая щитов не отдаёт. */
    public JobDef(Job job, int turns, String requiresTech, List<String> requiresResources) {
        this(job, turns, requiresTech, requiresResources, 0);
    }

    /** Работа, которой ресурсы не нужны. */
    public JobDef(Job job, int turns, String requiresTech) {
        this(job, turns, requiresTech, List.of());
    }
}
