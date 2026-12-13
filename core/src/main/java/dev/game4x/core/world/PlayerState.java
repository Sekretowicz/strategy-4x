package dev.game4x.core.world;

import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.util.Bits;

import java.util.Arrays;
import java.util.List;

/**
 * Игроки: цивилизация, казна, ставки налога, исследования, известные технологии, счёт основанных городов и то,
 * кто ходит человеком. Выделено из {@link World}: мир держит состояние полем {@code players()}. Последний
 * номер (на единицу больше числа игроков) — варвары.
 */
public final class PlayerState {
    private static final int NONE = World.NONE;
    private final transient List<TechDef> techs;
    private final transient TradeState trade;
    /** Цивилизация игрока; {@code null} — безымянный игрок, которому доступно всё. */
    private final transient CivDef[] playerCiv;
    private final int[] playerGold;
    /** Доля торговли игрока, идущая в науку, в процентах. */
    private final byte[] playerScienceRate;
    /** Доля торговли игрока, идущая на развлечения, в процентах. */
    private final byte[] playerLuxuryRate;
    /** Технология, которую игрок изучает: номер в {@link #techs} или {@code NONE}. */
    private final short[] playerResearch;
    /** Колбы, накопленные на изучаемую технологию, и сколько ходов она уже изучается. */
    private final int[] playerBeakers;
    private final short[] playerResearchTurns;
    /** Очередь исследований игрока: по {@code techs.size()} мест на игрока, занято первых {@link #playerQueueLength}. */
    private final short[] playerQueue;
    private final short[] playerQueueLength;
    /** Известные технологии: бит на пару (игрок, технология). */
    private final long[] playerTechs;
    /** Сколько городов игрок уже основал: по этому счёту берётся имя следующего. */
    private final short[] playerCitiesFounded;
    /** Ходит ли за игрока человек: бит на игрока. ИИ сам договаривается только с компьютерными игроками. */
    private final long[] playerHuman;

    /** Форма правления игрока (номер в правилах) и сколько ходов анархии ему осталось. */
    private final byte[] playerGovernment;
    private final byte[] playerAnarchy;
    private final byte[] playerGovernor;

    PlayerState(CivDef[] civs, List<TechDef> techs, int owners, int sciencePercent, int startGovernment, TradeState trade) {
        this.techs = techs;
        this.trade = trade;
        this.playerCiv = civs;
        this.playerGold = new int[owners];
        this.playerScienceRate = new byte[owners];
        Arrays.fill(playerScienceRate, (byte) sciencePercent);
        this.playerLuxuryRate = new byte[owners];
        this.playerResearch = new short[owners];
        Arrays.fill(playerResearch, (short) NONE);
        this.playerBeakers = new int[owners];
        this.playerResearchTurns = new short[owners];
        this.playerQueue = new short[owners * techs.size()];
        this.playerQueueLength = new short[owners];
        this.playerTechs = Bits.create(Math.max(1, owners * techs.size()));
        this.playerCitiesFounded = new short[owners];
        this.playerHuman = Bits.create(owners);
        this.playerGovernment = new byte[owners];
        this.playerAnarchy = new byte[owners];
        Arrays.fill(playerGovernment, (byte) startGovernment);
        this.playerGovernor = new byte[owners];
        Arrays.fill(playerGovernor, (byte) CityGovernor.DEFAULT);
    }

    /** Цивилизация игрока или {@code null} у безымянного игрока. */
    public CivDef playerCiv(int player) {
        return playerCiv[player];
    }

    public int playerGold(int player) {
        return playerGold[player];
    }

    public void setPlayerGold(int player, int gold) {
        playerGold[player] = gold;
    }

    /** Доля торговли игрока, идущая в науку, в процентах. */
    public int playerScienceRate(int player) {
        return playerScienceRate[player];
    }

    public void setPlayerScienceRate(int player, int percent) {
        playerScienceRate[player] = (byte) percent;
    }

    /** Доля торговли игрока, идущая на развлечения, в процентах. */
    public int playerLuxuryRate(int player) {
        return playerLuxuryRate[player];
    }

    public void setPlayerLuxuryRate(int player, int percent) {
        playerLuxuryRate[player] = (byte) percent;
    }

    /** Технология, которую игрок изучает: номер в {@code techs} или {@code NONE}. */
    public int playerResearch(int player) {
        return playerResearch[player];
    }

    public void setPlayerResearch(int player, int tech) {
        playerResearch[player] = (short) tech;
    }

    /** Колбы, накопленные на изучаемую технологию. */
    public int playerBeakers(int player) {
        return playerBeakers[player];
    }

    public void setPlayerBeakers(int player, int beakers) {
        playerBeakers[player] = beakers;
    }

    /** Сколько ходов игрок уже изучает нынешнюю технологию. */
    public int playerResearchTurns(int player) {
        return playerResearchTurns[player];
    }

    public void setPlayerResearchTurns(int player, int turns) {
        playerResearchTurns[player] = (short) turns;
    }

    /** Сколько технологий стоит в очереди исследований игрока после изучаемой. */
    public int researchQueueLength(int player) {
        return playerQueueLength[player];
    }

    /** Технология на месте {@code index} очереди исследований игрока (0 — следующая). */
    public int researchQueued(int player, int index) {
        return playerQueue[player * techs.size() + index];
    }

    /** Заменяет очередь исследований игрока первыми {@code count} технологиями из {@code queue}. */
    public void setResearchQueue(int player, int[] queue, int count) {
        for (int i = 0; i < count; i++) {
            playerQueue[player * techs.size() + i] = (short) queue[i];
        }
        playerQueueLength[player] = (short) count;
    }

    public boolean knows(int player, int tech) {
        return Bits.get(playerTechs, player * techs.size() + tech);
    }

    /** Игрок узнаёт технологию. */
    public void learn(int player, int tech) {
        Bits.set(playerTechs, player * techs.size() + tech);
        trade.markStale();
    }

    /** Сколько городов игрок основал за партию. */
    public int playerCitiesFounded(int player) {
        return playerCitiesFounded[player];
    }

    public void countCityFounded(int player) {
        playerCitiesFounded[player]++;
    }

    /** Ходит ли за игрока человек; по умолчанию — нет. */
    public boolean playerHuman(int player) {
        return Bits.get(playerHuman, player);
    }

    public void setPlayerHuman(int player, boolean human) {
        if (human) {
            Bits.set(playerHuman, player);
        } else {
            Bits.clear(playerHuman, player);
        }
    }

    /** Форма правления игрока: номер в {@code rules().governments()} или {@code NONE}, если их в правилах нет. */
    public int playerGovernment(int player) {
        return playerGovernment[player];
    }

    public void setPlayerGovernment(int player, int government) {
        playerGovernment[player] = (byte) government;
    }

    /** Сколько ходов анархии осталось игроку. */
    public int playerAnarchy(int player) {
        return playerAnarchy[player];
    }

    public void setPlayerAnarchy(int player, int turns) {
        playerAnarchy[player] = (byte) Math.max(0, Math.min(Byte.MAX_VALUE, turns));
    }

    /** С какими поручениями наместнику появляются новые города игрока. */
    public int playerGovernor(int player) {
        return playerGovernor[player];
    }

    public void setPlayerGovernor(int player, int flags) {
        playerGovernor[player] = (byte) flags;
    }

    /** Часть отпечатка мира по игроку: цивилизация, казна, ставки, исследования, счёт городов. */
    long mixPlayer(long hash, int player) {
        hash = World.mix(hash, playerCiv[player] == null ? 0 : playerCiv[player].id().hashCode());
        hash = World.mix(hash, playerGold[player]);
        hash = World.mix(hash, playerScienceRate[player] << 8 | playerLuxuryRate[player] & 0xFF);
        hash = World.mix(hash, playerResearch[player]);
        hash = World.mix(hash, playerBeakers[player]);
        hash = World.mix(hash, playerResearchTurns[player]);
        for (int i = 0; i < playerQueueLength[player]; i++) {
            hash = World.mix(hash, playerQueue[player * techs.size() + i]);
        }
        hash = World.mix(hash, playerCitiesFounded[player]);
        hash = World.mix(hash, playerGovernment[player] << 8 | playerAnarchy[player] & 0xFF);
        return World.mix(hash, playerGovernor[player]);
    }

    /** Общая часть отпечатка: известные технологии и кто ходит человеком. */
    long mixTail(long hash) {
        hash = World.mix(hash, playerTechs);
        return World.mix(hash, playerHuman);
    }
}
