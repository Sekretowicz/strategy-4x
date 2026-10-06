package dev.game4x.core.combat;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;

import java.util.Set;

/**
 * Бой «старого образца» (Civ3): серия раундов, в каждом один из юнитов теряет 1 HP.
 * Вероятность выиграть раунд = A / (A + D).
 *
 * <p>Класс — набор ЧИСТЫХ функций без побочных эффектов и без RNG. Поэтому его можно
 * вызывать сколько угодно раз: для выбора лучшего защитника в стеке, для оценки атак ИИ,
 * для подсказки шансов в интерфейсе. Сам бросок кубиков делается отдельно.
 */
public final class CombatCalculator {

    private CombatCalculator() {
    }

    /** Итоговая сила атакующего против конкретного защитника. */
    public static double attackStrength(CombatContext ctx) {
        int percent = ctx.extraAttackPercent()
                + sumPercent(ctx.attacker(), Stat.ATTACK, ctx.defender().tags());
        return apply(ctx.attacker().attack(), percent);
    }

    /** Итоговая сила защитника против конкретного атакующего. */
    public static double defenseStrength(CombatContext ctx) {
        int percent = ctx.extraDefensePercent()
                + sumPercent(ctx.defender(), Stat.DEFENSE, ctx.attacker().tags());
        return apply(ctx.defender().defense(), percent);
    }

    /** Вероятность того, что атакующий победит (точный расчёт динамическим программированием). */
    public static double attackerWinProbability(CombatContext ctx) {
        double a = attackStrength(ctx);
        double d = defenseStrength(ctx);
        if (a <= 0) return 0.0;
        if (d <= 0) return 1.0;
        double p = a / (a + d); // шанс атакующего выиграть один раунд

        int aHp = ctx.attackerHp();
        int dHp = ctx.defenderHp();
        // win[i][j] — шанс атакующего победить, когда у него i HP, у защитника j HP
        double[][] win = new double[aHp + 1][dHp + 1];
        for (int i = 1; i <= aHp; i++) {
            win[i][0] = 1.0;
        }
        for (int i = 1; i <= aHp; i++) {
            for (int j = 1; j <= dHp; j++) {
                win[i][j] = p * win[i][j - 1] + (1 - p) * win[i - 1][j];
            }
        }
        return win[aHp][dHp];
    }

    static int sumPercent(UnitDef unit, Stat situation, Set<String> opponentTags) {
        int sum = 0;
        for (Modifier m : unit.modifiers()) {
            boolean statApplies = m.stat() == situation || m.stat() == Stat.STRENGTH;
            if (statApplies && m.vs().matches(opponentTags)) {
                sum += m.percent();
            }
        }
        return sum;
    }

    /** Модификаторы суммируются и применяются один раз; сила не опускается ниже 10% базовой. */
    static double apply(int base, int percent) {
        int clamped = Math.max(percent, -90);
        return base * (100 + clamped) / 100.0;
    }
}
