package dev.game4x.core.headless;

import dev.game4x.core.ai.AiPlayer;
import dev.game4x.core.ai.BarbarianAi;
import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.ai.Reach;
import dev.game4x.core.diplomacy.EspionageRules;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BarbarianRules;
import dev.game4x.core.mechanics.DiseaseRules;
import dev.game4x.core.mechanics.OccupationRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.world.World;

import java.util.function.IntConsumer;
import java.util.random.RandomGenerator;

/**
 * Партия без окна: за всех игроков ходит ИИ, все случайности — один явно переданный генератор. Второй клиент
 * границы ядра после рендера: мир меняют только {@code core.mechanics} и {@code core.ai}.
 *
 * <p>Порядок хода — как в прототипе ({@code PrototypeGame.endTurn}): игроки по номерам ({@link AiPlayer} с
 * военным ИИ), варвары ({@link BarbarianAi}), болезни ({@link DiseaseRules#endTurn}), конец хода ({@link UnitRules#endTurn}), лагеря варваров
 * ({@link BarbarianRules#endTurn}), захваченные города ({@link OccupationRules#endTurn}), запреты шпионажа
 * ({@link EspionageRules#endTurn}). Мир с одним и тем же
 * состоянием и генератор с одним и тем же seed дают одну и ту же партию.
 */
public final class Autoplay {

    /** Стадии хода: на какой из них упал прогон. */
    public enum Stage { PLAYER, BARBARIAN_AI, DISEASE, END_TURN, BARBARIAN_END, OCCUPATION, DONE }

    private final World world;
    private final RandomGenerator random;
    private final MilitaryTrace trace;
    private final boolean barbarians;
    private final Pathfinder pathfinder;
    private final Pathfinder.Scratch scratch;
    private final Reach reach;
    private Stage stage = Stage.DONE;
    private int stagePlayer = World.NONE;
    private IntConsumer afterPlayer = player -> { };

    /** Партия с варварами (если они есть в правилах) и без трассы военных решений. */
    public Autoplay(World world, RandomGenerator random) {
        this(world, random, MilitaryTrace.NONE, true);
    }

    /**
     * @param random     генератор боёв, военного ИИ, варваров и захваченных городов — один на всю партию
     * @param trace      куда сообщать о военных решениях и боях
     * @param barbarians ходят ли варвары; без них в правилах они не ходят и так
     */
    public Autoplay(World world, RandomGenerator random, MilitaryTrace trace, boolean barbarians) {
        this.world = world;
        this.random = random;
        this.trace = trace;
        this.barbarians = barbarians;
        this.pathfinder = new Pathfinder(world.map().grid());
        this.scratch = pathfinder.newScratch();
        this.reach = new Reach(world.map().grid());
        for (int player = 0; player < world.playerCount(); player++) {
            world.players().setPlayerHuman(player, false);
        }
    }

    /**
     * Кого звать сразу после хода ИИ каждого игрока, до хода следующего: так замер видит то, что ИИ решил
     * (расстановку жителей, производство), до того как конец хода это изменит. Мир слушатель не меняет.
     */
    public void afterPlayer(IntConsumer listener) {
        this.afterPlayer = listener;
    }

    public World world() {
        return world;
    }

    /** Стадия, на которой идёт (или оборвался) ход; {@link Stage#DONE} — ход доигран. */
    public Stage stage() {
        return stage;
    }

    /** Чей ход ИИ шёл на стадии {@link Stage#PLAYER}; на других стадиях — {@link World#NONE}. */
    public int stagePlayer() {
        return stagePlayer;
    }

    /** Один ход партии целиком. */
    public void playTurn() {
        for (int player = 0; player < world.playerCount(); player++) {
            stage = Stage.PLAYER;
            stagePlayer = player;
            AiPlayer.playTurn(world, player, pathfinder, scratch, reach, random, trace);
            afterPlayer.accept(player);
        }
        stagePlayer = World.NONE;
        if (barbarians) {
            stage = Stage.BARBARIAN_AI;
            BarbarianAi.playTurn(world, pathfinder, scratch, random, trace);
        }
        stage = Stage.DISEASE;
        DiseaseRules.endTurn(world, random);
        stage = Stage.END_TURN;
        UnitRules.endTurn(world, pathfinder, scratch);
        if (barbarians) {
            stage = Stage.BARBARIAN_END;
            BarbarianRules.endTurn(world, random);
        }
        stage = Stage.OCCUPATION;
        OccupationRules.endTurn(world, random);
        EspionageRules.endTurn(world, random);
        stage = Stage.DONE;
    }

    /**
     * Играет до {@code turns} ходов или до победы.
     *
     * @return сколько ходов сыграно
     */
    public int play(int turns) {
        int played = 0;
        while (played < turns && world.victory().winner() == World.NONE) {
            playTurn();
            played++;
        }
        return played;
    }
}
