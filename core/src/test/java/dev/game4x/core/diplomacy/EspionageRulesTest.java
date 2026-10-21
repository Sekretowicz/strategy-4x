package dev.game4x.core.diplomacy;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.diplomacy.EspionageRules.Mission;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Миссии дипломатов и шпионов: кому и что открыто, посольство через экран шпионажа. */
class EspionageRulesTest {

    private static final int EMBASSY = 0;
    private static final int STEAL_TECH = 1;
    private static final int PLANT_SPY = 2;
    private static final int SABOTAGE = 3;
    private static final List<MissionDef> MISSIONS = List.of(
            new MissionDef(EspionageRules.MISSION_EMBASSY, "Build an Embassy", "", 20, true, false),
            new MissionDef(EspionageRules.MISSION_STEAL_TECH, "Steal Technology", "", 10, true, true),
            new MissionDef(EspionageRules.MISSION_PLANT_SPY, "Plant Spy", "", 60, false, true),
            new MissionDef(EspionageRules.MISSION_SABOTAGE, "Sabotage Production", "", 10, false, true));

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    private World world() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withMissions(MISSIONS);
        return fixture.acquainted();
    }

    @Test
    void embassyMissionEstablishesEmbassyForItsPrice() {
        World world = world();

        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE)).isEqualTo(Mission.OK);
        assertThat(EspionageRules.perform(world, 0, 1, EMBASSY, false, World.NONE)).isEqualTo(Mission.OK);

        assertThat(world.hasEmbassy(0, 1)).isTrue();
        assertThat(world.playerGold(0)).isEqualTo(1000 - DiplomacyFixture.DIPLOMACY.embassyCost());
        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE)).isEqualTo(Mission.ALREADY);
        // Посольство нельзя учредить шпионом: в правилах его проводят только дипломаты.
        assertThat(EspionageRules.canPerform(world, 0, 2, EMBASSY, true, World.NONE)).isEqualTo(Mission.WRONG_AGENT);
    }

    @Test
    void embassyRefusedByEmbassyRules() {
        World world = world();
        world.setPlayerGold(0, 0);

        assertThat(EspionageRules.perform(world, 0, 1, EMBASSY, false, World.NONE))
                .isEqualTo(Mission.EMBASSY_REFUSED);
        assertThat(world.hasEmbassy(0, 1)).isFalse();
    }

    @Test
    void diplomaticMissionsGoThroughEmbassy() {
        World world = world();

        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, World.NONE))
                .isEqualTo(Mission.NO_EMBASSY);
        world.setEmbassy(0, 1);
        // Правила пускают, механики кражи ещё нет.
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, World.NONE))
                .isEqualTo(Mission.NOT_IMPLEMENTED);
        assertThat(EspionageRules.canPerform(world, 0, 1, SABOTAGE, false, World.NONE))
                .isEqualTo(Mission.WRONG_AGENT);
        // Город цели — только её собственный.
        int ownCity = world.cityAt(fixture.at(8, 8));
        int targetCity = world.cityAt(fixture.at(30, 8));
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, ownCity)).isEqualTo(Mission.NO_CITY);
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, targetCity))
                .isEqualTo(Mission.NOT_IMPLEMENTED);
        assertThat(EspionageRules.perform(world, 0, 1, STEAL_TECH, false, targetCity))
                .isEqualTo(Mission.NOT_IMPLEMENTED);
    }

    @Test
    void diplomatsNeedEmbassyTechAndContact() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withMissions(MISSIONS);
        World world = fixture.world();
        world.setContact(0, 1);
        World unknown = new DiplomacyFixture().world();
        unknown.setContact(0, 1);
        unknown.learn(0, DiplomacyFixture.WRITING);

        assertThat(EspionageRules.diplomaticAdvance(world, 0)).isFalse();
        assertThat(EspionageRules.canConduct(world, 0)).isFalse();
        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE)).isEqualTo(Mission.NO_TECH);
        assertThat(EspionageRules.canPerform(unknown, 0, 1, EMBASSY, false, World.NONE))
                .isEqualTo(Mission.NO_DIPLOMACY);
        assertThat(EspionageRules.canPerform(world, 0, 0, EMBASSY, false, World.NONE)).isEqualTo(Mission.SELF);
        assertThat(EspionageRules.canPerform(world, 0, world.barbarianPlayer(), EMBASSY, false, World.NONE))
                .isEqualTo(Mission.BARBARIANS);
    }

    @Test
    void spiesNeedIntelligenceCenter() {
        World world = world();

        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, true, World.NONE)).isEqualTo(Mission.NO_CENTER);
        assertThat(EspionageRules.espionageAdvance(world, 0)).isFalse();

        world.learn(0, DiplomacyFixture.IRON_WORKING);
        world.addBuilding(world.cityAt(fixture.at(8, 8)), DiplomacyFixture.INTELLIGENCE_AGENCY);

        assertThat(EspionageRules.espionageAdvance(world, 0)).isTrue();
        assertThat(EspionageRules.intelligenceCenter(world, 0)).isTrue();
        assertThat(EspionageRules.intelligenceCenter(world, 1)).isFalse();
        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, true, World.NONE))
                .isEqualTo(Mission.NOT_IMPLEMENTED);
        // Без внедрённого шпиона остальные шпионские миссии закрыты.
        assertThat(EspionageRules.canPerform(world, 0, 1, SABOTAGE, true, World.NONE)).isEqualTo(Mission.NO_SPY);
        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, false, World.NONE))
                .isEqualTo(Mission.WRONG_AGENT);
    }

    @Test
    void noMissionsNoEspionage() {
        World world = fixture.acquainted();

        assertThat(EspionageRules.diplomaticAdvance(world, 0)).isTrue();
        assertThat(EspionageRules.canConduct(world, 0)).isFalse();
        assertThat(world.buildings().get(DiplomacyFixture.INTELLIGENCE_AGENCY).tags())
                .contains(BuildingDef.TAG_SPY_MISSIONS);
    }
}
