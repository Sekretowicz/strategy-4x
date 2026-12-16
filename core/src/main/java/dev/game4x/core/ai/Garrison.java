package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.GovernmentRules;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.OccupationRules;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.world.World;

/**
 * Сколько бойцов ИИ держит в городе ради порядка — помимо обороны, которую считает
 * {@link ProductionPlanner}: военная полиция, усмирение сопротивления и защита от перехода города к
 * сопернику ({@link OccupationRules}). Свободные бойцы идут в города, где их не хватает.
 */
final class Garrison {

    /** Шанс перехода города за ход, с которым ИИ мирится: полпроцента, в миллионных. */
    static final int FLIP_RISK = OccupationRules.CHANCE_SCALE / 200;

    private Garrison() {
    }

    /**
     * Нужный гарнизон города, в юнитах; меньше одного не бывает.
     *
     * <ul>
     *   <li>полиция: столько бойцов, сколько недовольных они успокоят, — но не больше предела формы правления
     *       владельца ({@link GovernmentRules#militaryPolice}): сверх него полицейский лица не даёт;</li>
     *   <li>усмирение: по бойцу на сопротивляющегося жителя — столько за ход и можно усмирить;</li>
     *   <li>переход: гарнизон, при котором шанс города уйти к сопернику за ход не выше {@link #FLIP_RISK}
     *       ({@link OccupationRules#garrisonFor}): полная защита каждого пограничного города оставила бы
     *       державу без войска.</li>
     * </ul>
     *
     * @param cap больше стольких бойцов ради усмирения и против перехода город не держит: давление
     *            большого чужого города гарнизоном не перекрыть, его снимают культура и ассимиляция
     */
    static int wanted(World world, int city, int cap) {
        int wanted = 1;
        if (world.rules().mood().active()) {
            wanted = Math.max(wanted, Math.min(GovernmentRules.militaryPolice(world, world.cities().owner(city)),
                    MoodRules.policeFaces(world, city) + MoodRules.unhappy(MoodRules.mood(world, city))));
        }
        return Math.max(wanted, hold(world, city, cap));
    }

    /**
     * Гарнизон, который город не отдаёт и в поход: усмирение и защита от перехода, не меньше одного бойца.
     * Полицию сверх этого поход забрать может — порядок тогда держат развлекатели, а город теряет в урожае,
     * но не уходит к врагу.
     */
    static int hold(World world, int city, int cap) {
        int occupation = Math.max(world.cities().resisters(city), OccupationRules.garrisonFor(world, city, FLIP_RISK));
        return Math.max(1, Math.min(cap, occupation));
    }

    /** Может ли город отдать бойца в поход: и без него останется гарнизон, который отдавать нельзя. */
    static boolean spareForCampaign(World world, int city, int cap) {
        return standing(world, city) > hold(world, city, cap);
    }

    /** Годится ли юнит в гарнизон: сухопутный, с атакой или защитой. */
    static boolean soldier(World world, int unit) {
        UnitDef def = world.units().def(unit);
        return world.units().land(unit) && (def.attack() > 0 || def.defense() > 0);
    }

    /** Сколько бойцов владельца стоит в городе и никуда не собирается: без приказа идти или воевать. */
    static int standing(World world, int city) {
        int owner = world.cities().owner(city);
        int count = 0;
        for (int unit = world.units().firstAt(world.cities().tile(city)); unit != World.NONE; unit = world.units().next(unit)) {
            count += Forces.free(world, owner, unit) && soldier(world, unit) ? 1 : 0;
        }
        return count;
    }

    /** Может ли город отпустить бойца в другой город: и без него в городе останется нужный гарнизон. */
    static boolean spare(World world, int city, int cap) {
        return standing(world, city) > wanted(world, city, cap);
    }

    /**
     * Свободные бойцы идут в города игрока, где гарнизона не хватает: ближайший к городу из тех, кто стоит в
     * поле или в городе с лишними бойцами и может дойти посуху. Идущий помнит цель приказом
     * {@link UnitOrder#GO_TO}; такие уже считаются за гарнизон города, куда идут.
     */
    static void reinforce(World world, int player, int cap, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        GridTopology grid = world.map().grid();
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != player) {
                continue;
            }
            int tile = world.cities().tile(city);
            int missing = wanted(world, city, cap) - standing(world, city);
            for (int unit = 0; unit < world.units().slots() && missing > 0; unit++) {
                missing -= world.units().exists(unit) && world.units().owner(unit) == player
                        && world.units().order(unit) == UnitOrder.GO_TO.ordinal() && world.units().goal(unit) == tile
                        && soldier(world, unit) ? 1 : 0;
            }
            if (missing <= 0) {
                continue;
            }
            LandReach reach = new LandReach(world, player, tile);
            for (; missing > 0; missing--) {
                int best = World.NONE;
                for (int unit = 0; unit < world.units().slots(); unit++) {
                    if (!Forces.free(world, player, unit) || !soldier(world, unit)) {
                        continue;
                    }
                    int at = world.units().tile(unit);
                    int home = world.cityAt(at);
                    if (at == tile || !reach.covers(at) || home != World.NONE && !spare(world, home, cap)) {
                        continue;
                    }
                    if (best == World.NONE || grid.distance(at, tile) < grid.distance(world.units().tile(best), tile)) {
                        best = unit;
                    }
                }
                if (best == World.NONE) {
                    break;
                }
                UnitOrders.goTo(world, best, tile, pathfinder, scratch);
            }
        }
    }
}
