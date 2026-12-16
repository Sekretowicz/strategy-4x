package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.world.World;

/**
 * Набор войск: свободные нападающие, которые дойдут до места сбора посуху ({@link LandReach}), — сильные
 * раньше — пока их атака не покроет нужную; в полной, но слабой группе свободный посильнее сменяет слабейшего;
 * на каждые {@code coverEvery} нападающих — защитник, прикрывающий стопку. Город
 * не остаётся без гарнизона: из него уходит только лишний боец — сверх того, что нужно для порядка,
 * усмирения и против перехода города ({@link Garrison}). Для похода морем — свободные транспорты
 * у воды порта, пока мест не хватит на всю группу, и корабли охраны, если хоть один транспорт сам себя
 * не защитит. Чего не хватило — то {@link #demand} просит построить.
 */
public final class ForceRecruiter implements Recruiter {

    private final MilitaryAi.Weights weights;
    /** Не дальше стольких клеток от порта корабли служат походу ({@link Forces#nearPort}). */
    private final int shipReach;

    public ForceRecruiter(MilitaryAi.Weights weights) {
        this(weights, ProductionPlanner.Weights.DEFAULT.shipyardReach());
    }

    /** @param shipReach не дальше стольких клеток от порта корабли служат походу */
    ForceRecruiter(MilitaryAi.Weights weights, int shipReach) {
        this.weights = weights;
        this.shipReach = shipReach;
    }

    @Override
    public void recruit(World world, Campaign campaign) {
        int player = campaign.player();
        int target = campaign.targetTile();
        LandReach reach = new LandReach(world, player, campaign.muster());
        // Место сбора могло смениться (порт выбирается заново каждый ход): кто до нового не дойдёт, тот свободен
        // и места в группе не занимает.
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)
                    && world.units().orderJob(unit) == Forces.GATHERING && world.units().carrier(unit) == World.NONE
                    && !reach.covers(world.units().tile(unit))) {
                UnitOrders.wake(world, unit);
            }
            // Так же и корабли, ещё не вышедшие с конвоем, вдали от нового порта.
            boolean ship = Forces.member(world, player, unit, UnitOrder.FERRY, target) && world.units().cargoCount(unit) == 0
                    || Forces.member(world, player, unit, UnitOrder.ESCORT, target)
                    && world.units().orderJob(unit) == Forces.GATHERING;
            if (ship && campaign.overseas() && !Forces.nearPort(world, world.units().tile(unit), campaign.muster(), shipReach)) {
                UnitOrders.wake(world, unit);
            }
        }
        long power = Forces.power(world, player, target);
        int attackers = 0;
        int covers = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                attackers += Forces.attacker(world.units().def(unit)) ? 1 : 0;
                covers += Forces.cover(world.units().def(unit)) ? 1 : 0;
            }
        }
        while (power < campaign.need() && attackers + covers < weights.maxGroup()) {
            int unit = bestFree(world, campaign, reach, true);
            if (unit == World.NONE) {
                break;
            }
            Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.GATHERING);
            power += CombatRules.attackPower(world, unit);
            attackers++;
        }
        // Группа полна, а сил мало: слабейшего из ещё не выступивших сменяет свободный посильнее — так
        // группа крепнет, когда города достраивают бойцов получше.
        while (power < campaign.need() && attackers + covers >= weights.maxGroup()) {
            int weakest = weakestGathering(world, player, target);
            int unit = bestFree(world, campaign, reach, true);
            if (weakest == World.NONE || unit == World.NONE
                    || CombatRules.attackPower(world, unit) <= CombatRules.attackPower(world, weakest)) {
                break;
            }
            power += CombatRules.attackPower(world, unit) - CombatRules.attackPower(world, weakest);
            UnitOrders.wake(world, weakest);
            Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.GATHERING);
        }
        // Сумма сил ещё не шансы: пока в группе никто не может измотать защитников, свободный боец, который может, идёт в
        // неё — в полной группе вместо слабейшего из ещё не выступивших.
        if (attackers > 0 && !Forces.groupWears(world, player, target, weights.wearPermille())) {
            int unit = bestFree(world, campaign, reach, true);
            if (unit != World.NONE && Forces.wears(world, world.units().def(unit), target, weights.wearPermille())) {
                int weakest = attackers + covers < weights.maxGroup() ? World.NONE : weakestGathering(world, player, target);
                if (weakest != World.NONE || attackers + covers < weights.maxGroup()) {
                    if (weakest != World.NONE) {
                        power -= CombatRules.attackPower(world, weakest);
                        UnitOrders.wake(world, weakest);
                    } else {
                        attackers++;
                    }
                    Forces.enlist(world, unit, UnitOrder.ASSAULT, target, Forces.GATHERING);
                    power += CombatRules.attackPower(world, unit);
                }
            }
        }
        int wantedCovers = attackers == 0 ? 0 : (attackers + weights.coverEvery() - 1) / weights.coverEvery();
        while (covers < wantedCovers && attackers + covers < weights.maxGroup()) {
            int unit = bestFree(world, campaign, reach, false);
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
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.FERRY, target)) {
                capacity += world.units().def(unit).capacity();
                selfEscorting &= Forces.selfEscorting(world.units().def(unit));
            }
            escorts += Forces.member(world, player, unit, UnitOrder.ESCORT, target) ? 1 : 0;
        }
        // Корабли зовут ближайшие к порту: первый по номеру мог стоять на другом краю океана, и конвой ждал
        // его десятки ходов.
        while (capacity < size) {
            int ship = nearestShip(world, campaign, body, true);
            if (ship == World.NONE) {
                break;
            }
            Forces.enlist(world, ship, UnitOrder.FERRY, target, Forces.GATHERING);
            capacity += world.units().def(ship).capacity();
            selfEscorting &= Forces.selfEscorting(world.units().def(ship));
        }
        // Охрана, которая придёт в порт позже, чем порт построил бы свою, нужду не закрывает: производство строит
        // охрану у порта, а придя, своя сменяет дальнюю. Иначе охрану звали через весь океан, её топили по пути, и
        // транспорты с войсками ждали в порту десятки ходов (США в «WWII in the Pacific»).
        int buildTurns = escortBuildTurns(world, campaign.muster());
        int near = 0;
        int far = World.NONE;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ESCORT, target)) {
                if (nearEscort(world, unit, true, campaign.muster(), buildTurns)) {
                    near++;
                } else {
                    far = unit;
                }
            }
        }
        while (!selfEscorting && near < weights.escorts()) {
            int ship = nearestShip(world, campaign, body, false);
            if (ship == World.NONE) {
                break;
            }
            boolean close = nearEscort(world, ship, false, campaign.muster(), buildTurns);
            // Дальняя уже идёт: вторую дальнюю не зовут.
            if (!close && escorts >= weights.escorts()) {
                break;
            }
            Forces.enlist(world, ship, UnitOrder.ESCORT, target, Forces.GATHERING);
            escorts++;
            if (close) {
                near++;
                if (far != World.NONE) {
                    UnitOrders.wake(world, far);
                    far = World.NONE;
                    escorts--;
                }
            }
        }
    }

    /**
     * За сколько ходов порт построит свой лучший боевой корабль; {@link Integer#MAX_VALUE} — не построит (тогда
     * ждать стоит любую охрану).
     */
    private static int escortBuildTurns(World world, int port) {
        int city = world.cityAt(port);
        int best = Integer.MAX_VALUE;
        for (int type = 0; city != World.NONE && type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (Forces.warship(def) && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                int turns = CityProduction.turnsToBuild(def.cost(), world.cities().shieldStock(city), CityYield.cityShields(world, city));
                best = turns < 0 ? best : Math.min(best, turns);
            }
        }
        return best;
    }

    /**
     * Закрывает ли корабль охраны нужду замысла: уже идёт с конвоем или дойдёт до порта не позже, чем порт построил бы
     * свой ({@code buildTurns}).
     *
     * @param member корабль уже в охране замысла (тогда его стадия что-то значит)
     */
    private static boolean nearEscort(World world, int ship, boolean member, int port, int buildTurns) {
        if (member && world.units().orderJob(ship) == Forces.UNDER_WAY || buildTurns == Integer.MAX_VALUE) {
            return true;
        }
        int moves = Math.max(1, world.units().def(ship).moves());
        return (world.map().grid().distance(world.units().tile(ship), port) + moves - 1) / moves <= buildTurns;
    }

    /**
     * Ближайший к порту замысла свободный корабль у его воды; при равенстве — меньший номер.
     *
     * @param transport пустой транспорт; иначе боевой корабль
     */
    private int nearestShip(World world, Campaign campaign, int body, boolean transport) {
        GridTopology grid = world.map().grid();
        int best = World.NONE;
        int bestDistance = Integer.MAX_VALUE;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.free(world, campaign.player(), unit)) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            if ((transport ? !Forces.transport(def) || world.units().cargoCount(unit) > 0 : !Forces.warship(def))
                    || !Forces.touches(world, world.units().tile(unit), body)
                    || !Forces.nearPort(world, world.units().tile(unit), campaign.muster(), shipReach)) {
                continue;
            }
            int distance = grid.distance(world.units().tile(unit), campaign.muster());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = unit;
            }
        }
        return best;
    }

    /**
     * Свободный боец, который может уйти (вне города или из города, где останется хотя бы один свободный
     * боец гарнизона) и дойдёт до места сбора посуху. Нападающий — сильнейший, защитник — ближайший; при
     * равенстве — ближний, затем меньший номер.
     *
     * @param attacker нападающий; иначе защитник
     */
    /** Слабейший нападающий группы из ещё не выступивших и не на борту; {@link World#NONE} — такого нет. */
    private static int weakestGathering(World world, int player, int target) {
        int weakest = World.NONE;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)
                    && world.units().orderJob(unit) == Forces.GATHERING && world.units().carrier(unit) == World.NONE
                    && Forces.attacker(world.units().def(unit)) && (weakest == World.NONE
                    || CombatRules.attackPower(world, unit) < CombatRules.attackPower(world, weakest))) {
                weakest = unit;
            }
        }
        return weakest;
    }

    private int bestFree(World world, Campaign campaign, LandReach reach, boolean attacker) {
        int occupationGarrison = weights.occupationGarrison();
        int player = campaign.player();
        GridTopology grid = world.map().grid();
        int best = World.NONE;
        int bestPower = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!Forces.free(world, player, unit)) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            int tile = world.units().tile(unit);
            if ((attacker ? !Forces.attacker(def) : !Forces.cover(def)) || !reach.covers(tile)) {
                continue;
            }
            int power = attacker ? CombatRules.attackPower(world, unit) : 0;
            if (best != World.NONE && (power < bestPower || power == bestPower
                    && grid.distance(tile, campaign.muster()) >= grid.distance(world.units().tile(best), campaign.muster()))) {
                continue;
            }
            // Гарнизон города проверяется последним: это обход всей стопки, а нужен он только лучшему кандидату.
            if (!spare(world, player, unit, occupationGarrison)) {
                continue;
            }
            best = unit;
            bestPower = power;
        }
        return best;
    }

    /**
     * Может ли свободный юнит уйти из своей клетки: вне города — всегда, из города — если там останется хотя бы
     * один свободный боец гарнизона и город отпускает бойцов в поход ({@link Garrison#spareForCampaign}).
     */
    static boolean spare(World world, int player, int unit, int occupationGarrison) {
        int tile = world.units().tile(unit);
        return world.cityAt(tile) == World.NONE || spareGuards(world, player, tile) >= 2
                && Garrison.spareForCampaign(world, world.cityAt(tile), occupationGarrison);
    }

    /** Сколько свободных бойцов гарнизона стоит на клетке; больше двух не считает — больше и не спрашивают. */
    private static int spareGuards(World world, int player, int tile) {
        int count = 0;
        for (int unit = world.units().firstAt(tile); unit != World.NONE && count < 2; unit = world.units().next(unit)) {
            count += Forces.free(world, player, unit) && UnitRole.garrison(world.units().def(unit)) ? 1 : 0;
        }
        return count;
    }

    @Override
    public MilitaryDemand demand(World world, Campaign campaign) {
        int player = campaign.player();
        int target = campaign.targetTile();
        int buildTurns = campaign.overseas() ? escortBuildTurns(world, campaign.muster()) : Integer.MAX_VALUE;
        long power = 0;
        int members = 0;
        int capacity = 0;
        int escorts = 0;
        boolean selfEscorting = true;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (Forces.member(world, player, unit, UnitOrder.ASSAULT, target)) {
                members++;
                power += Forces.attacker(world.units().def(unit)) ? CombatRules.attackPower(world, unit) : 0;
            } else if (Forces.member(world, player, unit, UnitOrder.FERRY, target)) {
                capacity += world.units().def(unit).capacity();
                selfEscorting &= Forces.selfEscorting(world.units().def(unit));
            } else if (Forces.member(world, player, unit, UnitOrder.ESCORT, target)) {
                escorts += nearEscort(world, unit, true, campaign.muster(), buildTurns) ? 1 : 0;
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
            // Сил по сумме хватает, но измотать защитников некому: нужен боец посильнее, он сменит слабейшего.
            return Forces.groupWears(world, campaign.player(), campaign.targetTile(), weights.wearPermille()) ? 0 : 1;
        }
        long best = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != campaign.player()) {
                continue;
            }
            for (int type = 0; type < world.unitTypes().size(); type++) {
                UnitDef def = world.unitTypes().get(type);
                if (Forces.attacker(def) && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                    best = Math.max(best, (long) def.attack() * def.hitPoints());
                }
            }
        }
        if (best == 0) {
            return 0;
        }
        int wanted = (int) ((campaign.need() - power + best - 1) / best);
        // В полной группе новые бойцы сменят слабейших (см. recruit), поэтому свободные места — не предел.
        return Math.max(0, Math.min(wanted, members >= weights.maxGroup() ? weights.attackerSlots()
                : weights.maxGroup() - members));
    }

    /** Транспорт, который строил бы порт: с наибольшей вместимостью; {@link World#NONE} — никакой. */
    private static int bestTransport(World world, int port) {
        int city = world.cityAt(port);
        int best = World.NONE;
        for (int type = 0; city != World.NONE && type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (Forces.transport(def) && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK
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
