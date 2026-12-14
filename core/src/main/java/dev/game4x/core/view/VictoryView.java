package dev.game4x.core.view;

import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.VictoryRules;
import dev.game4x.core.world.World;

/**
 * Победа в снимке: точки победы и кто их держит, очки, счёт, части космического корабля, кто выбыл и кто выиграл.
 * Копия на момент снимка ({@link MapSnapshot#outcome()}).
 */
public final class VictoryView {
    /** Победа: клетки точек победы и кто их держит; по игроку — очки, счёт и биты {@code OUT_*}. */
    private final int[] victoryTile;
    private final byte[] victoryHolder;
    private final int[] playerPoints;
    private final int[] playerScore;
    /** Части космического корабля по игроку и сколько их нужно всего (ноль — корабля в правилах нет). */
    private final int[] playerSpaceship;
    private final int spaceshipNeeded;
    private final byte[] playerOutcome;
    private final byte win;
    private final int winner;
    private final int turnsLeft;
    private static final int OUT_DEFEATED = 1;
    private static final int OUT_WON = 2;
    private static final int OUT_IN_GAME = 4;

    private VictoryView(World world, int playerCount) {
        this.victoryTile = world == null ? new int[0] : world.victory().locations().clone();
        this.victoryHolder = new byte[victoryTile.length];
        for (int i = 0; i < victoryTile.length; i++) {
            victoryHolder[i] = (byte) VictoryRules.holder(world, victoryTile[i]);
        }
        this.playerPoints = new int[playerCount];
        this.playerScore = new int[playerCount];
        this.playerOutcome = new byte[playerCount];
        this.playerSpaceship = new int[playerCount];
        this.spaceshipNeeded = world == null ? 0 : BuildingRules.spaceshipNeeded(world);
        for (int player = 0; player < playerCount; player++) {
            playerSpaceship[player] = spaceshipNeeded == 0 ? 0 : BuildingRules.spaceshipBuilt(world, player);
            playerPoints[player] = VictoryRules.points(world, player);
            playerScore[player] = VictoryRules.score(world, player);
            playerOutcome[player] = (byte) ((world.victory().playerDefeated(player) ? OUT_DEFEATED : 0)
                    | (VictoryRules.won(world, player) ? OUT_WON : 0)
                    | (VictoryRules.inGame(world, player) ? OUT_IN_GAME : 0));
        }
        this.win = (byte) (world == null ? 0 : VictoryRules.win(world).ordinal());
        this.winner = world == null ? World.NONE : world.victory().winner();
        this.turnsLeft = world == null ? -1 : VictoryRules.turnsLeft(world);
    }

    static VictoryView of(World world, int playerCount) {
        return new VictoryView(world, playerCount);
    }

    public int victoryLocationCount() {
        return victoryTile.length;
    }

    /** Клетка точки победы по её номеру. */
    public int victoryLocationTile(int location) {
        return victoryTile[location];
    }

    /** Кто держит точку победы: игрок, чей юнит с защитой на ней стоит, или {@link World#NONE}. */
    public int victoryLocationHolder(int location) {
        return victoryHolder[location];
    }

    /** Очки победы игрока вместе с союзниками по коалиции. */
    public int playerPoints(int player) {
        return playerPoints[player];
    }

    /** Сколько частей космического корабля у игрока: по каждому виду не больше нужного. */
    public int playerSpaceship(int player) {
        return playerSpaceship[player];
    }

    /** Сколько частей нужно кораблю; ноль — корабля в правилах нет. */
    public int spaceshipNeeded() {
        return spaceshipNeeded;
    }

    /** Счёт игрока вместе с союзниками по коалиции: им решается победа по времени без очков победы. */
    public int playerScore(int player) {
        return playerScore[player];
    }

    /** Выбыл ли игрок из партии. */
    public boolean playerDefeated(int player) {
        return (playerOutcome[player] & OUT_DEFEATED) != 0;
    }

    /** В партии ли игрок: был в ней и не выбыл. */
    public boolean playerInGame(int player) {
        return (playerOutcome[player] & OUT_IN_GAME) != 0;
    }

    /** Выиграл ли игрок: он победитель или в одной коалиции с ним. */
    public boolean playerWon(int player) {
        return (playerOutcome[player] & OUT_WON) != 0;
    }

    /** Чем выиграна партия; {@link VictoryRules.Win#NONE} — она ещё идёт. */
    public VictoryRules.Win win() {
        return VictoryRules.Win.values()[win];
    }

    /** Победитель партии или {@link World#NONE}. */
    public int winner() {
        return winner;
    }

    /** Сколько ходов осталось до предела; -1 — предела нет. */
    public int turnsLeft() {
        return turnsLeft;
    }
}
