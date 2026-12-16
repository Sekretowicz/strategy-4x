package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.MoveCost;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Правила юнитов: куда юнит может шагнуть, сколько это стоит, как он основывает город, и что
 * происходит в конце хода. На клетку с чужими юнитами зайти нельзя — на неё нападают
 * ({@link CombatRules}); чужой город без защитников сухопутный боевой юнит занимает, просто войдя.
 *
 * <p>Постоянные приказы ({@link UnitOrder}) юнит выполняет сам: укрепившийся и часовой стоят,
 * идущий к цели ({@link #goTo}) и тянущий дорогу ({@link #route}) продолжают путь в начале каждого
 * хода. Шаг, нападение и новая команда прежний приказ отменяют.
 *
 * <p>Проверки — чистые функции от состояния мира; мир меняют {@link #move}, {@link #moveToward},
 * команды юнита и {@link #endTurn}, вызывать их можно только последовательно.
 */
public final class UnitRules {

    /** Юнит ходит по воде, а не по суше. */
    public static final String TAG_SEA = UnitDef.TAG_SEA;
    /** Юнит летает: рельеф ему не мешает. */
    public static final String TAG_AIR = UnitDef.TAG_AIR;
    /** Юнит умеет основать город, исчезая при этом. */
    public static final String TAG_FOUNDS_CITY = "founds_city";

    /**
     * Юнита можно строить в городах. Пока технологий нет, метку ставит тот, кто готовит данные:
     * импорт Civ3 — тем, кому в оригинале не нужна технология. Появятся технологии — метку сменит
     * требование.
     */
    public static final String TAG_BUILDABLE = "buildable";
    /** Юнит умеет разорять улучшения клетки, на которой стоит. */
    public static final String TAG_PILLAGE = "pillage";
    /** Сухопутный юнит умеет нападать с борта корабля на сушу (морская пехота), см. {@link TransportRules}. */
    public static final String TAG_AMPHIBIOUS = "amphibious";
    /** Юнит умеет влиться в свой город жителями (сколько — его цена в жителях). */
    public static final String TAG_JOINS_CITY = "joins_city";
    /** Устаревший юнит можно улучшить до типа из его цепочки {@code upgradesTo} («Upgrade Unit» в Civ3). */
    public static final String TAG_UPGRADES = "upgrades";

    /** Почему юнит не может разорить клетку; {@link #OK} — может. */
    public enum Pillage {
        OK,
        NO_UNIT,
        /** Юнит этого не умеет. */
        CANNOT,
        /** На клетке нечего разорять: улучшений нет или здесь город. */
        NOTHING,
        NO_MOVES
    }

    /** Почему юнит не может влиться в город; {@link #OK} — может. */
    public enum Join {
        OK,
        NO_UNIT,
        /** Юнит этого не умеет. */
        CANNOT,
        /** Юнит стоит не в своём городе. */
        NO_CITY,
        /** Город больше не вместит: нужен акведук или больница. */
        FULL
    }

    /** Почему юнит не может улучшиться; {@link #OK} — может. */
    public enum Upgrade {
        OK,
        NO_UNIT,
        /** Юнит этого не умеет или улучшаться ему не во что. */
        CANNOT,
        /** Юнит стоит не в своём городе. */
        NO_CITY,
        /** В городе нет постройки для юнитов этой стихии: казарм, гавани, аэропорта. */
        NO_FACILITY,
        /** Ни один тип дальше по цепочке городу не доступен: нет технологии или ресурса. */
        NOT_OBSOLETE,
        NO_MOVES,
        NO_GOLD
    }

    /** Почему юнит не может сделать шаг; {@link #OK} — может. */
    public enum Move {
        OK,
        /** Такого юнита нет. */
        NO_UNIT,
        /** Клетка не соседняя. */
        NOT_ADJACENT,
        /** В этом ходу очков движения не осталось. */
        NO_MOVES,
        /** Рельеф не для этого юнита: вода для сухопутного, суша для корабля, непроходимое. */
        TERRAIN,
        /** На клетке чужие юниты или чужой город, который этот юнит занять не может. */
        FOREIGN
    }

    private UnitRules() {
    }

    /**
     * Может ли юнит вообще стоять на клетке, без оглядки на расстояние и очки движения. Самолёт — только
     * на базе или на своём авианосце ({@link AirRules#canLand}).
     * Корабль может зайти в свой город на берегу. Чужой город без юнитов открыт для того, кто
     * способен его занять, см. {@link #canCapture}. Сухопутный может встать на воду, где его возьмёт
     * на борт свой корабль ({@link TransportRules#transportFor}).
     */
    public static Move canStand(World world, int unit, int tile) {
        WorldMap map = world.map();
        int owner = world.units().owner(unit);
        int city = world.cityAt(tile);
        if (city != World.NONE && world.cities().owner(city) != owner && !canCapture(world, unit, tile)) {
            return Move.FOREIGN;
        }
        if (world.units().air(unit)) {
            // Самолёт стоит только на базе (свой город, аэродром) или на своём авианосце (AirRules).
            return AirRules.canLand(world, unit, tile) ? Move.OK : Move.TERRAIN;
        }
        boolean sea = world.units().sea(unit);
        boolean ownCity = city != World.NONE && world.cities().owner(city) == owner;
        boolean boards = !sea && map.isWater(tile) && TransportRules.transportFor(world, unit, tile) != World.NONE;
        if (map.isWater(tile) != sea && !(sea && ownCity) && !boards || !sea && !boards && map.impassable(tile)) {
            return Move.TERRAIN;
        }
        int other = world.units().firstAt(tile);
        if (other != World.NONE && world.units().owner(other) != owner) {
            return Move.FOREIGN;
        }
        return Move.OK;
    }

    /**
     * Может ли юнит занять город на клетке: город чужой, юнитов в нём нет, а сам юнит —
     * сухопутный и умеет нападать. Варвары городов не занимают; не занять и город того, с кем мир
     * зафиксирован сценарием.
     */
    public static boolean canCapture(World world, int unit, int tile) {
        int city = world.cityAt(tile);
        UnitDef def = world.units().def(unit);
        return city != World.NONE && world.cities().owner(city) != world.units().owner(unit)
                && world.units().owner(unit) != world.barbarianPlayer()
                && !DiplomacyRules.lockedPeace(world, world.units().owner(unit), world.cities().owner(city))
                && world.units().firstAt(tile) == World.NONE && def.attack() > 0
                && world.units().land(unit);
    }

    /**
     * Занял бы юнит шагом на клетку город того, с кем мир ({@link #canCapture}): такой шаг объявляет войну. Пути и
     * походы по ним через такой город не идут — война мимоходом, по дороге к другой цели, не начинается; занять его
     * можно только шагом прямо в него или путём, который в нём кончается (но не приказом идти: тот исполняется вслепую).
     */
    public static boolean seizesInPeace(World world, int unit, int tile) {
        return canCapture(world, unit, tile)
                && !DiplomacyRules.atWar(world, world.units().owner(unit), world.cities().owner(world.cityAt(tile)));
    }

    /** Может ли юнит прямо сейчас шагнуть на соседнюю клетку. */
    public static Move canMove(World world, int unit, int tile) {
        if (!world.units().exists(unit)) {
            return Move.NO_UNIT;
        }
        if (world.map().grid().distance(world.units().tile(unit), tile) != 1) {
            return Move.NOT_ADJACENT;
        }
        if (world.units().moves(unit) <= 0) {
            return Move.NO_MOVES;
        }
        return canStand(world, unit, tile);
    }

    /**
     * Шаг на соседнюю клетку. Стоит столько очков движения, сколько стоит вход на клетку; если
     * очков осталось меньше, шаг всё равно делается и забирает остаток — как в Civ3. Шаг в чужой
     * город без защитников занимает его, шаг в лагерь варваров без защитников — разоряет лагерь.
     *
     * @return {@link Move#OK}, если юнит шагнул; иначе причина отказа, и ничего не меняется
     */
    public static Move move(World world, int unit, int tile) {
        Move verdict = canMove(world, unit, tile);
        if (verdict == Move.OK) {
            if (canCapture(world, unit, tile)) {
                // Захват города у того, с кем мир, — объявление войны.
                DiplomacyRules.provoke(world, world.units().owner(unit), world.cities().owner(world.cityAt(tile)));
                CityTransfer.capture(world, world.cityAt(tile), world.units().owner(unit));
            }
            int cost = stepCost(world, unit, world.units().tile(unit), tile);
            // Ушёл с клетки — работу на ней бросил; укрепившийся и часовой, сойдя с места, уже не они.
            world.units().setJob(unit, 0);
            int order = world.units().order(unit);
            if (order == UnitOrder.FORTIFY.ordinal() || order == UnitOrder.SENTRY.ordinal()) {
                wake(world, unit);
            }
            // Корабль везёт груз с собой; сухопутный на воде садится на корабль, на суше — сходит.
            TransportRules.relocate(world, unit, tile);
            world.units().setMoves(unit, Math.max(0, world.units().moves(unit) - cost));
            BarbarianRules.disperse(world, unit);
            WorkRules.overrun(world, unit);
        }
        return verdict;
    }

    // ---- Постоянные приказы

    /** Отменяет приказ юнита: игрок снова распоряжается им сам. Работу на клетке юнит не бросает. */
    public static void wake(World world, int unit) {
        if (world.units().exists(unit)) {
            world.units().setOrder(unit, UnitOrder.NONE.ordinal(), World.NONE, 0);
        }
    }

    /**
     * Юнит укрепляется на своей клетке: стоит, пока его не разбудят, и получает прибавку к защите
     * ({@code GameRules.fortifyDefensePercent}). Работу, если был ею занят, бросает.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean fortify(World world, int unit) {
        return stand(world, unit, UnitOrder.FORTIFY);
    }

    /**
     * Юнит становится часовым: стоит без прибавки к защите, пока рядом не окажется чужой юнит —
     * тогда приказ снимается сам, и юнит снова ждёт игрока.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean sentry(World world, int unit) {
        return stand(world, unit, UnitOrder.SENTRY);
    }

    private static boolean stand(World world, int unit, UnitOrder order) {
        if (!world.units().exists(unit)) {
            return false;
        }
        world.units().setJob(unit, 0);
        world.units().setOrder(unit, order.ordinal(), World.NONE, 0);
        return true;
    }

    /**
     * Приказ идти к клетке: юнит идёт кратчайшим путём, сколько хватает хода, и продолжает в начале
     * следующих ходов, пока не дойдёт. На врага по этому приказу не нападает.
     *
     * @return сколько шагов сделано сразу; приказ остаётся, пока юнит не дошёл и путь есть
     */
    public static int goTo(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit)) {
            return 0;
        }
        world.units().setOrder(unit, UnitOrder.GO_TO.ordinal(), goal, 0);
        return advance(world, unit, pathfinder, scratch);
    }

    /**
     * Приказ тянуть улучшение до клетки (дорогу — «Road to»): юнит идёт к цели кратчайшим путём и
     * на каждой клетке пути, начиная со своей, делает работу, если её там ещё нет и сделать её можно.
     * Клетки, где работа не нужна или невозможна (город, вода), он просто проходит.
     *
     * @return может ли юнит эту работу вообще ({@link WorkRules.Work#OK}); иначе причина отказа, и приказ не отдан
     */
    public static WorkRules.Work route(World world, int unit, int goal, Job job, Pathfinder pathfinder,
                                       Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit)) {
            return WorkRules.Work.NO_UNIT;
        }
        WorkRules.Work able = WorkRules.able(world, unit, job);
        if (able != WorkRules.Work.OK) {
            return able;
        }
        world.units().setOrder(unit, UnitOrder.ROUTE.ordinal(), goal, job.stored());
        advance(world, unit, pathfinder, scratch);
        return WorkRules.Work.OK;
    }

    /**
     * Юнит делает то, что в этом ходу велит его приказ идти или тянуть улучшение. Приказ снимается,
     * когда выполнен или стал невыполним (пути нет, работу делать нельзя).
     *
     * @return сколько шагов сделано
     */
    public static int advance(World world, int unit, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit)) {
            return 0;
        }
        int order = world.units().order(unit);
        int goal = world.units().goal(unit);
        if (order == UnitOrder.GO_TO.ordinal()) {
            int steps = follow(world, unit, goal, pathfinder, scratch);
            // Дошёл — приказ выполнен; не сделал ни шага, хотя ход есть, — пути нет.
            if (world.units().tile(unit) == goal || steps == 0 && world.units().moves(unit) > 0) {
                wake(world, unit);
            }
            return steps;
        }
        if (order != UnitOrder.ROUTE.ordinal()) {
            return 0;
        }
        Job job = Job.of(world.units().orderJob(unit));
        int steps = 0;
        while (world.units().job(unit) == 0) {
            WorkRules.Work verdict = job == null ? WorkRules.Work.CANNOT : WorkRules.canWork(world, unit, job);
            if (verdict == WorkRules.Work.OK) {
                WorkRules.start(world, unit, job);
                break;
            }
            if (verdict == WorkRules.Work.NO_MOVES) {
                break;
            }
            if (verdict == WorkRules.Work.CANNOT || verdict == WorkRules.Work.NO_TECH
                    || verdict == WorkRules.Work.NO_RESOURCE) {
                wake(world, unit);
                break;
            }
            // Железную дорогу тянут и там, где дороги ещё нет: сначала кладётся она.
            if (verdict == WorkRules.Work.NO_ROAD && WorkRules.start(world, unit, Job.ROAD) == WorkRules.Work.OK) {
                break;
            }
            // Здесь работа уже сделана или невозможна: идём дальше.
            if (world.units().tile(unit) == goal) {
                wake(world, unit);
                break;
            }
            int[] path = path(world, unit, goal, pathfinder, scratch);
            if (path.length < 2 || move(world, unit, path[1]) != Move.OK) {
                if (world.units().moves(unit) > 0) {
                    wake(world, unit);
                }
                break;
            }
            steps++;
        }
        return steps;
    }

    /**
     * Очки движения юнита в начале хода (мелкие): из типа, а кораблю — с прибавкой чудес владельца
     * ({@link Stat#SHIP_MOVES}: Магеллан, Великий маяк).
     */
    public static int fullMoves(World world, int unit) {
        UnitDef def = world.units().def(unit);
        int owner = world.units().owner(unit);
        int bonus = def.tags().contains(TAG_SEA) && owner < world.playerCount()
                ? BuildingRules.empireFlat(world, owner, Stat.SHIP_MOVES) : 0;
        return (def.moves() + bonus) * world.moveScale();
    }

    /**
     * На каком ходу, считая нынешний первым, юнит дойдёт до конца пути.
     *
     * @param path путь от клетки юнита, как его выдаёт {@link #path}
     * @return 1 — дойдёт в этом ходу; 0 — путь пуст
     */
    public static int turnsToReach(World world, int unit, int[] path) {
        if (path.length == 0) {
            return 0;
        }
        int full = fullMoves(world, unit);
        int moves = world.units().moves(unit);
        int turns = 1;
        for (int i = 1; i < path.length; i++) {
            if (moves <= 0) {
                turns++;
                moves = full;
            }
            moves -= stepCost(world, unit, path[i - 1], path[i]);
        }
        return turns;
    }

    // ---- Разовые команды

    /** Может ли юнит разорить клетку, на которой стоит. */
    public static Pillage canPillage(World world, int unit) {
        if (!world.units().exists(unit)) {
            return Pillage.NO_UNIT;
        }
        if (!world.units().def(unit).tags().contains(TAG_PILLAGE)) {
            return Pillage.CANNOT;
        }
        int tile = world.units().tile(unit);
        if (world.tileImprovements(tile) == 0 || world.cityAt(tile) != World.NONE) {
            return Pillage.NOTHING;
        }
        return world.units().moves(unit) <= 0 ? Pillage.NO_MOVES : Pillage.OK;
    }

    /**
     * Юнит разоряет клетку, на которой стоит: за раз пропадает одно улучшение — сначала сооружение
     * (крепость), потом возделанное поле (шахта, орошение), последней дорога. Стоит одно очко движения.
     *
     * @return {@link Pillage#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Pillage pillage(World world, int unit) {
        Pillage verdict = canPillage(world, unit);
        if (verdict != Pillage.OK) {
            return verdict;
        }
        int tile = world.units().tile(unit);
        world.setTileImprovements(tile, Job.pillaged(world.tileImprovements(tile)));
        if (!Job.COLONY.in(world.tileImprovements(tile))) {
            WorkRules.dropColony(world, tile);
        }
        world.units().setMoves(unit, Math.max(0, world.units().moves(unit) - world.moveScale()));
        wake(world, unit);
        return Pillage.OK;
    }

    /** Может ли юнит влиться в город, в котором стоит. */
    public static Join canJoinCity(World world, int unit) {
        if (!world.units().exists(unit)) {
            return Join.NO_UNIT;
        }
        UnitDef def = world.units().def(unit);
        if (!def.tags().contains(TAG_JOINS_CITY) || def.populationCost() <= 0) {
            return Join.CANNOT;
        }
        int city = world.cityAt(world.units().tile(unit));
        if (city == World.NONE || world.cities().owner(city) != world.units().owner(unit)) {
            return Join.NO_CITY;
        }
        return world.cities().population(city) + def.populationCost() > BuildingRules.maxPopulation(world, city)
                ? Join.FULL : Join.OK;
    }

    /**
     * Юнит вливается в свой город: город прибавляет столько жителей, сколько юнит стоил, новые
     * жители расставляются по клеткам, юнит исчезает.
     *
     * @return {@link Join#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Join joinCity(World world, int unit) {
        Join verdict = canJoinCity(world, unit);
        if (verdict != Join.OK) {
            return verdict;
        }
        int city = world.cityAt(world.units().tile(unit));
        // Новые жители — той же национальности, что и юнит: захваченный рабочий остаётся чужим и в городе.
        world.cities().addCitizens(city, world.units().nation(unit), world.units().def(unit).populationCost());
        world.removeUnit(unit);
        CityWorkers.assignWorkers(world, city);
        return Join.OK;
    }

    /**
     * Во что улучшится юнит в своём городе: как в Civ3, через всю цепочку {@code upgradesTo} до последнего типа,
     * который город мог бы строить (технология, ресурсы до города, тип положен цивилизации); недоступные звенья
     * (чужой уникальный юнит) пропускаются. {@link World#NONE} — некуда или юнит не в своём городе.
     */
    public static int upgradeTarget(World world, int unit) {
        return upgradeTarget(world, unit, world.cityAt(world.units().tile(unit)));
    }

    /** Во что улучшился бы юнит, приди он в город {@code city} игрока: {@link #upgradeTarget} без казны и хода. */
    public static int upgradeTarget(World world, int unit, int city) {
        if (city == World.NONE || world.cities().owner(city) != world.units().owner(unit)) {
            return World.NONE;
        }
        int target = World.NONE;
        // Цепочка не длиннее числа типов: защита от круга в данных.
        int next = world.unitTypeUpgrade(world.units().type(unit));
        for (int guard = world.unitTypes().size(); next != World.NONE && guard > 0; guard--) {
            if (CityProduction.canBuildIgnoringUpgrades(world, city, next) == CityProduction.Build.OK) {
                target = next;
            }
            next = world.unitTypeUpgrade(next);
        }
        return target;
    }

    /**
     * Сколько золота стоит улучшить юнит до типа {@code target}: разница в цене типов в щитах, умноженная на
     * {@code GameRules.upgradeGoldPerShield}; с чудом {@link BuildingDef#TAG_HALF_UPGRADE_COST} — вдвое меньше.
     */
    public static int upgradeCost(World world, int unit, int target) {
        int shields = Math.max(0, world.unitTypes().get(target).cost() - world.units().def(unit).cost());
        int gold = shields * world.rules().upgradeGoldPerShield();
        return BuildingRules.empireHas(world, world.units().owner(unit), BuildingDef.TAG_HALF_UPGRADE_COST) ? gold / 2 : gold;
    }

    /**
     * Может ли юнит улучшиться прямо сейчас: умеет ({@link #TAG_UPGRADES}), стоит в своём городе с постройкой для
     * своей стихии ({@link BuildingDef#TAG_VETERAN_LAND}, {@code _SEA}, {@code _AIR}), городу доступен тип дальше по
     * цепочке ({@link #upgradeTarget}), у юнита есть очки движения, а в казне — золото на {@link #upgradeCost}.
     */
    public static Upgrade canUpgrade(World world, int unit) {
        if (!world.units().exists(unit)) {
            return Upgrade.NO_UNIT;
        }
        UnitDef def = world.units().def(unit);
        if (!def.tags().contains(TAG_UPGRADES) || world.unitTypeUpgrade(world.units().type(unit)) == World.NONE) {
            return Upgrade.CANNOT;
        }
        int city = world.cityAt(world.units().tile(unit));
        if (city == World.NONE || world.cities().owner(city) != world.units().owner(unit)) {
            return Upgrade.NO_CITY;
        }
        if (!upgradesIn(world, unit, city)) {
            return Upgrade.NO_FACILITY;
        }
        int target = upgradeTarget(world, unit);
        if (target == World.NONE) {
            return Upgrade.NOT_OBSOLETE;
        }
        if (world.units().moves(unit) <= 0) {
            return Upgrade.NO_MOVES;
        }
        return world.players().playerGold(world.units().owner(unit)) < upgradeCost(world, unit, target) ? Upgrade.NO_GOLD : Upgrade.OK;
    }

    /**
     * Улучшает ли город юнитов этой стихии: в нём постройка с меткой ветеранов той же стихии (казармы, гавань,
     * аэропорт). Умеет ли юнит улучшаться и чей город, не проверяет.
     */
    public static boolean upgradesIn(World world, int unit, int city) {
        String facility = world.units().sea(unit) ? BuildingDef.TAG_VETERAN_SEA
                : world.units().air(unit) ? BuildingDef.TAG_VETERAN_AIR : BuildingDef.TAG_VETERAN_LAND;
        return BuildingRules.hasTag(world, city, facility);
    }

    /**
     * Улучшает юнит в своём городе за золото до {@link #upgradeTarget}: опыт и приказ остаются, ход юнита кончается.
     *
     * @return {@link Upgrade#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Upgrade upgrade(World world, int unit) {
        Upgrade verdict = canUpgrade(world, unit);
        if (verdict != Upgrade.OK) {
            return verdict;
        }
        int target = upgradeTarget(world, unit);
        int owner = world.units().owner(unit);
        world.players().setPlayerGold(owner, world.players().playerGold(owner) - upgradeCost(world, unit, target));
        world.setUnitType(unit, target);
        world.units().setMoves(unit, 0);
        return Upgrade.OK;
    }

    /** Сколько мелких очков движения стоит юниту шаг с клетки, где он стоит, на соседнюю. */
    public static int stepCost(World world, int unit, int tile) {
        return stepCost(world, unit, world.units().tile(unit), tile);
    }

    /**
     * Сколько мелких очков движения ({@link World#moveScale()} в одном обычном) стоит юниту шаг
     * с клетки на соседнюю. Летающим и кораблям рельеф не важен. Сухопутному шаг по дороге — когда
     * дорога есть на обеих клетках (под городом она есть всегда) — стоит одно мелкое очко, каким бы
     * ни был рельеф, а по железной дороге — ничего: юнит едет по ней, пока у него осталось хоть одно
     * очко. Посадка на корабль (шаг на воду) стоит одно очко, высадка — как шаг на рельеф берега.
     */
    public static int stepCost(World world, int unit, int from, int tile) {
        int scale = world.moveScale();
        if (!world.units().land(unit) || world.map().isWater(tile)) {
            return scale;
        }
        if (WorkRules.has(world, from, Job.RAILROAD) && WorkRules.has(world, tile, Job.RAILROAD)) {
            return 0;
        }
        if (scale > 1 && WorkRules.has(world, from, Job.ROAD) && WorkRules.has(world, tile, Job.ROAD)) {
            return 1;
        }
        return world.map().moveCost(tile) * scale;
    }

    /**
     * Ведёт юнита по приказу идти: по пути, проложенному раньше, а заново — когда пути нет, он ведёт не
     * отсюда или не туда, или когда очередной шаг перекрыт (тогда — один раз за ход). Так юнит не ищет путь
     * каждый ход, но и не замечает новых дорог, пока идёт: как в Civ3.
     *
     * @return сколько шагов сделано
     */
    private static int follow(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (world.units().tile(unit) == goal) {
            return 0;
        }
        int[] path = world.units().path(unit);
        int at = world.units().pathAt(unit);
        boolean fresh = false;
        if (path == null || at >= path.length || path[at] != world.units().tile(unit) || path[path.length - 1] != goal) {
            path = path(world, unit, goal, pathfinder, scratch);
            at = 0;
            fresh = true;
        }
        int steps = 0;
        while (at + 1 < path.length) {
            // Приказ идти исполняется в конце хода, без спроса: город того, с кем мир, он не занимает даже в конце
            // пути — к нему шли, когда он был своим или чужим с защитником (переход города, гарнизон ушёл).
            int next = path[at + 1];
            Move result = seizesInPeace(world, unit, next) ? Move.FOREIGN : move(world, unit, next);
            if (result == Move.OK) {
                at++;
                steps++;
            } else if (result == Move.NO_MOVES || fresh || !world.units().exists(unit)) {
                break;
            } else {
                // С тех пор как путь проложили, его перекрыли: ищем заново отсюда.
                path = path(world, unit, goal, pathfinder, scratch);
                at = 0;
                fresh = true;
            }
        }
        if (world.units().exists(unit)) {
            world.units().setPath(unit, path.length == 0 ? null : path, at);
        }
        return steps;
    }

    /**
     * Юнит идёт по готовому пути: клетка с номером 0 — та, где он стоит, — и дальше по порядку, пока шаги удаются,
     * но не дальше клетки с номером {@code last}. Так стопка идёт по пути, найденному один раз для всех.
     *
     * @return сколько шагов сделано
     */
    public static int moveAlong(World world, int unit, int[] path, int last) {
        if (!world.units().exists(unit) || path.length == 0 || path[0] != world.units().tile(unit)) {
            return 0;
        }
        int steps = 0;
        for (int i = 1; i <= last && i < path.length; i++) {
            if (i < path.length - 1 && seizesInPeace(world, unit, path[i]) || move(world, unit, path[i]) != Move.OK) {
                break;
            }
            steps++;
        }
        return steps;
    }

    /**
     * Ведёт юнита к цели кратчайшим путём, пока в этом ходу хватает очков движения.
     *
     * @param scratch рабочая память поиска пути этого потока
     * @return сколько шагов сделано; 0 — пути нет, юнит уже на месте или ходить ему нечем
     */
    public static int moveToward(World world, int unit, int goal, Pathfinder pathfinder,
                                 Pathfinder.Scratch scratch) {
        if (!world.units().exists(unit) || world.units().tile(unit) == goal) {
            return 0;
        }
        int[] path = path(world, unit, goal, pathfinder, scratch);
        int steps = 0;
        for (int i = 1; i < path.length && move(world, unit, path[i]) == Move.OK; i++) {
            steps++;
        }
        return steps;
    }

    private static final int[] NO_PATH = new int[0];

    /** Кратчайший путь юнита до цели, включая клетку, где он стоит; пустой — пути нет. */
    public static int[] path(World world, int unit, int goal, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        // На саму цель не встать — пути нет; поиск понял бы это, лишь обойдя всё, куда можно дойти.
        if (goal != world.units().tile(unit) && canStand(world, unit, goal) != Move.OK) {
            return NO_PATH;
        }
        // Через город того, с кем мир, путь не идёт: шаг в него объявил бы войну (seizesInPeace).
        MoveCost cost = (from, to) -> canStand(world, unit, to) == Move.OK
                && (to == goal || !seizesInPeace(world, unit, to)) ? stepCost(world, unit, from, to)
                : MoveCost.IMPASSABLE;
        // Шаг по железной дороге бесплатный: с ней оценка «не меньше очка за шаг» уже неверна.
        return pathfinder.findPath(world.units().tile(unit), goal, cost, world.hasRailroads() ? 0 : 1, scratch);
    }

    /**
     * Кратчайший путь сухопутного юнита до цели, где клетки с войсками и рабочими тех, с кем война, не преграда: их
     * можно разбить или взять в плен. Города не обходит: сквозь чужой город пути нет. Пустой — пути нет и так.
     */
    public static int[] pathThroughEnemies(World world, int unit, int goal, Pathfinder pathfinder,
                                           Pathfinder.Scratch scratch) {
        if (goal != world.units().tile(unit) && canStand(world, unit, goal) != Move.OK) {
            return NO_PATH;
        }
        MoveCost cost = (from, to) -> canStand(world, unit, to) == Move.OK
                && (to == goal || !seizesInPeace(world, unit, to)) || enemyInTheField(world, unit, to)
                ? stepCost(world, unit, from, to) : MoveCost.IMPASSABLE;
        return pathfinder.findPath(world.units().tile(unit), goal, cost, world.hasRailroads() ? 0 : 1, scratch);
    }

    /** Стоит ли на клетке суши вне города тот, с кем у юнита война. */
    public static boolean enemyInTheField(World world, int unit, int tile) {
        int other = world.units().firstAt(tile);
        return other != World.NONE && world.cityAt(tile) == World.NONE && !world.map().isWater(tile)
                && !world.map().impassable(tile) && world.units().owner(other) != world.units().owner(unit)
                && DiplomacyRules.atWar(world, world.units().owner(unit), world.units().owner(other));
    }

    /**
     * Юнит пропускает ход: остаётся на месте и в этом ходу больше не ходит.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean skipTurn(World world, int unit) {
        if (!world.units().exists(unit)) {
            return false;
        }
        world.units().setMoves(unit, 0);
        return true;
    }

    /**
     * Игрок распускает юнита: тот исчезает насовсем.
     *
     * @return {@code false}, если такого юнита нет
     */
    public static boolean disband(World world, int unit) {
        if (!world.units().exists(unit)) {
            return false;
        }
        int owner = world.units().owner(unit);
        world.removeUnit(unit);
        // Распущенный король — тоже потерянный король.
        VictoryRules.settle(world, owner);
        return true;
    }

    /** Может ли юнит основать город там, где стоит. */
    public static CityFounding.FoundCity canFoundCity(World world, int unit) {
        if (!world.units().exists(unit) || !world.units().def(unit).tags().contains(TAG_FOUNDS_CITY)) {
            return CityFounding.FoundCity.UNKNOWN_PLAYER;
        }
        return CityFounding.canFound(world, world.units().owner(unit), world.units().tile(unit));
    }

    /**
     * Поселенец основывает город на своей клетке и исчезает.
     *
     * @return номер нового города или {@link World#NONE}, если основать нельзя
     */
    public static int foundCity(World world, int unit, String name) {
        if (canFoundCity(world, unit) != CityFounding.FoundCity.OK) {
            return World.NONE;
        }
        int city = CityFounding.found(world, world.units().owner(unit), world.units().tile(unit), name);
        world.removeUnit(unit);
        return city;
    }

    /**
     * Конец хода для всего мира: города растут или голодают и строят, игроки получают налоги и колбы, юниты лечатся и получают
     * очки движения на следующий ход. Пока все игроки ходят одновременно, отдельных очередей нет.
     */
    public static void endTurn(World world) {
        Pathfinder pathfinder = new Pathfinder(world.map().grid());
        endTurn(world, pathfinder, pathfinder.newScratch());
    }

    /**
     * Тот же конец хода с готовым поиском пути. После того как юниты получили очки движения, те,
     * у кого есть приказ идти или тянуть улучшение, продолжают его — по порядку номеров; часовые,
     * рядом с которыми оказался чужой юнит, просыпаются. Под конец знакомятся игроки, чьи юниты и
     * границы сошлись, и подводится итог хода для победы ({@link VictoryRules#endTurn}).
     */
    public static void endTurn(World world, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        for (int city = 0; city < world.cities().count(); city++) {
            CityProduction.endTurn(world, city);
        }
        for (int player = 0; player < world.playerCount(); player++) {
            ResearchRules.endTurn(world, player);
            GovernmentRules.endTurn(world, player);
        }
        DealRules.endTurn(world);
        AttitudeRules.endTurn(world);
        WorkRules.endTurn(world);
        int[] shipMoves = new int[world.playerCount() + 1];
        for (int player = 0; player < world.playerCount(); player++) {
            shipMoves[player] = BuildingRules.empireFlat(world, player, Stat.SHIP_MOVES) * world.moveScale();
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit)) {
                UnitDef def = world.units().def(unit);
                int moves = def.moves() * world.moveScale()
                        + (def.tags().contains(TAG_SEA) ? shipMoves[world.units().owner(unit)] : 0);
                // Юнит, простоявший весь ход на месте, лечится.
                int full = world.units().maxHitPoints(unit);
                if (world.units().moves(unit) >= moves && world.units().hitPoints(unit) < full) {
                    world.units().setHitPoints(unit,
                            Math.min(full, world.units().hitPoints(unit) + world.rules().healPerTurn()));
                }
                world.units().setMoves(unit, moves);
            }
        }
        world.advanceTurn();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit)) {
                advance(world, unit, pathfinder, scratch);
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().order(unit) == UnitOrder.SENTRY.ordinal()
                    && enemyNear(world, unit)) {
                wake(world, unit);
            }
        }
        DiplomacyRules.updateContacts(world);
        VictoryRules.endTurn(world);
    }

    /** Стоит ли на соседней клетке чужой юнит. */
    private static boolean enemyNear(World world, int unit) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int tile = world.units().tile(unit);
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && CombatRules.hasEnemy(world, world.units().owner(unit), next)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Кто пойдёт вместе с юнитом по приказу всей стопке («Move units in stack», а с {@code sameType} — «Move units of
     * same type»): юниты того же игрока на его клетке, которым в этом ходу ещё есть чем ходить, той же стихии
     * (суша, море, воздух) и с тем же носителем — груз корабля с сухопутными на берегу не идёт. Чем заняты,
     * не важно: приказ идти снимает и укрепление, и работу. Сам юнит — первый, остальные — в порядке стопки.
     *
     * @return номера юнитов; пусто, если самому юниту ходить нечем
     */
    public static int[] stack(World world, int unit, boolean sameType) {
        if (!world.units().exists(unit) || world.units().moves(unit) <= 0) {
            return new int[0];
        }
        int tile = world.units().tile(unit);
        int count = 1;
        for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
            count += other != unit && joins(world, unit, other, sameType) ? 1 : 0;
        }
        int[] stack = new int[count];
        stack[0] = unit;
        int at = 1;
        for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
            if (other != unit && joins(world, unit, other, sameType)) {
                stack[at++] = other;
            }
        }
        return stack;
    }

    private static boolean joins(World world, int unit, int other, boolean sameType) {
        return world.units().owner(other) == world.units().owner(unit) && world.units().moves(other) > 0
                && world.units().air(other) == world.units().air(unit) && world.units().sea(other) == world.units().sea(unit)
                && world.units().carrier(other) == world.units().carrier(unit)
                && (!sameType || world.units().type(other) == world.units().type(unit));
    }

    /**
     * Следующий после данного юнит игрока, которому в этом ходу ещё есть чем ходить и который
     * не занят ни работой, ни постоянным приказом.
     *
     * @param after юнит, с которого начинать перебор, или {@link World#NONE}
     * @return номер юнита или {@link World#NONE}, если все уже сходили
     */
    public static int nextUnitToMove(World world, int player, int after) {
        return unitToMove(world, player, after, 1);
    }

    /** То же, что {@link #nextUnitToMove}, но в обратном порядке: юнит перед данным. */
    public static int previousUnitToMove(World world, int player, int before) {
        return unitToMove(world, player, before == World.NONE ? 0 : before, -1);
    }

    private static int unitToMove(World world, int player, int from, int step) {
        int slots = world.units().slots();
        for (int i = 1; i <= slots; i++) {
            int unit = Math.floorMod(from + step * i, Math.max(1, slots));
            if (world.units().exists(unit) && world.units().owner(unit) == player && world.units().moves(unit) > 0
                    && world.units().job(unit) == 0 && world.units().order(unit) == 0) {
                return unit;
            }
        }
        return World.NONE;
    }
}
