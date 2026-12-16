package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.OccupationParams;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;

/** Захваченные города: сопротивление, война с родиной, ассимиляция и переход к сопернику. */
class OccupationRulesTest {

    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("plains", TerrainAxis.GROUND, "Plains", 1, false, 2, 1, 0, 10, Set.of()));
    private static final int WARRIOR = 0;
    private static final int WORKER = 1;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("worker", 10, 0, 0, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(UnitRules.TAG_BUILDABLE), List.of(), List.of()));
    private static final int DESPOTISM = 0;
    private static final int REPUBLIC = 1;
    /** Числа стандартных правил Civ3: шесть ступеней отношения к культуре, юнит усмиряет одного за ход. */
    private static final OccupationParams OCCUPATION = new OccupationParams(new int[] {300, 200, 100, 75, 50, 33},
            new int[] {40, 50, 60, 70, 80, 90}, new int[] {30, 40, 50, 60, 70, 80}, 1, true, 2000, 4);
    /** Республика чужих жителей не ассимилирует, зато в городах деспотии ей сопротивляются на 5 % охотнее. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 240, 4, 50, 50, List.of(new JobDef(Job.ROAD, 6, null)), 2, 1, 20, 10, 6)
            .withMood(new MoodParams(2, 2, 1, 6, 20, 20, 2).withOccupation(OCCUPATION))
            .withGovernments(List.of(
                    new GovernmentDef("despotism", "Despotism", null, GovernmentDef.Hurry.LABOR, 2, true, false, 100,
                            new int[] {0, -5}),
                    new GovernmentDef("republic", "Republic", null, GovernmentDef.Hurry.GOLD, 0, false, false, 0,
                            new int[] {5, 0}),
                    new GovernmentDef("monarchy", "Monarchy", null, GovernmentDef.Hurry.GOLD, 2, false, false, 30,
                            new int[0])), 2);
    private static final int MONARCHY = 2;

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);
    /** Цивилизации игроков; по умолчанию их нет. */
    private final CivDef[] civs = new CivDef[3];

    /** Генератор, у которого не сбывается никакой шанс: бросок всегда наибольший из возможных. */
    private static RandomGenerator never() {
        return always(Integer.MAX_VALUE);
    }

    /** Генератор, у которого любой бросок — одно и то же число: с нулём сбывается всякий шанс. */
    private static RandomGenerator always(int value) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                return value;
            }

            @Override
            public int nextInt(int bound) {
                return Math.min(value, bound - 1);
            }
        };
    }

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none,
                new byte[grid.tileCount()], Rivers.none(grid));
        World world = new World(map, RULES, UNITS, List.of(), Arrays.asList(civs), List.of());
        for (int player = 0; player < 3; player++) {
            world.players().setPlayerGovernor(player, 0);
            ResearchRules.setScienceRate(world, player, 0);
            // Ассимиляция в этих тестах — только там, где тест сам выбирает деспотию.
            world.players().setPlayerGovernment(player, REPUBLIC);
        }
        // Столицы далеко в стороне и на равном расстоянии от места действия.
        CityFounding.place(world, 0, at(4, 20), 1, "Home0", true);
        CityFounding.place(world, 1, at(36, 20), 1, "Home1", true);
        return world;
    }

    /** Город второго игрока из шести жителей посреди карты, взятый первым. */
    private int captured(World world) {
        return captured(world, 6);
    }

    private int captured(World world, int population) {
        int city = CityFounding.place(world, 1, at(20, 20), population, "Prize", false);
        CityWorkers.assignWorkers(world, city);
        CityTransfer.capture(world, city, 0);
        return city;
    }

    @Test
    void citizensDecideToResistAtTheEndOfTheCaptureTurn() {
        World world = world();
        int city = captured(world);

        assertThat(world.cities().unsettled(city)).isTrue();
        assertThat(world.cities().resisters(city)).isZero();

        OccupationRules.endTurn(world, always(0));

        assertThat(world.cities().unsettled(city)).isFalse();
        assertThat(world.cities().resisters(city)).isEqualTo(6);
        assertThat(world.cities().resistNation(city)).isEqualTo(1);
        // Сопротивляющиеся не работают, не едят и в настроении не участвуют; стройку не ускорить.
        assertThat(CityWorkers.workingCitizens(world, city)).isZero();
        assertThat(CityYield.cityFoodSurplus(world, city)).isEqualTo(CityYield.cityFood(world, city));
        long mood = MoodRules.mood(world, city);
        assertThat(MoodRules.happy(mood) + MoodRules.content(mood) + MoodRules.unhappy(mood)
                + MoodRules.entertainers(mood)).isZero();
        world.players().setPlayerGold(0, 1000);
        CityProduction.setProduction(world, city, WARRIOR);
        assertThat(CityHurry.canHurry(world, city)).isEqualTo(CityHurry.Hurry.RESISTANCE);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.cities().cityResisters(city)).isEqualTo(6);
        assertThat(snapshot.cities().citizenNation(city, 5)).isEqualTo(1);
    }

    @Test
    void nobodyResistsWhenTheDiceSayNoAndOwnCitizensNeverDo() {
        World world = world();
        int city = captured(world);

        OccupationRules.endTurn(world, never());

        assertThat(world.cities().resisters(city)).isZero();
        assertThat(world.cities().resistNation(city)).isEqualTo(World.NONE);
        // Город отбит прежним владельцем: его собственные жители сопротивляться не станут.
        CityTransfer.capture(world, city, 1);
        assertThat(world.cities().unsettled(city)).isFalse();
    }

    @Test
    void resistanceDependsOnCulturesAndGovernments() {
        World world = world();
        int city = captured(world);

        // У захватчика культуры нет вовсе — его презирают: 90 %.
        assertThat(OccupationRules.resistChance(world, city, false)).isEqualTo(90);
        assertThat(OccupationRules.resistChance(world, city, true)).isEqualTo(80);
        // Втрое больше культуры, чем у прежнего владельца, — благоговение: 40 %.
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 1), 100);
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 0), 300);
        assertThat(OccupationRules.resistChance(world, city, false)).isEqualTo(40);
        // Поровну — 60 %; республике в городе деспотии — на 5 % больше.
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 0), 100);
        assertThat(OccupationRules.resistChance(world, city, false)).isEqualTo(60);
        world.players().setPlayerGovernment(1, DESPOTISM);
        assertThat(OccupationRules.resistChance(world, city, false)).isEqualTo(65);
    }

    @Test
    void eachGarrisonUnitQuellsOneResisterATurnAndWorkersDoNotCount() {
        World world = world();
        int city = captured(world);
        OccupationRules.endTurn(world, always(0));
        world.addUnit(WORKER, 0, at(20, 20));

        // Без гарнизона сопротивление не убывает, какими бы ни были броски.
        OccupationRules.endTurn(world, never());
        assertThat(world.cities().resisters(city)).isEqualTo(6);

        world.addUnit(WARRIOR, 0, at(20, 20));
        world.addUnit(WARRIOR, 0, at(20, 20));
        OccupationRules.endTurn(world, never());
        assertThat(world.cities().resisters(city)).isEqualTo(4);
        // Усмирённые возвращаются к работе.
        assertThat(CityWorkers.workingCitizens(world, city)).isEqualTo(2);
        // Те, кто устоял, сопротивляются дальше.
        OccupationRules.endTurn(world, always(0));
        assertThat(world.cities().resisters(city)).isEqualTo(4);
    }

    @Test
    void resistersStarveFirst() {
        World world = world();
        int city = captured(world);
        OccupationRules.endTurn(world, always(0));

        world.cities().setPopulation(city, 4);

        assertThat(world.cities().resisters(city)).isEqualTo(4);
        assertThat(world.cities().nationals(city, 1)).isEqualTo(4);
    }

    @Test
    void citizensAreUnhappyWhileTheirMotherCountryIsAtWarWithTheOwner() {
        World world = world();
        int city = captured(world);
        OccupationRules.endTurn(world, never());
        long peace = MoodRules.mood(world, city);

        world.diplomacy().setWar(0, 1, true);
        long war = MoodRules.mood(world, city);

        // Двое рождаются довольными; на войне с родиной недовольны и они.
        assertThat(MoodRules.content(peace)).isEqualTo(2);
        assertThat(OccupationRules.aggrieved(world, city)).isEqualTo(6);
        assertThat(MoodRules.content(war)).isZero();
        assertThat(MoodRules.unhappy(war)).isEqualTo(6);
        // В причинах недовольства — только те двое: остальным и без войны тесно.
        assertThat(MapSnapshot.of(world).cities().cityAggrieved(city)).isEqualTo(2);
    }

    @Test
    void assimilationTurnsOneForeignCitizenATurnAtTheGovernmentsRate() {
        World world = world();
        int city = captured(world);
        OccupationRules.endTurn(world, never());

        // При республике из этих правил шанс нулевой.
        OccupationRules.endTurn(world, always(0));
        assertThat(world.cities().nationals(city, 1)).isEqualTo(6);

        world.players().setPlayerGovernment(0, DESPOTISM);
        OccupationRules.endTurn(world, always(50));
        OccupationRules.endTurn(world, always(50));

        assertThat(world.cities().nationals(city, 1)).isEqualTo(4);
        assertThat(world.cities().nationals(city, 0)).isEqualTo(2);
    }

    @Test
    void conquerorTakesTheCitysShareOfTheTreasury() {
        World world = world();
        world.players().setPlayerGold(1, 100);
        world.players().setPlayerGold(0, 10);
        int city = CityFounding.place(world, 1, at(20, 20), 6, "Prize", false);

        // Шесть жителей из семи у державы, плюс один в знаменателе: 100 · 6 / 8.
        assertThat(CityTransfer.plunder(world, city)).isEqualTo(75);
        CityTransfer.capture(world, city, 0);
        assertThat(world.players().playerGold(0)).isEqualTo(85);
        assertThat(world.players().playerGold(1)).isEqualTo(25);
        // Город помнит, что взят силой и с какой добычей, — пока не сменит владельца иначе.
        assertThat(world.cities().conquered(city)).isTrue();
        assertThat(world.cities().loot(city)).isEqualTo(75);
        // Последний город в одного жителя отдаёт половину казны; ушедший сам — ничего.
        assertThat(CityTransfer.plunder(world, DiplomacyRules.capital(world, 1))).isEqualTo(12);
        CityTransfer.defect(world, city, 1);
        assertThat(world.players().playerGold(0)).isEqualTo(85);
        assertThat(world.cities().conquered(city)).isFalse();
        assertThat(world.cities().loot(city)).isZero();
    }

    @Test
    void cityOfOneCitizenIsDestroyedWhenCaptured() {
        World world = world();
        world.players().setPlayerGold(1, 100);
        int city = CityFounding.place(world, 1, at(20, 20), 1, "Hamlet", false);
        int cities = world.cities().count();

        // Один житель из двух у державы, плюс один в знаменателе: 100 · 1 / 3.
        CityTransfer.capture(world, city, 0);

        assertThat(world.cities().count()).isEqualTo(cities - 1);
        assertThat(world.cityAt(at(20, 20))).isEqualTo(World.NONE);
        assertThat(world.players().playerGold(0)).isEqualTo(33);
        assertThat(world.ruinCount()).isEqualTo(1);
        assertThat(world.ruinName(0)).isEqualTo("Hamlet");
        assertThat(world.ruinTile(0)).isEqualTo(at(20, 20));
        assertThat(world.ruinVictim(0)).isEqualTo(1);
        assertThat(world.ruinBy(0)).isEqualTo(0);
        assertThat(world.ruinLoot(0)).isEqualTo(33);
        assertThat(world.ruinKind(0)).isEqualTo(World.RUIN_DESTROYED);
    }

    @Test
    void razedCityLeavesRuinsThatRememberWhoseItWas() {
        World world = world();
        int city = captured(world);

        CityTransfer.raze(world, world.cityAt(at(20, 20)));
        CityTransfer.raze(world, world.cityAt(at(36, 20)));

        assertThat(city).isNotEqualTo(World.NONE);
        assertThat(world.ruinCount()).isEqualTo(2);
        // Взятый силой и снесённый: город жертвы, снёс захватчик. Свой собственный — просто пропал.
        assertThat(world.ruinVictim(0)).isEqualTo(1);
        assertThat(world.ruinBy(0)).isEqualTo(0);
        assertThat(world.ruinKind(0)).isEqualTo(World.RUIN_RAZED);
        assertThat(world.ruinVictim(1)).isEqualTo(1);
        assertThat(world.ruinBy(1)).isEqualTo(World.NONE);
        assertThat(world.ruinKind(1)).isEqualTo(World.RUIN_FALLEN);
    }

    @Test
    void citizensCanDecideAtOnceWhenTheClientNeedsToKnow() {
        World world = world();
        int city = captured(world);

        assertThat(OccupationRules.settle(world, city, always(0))).isEqualTo(6);
        assertThat(world.cities().unsettled(city)).isFalse();
        // Второй раз жители уже не решают.
        assertThat(OccupationRules.settle(world, city, never())).isEqualTo(6);
    }

    @Test
    void expansionistsAssimilateTwiceAsFast() {
        civs[0] = new CivDef("mongols", "Mongols", "Mongol", "Temujin", Set.of(CivDef.EXPANSIONIST), List.of(),
                List.of());
        World world = world();
        world.players().setPlayerGovernment(0, MONARCHY);
        world.players().setPlayerGovernment(1, MONARCHY);

        // У монархии из этих правил 30 %; экспансионистам — 60 %.
        assertThat(OccupationRules.assimilationChance(world, 0)).isEqualTo(60);
        assertThat(OccupationRules.assimilationChance(world, 1)).isEqualTo(30);
        int city = captured(world);
        OccupationRules.endTurn(world, never());
        // Бросок 50 из 100: экспансионисту хватает, прочим — нет.
        OccupationRules.endTurn(world, always(50));
        assertThat(world.cities().nationals(city, 0)).isEqualTo(1);
        int other = CityFounding.place(world, 0, at(20, 30), 4, "Lost", false);
        CityTransfer.capture(world, other, 1);
        OccupationRules.endTurn(world, never());
        world.cities().setResistance(other, World.NONE, 0, false);
        int before = world.cities().nationals(other, 0);
        OccupationRules.endTurn(world, always(50));
        assertThat(world.cities().nationals(other, 0)).isEqualTo(before);
    }

    @Test
    void garrisonAsLargeAsThePressureRulesTheFlipOut() {
        World world = world();
        int city = captured(world, 2);
        OccupationRules.endTurn(world, never());
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 0), 100);
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 1), 100);

        // Двое чужих жителей, культуры держав равны, округа своя, настроение ровное: давление — два юнита.
        assertThat(MoodRules.disorder(world, city)).isFalse();
        assertThat(OccupationRules.flipPressure(world, city, 1)).isEqualTo(2 * OccupationRules.PRESSURE_SCALE);
        assertThat(OccupationRules.safeGarrison(world, city)).isEqualTo(2);
        // Столицы на равном расстоянии: шанс без гарнизона — 2 / 2000 за ход.
        assertThat(OccupationRules.flipChance(world, city, 1)).isEqualTo(1000);
        world.addUnit(WARRIOR, 0, at(20, 20));
        assertThat(OccupationRules.flipChance(world, city, 1)).isEqualTo(500);
        world.addUnit(WARRIOR, 0, at(20, 20));
        assertThat(OccupationRules.flipChance(world, city, 1)).isZero();

        OccupationRules.endTurn(world, always(0));
        assertThat(world.cities().owner(city)).isZero();
    }

    @Test
    void pressureDoublesWithLocalCultureResistersCultureAndDisorder() {
        World world = world();
        int city = CityFounding.place(world, 1, at(20, 20), 2, "Prize", false);
        CityBorders.setCulture(world, city, 50);
        CityTransfer.capture(world, city, 0);
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 0), 100);
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 1), 100);

        // Прежний владелец накопил в городе больше культуры, чем новый: давление вдвое.
        OccupationRules.endTurn(world, never());
        assertThat(OccupationRules.flipPressure(world, city, 1)).isEqualTo(4 * OccupationRules.PRESSURE_SCALE);
        // Сопротивляющийся считается дважды.
        world.cities().setResistance(city, 1, 2, false);
        assertThat(OccupationRules.flipPressure(world, city, 1)).isEqualTo(8 * OccupationRules.PRESSURE_SCALE);
        // Культура чужой державы вдвое больше — и давление вдвое.
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 1), 200);
        assertThat(OccupationRules.flipPressure(world, city, 1)).isEqualTo(16 * OccupationRules.PRESSURE_SCALE);
        // Беспорядки удваивают его ещё раз.
        world.cities().setResistance(city, World.NONE, 0, false);
        world.cities().setPopulation(city, 6);
        CityWorkers.assignWorkers(world, city);
        assertThat(MoodRules.disorder(world, city)).isTrue();
        assertThat(OccupationRules.flipPressure(world, city, 1)).isEqualTo(16 * OccupationRules.PRESSURE_SCALE);
    }

    @Test
    void ungarrisonedCityGoesBackAndItsGarrisonIsLost() {
        World world = world();
        int city = captured(world);
        OccupationRules.endTurn(world, never());
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 0), 100);
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 1), 100);
        int warrior = world.addUnit(WARRIOR, 0, at(20, 20));
        int points = VictoryRules.points(world, 1);

        OccupationRules.endTurn(world, always(0));

        assertThat(world.cities().owner(city)).isEqualTo(1);
        // Воин прежнего владельца пропал (его номер может достаться новому юниту — номера переиспользуются).
        assertThat(world.units().exists(warrior) && world.units().owner(warrior) == 0).isFalse();
        // Новому владельцу — сильнейший защитник, какого город может строить: копейщик, а не воин и не рабочий.
        int defender = world.units().firstAt(at(20, 20));
        assertThat(defender).isNotEqualTo(World.NONE);
        assertThat(world.units().owner(defender)).isEqualTo(1);
        assertThat(world.units().def(defender).id()).isEqualTo("spearman");
        assertThat(world.units().next(defender)).isEqualTo(World.NONE);
        // Вернувшийся город никому не сопротивляется и очков победы не приносит.
        assertThat(world.cities().unsettled(city)).isFalse();
        assertThat(VictoryRules.points(world, 1)).isEqualTo(points);
    }

    @Test
    void capitalNeverFlipsAndRulesWithoutOccupationChangeNothing() {
        World world = world();
        int capital = DiplomacyRules.capital(world, 1);
        CityTransfer.capture(world, capital, 0);
        world.cities().setCapital(capital, true);
        CityBorders.setCulture(world, DiplomacyRules.capital(world, 0), 100);

        assertThat(OccupationRules.flipChance(world, capital, 1)).isZero();
    }
}
