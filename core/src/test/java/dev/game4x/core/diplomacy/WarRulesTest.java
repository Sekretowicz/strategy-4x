package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.diplomacy.DealRules.Offer;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityTransfer;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Счёт войны (WarRules), вечная обида за разрушенный город, обида после мира, город по сделке. */
class WarRulesTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void warRecordStartsAfreshWithEachWar() {
        World world = fixture.acquainted();
        DiplomacyRules.declareWar(world, 0, 1);
        WarRules.unitKilled(world, 0, 1, DiplomacyFixture.WARRIOR);
        WarRules.unitKilled(world, 0, 1, DiplomacyFixture.WARRIOR);
        WarRules.unitKilled(world, 1, 0, DiplomacyFixture.WARRIOR);
        // С третьим войны нет: не в счёт.
        WarRules.unitKilled(world, 0, 2, DiplomacyFixture.WARRIOR);
        world.advanceTurn();
        world.advanceTurn();

        assertThat(WarRules.kills(world, 0, 1)).isEqualTo(2);
        assertThat(WarRules.kills(world, 1, 0)).isEqualTo(1);
        assertThat(WarRules.kills(world, 0, 2)).isZero();
        assertThat(WarRules.turns(world, 0, 1)).isEqualTo(2);
        assertThat(WarRules.turns(world, 0, 2)).isZero();

        DiplomacyRules.makePeace(world, 0, 1);
        DiplomacyRules.declareWar(world, 1, 0);
        assertThat(WarRules.kills(world, 0, 1)).isZero();
        assertThat(WarRules.turns(world, 0, 1)).isZero();
    }

    @Test
    void capturedCitiesAndTerritoryAreCounted() {
        World world = fixture.acquainted();
        int city = CityFounding.place(world, 1, fixture.at(12, 8), 3, "Border", false);
        DiplomacyRules.declareWar(world, 0, 1);
        int before = WarRules.tilesGained(world, 0, 1);
        // Город второго у самой столицы первого: их клетки соприкасаются и спорят за культуру; с третьим — нет.
        int contested = WarRules.contested(world, 0, 1);

        CityTransfer.capture(world, city, 0);

        assertThat(before).isZero();
        assertThat(contested).isPositive();
        assertThat(WarRules.contested(world, 0, 2)).isZero();
        assertThat(WarRules.citiesHeld(world, 0, 1)).isEqualTo(1);
        assertThat(WarRules.tilesGained(world, 0, 1)).isPositive();
        assertThat(WarRules.tilesGained(world, 1, 0)).isNegative();
        // Взятый город теперь свой: спорить у столицы первого больше не с кем.
        assertThat(WarRules.contested(world, 0, 1)).isLessThan(contested);
    }

    @Test
    void alliesAreCountedOnEachSide() {
        World world = fixture.acquainted();
        world.players().learn(2, DiplomacyFixture.WRITING);
        world.diplomacy().setEmbassy(0, 2);
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(DealRules.sign(world, 0, 2, new long[] {DealRules.item(Kind.ALLIANCE, 0, 1, 0)}))
                .isEqualTo(Offer.OK);

        assertThat(WarRules.allies(world, 0, 1)).isEqualTo(1);
        assertThat(WarRules.allies(world, 1, 0)).isZero();
    }

    @Test
    void razedCityIsAGrudgeForever() {
        World world = fixture.acquainted();
        DiplomacyRules.declareWar(world, 0, 1);

        WarRules.cityRazed(world, 0, 1);
        for (int turn = 0; turn < 200; turn++) {
            AttitudeRules.endTurn(world);
        }
        DiplomacyRules.makePeace(world, 0, 1);
        for (int turn = 0; turn < 200; turn++) {
            AttitudeRules.endTurn(world);
        }

        assertThat(WarRules.razed(world, 0, 1)).isEqualTo(1);
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.RAZED_CITY)).isEqualTo(6 * AttitudeRules.SCALE);
        // Обида за войну после мира сошла, за город — нет.
        assertThat(AttitudeRules.grievance(world, 1, 0, Grievance.WAR)).isZero();
    }

    @Test
    void theLessTheAcceptorAsksTheSmallerTheProposersGrudge() {
        World free = fixture.acquainted();
        World paid = fixture.acquainted();
        for (World world : new World[] {free, paid}) {
            DiplomacyRules.declareWar(world, 1, 0);
        }
        int grudge = AttitudeRules.grievance(free, 0, 1, Grievance.WAR);

        // Жертва (0) предлагает мир: даром — или с 300 золотых тому, кто напал.
        DealRules.sign(free, 0, 1, new long[] {DealRules.item(Kind.PEACE, 0)});
        DealRules.sign(paid, 0, 1, new long[] {DealRules.item(Kind.PEACE, 0),
                DealRules.item(Kind.GOLD, 0, DealRules.NO_ARG, 300)});

        // Мерка — цена мира (100) за город предложившего (1): даром снимается 75 %, при 300 — четверть от того.
        assertThat(AttitudeRules.grievance(free, 0, 1, Grievance.WAR)).isEqualTo(grudge - grudge * 75 / 100);
        assertThat(AttitudeRules.grievance(paid, 0, 1, Grievance.WAR))
                .isEqualTo(grudge - grudge * 75 / 100 * 100 / 400);
    }

    @Test
    void cityChangesHandsByDealAndItsGarrisonGoesHome() {
        World world = fixture.acquainted();
        int city = CityFounding.place(world, 1, fixture.at(30, 14), 4, "Ceded", false);
        int guard = world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 14));
        DiplomacyRules.declareWar(world, 0, 1);

        assertThat(DealRules.sign(world, 1, 0, new long[] {DealRules.item(Kind.PEACE, 1),
                DealRules.item(Kind.CITY, 1, city, 0)})).isEqualTo(Offer.OK);

        assertThat(world.cities().owner(world.cityAt(fixture.at(30, 14)))).isZero();
        assertThat(world.units().tile(guard)).isEqualTo(fixture.at(30, 8));
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
        // Отданный город — не взятый: в счёт войны не идёт.
        assertThat(world.cities().conquered(world.cityAt(fixture.at(30, 14)))).isFalse();
    }
}
