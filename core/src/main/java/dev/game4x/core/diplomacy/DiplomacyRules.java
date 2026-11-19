package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

/**
 * Отношения между игроками — пока только война и мир. Партия начинается миром всех со всеми; с
 * варварами воюют все и всегда. Войну объявляют {@link #declareWar} или самим нападением: удар по
 * юниту и захват города игрока, с которым мир, объявляют ему войну ({@link #provoke}).
 *
 * <p>Игроки знакомятся, когда их юниты и границы сходятся ({@link #updateContacts}); знакомый может
 * учредить посольство в столице другого ({@link #establishEmbassy}). Сделки — {@link DealRules}.
 * Отношение игроков друг к другу — {@link AttitudeRules}; усталости от войны нет.
 *
 * <p>Сценарий может зафиксировать отношения пары ({@link #lock}): союзники не воюют друг с другом,
 * а с противниками союза не мирятся.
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
        ALREADY_AT_WAR,
        /** Мир с этим игроком задан сценарием навсегда: они в одном союзе. */
        LOCKED
    }

    /** Можно ли заключить мир; всё, кроме {@link #OK}, — причина отказа. */
    public enum Peace {
        OK,
        SELF,
        NO_PLAYER,
        /** С варварами мира не бывает. */
        BARBARIANS,
        ALREADY_AT_PEACE,
        /** Война с этим игроком задана сценарием навсегда: их союзы воюют. */
        LOCKED
    }

    /** Можно ли учредить посольство; всё, кроме {@link #OK}, — причина отказа. */
    public enum Embassy {
        OK,
        SELF,
        NO_PLAYER,
        BARBARIANS,
        /** В правилах нет дипломатии ({@code GameRules.diplomacy} не задан). */
        NO_DIPLOMACY,
        /** Игроки не знакомы. */
        NO_CONTACT,
        /** Игрок не знает технологии с меткой {@link TechDef#TAG_EMBASSY}. */
        NO_TECH,
        /** У второй стороны нет столицы. */
        NO_CAPITAL,
        /** Не хватает золота. */
        NO_GOLD,
        AT_WAR,
        ALREADY
    }

    private DiplomacyRules() {
    }

    // ---- Знакомство и посольства

    /** Знакомы ли игроки; с собой — всегда, с варварами — никогда (говорить с ними не о чем). */
    public static boolean hasContact(World world, int player, int other) {
        if (player == other) {
            return true;
        }
        if (player >= world.playerCount() || other >= world.playerCount()) {
            return false;
        }
        return world.hasContact(player, other);
    }

    /**
     * Знакомит игроков, чьи владения сошлись: юнит или клетка границ одного стоит на соседней клетке
     * (или той же) с юнитом, городом или клеткой границ другого. Город стоит в своих границах, поэтому
     * его отдельно не смотрим. Зовётся в конце хода; варвары ни с кем не знакомятся.
     */
    public static void updateContacts(World world) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int tiles = grid.tileCount();
        if (world.fog()) {
            meetBySight(world);
        }
        // Юниты одной клетки — всегда одного владельца (чужие в стопку не встают), поэтому за всю стопку говорит
        // первый: так обход не растёт квадратом от размера стопок.
        for (int tile = 0; tile < tiles; tile++) {
            int owner = world.tileOwner(tile);
            int units = stackOwner(world, tile);
            if (owner == World.NONE && units == World.NONE) {
                continue;
            }
            // Сама клетка: граница одного и юнит другого на ней.
            meetTile(world, owner, tile);
            meetTile(world, units, tile);
            for (int d = 0; d < directions; d++) {
                int next = neighbors[tile * directions + d];
                if (next == GridTopology.NO_TILE) {
                    continue;
                }
                meetTile(world, owner, next);
                meetTile(world, units, next);
            }
        }
    }

    /**
     * Знакомство по зрению (только с туманом войны): игрок видит юнит или город другого — они знакомы, даже если
     * границы не сошлись. Без тумана видно всё, и это знакомило бы всех с первого хода.
     */
    private static void meetBySight(World world) {
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit)) {
                seenBy(world, world.unitOwner(unit), world.unitTile(unit));
            }
        }
        for (int city = 0; city < world.cityCount(); city++) {
            seenBy(world, world.cityOwner(city), world.cityTile(city));
        }
    }

    private static void seenBy(World world, int owner, int tile) {
        if (owner < 0 || owner >= world.playerCount()) {
            return;
        }
        for (int player = 0; player < world.playerCount(); player++) {
            if (player != owner && !world.hasContact(player, owner) && world.visible(player, tile)) {
                meet(world, player, owner);
            }
        }
    }

    /** Владелец юнитов на клетке или {@link World#NONE}, если их нет. */
    private static int stackOwner(World world, int tile) {
        int first = world.firstUnitAt(tile);
        return first == World.NONE ? World.NONE : world.unitOwner(first);
    }

    /** Знакомит игрока со всеми, кто есть на клетке: её владельцем и хозяином юнитов на ней. */
    private static void meetTile(World world, int player, int tile) {
        if (player == World.NONE || player >= world.playerCount()) {
            return;
        }
        meet(world, player, world.tileOwner(tile));
        meet(world, player, stackOwner(world, tile));
    }

    /**
     * Можно ли заговорить с хозяином чужого юнита, как из меню клетки оригинала («Contact Netherlands, ...»): юнит
     * виден игроку, хозяин — не он и не варвары. Знакомство для этого не нужно — его даёт {@link #contact}.
     */
    public static boolean canContact(World world, int player, int unit) {
        if (!world.unitExists(unit) || player < 0 || player >= world.playerCount()) {
            return false;
        }
        int owner = world.unitOwner(unit);
        return owner != player && owner >= 0 && owner < world.playerCount()
                && world.visible(player, world.unitTile(unit));
    }

    /**
     * Игрок окликает хозяина видимого юнита: незнакомые знакомятся сразу, не дожидаясь конца хода.
     *
     * @return хозяин юнита или {@link World#NONE}, если окликнуть нельзя ({@link #canContact})
     */
    public static int contact(World world, int player, int unit) {
        if (!canContact(world, player, unit)) {
            return World.NONE;
        }
        int owner = world.unitOwner(unit);
        meet(world, player, owner);
        return owner;
    }

    private static void meet(World world, int player, int other) {
        if (other != World.NONE && other != player && other < world.playerCount()
                && !world.hasContact(player, other)) {
            world.setContact(player, other);
        }
    }

    /** Столица игрока или {@link World#NONE}, если её нет. */
    public static int capital(World world, int player) {
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player && world.isCapital(city)) {
                return city;
            }
        }
        return World.NONE;
    }

    /**
     * Открыто ли игроку умение технологий с меткой: он знает хоть одну такую. Если такой технологии в
     * игре нет вовсе, умение открыто всем — иначе в правилах без неё оно было бы недоступно никому.
     */
    public static boolean knowsTag(World world, int player, String tag) {
        boolean exists = false;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (world.techs().get(tech).tags().contains(tag)) {
                if (world.knows(player, tech)) {
                    return true;
                }
                exists = true;
            }
        }
        return !exists;
    }

    /** Есть ли у одной из сторон посольство у другой: этого довольно для соглашений и торговли контактами. */
    public static boolean embassyBetween(World world, int player, int other) {
        return world.hasEmbassy(player, other) || world.hasEmbassy(other, player);
    }

    /** Может ли игрок учредить посольство в столице другого за обычную цену ({@code DiplomacyParams.embassyCost}). */
    public static Embassy canEstablishEmbassy(World world, int player, int host) {
        return canEstablishEmbassy(world, player, host, world.rules().diplomacy().embassyCost());
    }

    /** То же за другую цену: миссия экрана шпионажа считает её сама ({@code EspionageRules.cost}). */
    public static Embassy canEstablishEmbassy(World world, int player, int host, int cost) {
        if (player == host) {
            return Embassy.SELF;
        }
        if (!exists(world, player) || !exists(world, host)) {
            return Embassy.NO_PLAYER;
        }
        if (player == world.barbarianPlayer() || host == world.barbarianPlayer()) {
            return Embassy.BARBARIANS;
        }
        if (!world.rules().diplomacy().active()) {
            return Embassy.NO_DIPLOMACY;
        }
        if (world.hasEmbassy(player, host)) {
            return Embassy.ALREADY;
        }
        if (!world.hasContact(player, host)) {
            return Embassy.NO_CONTACT;
        }
        if (world.atWar(player, host)) {
            return Embassy.AT_WAR;
        }
        if (!knowsTag(world, player, TechDef.TAG_EMBASSY)) {
            return Embassy.NO_TECH;
        }
        if (capital(world, host) == World.NONE) {
            return Embassy.NO_CAPITAL;
        }
        return world.playerGold(player) < cost ? Embassy.NO_GOLD : Embassy.OK;
    }

    /**
     * Игрок учреждает посольство в столице другого и платит за него. Посольство остаётся, даже если
     * столица потом сменится или пропадёт.
     *
     * @return {@link Embassy#OK}, если учреждено; иначе причина отказа, и ничего не меняется
     */
    public static Embassy establishEmbassy(World world, int player, int host) {
        Embassy verdict = canEstablishEmbassy(world, player, host);
        if (verdict == Embassy.OK) {
            world.setPlayerGold(player, world.playerGold(player) - world.rules().diplomacy().embassyCost());
            world.setEmbassy(player, host);
        }
        return verdict;
    }

    // ---- Война и мир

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
        if (world.relationLocked(player, target)) {
            return War.LOCKED;
        }
        return world.playerAlive(player) && world.playerAlive(target) ? War.OK : War.DEAD;
    }

    /**
     * Игрок объявляет войну другому. Все сделки между ними рвутся; не отслужившие срок сорваны им.
     * Объявивший — агрессор: жертва на него в обиде ({@link AttitudeRules}), в том числе когда войну объявляет
     * подписанный им союз или удар в мирное время ({@link #provoke}). Партнёры жертвы по пакту о взаимной
     * защите ({@link DealRules.Kind#MPP}) объявляют войну напавшему; агрессорами они не считаются.
     *
     * @return {@link War#OK}, если война объявлена; иначе причина отказа, и ничего не меняется
     */
    public static War declareWar(World world, int player, int target) {
        War verdict = canDeclareWar(world, player, target);
        if (verdict == War.OK) {
            world.setWar(player, target, true);
            WarRules.begin(world, player, target);
            AttitudeRules.offend(world, target, player, AttitudeParams.Grievance.WAR);
            // Напавший теряет расположение жертвы, накопленное сделками и подарками.
            AttitudeRules.forfeit(world, target, player);
            DealRules.endAll(world, player, target, player);
            // Пакт о взаимной защите: партнёры жертвы объявляют войну напавшему. Дальше по цепочке
            // их объявления не идут, и вины за порванные этим сделки ни на ком нет.
            for (int partner = 0; partner < world.playerCount(); partner++) {
                if (defends(world, partner, player, target)) {
                    world.setWar(partner, player, true);
                    WarRules.begin(world, partner, player);
                    DealRules.endAll(world, partner, player, World.NONE);
                }
            }
        }
        return verdict;
    }

    /**
     * Вступит ли {@code partner} в войну, если {@code aggressor} объявит её {@code victim}: у него пакт о взаимной
     * защите с жертвой, с напавшим он ещё в мире и отношения с ним не зафиксированы. Одно правило на объявление
     * войны ({@link #declareWar}) и на ИИ, который прикидывает, с кем на деле придётся воевать.
     */
    public static boolean defends(World world, int partner, int aggressor, int victim) {
        return partner != aggressor && partner != victim && partner < world.playerCount()
                && !world.atWar(partner, aggressor) && !world.relationLocked(partner, aggressor)
                && DealRules.find(world, partner, victim, DealRules.Kind.MPP, DealRules.NO_ARG) != World.NONE;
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
        if (!world.atWar(player, target)) {
            return Peace.ALREADY_AT_PEACE;
        }
        return world.relationLocked(player, target) ? Peace.LOCKED : Peace.OK;
    }

    /**
     * Двое заключают мир без договора — для тестов и сценариев; в игре мир заключают сделкой
     * ({@link DealRules.Kind#PEACE}). Согласия второй стороны здесь не спрашивают. Союзы сторон друг против
     * друга кончаются, как и при мирном договоре.
     *
     * @return {@link Peace#OK}, если мир заключён; иначе причина отказа, и ничего не меняется
     */
    public static Peace makePeace(World world, int player, int target) {
        Peace verdict = canMakePeace(world, player, target);
        if (verdict == Peace.OK) {
            world.setWar(player, target, false);
            DealRules.peaceMade(world, player, target);
        }
        return verdict;
    }

    /**
     * Фиксированные отношения: война или мир пары записываются и больше не меняются. Ни {@link #declareWar}, ни
     * {@link #makePeace}, ни сделка о мире, ни чужой пакт их не тронут. Зафиксированный так мир — ещё не союз: отношение
     * и торг идут как обычно; союз сценария — {@link #allyForever}.
     */
    public static void lock(World world, int player, int other, boolean war) {
        if (war && !world.atWar(player, other)) {
            world.setWar(player, other, true);
            WarRules.begin(world, player, other);
        }
        world.setWar(player, other, war);
        world.lockRelation(player, other);
    }

    /**
     * Союз сценария: мир пары зафиксирован ({@link #lock}), и они союзники — отношение друг к другу наивысшее, ИИ
     * отдаёт союзнику всё по нижней границе цены, победа при коалиционных правилах общая.
     */
    public static void allyForever(World world, int player, int other) {
        lock(world, player, other, false);
        world.setScenarioAllies(player, other);
    }

    /** Союзники ли игроки по сценарию ({@link #allyForever}): мир их зафиксирован, и они союзники. */
    public static boolean scenarioAllies(World world, int player, int other) {
        return lockedPeace(world, player, other) && world.scenarioAllied(player, other);
    }

    /** Мир между двумя задан навсегда: напасть друг на друга и занять город друг друга они не могут. */
    public static boolean lockedPeace(World world, int player, int other) {
        return player != other && player < world.playerCount() && other < world.playerCount()
                && world.relationLocked(player, other) && !world.atWar(player, other);
    }

    /**
     * Игрок напал на другого: если между ними мир, это объявление войны. Зовут правила боя и захвата.
     *
     * @return началась ли этим война
     */
    public static boolean provoke(World world, int player, int target) {
        return declareWar(world, player, target) == War.OK;
    }

    /** Есть ли у двоих право прохода ({@link DealRules.Kind#ROP}). Запрета входить в чужие границы пока нет. */
    public static boolean rightOfPassage(World world, int player, int other) {
        return player != other && player < world.playerCount() && other < world.playerCount()
                && DealRules.find(world, player, other, DealRules.Kind.ROP, DealRules.NO_ARG) != World.NONE;
    }

    /** Есть ли у двоих пакт о взаимной защите. */
    public static boolean mutualProtection(World world, int player, int other) {
        return player != other && player < world.playerCount() && other < world.playerCount()
                && DealRules.find(world, player, other, DealRules.Kind.MPP, DealRules.NO_ARG) != World.NONE;
    }

    /** Союзники ли двое против цели. */
    public static boolean allied(World world, int player, int other, int target) {
        return player != other && player < world.playerCount() && other < world.playerCount()
                && DealRules.find(world, player, other, DealRules.Kind.ALLIANCE, target) != World.NONE;
    }

    private static boolean exists(World world, int player) {
        return player >= 0 && player <= world.barbarianPlayer();
    }
}
