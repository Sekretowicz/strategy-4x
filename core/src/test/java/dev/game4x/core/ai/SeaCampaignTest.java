package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static dev.game4x.core.ai.AiFixture.ARCHER;
import static dev.game4x.core.ai.AiFixture.SPEARMAN;
import static dev.game4x.core.ai.AiFixture.WARRIOR;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Поход морем: два материка через пролив. Игрок 0 на западе, его порт у воды; город игрока 1 на
 * востоке у самого берега.
 */
class SeaCampaignTest {

    static final int GALLEY = 5;
    static final int CARAVEL = 6;
    static final int TRIREME = 7;
    static final int MARINE = 8;
    static final int FRIGATE = 9;
    private static final Set<String> SHIP = Set.of(UnitRules.TAG_SEA, UnitRules.TAG_BUILDABLE);
    static final List<UnitDef> UNITS;

    static {
        List<UnitDef> units = new ArrayList<>(AiFixture.UNITS);
        // Галера и воюет, и возит: ходит одна. Каравелла только возит, триера только воюет.
        units.add(new UnitDef("galley", 30, 1, 1, 3, 3, SHIP, List.of(), List.of(), 0, null, null, 2));
        units.add(new UnitDef("caravel", 40, 0, 1, 3, 3, SHIP, List.of(), List.of(), 0, null, null, 3));
        units.add(new UnitDef("trireme", 40, 2, 2, 3, 3, SHIP, List.of(), List.of()));
        units.add(new UnitDef("marine", 40, 4, 2, 1, 3, Set.of(UnitRules.TAG_BUILDABLE, UnitRules.TAG_AMPHIBIOUS),
                List.of(), List.of()));
        // Фрегат ещё и обстреливает берег: сила 3, дальность 1, выстрел за ход.
        units.add(new UnitDef("frigate", 50, 2, 2, 3, 3, SHIP, List.of(), List.of(), 0, null, null, 0, 0, 0, 3, 1, 1));
        UNITS = List.copyOf(units);
    }

    final AiFixture fixture = new AiFixture();
    final int port;
    final int target;

    SeaCampaignTest() {
        fixture.units = UNITS;
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            int x = fixture.grid.x(tile);
            fixture.ground[tile] = x >= 20 && x < 30 ? AiFixture.COAST : AiFixture.GRASSLAND;
        }
        port = fixture.at(18, 10);
        target = fixture.at(31, 11);
    }

    /** Три города игрока 0 (порт — восточный), гарнизоны; город игрока 1 с воином. */
    World world() {
        World world = fixture.world();
        int[] own = {fixture.at(10, 10), fixture.at(14, 10), port};
        for (int i = 0; i < own.length; i++) {
            CityRules.place(world, 0, own[i], 3, null, i == 0);
            UnitRules.fortify(world, world.addUnit(SPEARMAN, 0, own[i]));
        }
        CityRules.place(world, 1, target, 2, null, true);
        UnitRules.fortify(world, world.addUnit(WARRIOR, 1, target));
        return world;
    }

    private static void troops(World world, int type, int count, int tile) {
        for (int i = 0; i < count; i++) {
            UnitRules.fortify(world, world.addUnit(type, 0, tile));
        }
    }

    @Test
    void plannerGoesBySeaFromThePort() {
        World world = world();
        world.addUnit(CARAVEL, 0, port);
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0);

        assertThat(campaign).isNotNull();
        assertThat(campaign.overseas()).isTrue();
        assertThat(campaign.targetTile()).isEqualTo(target);
        assertThat(campaign.muster()).isEqualTo(port);
        assertThat(world.map().isWater(campaign.drop())).isTrue();
        assertThat(world.map().isWater(campaign.landing())).isFalse();
        assertThat(fixture.grid.distance(campaign.landing(), target)).isEqualTo(1);
        assertThat(fixture.grid.distance(campaign.drop(), campaign.landing())).isEqualTo(1);
        // Вода у самого города лучше: оттуда бьёт морская пехота.
        assertThat(fixture.grid.distance(campaign.drop(), target)).isEqualTo(1);
    }

    @Test
    void withoutAnyEscortTheSeaCampaignIsNotEvenPlanned() {
        fixture.units = withoutWarships();
        World world = world();
        troops(world, ARCHER, 3, port);
        int caravel = world.addUnit(CARAVEL, 0, port);
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        fixture.play(world, 12, new SplittableRandom(3), log);

        // Охраны нет и построить её нечем: поход, из которого конвой не выйдет, войска в порту не держит.
        assertThat(log.planned).isEmpty();
        assertThat(log.sailed).isZero();
        assertThat(world.unitTile(caravel)).isEqualTo(port);
        assertThat(world.cityOwner(world.cityAt(target))).isEqualTo(1);
    }

    /** Те же типы, но боевые корабли и галеру строить нельзя: охраны взять негде. */
    private static List<UnitDef> withoutWarships() {
        List<UnitDef> units = new ArrayList<>(UNITS);
        for (int type : new int[] {GALLEY, TRIREME, FRIGATE}) {
            UnitDef def = units.get(type);
            units.set(type, new UnitDef(def.id(), 0, def.attack(), def.defense(), def.moves(), def.hitPoints(),
                    Set.of(UnitRules.TAG_SEA), List.of(), List.of(), 0, null, null, def.capacity(), 0, 0,
                    def.bombard(), def.bombardRange(), def.rateOfFire()));
        }
        return units;
    }

    @Test
    void escortedConvoySailsLandsAndTakesTheCity() {
        World world = world();
        troops(world, ARCHER, 3, port);
        world.addUnit(CARAVEL, 0, port);
        world.addUnit(TRIREME, 0, port);
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        fixture.play(world, 30, new SplittableRandom(5), log);

        assertThat(log.launched).isPositive();
        assertThat(log.departed).isPositive();
        assertThat(log.departedUnguarded).isZero();
        assertThat(log.sailed).isPositive();
        assertThat(log.sailedAlone).isZero();
        assertThat(log.landed).isPositive();
        assertThat(log.captured).isEqualTo(1);
        assertThat(world.cityOwner(world.cityAt(target))).isZero();
    }

    @Test
    void galleyCarriesAndGuardsItself() {
        World world = world();
        troops(world, ARCHER, 2, port);
        world.addUnit(GALLEY, 0, port);
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        fixture.play(world, 30, new SplittableRandom(5), log);

        assertThat(log.sailed).isPositive();
        assertThat(log.sailedAlone).isZero();
        // Хотя бы один город взят; бывает, что успевают и второй — его у игрока 1 к тому времени основал поселенец.
        assertThat(log.captured).isPositive();
    }

    @Test
    void marinesStrikeFromTheShip() {
        World world = world();
        troops(world, MARINE, 3, port);
        world.addUnit(CARAVEL, 0, port);
        world.addUnit(TRIREME, 0, port);
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        fixture.play(world, 30, new SplittableRandom(5), log);

        assertThat(log.fromShip).isPositive();
        assertThat(log.captured).isEqualTo(1);
    }

    /** Слагаемое {@code term} каждого типа юнита, как его оценил планировщик производства. */
    private static long[] terms(World world, int city, MilitaryDemand demand, ProductionPlanner.Term term) {
        long[] result = new long[UNITS.size()];
        ProductionPlanner.choose(world, city, new CitySites(world, 0), ProductionPlanner.Weights.DEFAULT.forces(world),
                ProductionPlanner.Weights.DEFAULT, demand, (building, index, turns, terms, score) -> {
                    if (!building) {
                        result[index] = terms[term.ordinal()];
                    }
                });
        return result;
    }

    @Test
    void portBuildsTransportsAndEscortsTheCampaignAsksFor() {
        World world = world();
        int city = world.cityAt(port);
        CitySites sites = new CitySites(world, 0);
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);

        long[] transport = terms(world, city, new MilitaryDemand(0, 3, 0, port, true), ProductionPlanner.Term.TRANSPORT);
        assertThat(transport[CARAVEL]).isGreaterThan(transport[GALLEY]).isPositive();
        assertThat(transport[TRIREME]).isZero();
        long[] navy = terms(world, city, new MilitaryDemand(0, 0, 1, port, true), ProductionPlanner.Term.NAVY);
        assertThat(navy[TRIREME]).isGreaterThan(navy[GALLEY]).isPositive();
        assertThat(navy[CARAVEL]).isZero();
        // Для похода морем морская пехота ценнее лучника: и сильнее, и бьёт с борта.
        long[] campaign = new long[UNITS.size()];
        ProductionPlanner.choose(world, city, sites, forces, ProductionPlanner.Weights.DEFAULT,
                new MilitaryDemand(3, 0, 0, port, true), (building, index, turns, terms, score) -> {
                    if (!building) {
                        campaign[index] = terms[ProductionPlanner.Term.CAMPAIGN.ordinal()];
                    }
                });
        assertThat(campaign[MARINE]).isGreaterThan(campaign[ARCHER] * 4);
        assertThat(campaign[SPEARMAN]).isZero();
        // Без замысла кораблей ИИ не строит.
        ProductionPlanner.Choice calm = ProductionPlanner.choose(world, city, sites, forces);
        assertThat(calm.unitType()).isNotIn(GALLEY, CARAVEL, TRIREME);
        // Город вдали от воды кораблей не строит, но бойцов для похода — да.
        int inland = world.cityAt(fixture.at(10, 10));
        assertThat(ProductionPlanner.choose(world, inland, sites, forces, ProductionPlanner.Weights.DEFAULT,
                new MilitaryDemand(0, 3, 1, port, true), null).unitType()).isNotIn(GALLEY, CARAVEL, TRIREME);
    }

    @Test
    void farEscortDoesNotHoldTheConvoyAndGivesWayToANearOne() {
        World world = world();
        troops(world, ARCHER, 3, port);
        world.addUnit(CARAVEL, 0, port);
        // Порт достроит триеру за ход, а свободная триера — на другом краю пролива, в десятке ходов пути.
        world.setCityShieldStock(world.cityAt(port), UNITS.get(TRIREME).cost());
        int far = world.addUnit(TRIREME, 0, fixture.at(28, 58));
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0);
        ForceRecruiter recruiter = new ForceRecruiter(MilitaryAi.Weights.DEFAULT);
        recruiter.recruit(world, campaign);

        // Дальняя идёт, но нужду не закрывает: производство просит охрану у порта.
        assertThat(world.unitOrder(far)).isEqualTo(UnitOrder.ESCORT.ordinal());
        assertThat(recruiter.demand(world, campaign).escorts()).isPositive();
        // Своя появилась у порта: она в охране, дальняя свободна.
        int near = world.addUnit(TRIREME, 0, port);
        recruiter.recruit(world, campaign);
        assertThat(world.unitOrder(near)).isEqualTo(UnitOrder.ESCORT.ordinal());
        assertThat(world.unitOrder(far)).isNotEqualTo(UnitOrder.ESCORT.ordinal());
        assertThat(recruiter.demand(world, campaign).escorts()).isZero();
    }

    @Test
    void secondCampaignBySeaNeedsItsShipsAlreadyFree() {
        World world = world();
        // Второй город игрока 1 на том же берегу; война уже идёт; бойцов в порту на два похода, транспорт есть,
        // охраны нет — её построит только производство, а оно строит для первого похода.
        CityRules.place(world, 1, fixture.at(31, 21), 2, null, false);
        UnitRules.fortify(world, world.addUnit(WARRIOR, 1, fixture.at(31, 21)));
        DiplomacyRules.declareWar(world, 0, 1);
        troops(world, ARCHER, 8, port);
        world.addUnit(CARAVEL, 0, port);
        world.addUnit(CARAVEL, 0, port);
        // Первый ход задумывает первый поход, второй — мог бы задумать ещё один.
        MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE);
        MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE);

        assertThat(new TargetPlanner(MilitaryAi.Weights.DEFAULT).running(world, 0)).hasSize(1);
    }

    @Test
    void eachTheatreMayHaveItsOwnCampaignWaitingForBuilds() {
        World world = world();
        // Свои города и на восточном материке (оттуда к городу игрока 1 идут посуху), чужой — и на западном.
        int east = fixture.at(36, 24);
        CityRules.place(world, 0, fixture.at(31, 21), 1, null, false);
        CityRules.place(world, 0, east, 1, null, false);
        int west = fixture.at(10, 30);
        CityRules.place(world, 1, west, 2, null, false);
        for (int city : new int[] {west, target}) {
            UnitRules.fortify(world, world.addUnit(SPEARMAN, 1, city));
            UnitRules.fortify(world, world.addUnit(SPEARMAN, 1, city));
        }
        DiplomacyRules.declareWar(world, 0, 1);
        // На каждом материке — по паре лучников: на штурм мало, оба похода ждут бойцов от производства.
        troops(world, ARCHER, 2, fixture.at(14, 10));
        troops(world, ARCHER, 2, east);

        MilitaryDemand demand = MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE);
        demand = MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE);

        // Ждать постройки может по одному замыслу на материк: иначе дальний материк державы не воевал бы вовсе.
        Campaign[] running = new TargetPlanner(MilitaryAi.Weights.DEFAULT).running(world, 0);
        assertThat(running).hasSize(2);
        assertThat(world.continentOf(running[0].muster())).isNotEqualTo(world.continentOf(running[1].muster()));
        // Каждый город строит для похода своего материка.
        int reach = ProductionPlanner.Weights.DEFAULT.shipyardReach();
        assertThat(world.continentOf(demand.serving(world, east, reach).muster())).isEqualTo(world.continentOf(east));
        assertThat(world.continentOf(demand.serving(world, fixture.at(10, 10), reach).muster()))
                .isEqualTo(world.continentOf(fixture.at(10, 10)));
    }

    @Test
    void shipBeyondTheShipyardReachIsNotCalled() {
        World world = world();
        troops(world, ARCHER, 3, port);
        world.addUnit(CARAVEL, 0, port);
        // Досягаемость — десять клеток (на этой карте 45 покрывают всё); триера в двадцати.
        int reach = 10;
        int far = world.addUnit(TRIREME, 0, fixture.at(28, 50));
        assertThat(Forces.nearPort(world, world.unitTile(far), port, reach)).isFalse();
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0);
        ForceRecruiter recruiter = new ForceRecruiter(MilitaryAi.Weights.DEFAULT, reach);
        recruiter.recruit(world, campaign);

        // Одинокий корабль издалека топят по пути: его не зовут, охрану строят у порта.
        assertThat(world.unitOrder(far)).isNotEqualTo(UnitOrder.ESCORT.ordinal());
        assertThat(recruiter.demand(world, campaign).escorts()).isPositive();
    }

    @Test
    void seaPathGoesAroundTheLand() {
        // Посреди пролива — перешеек от верхнего края почти до нижнего: напрямик вода за ним рядом, а плыть в обход.
        for (int tile = 0; tile < fixture.grid.tileCount(); tile++) {
            int x = fixture.grid.x(tile);
            if (x >= 24 && x < 26 && fixture.grid.y(tile) < 50) {
                fixture.ground[tile] = AiFixture.GRASSLAND;
            }
        }
        World world = fixture.world();
        SeaReach sea = new SeaReach(world, port);
        int across = fixture.at(28, 10);
        assertThat(sea.steps(fixture.at(20, 10))).isEqualTo(1);
        assertThat(sea.steps(across)).isNotEqualTo(SeaReach.UNREACHED)
                .isGreaterThan(fixture.grid.distance(port, across) * 3);
        // Суша и вода другого водоёма — не доплыть.
        assertThat(sea.steps(fixture.at(10, 10))).isEqualTo(SeaReach.UNREACHED);
    }

    @Test
    void slowShipyardElsewhereDoesNotBlockTheQuickOne() {
        World world = world();
        int port = world.cityAt(this.port);
        CityRules.place(world, 0, fixture.at(19, 5), 1, null, false);
        int other = world.cityAt(fixture.at(19, 5));
        MilitaryDemand demand = new MilitaryDemand(0, 3, 0, this.port, true);
        // Другой город начал каравеллу (три места — вся нужда) с нуля, а у порта щитов хватит на неё за ход.
        CityRules.setProduction(world, other, CARAVEL);
        world.setCityShieldStock(other, 0);
        world.setCityShieldStock(port, UNITS.get(CARAVEL).cost());
        assertThat(CityRules.turnsToBuild(world, other)).isGreaterThan(1);
        assertThat(terms(world, port, demand, ProductionPlanner.Term.TRANSPORT)[CARAVEL]).isPositive();
        // Другой город достроит её на этом же ходу: нужда закрыта, порту транспорт не нужен.
        world.setCityShieldStock(other, UNITS.get(CARAVEL).cost());
        assertThat(terms(world, port, demand, ProductionPlanner.Term.TRANSPORT)[CARAVEL]).isZero();
    }

    @Test
    void campaignBuildsItsOwnFleetFromScratch() {
        World world = world();
        troops(world, ARCHER, 2, fixture.at(10, 10));
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        fixture.play(world, 60, new SplittableRandom(11), log);

        boolean fleet = false;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            fleet |= world.unitExists(unit) && world.unitOwner(unit) == 0
                    && world.unitDef(unit).tags().contains(UnitRules.TAG_SEA);
        }
        assertThat(fleet || log.captured > 0).isTrue();
        assertThat(log.sailedAlone).isZero();
        // Хотя бы один город взят; бывает, что успевают и второй — его у игрока 1 к тому времени основал поселенец.
        assertThat(log.captured).isPositive();
    }

    @Test
    void readyTroopsMakeShipsUrgent() {
        World world = world();
        troops(world, ARCHER, 3, port);
        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).plan(world, 0);
        ForceRecruiter recruiter = new ForceRecruiter(MilitaryAi.Weights.DEFAULT);
        recruiter.recruit(world, campaign);
        MilitaryDemand demand = recruiter.demand(world, campaign);

        // Бойцов хватает, кораблей нет: корабли нужнее всего, и их слагаемые втрое больше.
        assertThat(demand.attackers()).isZero();
        assertThat(demand.transport()).isPositive();
        assertThat(demand.urgent()).isTrue();
        int city = world.cityAt(port);
        long calm = terms(world, city, new MilitaryDemand(0, 3, 0, port, true), ProductionPlanner.Term.TRANSPORT)[CARAVEL];
        long urgent = terms(world, city, demand, ProductionPlanner.Term.TRANSPORT)[CARAVEL];
        assertThat(urgent).isEqualTo(calm * ProductionPlanner.Weights.DEFAULT.urgentPercent() / 100);
    }

    @Test
    void inlandTargetIsReachedThroughOwnBeachhead() {
        World world = world();
        // Свой плацдарм на восточном берегу и чужой город в глубине материка.
        int beachhead = fixture.at(31, 21);
        CityRules.place(world, 0, beachhead, 1, null, false);
        int inland = fixture.at(40, 20);
        CityRules.place(world, 1, inland, 1, null, false);
        world.addUnit(CARAVEL, 0, port);

        Campaign campaign = new TargetPlanner(MilitaryAi.Weights.DEFAULT).describe(world, 0, world.cityAt(inland));

        // Один город на чужом материке армии не выставит: войска везут из дома и высаживают в плацдарм.
        assertThat(campaign.overseas()).isTrue();
        assertThat(campaign.landing()).isEqualTo(beachhead);
        assertThat(world.continentOf(campaign.muster())).isNotEqualTo(world.continentOf(beachhead));
        assertThat(fixture.grid.distance(campaign.drop(), beachhead)).isEqualTo(1);

        // С двумя своими городами там поход идёт посуху от ближайшего.
        CityRules.place(world, 0, fixture.at(36, 24), 1, null, false);
        Campaign byLand = new TargetPlanner(MilitaryAi.Weights.DEFAULT).describe(world, 0, world.cityAt(inland));
        assertThat(byLand.overseas()).isFalse();
        assertThat(byLand.muster()).isEqualTo(fixture.at(36, 24));
    }

    @Test
    void coastGuardIsWantedOnlyAtWarAcrossTheWater() {
        World world = world();
        CoastGuard guard = new CoastGuard(MilitaryAi.Weights.DEFAULT);
        assertThat(guard.wanted(world, 0)).isZero();

        world.setWar(0, 1, true);
        // У игрока 0 один город у общей с врагом воды — порт: одного корабля хватает.
        assertThat(guard.wanted(world, 0)).isEqualTo(1);
        assertThat(MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE).patrols()).isEqualTo(1);
        world.addUnit(TRIREME, 0, port);
        assertThat(MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE).patrols()).isZero();
    }

    @Test
    void guardMeetsAnEqualShipOffItsOwnCoastButNotFarAway() {
        // Трирема на трирему — около половины шансов: меньше обычного порога (attackPermille), но у своего берега
        // корабль бьют (DEFEND_PERMILLE), а вдали — нет.
        World world = world();
        world.setWar(0, 1, true);
        world.addUnit(TRIREME, 0, fixture.at(20, 10));
        world.addUnit(TRIREME, 1, fixture.at(22, 12));
        LandCampaignTest.Log log = new LandCampaignTest.Log();
        new CoastGuard(MilitaryAi.Weights.DEFAULT).command(world, 0, new dev.game4x.core.path.Pathfinder(fixture.grid),
                new dev.game4x.core.path.Pathfinder(fixture.grid).newScratch(), new SplittableRandom(1), log);
        assertThat(log.hunts).isEqualTo(1);

        World far = world();
        far.setWar(0, 1, true);
        far.addUnit(TRIREME, 0, fixture.at(26, 10));
        far.addUnit(TRIREME, 1, fixture.at(28, 12));
        LandCampaignTest.Log quiet = new LandCampaignTest.Log();
        new CoastGuard(MilitaryAi.Weights.DEFAULT).command(far, 0, new dev.game4x.core.path.Pathfinder(fixture.grid),
                new dev.game4x.core.path.Pathfinder(fixture.grid).newScratch(), new SplittableRandom(1), quiet);
        assertThat(quiet.hunts).isZero();
    }

    @Test
    void shipsBeyondTheCoastGuardSailForTheFarEnemyCoast() {
        World world = fixture.world();
        CityRules.place(world, 0, port, 3, null, true);
        int far = fixture.at(31, 51);
        CityRules.place(world, 1, far, 2, null, true);
        world.setWar(0, 1, true);
        int first = world.addUnit(TRIREME, 0, port);
        int second = world.addUnit(TRIREME, 0, port);
        int before = fixture.grid.distance(port, far);
        new CoastGuard(MilitaryAi.Weights.DEFAULT).command(world, 0, new dev.game4x.core.path.Pathfinder(fixture.grid),
                new dev.game4x.core.path.Pathfinder(fixture.grid).newScratch(), new SplittableRandom(1),
                MilitaryTrace.NONE);
        // Чужой берег дальше охоты: один корабль — береговая охрана порта, второй идёт к врагу, а не стоит в порту.
        assertThat(world.unitTile(first)).isEqualTo(port);
        assertThat(fixture.grid.distance(world.unitTile(second), far)).isLessThan(before);
    }

    @Test
    void patrolSinksLoadedTransportFirst() {
        World world = world();
        world.setWar(0, 1, true);
        int hunter = world.addUnit(TRIREME, 0, fixture.at(24, 10));
        // Пустая галера ближе, гружёная каравелла чуть дальше.
        int galley = world.addUnit(GALLEY, 1, fixture.at(26, 12));
        int caravel = world.addUnit(CARAVEL, 1, fixture.at(26, 8));
        int cargo = world.addUnit(ARCHER, 1, fixture.at(26, 8));
        world.setUnitCarrier(cargo, caravel);
        LandCampaignTest.Log log = new LandCampaignTest.Log();

        new CoastGuard(MilitaryAi.Weights.DEFAULT).command(world, 0, new dev.game4x.core.path.Pathfinder(fixture.grid),
                new dev.game4x.core.path.Pathfinder(fixture.grid).newScratch(), new SplittableRandom(1), log);

        // Бой был с каравеллой: кто-то из двоих погиб, а пустую галеру не тронули.
        assertThat(log.hunts).isEqualTo(1);
        assertThat(world.unitExists(caravel) && world.unitExists(hunter)).isFalse();
        assertThat(world.unitHitPoints(galley)).isEqualTo(world.unitMaxHitPoints(galley));
    }

    @Test
    void idlePatrolReturnsToPortAndStandsSentry() {
        World world = world();
        int ship = world.addUnit(TRIREME, 0, fixture.at(24, 14));
        dev.game4x.core.path.Pathfinder pathfinder = new dev.game4x.core.path.Pathfinder(fixture.grid);
        for (int turn = 0; turn < 3; turn++) {
            new CoastGuard(MilitaryAi.Weights.DEFAULT).command(world, 0, pathfinder, pathfinder.newScratch(),
                    new SplittableRandom(1), MilitaryTrace.NONE);
            UnitRules.endTurn(world);
        }
        assertThat(world.unitTile(ship)).isEqualTo(port);
        assertThat(world.unitOrder(ship)).isEqualTo(UnitOrder.SENTRY.ordinal());
    }

    @Test
    void idleFrigateSailsToBombardTheEnemyCoast() {
        World world = world();
        world.setWar(0, 1, true);
        int frigate = world.addUnit(FRIGATE, 0, port);
        dev.game4x.core.path.Pathfinder pathfinder = new dev.game4x.core.path.Pathfinder(fixture.grid);
        for (int turn = 0; turn < 4; turn++) {
            new CoastGuard(MilitaryAi.Weights.DEFAULT).command(world, 0, pathfinder, pathfinder.newScratch(),
                    new SplittableRandom(1), MilitaryTrace.NONE);
            UnitRules.endTurn(world);
        }
        // Добычи на море нет: фрегат встал у вражеского города, откуда его достаёт выстрелом.
        assertThat(fixture.grid.distance(world.unitTile(frigate), target)).isEqualTo(1);
    }

    @Test
    void coastalCityWantsAFleetAgainstTheRivalOne() {
        World world = world();
        world.addUnit(TRIREME, 1, fixture.at(26, 10));
        int city = world.cityAt(port);
        long[] fleet = new long[1];
        ProductionPlanner.choose(world, city, new CitySites(world, 0), ProductionPlanner.Weights.DEFAULT.forces(world),
                ProductionPlanner.Weights.DEFAULT, (building, option, turns, terms, score) -> {
                    if (!building && option == FRIGATE) {
                        fleet[0] = terms[ProductionPlanner.Term.FLEET.ordinal()];
                    }
                });
        // Без замысла и без войны: флот нужен против чужого, хоть и мирного.
        assertThat(fleet[0]).isPositive();
    }

    @Test
    void fleetNeedFadesWithSurplusButNeverVanishes() {
        World world = world();
        world.setWar(0, 1, true);
        world.addUnit(TRIREME, 1, fixture.at(26, 10));
        int city = world.cityAt(port);
        long none = fleetTerm(world, city);
        world.addUnit(FRIGATE, 0, port);
        long even = fleetTerm(world, city);
        for (int ship = 0; ship < 5; ship++) {
            world.addUnit(FRIGATE, 0, port);
        }
        long surplus = fleetTerm(world, city);
        // Чем больше своего флота против чужого, тем меньше нужда в нём, но порту без других дел корабль нужен всегда.
        assertThat(even).isLessThan(none);
        assertThat(surplus).isLessThan(even / 4).isPositive();
    }

    @Test
    void peacefulFleetWeighsFarLessThanAnEnemyOne() {
        World world = world();
        world.addUnit(TRIREME, 1, fixture.at(26, 10));
        int city = world.cityAt(port);
        long peace = fleetTerm(world, city);
        world.setWar(0, 1, true);
        long war = fleetTerm(world, city);
        // Флот того, с кем мир, — малая доля: корабль строят, когда больше нечего, а не наперегонки с соседями
        // (standard3, seed 1–40: ~1200 боевых кораблей на партию, по 0,1–0,4 атаки на корабль).
        assertThat(peace).isPositive().isLessThan(war / 2);
    }

    private long fleetTerm(World world, int city) {
        long[] fleet = new long[1];
        ProductionPlanner.choose(world, city, new CitySites(world, 0), ProductionPlanner.Weights.DEFAULT.forces(world),
                ProductionPlanner.Weights.DEFAULT, (building, option, turns, terms, score) -> {
                    if (!building && option == FRIGATE) {
                        fleet[0] = terms[ProductionPlanner.Term.FLEET.ordinal()];
                    }
                });
        return fleet[0];
    }

    @Test
    void escortDefendsTheConvoyAtSea() {
        World world = world();
        int at = fixture.at(24, 10);
        int caravel = world.addUnit(CARAVEL, 0, at);
        int trireme = world.addUnit(TRIREME, 0, at);
        int archer = world.addUnit(ARCHER, 0, at);
        world.setUnitCarrier(archer, caravel);
        int raider = world.addUnit(TRIREME, 1, fixture.at(26, 10));

        assertThat(dev.game4x.core.rules.CombatRules.defender(world, raider, at)).isEqualTo(trireme);
    }

    @Test
    void orderStaysUntilTheCampaignEnds() {
        World world = world();
        troops(world, ARCHER, 3, port);
        world.addUnit(CARAVEL, 0, port);
        MilitaryAi.DEFAULT.prepare(world, 0, MilitaryTrace.NONE);
        int ferries = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            ferries += world.unitExists(unit) && world.unitOrder(unit) == UnitOrder.FERRY.ordinal() ? 1 : 0;
        }
        assertThat(ferries).isEqualTo(1);
    }
}
