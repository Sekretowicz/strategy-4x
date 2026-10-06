package dev.game4x.core.data;

/**
 * Числа одной работы рабочих.
 *
 * @param turns        объём работы в «базовых ходах рабочего» на клетке с ценой входа 1; на клетке
 *                     подороже объём умножается на цену входа
 * @param requiresTech id технологии, без которой работа недоступна; {@code null} — не нужна
 */
public record JobDef(Job job, int turns, String requiresTech) {
}
