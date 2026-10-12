package dev.game4x.playtest;

import dev.game4x.core.data.UnitDef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Правила плейтеста действительно читаются из {@code biq/conquests.biq}: файл на месте, он тот самый, и числа в
 * нём — числа стандартных правил Conquests, а не чьи-то ещё. Тест не пропускается: без файла сборка падает.
 */
class BiqRulesTest {

    private final BiqRules biq = BiqRules.conquests();

    @Test
    void loadsTheStockRulesFile() {
        assertThat(biq.sha256()).isEqualTo(BiqRules.SHA256);
        assertThat(biq.file()).isRegularFile();
        assertThat(biq.sections()).containsKeys("PRTO", "RACE", "TECH", "BLDG", "GOVT", "RULE");
        // Стандартные правила: 31 цивилизация без варваров, 83 технологии.
        assertThat(biq.playableCivs()).hasSize(31);
        assertThat(biq.techs()).hasSize(83);
        assertThat(biq.units()).hasSizeGreaterThan(100);
        assertThat(biq.buildings()).hasSizeGreaterThan(60);
    }

    /** Числа известных юнитов оригинала: атака, защита, скорость, цена. */
    @Test
    void unitNumbersAreTheOriginalOnes() {
        check("Warrior", 1, 1, 1, 10);
        check("Spearman", 1, 2, 1, 20);
        check("Archer", 2, 1, 1, 20);
        check("Horseman", 2, 1, 2, 30);
        check("Swordsman", 3, 2, 1, 30);
        check("Legionary", 3, 3, 1, 30);
        check("Hoplite", 1, 3, 1, 20);
        check("Immortals", 4, 2, 1, 30);
        check("Bowman", 2, 2, 1, 20);
        assertThat(biq.unit("Settler").populationCost()).isEqualTo(2);
    }

    private void check(String name, int attack, int defense, int moves, int cost) {
        UnitDef unit = biq.unit(name);
        assertThat(new int[] {unit.attack(), unit.defense(), unit.moves(), unit.cost()}).as(name)
                .containsExactly(attack, defense, moves, cost);
    }

    @Test
    void uniqueUnitsBelongToTheirCivilizations() {
        assertThat(biq.uniqueUnits(biq.civ("Rome"))).extracting(UnitDef::id).containsExactly("legionary");
        assertThat(biq.uniqueUnits(biq.civ("Greece"))).extracting(UnitDef::id).containsExactly("hoplite");
        assertThat(biq.unit("Legionary").civs()).containsExactly(biq.civ("Rome").id());
    }

    @Test
    void namesAreFoundByIdOrTitle() {
        assertThat(biq.civ("rome")).isSameAs(biq.civ("Rome"));
        assertThat(biq.tech("Iron Working")).isSameAs(biq.tech("iron_working"));
        assertThat(biq.civ("Rome").leader()).isEqualTo("Caesar");
    }

    /** Чего в файле нет, того плейтест не получит — ни цивилизации, ни юнита. */
    @Test
    void inventedNamesAreRefused() {
        assertThatThrownBy(() -> biq.civ("Atlantis")).isInstanceOf(BiqRules.UnknownName.class)
                .hasMessageContaining("rome");
        assertThatThrownBy(() -> biq.unit("Laser Legionary")).isInstanceOf(BiqRules.UnknownName.class)
                .hasMessageContaining("legionary");
        assertThatThrownBy(() -> biq.tech("Warp Drive")).isInstanceOf(BiqRules.UnknownName.class);
        assertThatThrownBy(() -> biq.building("Death Star")).isInstanceOf(BiqRules.UnknownName.class);
    }
}
