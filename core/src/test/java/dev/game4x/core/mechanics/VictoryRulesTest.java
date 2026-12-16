package dev.game4x.core.mechanics;

import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.data.VictoryParams.Mode;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.VictoryRules.Win;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static dev.game4x.core.mechanics.VictoryFixture.KING;
import static dev.game4x.core.mechanics.VictoryFixture.SETTLER;
import static dev.game4x.core.mechanics.VictoryFixture.TANK;
import static dev.game4x.core.mechanics.VictoryFixture.WARRIOR;
import static dev.game4x.core.mechanics.VictoryFixture.WONDER;
import static org.assertj.core.api.Assertions.assertThat;

/** Победа и выбывание: режимы партии, очки победы, коалиции. */
class VictoryRulesTest {

    private final VictoryFixture fixture = new VictoryFixture();

    private int at(int x, int y) {
        return fixture.at(x, y);
    }

    /** Условия с одними режимами: пределов нет, очков ни за что не дают. */
    private static VictoryParams modes(Mode... modes) {
        return new VictoryParams(VictoryParams.modes(modes), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
    }

    /** Очки победы: предел, за юнита 5, за технологию 2, за жителя города 100, за точку 30, за чудо 25. */
    private static VictoryParams points(int limit, int turnLimit, boolean coalition) {
        return new VictoryParams(VictoryParams.modes(Mode.VICTORY_POINTS), turnLimit, limit, 0, 0, 0, 0, 0, 25, 5, 2,
                100, 30, coalition);
    }

    @Test
    void nothingHappensWithoutVictoryRules() {
        World world = fixture.world();
        world.addUnit(WARRIOR, 0, at(10, 10));
        for (int turn = 0; turn < 5; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);
        assertThat(world.victory().playerDefeated(1)).isFalse();
    }

    @Test
    void conquestIsWonWhenTheLastRivalLosesItsLastCity() {
        fixture.victory = modes(Mode.CONQUEST);
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 2, "Rome", true);
        CityFounding.place(world, 1, at(20, 20), 2, "Carthage", true);
        int straggler = world.addUnit(WARRIOR, 1, at(30, 30));
        int tank = world.addUnit(TANK, 0, at(18, 20));
        UnitRules.endTurn(world);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);

        assertThat(UnitRules.move(world, tank, at(20, 20))).isEqualTo(UnitRules.Move.OK);
        assertThat(world.cities().owner(world.cityAt(at(20, 20)))).isZero();
        UnitRules.endTurn(world);

        // Города нет, поселенца нет — держава уничтожена вместе с уцелевшим отрядом.
        assertThat(world.victory().playerDefeated(1)).isTrue();
        assertThat(world.units().exists(straggler)).isFalse();
        assertThat(VictoryRules.win(world)).isEqualTo(Win.CONQUEST);
        assertThat(VictoryRules.winner(world)).isZero();
        assertThat(VictoryRules.won(world, 1)).isFalse();
    }

    @Test
    void destroyedPlayerIsOutEvenWithoutVictory() {
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 2, "Rome", true);
        CityFounding.place(world, 1, at(20, 20), 2, "Carthage", true);
        int straggler = world.addUnit(WARRIOR, 1, at(30, 30));
        int tank = world.addUnit(TANK, 0, at(18, 20));
        UnitRules.endTurn(world);
        assertThat(world.victory().playerDefeated(1)).isFalse();

        assertThat(UnitRules.move(world, tank, at(20, 20))).isEqualTo(UnitRules.Move.OK);
        UnitRules.endTurn(world);

        // Победы нет, но держава без городов и поселенцев, у которой города отбирали, выбывает.
        assertThat(world.victory().playerDefeated(1)).isTrue();
        assertThat(world.units().exists(straggler)).isFalse();
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);
        // Война с выбывшим кончилась: добивший свободен для новой войны и союза.
        assertThat(world.diplomacy().atWar(0, 1)).isFalse();
        assertThat(DiplomacyRules.atWar(world, 0)).isFalse();
    }

    @Test
    void settlerKeepsACitylessPlayerAlive() {
        fixture.victory = modes(Mode.CONQUEST);
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 2, "Rome", true);
        CityFounding.place(world, 1, at(20, 20), 2, "Carthage", true);
        world.addUnit(SETTLER, 1, at(30, 30));
        int tank = world.addUnit(TANK, 0, at(18, 20));

        UnitRules.move(world, tank, at(20, 20));
        UnitRules.endTurn(world);

        assertThat(world.victory().playerDefeated(1)).isFalse();
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);
    }

    @Test
    void regicideWipesThePlayerWhoseKingIsKilled() {
        fixture.victory = modes(Mode.REGICIDE, Mode.CONQUEST);
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 2, "Rome", true);
        CityFounding.place(world, 1, at(20, 20), 2, "Carthage", true);
        CityFounding.place(world, 2, at(30, 30), 2, "Athens", true);
        CityFounding.place(world, 1, at(30, 10), 4, "Utica", false);
        world.addUnit(KING, 1, at(24, 24));
        int guard = world.addUnit(WARRIOR, 1, at(30, 10));
        int tank = world.addUnit(TANK, 0, at(22, 24));

        assertThat(CombatRules.attack(world, tank, at(24, 24), new SplittableRandom(1)))
                .isEqualTo(CombatRules.Attack.OK);

        assertThat(world.victory().playerDefeated(1)).isTrue();
        assertThat(world.units().exists(guard)).isFalse();
        assertThat(world.cities().count()).isEqualTo(2);
        assertThat(world.cityAt(at(20, 20))).isEqualTo(World.NONE);
        assertThat(world.tileOwner(at(30, 10))).isEqualTo(World.NONE);
        // Уцелевшие города целы и стоят под своими номерами.
        int athens = world.cityAt(at(30, 30));
        assertThat(world.cities().name(athens)).isEqualTo("Athens");
        assertThat(world.cities().owner(athens)).isEqualTo(2);
        assertThat(world.tileBorderCity(at(30, 30))).isEqualTo(athens);
        // Третий ещё в игре — победы нет.
        UnitRules.endTurn(world);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);
    }

    @Test
    void massRegicideNeedsEveryKing() {
        fixture.victory = modes(Mode.MASS_REGICIDE);
        World world = fixture.world();
        world.addUnit(KING, 1, at(24, 24));
        world.addUnit(KING, 1, at(30, 30));
        int tank = world.addUnit(TANK, 0, at(22, 24));

        CombatRules.attack(world, tank, at(24, 24), new SplittableRandom(1));
        assertThat(world.victory().playerDefeated(1)).isFalse();

        int other = world.addUnit(TANK, 0, at(28, 30));
        CombatRules.attack(world, other, at(30, 30), new SplittableRandom(1));
        assertThat(world.victory().playerDefeated(1)).isTrue();
    }

    @Test
    void eliminationWipesThePlayerWhoLosesTooManyCities() {
        fixture.victory = new VictoryParams(VictoryParams.modes(Mode.ELIMINATION), 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                false);
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 2, "Rome", true);
        CityFounding.place(world, 1, at(20, 20), 2, "Carthage", true);
        CityFounding.place(world, 1, at(30, 30), 2, "Utica", false);
        int tank = world.addUnit(TANK, 0, at(18, 20));

        UnitRules.move(world, tank, at(20, 20));

        assertThat(world.victory().playerDefeated(1)).isTrue();
        assertThat(world.cityAt(at(30, 30))).isEqualTo(World.NONE);
        // Взятый город остался у победителя, и его юнит стоит в нём.
        assertThat(world.cities().owner(world.cityAt(at(20, 20)))).isZero();
        assertThat(world.units().tile(tank)).isEqualTo(at(20, 20));
    }

    @Test
    void pointsComeFromLocationsKillsCitiesTechsAndWonders() {
        fixture.victory = points(1000, 0, false);
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 2, "Rome", true);
        CityFounding.place(world, 1, at(20, 20), 3, "Carthage", true);
        CityFounding.place(world, 1, at(30, 30), 3, "Utica", false);
        world.victory().addLocation(at(14, 14));
        world.victory().addLocation(at(16, 16));
        world.addUnit(WARRIOR, 0, at(14, 14));

        UnitRules.endTurn(world);
        assertThat(world.victory().playerPoints(0)).isEqualTo(30);

        // Воин стоит десять щитов: пять очков за каждые десять.
        world.addUnit(WARRIOR, 1, at(24, 24));
        int tank = world.addUnit(TANK, 0, at(22, 24));
        CombatRules.attack(world, tank, at(24, 24), new SplittableRandom(1));
        assertThat(world.victory().playerPoints(0)).isEqualTo(35);

        // За город — по сто очков за жителя.
        int citizens = world.cities().population(world.cityAt(at(20, 20)));
        int other = world.addUnit(TANK, 0, at(18, 20));
        UnitRules.move(world, other, at(20, 20));
        assertThat(world.victory().playerPoints(0)).isEqualTo(35 + 100 * citizens);

        // Технология ценой 5 — по два очка за единицу; чудо в 400 щитов — по 25 за сотню.
        VictoryRules.techLearned(world, 0, VictoryFixture.STEAM);
        assertThat(world.victory().playerPoints(0)).isEqualTo(45 + 100 * citizens);
        VictoryRules.wonderBuilt(world, 0, WONDER);
        assertThat(world.victory().playerPoints(0)).isEqualTo(145 + 100 * citizens);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);
    }

    @Test
    void pointLimitWinsTheGame() {
        fixture.victory = points(60, 0, false);
        World world = fixture.world();
        world.victory().addLocation(at(14, 14));
        world.addUnit(WARRIOR, 1, at(14, 14));
        world.addUnit(WARRIOR, 0, at(30, 30));

        UnitRules.endTurn(world);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);
        UnitRules.endTurn(world);

        assertThat(VictoryRules.win(world)).isEqualTo(Win.POINTS);
        assertThat(VictoryRules.winner(world)).isEqualTo(1);
        // Выигранную партию больше не судят.
        UnitRules.endTurn(world);
        assertThat(world.victory().playerPoints(1)).isEqualTo(60);
    }

    @Test
    void timeLimitGoesToTheBestByPoints() {
        fixture.victory = points(0, 3, false);
        World world = fixture.world();
        world.victory().addLocation(at(14, 14));
        world.addUnit(WARRIOR, 2, at(14, 14));
        world.addUnit(WARRIOR, 0, at(30, 30));

        UnitRules.endTurn(world);
        UnitRules.endTurn(world);
        assertThat(VictoryRules.turnsLeft(world)).isEqualTo(1);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);
        UnitRules.endTurn(world);

        assertThat(VictoryRules.win(world)).isEqualTo(Win.TIME);
        assertThat(VictoryRules.winner(world)).isEqualTo(2);
    }

    @Test
    void timeLimitWithoutPointsGoesToTheBestScore() {
        fixture.victory = new VictoryParams(0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 1, "Rome", true);
        CityFounding.place(world, 1, at(30, 30), 6, "Carthage", true);

        UnitRules.endTurn(world);
        UnitRules.endTurn(world);

        assertThat(VictoryRules.score(world, 1)).isGreaterThan(VictoryRules.score(world, 0));
        assertThat(VictoryRules.win(world)).isEqualTo(Win.TIME);
        assertThat(VictoryRules.winner(world)).isEqualTo(1);
    }

    @Test
    void cultureOfOneCityWins() {
        fixture.victory = new VictoryParams(VictoryParams.modes(Mode.CULTURE), 0, 0, 0, 500, 2000, 0, 0, 0, 0, 0, 0, 0,
                false);
        World world = fixture.world();
        int rome = CityFounding.place(world, 0, at(10, 10), 2, "Rome", true);
        CityFounding.place(world, 1, at(30, 30), 2, "Carthage", true);
        world.cities().setCulture(rome, 499);
        UnitRules.endTurn(world);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);

        world.cities().setCulture(rome, 500);
        UnitRules.endTurn(world);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.CULTURE);
        assertThat(VictoryRules.winner(world)).isZero();
    }

    @Test
    void dominationNeedsBothLandAndPopulation() {
        fixture.victory = new VictoryParams(VictoryParams.modes(Mode.DOMINATION), 0, 0, 0, 0, 0, 1, 60, 0, 0, 0, 0, 0,
                false);
        World world = fixture.world();
        CityFounding.place(world, 0, at(10, 10), 5, "Rome", true);
        int carthage = CityFounding.place(world, 1, at(30, 30), 5, "Carthage", true);
        UnitRules.endTurn(world);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.NONE);

        world.cities().setPopulation(carthage, 1);
        UnitRules.endTurn(world);
        assertThat(VictoryRules.win(world)).isEqualTo(Win.DOMINATION);
        assertThat(VictoryRules.winner(world)).isZero();
    }

    @Test
    void coalitionSharesPointsAndVictory() {
        fixture.victory = points(60, 0, true);
        World world = fixture.world();
        DiplomacyRules.allyForever(world, 0, 1);
        DiplomacyRules.lock(world, 0, 2, true);
        DiplomacyRules.lock(world, 1, 2, true);
        world.victory().addLocation(at(14, 14));
        world.victory().addLocation(at(16, 16));
        world.addUnit(WARRIOR, 0, at(14, 14));
        world.addUnit(WARRIOR, 1, at(16, 16));
        world.addUnit(WARRIOR, 2, at(30, 30));

        UnitRules.endTurn(world);

        assertThat(VictoryRules.points(world, 0)).isEqualTo(60);
        assertThat(VictoryRules.points(world, 2)).isZero();
        assertThat(VictoryRules.win(world)).isEqualTo(Win.POINTS);
        assertThat(VictoryRules.won(world, 0)).isTrue();
        assertThat(VictoryRules.won(world, 1)).isTrue();
        assertThat(VictoryRules.won(world, 2)).isFalse();
    }

    @Test
    void aLockedPeaceWithoutAllianceSharesNoVictory() {
        fixture.victory = points(60, 0, true);
        World world = fixture.world();
        DiplomacyRules.lock(world, 0, 1, false);

        assertThat(VictoryRules.allied(world, 0, 1)).isFalse();
        DiplomacyRules.allyForever(world, 0, 2);
        assertThat(VictoryRules.allied(world, 0, 2)).isTrue();
    }

    @Test
    void conquestIsSharedByACoalition() {
        VictoryParams conquest = modes(Mode.CONQUEST);
        fixture.victory = new VictoryParams(conquest.modes(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, true);
        World world = fixture.world();
        DiplomacyRules.allyForever(world, 0, 1);
        world.addUnit(WARRIOR, 0, at(10, 10));
        world.addUnit(WARRIOR, 1, at(12, 12));
        world.addUnit(WARRIOR, 2, at(24, 24));
        int tank = world.addUnit(TANK, 0, at(22, 24));

        CombatRules.attack(world, tank, at(24, 24), new SplittableRandom(1));
        UnitRules.endTurn(world);

        assertThat(world.victory().playerDefeated(2)).isTrue();
        assertThat(VictoryRules.win(world)).isEqualTo(Win.CONQUEST);
        assertThat(VictoryRules.won(world, 1)).isTrue();
    }
}
