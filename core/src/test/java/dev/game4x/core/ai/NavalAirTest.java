package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.AirMissionsTest;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.BombardRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.mechanics.UnitTurn;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static dev.game4x.core.ai.AiFixture.SPEARMAN;
import static org.assertj.core.api.Assertions.assertThat;

/** Флот и авиация на войне: два берега через пролив, как в {@link SeaCampaignTest}. */
class NavalAirTest {

    private static final Set<String> SHIP = Set.of(UnitTags.TAG_SEA, UnitTags.TAG_BUILDABLE);
    private static final Set<String> PLANE = Set.of(UnitTags.TAG_AIR, UnitTags.TAG_BUILDABLE, AirRules.TAG_BOMBS,
            BombardRules.TAG_LETHAL_SEA);
    private static final Set<String> FIGHTS = Set.of(UnitTags.TAG_AIR, UnitTags.TAG_BUILDABLE, AirRules.TAG_BOMBS,
            AirRules.TAG_INTERCEPTS);
    private static final int BASE = SeaCampaignTest.UNITS.size();
    static final int DESTROYER = BASE;
    static final int BATTLESHIP = BASE + 1;
    static final int BOMBER = BASE + 2;
    static final int FIGHTER = BASE + 3;
    static final int CARRIER = BASE + 4;
    static final List<UnitDef> UNITS;

    static {
        List<UnitDef> units = new ArrayList<>(SeaCampaignTest.UNITS);
        units.add(new UnitDef("destroyer", 150, 8, 6, 7, 3, SHIP, List.of(), List.of(), 0, null, null, 0, 0, 0, 4, 1, 2));
        units.add(new UnitDef("battleship", 300, 18, 12, 5, 3, SHIP, List.of(), List.of(), 0, null, null, 0, 0, 0, 8, 2, 2));
        units.add(new UnitDef("bomber", 100, 0, 2, 1, 3, PLANE, List.of(), List.of(), 0, null, null, 0, 4, 27, 12, 0, 3));
        units.add(new UnitDef("fighter", 80, 4, 2, 1, 3, FIGHTS, List.of(), List.of(), 0, null, null, 0, 8, 24, 6, 0, 1));
        units.add(new UnitDef("carrier", 270, 1, 7, 6, 3, Set.of(UnitTags.TAG_SEA, UnitTags.TAG_BUILDABLE,
                TransportRules.TAG_CARRIES_AIR), List.of(), List.of(), 0, null, null, 3));
        UNITS = List.copyOf(units);
    }

    private final AiFixture fixture = new AiFixture();
    private final int port;
    private final int target;
    private final Pathfinder pathfinder;

    NavalAirTest() {
        fixture.units = UNITS;
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            int x = fixture.grid.x(tile);
            fixture.ground[tile] = x >= 20 && x < 30 ? AiFixture.COAST : AiFixture.GRASSLAND;
        }
        port = fixture.at(18, 10);
        target = fixture.at(31, 11);
        pathfinder = new Pathfinder(fixture.grid);
    }

    private World world() {
        World world = fixture.world();
        CityFounding.place(world, 0, port, 3, null, true);
        UnitOrders.fortify(world, world.addUnit(SPEARMAN, 0, port));
        CityFounding.place(world, 1, target, 2, null, true);
        world.diplomacy().setWar(0, 1, true);
        return world;
    }

    private void fleetTurn(World world) {
        new CoastGuard(MilitaryAi.Weights.DEFAULT).command(world, 0, pathfinder, pathfinder.newScratch(),
                AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
        Barrage.fire(world, 0, true, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
    }

    @Test
    void destroyerShellsABattleshipInsteadOfRammingIt() {
        World world = world();
        int destroyer = world.addUnit(DESTROYER, 0, fixture.at(22, 10));
        int battleship = world.addUnit(BATTLESHIP, 1, fixture.at(26, 10));

        fleetTurn(world);

        // Подошёл на выстрел и ранил; в бой не лез: атака 8 против защиты 12.
        assertThat(world.units().exists(destroyer)).isTrue();
        assertThat(world.units().hitPoints(destroyer)).isEqualTo(world.units().maxHitPoints(destroyer));
        assertThat(fixture.grid.distance(world.units().tile(destroyer), fixture.at(26, 10))).isEqualTo(1);
        assertThat(world.units().hitPoints(battleship)).isLessThan(world.units().maxHitPoints(battleship));
    }

    @Test
    void woundedSkirmisherWithdrawsToPort() {
        World world = world();
        int destroyer = world.addUnit(DESTROYER, 0, fixture.at(24, 10));
        world.units().setHitPoints(destroyer, 1);
        world.addUnit(BATTLESHIP, 1, fixture.at(26, 10));

        fleetTurn(world);

        assertThat(world.units().tile(destroyer)).isEqualTo(port);
    }

    @Test
    void shipsShellBareCitiesButSpareTheCampaignTarget() {
        World world = world();
        int ship = world.addUnit(DESTROYER, 0, fixture.at(29, 11));

        Barrage.fire(world, 0, true, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
        assertThat(world.units().moves(ship)).isZero();

        UnitTurn.endTurn(world);
        int marine = world.addUnit(SeaCampaignTest.MARINE, 0, port);
        world.units().setOrder(marine, UnitOrder.ASSAULT.ordinal(), target, 0);
        Barrage.fire(world, 0, true, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
        assertThat(world.units().moves(ship)).isPositive();
    }

    @Test
    void landTargetsComeBeforeShips() {
        World world = world();
        int deck = fixture.at(24, 10);
        int carrier = world.addUnit(CARRIER, 0, deck);
        int bomber = world.addUnit(BOMBER, 0, deck);
        world.units().setCarrier(bomber, carrier);
        int defender = world.addUnit(SPEARMAN, 1, target);
        int battleship = world.addUnit(BATTLESHIP, 1, fixture.at(26, 12));

        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);

        assertThat(world.units().hitPoints(defender)).isLessThan(world.units().maxHitPoints(defender));
        assertThat(world.units().hitPoints(battleship)).isEqualTo(world.units().maxHitPoints(battleship));

        // На суше ранить больше некого — самолёты с палубы топят корабль.
        UnitTurn.endTurn(world);
        world.units().setHitPoints(defender, 1);
        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
        assertThat(world.units().exists(battleship)).isFalse();
    }

    @Test
    void bombersWaitForAWave() {
        World world = world();
        int far = fixture.at(4, 10);
        CityFounding.place(world, 0, far, 3, null, false);
        int first = world.addUnit(BOMBER, 0, port);
        int second = world.addUnit(BOMBER, 0, port);
        world.addUnit(BOMBER, 0, far);
        world.addUnit(BOMBER, 0, far);
        int prey = world.addUnit(BATTLESHIP, 1, fixture.at(24, 10));

        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);

        // Достают двое из четырёх: волны нет, бомбы целы.
        assertThat(world.units().hitPoints(prey)).isEqualTo(world.units().maxHitPoints(prey));
        assertThat(world.units().moves(first)).isPositive();
        assertThat(world.units().moves(second)).isPositive();

        world.addUnit(BOMBER, 0, port);
        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
        assertThat(world.units().exists(prey)).isFalse();
    }

    @Test
    void idleBombersGatherAtTheFrontBase() {
        World world = world();
        int rear = fixture.at(4, 10);
        CityFounding.place(world, 0, rear, 3, null, false);
        int bomber = world.addUnit(BOMBER, 0, rear);
        world.addUnit(SPEARMAN, 1, target);

        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);

        assertThat(world.units().tile(bomber)).isEqualTo(port);
    }

    @Test
    void carrierTakesBombersAboardAndSailsWithAGuard() {
        World world = world();
        int carrier = world.addUnit(CARRIER, 0, port);
        int bomber = world.addUnit(BOMBER, 0, port);
        world.addUnit(BOMBER, 0, port);
        world.addUnit(BOMBER, 0, port);
        int guard = world.addUnit(DESTROYER, 0, port);
        world.addUnit(SPEARMAN, 1, target);
        // Цель вне радиуса: до неё семь клеток, а у бомбардировщика четыре.

        Barrage.fly(world, 0, AirMissionsTest.dice(0, 99), MilitaryTrace.NONE);
        assertThat(world.units().carrier(bomber)).isEqualTo(carrier);
        assertThat(world.units().cargoCount(carrier)).isEqualTo(3);

        fleetTurn(world);

        assertThat(world.units().tile(carrier)).isNotEqualTo(port);
        assertThat(world.units().tile(bomber)).isEqualTo(world.units().tile(carrier));
        assertThat(world.units().tile(guard)).isEqualTo(world.units().tile(carrier));
    }

    @Test
    void idleFighterBoardsAnEmptyCarrier() {
        World world = world();
        int carrier = world.addUnit(CARRIER, 0, port);
        int fighter = world.addUnit(FIGHTER, 0, port);
        world.addUnit(SPEARMAN, 1, target);
        // Врагу до порта не долететь: прикрывать нечего, истребитель нужнее на палубе.

        AirWing.rebase(world, 0, false);

        assertThat(world.units().carrier(fighter)).isEqualTo(carrier);
    }

    @Test
    void carrierStrikesWhereEnemyBombersAreFewer() {
        World world = world();
        int guarded = target;
        int bare = fixture.at(31, 19);
        CityFounding.place(world, 1, bare, 2, null, false);
        world.addUnit(SPEARMAN, 1, guarded);
        world.addUnit(SPEARMAN, 1, bare);
        for (int i = 0; i < 6; i++) {
            world.addUnit(BOMBER, 1, guarded);
        }
        int start = fixture.at(26, 10);
        int carrier = world.addUnit(CARRIER, 0, start);
        for (int i = 0; i < 3; i++) {
            world.units().setCarrier(world.addUnit(BOMBER, 0, start), carrier);
        }

        fleetTurn(world);

        // Ближний город прикрыт шестью бомбардировщиками — авианосец идёт к дальнему, голому.
        assertThat(fixture.grid.distance(world.units().tile(carrier), bare))
                .isLessThan(fixture.grid.distance(start, bare));
        assertThat(fixture.grid.distance(world.units().tile(carrier), guarded))
                .isGreaterThan(fixture.grid.distance(start, guarded));
    }

    @Test
    void carrierWithTheRemnantOfAWingSailsHomeToRefill() {
        World world = world();
        int start = fixture.at(26, 10);
        int carrier = world.addUnit(CARRIER, 0, start);
        int bomber = world.addUnit(BOMBER, 0, start);
        world.units().setCarrier(bomber, carrier);
        world.addUnit(SPEARMAN, 1, target);

        fleetTurn(world);

        // Один самолёт волны не откроет: в море ему делать нечего, в порту на палубу сядут новые.
        assertThat(world.units().tile(carrier)).isEqualTo(port);
    }

    @Test
    void productionWantsBombersAlwaysAndFightersMostlyUnderThreat() {
        World world = world();
        int city = world.cityAt(port);
        assertThat(term(world, city, BOMBER, ProductionPlanner.Term.STRIKE)).isPositive();
        // Без угрозы с воздуха — нижняя доля: прикрытие нужно и в мире, но немного.
        long calm = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        assertThat(calm).isPositive();

        // Вражеский бомбардировщик далеко: городу он не грозит.
        world.addUnit(BOMBER, 1, target);
        assertThat(term(world, city, FIGHTER, ProductionPlanner.Term.COVER)).isEqualTo(calm);

        // Вражеский бомбардировщик у самого города: истребитель нужнее; свой его нужду отнимает.
        world.addUnit(BOMBER, 1, fixture.at(22, 10));
        long exposed = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        assertThat(exposed).isGreaterThan(calm);
        world.addUnit(FIGHTER, 0, port);
        assertThat(term(world, city, FIGHTER, ProductionPlanner.Term.COVER)).isLessThan(exposed);
    }

    @Test
    void neighbourBombersInReachCallForFightersBeforeTheWar() {
        World world = world();
        world.diplomacy().setWar(0, 1, false);
        int city = world.cityAt(port);
        long calm = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        // У соседа город в радиусе его бомбардировщиков от нашего и бомбардировщики в нём: истребитель нужен заранее, а
        // не после первого налёта; мирный сосед — долей, враг — целиком.
        int base = fixture.at(14, 10);
        CityFounding.place(world, 1, base, 2, null, false);
        world.addUnit(BOMBER, 1, base);
        world.addUnit(BOMBER, 1, base);
        long peace = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        world.diplomacy().setWar(0, 1, true);
        long war = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        assertThat(peace).isGreaterThan(calm);
        assertThat(war).isGreaterThan(peace);
    }

    @Test
    void fighterOverACalmCityIsWantedLessWithEachOne() {
        World world = world();
        int city = world.cityAt(port);
        long none = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        world.addUnit(FIGHTER, 0, port);
        long one = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        world.addUnit(FIGHTER, 0, port);
        long two = term(world, city, FIGHTER, ProductionPlanner.Term.COVER);
        assertThat(one).isPositive().isLessThan(none);
        assertThat(two).isPositive().isLessThan(one);
    }

    @Test
    void decksAreWantedAsMuchAsPlanesHaveSomethingToStrike() {
        // Без врагов бить нечего: нажим удара — нижняя доля, палубы для своих самолётов нужны меньше.
        World world = world();
        int city = world.cityAt(port);
        world.addUnit(BOMBER, 0, port);
        long idle = term(world, city, CARRIER, ProductionPlanner.Term.CARRIER);
        world.addUnit(SPEARMAN, 1, fixture.at(22, 10));
        world.addUnit(DESTROYER, 1, fixture.at(26, 10));
        long busy = term(world, city, CARRIER, ProductionPlanner.Term.CARRIER);
        assertThat(idle).isPositive().isLessThan(busy);
    }

    @Test
    void portWithAnEmptyCarrierBuildsItsWingAndTheWingBoards() {
        World world = world();
        int city = world.cityAt(port);
        assertThat(term(world, city, BOMBER, ProductionPlanner.Term.CARRIER)).isZero();

        int carrier = world.addUnit(CARRIER, 0, port);
        long empty = term(world, city, BOMBER, ProductionPlanner.Term.CARRIER);
        assertThat(empty).isPositive();

        // Готовый бомбардировщик с целью в радиусе всё равно садится на ждущий авианосец, и мест становится меньше.
        world.addUnit(SPEARMAN, 1, fixture.at(22, 10));
        int bomber = world.addUnit(BOMBER, 0, port);
        AirWing.rebase(world, 0, false);
        assertThat(world.units().carrier(bomber)).isEqualTo(carrier);
        assertThat(term(world, city, BOMBER, ProductionPlanner.Term.CARRIER)).isPositive().isLessThan(empty);
    }

    @Test
    void bomberBoardsTheWaitingCarrierEvenWithNothingToStrike() {
        World world = world();
        world.diplomacy().setWar(0, 1, false);
        int city = world.cityAt(port);
        int carrier = world.addUnit(CARRIER, 0, port);
        long empty = term(world, city, BOMBER, ProductionPlanner.Term.CARRIER);
        int bomber = world.addUnit(BOMBER, 0, port);
        AirWing.rebase(world, 0, false);
        // Целей нет, а палубы в порту ждут: иначе порт строил бы им крыло без конца.
        assertThat(world.units().carrier(bomber)).isEqualTo(carrier);
        assertThat(term(world, city, BOMBER, ProductionPlanner.Term.CARRIER)).isLessThan(empty);
    }

    @Test
    void coastalCityBuildsWarshipsRatherThanPlanes() {
        World world = world();
        world.addUnit(DESTROYER, 1, fixture.at(26, 10));
        int city = world.cityAt(port);
        long[] scores = new long[UNITS.size()];
        ProductionPlanner.choose(world, city, new CitySites(world, 0), ProductionPlanner.Weights.DEFAULT.forces(world),
                ProductionPlanner.Weights.DEFAULT, (building, option, turns, terms, score) -> {
                    if (!building) {
                        scores[option] = score;
                    }
                });
        assertThat(scores[DESTROYER]).isGreaterThan(scores[BOMBER]);
    }

    private long term(World world, int city, int type, ProductionPlanner.Term term) {
        long[] value = new long[1];
        ProductionPlanner.choose(world, city, new CitySites(world, 0), ProductionPlanner.Weights.DEFAULT.forces(world),
                ProductionPlanner.Weights.DEFAULT, (building, option, turns, terms, score) -> {
                    if (!building && option == type) {
                        value[0] = terms[term.ordinal()];
                    }
                });
        return value[0];
    }
}
