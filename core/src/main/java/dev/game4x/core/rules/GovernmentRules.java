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
 * <p>От формы правления зависят способ ускорения производства ({@link #hurry}), предел военной полиции
 * ({@link #militaryPolice}) и содержание юнитов ({@link #unitSupport}: сколько бесплатно, почём сверх того;
 * платит казна в {@code ResearchRules.endTurn}). В правилах без форм правления действуют числа из
 * {@code MoodParams}, а юниты бесплатны.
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

    /**
     * Что праздник формы правления прибавляет клетке, которую обрабатывает празднующий город
     * ({@link GovernmentDef#celebration()}): плоская прибавка щитов клетке, уже дающей щиты, или торговли — уже дающей
     * торговлю.
     *
     * @param kind 0 — еда, 1 — щиты, 2 — торговля
     */
    public static int celebrationBonus(World world, int city, int tile, int kind) {
        if (kind == 0 || !world.cityCelebrating(city)) {
            return 0;
        }
        GovernmentDef government = of(world, world.cityOwner(city));
        if (government == null || government.celebration().isEmpty()) {
            return 0;
        }
        int sum = 0;
        for (dev.game4x.core.effect.Modifier modifier : government.celebration()) {
            if (kind == 1 && modifier.stat() == dev.game4x.core.effect.Stat.SHIELD_TILE_SHIELDS
                    && CityRules.shields(world, tile) > 0) {
                sum += modifier.flat();
            } else if (kind == 2 && modifier.stat() == dev.game4x.core.effect.Stat.TRADE_TILE_COMMERCE
                    && CityRules.commerce(world, tile) > 0) {
                sum += modifier.flat();
            }
        }
        return sum;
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

    /**
     * Сколько юнитов держава содержит бесплатно ({@link GovernmentDef.UnitSupport}): бесплатные на державу и по числу
     * на каждый посёлок, город и мегаполис (размер до {@code GameRules.townMaxSize} — посёлок, до
     * {@code cityMaxSize} — город, больше — мегаполис).
     *
     * Держава без городов не платит ни за кого: содержание идёт с городов, а до первого города (и после последнего)
     * его не с чего брать — иначе поселенец, ещё не основавший столицу, распускался бы за неуплату.
     *
     * @return число юнитов; {@link Integer#MAX_VALUE} — бесплатны все (форма правления так велит, форм нет или нет
     *         городов)
     */
    public static int freeUnits(World world, int player) {
        return freeUnits(world, player, of(world, player));
    }

    /** То же при другой форме правления: для оценки смены правления ({@code ai.GovernmentChoice}). */
    public static int freeUnits(World world, int player, GovernmentDef government) {
        if (player < 0 || player >= world.playerCount() || world.cityCountOf(player) == 0) {
            return Integer.MAX_VALUE;
        }
        if (government == null || government.support().allFree()) {
            return Integer.MAX_VALUE;
        }
        GovernmentDef.UnitSupport support = government.support();
        GameRules rules = world.rules();
        long free = support.free();
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != player) {
                continue;
            }
            int size = world.cityPopulation(city);
            free += size <= rules.townMaxSize() ? support.perTown()
                    : size <= rules.cityMaxSize() ? support.perCity() : support.perMetropolis();
        }
        return (int) Math.min(Integer.MAX_VALUE, free);
    }

    /** Сколько золота за ход держава платит за юнитов сверх бесплатных. */
    public static int unitSupport(World world, int player) {
        return unitSupport(world, player, of(world, player));
    }

    /** То же при другой форме правления. */
    public static int unitSupport(World world, int player, GovernmentDef government) {
        int free = freeUnits(world, player, government);
        if (free == Integer.MAX_VALUE || player >= world.playerCount()) {
            return 0;
        }
        long over = Math.max(0, world.unitCountOf(player) - free);
        return (int) Math.min(Integer.MAX_VALUE, over * government.support().goldPerUnit());
    }

    /** Во сколько золота за ход обойдётся ещё один юнит: ноль, пока бесплатные не кончились. */
    public static int nextUnitSupport(World world, int player) {
        int free = freeUnits(world, player);
        return free == Integer.MAX_VALUE || world.unitCountOf(player) < free ? 0
                : of(world, player).support().goldPerUnit();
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
     * Революция: держава уходит в анархию на {@link GameRules#anarchyTurns} ходов (у религиозных — один ход, решение пользователя от 2026-11-19). В правилах без переходной формы анархии нет: новую форму можно выбирать сразу.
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
                        civ != null && civ.traits().contains(CivDef.RELIGIOUS) ? Math.min(1, turns) : turns);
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
