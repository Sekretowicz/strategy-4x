package dev.game4x.core.diplomacy;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.EspionageParams;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.data.VisionParams;
import dev.game4x.core.diplomacy.EspionageRules.Mission;
import dev.game4x.core.diplomacy.EspionageRules.Outcome;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;

/** Миссии дипломатов и шпионов: кому и что открыто, цена по формуле оригинала, шансы и итоги. */
class EspionageRulesTest {

    private static final int EMBASSY = 0;
    private static final int STEAL_TECH = 1;
    private static final int PLANT_SPY = 2;
    private static final int SABOTAGE = 3;
    private static final int INVESTIGATE = 4;
    private static final int STEAL_MAP = 5;
    private static final int EXPOSE = 6;
    /** Базовые цены — как в {@code conquests.biq}. */
    private static final List<MissionDef> MISSIONS = List.of(
            new MissionDef(EspionageRules.MISSION_EMBASSY, "Build an Embassy", "", 20, true, false),
            new MissionDef(EspionageRules.MISSION_STEAL_TECH, "Steal Technology", "", 10, true, true),
            new MissionDef(EspionageRules.MISSION_PLANT_SPY, "Plant Spy", "", 60, false, true),
            new MissionDef(EspionageRules.MISSION_SABOTAGE, "Sabotage Production", "", 10, false, true),
            new MissionDef(EspionageRules.MISSION_INVESTIGATE_CITY, "Investigate City", "", 10, true, true),
            new MissionDef(EspionageRules.MISSION_STEAL_MAP, "Steal World Map", "", 1, false, true),
            new MissionDef(EspionageRules.MISSION_EXPOSE_SPY, "Expose Enemy Spy", "", 80, false, true));
    /** Числа оригинала: наценка за осторожность, шансы не попасться дипломату и шпиону, успех, внедрение. */
    private static final EspionageParams ESPIONAGE = new EspionageParams(new int[] {100, 150, 200},
            new int[] {40, 55, 65}, new int[] {60, 75, 85}, 80, 50, 3);

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    private World world() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withMissions(MISSIONS).withEspionage(ESPIONAGE);
        return fixture.acquainted();
    }

    /** Мир, где у игрока 0 разведуправление. */
    private World spying() {
        World world = world();
        world.players().learn(0, DiplomacyFixture.IRON_WORKING);
        world.addBuilding(capital(world, 0), DiplomacyFixture.INTELLIGENCE_AGENCY);
        return world;
    }

    private int capital(World world, int player) {
        return DiplomacyRules.capital(world, player);
    }

    private int distance(World world, int from, int to) {
        return fixture.grid.distance(world.cities().tile(from), world.cities().tile(to));
    }

    /** Генератор, который отдаёт броски по порядку (последний — дальше всегда). */
    private static RandomGenerator rolls(int... values) {
        return new RandomGenerator() {
            private int next;

            @Override
            public long nextLong() {
                throw new UnsupportedOperationException();
            }

            @Override
            public int nextInt(int bound) {
                int value = values[Math.min(next++, values.length - 1)];
                return Math.min(value, bound - 1);
            }
        };
    }

    @Test
    void costFollowsOriginalFormula() {
        World world = spying();
        int target = capital(world, 1);
        int home = capital(world, 0);
        int dist = distance(world, target, home);
        int population = world.cities().population(target);
        assertThat(CityYield.sizeLevel(world, target)).isZero();

        // base × dist × level + ...; у посёлка level = 1.
        assertThat(EspionageRules.cost(world, 0, 1, EMBASSY, World.NONE, World.NONE))
                .isEqualTo(20 * dist + 20 + population);
        assertThat(EspionageRules.cost(world, 0, 1, INVESTIGATE, target, World.NONE))
                .isEqualTo(10 * dist + 10 * population);
        assertThat(EspionageRules.cost(world, 0, 1, PLANT_SPY, World.NONE, World.NONE)).isEqualTo(60 * dist + 60);
        // Игрок 1 знает одну технологию (письменность); techRate мира — 240.
        assertThat(EspionageRules.cost(world, 0, 1, STEAL_TECH, target, EspionageRules.IMMEDIATELY))
                .isEqualTo(10 * dist + 10 * world.rules().techRate() / 100);
        // Карта 40×40: средняя сторона — 40.
        assertThat(EspionageRules.cost(world, 0, 1, STEAL_MAP, target, EspionageRules.IMMEDIATELY))
                .isEqualTo(dist + 40);
        assertThat(EspionageRules.cost(world, 0, 1, EXPOSE, World.NONE, EspionageRules.IMMEDIATELY))
                .isEqualTo(80 * dist + 80);
    }

    @Test
    void costCountsNearestCityCitySizeAndRisk() {
        World world = spying();
        int target = capital(world, 1);
        int base = EspionageRules.cost(world, 0, 1, STEAL_TECH, target, EspionageRules.IMMEDIATELY);

        assertThat(EspionageRules.cost(world, 0, 1, STEAL_TECH, target, EspionageRules.CAREFULLY))
                .isEqualTo(base * 150 / 100);
        assertThat(EspionageRules.cost(world, 0, 1, STEAL_TECH, target, EspionageRules.SAFELY)).isEqualTo(base * 2);
        // Рискованной миссии без режима риска цены нет, как и миссии без города или без механики.
        assertThat(EspionageRules.cost(world, 0, 1, STEAL_TECH, target, World.NONE)).isEqualTo(-1);
        assertThat(EspionageRules.cost(world, 0, 1, STEAL_TECH, World.NONE, EspionageRules.SAFELY)).isEqualTo(-1);
        assertThat(EspionageRules.cost(world, 0, 1, SABOTAGE, target, EspionageRules.SAFELY)).isEqualTo(-1);

        // Город игрока ближе к цели — расстояние меряют от него.
        CityFounding.place(world, 0, fixture.at(24, 8), 1, "Near", false);
        int near = fixture.grid.distance(world.cities().tile(target), fixture.at(24, 8));
        assertThat(EspionageRules.cost(world, 0, 1, INVESTIGATE, target, World.NONE))
                .isEqualTo(10 * near + 10 * world.cities().population(target));
        // Город цели крупнее посёлка: уровень 2.
        world.cities().setPopulation(target, world.rules().townMaxSize() + 1);
        assertThat(EspionageRules.cost(world, 0, 1, INVESTIGATE, target, World.NONE))
                .isEqualTo(10 * near * 2 + 10 * world.cities().population(target));
    }

    @Test
    void embassyMissionEstablishesEmbassyForItsPrice() {
        World world = world();
        int price = EspionageRules.cost(world, 0, 1, EMBASSY, World.NONE, World.NONE);

        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE, World.NONE))
                .isEqualTo(Mission.OK);
        int result = EspionageRules.perform(world, 0, 1, EMBASSY, false, World.NONE, World.NONE, rolls(99));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.SUCCESS);
        assertThat(world.diplomacy().hasEmbassy(0, 1)).isTrue();
        assertThat(world.players().playerGold(0)).isEqualTo(1000 - price);
        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE)).isEqualTo(Mission.ALREADY);
        // Посольство нельзя учредить шпионом: в правилах его проводят только дипломаты.
        assertThat(EspionageRules.canPerform(world, 0, 2, EMBASSY, true, World.NONE)).isEqualTo(Mission.WRONG_AGENT);
    }

    @Test
    void embassyRefusedWithoutGoldOrInWar() {
        World world = world();
        world.players().setPlayerGold(0, 0);

        // Правила пускают, денег нет.
        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE)).isEqualTo(Mission.OK);
        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE, World.NONE))
                .isEqualTo(Mission.NO_GOLD);
        assertThat(EspionageRules.outcome(EspionageRules.perform(world, 0, 1, EMBASSY, false, World.NONE, World.NONE,
                rolls(0)))).isEqualTo(Outcome.REFUSED);
        assertThat(world.diplomacy().hasEmbassy(0, 1)).isFalse();

        world.players().setPlayerGold(0, 1000);
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(EspionageRules.canPerform(world, 0, 1, EMBASSY, false, World.NONE))
                .isEqualTo(Mission.EMBASSY_REFUSED);
    }

    @Test
    void diplomaticMissionsGoThroughEmbassy() {
        World world = world();

        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, World.NONE))
                .isEqualTo(Mission.NO_EMBASSY);
        world.diplomacy().setEmbassy(0, 1);
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, World.NONE)).isEqualTo(Mission.OK);
        assertThat(EspionageRules.canPerform(world, 0, 1, SABOTAGE, false, World.NONE))
                .isEqualTo(Mission.WRONG_AGENT);
        // Город цели — только её собственный, и миссии с городом без него не провести; режим риска обязателен.
        int ownCity = capital(world, 0);
        int targetCity = capital(world, 1);
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, ownCity)).isEqualTo(Mission.NO_CITY);
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, World.NONE, EspionageRules.SAFELY))
                .isEqualTo(Mission.NO_CITY);
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, targetCity, World.NONE))
                .isEqualTo(Mission.NO_RISK);
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, false, targetCity, EspionageRules.SAFELY))
                .isEqualTo(Mission.OK);
    }

    @Test
    void investigationAlwaysSucceeds() {
        World world = world();
        world.diplomacy().setEmbassy(0, 1);
        int city = capital(world, 1);
        int price = EspionageRules.cost(world, 0, 1, INVESTIGATE, city, World.NONE);

        int result = EspionageRules.perform(world, 0, 1, INVESTIGATE, false, city, World.NONE, rolls(99));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.SUCCESS);
        assertThat(world.players().playerGold(0)).isEqualTo(1000 - price);
        assertThat(world.diplomacy().caughtSpying(0, 1)).isFalse();
    }

    @Test
    void stealTechnologyThroughEmbassy() {
        World world = world();
        world.diplomacy().setEmbassy(0, 1);
        world.players().learn(1, DiplomacyFixture.BRONZE);
        world.players().learn(1, DiplomacyFixture.IRON_WORKING);
        int city = capital(world, 1);
        int price = EspionageRules.cost(world, 0, 1, STEAL_TECH, city, EspionageRules.CAREFULLY);

        // Бросок 54 < 55 — дипломат не попался, 79 < 80 — добыл. Железо требует бронзы: красть можно только бронзу.
        int result = EspionageRules.perform(world, 0, 1, STEAL_TECH, false, city, EspionageRules.CAREFULLY,
                rolls(54, 79, 0));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.SUCCESS);
        assertThat(EspionageRules.stolenTech(result)).isEqualTo(DiplomacyFixture.BRONZE);
        assertThat(world.players().knows(0, DiplomacyFixture.BRONZE)).isTrue();
        assertThat(world.players().knows(0, DiplomacyFixture.IRON_WORKING)).isFalse();
        assertThat(world.players().playerGold(0)).isEqualTo(1000 - price);

        // Не попался, но и не добыл.
        int failed = EspionageRules.perform(world, 0, 1, STEAL_TECH, false, city, EspionageRules.CAREFULLY,
                rolls(0, 80));
        assertThat(EspionageRules.outcome(failed)).isEqualTo(Outcome.FAILED);
        assertThat(EspionageRules.stolenTech(failed)).isEqualTo(World.NONE);
        assertThat(world.players().knows(0, DiplomacyFixture.IRON_WORKING)).isFalse();
        assertThat(world.diplomacy().caughtSpying(0, 1)).isFalse();

        // Сразу: 40% не попасться. Пойманный дипломат — инцидент, посольство остаётся.
        int caught = EspionageRules.perform(world, 0, 1, STEAL_TECH, false, city, EspionageRules.IMMEDIATELY,
                rolls(40));
        assertThat(EspionageRules.outcome(caught)).isEqualTo(Outcome.CAUGHT);
        assertThat(world.diplomacy().caughtSpying(0, 1)).isTrue();
        assertThat(world.diplomacy().caughtSpying(1, 0)).isFalse();
        assertThat(world.diplomacy().hasEmbassy(0, 1)).isTrue();
        assertThat(DiplomacyRules.atWar(world, 0, 1)).isFalse();
    }

    @Test
    void nothingToStealCostsTheMission() {
        World world = world();
        world.diplomacy().setEmbassy(0, 1);
        int city = capital(world, 1);
        int price = EspionageRules.cost(world, 0, 1, STEAL_TECH, city, EspionageRules.SAFELY);

        int result = EspionageRules.perform(world, 0, 1, STEAL_TECH, false, city, EspionageRules.SAFELY, rolls(0));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.UNABLE);
        assertThat(world.players().playerGold(0)).isEqualTo(1000 - price);
        assertThat(world.diplomacy().caughtSpying(0, 1)).isFalse();
    }

    @Test
    void plantedSpyOpensSpyMissions() {
        World world = spying();
        int price = EspionageRules.cost(world, 0, 1, PLANT_SPY, World.NONE, World.NONE);

        assertThat(EspionageRules.canPerform(world, 0, 1, SABOTAGE, true, World.NONE)).isEqualTo(Mission.NO_SPY);
        int result = EspionageRules.perform(world, 0, 1, PLANT_SPY, true, World.NONE, World.NONE, rolls(49));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.SUCCESS);
        assertThat(EspionageRules.hasSpy(world, 0, 1)).isTrue();
        assertThat(EspionageRules.hasSpy(world, 1, 0)).isFalse();
        assertThat(world.players().playerGold(0)).isEqualTo(1000 - price);
        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, true, World.NONE)).isEqualTo(Mission.ALREADY);
        assertThat(EspionageRules.canPerform(world, 0, 1, STEAL_TECH, true, World.NONE)).isEqualTo(Mission.OK);
        // У саботажа механики пока нет.
        assertThat(EspionageRules.canPerform(world, 0, 1, SABOTAGE, true, World.NONE))
                .isEqualTo(Mission.NOT_IMPLEMENTED);
    }

    @Test
    void failedPlantIsCaughtAndBarsRetryUntilLuck() {
        World world = spying();

        int result = EspionageRules.perform(world, 0, 1, PLANT_SPY, true, World.NONE, World.NONE, rolls(50));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.CAUGHT);
        assertThat(EspionageRules.hasSpy(world, 0, 1)).isFalse();
        assertThat(world.diplomacy().caughtSpying(0, 1)).isTrue();
        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, true, World.NONE)).isEqualTo(Mission.BARRED);
        // Запрет снимается в конце хода с шансом 1/3: бросок 0 из трёх.
        EspionageRules.endTurn(world, rolls(1));
        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, true, World.NONE)).isEqualTo(Mission.BARRED);
        EspionageRules.endTurn(world, rolls(0));
        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, true, World.NONE)).isEqualTo(Mission.OK);
    }

    @Test
    void caughtSpyIsLost() {
        World world = spying();
        world.diplomacy().setSpy(0, 1, true);
        world.players().learn(1, DiplomacyFixture.BRONZE);
        int city = capital(world, 1);

        // Шпион сразу: 60% не попасться.
        int result = EspionageRules.perform(world, 0, 1, STEAL_TECH, true, city, EspionageRules.IMMEDIATELY,
                rolls(60));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.CAUGHT);
        assertThat(EspionageRules.hasSpy(world, 0, 1)).isFalse();
        assertThat(world.diplomacy().caughtSpying(0, 1)).isTrue();
        assertThat(world.players().knows(0, DiplomacyFixture.BRONZE)).isFalse();
    }

    @Test
    void stealWorldMap() {
        fixture.vision = new VisionParams(1, 1, 2, Map.of());
        World world = spying();
        world.diplomacy().setSpy(0, 1, true);
        int city = capital(world, 1);
        int far = world.cities().tile(city);
        assertThat(world.vision().explored(0, far)).isFalse();

        int result = EspionageRules.perform(world, 0, 1, STEAL_MAP, true, city, EspionageRules.SAFELY, rolls(0, 0));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.SUCCESS);
        assertThat(world.vision().explored(0, far)).isTrue();
        assertThat(EspionageRules.hasSpy(world, 0, 1)).isTrue();
    }

    @Test
    void exposeEnemySpy() {
        World world = spying();
        world.diplomacy().setSpy(0, 1, true);
        world.players().setPlayerGold(0, 10_000);

        // Шпиона игрока 1 у нас нет — не попались, но разоблачать некого.
        int nobody = EspionageRules.perform(world, 0, 1, EXPOSE, true, World.NONE, EspionageRules.SAFELY, rolls(0));
        assertThat(EspionageRules.outcome(nobody)).isEqualTo(Outcome.FAILED);

        world.diplomacy().setSpy(1, 0, true);
        world.diplomacy().setSpy(2, 0, true);
        int result = EspionageRules.perform(world, 0, 1, EXPOSE, true, World.NONE, EspionageRules.SAFELY,
                rolls(84, 79));

        assertThat(EspionageRules.outcome(result)).isEqualTo(Outcome.SUCCESS);
        assertThat(EspionageRules.hasSpy(world, 1, 0)).isFalse();
        assertThat(EspionageRules.hasSpy(world, 2, 0)).isTrue();
        assertThat(EspionageRules.hasSpy(world, 0, 1)).isTrue();
    }

    @Test
    void diplomatsNeedEmbassyTechAndContact() {
        fixture.diplomacy = DiplomacyFixture.DIPLOMACY.withMissions(MISSIONS);
        World world = fixture.world();
        world.diplomacy().setContact(0, 1);
        World unknown = new DiplomacyFixture().world();
        unknown.diplomacy().setContact(0, 1);
        unknown.players().learn(0, DiplomacyFixture.WRITING);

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

        world.players().learn(0, DiplomacyFixture.IRON_WORKING);
        world.addBuilding(capital(world, 0), DiplomacyFixture.INTELLIGENCE_AGENCY);

        assertThat(EspionageRules.espionageAdvance(world, 0)).isTrue();
        assertThat(EspionageRules.intelligenceCenter(world, 0)).isTrue();
        assertThat(EspionageRules.intelligenceCenter(world, 1)).isFalse();
        assertThat(EspionageRules.canPerform(world, 0, 1, PLANT_SPY, true, World.NONE)).isEqualTo(Mission.OK);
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
