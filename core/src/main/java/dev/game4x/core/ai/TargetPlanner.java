package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.DealRules;
import dev.game4x.core.rules.DiplomacyRules;
import dev.game4x.core.world.World;

/**
 * Выбор цели: чужой город, за который больше всего дают при наименьших затратах. Ценность — размер
 * города (столица дороже), затраты — нужная атака ({@code siegePercent} от защиты города вместе с подмогой
 * вокруг него, {@link #relief}) плюс путь.
 * Город на материке, где у игрока есть свой город, берётся посуху — сбор в ближайшем своём городе.
 * Иначе — морем: высадка на клетку суши рядом с целью, транспорт встаёт на соседнюю с ней воду
 * (лучше — ещё и соседнюю с городом: оттуда бьёт морская пехота), порт — ближайший свой город у того же
 * водоёма; поход за море задумывается, только если транспорт у игрока есть или порт может его построить.
 *
 * <p>Новую цель игрок ищет, когда у него достаточно городов. Своя защита не сравнивается с чужой
 * угрозой: во время войны та растёт с обеих сторон, и сравнение запрещало бы наступать навсегда; города
 * без гарнизона не остаются и так — в поход уходят только лишние бойцы ({@link ForceRecruiter}).
 * Город, для которого нужной атаки не набрать и полной группой ({@code maxGroup} лучших нападающих
 * игрока), целью не бывает; ставший таким во время похода — бросается.
 */
public final class TargetPlanner implements WarPlanner {

    private final MilitaryAi.Weights weights;

    public TargetPlanner(MilitaryAi.Weights weights) {
        this.weights = weights;
    }

    @Override
    public Campaign current(World world, int player) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player) {
                continue;
            }
            int order = world.unitOrder(unit);
            if (order == UnitOrder.ASSAULT.ordinal() || order == UnitOrder.FERRY.ordinal()
                    || order == UnitOrder.ESCORT.ordinal()) {
                int tile = world.unitGoal(unit);
                Campaign campaign = describe(world, player, world.cityAt(tile));
                return campaign != null ? campaign
                        : new Campaign(player, World.NONE, tile, World.NONE, false, World.NONE, World.NONE, World.NONE, 0);
            }
        }
        return null;
    }

    @Override
    public Campaign plan(World world, int player) {
        Campaign current = current(world, player);
        if (current != null) {
            return current.city() == World.NONE ? null : current;
        }
        if (world.cityCountOf(player) < weights.minCities()) {
            return null;
        }
        Campaign best = null;
        long bestScore = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            int owner = world.cityOwner(city);
            if (owner == player || owner >= world.playerCount() || !world.playerAlive(owner)) {
                continue;
            }
            boolean war = DiplomacyRules.atWar(world, player, owner);
            // Сделок, не отслуживших срок, ИИ войной не срывает.
            if (!war && (!weights.startWars() || DiplomacyRules.canDeclareWar(world, player, owner)
                    != DiplomacyRules.War.OK || DealRules.bound(world, player, owner))) {
                continue;
            }
            Campaign campaign = describe(world, player, city);
            if (campaign == null) {
                continue;
            }
            long score = score(world, campaign, war);
            if (score > bestScore) {
                bestScore = score;
                best = campaign;
            }
        }
        return best;
    }

    /** Чем выше, тем лучше цель. */
    private long score(World world, Campaign campaign, boolean war) {
        int value = world.cityPopulation(campaign.city()) + 2 + (world.isCapital(campaign.city()) ? 2 : 0);
        int distance = world.map().grid().distance(campaign.muster(),
                campaign.overseas() ? campaign.drop() : campaign.targetTile());
        long score = value * 1_000_000L / (campaign.need() + (long) distance * weights.distanceCost() + 1);
        if (campaign.overseas()) {
            score = score * 100 / weights.overseasPercent();
        }
        return war ? score * weights.warPercent() / 100 : score;
    }

    /**
     * Как добраться до города: замысел с местом сбора, высадкой и нужной атакой.
     *
     * @return {@code null} — города нет, он свой или добраться до него нечем
     */
    Campaign describe(World world, int player, int city) {
        if (city == World.NONE || world.cityOwner(city) == player) {
            return null;
        }
        int tile = world.cityTile(city);
        long need = Math.max(1, (CombatRules.defensePower(world, tile) + relief(world, city))
                * weights.siegePercent() / 100);
        if (need > Forces.bestAttacker(world, player) * weights.attackerSlots()) {
            return null;
        }
        GridTopology grid = world.map().grid();
        int continent = world.continentOf(tile);
        int muster = World.NONE;
        for (int own = 0; own < world.cityCount(); own++) {
            int ownTile = world.cityTile(own);
            if (world.cityOwner(own) == player && world.continentOf(ownTile) == continent
                    && (muster == World.NONE || grid.distance(ownTile, tile) < grid.distance(muster, tile))) {
                muster = ownTile;
            }
        }
        // Плацдарм из одного города армии не выставит, а подкрепления на чужой материк посуху не дойдут: пока своих
        // городов там мало, войска везут из дома морем.
        int footholds = 0;
        for (int own = 0; own < world.cityCount(); own++) {
            footholds += world.cityOwner(own) == player && world.continentOf(world.cityTile(own)) == continent ? 1 : 0;
        }
        if (muster != World.NONE && footholds < weights.beachheadCities()) {
            Campaign bySea = overseas(world, player, city, need);
            if (bySea == null) {
                // Город в глубине материка: везти к своему плацдарму и идти от него посуху.
                bySea = viaBeachhead(world, player, city, need, muster);
            }
            if (bySea != null) {
                return bySea;
            }
        }
        if (muster != World.NONE) {
            return new Campaign(player, city, tile, world.cityOwner(city), false, muster, World.NONE, World.NONE, need);
        }
        return overseas(world, player, city, need);
    }

    /**
     * Поход к городу в глубине чужого материка через свой плацдарм: транспорт встаёт у своего города на
     * том материке, войска сходят в него и идут к цели посуху.
     *
     * @return {@code null} — плацдарм не у воды, порта дома нет или везти нечем
     */
    private Campaign viaBeachhead(World world, int player, int city, long need, int beachhead) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int continent = world.continentOf(beachhead);
        int bestDrop = World.NONE;
        int bestPort = World.NONE;
        for (int d = 0; d < directions; d++) {
            int drop = neighbors[beachhead * directions + d];
            if (drop == GridTopology.NO_TILE || !world.map().isWater(drop) || Forces.foreign(world, player, drop)) {
                continue;
            }
            int port = port(world, player, world.waterBodyOf(drop), drop, continent);
            if (port != World.NONE && (bestPort == World.NONE
                    || grid.distance(port, drop) < grid.distance(bestPort, bestDrop))) {
                bestPort = port;
                bestDrop = drop;
            }
        }
        if (bestPort == World.NONE || !canShip(world, player, bestPort)) {
            return null;
        }
        return new Campaign(player, city, world.cityTile(city), world.cityOwner(city), true, bestPort, beachhead,
                bestDrop, need);
    }

    /**
     * Подмога гарнизону: юниты владельца города вокруг него (не дальше {@code reliefRadius}, на его материке),
     * каждый — здоровье на большее из атаки и защиты: войдёт в город или ударит по стоящей рядом группе. Берётся
     * долей {@code reliefPercent}.
     */
    private long relief(World world, int city) {
        GridTopology grid = world.map().grid();
        int tile = world.cityTile(city);
        int owner = world.cityOwner(city);
        int continent = world.continentOf(tile);
        long sum = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != owner) {
                continue;
            }
            int at = world.unitTile(unit);
            if (at == tile || grid.distance(at, tile) > weights.reliefRadius() || world.continentOf(at) != continent) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            sum += (long) world.unitHitPoints(unit) * Math.max(def.attack(), def.defense());
        }
        return sum * weights.reliefPercent() / 100;
    }

    /** Поход морем: лучшая высадка и порт к ней; {@code null} — нет ни того, ни другого или нечем везти. */
    private Campaign overseas(World world, int player, int city, long need) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int tile = world.cityTile(city);
        int continent = world.continentOf(tile);
        int bestLanding = World.NONE;
        int bestDrop = World.NONE;
        int bestPort = World.NONE;
        int bestCost = Integer.MAX_VALUE;
        for (int d = 0; d < directions; d++) {
            int landing = neighbors[tile * directions + d];
            if (landing == GridTopology.NO_TILE || world.map().isWater(landing) || world.map().impassable(landing)
                    || world.continentOf(landing) != continent || world.cityAt(landing) != World.NONE
                    || Forces.foreign(world, player, landing)) {
                continue;
            }
            for (int e = 0; e < directions; e++) {
                int drop = neighbors[landing * directions + e];
                if (drop == GridTopology.NO_TILE || !world.map().isWater(drop) || Forces.foreign(world, player, drop)) {
                    continue;
                }
                int port = port(world, player, world.waterBodyOf(drop), drop, continent);
                if (port == World.NONE) {
                    continue;
                }
                // Вода рядом с самим городом лучше: оттуда морская пехота бьёт с борта — за это не жалко
                // пары лишних клеток пути.
                int cost = grid.distance(port, drop) + (grid.distance(drop, tile) == 1 ? 0 : weights.adjacentDrop());
                if (cost < bestCost) {
                    bestCost = cost;
                    bestLanding = landing;
                    bestDrop = drop;
                    bestPort = port;
                }
            }
        }
        if (bestPort == World.NONE || !canShip(world, player, bestPort)) {
            return null;
        }
        return new Campaign(player, city, tile, world.cityOwner(city), true, bestPort, bestLanding, bestDrop, need);
    }

    /**
     * Ближайший к клетке свой город у этого водоёма, но не на материке цели (оттуда везти незачем);
     * {@link World#NONE} — такого нет.
     */
    private static int port(World world, int player, int body, int near, int targetContinent) {
        GridTopology grid = world.map().grid();
        int port = World.NONE;
        for (int city = 0; city < world.cityCount(); city++) {
            int tile = world.cityTile(city);
            if (world.cityOwner(city) == player && world.continentOf(tile) != targetContinent
                    && Forces.touches(world, tile, body)
                    && (port == World.NONE || grid.distance(tile, near) < grid.distance(port, near))) {
                port = tile;
            }
        }
        return port;
    }

    /** Есть ли чем везти войска из порта: свой транспорт у его воды или порт может такой построить. */
    private static boolean canShip(World world, int player, int port) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == player && Forces.transport(world.unitDef(unit))
                    && (world.unitTile(unit) == port || world.map().isWater(world.unitTile(unit))
                    && Forces.touches(world, port, world.waterBodyOf(world.unitTile(unit))))) {
                return true;
            }
        }
        int city = world.cityAt(port);
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (Forces.transport(def) && CityRules.canBuild(world, city, type) == CityRules.Build.OK) {
                return true;
            }
        }
        return false;
    }
}
