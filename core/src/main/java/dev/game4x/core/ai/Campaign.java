package dev.game4x.core.ai;

import dev.game4x.core.world.World;

/**
 * Военный замысел игрока: какой город брать и как до него добраться. Неизменяемое значение, которое
 * {@link WarPlanner} считает заново каждый ход из мира: у ИИ своей памяти нет, замысел помнят приказы
 * юнитов ({@code UnitOrder.ASSAULT}, {@code FERRY}, {@code ESCORT} с клеткой-целью — клеткой города).
 *
 * @param player     чей замысел
 * @param city       город-цель
 * @param targetTile клетка города-цели: по ней юниты узнают «свою» кампанию
 * @param enemy      владелец города-цели
 * @param overseas   до цели не дойти посуху: войска везут транспорты
 * @param muster     где собираются войска: свой город на материке цели или порт (клетка)
 * @param landing    клетка суши рядом с целью, куда высаживаются; {@link World#NONE} — сухопутный поход
 * @param drop       клетка воды рядом с {@link #landing}, где транспорт встаёт под высадку; {@link World#NONE} — сухопутный поход
 * @param need       сколько атаки ({@code CombatRules.attackPower}, сумма по группе) нужно, чтобы взять город
 * @param steps      длина пути от места сбора до города в шагах: морем — по воде до высадки, через плацдарм — и дальше
 *                   посуху ({@link LandReach}, {@link SeaReach})
 * @param turns      за сколько ходов группа дойдёт от места сбора до города: путь (морем — по воде до высадки, через
 *                   плацдарм — и дальше посуху) в шагах, делённых на скорость нападающих и транспорта
 */
public record Campaign(int player, int city, int targetTile, int enemy, boolean overseas, int muster, int landing,
                       int drop, long need, int steps, int turns) {
}
