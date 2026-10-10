package dev.game4x.core.rules;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.world.World;

import java.util.List;

/**
 * Формы правления, как в Civ3: игрок начинает с начальной формы (деспотии); чтобы сменить её,
 * устраивает революцию — на {@link GameRules#anarchyTurns} ходов держава уходит в переходную форму
 * (анархию), а когда та кончается, игрок выбирает новую из тех, чьи технологии знает
 * ({@link #adopt}). Пока он не выбрал, анархия продолжается.
 *
 * <p>От формы правления пока зависят только способ ускорения производства ({@link #hurry}) и
 * предел военной полиции ({@link #militaryPolice}). В правилах без форм правления действуют числа
 * из {@code MoodParams}.
 */
public final class GovernmentRules {

    /** Почему нельзя устроить революцию; {@link #OK} — можно. */
    public enum Revolt {
        OK,
        /** В правилах нет форм правления. */
        NO_GOVERNMENTS,
        /** Игрок не знает ни одной формы правления, кроме своей. */
        NOTHING_TO_ADOPT,
        /** Революция уже идёт. */
        ALREADY
    }

    private GovernmentRules() {
    }

    /** Форма правления игрока или {@code null}, если форм правления в правилах нет. */
    public static GovernmentDef of(World world, int player) {
        int government = world.playerGovernment(player);
        return government == World.NONE ? null : world.rules().governments().get(government);
    }

    /** Идёт ли у игрока революция: он в переходной форме правления. */
    public static boolean inAnarchy(World world, int player) {
        GovernmentDef government = of(world, player);
        return government != null && government.transition();
    }

    /** Ждёт ли держава выбора: анархия кончилась, а новой формы правления игрок ещё не назвал. */
    public static boolean awaitsChoice(World world, int player) {
        return inAnarchy(world, player) && world.playerAnarchy(player) == 0;
    }

    /** Чем игрок ускоряет производство. */
    public static GovernmentDef.Hurry hurry(World world, int player) {
        GovernmentDef government = of(world, player);
        if (government != null) {
            return government.hurry();
        }
        return world.rules().mood().hurryShields() > 0 ? GovernmentDef.Hurry.LABOR : GovernmentDef.Hurry.NONE;
    }

    /** Скольких недовольных, самое большее, успокаивают войска в городе игрока. */
    public static int militaryPolice(World world, int player) {
        GovernmentDef government = of(world, player);
        return government != null ? government.militaryPolice() : world.rules().mood().militaryPolice();
    }

    /** Может ли игрок жить при этой форме правления: она не переходная и её технология известна. */
    public static boolean available(World world, int player, int government) {
        List<GovernmentDef> governments = world.rules().governments();
        if (government < 0 || government >= governments.size() || governments.get(government).transition()) {
            return false;
        }
        int tech = world.techIndex(governments.get(government).requiresTech());
        return tech == World.NONE || world.knows(player, tech);
    }

    /** Можно ли игроку устроить революцию. */
    public static Revolt canRevolt(World world, int player) {
        if (world.playerGovernment(player) == World.NONE) {
            return Revolt.NO_GOVERNMENTS;
        }
        if (inAnarchy(world, player)) {
            return Revolt.ALREADY;
        }
        for (int government = 0; government < world.rules().governments().size(); government++) {
            if (government != world.playerGovernment(player) && available(world, player, government)) {
                return Revolt.OK;
            }
        }
        return Revolt.NOTHING_TO_ADOPT;
    }

    /**
     * Революция: держава уходит в анархию на {@link GameRules#anarchyTurns} ходов (у религиозных —
     * не дольше двух). В правилах без переходной формы анархии нет: новую форму можно выбирать сразу.
     *
     * @return {@link Revolt#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Revolt revolt(World world, int player) {
        Revolt verdict = canRevolt(world, player);
        if (verdict != Revolt.OK) {
            return verdict;
        }
        List<GovernmentDef> governments = world.rules().governments();
        for (int government = 0; government < governments.size(); government++) {
            if (governments.get(government).transition()) {
                CivDef civ = world.playerCiv(player);
                int turns = world.rules().anarchyTurns();
                world.setPlayerGovernment(player, government);
                world.setPlayerAnarchy(player,
                        civ != null && civ.traits().contains(CivDef.RELIGIOUS) ? Math.min(2, turns) : turns);
                break;
            }
        }
        return Revolt.OK;
    }

    /** Может ли игрок сейчас принять эту форму правления: революция кончилась (или анархии в правилах нет). */
    public static boolean canAdopt(World world, int player, int government) {
        if (!available(world, player, government) || government == world.playerGovernment(player)) {
            return false;
        }
        if (awaitsChoice(world, player)) {
            return true;
        }
        if (inAnarchy(world, player)) {
            return false;
        }
        // Без переходной формы в правилах смена мгновенна.
        for (GovernmentDef def : world.rules().governments()) {
            if (def.transition()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Игрок принимает форму правления.
     *
     * @return {@code false}, если сейчас так нельзя (см. {@link #canAdopt}); тогда ничего не меняется
     */
    public static boolean adopt(World world, int player, int government) {
        if (!canAdopt(world, player, government)) {
            return false;
        }
        world.setPlayerGovernment(player, government);
        world.setPlayerAnarchy(player, 0);
        return true;
    }

    /** Конец хода игрока: анархия на ход ближе к концу. */
    public static void endTurn(World world, int player) {
        if (world.playerAnarchy(player) > 0) {
            world.setPlayerAnarchy(player, world.playerAnarchy(player) - 1);
        }
    }
}
