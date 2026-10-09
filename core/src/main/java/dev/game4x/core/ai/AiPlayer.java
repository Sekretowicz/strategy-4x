package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.world.World;

/**
 * Ход компьютерного игрока: города расставляют жителей и выбирают производство, поселенцы идут
 * основывать города (из города — с провожатым), рабочие берутся за улучшения, бойцы встают гарнизоном. Что именно делать,
 * решают планировщики ({@link CitySites}, {@link WorkerPlanner}, {@link CitizenPlanner},
 * {@link ProductionPlanner}); здесь — только порядок и исполнение решений через {@code core.rules},
 * теми же командами, какими распоряжается человек.
 *
 * <p>Своего состояния у ИИ нет: всё, что он знает, он читает из мира каждый ход, а намерения живут
 * в приказах юнитов. Случайности нет: один и тот же мир даёт один и тот же ход. Мир меняется,
 * поэтому вызывать только последовательно, в фазе приказов.
 */
public final class AiPlayer {

    private AiPlayer() {
    }

    /**
     * Игрок делает всё, что собирался в этом ходу. Конец хода ({@link UnitRules#endTurn}) — не здесь.
     *
     * @param scratch рабочая память поиска пути этого потока
     * @param reach   рабочая память разлива этого потока
     */
    public static void playTurn(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                Reach reach) {
        CitySites sites = new CitySites(world, player);
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player) {
                CitizenPlanner.assign(world, city);
                ProductionPlanner.apply(world, city, sites);
            }
        }
        // Поселенцы раньше рабочих: новый город меняет то, что рабочим стоит улучшать.
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (mine(world, player, unit) && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                settle(world, unit, sites, pathfinder, scratch, reach);
            }
        }
        WorkerPlanner works = new WorkerPlanner(world, player, pathfinder, scratch);
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!mine(world, player, unit) || world.unitOrder(unit) != UnitOrder.NONE.ordinal()
                    || world.unitJob(unit) != 0) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            if (def.tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                continue;
            }
            if (WorkerPlanner.isWorker(world, unit)) {
                work(world, unit, works, pathfinder, scratch, reach);
            } else if (UnitRole.garrison(def)) {
                // Боец без дела: в своём городе встаёт гарнизоном, вне города идёт в ближайший свой.
                if (ownCityAt(world, player, world.unitTile(unit))) {
                    UnitRules.fortify(world, unit);
                } else {
                    int home = nearestCity(world, player, world.unitTile(unit));
                    if (home != World.NONE) {
                        UnitRules.goTo(world, unit, world.cityTile(home), pathfinder, scratch);
                    }
                }
            }
        }
    }

    private static boolean mine(World world, int player, int unit) {
        return world.unitExists(unit) && world.unitOwner(unit) == player;
    }

    private static boolean ownCityAt(World world, int player, int tile) {
        int city = world.cityAt(tile);
        return city != World.NONE && world.cityOwner(city) == player;
    }

    /**
     * Поселенец идёт к лучшему месту и основывает город, когда дошёл. Идущего не трогаем, пока его
     * цель годится: место могли занять, пока он шёл.
     */
    private static void settle(World world, int unit, CitySites sites, Pathfinder pathfinder,
                               Pathfinder.Scratch scratch, Reach reach) {
        int player = world.unitOwner(unit);
        if (world.unitOrder(unit) == UnitOrder.GO_TO.ordinal()
                && CityRules.canFound(world, player, world.unitGoal(unit)) == CityRules.FoundCity.OK) {
            return;
        }
        int site = sites.best(unit, reach);
        if (site == GridTopology.NO_TILE) {
            // Селиться негде: ждём на месте, не мешая игроку перебирать юнитов.
            UnitRules.sentry(world, unit);
            return;
        }
        int here = world.unitTile(unit);
        if (site != here && ownCityAt(world, player, here)) {
            // Из города поселенец уходит с провожатым; пока город его достраивает — ждёт, а нет так нет.
            int escort = spareGuard(world, player, here);
            if (escort == World.NONE && buildsGuard(world, world.cityAt(here))) {
                sites.reserve(site);
                return;
            }
            if (escort != World.NONE) {
                UnitRules.goTo(world, escort, site, pathfinder, scratch);
            }
        }
        if (site != here) {
            UnitRules.goTo(world, unit, site, pathfinder, scratch);
        }
        if (world.unitTile(unit) == site) {
            UnitRules.foundCity(world, unit, null);
        }
        // Основан город или поселенец ещё в пути — место занято для остальных.
        sites.reserve(site);
    }

    /**
     * Страж, которого город может отпустить с поселенцем: самый дешёвый из стоящих на клетке, если их
     * хотя бы двое — один остаётся городу.
     */
    private static int spareGuard(World world, int player, int tile) {
        int spare = World.NONE;
        int count = 0;
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            int order = world.unitOrder(unit);
            if (world.unitOwner(unit) != player || !UnitRole.garrison(world.unitDef(unit))
                    || order == UnitOrder.GO_TO.ordinal() || order == UnitOrder.ROUTE.ordinal()) {
                continue;
            }
            count++;
            if (spare == World.NONE || world.unitDef(unit).cost() < world.unitDef(spare).cost()
                    || world.unitDef(unit).cost() == world.unitDef(spare).cost() && unit < spare) {
                spare = unit;
            }
        }
        return count > 1 ? spare : World.NONE;
    }

    /** Строит ли город сейчас стража. */
    private static boolean buildsGuard(World world, int city) {
        int build = world.cityBuild(city);
        return world.cityConstruction(city) == World.NONE && build != World.NONE
                && UnitRole.garrison(world.unitTypes().get(build));
    }

    private static int nearestCity(World world, int player, int tile) {
        GridTopology grid = world.map().grid();
        int nearest = World.NONE;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player && (nearest == World.NONE
                    || grid.distance(tile, world.cityTile(city)) < grid.distance(tile, world.cityTile(nearest)))) {
                nearest = city;
            }
        }
        return nearest;
    }

    /** Рабочий берётся за лучшую работу: на своей клетке — сразу, иначе идёт к ней. */
    private static void work(World world, int unit, WorkerPlanner works, Pathfinder pathfinder,
                             Pathfinder.Scratch scratch, Reach reach) {
        WorkerPlanner.Task task = works.choose(unit, reach);
        if (task == null) {
            return;
        }
        works.reserve(task.tile());
        if (task.tile() != world.unitTile(unit)) {
            UnitRules.goTo(world, unit, task.tile(), pathfinder, scratch);
        }
        // Дошёл в этом же ходу и ход ещё остался — за работу сразу; иначе возьмётся в следующем.
        if (world.unitTile(unit) == task.tile()) {
            WorkRules.start(world, unit, task.job());
        }
    }
}
