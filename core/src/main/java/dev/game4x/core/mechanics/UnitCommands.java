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
 * Правила юнитов: разовые команды — разорить, влиться в город, улучшить, основать город, распустить. Часть бывшего {@code UnitRules}.
 */
public final class UnitCommands {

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

    /** Может ли юнит разорить клетку, на которой стоит. */
    public static Pillage canPillage(World world, int unit) {
        if (!world.units().exists(unit)) {
            return Pillage.NO_UNIT;
        }
        if (!world.units().def(unit).tags().contains(UnitTags.TAG_PILLAGE)) {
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
        UnitOrders.wake(world, unit);
        return Pillage.OK;
    }

    /** Может ли юнит влиться в город, в котором стоит. */
    public static Join canJoinCity(World world, int unit) {
        if (!world.units().exists(unit)) {
            return Join.NO_UNIT;
        }
        UnitDef def = world.units().def(unit);
        if (!def.tags().contains(UnitTags.TAG_JOINS_CITY) || def.populationCost() <= 0) {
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
        if (!def.tags().contains(UnitTags.TAG_UPGRADES) || world.unitTypeUpgrade(world.units().type(unit)) == World.NONE) {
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
        if (!world.units().exists(unit) || !world.units().def(unit).tags().contains(UnitTags.TAG_FOUNDS_CITY)) {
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

    private UnitCommands() {
    }
}
