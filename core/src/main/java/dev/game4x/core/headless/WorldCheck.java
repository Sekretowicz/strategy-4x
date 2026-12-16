package dev.game4x.core.headless;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

/**
 * Инварианты мира: то, что должно быть верно после любого хода. Стопки юнитов сходятся с их клетками,
 * в клетке и в городе нет чужих, границы сходятся с городами, груз — с кораблями, жители города — с его
 * настроением и национальностями, отношения симметричны. Строки собираются только при нарушении.
 */
public final class WorldCheck {

    /** Куда сообщать о нарушениях: вид нарушения (короткое имя) и подробности. */
    @FunctionalInterface
    public interface Report {
        void violation(String kind, String detail);
    }

    private WorldCheck() {
    }

    /**
     * Проверяет мир и сообщает о каждом нарушении.
     *
     * @return сколько нарушений найдено
     */
    public static int check(World world, Report report) {
        int[] found = new int[1];
        Report counting = (kind, detail) -> {
            found[0]++;
            report.violation(kind, detail);
        };
        checkTiles(world, counting);
        checkUnits(world, counting);
        checkCities(world, counting);
        checkPlayers(world, counting);
        return found[0];
    }

    /** Имя игрока для сообщений: id цивилизации, «barbarians» или номер. */
    public static String civ(World world, int player) {
        if (player == world.barbarianPlayer()) {
            return "barbarians";
        }
        return world.players().playerCiv(player) == null ? "player " + player : world.players().playerCiv(player).id();
    }

    /** Клетка для сообщений: «x,y». */
    public static String at(World world, int tile) {
        GridTopology grid = world.map().grid();
        return grid.x(tile) + "," + grid.y(tile);
    }

    private static String unit(World world, int unit) {
        return world.units().def(unit).id() + "(" + civ(world, world.units().owner(unit)) + ")@" + at(world, world.units().tile(unit));
    }

    private static void checkTiles(World world, Report report) {
        GridTopology grid = world.map().grid();
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int owner = World.NONE;
            for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
                if (!world.units().exists(unit) || world.units().tile(unit) != tile) {
                    report.violation("stack-broken", at(world, tile) + " unit " + unit);
                    break;
                }
                if (owner != World.NONE && owner != world.units().owner(unit)) {
                    report.violation("mixed-owners-on-tile", at(world, tile) + ": " + civ(world, owner) + " and "
                            + civ(world, world.units().owner(unit))
                            + (world.cityAt(tile) != World.NONE ? " in " + world.cities().name(world.cityAt(tile)) : ""));
                }
                owner = world.units().owner(unit);
            }
            int city = world.cityAt(tile);
            if (city != World.NONE && owner != World.NONE && owner != world.cities().owner(city)) {
                report.violation("foreign-unit-in-city", world.cities().name(city) + " of "
                        + civ(world, world.cities().owner(city)) + ": " + civ(world, owner));
            }
            int tileOwner = world.tileOwner(tile);
            int border = world.tileBorderCity(tile);
            if ((tileOwner == World.NONE) != (border == World.NONE)
                    || border != World.NONE && world.cities().owner(border) != tileOwner) {
                report.violation("border-mismatch", at(world, tile));
            }
            int worker = world.tileWorker(tile);
            if (worker != World.NONE && world.cities().owner(worker) != tileOwner) {
                report.violation("worked-tile-outside-borders", at(world, tile) + " by " + world.cities().name(worker));
            }
            if (world.colonies().at(tile) != World.NONE && tileOwner != World.NONE) {
                report.violation("colony-inside-borders", at(world, tile));
            }
        }
    }

    private static void checkUnits(World world, Report report) {
        GridTopology grid = world.map().grid();
        int players = world.playerCount();
        // Юниты, до которых дошёл обход стопок клеток; обход идёт заново, чтобы не зависеть от его обрыва выше.
        long[] listed = Bits.create(Math.max(1, world.units().slots()));
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
                Bits.set(listed, unit);
                if (!world.units().exists(unit) || world.units().tile(unit) != tile) {
                    break;
                }
            }
        }
        int[] carried = new int[world.units().slots()];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit)) {
                continue;
            }
            int tile = world.units().tile(unit);
            int owner = world.units().owner(unit);
            if (!Bits.get(listed, unit)) {
                report.violation("unit-not-in-stack", unit(world, unit));
            }
            if (owner < players && world.victory().playerDefeated(owner)) {
                report.violation("unit-of-defeated", unit(world, unit));
            }
            int hp = world.units().hitPoints(unit);
            int full = world.units().maxHitPoints(unit);
            if (hp > full || hp < 0 || hp == 0 && full > 0) {
                report.violation("unit-bad-hp", unit(world, unit) + " " + hp + "/" + full);
            }
            boolean water = world.map().isWater(tile);
            int carrier = world.units().carrier(unit);
            if (carrier != World.NONE) {
                if (!world.units().exists(carrier) || world.units().tile(carrier) != tile || world.units().owner(carrier) != owner) {
                    report.violation("carrier-elsewhere", unit(world, unit));
                } else {
                    carried[carrier]++;
                }
            }
            if (world.units().land(unit) && water && carrier == World.NONE) {
                report.violation("land-unit-on-water", unit(world, unit));
            }
            if (world.units().sea(unit) && !water && world.cityAt(tile) == World.NONE) {
                report.violation("ship-on-land", unit(world, unit));
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && (carried[unit] != world.units().cargoCount(unit)
                    || carried[unit] > world.units().def(unit).capacity())) {
                report.violation("cargo-mismatch", unit(world, unit) + " " + carried[unit] + " aboard, stored "
                        + world.units().cargoCount(unit) + ", capacity " + world.units().def(unit).capacity());
            }
        }
    }

    private static void checkCities(World world, Report report) {
        int players = world.playerCount();
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            int population = world.cities().population(city);
            if (world.victory().playerDefeated(owner) || world.cityAt(world.cities().tile(city)) != city
                    || world.tileOwner(world.cities().tile(city)) != owner || population < 1
                    || world.cities().foodStock(city) < 0 || world.cities().shieldStock(city) < 0) {
                report.violation("city-broken", name(world, city));
            }
            long mood = MoodRules.mood(world, city);
            int citizens = population - world.cities().resisters(city);
            if (MoodRules.happy(mood) + MoodRules.content(mood) + MoodRules.unhappy(mood) + MoodRules.entertainers(mood)
                    != citizens || CityWorkers.workingCitizens(world, city) + MoodRules.entertainers(mood) != citizens
                    || world.cities().resisters(city) > 0 && world.cities().nationals(city, world.cities().resistNation(city))
                    < world.cities().resisters(city)) {
                report.violation("citizens-mismatch", name(world, city));
            }
            int nationals = 0;
            for (int player = 0; player < players; player++) {
                nationals += world.cities().nationals(city, player);
            }
            if (nationals != population) {
                report.violation("nationals-mismatch", name(world, city) + " " + nationals + " of " + population);
            }
        }
    }

    private static String name(World world, int city) {
        return world.cities().name(city) + "(" + civ(world, world.cities().owner(city)) + ")";
    }

    private static void checkPlayers(World world, Report report) {
        int players = world.playerCount();
        for (int player = 0; player < players; player++) {
            for (int other = player + 1; other < players; other++) {
                // Зафиксированный сценарием мир не должен нарушаться.
                if (world.diplomacy().relationLocked(player, other) != world.diplomacy().relationLocked(other, player)
                        || world.diplomacy().atWar(player, other) != world.diplomacy().atWar(other, player)) {
                    report.violation("asymmetric-relation", civ(world, player) + "/" + civ(world, other));
                }
            }
        }
        if (world.barbarianPlayer() != players) {
            report.violation("barbarian-index", "" + world.barbarianPlayer());
        }
    }
}
