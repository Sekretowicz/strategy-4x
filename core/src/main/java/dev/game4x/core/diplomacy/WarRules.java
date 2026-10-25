package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

/**
 * Счёт войны пары: с какого хода идёт, сколько сухопутных юнитов каждая сторона убила у другой (голым числом — в
 * каждой эпохе юниты свои), на сколько клеток выросли или сжались границы каждой, сколько городов другой стороны
 * каждая взяла и держит, сколько разрушила, сколько у каждой союзников в этой войне и сколько клеток двух держав
 * соприкасаются (за них спорит культура). По нему ИИ судит, кто войну выигрывает и чего стоит мир
 * ({@code core.ai.DealAi}). Счёт начинается заново с каждой войной ({@link #begin}); хранилище — {@code World}.
 * Разрушенный город — ещё и вечная обида жертвы ({@link Grievance#RAZED_CITY}).
 */
public final class WarRules {

    private WarRules() {
    }

    /** Началась война пары: счёт с нуля, клетки сторон на начало. Зовут те, кто войну записывает. */
    static void begin(World world, int player, int other) {
        world.startWarRecord(player, other, tiles(world, player), tiles(world, other));
    }

    /**
     * Юнит погиб в бою, под обстрелом или от авиации. В счёт идут только сухопутные и только у тех, кто воюет друг с
     * другом (варвары не в счёт).
     *
     * @param type тип погибшего
     */
    public static void unitKilled(World world, int victor, int loser, int type) {
        UnitDef def = world.unitTypes().get(type);
        if (counted(world, victor, loser) && !def.tags().contains(UnitRules.TAG_SEA)
                && !def.tags().contains(UnitRules.TAG_AIR)) {
            world.addWarKill(victor, loser);
        }
    }

    /** {@code taker} взял силой город {@code victim}. */
    public static void cityCaptured(World world, int taker, int victim) {
        if (counted(world, taker, victim)) {
            world.addWarCapture(taker, victim);
        }
    }

    /** {@code razer} разрушил город {@code victim}: в счёт войны и вечной обидой жертвы. */
    public static void cityRazed(World world, int razer, int victim) {
        if (counted(world, razer, victim)) {
            world.addWarRazed(razer, victim);
        }
        AttitudeRules.offend(world, victim, razer, Grievance.RAZED_CITY);
    }

    private static boolean counted(World world, int player, int other) {
        return player >= 0 && other >= 0 && player < world.playerCount() && other < world.playerCount()
                && player != other && world.atWar(player, other);
    }

    /** Сколько ходов идёт война пары; не воюют — ноль. */
    public static int turns(World world, int player, int other) {
        return world.atWar(player, other) ? Math.max(0, world.turn() - world.warSince(player, other)) : 0;
    }

    /** Сколько сухопутных юнитов {@code other} убил {@code player} за эту войну. */
    public static int kills(World world, int player, int other) {
        return world.warKills(player, other);
    }

    /** На сколько клеток выросли границы {@code player} с начала войны с {@code other}; сжались — меньше нуля. */
    public static int tilesGained(World world, int player, int other) {
        return tiles(world, player) - world.warTilesAtStart(player, other);
    }

    /**
     * Сколько городов {@code other}, взятых за эту войну, {@code player} держит: взятые за войну, но не больше, чем у
     * него сейчас городов, отнятых у {@code other} силой.
     */
    public static int citiesHeld(World world, int player, int other) {
        int held = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            held += world.cityOwner(city) == player && world.cityTakenFrom(city) == other ? 1 : 0;
        }
        return Math.min(held, world.warCaptures(player, other));
    }

    /** Сколько городов {@code other} разрушил {@code player} за эту войну. */
    public static int razed(World world, int player, int other) {
        return world.warRazed(player, other);
    }

    /**
     * Сколько клеток двух держав соприкасаются: клетки одной, у которых сосед — клетка другой, с обеих сторон. Ноль —
     * общей сухопутной границы нет. Столько клеток спорит за культурное влияние.
     */
    public static int contested(World world, int player, int other) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int count = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int owner = world.tileOwner(tile);
            if (owner != player && owner != other || world.map().isWater(tile)) {
                continue;
            }
            int rival = owner == player ? other : player;
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next != GridTopology.NO_TILE && world.tileOwner(next) == rival && !world.map().isWater(next)) {
                    count++;
                    break;
                }
            }
        }
        return count;
    }

    /** Сколько у {@code player} союзников в войне с {@code other}: союз против него и война с ним. */
    public static int allies(World world, int player, int other) {
        int count = 0;
        for (int ally = 0; ally < world.playerCount(); ally++) {
            count += ally != player && ally != other && world.atWar(ally, other)
                    && DiplomacyRules.allied(world, player, ally, other) ? 1 : 0;
        }
        return count;
    }

    /** Клеток в границах игрока. */
    static int tiles(World world, int player) {
        int count = 0;
        for (int tile = 0; tile < world.map().grid().tileCount(); tile++) {
            count += world.tileOwner(tile) == player ? 1 : 0;
        }
        return count;
    }
}
