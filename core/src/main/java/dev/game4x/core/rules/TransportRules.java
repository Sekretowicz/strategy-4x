package dev.game4x.core.rules;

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
 * <p>Проверки — чистые функции; мир меняют {@link #board}, {@link #unload} и {@link #relocate}.
 */
public final class TransportRules {

    /** Почему юнит не может сесть на корабль или сойти с него; {@link #OK} — может. */
    public enum Board {
        OK,
        /** Такого юнита или корабля нет. */
        NO_UNIT,
        /** Юнит не сухопутный или корабль никого не возит. */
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

    /** Возит ли юнит этого типа сухопутных: корабль с ненулевой вместимостью. */
    public static boolean isTransport(UnitDef def) {
        return def.capacity() > 0 && def.tags().contains(UnitRules.TAG_SEA);
    }

    /** Сколько ещё юнитов возьмёт корабль; у не-транспорта ноль. */
    public static int freeSpace(World world, int ship) {
        UnitDef def = world.unitDef(ship);
        return isTransport(def) ? Math.max(0, def.capacity() - world.cargoCount(ship)) : 0;
    }

    /** На борту ли юнит. */
    public static boolean aboard(World world, int unit) {
        return world.unitCarrier(unit) != World.NONE;
    }

    /** На борту ли юнит и при этом в море, а не в порту: с борта он нападает и ходит иначе. */
    public static boolean atSea(World world, int unit) {
        return aboard(world, unit) && world.map().isWater(world.unitTile(unit));
    }

    /**
     * Свой корабль на клетке, который возьмёт юнита на борт: первый по стопке, у кого есть место.
     * Корабль, на котором юнит уже плывёт, не в счёт. Варвары на корабли пока не садятся: их ИИ
     * высаживаться не умеет, а набегу корабль у лагеря иначе служил бы мостом.
     *
     * @return номер корабля или {@link World#NONE}
     */
    public static int transportFor(World world, int unit, int tile) {
        int owner = world.unitOwner(unit);
        if (!isLand(world.unitDef(unit)) || owner == world.barbarianPlayer()) {
            return World.NONE;
        }
        for (int ship = world.firstUnitAt(tile); ship != World.NONE; ship = world.nextUnit(ship)) {
            if (ship != world.unitCarrier(unit) && world.unitOwner(ship) == owner && freeSpace(world, ship) > 0) {
                return ship;
            }
        }
        return World.NONE;
    }

    /** Может ли юнит сесть на корабль, стоящий с ним в одном городе. */
    public static Board canBoard(World world, int unit, int ship) {
        if (!world.unitExists(unit) || !world.unitExists(ship)) {
            return Board.NO_UNIT;
        }
        if (!isLand(world.unitDef(unit)) || !isTransport(world.unitDef(ship))) {
            return Board.CANNOT;
        }
        if (world.unitOwner(unit) != world.unitOwner(ship)) {
            return Board.FOREIGN;
        }
        if (world.unitTile(unit) != world.unitTile(ship)) {
            return Board.NOT_HERE;
        }
        if (world.unitCarrier(unit) == ship) {
            return Board.ALREADY;
        }
        if (world.cityAt(world.unitTile(unit)) == World.NONE) {
            return Board.NOT_IN_PORT;
        }
        return freeSpace(world, ship) > 0 ? Board.OK : Board.FULL;
    }

    /**
     * Юнит садится на корабль в порту. Очков движения не тратит; уйдёт корабль — уйдёт и он.
     *
     * @return {@link Board#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Board board(World world, int unit, int ship) {
        Board verdict = canBoard(world, unit, ship);
        if (verdict == Board.OK) {
            world.setUnitCarrier(unit, ship);
        }
        return verdict;
    }

    /** Может ли юнит сойти с корабля, не сходя с места: только в порту. */
    public static Board canUnload(World world, int unit) {
        if (!world.unitExists(unit)) {
            return Board.NO_UNIT;
        }
        if (!aboard(world, unit)) {
            return Board.ALREADY;
        }
        return world.cityAt(world.unitTile(unit)) == World.NONE ? Board.NOT_IN_PORT : Board.OK;
    }

    /**
     * Юнит сходит с корабля в порту и остаётся в городе. В море сойти можно только шагом на сушу.
     *
     * @return {@link Board#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Board unload(World world, int unit) {
        Board verdict = canUnload(world, unit);
        if (verdict == Board.OK) {
            world.setUnitCarrier(unit, World.NONE);
        }
        return verdict;
    }

    /**
     * Переставляет юнита на клетку вместе с грузом и решает, на борту ли он после этого: сухопутный на
     * воде садится на свой корабль с местом (без приказа — становится часовым), на суше — сходит на берег.
     * Правил шага не проверяет: это дело того, кто зовёт ({@link UnitRules#move}, бой).
     */
    public static void relocate(World world, int unit, int tile) {
        int from = world.unitTile(unit);
        if (from != tile && isTransport(world.unitDef(unit))) {
            // Груз — по стопке старой клетки; номера запоминаются заранее, потому что стопка меняется.
            int other = world.firstUnitAt(from);
            while (other != World.NONE) {
                int next = world.nextUnit(other);
                if (world.unitCarrier(other) == unit) {
                    world.setUnitTile(other, tile);
                }
                other = next;
            }
        }
        if (!isLand(world.unitDef(unit))) {
            world.setUnitTile(unit, tile);
            return;
        }
        int ship = world.map().isWater(tile) ? transportFor(world, unit, tile) : World.NONE;
        boolean embarked = ship != World.NONE;
        world.setUnitTile(unit, tile);
        if (embarked) {
            world.setUnitCarrier(unit, ship);
        } else if (from != tile) {
            world.setUnitCarrier(unit, World.NONE);
        }
        // Севший без приказа ждёт, пока его довезут; идущий к цели продолжает свой путь.
        if (embarked && world.unitOrder(unit) == UnitOrder.NONE.ordinal()) {
            world.setUnitJob(unit, 0);
            world.setUnitOrder(unit, UnitOrder.SENTRY.ordinal(), World.NONE, 0);
        }
    }
}
