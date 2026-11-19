package dev.game4x.core.ai;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyFixture;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.WarRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Решение о новой войне: ворота, свободная земля, силы против цели и её защитников, обиды и память войн. */
class WarDecisionTest {

    /** Кубик выпадает всегда: миллион миллионных на цель; теснота, силы, земля и память не в счёт. */
    private static final WarDecision.Weights CERTAIN = weights(1_000_000, 0, 0, 0, 0);

    /**
     * Числа, где в счёт идут только заданные множители: доля OCN, земля, степень отношения сил, обида; остальное
     * нейтрально, кроме сделок: сорвать сделку такие числа не дают вовсе (boundPercent 0).
     */
    private static WarDecision.Weights weights(int chance, int minCitiesPercent, int landPercent, int oddsPower,
                                               int grudgePercent) {
        return new WarDecision.Weights(true, chance, minCitiesPercent, landPercent, 8, 0, oddsPower, 400, 30,
                grudgePercent, 0, 0, 50, 0, 100, 1, 100, 0, 0, oddsPower, 0, 0, 0, 12, 0);
    }

    /** Двое на материке заготовки ИИ; оптимум городов — {@code optimal} (ноль — не задан). */
    private static World neighbours(AiFixture fixture, int optimal) {
        World world = optimal == 0 ? fixture.world() : new World(fixture.world().map(),
                fixture.world().rules().withOptimalCities(optimal), fixture.units, fixture.techs, fixture.civs,
                fixture.buildings);
        CityRules.place(world, 0, fixture.at(10, 10), 1, "Home", true);
        CityRules.place(world, 1, fixture.at(30, 10), 1, "Neighbour", true);
        world.setContact(0, 1);
        return world;
    }

    /** Заготовка дипломатии, где все могут подписать пакт: национализм и посольства у всех. */
    private static World diplomats(DiplomacyFixture fixture) {
        World world = fixture.acquainted();
        for (int player = 0; player < fixture.players; player++) {
            world.learn(player, DiplomacyFixture.NATIONALISM);
            for (int other = 0; other < fixture.players; other++) {
                if (other != player) {
                    world.setEmbassy(player, other);
                }
            }
        }
        return world;
    }

    private static void pact(World world, int first, int second) {
        assertThat(DealRules.sign(world, first, second, new long[] {DealRules.item(DealRules.Kind.MPP, first)}))
                .isEqualTo(DealRules.Offer.OK);
    }

    @Test
    void freeLandLowersTheChanceButDoesNotForbidWar() {
        AiFixture fixture = new AiFixture();
        World world = neighbours(fixture, 0);
        assertThat(WarDecision.freeLand(world, 0)).isTrue();
        int sites = WarDecision.freeSites(world, 0, 8);
        assertThat(sites).isPositive();

        // Земля не в счёт — шанс полный; в счёт — 1 / (1 + 3 × места / города), город один.
        assertThat(WarDecision.chance(world, 0, 1, weights(1_000_000, 0, 0, 0, 0))).isEqualTo(1_000_000);
        assertThat(WarDecision.chance(world, 0, 1, weights(1_000_000, 0, 300, 0, 0)))
                .isPositive().isEqualTo(Math.round(1_000_000 * (1 / (1 + 3.0 * sites))));
        // Без кубика (так ходят тесты замыслов) — война с любым.
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), WarDecision.Weights.NO_DICE))
                .isEqualTo(WarPlanner.ANY_RIVAL);
    }

    @Test
    void smallEmpireStartsNoWar() {
        // Город один: при OCN 8 и 4 это не больше 25 % — войны нет; при OCN 3 — уже больше.
        WarDecision.Weights quarter = weights(1_000_000, 25, 0, 0, 0);
        assertThat(WarDecision.chance(neighbours(new AiFixture(), 8), 0, 1, quarter)).isZero();
        assertThat(WarDecision.chance(neighbours(new AiFixture(), 4), 0, 1, quarter)).isZero();
        assertThat(WarDecision.ready(neighbours(new AiFixture(), 4), 0)).isFalse();
        assertThat(WarDecision.chance(neighbours(new AiFixture(), 3), 0, 1, quarter)).isEqualTo(1_000_000);
        // OCN не задан — ворот нет.
        assertThat(WarDecision.chance(neighbours(new AiFixture(), 0), 0, 1, quarter)).isEqualTo(1_000_000);

        // Кому основывать города нечем (как в «Napoleonic Europe»), тот мал навсегда: ворота не действуют.
        DiplomacyFixture napoleonic = new DiplomacyFixture();
        napoleonic.optimalCities = 100;
        assertThat(WarDecision.rival(napoleonic.acquainted(), 0, new SplittableRandom(1), quarter)).isEqualTo(1);
    }

    @Test
    void landIsNotFreeForThoseWhoCannotFoundCities() {
        // В правилах заготовки дипломатии поселенца нет, как в сценарии «Napoleonic Europe».
        World world = new DiplomacyFixture().acquainted();

        assertThat(WarDecision.freeLand(world, 0)).isFalse();
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(1);
    }

    @Test
    void landTooCloseOrAcrossTheWaterIsNotFree() {
        AiFixture fixture = new AiFixture();
        // Море, а в нём островок города (клетка и соседи — к ним город не поставить) и большой остров неподалёку.
        java.util.Arrays.fill(fixture.ground, AiFixture.COAST);
        int home = fixture.at(20, 20);
        fixture.ground[home] = AiFixture.GRASSLAND;
        int[] near = new int[9];
        int count = fixture.grid.area(home, 1, near);
        for (int i = 0; i < count; i++) {
            fixture.ground[near[i]] = AiFixture.GRASSLAND;
        }
        int[] island = new int[25];
        count = fixture.grid.area(fixture.at(30, 20), 2, island);
        for (int i = 0; i < count; i++) {
            fixture.ground[island[i]] = AiFixture.GRASSLAND;
        }
        World world = fixture.world();
        CityRules.place(world, 0, home, 1, "Home", true);
        assertThat(fixture.grid.distance(home, fixture.at(30, 20)))
                .isLessThanOrEqualTo(ProductionPlanner.Weights.DEFAULT.settleRadius());

        assertThat(WarDecision.freeSites(world, 0, Integer.MAX_VALUE)).isZero();
        assertThat(WarDecision.freeLand(world, 0)).isFalse();
    }

    @Test
    void aggressionScalesTheChanceToPlotWarAsInTheOriginal() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        fixture.civs = new CivDef[] {civ("zulus", 2), civ("india", -2), civ("america", 0)};
        World world = fixture.acquainted();
        WarDecision.Weights weights = WarDecision.Weights.DEFAULT;

        // В Civ3 — 1 из (12 − 2 × агрессивность): против средней 12/8 у самой агрессивной и 12/16 у миролюбивой.
        assertThat(StandardWarFactor.TEMPER.readiness(new WarFactor.Situation(world, 0, weights))).isEqualTo(1.5);
        assertThat(StandardWarFactor.TEMPER.readiness(new WarFactor.Situation(world, 1, weights))).isEqualTo(0.75);
        assertThat(StandardWarFactor.TEMPER.readiness(new WarFactor.Situation(world, 2, weights))).isEqualTo(1.0);
        // Без шага агрессивность не в счёт.
        assertThat(StandardWarFactor.TEMPER.readiness(new WarFactor.Situation(world, 0, WarDecision.Weights.NO_DICE)))
                .isEqualTo(1.0);
    }

    private static CivDef civ(String id, int aggression) {
        return new CivDef(id, id, id, id, Set.of(), List.of(), List.of(), null, null, null, aggression);
    }

    @Test
    void dealsWithTheTargetMakeWarRareButDoNotForbidIt() {
        World world = new DiplomacyFixture().acquainted();
        assertThat(DealRules.sign(world, 0, 1,
                new long[] {DealRules.item(DealRules.Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)}))
                .isEqualTo(DealRules.Offer.OK);
        WarDecision.Weights weights = WarDecision.Weights.DEFAULT;
        WarFactor.Situation situation = new WarFactor.Situation(world, 0, weights);

        // Одна сделка в сроке — сотая доля (boundPercent 1); без сделок — единица.
        assertThat(StandardWarFactor.BOUND.appeal(situation, 1)).isCloseTo(0.01, within(1e-12));
        assertThat(StandardWarFactor.BOUND.appeal(situation, 2)).isEqualTo(1.0);
        // Срок вышел — сделка больше не держит.
        for (int turn = 0; turn < DiplomacyFixture.DIPLOMACY.dealTurns(); turn++) {
            world.advanceTurn();
        }
        assertThat(StandardWarFactor.BOUND.appeal(new WarFactor.Situation(world, 0, weights), 1)).isEqualTo(1.0);
    }

    @Test
    void noSecondWarAndNoWarAgainstPartners() {
        World world = new DiplomacyFixture().acquainted();
        DiplomacyRules.declareWar(world, 0, 2);

        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(World.NONE);
        DiplomacyRules.makePeace(world, 0, 2);
        assertThat(DealRules.sign(world, 0, 1,
                new long[] {DealRules.item(DealRules.Kind.GOLD_PER_TURN, 0, DealRules.NO_ARG, 1)}))
                .isEqualTo(DealRules.Offer.OK);
        // С партнёром по сделке, не отслужившей срок, войны не начинают (здесь сорвать сделку числа не дают вовсе).
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(2);
    }

    @Test
    void strongerTargetIsLessLikely() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        World world = fixture.acquainted();
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(8, 30));
        for (int i = 0; i < 4; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        }
        WarDecision.Weights odds = weights(20_000, 0, 0, 2, 10);

        long weak = WarDecision.chance(world, 0, 2, odds);
        long strong = WarDecision.chance(world, 0, 1, odds);
        assertThat(strong).isPositive().isLessThan(weak);
        // Вдвое против вдвое сильнейшего: квадрат отношения сил — четверть шанса против равного.
        assertThat(strong).isEqualTo(odds.chancePerMillion() / 4);
        assertThat(weak).isEqualTo(odds.chancePerMillion() * 4);
    }

    @Test
    void protectorsOfTheTargetCountInTheOdds() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        World world = diplomats(fixture);
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(8, 30));
        WarDecision.Weights odds = weights(20_000, 0, 0, 2, 0);
        assertThat(WarDecision.chance(world, 0, 2, odds)).isEqualTo(odds.chancePerMillion() * 4);

        // Пакт 1–2: напав на второго, придётся воевать и с первым — силы уже равны.
        pact(world, 1, 2);
        assertThat(DiplomacyRules.defends(world, 1, 0, 2)).isTrue();
        assertThat(WarDecision.chance(world, 0, 2, odds)).isEqualTo(odds.chancePerMillion());
    }

    @Test
    void noWarOnTheProtectorOfAFriend() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        World world = diplomats(fixture);
        // 0 и 1 защищают друг друга, 1 и 2 — тоже: напав на 2, игрок 0 получил бы войну со своим защитником.
        pact(world, 0, 1);
        pact(world, 1, 2);

        assertThat(WarDecision.chance(world, 0, 2, CERTAIN)).isZero();
        // По стандартным числам — не запрет, а сотая доля за сорванный пакт.
        assertThat(StandardWarFactor.PACTS.appeal(new WarFactor.Situation(world, 0, WarDecision.Weights.DEFAULT), 2))
                .isCloseTo(0.01, within(1e-12));
        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN)).isEqualTo(World.NONE);
        // Сам игрок 1 связан с обоими — ему тоже не с кем; у игрока 2 запрет только на 1.
        assertThat(WarDecision.chance(world, 2, 0, CERTAIN)).isZero();
    }

    @Test
    void heldCitiesCallForRevanche() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        World world = fixture.acquainted();
        int taken = CityRules.place(world, 1, fixture.at(20, 20), 1, "Taken", true);
        world.setCityLoot(taken, 0, 0);
        WarFactor.Situation situation = new WarFactor.Situation(world, 0, WarDecision.Weights.DEFAULT);

        // Отнятых городов у первого столько же, сколько своих у игрока, — шанс вдвое (revanchePercent 100).
        assertThat(WarRules.citiesTakenHeld(world, 1, 0)).isEqualTo(1);
        assertThat(StandardWarFactor.REVANCHE.appeal(situation, 1)).isEqualTo(2.0);
        assertThat(StandardWarFactor.REVANCHE.appeal(situation, 2)).isEqualTo(1.0);
    }

    @Test
    void pastWarsAreRememberedAndFade() {
        World world = new DiplomacyFixture().acquainted();
        DiplomacyRules.declareWar(world, 0, 1);
        WarRules.cityCaptured(world, 1, 0);
        WarRules.cityCaptured(world, 1, 0);
        DiplomacyRules.makePeace(world, 0, 1);
        assertThat(WarRules.warsEver(world, 0, 1)).isEqualTo(1);
        assertThat(WarRules.capturesEver(world, 1, 0)).isEqualTo(2);
        assertThat(WarRules.peaceTurn(world, 1, 0)).isEqualTo(world.turn());

        // Опыт ±2/3 по городам, preyPercent 50: битый опасается, бивший смелеет.
        WarDecision.Weights weights = WarDecision.Weights.DEFAULT;
        WarFactor.Situation beaten = new WarFactor.Situation(world, 0, weights);
        WarFactor.Situation victor = new WarFactor.Situation(world, 1, weights);
        assertThat(StandardWarFactor.HISTORY.appeal(beaten, 1)).isCloseTo(1 - 1 / 3.0, within(1e-9));
        assertThat(StandardWarFactor.HISTORY.appeal(victor, 0)).isCloseTo(1 + 1 / 3.0, within(1e-9));
        assertThat(StandardWarFactor.HISTORY.appeal(beaten, 2)).isEqualTo(1.0);

        // Через memoryTurns ходов память остыла в e раз.
        for (int turn = 0; turn < weights.memoryTurns(); turn++) {
            world.advanceTurn();
        }
        assertThat(StandardWarFactor.HISTORY.appeal(new WarFactor.Situation(world, 0, weights), 1))
                .isCloseTo(1 - 1 / 3.0 * Math.exp(-1), within(1e-9));

        // Новая война начинает свой счёт заново, а история остаётся.
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(world.warCaptures(1, 0)).isZero();
        assertThat(WarRules.capturesEver(world, 1, 0)).isEqualTo(2);
        assertThat(WarRules.warsEver(world, 1, 0)).isEqualTo(2);
    }

    @Test
    void customFactorsReplaceTheStandardSet() {
        World world = new DiplomacyFixture().acquainted();
        // Свой множитель: на игрока 1 не нападать никогда. Остальные стандартные — как были.
        WarFactor sparesOne = new WarFactor() {
            @Override
            public String name() {
                return "SPARES_ONE";
            }

            @Override
            public double appeal(WarFactor.Situation situation, int target) {
                return target == 1 ? 0 : 1;
            }
        };
        java.util.List<WarFactor> factors = new java.util.ArrayList<>(StandardWarFactor.ATTACK);
        factors.add(sparesOne);

        assertThat(WarDecision.rival(world, 0, new SplittableRandom(1), CERTAIN, factors)).isEqualTo(2);
        assertThat(WarDecision.explain(world, 0, CERTAIN, factors)).contains("| 1: SPARES_ONE=0.0");
    }

    @Test
    void damageIsRememberedForever() {
        World world = new DiplomacyFixture().acquainted();
        DiplomacyRules.declareWar(world, 1, 0);
        // Первый взял у нулевого город, разрушил другой и убил восемь его юнитов.
        WarRules.cityCaptured(world, 1, 0);
        WarRules.cityRazed(world, 1, 0);
        for (int i = 0; i < 8; i++) {
            world.addWarKill(1, 0);
        }
        DiplomacyRules.makePeace(world, 1, 0);
        for (int turn = 0; turn < 500; turn++) {
            world.advanceTurn();
        }
        WarFactor.Situation situation = new WarFactor.Situation(world, 0, WarDecision.Weights.DEFAULT);

        // Ущерб в городах: 1 + 1,5 + 8 / 8 = 3,5 при одном своём городе; damagePercent 100. Через 500 ходов — тот же.
        assertThat(StandardWarFactor.DAMAGE.appeal(situation, 1)).isCloseTo(1 + 3.5, within(1e-9));
        assertThat(StandardWarFactor.DAMAGE.appeal(situation, 2)).isEqualTo(1.0);
        // Обидчик своего ущерба не помнит.
        assertThat(StandardWarFactor.DAMAGE.appeal(new WarFactor.Situation(world, 1, WarDecision.Weights.DEFAULT), 0))
                .isEqualTo(1.0);
    }

    @Test
    void weakJoinAgainstTheStrongTheyFought() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        fixture.players = 4;
        World world = fixture.acquainted();
        // Первый — сильнейший: шесть воинов против одного у каждого из остальных.
        for (int i = 0; i < 6; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
        }
        world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(8, 30));
        world.addUnit(DiplomacyFixture.WARRIOR, 3, fixture.at(30, 30));
        // Первый когда-то воевал с третьим и взял у него город; теперь второй воюет с первым.
        DiplomacyRules.declareWar(world, 1, 3);
        WarRules.cityCaptured(world, 1, 3);
        DiplomacyRules.makePeace(world, 1, 3);
        DiplomacyRules.declareWar(world, 2, 1);
        MilitaryPower power = new MilitaryPower(world, 100, 100);

        WarFactor.Situation stranger = new WarFactor.Situation(world, 0, WarDecision.Weights.DEFAULT, power);
        WarFactor.Situation victim = new WarFactor.Situation(world, 3, WarDecision.Weights.DEFAULT, power);
        // Силы для союза: свой воин и воин второго против шести — 33 % (проценты целые), в первой степени; в одиночку —
        // 16 %, в квадрате.
        assertThat(StandardWarFactor.ALLIED_ODDS.appeal(stranger, 1)).isCloseTo(0.33, within(1e-9));
        assertThat(StandardWarFactor.ODDS.appeal(stranger, 1)).isCloseTo(0.16 * 0.16, within(1e-9));
        // Доля первого — 6 из 9 на четверых: вдвое с третью выше средней, в квадрате.
        assertThat(StandardWarFactor.DOMINANCE.appeal(stranger, 1)).isCloseTo(Math.pow(6.0 * 4 / 9, 2), within(1e-9));
        // С первым не воевал — чужая ссора; третий воевал.
        assertThat(StandardWarFactor.STRANGER.appeal(stranger, 1)).isEqualTo(0.5);
        assertThat(StandardWarFactor.STRANGER.appeal(victim, 1)).isEqualTo(1.0);

        // Битый первым вступает охотнее того, с кем первый не ссорился.
        assertThat(WarDecision.willingness(world, 3, 1, power))
                .isGreaterThan(WarDecision.willingness(world, 0, 1, power));
        // Уже воюющий в чужую войну не вступает.
        DiplomacyRules.declareWar(world, 0, 3);
        assertThat(WarDecision.willingness(world, 0, 1, power)).isZero();
    }

    @Test
    void nobodyGangsUpOnTheWeak() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        fixture.players = 4;
        World world = fixture.acquainted();
        // Нулевой — сильнейший: шесть воинов; первый и второй — по два; третий — один.
        for (int i = 0; i < 6; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 0, fixture.at(8, 8));
        }
        for (int i = 0; i < 2; i++) {
            world.addUnit(DiplomacyFixture.WARRIOR, 1, fixture.at(30, 8));
            world.addUnit(DiplomacyFixture.WARRIOR, 2, fixture.at(8, 30));
        }
        world.addUnit(DiplomacyFixture.WARRIOR, 3, fixture.at(30, 30));
        MilitaryPower power = new MilitaryPower(world, 100, 100);

        // Сильнейший напал на слабейшего: второй в эту войну вступать не хочет (меньше единицы — просит плату).
        DiplomacyRules.declareWar(world, 0, 3);
        double onTheWeak = WarDecision.willingness(world, 2, 3, power);
        assertThat(onTheWeak).isLessThan(1);
        // Слабейший сам напал на сильнейшего: второй вступает против сильнейшего охотно, хотя силы коалиции меньше.
        DiplomacyRules.makePeace(world, 0, 3);
        DiplomacyRules.declareWar(world, 3, 0);
        assertThat(WarDecision.willingness(world, 2, 0, power)).isGreaterThan(1).isGreaterThan(onTheWeak * 4);
    }

    @Test
    void formerAlliesFightLess() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        fixture.players = 3;
        World world = fixture.acquainted();
        world.setEmbassy(0, 1);
        world.setEmbassy(1, 0);
        WarFactor.Situation situation = new WarFactor.Situation(world, 0, WarDecision.Weights.DEFAULT);
        assertThat(StandardWarFactor.COMRADES.appeal(situation, 1)).isEqualTo(1.0);

        // Нулевой и первой союзом вступили против второго; потом все помирились, союз кончился.
        DiplomacyRules.declareWar(world, 0, 2);
        assertThat(DealRules.sign(world, 0, 1, new long[] {DealRules.item(DealRules.Kind.ALLIANCE, 1, 2, 0)}))
                .isEqualTo(DealRules.Offer.OK);
        assertThat(world.atWar(1, 2)).isTrue();
        DiplomacyRules.makePeace(world, 0, 2);
        DiplomacyRules.makePeace(world, 1, 2);
        for (int turn = 0; turn < 500; turn++) {
            world.advanceTurn();
        }

        // Память не тает: один союз — четверть шанса (comradePercent 300), в обе стороны; против второго — как было.
        assertThat(WarRules.alliancesEver(world, 0, 1)).isEqualTo(1);
        assertThat(StandardWarFactor.COMRADES.appeal(situation, 1)).isCloseTo(0.25, within(1e-9));
        assertThat(StandardWarFactor.COMRADES.appeal(new WarFactor.Situation(world, 1, WarDecision.Weights.DEFAULT),
                0)).isCloseTo(0.25, within(1e-9));
        assertThat(StandardWarFactor.COMRADES.appeal(situation, 2)).isEqualTo(1.0);
    }

    @Test
    void peaceAndTradeAreRemembered() {
        DiplomacyFixture fixture = new DiplomacyFixture();
        fixture.players = 3;
        World world = fixture.acquainted();
        world.setEmbassy(0, 1);
        world.setEmbassy(1, 0);
        world.setPlayerGold(0, 100);
        world.setPlayerGold(1, 100);
        WarFactor.Situation situation = new WarFactor.Situation(world, 0, WarDecision.Weights.DEFAULT);
        assertThat(StandardWarFactor.TREATIES.appeal(situation, 1)).isEqualTo(1.0);
        assertThat(StandardWarFactor.PARTNERS.appeal(situation, 1)).isEqualTo(1.0);

        // Война и мир сделкой; потом три обмена золотом. Подарок в одну сторону — не обмен.
        DiplomacyRules.declareWar(world, 0, 1);
        assertThat(DealRules.sign(world, 0, 1, new long[] {DealRules.item(DealRules.Kind.PEACE, 0)}))
                .isEqualTo(DealRules.Offer.OK);
        long[] swap = {DealRules.item(DealRules.Kind.GOLD, 0, 0, 1), DealRules.item(DealRules.Kind.GOLD, 1, 0, 1)};
        for (int i = 0; i < 3; i++) {
            assertThat(DealRules.sign(world, 0, 1, swap)).isEqualTo(DealRules.Offer.OK);
        }
        assertThat(DealRules.sign(world, 0, 1, new long[] {DealRules.item(DealRules.Kind.GOLD, 0, 0, 1)}))
                .isEqualTo(DealRules.Offer.OK);
        for (int turn = 0; turn < 500; turn++) {
            world.advanceTurn();
        }

        // Один мир — половина (peacePercent 100); три обмена — 1 / (1 + ½ × log₂ 4) = ½ (tradePercent 50). Не тает.
        assertThat(WarRules.peacesEver(world, 0, 1)).isEqualTo(1);
        assertThat(WarRules.tradesEver(world, 0, 1)).isEqualTo(3);
        assertThat(StandardWarFactor.TREATIES.appeal(situation, 1)).isCloseTo(0.5, within(1e-9));
        assertThat(StandardWarFactor.PARTNERS.appeal(situation, 1)).isCloseTo(0.5, within(1e-9));
        assertThat(StandardWarFactor.PARTNERS.appeal(new WarFactor.Situation(world, 1, WarDecision.Weights.DEFAULT),
                0)).isCloseTo(0.5, within(1e-9));
        assertThat(StandardWarFactor.TREATIES.appeal(situation, 2)).isEqualTo(1.0);
        assertThat(WarRules.tradesEver(world, 0, 2)).isZero();
    }
}
