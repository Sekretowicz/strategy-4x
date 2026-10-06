package dev.game4x.core.combat;

import dev.game4x.core.data.UnitDef;

/**
 * Всё, что влияет на исход одного боя.
 * extra*Percent — бонусы, не зависящие от типа противника: рельеф, укрепление, повышения,
 * постройки. Пока передаются снаружи; позже их будет собирать система эффектов.
 */
public record CombatContext(
        UnitDef attacker,
        int attackerHp,
        int extraAttackPercent,
        UnitDef defender,
        int defenderHp,
        int extraDefensePercent
) {
    public static CombatContext fullHealth(UnitDef attacker, UnitDef defender) {
        return new CombatContext(attacker, attacker.hitPoints(), 0, defender, defender.hitPoints(), 0);
    }
}
