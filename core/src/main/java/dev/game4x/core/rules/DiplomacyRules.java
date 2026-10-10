package dev.game4x.core.rules;

import dev.game4x.core.world.World;

/**
 * Отношения между игроками — пока только война и мир. Партия начинается миром всех со всеми; с
 * варварами воюют все и всегда. Войну объявляют {@link #declareWar} или самим нападением: удар по
 * юниту и захват города игрока, с которым мир, объявляют ему войну ({@link #provoke}). Договоров,
 * союзов, репутации и усталости от войны нет.
 */
public final class DiplomacyRules {

    /** Можно ли объявить войну; всё, кроме {@link #OK}, — причина отказа. */
    public enum War {
        OK,
        /** Самому себе. */
        SELF,
        /** Такого игрока в партии нет. */
        NO_PLAYER,
        /** С варварами война идёт всегда — объявлять нечего. */
        BARBARIANS,
        /** У игрока не осталось ни города, ни юнита. */
        DEAD,
        ALREADY_AT_WAR
    }

    /** Можно ли заключить мир; всё, кроме {@link #OK}, — причина отказа. */
    public enum Peace {
        OK,
        SELF,
        NO_PLAYER,
        /** С варварами мира не бывает. */
        BARBARIANS,
        ALREADY_AT_PEACE
    }

    private DiplomacyRules() {
    }

    /** Воюют ли двое: записана война или один из них — варвары. */
    public static boolean atWar(World world, int player, int other) {
        if (player == other) {
            return false;
        }
        return player == world.barbarianPlayer() || other == world.barbarianPlayer() || world.atWar(player, other);
    }

    /** Воюет ли игрок хоть с одним другим игроком; варвары не в счёт. */
    public static boolean atWar(World world, int player) {
        for (int other = 0; other < world.playerCount(); other++) {
            if (world.atWar(player, other)) {
                return true;
            }
        }
        return false;
    }

    public static War canDeclareWar(World world, int player, int target) {
        if (player == target) {
            return War.SELF;
        }
        if (!exists(world, player) || !exists(world, target)) {
            return War.NO_PLAYER;
        }
        if (player == world.barbarianPlayer() || target == world.barbarianPlayer()) {
            return War.BARBARIANS;
        }
        if (world.atWar(player, target)) {
            return War.ALREADY_AT_WAR;
        }
        return world.playerAlive(player) && world.playerAlive(target) ? War.OK : War.DEAD;
    }

    /**
     * Игрок объявляет войну другому.
     *
     * @return {@link War#OK}, если война объявлена; иначе причина отказа, и ничего не меняется
     */
    public static War declareWar(World world, int player, int target) {
        War verdict = canDeclareWar(world, player, target);
        if (verdict == War.OK) {
            world.setWar(player, target, true);
        }
        return verdict;
    }

    public static Peace canMakePeace(World world, int player, int target) {
        if (player == target) {
            return Peace.SELF;
        }
        if (!exists(world, player) || !exists(world, target)) {
            return Peace.NO_PLAYER;
        }
        if (player == world.barbarianPlayer() || target == world.barbarianPlayer()) {
            return Peace.BARBARIANS;
        }
        return world.atWar(player, target) ? Peace.OK : Peace.ALREADY_AT_PEACE;
    }

    /**
     * Двое заключают мир. Согласия второй стороны здесь не спрашивают: кто на что согласен, решает тот,
     * кто зовёт, — переговоров в ядре ещё нет.
     *
     * @return {@link Peace#OK}, если мир заключён; иначе причина отказа, и ничего не меняется
     */
    public static Peace makePeace(World world, int player, int target) {
        Peace verdict = canMakePeace(world, player, target);
        if (verdict == Peace.OK) {
            world.setWar(player, target, false);
        }
        return verdict;
    }

    /**
     * Игрок напал на другого: если между ними мир, это объявление войны. Зовут правила боя и захвата.
     *
     * @return началась ли этим война
     */
    public static boolean provoke(World world, int player, int target) {
        return declareWar(world, player, target) == War.OK;
    }

    private static boolean exists(World world, int player) {
        return player >= 0 && player <= world.barbarianPlayer();
    }
}
