package dev.game4x.playtest;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Правила плейтеста действительно читаются из {@code biq/conquests.biq}: файл на месте, он тот самый, и числа в
 * нём — числа стандартных правил Conquests, а не чьи-то ещё. Тест не пропускается: без файла сборка падает.
 */
class BiqRulesTest {

    private final BiqRules biq = BiqRules.conquests();

    /** Карта стандартного размера берёт OCN из своей записи файла, любая другая — оценку по площади. */
    @Test
    void optimalCitiesComeFromTheFileOnStandardSizesAndFromTheEstimateOtherwise() {
        assertThat(biq.optimalCities(60, 60)).isEqualTo(14);
        assertThat(biq.optimalCities(80, 80)).isEqualTo(17);
        assertThat(biq.optimalCities(100, 100)).isEqualTo(20);
        assertThat(biq.optimalCities(130, 130)).isEqualTo(28);
        assertThat(biq.optimalCities(160, 160)).isEqualTo(36);
        assertThat(biq.optimalCities(50, 50)).isEqualTo(13);
        assertThat(biq.optimalCities(140, 100)).isEqualTo(25);
        assertThat(biq.rules().optimalCities()).isEqualTo(20);
    }

    /**
     * Размеры мира и стартовые юниты стандартных правил: пять размеров с числом держав оригинала, поселенец и
     * рабочий у всех, разведчик (Scout) у экспансионистов. Сходятся все поля — значит, смещения записей прочитаны верно.
     */
    @Test
    void worldSizesAndStartUnitsAreTheOriginalOnes() {
        assertThat(biq.worldSizes()).extracting(size -> size.name() + " " + size.width() + "x" + size.height()
                        + " " + size.civs() + " civs, OCN " + size.optimalCities())
                .containsExactly("Tiny 60x60 4 civs, OCN 14", "Small 80x80 6 civs, OCN 17",
                        "Standard 100x100 8 civs, OCN 20", "Large 130x130 12 civs, OCN 28",
                        "Huge 160x160 16 civs, OCN 36");
        assertThat(biq.startUnits().units()).containsExactly("settler", "worker");
        assertThat(biq.startUnits().scout()).isEqualTo("scout");
    }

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

    /** Ресурсы, без которых юнита не построить: как в оригинале. */
    @Test
    void unitsNeedTheOriginalResources() {
        assertThat(biq.unit("Warrior").requiresResources()).isEmpty();
        assertThat(biq.unit("Spearman").requiresResources()).isEmpty();
        assertThat(biq.unit("Swordsman").requiresResources()).containsExactly("iron");
        assertThat(biq.unit("Horseman").requiresResources()).containsExactly("horses");
        assertThat(biq.unit("Knight").requiresResources()).containsExactlyInAnyOrder("iron", "horses");
    }

    private void check(String name, int attack, int defense, int moves, int cost) {
        UnitDef unit = biq.unit(name);
        assertThat(new int[] {unit.attack(), unit.defense(), unit.moves(), unit.cost()}).as(name)
                .containsExactly(attack, defense, moves, cost);
    }

    /** Содержание юнитов — из записей GOVT: бесплатных на державу, посёлок, город, мегаполис и золото за юнита. */
    @Test
    void unitSupportIsTheOriginalOne() {
        assertThat(biq.rules().governments()).extracting(government -> government.name() + " "
                        + government.support().free() + "/" + government.support().perTown() + "/"
                        + government.support().perCity() + "/" + government.support().perMetropolis() + " "
                        + government.support().goldPerUnit())
                .containsExactly("Anarchy -1/0/0/0 1", "Despotism 0/4/4/4 1", "Monarchy 0/2/4/8 1",
                        "Communism 0/6/6/6 1", "Republic 0/1/3/4 2", "Democracy 0/0/0/0 1", "Fascism 0/4/7/10 1",
                        "Feudalism 0/5/2/1 3");
        // Постройки не содержатся только при анархии.
        assertThat(biq.rules().governments()).filteredOn(government -> !government.buildingUpkeep())
                .extracting(GovernmentDef::name).containsExactly("Anarchy");
    }

    /**
     * Коррупция: тип записи GOVT (смещение 376) даёт набор чисел из {@code data/corruption}, суд и полицейский участок
     * найдены по биту 0x100 поля улучшений, процент оптимального числа городов — из уровня сложности DIFF; дворец снимает все потери в своём городе, второй дворец
     * снижает потолок потерь, торговые цивилизации терпят на четверть больше городов.
     */
    @Test
    void corruptionComesFromTheTableAndTheBuildings() {
        assertThat(biq.rules().governments()).extracting(government -> government.name() + " "
                        + government.corruption())
                .containsExactly("Anarchy wasteful", "Despotism rampant", "Monarchy problematic",
                        "Communism communal", "Republic nuisance", "Democracy minimal", "Fascism nuisance",
                        "Feudalism problematic");
        // Праздник (по памяти об игре, не из файла): щиты клеткам со щитами — монархия, коммунизм, фашизм; торговля — республика и демократия.
        assertThat(biq.rules().governments()).extracting(government -> government.name() + " "
                        + government.celebration().stream().map(Modifier::stat).toList())
                .containsExactly("Anarchy []", "Despotism []", "Monarchy [SHIELD_TILE_SHIELDS]",
                        "Communism [SHIELD_TILE_SHIELDS]", "Republic [TRADE_TILE_COMMERCE]",
                        "Democracy [TRADE_TILE_COMMERCE]", "Fascism [SHIELD_TILE_SHIELDS]", "Feudalism []");
        BuildingDef palace = biq.building("Palace");
        assertThat(palace.modifiers()).extracting(Modifier::stat, Modifier::percent)
                .contains(tuple(Stat.CORRUPTION, -100), tuple(Stat.CORRUPTION_CAP, -100));
        for (String name : new String[] {"Courthouse", "Police Station"}) {
            assertThat(biq.building(name).modifiers()).extracting(Modifier::stat, Modifier::percent)
                    .contains(tuple(Stat.CORRUPTION, -20), tuple(Stat.CORRUPTION_CAP, -10));
        }
        assertThat(biq.building("Library").modifiers()).extracting(Modifier::stat).doesNotContain(Stat.CORRUPTION);
        assertThat(biq.rules().optimalCitiesPercent()).isEqualTo(90);
        BuildingDef forbidden = biq.building("Forbidden Palace");
        assertThat(forbidden.modifiers()).extracting(Modifier::stat, Modifier::percent)
                .contains(tuple(Stat.CORRUPTION_CAP, -70));
        assertThat(biq.civ("Rome").modifiers()).extracting(Modifier::stat, Modifier::percent)
                .contains(tuple(Stat.CORRUPTION_OCN, 25));
    }

    @Test
    void uniqueUnitsBelongToTheirCivilizations() {
        assertThat(biq.uniqueUnits(biq.civ("Rome"))).extracting(UnitDef::id).containsExactly("legionary");
        assertThat(biq.uniqueUnits(biq.civ("Greece"))).extracting(UnitDef::id).containsExactly("hoplite");
        assertThat(biq.unit("Legionary").civs()).containsExactly(biq.civ("Rome").id());
    }

    /** Флаги построек «для черты» и то, что черты меняют числом: скидки и пороги культуры. */
    @Test
    void traitsDiscountTheirBuildingsAndWidenBorders() {
        assertThat(biq.building("Marketplace").tags()).contains(BuildingDef.TAG_COMMERCIAL);
        assertThat(biq.building("Harbor").tags()).contains(BuildingDef.TAG_COMMERCIAL);
        assertThat(biq.building("The Pyramids").tags()).contains(BuildingDef.TAG_INDUSTRIOUS);
        assertThat(biq.building("Factory").tags())
                .doesNotContain(BuildingDef.TAG_COMMERCIAL, BuildingDef.TAG_INDUSTRIOUS);
        assertThat(biq.building("Temple").tags()).doesNotContain(BuildingDef.TAG_COMMERCIAL);

        assertThat(biq.civ("Rome").modifiers()).extracting(Modifier::stat, Modifier::percent)
                .containsExactly(tuple(Stat.BUILDING_COST, -50), tuple(Stat.CORRUPTION_OCN, 25));
        assertThat(biq.civ("France").modifiers()).extracting(Modifier::stat).containsExactly(Stat.BUILDING_COST,
                Stat.CORRUPTION_OCN, Stat.BUILDING_COST);
        assertThat(biq.civ("Mongols").modifiers()).extracting(Modifier::stat, Modifier::percent)
                .containsExactly(tuple(Stat.BORDER_CULTURE, -20));
        assertThat(biq.civ("Aztecs").modifiers()).isEmpty();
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
