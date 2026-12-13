package dev.game4x.core.world;

import dev.game4x.core.util.Bits;

import java.util.Arrays;

/**
 * Победа и выбывание — хранилище для {@code VictoryRules}. По игроку: очки победы, сумма счёта по ходам, потерянные города,
 * живые и потерянные короли; биты — выбыл ли и был ли вообще в партии (имел город или юнита). Точки победы — бит на клетку
 * и список клеток по порядку номеров; победитель партии и чем он победил. Выделено из {@link World}: мир держит состояние
 * полем {@code victory()}, а короли считаются при каждом появлении, потере и передаче юнита.
 */
public final class VictoryState {
    private final int[] playerPoints;
    private final long[] playerScore;
    private final short[] playerCitiesLost;
    private final short[] playerKings;
    private final short[] playerKingsLost;
    private final long[] playerDefeated;
    private final long[] playerSeen;
    /** Король ли тип юнита: бит на тип; выводится из правил, не сохраняется. */
    private final transient long[] kingTypes;
    private final long[] victoryTiles;
    private int[] victoryTileList = new int[0];
    /** Победитель партии или {@link World#NONE}, и чем он победил (номер, который понимает {@code VictoryRules}). */
    private int winner = World.NONE;
    private byte winKind;

    VictoryState(int owners, int tiles, int unitTypes) {
        playerPoints = new int[owners];
        playerScore = new long[owners];
        playerCitiesLost = new short[owners];
        playerKings = new short[owners];
        playerKingsLost = new short[owners];
        playerDefeated = Bits.create(owners);
        playerSeen = Bits.create(owners);
        kingTypes = Bits.create(Math.max(1, unitTypes));
        victoryTiles = Bits.create(tiles);
    }

    /** Отмечает тип юнита королём (при сборке мира). */
    void markKingType(int type) {
        Bits.set(kingTypes, type);
    }

    // ---- Для мира: короли и «был в партии» считаются при движении юнитов и основании городов

    void markSeen(int owner) {
        Bits.set(playerSeen, owner);
    }

    /** Юнит появился: игрок есть в партии, а если тип — король, у него на короля больше. */
    void unitAdded(int owner, int type) {
        Bits.set(playerSeen, owner);
        playerKings[owner] += (short) (Bits.get(kingTypes, type) ? 1 : 0);
    }

    /** Юнит погиб или исчез: у игрока на короля меньше и на одного потеряно больше. */
    void unitRemoved(int owner, int type) {
        if (Bits.get(kingTypes, type)) {
            playerKings[owner]--;
            playerKingsLost[owner]++;
        }
    }

    /** Юнит сменил тип (улучшение): королей считаем заново. */
    void unitRetyped(int owner, int from, int to) {
        playerKings[owner] -= (short) (Bits.get(kingTypes, from) ? 1 : 0);
        playerKings[owner] += (short) (Bits.get(kingTypes, to) ? 1 : 0);
    }

    /** Юнита передали другому игроку: у прежнего король потерян, у нового прибавился. */
    void unitTransferred(int from, int to, int type) {
        if (Bits.get(kingTypes, type)) {
            playerKings[from]--;
            playerKingsLost[from]++;
            playerKings[to]++;
        }
        Bits.set(playerSeen, to);
    }

    // ---- Отпечаток мира: части в том же порядке и виде, что были в World

    void mixPlayer(long[] hash, int player) {
        hash[0] = World.mix(hash[0], playerPoints[player]);
        hash[0] = World.mix(hash[0], playerScore[player]);
        hash[0] = World.mix(hash[0], playerCitiesLost[player]);
        hash[0] = World.mix(hash[0], (long) playerKings[player] << 16 | playerKingsLost[player] & 0xFFFF);
    }

    long mixPlayers(long hash) {
        hash = World.mix(hash, playerDefeated);
        return World.mix(hash, playerSeen);
    }

    long mixOther(long hash) {
        return World.mix(hash, (long) winner << 8 | winKind & 0xFF);
    }

    long mixTiles(long hash) {
        return World.mix(hash, victoryTileList);
    }

    // ---- Игроки

    /** Очки победы игрока. */
    public int playerPoints(int player) {
        return playerPoints[player];
    }

    public void addPlayerPoints(int player, int points) {
        playerPoints[player] += points;
    }

    /** Сумма счёта игрока по всем прошедшим ходам; счёт партии — она же, делённая на число ходов. */
    public long playerScore(int player) {
        return playerScore[player];
    }

    public void addPlayerScore(int player, int score) {
        playerScore[player] += score;
    }

    /** Сколько городов у игрока отобрали. */
    public int playerCitiesLost(int player) {
        return playerCitiesLost[player];
    }

    public void countCityLost(int player) {
        playerCitiesLost[player]++;
    }

    /** Сколько у игрока королей сейчас. */
    public int playerKings(int player) {
        return playerKings[player];
    }

    /** Сколько королей игрок потерял. */
    public int playerKingsLost(int player) {
        return playerKingsLost[player];
    }

    /** Выбыл ли игрок из партии. */
    public boolean playerDefeated(int player) {
        return Bits.get(playerDefeated, player);
    }

    public void setPlayerDefeated(int player) {
        Bits.set(playerDefeated, player);
    }

    /** Был ли игрок в партии вообще: имел ли когда-нибудь город или юнита. */
    public boolean playerSeen(int player) {
        return Bits.get(playerSeen, player);
    }

    // ---- Точки победы

    /** Точка ли победы эта клетка. */
    public boolean location(int tile) {
        return Bits.get(victoryTiles, tile);
    }

    /** Клетки точек победы по порядку номеров. Не менять. */
    public int[] locations() {
        return victoryTileList;
    }

    /** Отмечает клетку точкой победы. */
    public void addLocation(int tile) {
        if (Bits.get(victoryTiles, tile)) {
            return;
        }
        Bits.set(victoryTiles, tile);
        int at = victoryTileList.length;
        victoryTileList = Arrays.copyOf(victoryTileList, at + 1);
        while (at > 0 && victoryTileList[at - 1] > tile) {
            victoryTileList[at] = victoryTileList[at - 1];
            at--;
        }
        victoryTileList[at] = tile;
    }

    // ---- Победитель

    /** Победитель партии или {@link World#NONE}: партия ещё идёт. */
    public int winner() {
        return winner;
    }

    /** Чем победил победитель: номер, который понимает {@code VictoryRules}. */
    public int winKind() {
        return winKind;
    }

    public void setWinner(int player, int kind) {
        winner = player;
        winKind = (byte) kind;
    }
}
