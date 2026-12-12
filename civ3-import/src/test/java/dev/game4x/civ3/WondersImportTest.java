package dev.game4x.civ3;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.mechanics.UnitRules;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Космическая программа, части корабля и эффекты чудес из стандартных правил ({@code biq/conquests.biq}). */
class WondersImportTest {

    private static final BiqFile RULES = BiqFile.read(Path.of("../biq/conquests.biq"));
    private static final List<BuildingDef> BUILDINGS = Civ3Buildings.defs(RULES);

    private static BuildingDef named(String name) {
        return BUILDINGS.stream().filter(def -> def.name().equals(name)).findFirst().orElseThrow();
    }

    private static int flat(BuildingDef def, Stat stat) {
        return def.modifiers().stream().filter(m -> m.stat() == stat).mapToInt(Modifier::flat).sum();
    }

    private static int percent(BuildingDef def, Stat stat) {
        return def.modifiers().stream().filter(m -> m.stat() == stat).mapToInt(Modifier::percent).sum();
    }

    @Test
    void apolloOpensTenBuildablePartsOfOneEach() {
        BuildingDef apollo = named("Apollo Program");
        assertThat(apollo.kind()).isEqualTo(BuildingDef.Kind.SMALL_WONDER);
        assertThat(apollo.tags()).contains(BuildingDef.TAG_SPACE_PROGRAM, BuildingDef.TAG_BUILDABLE);
        List<BuildingDef> parts = BUILDINGS.stream().filter(def -> flat(def, Stat.SPACESHIP) > 0).toList();
        assertThat(parts).hasSize(10).allSatisfy(part -> {
            assertThat(part.tags()).contains(BuildingDef.TAG_BUILDABLE);
            assertThat(flat(part, Stat.SPACESHIP)).isEqualTo(1);
        });
        assertThat(named("SS Engine").requiresTech()).isNotNull();
    }

    @Test
    void wonderFlagsBecomeEffects() {
        assertThat(named("The Pyramids").modifiers()).extracting(Modifier::stat).contains(Stat.GRANTS_CONTINENT);
        assertThat(named("The Great Wall").modifiers()).extracting(Modifier::stat).contains(Stat.GRANTS_CONTINENT);
        assertThat(percent(named("The Great Wall"), Stat.VS_BARBARIANS)).isEqualTo(100);
        assertThat(flat(named("Magellan's Voyage"), Stat.SHIP_MOVES)).isEqualTo(1);
        assertThat(flat(named("The Great Lighthouse"), Stat.SHIP_MOVES)).isEqualTo(1);
        assertThat(percent(named("Copernicus' Observatory"), Stat.SCIENCE)).isEqualTo(100);
        assertThat(flat(named("The Colossus"), Stat.TRADE_TILE_COMMERCE)).isEqualTo(1);
        assertThat(flat(named("Longevity"), Stat.GROWTH_CITIZENS)).isEqualTo(1);
        assertThat(flat(named("Theory of Evolution"), Stat.FREE_TECHS)).isEqualTo(2);
        assertThat(named("The Great Library").tags()).contains(BuildingDef.TAG_SHARED_KNOWLEDGE);
        assertThat(named("Smith's Trading Company").tags()).contains(BuildingDef.TAG_PAYS_COMMERCIAL_UPKEEP);
    }

    @Test
    void unitUpgradesCostThreeGoldPerShieldAndLeonardoHalvesThem() {
        assertThat(Civ3Scenario.gameRules(RULES).upgradeGoldPerShield()).isEqualTo(3);
        assertThat(named("Leonardo's Workshop").tags()).contains(BuildingDef.TAG_HALF_UPGRADE_COST);
        List<UnitDef> units = Civ3Scenario.unitTypes(RULES);
        // «Upgrade Unit» стоит ровно у тех, кому есть во что улучшаться.
        assertThat(units).allSatisfy(unit -> assertThat(unit.tags().contains(UnitRules.TAG_UPGRADES))
                .as(unit.id()).isEqualTo(!unit.upgradesTo().isEmpty()));
        assertThat(units).filteredOn(unit -> unit.tags().contains(UnitRules.TAG_UPGRADES)).hasSizeGreaterThan(30);
    }
}
