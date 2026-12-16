package dev.game4x.core.diplomacy;

import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.data.DiplomacyParams;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Знакомство игроков и посольства. */
class DiplomacyRulesTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void unitsNextToEachOtherMeet() {
        World world = fixture.world();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(10, 10));
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(11, 11));
        world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(20, 20));

        DiplomacyRules.updateContacts(world);

        assertThat(DiplomacyRules.hasContact(world, 0, 1)).isTrue();
        assertThat(DiplomacyRules.hasContact(world, 1, 0)).isTrue();
        assertThat(DiplomacyRules.hasContact(world, 0, 2)).isFalse();
        assertThat(DiplomacyRules.hasContact(world, 1, 2)).isFalse();
    }

    @Test
    void touchingBordersAndUnitAtBorderMeet() {
        World world = fixture.world();
        // Границы радиуса 1: клетки (11,11) и (12,12) соседние.
        CityFounding.place(world, 0, fixture.at(10, 10), 1, "West", true);
        CityFounding.place(world, 1, fixture.at(13, 13), 1, "East", true);
        CityFounding.place(world, 2, fixture.at(30, 30), 1, "Far", true);
        assertThat(world.tileOwner(fixture.at(11, 11))).isZero();
        assertThat(world.tileOwner(fixture.at(12, 12))).isEqualTo(1);

        UnitRules.endTurn(world);

        assertThat(DiplomacyRules.hasContact(world, 0, 1)).isTrue();
        assertThat(DiplomacyRules.hasContact(world, 0, 2)).isFalse();

        // Юнит, подошедший к чужой границе, знакомит своего хозяина с её владельцем.
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(26, 26));
        DiplomacyRules.updateContacts(world);
        assertThat(DiplomacyRules.hasContact(world, 0, 2)).isFalse();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(28, 28));
        DiplomacyRules.updateContacts(world);
        assertThat(DiplomacyRules.hasContact(world, 0, 2)).isTrue();
        assertThat(DiplomacyRules.hasContact(world, 1, 2)).isFalse();
    }

    @Test
    void barbariansMeetNobody() {
        World world = fixture.world();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(10, 10));
        world.addUnit(DiplomacyFixture.WARRIOR, world.barbarianPlayer(), fixture.at(11, 11));

        DiplomacyRules.updateContacts(world);

        assertThat(DiplomacyRules.hasContact(world, 0, world.barbarianPlayer())).isFalse();
    }

    @Test
    void embassyNeedsContactTechCapitalGoldAndPeace() {
        World world = fixture.world();
        CityFounding.place(world, 0, fixture.at(8, 8), 3, "Home", true);
        CityFounding.place(world, 1, fixture.at(30, 30), 3, "Rival", false);

        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 0)).isEqualTo(DiplomacyRules.Embassy.SELF);
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, world.barbarianPlayer()))
                .isEqualTo(DiplomacyRules.Embassy.BARBARIANS);
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.NO_CONTACT);
        world.diplomacy().setContact(0, 1);
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.NO_TECH);
        world.players().learn(0, DiplomacyFixture.WRITING);
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.NO_CAPITAL);
        world.cities().setCapital(1, true);
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.NO_GOLD);
        world.players().setPlayerGold(0, 50);
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.AT_WAR);
        DiplomacyRules.makePeace(world, 0, 1);

        assertThat(DiplomacyRules.establishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.OK);

        assertThat(world.players().playerGold(0)).isEqualTo(20);
        assertThat(world.diplomacy().hasEmbassy(0, 1)).isTrue();
        assertThat(world.diplomacy().hasEmbassy(1, 0)).isFalse();
        assertThat(DiplomacyRules.embassyBetween(world, 1, 0)).isTrue();
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.ALREADY);
    }

    @Test
    void withoutDiplomacyInRulesThereAreNoEmbassies() {
        fixture.diplomacy = null;
        World world = fixture.acquainted();

        assertThat(world.rules().diplomacy()).isSameAs(DiplomacyParams.NONE);
        assertThat(DiplomacyRules.canEstablishEmbassy(world, 0, 1)).isEqualTo(DiplomacyRules.Embassy.NO_DIPLOMACY);
    }

    @Test
    void tagWithoutAnyTechIsOpenToAll() {
        World world = fixture.acquainted();

        assertThat(DiplomacyRules.knowsTag(world, 0, "no_such_tag")).isTrue();
        assertThat(DiplomacyRules.knowsTag(world, 0, dev.game4x.core.data.TechDef.TAG_PASSAGE)).isFalse();
    }

    @Test
    void diplomacyThresholdsAreValidated() {
        assertThatThrownBy(() -> new DiplomacyParams(20, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 40, 75))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Меню клетки «Contact ...»: хозяин видимого чужого юнита знакомится сразу; варвары и свои — нет. */
    @Test
    void contactThroughAForeignUnitMeetsAtOnce() {
        World world = fixture.world();
        int stranger = world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(20, 20));
        int own = world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(10, 10));
        int barbarian = world.addUnit(DiplomacyFixture.WARRIOR, world.barbarianPlayer(), fixture.at(30, 30));
        assertThat(world.diplomacy().hasContact(0, 1)).isFalse();

        assertThat(DiplomacyRules.contact(world, 0, own)).isEqualTo(World.NONE);
        assertThat(DiplomacyRules.contact(world, 0, barbarian)).isEqualTo(World.NONE);
        assertThat(DiplomacyRules.contact(world, 0, stranger)).isEqualTo(1);
        assertThat(world.diplomacy().hasContact(0, 1)).isTrue();
        assertThat(world.diplomacy().hasContact(0, 2)).isFalse();
    }
}
