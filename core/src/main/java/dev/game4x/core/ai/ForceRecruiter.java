package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.world.World;

/**
 * Набор войск: свободные нападающие с материка, где собирается группа, — ближние раньше — пока их атака
 * не покроет нужную; на каждые {@code coverEvery} нападающих — защитник, прикрывающий стопку. Город
 * не остаётся без гарнизона: из него уходит только лишний боец. Для похода морем — свободные транспорты
 * у воды порта, пока мест не хватит на всю группу, и корабли охраны, если хоть один транспорт сам себя
 * не защитит. Чего не хватило — то {@link #demand} просит построить.
 */
public final class ForceRecruiter implements Recruiter {

    private final MilitaryAi.Weights weights;

    public ForceRecruiter(MilitaryAi.Weights weights) {
        this.weights = weights;
    }

    @Override
    public void recruit(World world, Campaign campaign) {
        int player = campaign.player();
        int target = campaign.targetTile();
        long power = Forces.power(world, player, target);
        int attackers = 0;
        int covers = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                attackers += Forces.attacker(world.unitDef(unit)) ? 1 : 0;
                covers += Forces.cover(world.unitDef(unit)) ? 1 : 0;
            }
        }
        while (power < campaign.need() && attackers + covers < weights.maxGroup()) {
            int unit = nearestFree(world, campaign, true);
            if (unit == World.NONE) {
                break;
            }
            Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.GATHERING);
            power += CombatRules.attackPower(world, unit);
            attackers++;
        }
        int wantedCovers = attackers == 0 ? 0 : (attackers + weights.coverEvery() - 1) / weights.coverEvery();
        while (covers < wantedCovers && attackers + covers < weights.maxGroup()) {
            int unit = nearestFree(world, campaign, false);
            if (unit == World.NONE) {
                break;
            }
            Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.GATHERING);
            covers++;
        }
        if (!campaign.overseas()) {
            return;
        }
        int body = world.waterBodyOf(campaign.drop());
        int size = attackers + covers + demandAttackers(world, campaign, power, attackers + covers);
        int capacity = 0;
        boolean selfEscorting = true;
        int escorts = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.FERRY, target)) {
                capacity += world.unitDef(unit).capacity();
                selfEscorting &= Forces.selfEscorting(world.unitDef(unit));
            }
            escorts += Forces.member(world, player, unit, UnitOrder.ESCORT, target) ? 1 : 0;
        }
        for (int unit = 0; unit < world.unitSlots() && capacity < size; unit++) {
            if (Forces.free(world, player, unit) && Forces.transport(world.unitDef(unit))
                    && world.cargoCount(unit) == 0 && Forces.touches(world, world.unitTile(unit), body)) {
                Forces.enlist(world, unit, UnitOrder.FERRY, target, Forces.GATHERING);
                capacity += world.unitDef(unit).capacity();
                selfEscorting &= Forces.selfEscorting(world.unitDef(unit));
            }
        }
        for (int unit = 0; unit < world.unitSlots() && !selfEscorting && escorts < weights.escorts(); unit++) {
            if (Forces.free(world, player, unit) && Forces.warship(world.unitDef(unit))
                    && Forces.touches(world, world.unitTile(unit), body)) {
                Forces.enlist(world, unit, UnitOrder.ESCORT, target, Forces.GATHERING);
                escorts++;
            }
        }
    }

    /**
     * Ближайший к месту сбора свободный боец с его материка, который может уйти: вне города или из
     * города, где останется хотя бы один свободный боец гарнизона.
     *
     * @param attacker нападающий; иначе защитник
     */
    private static int nearestFree(World world, Campaign campaign, boolean attacker) {
        int player = campaign.player();
        GridTopology grid = world.map().grid();
        int continent = world.continentOf(campaign.muster());
        int best = World.NONE;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!Forces.free(world, player, unit)) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            int tile = world.unitTile(unit);
            if ((attacker ? !Forces.attacker(def) : !Forces.cover(def)) || world.continentOf(tile) != continent
                    || world.cityAt(tile) != World.NONE && spareGuards(world, player, tile) < 2) {
                continue;
            }
            if (best == World.NONE
                    || grid.distance(tile, campaign.muster()) < grid.distance(world.unitTile(best), campaign.muster())) {
                best = unit;
            }
        }
        return best;
    }

    /** Сколько свободных бойцов гарнизона стоит на клетке. */
    private static int spareGuards(World world, int player, int tile) {
        int count = 0;
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            count += Forces.free(world, player, unit) && UnitRole.garrison(world.unitDef(unit)) ? 1 : 0;
        }
        return count;
    }

    @Override
    public MilitaryDemand demand(World world, Campaign campaign) {
        int player = campaign.player();
        int target = campaign.targetTile();
        long power = 0;
        int members = 0;
        int capacity = 0;
        int escorts = 0;
        boolean selfEscorting = true;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                members++;
                power += Forces.attacker(world.unitDef(unit)) ? CombatRules.attackPower(world, unit) : 0;
            } else if (Forces.member(world, player, unit, UnitOrder.FERRY, target)) {
                capacity += world.unitDef(unit).capacity();
                selfEscorting &= Forces.selfEscorting(world.unitDef(unit));
            } else if (Forces.member(world, player, unit, UnitOrder.ESCORT, target)) {
                escorts++;
            }
        }
        int attackers = demandAttackers(world, campaign, power, members);
        if (!campaign.overseas()) {
            return new MilitaryDemand(attackers, 0, 0, campaign.muster(), false);
        }
        int transport = Math.max(0, members + attackers - capacity);
        // Охрана не нужна, только если все транспорты — и уже набранные, и тот, что порт построил бы, —
        // ходят сами.
        int built = bestTransport(world, campaign.muster());
        boolean alone = selfEscorting && (transport == 0 || built != World.NONE
                && Forces.selfEscorting(world.unitTypes().get(built)));
        int missingEscorts = alone ? 0 : Math.max(0, weights.escorts() - escorts);
        return new MilitaryDemand(attackers, transport, missingEscorts, campaign.muster(), true,
                attackers == 0 && (transport > 0 || missingEscorts > 0), 0);
    }

    /** Сколько ещё нападающих нужно, считая по самому сильному типу, какой строят города игрока. */
    private int demandAttackers(World world, Campaign campaign, long power, int members) {
        if (power >= campaign.need()) {
            return 0;
        }
        long best = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != campaign.player()) {
                continue;
            }
            for (int type = 0; type < world.unitTypes().size(); type++) {
                UnitDef def = world.unitTypes().get(type);
                if (Forces.attacker(def) && CityRules.canBuild(world, city, type) == CityRules.Build.OK) {
                    best = Math.max(best, (long) def.attack() * def.hitPoints());
                }
            }
        }
        if (best == 0) {
            return 0;
        }
        int wanted = (int) ((campaign.need() - power + best - 1) / best);
        return Math.max(0, Math.min(wanted, weights.maxGroup() - members));
    }

    /** Транспорт, который строил бы порт: с наибольшей вместимостью; {@link World#NONE} — никакой. */
    private static int bestTransport(World world, int port) {
        int city = world.cityAt(port);
        int best = World.NONE;
        for (int type = 0; city != World.NONE && type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (Forces.transport(def) && CityRules.canBuild(world, city, type) == CityRules.Build.OK
                    && (best == World.NONE || def.capacity() > world.unitTypes().get(best).capacity())) {
                best = type;
            }
        }
        return best;
    }

    @Override
    public void release(World world, Campaign campaign) {
        Forces.release(world, campaign.player(), campaign.targetTile());
    }
}
