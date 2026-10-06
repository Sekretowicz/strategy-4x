package dev.game4x.core.data;

/**
 * Уровень боевого опыта юнита: новобранец, обычный, ветеран, элита.
 *
 * @param name              название для игрока
 * @param hitPoints         очки здоровья обычного юнита этого уровня; тип юнита может прибавлять свои
 * @param retreatPercent    шанс быстрого юнита отступить из боя с медленным, когда осталось одно очко
 * @param promotionPermille шанс в тысячных после победы подняться на следующий уровень
 */
public record ExperienceLevel(String name, int hitPoints, int retreatPercent, int promotionPermille) {
}
