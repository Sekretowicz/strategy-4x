package dev.game4x.core.combat;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CombatCalculatorTest {

    private static final UnitDef SPEARMAN = new UnitDef("spearman", 20, 1, 2, 1, 3,
            Set.of("infantry", "melee"), List.of(),
            List.of(new Modifier(Stat.DEFENSE, TagQuery.any("cavalry"), 100),
                    new Modifier(Stat.STRENGTH, TagQuery.any("gunpowder"), -50)));

    private static final UnitDef HORSEMAN = new UnitDef("horseman", 20, 2, 1, 2, 3,
            Set.of("cavalry", "mounted"), List.of(), List.of());

    private static final UnitDef MUSKETMAN = new UnitDef("musketman", 30, 2, 3, 1, 3,
            Set.of("infantry", "gunpowder"), List.of(), List.of());

    @Test
    void equalUnitsHaveEvenOdds() {
        var a = new UnitDef("a", 1, 1, 1, 1, 3, null, null, null);
        var b = new UnitDef("b", 1, 1, 1, 1, 3, null, null, null);
        assertThat(CombatCalculator.attackerWinProbability(CombatContext.fullHealth(a, b)))
                .isCloseTo(0.5, within(1e-9));
    }

    @Test
    void spearmanDoublesDefenseAgainstCavalry() {
        var ctx = CombatContext.fullHealth(HORSEMAN, SPEARMAN);
        assertThat(CombatCalculator.defenseStrength(ctx)).isEqualTo(4.0);
    }

    @Test
    void modifiersAreAdditive() {
        // +100% против кавалерии и +25% за укрепление = +125%, а не ×2 ×1.25
        var ctx = new CombatContext(HORSEMAN, 3, 0, SPEARMAN, 3, 25);
        assertThat(CombatCalculator.defenseStrength(ctx)).isEqualTo(4.5);
    }

    @Test
    void strengthModifierAppliesWhenAttackingToo() {
        var ctx = CombatContext.fullHealth(SPEARMAN, MUSKETMAN);
        assertThat(CombatCalculator.attackStrength(ctx)).isEqualTo(0.5);
    }

    @Test
    void woundedAttackerHasWorseOdds() {
        var healthy = CombatContext.fullHealth(HORSEMAN, SPEARMAN);
        var wounded = new CombatContext(HORSEMAN, 1, 0, SPEARMAN, 3, 0);
        assertThat(CombatCalculator.attackerWinProbability(wounded))
                .isLessThan(CombatCalculator.attackerWinProbability(healthy));
    }
}
