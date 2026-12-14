package dev.game4x.core.mechanics;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.world.World;

/**
 * Перевозка сухопутных юнитов по морю. Корабль с вместимостью ({@link UnitDef#capacity()}) берёт на
 * борт столько сухопутных юнитов своего владельца. Груз стоит на клетке корабля, в той же стопке, и
 * помнит свой корабль ({@link World#unitCarrier}).
 *
 * <ul>
 *   <li>Посадка — шаг сухопутного юнита на клетку воды, где стоит свой корабль со свободным местом
 *       ({@link UnitRules#move}; проверяет {@link #transportFor}), или {@link #board} в порту: юнит и
 *       корабль стоят в одном городе. Севший на воде становится часовым — его везут.</li>
 *   <li>Корабль ходит вместе с грузом ({@link #relocate}); груз очков движения не тратит.</li>
 *   <li>Высадка — обычный шаг с борта на соседнюю сушу по цене её рельефа; в порту — {@link #unload}.</li>
 *   <li>На воде груз не защищается: отвечает корабль, а погибший корабль уносит груз с собой
 *       ({@link World#removeUnit}). В городе груз стоит в городе и сходит на берег.</li>
 *   <li>Нападать с борта на сушу может только юнит с меткой {@link UnitRules#TAG_AMPHIBIOUS}
 *       ({@link CombatRules#canAttack}).</li>
 * </ul>
 *
 * <p>Авианосец — корабль с меткой {@link #TAG_CARRIES_AIR}: его вместимость — для самолётов, сухопутных он
 * не берёт ({@link #isCarrier}, {@link #hangarSpace}, {@link #carrierFor}). Самолёт на борту стоит в стопке
 * клетки авианосца и ходит вместе с ним; садится и взлетает он перелётом ({@link AirRules#rebase}), в порту —
 * ещё и {@link #board}/{@link #unload}.
 *
 * <p>Проверки — чистые функции; мир меняют {@link #board}, {@link #unload} и {@link #relocate}.
 */
public final class TransportRules {

    /** Корабль с этой меткой возит только авиацию (авианосец). */
    public static final String TAG_CARRIES_AIR = "carries_air";
    /** Корабль с этой меткой возит только тактические ракеты ({@link #TAG_TACTICAL}): атомная подлодка. */
    public static final String TAG_CARRIES_MISSILES = "carries_missiles";
    /** Тактическая ракета: её берёт ракетоносец, и с его борта в море она стреляет ({@link BombardRules}). */
    public static final String TAG_TACTICAL = "tactical_missile";

    /** Почему юнит не может сесть на корабль или сойти с него; {@link #OK} — может. */
    public enum Board {
        OK,
        /** Такого юнита или корабля нет. */
        NO_UNIT,
        /** Корабль таких не возит: сухопутных берёт транспорт, самолёты — авианосец, ракеты — ракетоносец. */
        CANNOT,
        /** Корабль чужой. */
        FOREIGN,
        /** Юнит и корабль стоят на разных клетках. */
        NOT_HERE,
        /** На борту нет места. */
        FULL,
        /** Сесть в порту можно только в городе; сойти без шага — только в городе, не в море. */
        NOT_IN_PORT,
        /** Юнит уже на борту (при посадке) или не на борту (при высадке). */
        ALREADY
    }

    private TransportRules() {
    }

    /** Сухопутный ли юнит этого типа: только таких возят корабли. */
    public static boolean isLand(UnitDef def) {
        return !def.tags().contains(UnitRules.TAG_SEA) && !def.tags().contains(UnitRules.TAG_AIR);
    }

    /** Возит ли юнит этого типа сухопутных: корабль с ненулевой вместимостью, не авианосец и не ракетоносец. */
    public static boolean isTransport(UnitDef def) {
        return def.capacity() > 0 && def.tags().contains(UnitRules.TAG_SEA) && !def.tags().contains(TAG_CARRIES_AIR)
                && !def.tags().contains(TAG_CARRIES_MISSILES);
    }

    /** Ракетоносец ли это: корабль, чья вместимость — для тактических ракет. */
    public static boolean isMissileCarrier(UnitDef def) {
        return def.capacity() > 0 && def.tags().contains(UnitRules.TAG_SEA)
                && def.tags().contains(TAG_CARRIES_MISSILES);
    }

    /** Берёт ли корабль этого типа такой груз: авианосец — самолёты, ракетоносец — ракеты, прочие — сухопутных. */
    public static boolean accepts(UnitDef ship, UnitDef cargo) {
        if (isCarrier(ship)) {
            return cargo.tags().contains(UnitRules.TAG_AIR);
        }
        if (isMissileCarrier(ship)) {
            return cargo.tags().contains(TAG_TACTICAL);
        }
        return isTransport(ship) && isLand(cargo);
    }

    /** Сколько ещё таких юнитов, как этот, возьмёт корабль; ноль — не возит таких или полон. */
    public static int room(World world, int ship, int unit) {
        UnitDef def = world.units().def(ship);
        return accepts(def, world.units().def(unit)) ? Math.max(0, def.capacity() - world.units().cargoCount(ship)) : 0;
    }

    /** Авианосец ли это: корабль, чья вместимость — для самолётов. */
    public static boolean isCarrier(UnitDef def) {
        return def.capacity() > 0 && def.tags().contains(UnitRules.TAG_SEA) && def.tags().contains(TAG_CARRIES_AIR);
    }

    /** Сколько ещё самолётов возьмёт авианосец; у прочих ноль. */
    public static int hangarSpace(World world, int ship) {
        UnitDef def = world.units().def(ship);
        return isCarrier(def) ? Math.max(0, def.capacity() - world.units().cargoCount(ship)) : 0;
    }

    /**
     * Свой авианосец на клетке, который примет самолёт: первый по стопке, у кого есть место. Авианосец, на
     * котором самолёт уже стоит, не в счёт.
     *
     * @return номер корабля или {@link World#NONE}
     */
    public static int carrierFor(World world, int unit, int tile) {
        if (!world.units().air(unit)) {
            return World.NONE;
        }
        int owner = world.units().owner(unit);
        for (int ship = world.units().firstAt(tile); ship != World.NONE; ship = world.units().next(ship)) {
            if (ship != world.units().carrier(unit) && world.units().owner(ship) == owner && hangarSpace(world, ship) > 0) {
                return ship;
            }
        }
        return World.NONE;
    }

    /** Сколько ещё юнитов возьмёт корабль; у не-транспорта ноль. */
    public static int freeSpace(World world, int ship) {
        UnitDef def = world.units().def(ship);
        return isTransport(def) ? Math.max(0, def.capacity() - world.units().cargoCount(ship)) : 0;
    }

    /** На борту ли юнит. */
    public static boolean aboard(World world, int unit) {
        return world.units().carrier(unit) != World.NONE;
    }

    /** На борту ли юнит и при этом в море, а не в порту: с борта он нападает и ходит иначе. */
    public static boolean atSea(World world, int unit) {
        return aboard(world, unit) && world.map().isWater(world.units().tile(unit));
    }

    /**
     * Свой корабль на клетке, который возьмёт юнита на борт: первый по стопке, у кого есть место.
     * Корабль, на котором юнит уже плывёт, не в счёт. Варвары на корабли пока не садятся: их ИИ
     * высаживаться не умеет, а набегу корабль у лагеря иначе служил бы мостом.
     *
     * @return номер корабля или {@link World#NONE}
     */
    public static int transportFor(World world, int unit, int tile) {
        int owner = world.units().owner(unit);
        if (!world.units().land(unit) || owner == world.barbarianPlayer()) {
            return World.NONE;
        }
        for (int ship = world.units().firstAt(tile); ship != World.NONE; ship = world.units().next(ship)) {
            if (ship != world.units().carrier(unit) && world.units().owner(ship) == owner && room(world, ship, unit) > 0) {
                return ship;
            }
        }
        return World.NONE;
    }

    /** Может ли юнит сесть на корабль, стоящий с ним в одном городе. */
    public static Board canBoard(World world, int unit, int ship) {
        if (!world.units().exists(unit) || !world.units().exists(ship)) {
            return Board.NO_UNIT;
        }
        if (!accepts(world.units().def(ship), world.units().def(unit))) {
            return Board.CANNOT;
        }
        if (world.units().owner(unit) != world.units().owner(ship)) {
            return Board.FOREIGN;
        }
        if (world.units().tile(unit) != world.units().tile(ship)) {
            return Board.NOT_HERE;
        }
        if (world.units().carrier(unit) == ship) {
            return Board.ALREADY;
        }
        if (world.cityAt(world.units().tile(unit)) == World.NONE) {
            return Board.NOT_IN_PORT;
        }
        return room(world, ship, unit) > 0 ? Board.OK : Board.FULL;
    }

    /**
     * Юнит садится на корабль в порту. Очков движения не тратит; уйдёт корабль — уйдёт и он.
     *
     * @return {@link Board#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Board board(World world, int unit, int ship) {
        Board verdict = canBoard(world, unit, ship);
        if (verdict == Board.OK) {
            world.units().setCarrier(unit, ship);
        }
        return verdict;
    }

    /** Может ли юнит сойти с корабля, не сходя с места: только в порту. */
    public static Board canUnload(World world, int unit) {
        if (!world.units().exists(unit)) {
            return Board.NO_UNIT;
        }
        if (!aboard(world, unit)) {
            return Board.ALREADY;
        }
        return world.cityAt(world.units().tile(unit)) == World.NONE ? Board.NOT_IN_PORT : Board.OK;
    }

    /**
     * Юнит сходит с корабля в порту и остаётся в городе. В море сойти можно только шагом на сушу.
     *
     * @return {@link Board#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Board unload(World world, int unit) {
        Board verdict = canUnload(world, unit);
        if (verdict == Board.OK) {
            world.units().setCarrier(unit, World.NONE);
        }
        return verdict;
    }

    /**
     * Переставляет юнита на клетку вместе с грузом и решает, на борту ли он после этого: сухопутный на
     * воде садится на свой корабль с местом (без приказа — становится часовым), на суше — сходит на берег.
     * Правил шага не проверяет: это дело того, кто зовёт ({@link UnitRules#move}, бой).
     */
    public static void relocate(World world, int unit, int tile) {
        int from = world.units().tile(unit);
        if (from != tile && world.units().def(unit).capacity() > 0 && world.units().sea(unit)) {
            // Груз — по стопке старой клетки; номера запоминаются заранее, потому что стопка меняется.
            int other = world.units().firstAt(from);
            while (other != World.NONE) {
                int next = world.units().next(other);
                if (world.units().carrier(other) == unit) {
                    world.setUnitTile(other, tile);
                }
                other = next;
            }
        }
        if (world.units().air(unit)) {
            // Самолёт садится на базу, а где её нет — на свой авианосец с местом.
            if (from != tile) {
                int deck = AirRules.base(world, world.units().owner(unit), tile) ? World.NONE : carrierFor(world, unit, tile);
                world.setUnitTile(unit, tile);
                world.units().setCarrier(unit, deck);
            }
            return;
        }
        if (!isLand(world.units().def(unit))) {
            world.setUnitTile(unit, tile);
            return;
        }
        int ship = world.map().isWater(tile) ? transportFor(world, unit, tile) : World.NONE;
        boolean embarked = ship != World.NONE;
        world.setUnitTile(unit, tile);
        if (embarked) {
            world.units().setCarrier(unit, ship);
        } else if (from != tile) {
            world.units().setCarrier(unit, World.NONE);
        }
        // Севший без приказа ждёт, пока его довезут; идущий к цели продолжает свой путь.
        if (embarked && world.units().order(unit) == UnitOrder.NONE.ordinal()) {
            world.units().setJob(unit, 0);
            world.units().setOrder(unit, UnitOrder.SENTRY.ordinal(), World.NONE, 0);
        }
    }
}
