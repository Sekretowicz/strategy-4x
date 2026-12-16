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
 * Правила юнитов: конец хода для всего мира. Часть бывшего {@code UnitRules}.
 */
public final class UnitTurn {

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
                        + (def.tags().contains(UnitTags.TAG_SEA) ? shipMoves[world.units().owner(unit)] : 0);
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
                UnitOrders.advance(world, unit, pathfinder, scratch);
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().order(unit) == UnitOrder.SENTRY.ordinal()
                    && enemyNear(world, unit)) {
                UnitOrders.wake(world, unit);
            }
        }
        DiplomacyRules.updateContacts(world);
        VictoryRules.endTurn(world);
    }

    /** Стоит ли на соседней клетке чужой юнит. */
    static boolean enemyNear(World world, int unit) {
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

    private UnitTurn() {
    }
}
