package dev.game4x.core.mechanics;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.WarRules;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;

/**
 * Правила городов по Civ3: производство юнитов и конец хода города. Часть бывшего {@code CityRules}; проверки ({@code can...}) и расчёты — чистые
 * функции от состояния мира, мир меняют только перечисленные в документации методов, и вызывать их можно лишь последовательно.
 */
public final class CityProduction {

    /** Почему город не может строить юнита такого типа; {@link #OK} — может. */
    public enum Build {
        OK,
        /** Такого города нет. */
        NO_CITY,
        /** Такого типа юнита нет. */
        UNKNOWN_TYPE,
        /** Этот тип в городах не строят: нет метки {@link UnitRules#TAG_BUILDABLE} или цены. */
        NOT_BUILDABLE,
        /** Корабль строят только в городе у воды. */
        NEEDS_COAST,
        /** Владелец города не знает нужной технологии. */
        NO_TECH,
        /** Юнит другой цивилизации. */
        OTHER_CIV,
        /** Юнит устарел: город уже может строить то, во что он улучшается. */
        OBSOLETE,
        /** До города не дошёл по торговой сети ресурс, нужный юниту ({@link UnitDef#requiresResources}). */
        NEEDS_RESOURCE
    }

    /**
     * Может ли город строить юнита такого типа. Как в Civ3, устаревшего строить нельзя: если городу
     * доступен тип, в который этот улучшается (или следующий по цепочке), остаётся только новый. Нужные ресурсы
     * должны дойти до города по торговой сети ({@link TradeRules#has}).
     */
    public static Build canBuild(World world, int city, int unitType) {
        Build verdict = canBuildIgnoringUpgrades(world, city, unitType);
        if (verdict != Build.OK) {
            return verdict;
        }
        // Цепочка улучшений не длиннее числа типов: защита от круга в данных.
        int next = world.unitTypeUpgrade(unitType);
        for (int guard = world.unitTypes().size(); next != World.NONE && guard > 0; guard--) {
            if (canBuildIgnoringUpgrades(world, city, next) == Build.OK) {
                return Build.OBSOLETE;
            }
            next = world.unitTypeUpgrade(next);
        }
        return Build.OK;
    }

    /**
     * Положен ли тип юнита игроку вообще: строится в городах и доступен его цивилизации.
     * Технологию, город и устаревание не проверяет — это делает {@link #canBuild}.
     */
    public static boolean availableTo(World world, int player, int unitType) {
        UnitDef def = world.unitTypes().get(unitType);
        CivDef civ = world.players().playerCiv(player);
        return def.cost() > 0 && def.tags().contains(UnitRules.TAG_BUILDABLE)
                && (civ == null || def.civs().isEmpty() || def.civs().contains(civ.id()));
    }

    /** Может ли город строить тип, не глядя на устаревание: технология, ресурсы, цивилизация, берег. */
    static Build canBuildIgnoringUpgrades(World world, int city, int unitType) {
        if (city < 0 || city >= world.cities().count()) {
            return Build.NO_CITY;
        }
        if (unitType < 0 || unitType >= world.unitTypes().size()) {
            return Build.UNKNOWN_TYPE;
        }
        UnitDef def = world.unitTypes().get(unitType);
        if (def.cost() <= 0 || !def.tags().contains(UnitRules.TAG_BUILDABLE)) {
            return Build.NOT_BUILDABLE;
        }
        int owner = world.cities().owner(city);
        CivDef civ = world.players().playerCiv(owner);
        if (civ != null && !def.civs().isEmpty() && !def.civs().contains(civ.id())) {
            return Build.OTHER_CIV;
        }
        int tech = world.unitTypeTech(unitType);
        if (tech != World.NONE && !world.players().knows(owner, tech)) {
            return Build.NO_TECH;
        }
        if (def.tags().contains(UnitRules.TAG_SEA) && !atWater(world, world.cities().tile(city))) {
            return Build.NEEDS_COAST;
        }
        // Как в Civ3: нужен каждый ресурс, и дойти он должен до самого города. Без него тип не строится, а
        // устаревание не наступает — город строит прежний (копейщика, пока нет железа для пикинёра).
        for (int resource : world.unitTypeResources(unitType)) {
            if (!TradeRules.has(world, city, resource)) {
                return Build.NEEDS_RESOURCE;
            }
        }
        return Build.OK;
    }

    /** Есть ли у клетки соседняя вода: город на ней строит корабли. */
    public static boolean atWater(World world, int tile) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Город начинает строить юнита другого типа; накопленные щиты остаются.
     *
     * @return {@code false}, если строить такого нельзя (почему — {@link #canBuild}); тогда ничего не меняется
     */
    public static boolean setProduction(World world, int city, int unitType) {
        if (canBuild(world, city, unitType) != Build.OK) {
            return false;
        }
        world.cities().setBuild(city, unitType);
        return true;
    }

    /**
     * Что город строит, пока игрок не выбрал сам: лучшего сухопутного защитника из доступных
     * (при равной защите — того, кто дешевле); если защищаться некому — просто самого дешёвого.
     *
     * @return номер типа юнита или {@link World#NONE}, если строить городу нечего
     */
    public static int defaultProduction(World world, int city) {
        int defender = bestDefender(world, city);
        if (defender != World.NONE) {
            return defender;
        }
        int cheapest = World.NONE;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            if (canBuild(world, city, type) == Build.OK && (cheapest == World.NONE
                    || world.unitTypes().get(type).cost() < world.unitTypes().get(cheapest).cost())) {
                cheapest = type;
            }
        }
        return cheapest;
    }

    /**
     * Лучший сухопутный защитник, которого город может строить ({@link #canBuild}: технология, ресурсы,
     * цивилизация владельца): с наибольшей защитой, при равной — дешевле, при равной цене — первый по номеру.
     *
     * @return номер типа юнита или {@link World#NONE}, если защищаться городу некем
     */
    public static int bestDefender(World world, int city) {
        int best = World.NONE;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (def.defense() <= 0 || def.tags().contains(UnitRules.TAG_SEA) || def.tags().contains(UnitRules.TAG_AIR)
                    || canBuild(world, city, type) != Build.OK) {
                continue;
            }
            UnitDef current = best == World.NONE ? null : world.unitTypes().get(best);
            if (current == null || def.defense() > current.defense()
                    || def.defense() == current.defense() && def.cost() < current.cost()) {
                best = type;
            }
        }
        return best;
    }

    /**
     * Через сколько ходов город достроит то, что строит, если урожай щитов не изменится.
     * Юнит, забирающий жителей, ждёт ещё и роста города — этого ожидания здесь нет.
     *
     * @return число ходов, не меньше одного; -1 — никогда (город ничего не строит или не даёт щитов)
     */
    public static int turnsToBuild(World world, int city) {
        int cost = buildCost(world, city);
        return cost < 0 ? -1 : turnsToBuild(cost, world.cities().shieldStock(city), CityYield.cityShields(world, city));
    }

    /** Цена того, что город строит, — постройки или юнита; -1 — он ничего не строит. */
    public static int buildCost(World world, int city) {
        int construction = world.cities().construction(city);
        if (construction != World.NONE) {
            return BuildingRules.cost(world, city, construction);
        }
        int build = world.cities().build(city);
        return build == World.NONE ? -1 : world.unitTypes().get(build).cost();
    }

    /**
     * Сколько ходов копить щиты на вещь такой цены при таком запасе и урожае.
     *
     * @return число ходов, не меньше одного; -1 — никогда
     */
    public static int turnsToBuild(int cost, int stock, int shieldsPerTurn) {
        if (stock >= cost) {
            return 1;
        }
        return shieldsPerTurn <= 0 ? -1 : (cost - stock + shieldsPerTurn - 1) / shieldsPerTurn;
    }

    /**
     * Конец хода для города. Еда: излишек копится, и при полном запасе город вырастает на жителя;
     * при нехватке запас тает, а когда он пуст — город теряет жителя (последнего не теряет).
     * Потом щиты: копятся на то, что город строит; готовый юнит появляется в городе, и город строит
     * следующего такого же; после готовой постройки город берётся за {@link #defaultProduction};
     * «богатство» ({@link BuildingRules#shieldsPerGold}) не достраивается — щиты уходят в казну.
     * Потом культура: постройки прибавляют её городу, и по ней раздвигаются границы.
     * Город в беспорядках ({@link MoodRules#disorder}) еду не копит, а щитов не даёт вовсе.
     */
    public static void endTurn(World world, int city) {
        // За ход могло измениться многое (ушёл гарнизон, перерезали дорогу): наместник наводит порядок.
        CityWorkers.keepOrder(world, city);
        if (world.cities().resentment(city) > 0) {
            world.cities().setResentment(city, world.cities().resentment(city) - 1);
        }
        // Настроение и щиты — какими были к концу хода: рост города в этот ход их уже не меняет.
        boolean disorder = MoodRules.disorder(world, city);
        int shields = CityYield.cityShields(world, city);
        endTurnFood(world, city, disorder);
        endTurnProduction(world, city, shields);
        int culture = BuildingRules.cultureGain(world, city);
        if (culture > 0) {
            CityBorders.setCulture(world, city, world.cities().culture(city) + culture);
        }
        // Построенный юнит или постройка могли успокоить город: наместник возвращает жителей на клетки.
        CityWorkers.keepOrder(world, city);
    }

    /**
     * Постройка готова, когда хватает щитов; излишек переходит на то, за что город берётся следом.
     * Постройку, которую строить больше нельзя (чудо достроил другой), город бросает, щиты остаются.
     */
    static void endTurnConstruction(World world, int city, int shields) {
        int construction = world.cities().construction(city);
        int stock = world.cities().shieldStock(city) + shields;
        int perGold = BuildingRules.shieldsPerGold(world, construction);
        if (perGold > 0) {
            // «Богатство» не достраивается: щиты уходят в казну, остаток ждёт следующего хода.
            int owner = world.cities().owner(city);
            world.players().setPlayerGold(owner, world.players().playerGold(owner) + stock / perGold);
            world.cities().setShieldStock(city, stock % perGold);
            return;
        }
        boolean allowed = BuildingRules.canConstruct(world, city, construction) == BuildingRules.Construct.OK;
        int cost = BuildingRules.cost(world, city, construction);
        if (allowed && stock < cost) {
            world.cities().setShieldStock(city, stock);
            return;
        }
        if (allowed) {
            BuildingRules.complete(world, city, construction);
            VictoryRules.wonderBuilt(world, world.cities().owner(city), construction);
            stock -= cost;
        }
        world.cities().setBuild(city, defaultProduction(world, city));
        int next = buildCost(world, city);
        world.cities().setShieldStock(city, next < 0 ? stock : Math.min(stock, next));
    }

    /**
     * Юнит готов, когда хватает щитов и в городе останется хотя бы один житель: поселенец ждёт роста
     * города, а щиты в это время не копятся сверх цены. Излишек щитов после постройки, в отличие от
     * Civ3, не пропадает, а переходит на следующего юнита — но не больше его цены.
     */
    static void endTurnProduction(World world, int city, int shields) {
        if (world.cities().construction(city) != World.NONE) {
            endTurnConstruction(world, city, shields);
            return;
        }
        int build = world.cities().build(city);
        if (build != World.NONE && canBuildIgnoringUpgrades(world, city, build) == Build.NEEDS_RESOURCE) {
            // Ресурс пропал, пока юнит строился: как в Civ3, город берётся за то, что ему доступно; щиты остаются.
            build = defaultProduction(world, city);
            world.cities().setBuild(city, build);
        }
        if (build == World.NONE) {
            return;
        }
        UnitDef def = world.unitTypes().get(build);
        int stock = world.cities().shieldStock(city) + shields;
        if (stock >= def.cost() && world.cities().population(city) > def.populationCost()) {
            int unit = world.addUnit(build, world.cities().owner(city), world.cities().tile(city));
            // Казармы и им подобные выпускают юнита опытнее обычного.
            int level = BuildingRules.unitLevel(world, city, build);
            if (level != world.units().level(unit)) {
                world.units().setLevel(unit, level);
                world.units().setHitPoints(unit, world.units().maxHitPoints(unit));
            }
            stock -= def.cost();
            if (def.populationCost() > 0) {
                // Юнит той национальности, что и ушедший в него житель; уходят сперва чужие.
                world.units().setNation(unit, world.cities().removeCitizen(city));
                world.cities().setPopulation(city, world.cities().population(city) - (def.populationCost() - 1));
                CityWorkers.assignWorkers(world, city);
            }
        }
        world.cities().setShieldStock(city, Math.min(stock, def.cost()));
    }

    static void endTurnFood(World world, int city, boolean disorder) {
        int surplus = CityYield.cityFoodSurplus(world, city);
        int stock = world.cities().foodStock(city) + (disorder ? Math.min(0, surplus) : surplus);
        if (stock >= CityWorkers.growthFood(world, city) && world.cities().population(city) >= BuildingRules.maxPopulation(world, city)) {
            // Расти некуда (нет акведука или больницы): запас остаётся полным.
            world.cities().setFoodStock(city, CityWorkers.growthFood(world, city));
        } else if (stock >= CityWorkers.growthFood(world, city)) {
            // Чудо вроде долголетия прибавляет за рост больше одного жителя, но не сверх предела размера.
            int grown = 1 + BuildingRules.empireFlat(world, world.cities().owner(city), Stat.GROWTH_CITIZENS);
            world.cities().setPopulation(city, Math.min(world.cities().population(city) + grown,
                    Math.max(world.cities().population(city) + 1, BuildingRules.maxPopulation(world, city))));
            // Амбар оставляет городу часть запаса — долю нового порога роста.
            int kept = Math.min(100, BuildingRules.percent(world, city, Stat.FOOD_KEPT));
            world.cities().setFoodStock(city, CityWorkers.growthFood(world, city) * kept / 100);
            // Новый житель сам встаёт на лучшую свободную клетку; остальных не трогаем — разве что
            // наместнику придётся усмирять выросший город.
            for (int i = 0; i < grown; i++) {
                placeIdleCitizen(world, city);
            }
            CityWorkers.keepOrder(world, city);
        } else if (stock < 0) {
            world.cities().setFoodStock(city, 0);
            if (world.cities().population(city) > 1) {
                world.cities().setPopulation(city, world.cities().population(city) - 1);
                CityWorkers.assignWorkers(world, city);
            }
        } else {
            world.cities().setFoodStock(city, stock);
        }
    }

    /** Ставит одного незанятого жителя на лучшую свободную клетку, если такие есть. */
    static void placeIdleCitizen(World world, int city) {
        if (CityWorkers.workingCitizens(world, city) >= CityWorkers.citizens(world, city)) {
            return;
        }
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        int best = GridTopology.NO_TILE;
        int bestScore = -1;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (!CityWorkers.canWork(world, city, tile) || world.tileWorker(tile) == city) {
                continue;
            }
            int score = CityWorkers.score(world, city, tile);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        if (best != GridTopology.NO_TILE) {
            world.setTileWorker(best, city);
        }
    }

    private CityProduction() {
    }
}
