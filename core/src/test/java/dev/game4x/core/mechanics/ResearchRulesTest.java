package dev.game4x.core.mechanics;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mechanics.CityProduction.Build;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ResearchRulesTest {

    /** Луг с торговлей: город из одного жителя даёт 4 торговли столицы + 2 с клетки = 6. */
    private static final List<TerrainDef> TERRAINS = List.of(
            new TerrainDef("grassland", TerrainAxis.GROUND, "Grassland", 1, false, 2, 1, 2, 10, Set.of()));
    private static final int POTTERY = 0;
    private static final int BRONZE = 1;
    private static final int IRON = 2;
    private static final int FEUDALISM = 4;
    private static final List<TechDef> TECHS = List.of(
            new TechDef("pottery", "Pottery", 2, 0, List.of(), false),
            new TechDef("bronze_working", "Bronze Working", 3, 0, List.of(), false),
            new TechDef("iron_working", "Iron Working", 6, 0, List.of("bronze_working"), false),
            new TechDef("literature", "Literature", 9, 0, List.of(), true),
            new TechDef("feudalism", "Feudalism", 30, 1, List.of(), false));
    private static final Set<String> BUILDABLE = Set.of(UnitRules.TAG_BUILDABLE);
    private static final int WARRIOR = 0;
    private static final int SPEARMAN = 1;
    private static final int LEGIONARY = 2;
    private static final List<UnitDef> UNITS = List.of(
            new UnitDef("warrior", 10, 1, 1, 1, 3, BUILDABLE, List.of(), List.of()),
            new UnitDef("spearman", 20, 1, 2, 1, 3, BUILDABLE, List.of(), List.of(), 0, "bronze_working", Set.of()),
            new UnitDef("legionary", 30, 3, 3, 1, 3, BUILDABLE, List.of(), List.of(), 0, "iron_working",
                    Set.of("rome")));
    private static final CivDef ROME = new CivDef("rome", "Rome", "Roman", "Caesar", Set.of(CivDef.MILITARISTIC),
            List.of("Rome", "Veii"), List.of("bronze_working"));
    private static final CivDef EGYPT = new CivDef("egypt", "Egypt", "Egyptian", "Cleopatra", Set.of(),
            List.of("Thebes"), List.of("pottery"));
    /** Наука: единица цены — 2 колбы; не быстрее 2 ходов и не дольше 6; половина торговли — науке. */
    private static final GameRules RULES = new GameRules(2, 6, 12, 2, 2, 1, 1, 4, 1, 1, 20, 40, 60, 2,
            25, 0, 50, 100, 1, List.of(), 0, 20, 2, 6, 50);

    private final DiamondGrid grid = new DiamondGrid(40, 40, false);

    private int at(int x, int y) {
        return grid.indexOf(x, y);
    }

    private World world() {
        byte[] none = new byte[grid.tileCount()];
        Arrays.fill(none, WorldMap.NONE);
        WorldMap map = new WorldMap(grid, TERRAINS, new byte[grid.tileCount()], none, none,
                new byte[grid.tileCount()], Rivers.none(grid));
        return new World(map, RULES, UNITS, TECHS, List.of(ROME, EGYPT));
    }

    @Test
    void civilizationStartsWithItsTechsAndNamesItsCities() {
        World world = world();

        assertThat(world.players().knows(0, BRONZE)).isTrue();
        assertThat(world.players().knows(0, POTTERY)).isFalse();
        assertThat(world.players().knows(1, POTTERY)).isTrue();

        int rome = CityFounding.found(world, 0, at(10, 10), null);
        int veii = CityFounding.found(world, 0, at(16, 10), null);
        int third = CityFounding.found(world, 0, at(22, 10), null);
        int thebes = CityFounding.found(world, 1, at(30, 30), null);
        assertThat(world.cities().name(rome)).isEqualTo("Rome");
        assertThat(world.cities().name(veii)).isEqualTo("Veii");
        assertThat(world.cities().name(third)).isEqualTo("Rome 2");
        assertThat(world.cities().name(thebes)).isEqualTo("Thebes");
        assertThat(MapSnapshot.of(world).players().playerName(1)).isEqualTo("Egypt");
    }

    @Test
    void techNeedsItsPrerequisitesAndThePreviousEra() {
        World world = world();

        assertThat(ResearchRules.canResearch(world, 0, BRONZE)).isFalse();
        assertThat(ResearchRules.canResearch(world, 0, IRON)).isTrue();
        assertThat(ResearchRules.canResearch(world, 1, IRON)).isFalse();
        assertThat(ResearchRules.canResearch(world, 0, FEUDALISM)).isFalse();

        // Новая эпоха открывается, когда изучено всё обязательное в прежней; литература не обязательна.
        world.players().learn(0, POTTERY);
        world.players().learn(0, IRON);
        assertThat(ResearchRules.canResearch(world, 0, FEUDALISM)).isTrue();
        assertThat(ResearchRules.defaultResearch(world, 0)).isEqualTo(3);
    }

    @Test
    void commerceSplitsIntoBeakersAndGoldAndBuysATech() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), null);
        assertThat(CityYield.cityCommerce(world, city)).isEqualTo(6);
        assertThat(CityYield.cityScience(world, city)).isEqualTo(3);
        assertThat(CityYield.cityTaxes(world, city)).isEqualTo(3);
        assertThat(ResearchRules.cost(world, IRON)).isEqualTo(12);

        assertThat(ResearchRules.setResearch(world, 0, IRON)).isTrue();
        assertThat(ResearchRules.turnsLeft(world, 0, IRON)).isEqualTo(4);
        for (int turn = 0; turn < 3; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(world.players().knows(0, IRON)).isFalse();
        assertThat(world.players().playerBeakers(0)).isEqualTo(9);
        assertThat(world.players().playerGold(0)).isEqualTo(9);
        assertThat(ResearchRules.turnsLeft(world, 0, IRON)).isEqualTo(1);

        UnitRules.endTurn(world);
        assertThat(world.players().knows(0, IRON)).isTrue();
        assertThat(world.players().playerResearch(0)).isEqualTo(World.NONE);
        assertThat(world.players().playerBeakers(0)).isZero();

        // Никто ничего не выбрал — со следующего хода изучается самое дешёвое из открытого.
        UnitRules.endTurn(world);
        assertThat(world.players().playerResearch(0)).isEqualTo(POTTERY);
    }

    @Test
    void scienceAndLuxuryShareCommerce() {
        World world = world();
        int city = CityFounding.found(world, 0, at(10, 10), null);

        // Доли идут шагами по пять процентов и вместе не больше ста: лишнее уступает другая доля.
        ResearchRules.setLuxuryRate(world, 0, 33);
        assertThat(world.players().playerLuxuryRate(0)).isEqualTo(35);
        ResearchRules.setScienceRate(world, 0, 90);
        assertThat(world.players().playerScienceRate(0)).isEqualTo(90);
        assertThat(world.players().playerLuxuryRate(0)).isEqualTo(10);
        ResearchRules.setLuxuryRate(world, 0, 100);
        assertThat(world.players().playerLuxuryRate(0)).isEqualTo(100);
        assertThat(world.players().playerScienceRate(0)).isEqualTo(0);
        ResearchRules.setScienceRate(world, 0, 70);
        assertThat(world.players().playerLuxuryRate(0)).isEqualTo(30);

        // Торговля 6: наука 4, развлечения 1, казне остаток.
        assertThat(CityYield.cityScience(world, city)).isEqualTo(4);
        assertThat(CityYield.cityLuxury(world, city)).isEqualTo(1);
        assertThat(CityYield.cityTaxes(world, city)).isEqualTo(1);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.players().playerLuxuryRate(0)).isEqualTo(30);
        assertThat(snapshot.players().playerLuxury(0)).isEqualTo(1);
        assertThat(snapshot.cities().cityLuxury(city)).isEqualTo(1);
    }

    @Test
    void researchIsNeitherFasterThanMinimumNorSlowerThanMaximum() {
        World world = world();
        CityFounding.found(world, 0, at(10, 10), null);

        // Гончарное дело стоит 4 колбы, при 3 за ход хватило бы на втором ходу — так и есть: минимум два.
        world.players().setPlayerScienceRate(0, 100);
        ResearchRules.setResearch(world, 0, POTTERY);
        assertThat(ResearchRules.turnsLeft(world, 0, POTTERY)).isEqualTo(2);
        UnitRules.endTurn(world);
        assertThat(world.players().knows(0, POTTERY)).isFalse();
        UnitRules.endTurn(world);
        assertThat(world.players().knows(0, POTTERY)).isTrue();

        // Без науки технология всё равно придёт за шесть ходов.
        world.players().setPlayerScienceRate(0, 0);
        ResearchRules.setResearch(world, 0, IRON);
        assertThat(ResearchRules.turnsLeft(world, 0, IRON)).isEqualTo(6);
        for (int turn = 0; turn < 6; turn++) {
            assertThat(world.players().knows(0, IRON)).isFalse();
            UnitRules.endTurn(world);
        }
        assertThat(world.players().knows(0, IRON)).isTrue();
    }

    @Test
    void theDefeatedLearnNothing() {
        World world = world();
        world.players().setPlayerScienceRate(0, 0);
        ResearchRules.setResearch(world, 0, IRON);
        world.victory().setPlayerDefeated(0);

        // Предел срока в шесть ходов выбывшему технологию не даёт.
        for (int turn = 0; turn < 12; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(world.players().knows(0, IRON)).isFalse();
    }

    @Test
    void switchingResearchLosesBeakers() {
        World world = world();
        CityFounding.found(world, 0, at(10, 10), null);
        ResearchRules.setResearch(world, 0, IRON);
        UnitRules.endTurn(world);
        assertThat(world.players().playerBeakers(0)).isEqualTo(3);

        assertThat(ResearchRules.setResearch(world, 0, IRON)).isTrue();
        assertThat(world.players().playerBeakers(0)).isEqualTo(3);
        assertThat(ResearchRules.setResearch(world, 0, BRONZE)).isFalse();
        assertThat(ResearchRules.setResearch(world, 0, POTTERY)).isTrue();
        assertThat(world.players().playerBeakers(0)).isZero();
    }

    @Test
    void unitsNeedTheirTechAndTheirCivilization() {
        World world = world();
        int rome = CityFounding.found(world, 0, at(10, 10), null);
        int thebes = CityFounding.found(world, 1, at(30, 30), null);

        assertThat(CityProduction.canBuild(world, rome, SPEARMAN)).isEqualTo(Build.OK);
        assertThat(CityProduction.canBuild(world, thebes, SPEARMAN)).isEqualTo(Build.NO_TECH);
        assertThat(CityProduction.canBuild(world, rome, LEGIONARY)).isEqualTo(Build.NO_TECH);
        assertThat(CityProduction.canBuild(world, thebes, LEGIONARY)).isEqualTo(Build.OTHER_CIV);
        // Доступность типа игроку от технологии не зависит: по ней экран науки показывает, что она откроет.
        assertThat(CityProduction.availableTo(world, 0, LEGIONARY)).isTrue();
        assertThat(CityProduction.availableTo(world, 1, LEGIONARY)).isFalse();
        assertThat(MapSnapshot.of(world).players().playerUnitAvailable(0, LEGIONARY)).isTrue();
        assertThat(MapSnapshot.of(world).players().playerUnitAvailable(1, LEGIONARY)).isFalse();

        world.players().learn(0, IRON);
        assertThat(CityProduction.canBuild(world, rome, LEGIONARY)).isEqualTo(Build.OK);
        // Новый город Рима сразу берётся за лучшего защитника из доступных — копейщика.
        assertThat(world.cities().build(rome)).isEqualTo(SPEARMAN);
    }

    @Test
    void eraIsTheFirstOneWithRequiredTechsLeft() {
        World world = world();
        assertThat(ResearchRules.era(world, 0)).isZero();

        world.players().learn(0, POTTERY);
        world.players().learn(0, IRON);
        // Литература необязательна: первая эпоха пройдена и без неё.
        assertThat(ResearchRules.era(world, 0)).isEqualTo(1);
        world.players().learn(0, FEUDALISM);
        assertThat(ResearchRules.era(world, 0)).isEqualTo(1);
        assertThat(MapSnapshot.of(world).players().playerEra(0)).isEqualTo(1);
        assertThat(MapSnapshot.of(world).players().playerEra(1)).isZero();
    }

    @Test
    void goalQueuesItsPathAndResearchFollowsIt() {
        World world = world();
        int egypt = 1;

        // Феодализму нужны обязательные технологии прошлой эпохи: бронза, затем железо; литература
        // необязательна, гончарное дело Египет знает.
        assertThat(ResearchRules.path(world, egypt, FEUDALISM)).containsExactly(BRONZE, IRON, FEUDALISM);
        assertThat(ResearchRules.path(world, egypt, POTTERY)).isEmpty();

        assertThat(ResearchRules.setGoal(world, egypt, FEUDALISM)).isTrue();
        assertThat(world.players().playerResearch(egypt)).isEqualTo(BRONZE);
        assertThat(world.players().researchQueueLength(egypt)).isEqualTo(2);
        MapSnapshot snapshot = MapSnapshot.of(world);
        assertThat(snapshot.players().techQueuePlace(egypt, IRON)).isEqualTo(1);
        assertThat(snapshot.players().techQueuePlace(egypt, FEUDALISM)).isEqualTo(2);
        assertThat(snapshot.players().techQueuePlace(egypt, BRONZE)).isZero();

        // Без городов науки нет: бронза придёт через шесть ходов, и сразу за ней — железо.
        for (int turn = 0; turn < 6; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(world.players().knows(egypt, BRONZE)).isTrue();
        assertThat(world.players().playerResearch(egypt)).isEqualTo(IRON);
        assertThat(world.players().researchQueueLength(egypt)).isEqualTo(1);
    }

    @Test
    void queueSkipsTechsLearnedMeanwhileAndKeepsCurrentResearch() {
        World world = world();
        int egypt = 1;
        ResearchRules.setResearch(world, egypt, BRONZE);
        UnitRules.endTurn(world);
        int turns = world.players().playerResearchTurns(egypt);

        // Начатое не бросается: цель лишь ставит остальное в очередь.
        ResearchRules.setGoal(world, egypt, FEUDALISM);
        assertThat(world.players().playerResearch(egypt)).isEqualTo(BRONZE);
        assertThat(world.players().playerResearchTurns(egypt)).isEqualTo(turns);
        assertThat(world.players().researchQueueLength(egypt)).isEqualTo(2);

        // Железо получено со стороны — после бронзы очередь его пропускает.
        world.players().learn(egypt, IRON);
        for (int turn = 0; turn < 5; turn++) {
            UnitRules.endTurn(world);
        }
        assertThat(world.players().knows(egypt, BRONZE)).isTrue();
        assertThat(world.players().playerResearch(egypt)).isEqualTo(FEUDALISM);
        assertThat(world.players().researchQueueLength(egypt)).isZero();

        // Выбор технологии вручную очищает очередь.
        World fresh = world();
        ResearchRules.setGoal(fresh, 0, FEUDALISM);
        assertThat(fresh.players().researchQueueLength(0)).isPositive();
        assertThat(ResearchRules.setResearch(fresh, 0, IRON)).isTrue();
        assertThat(fresh.players().researchQueueLength(0)).isZero();
    }

    @Test
    void snapshotShowsResearch() {
        World world = world();
        CityFounding.found(world, 0, at(10, 10), null);
        ResearchRules.setResearch(world, 0, IRON);

        MapSnapshot snapshot = MapSnapshot.of(world);

        assertThat(snapshot.players().playerResearch(0)).isEqualTo(IRON);
        assertThat(snapshot.players().playerResearchTurns(0)).isEqualTo(4);
        assertThat(snapshot.players().playerScience(0)).isEqualTo(3);
        assertThat(snapshot.players().playerIncome(0)).isEqualTo(3);
        assertThat(snapshot.players().playerKnows(0, BRONZE)).isTrue();
        assertThat(snapshot.players().playerCanResearch(0, POTTERY)).isTrue();
        assertThat(snapshot.players().playerCanResearch(0, FEUDALISM)).isFalse();
        assertThat(snapshot.players().techTurns(0, POTTERY)).isEqualTo(2);
        assertThat(snapshot.cities().cityScience(0)).isEqualTo(3);
        assertThat(snapshot.cities().cityTaxes(0)).isEqualTo(3);
    }
}
