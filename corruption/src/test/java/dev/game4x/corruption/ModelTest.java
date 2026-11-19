package dev.game4x.corruption;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelTest {

    private static final Table TABLE = Table.standard();
    private static final Weights NUISANCE = TABLE.preset("nuisance");
    private static final Weights RAMPANT = TABLE.preset("rampant");

    @Test
    void optimalCitiesFollowsOriginalFormula() {
        // OCN 24: нет поправок — 24; торговая цивилизация +25 % — 30; Nuisance (Gr 0.1) — 26; два чуда Gp 3/8 — 24·1.75 = 42.
        assertThat(Model.nopt(TABLE.preset("problematic"), 24, 0, 0)).isEqualTo(24);
        assertThat(Model.nopt(TABLE.preset("problematic"), 24, 250, 0)).isEqualTo(30);
        assertThat(Model.nopt(NUISANCE, 24, 0, 0)).isEqualTo(26);
        assertThat(Model.nopt(TABLE.preset("problematic"), 24, 0, 2)).isEqualTo(42);
        assertThat(Model.nopt(NUISANCE, 0, 0, 0)).isEqualTo(1);
    }

    @Test
    void distancePartIsLinearAndCapped() {
        assertThat(Model.distanceBp(NUISANCE, 0, 20, true)).isZero();
        assertThat(Model.distanceBp(NUISANCE, 10, 20, true)).isEqualTo(2500);
        assertThat(Model.distanceBp(NUISANCE, 20, 20, true)).isEqualTo(5000);
        assertThat(Model.distanceBp(NUISANCE, 50, 20, true)).isEqualTo(5000);
        // Вне торговой сети расстояние на четверть больше.
        assertThat(Model.distanceBp(NUISANCE, 8, 20, false)).isEqualTo(Model.distanceBp(NUISANCE, 10, 20, true));
        // Деспотия крадёт на расстоянии больше демократии.
        assertThat(Model.distanceBp(RAMPANT, 10, 20, true)).isGreaterThan(
                Model.distanceBp(TABLE.preset("minimal"), 10, 20, true));
    }

    @Test
    void sizePartIsSmoothMonotonicAndAnchoredOnOptimum() {
        int nopt = 20;
        assertThat(Model.sizeBp(NUISANCE, 0, nopt)).isZero();
        // На оптимуме — половина предела.
        assertThat(Model.sizeBp(NUISANCE, nopt, nopt)).isEqualTo(3000);
        int previous = 0;
        for (int cities = 0; cities <= 200; cities++) {
            int part = Model.sizeBp(NUISANCE, cities, nopt);
            assertThat(part).isGreaterThanOrEqualTo(previous);
            assertThat(part - previous).as("no cliff at %d cities", cities).isLessThanOrEqualTo(400);
            assertThat(part).isLessThanOrEqualTo(NUISANCE.sizeBp());
            previous = part;
        }
        // Сверхдержава в два раза выше оптимума теряет заметно больше, чем держава на оптимуме.
        assertThat(Model.sizeBp(NUISANCE, 2 * nopt, nopt)).isGreaterThan(Model.sizeBp(NUISANCE, nopt, nopt) + 1500);
    }

    @Test
    void armyStealsUnderEveryGovernmentExceptNone() {
        for (Weights w : TABLE.presets()) {
            int part = Model.armyBp(w, 5000, Model.armyFree(w, 5), 10);
            if (w.name().equals("none")) {
                assertThat(part).isZero();
            } else {
                assertThat(part).as(w.name()).isPositive();
            }
        }
    }

    @Test
    void armyTakesOnlyWhatExceedsFreeAllowance() {
        Weights armed = new Weights("armed", 0, 0, 0, 4000, 9000, 125, 0, 0, 100, 10, 50, 250);
        assertThat(Model.armyFree(armed, 5)).isEqualTo(50);
        assertThat(Model.armyBp(armed, 500, 500, 10)).isZero();
        assertThat(Model.armyBp(armed, 1000, 0, 10)).isEqualTo(2000);       // r = 1 → половина предела
        assertThat(Model.armyBp(armed, 3000, 2000, 10)).isEqualTo(2000);    // свободное не считается
        assertThat(Model.armyBp(armed, 1_000_000, 0, 10)).isLessThanOrEqualTo(4000);
        // Гладко: прибавка щита не даёт скачка.
        int previous = 0;
        for (long power = 0; power <= 20_000; power += 25) {
            int part = Model.armyBp(armed, power, 0, 10);
            assertThat(part - previous).isLessThanOrEqualTo(100);
            previous = part;
        }
    }

    @Test
    void buildingsAddUpInsteadOfMultiplying() {
        int nopt = 20;
        int bare = Model.totalBp(NUISANCE, 20, 20, true, nopt, nopt, 0, 0, 0, 0);
        assertThat(bare).isEqualTo(5000 + 3000);
        // Два здания по −20 % снимают 40 п. п., а не 0.5² = 75 %.
        assertThat(Model.totalBp(NUISANCE, 20, 20, true, nopt, nopt, 0, 0, 4000, 0)).isEqualTo(bare - 4000);
    }

    @Test
    void capLimitsTotalAndFallsWithWonders() {
        int nopt = 1;
        int huge = Model.totalBp(RAMPANT, 100, 20, false, 100, nopt, 0, 0, 0, 0);
        assertThat(huge).isEqualTo(9000);
        assertThat(Model.totalBp(RAMPANT, 100, 20, false, 100, nopt, 0, 0, 0, 7000)).isEqualTo(2000);
        assertThat(Model.totalBp(RAMPANT, 100, 20, false, 100, nopt, 0, 0, 0, 20_000)).isZero();
    }

    @Test
    void palaceEffectZeroesCorruptionWithoutSpecialCase() {
        // Дворец — просто здание с большим снятием и потолком: столица получает ноль общим путём.
        assertThat(Model.totalBp(RAMPANT, 0, 20, true, 30, 10, 0, 0, 10_000, 9000)).isZero();
    }

    @Test
    void communalHasFlatBaseAndNoDistance() {
        Weights communal = TABLE.preset("communal");
        assertThat(Model.totalBp(communal, 0, 20, true, 0, 10, 0, 0, 0, 0)).isEqualTo(2500);
        assertThat(Model.totalBp(communal, 19, 20, true, 0, 10, 0, 0, 0, 0)).isEqualTo(2500);
    }

    @Test
    void lostRoundsToNearestAndNeverExceedsRaw() {
        assertThat(Model.lost(10, 2500)).isEqualTo(3);   // 2.5 → 3
        assertThat(Model.lost(10, 2400)).isEqualTo(2);
        assertThat(Model.lost(10, 0)).isZero();
        assertThat(Model.lost(0, 5000)).isZero();
        assertThat(Model.lost(7, 10_000)).isEqualTo(7);
    }

    @Test
    void levelNamesAreDerivedFromNumbers() {
        assertThat(TABLE.levelOf(0)).isEqualTo("None");
        assertThat(TABLE.levelOf(1500)).isEqualTo("Minimal");
        assertThat(TABLE.levelOf(1501)).isEqualTo("Nuisance");
        assertThat(TABLE.levelOf(4000)).isEqualTo("Problematic");
        assertThat(TABLE.levelOf(9000)).isEqualTo("Rampant");
        assertThat(TABLE.levelOf(99_999)).isEqualTo("Rampant");
    }

    @Test
    void breakdownMatchesTotalAndSumsItsParts() {
        Breakdown b = Breakdown.of(NUISANCE, TABLE, 10, 20, true, 20, 20, 0, 0, 500, 0);
        assertThat(b.total()).isEqualTo(Model.totalBp(NUISANCE, 10, 20, true, 20, 20, 0, 0, 500, 0));
        assertThat(b.total()).isEqualTo(b.base() + b.distance() + b.size() + b.army() - b.reduction());
        assertThat(b.level()).isEqualTo(TABLE.levelOf(b.total()));
    }

    @Test
    void tableRejectsUnknownPresetAndBadWeights() {
        assertThatThrownBy(() -> TABLE.preset("rampnt")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Weights("x", -1, 0, 0, 0, 0, 100, 0, 0, 1, 0, 100, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(TABLE.presets()).extracting(Weights::name)
                .containsExactly("none", "minimal", "nuisance", "problematic", "wasteful", "rampant", "communal");
    }

    @Test
    void celebrationCutsDistancePartAndRaisesOptimum() {
        // Праздник: плата за расстояние вдвое ниже (waste), оптимум городов +OCN/4.
        int plain = Model.totalBp(NUISANCE, 20, 20, true, 20, 20, 0, 0, 0, 0);
        int celebrating = Model.totalBp(NUISANCE, 20, 20, true, 20, 20, 0, 0, 0, 0, NUISANCE.celebrationDistancePercent());
        assertThat(plain - celebrating).isEqualTo(2500);
        assertThat(Model.nopt(NUISANCE, 24, NUISANCE.celebrationNoptPm(), 0))
                .isGreaterThan(Model.nopt(NUISANCE, 24, 0, 0));
        // Дальше от оптимума плата за размер ниже.
        int nopt = Model.nopt(NUISANCE, 20, NUISANCE.celebrationNoptPm(), 0);
        assertThat(Model.sizeBp(NUISANCE, 20, nopt)).isLessThan(Model.sizeBp(NUISANCE, 20, Model.nopt(NUISANCE, 20, 0, 0)));
    }
}
