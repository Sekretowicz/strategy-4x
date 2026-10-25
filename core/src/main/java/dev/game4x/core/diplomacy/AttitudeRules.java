package dev.game4x.core.diplomacy;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.data.AttitudeParams.Grievance;
import dev.game4x.core.data.AttitudeParams.Grudge;
import dev.game4x.core.world.World;

/**
 * Отношение одного игрока к другому — направленное: у каждого своё к каждому, одни правила для человека и ИИ.
 * Шкала прямая: выше нуля хорошее отношение, ниже плохое. Пока отношение складывается только из обид
 * ({@link Grievance}): война — у жертвы к агрессору, сорванная до срока сделка, пойманный шпион или дипломат,
 * разрушенный город. Обида сходит к нулю линейно за свой срок ({@code DiplomacyParams.attitude}); за разрушенный
 * город — вечная (срок ноль); обида за войну держится полной, пока война идёт, а мир снимает её часть сразу
 * ({@link #peaceSigned}). Повтор складывается с остатком до предела вида.
 *
 * <p>Обиды хранятся в сотых долях очка, чтобы спад был ровным; наружу — целые очки ({@link #attitude}) и ярлык
 * ({@link #level}), точное значение — {@link #score}.
 */
public final class AttitudeRules {

    /** Сколько долей в очке отношения. */
    public static final int SCALE = 100;

    /** Ярлык отношения, от худшего к лучшему; границы — {@code AttitudeParams.Levels}. */
    public enum Level {
        FURIOUS,
        ANNOYED,
        CAUTIOUS,
        POLITE,
        GRACIOUS
    }

    private AttitudeRules() {
    }

    /**
     * {@code offender} обидел {@code holder}: обида вида {@code kind} растёт на его размер, но не выше предела.
     * Самого себя, варваров и чужих номеров не касается.
     */
    public static void offend(World world, int holder, int offender, Grievance kind) {
        if (holder == offender || holder < 0 || offender < 0 || holder >= world.playerCount()
                || offender >= world.playerCount()) {
            return;
        }
        Grudge grudge = world.rules().diplomacy().attitude().grudge(kind);
        if (grudge.points() == 0) {
            return;
        }
        int now = world.grievance(kind.ordinal(), holder, offender);
        world.setGrievance(kind.ordinal(), holder, offender, Math.min(grudge.max() * SCALE, now + grudge.points() * SCALE));
    }

    /** Обида {@code holder} на {@code offender} вида {@code kind} в сотых очка. */
    public static int grievance(World world, int holder, int offender, Grievance kind) {
        if (holder == offender || holder < 0 || offender < 0 || holder >= world.playerCount()
                || offender >= world.playerCount()) {
            return 0;
        }
        return world.grievance(kind.ordinal(), holder, offender);
    }

    /** Точное отношение {@code holder} к {@code subject} в сотых очка; к себе — ноль. */
    public static int score(World world, int holder, int subject) {
        int score = 0;
        for (Grievance kind : GRIEVANCES) {
            score -= grievance(world, holder, subject, kind);
        }
        return score;
    }

    /** Отношение {@code holder} к {@code subject} в целых очках (доли отбрасываются к нулю). */
    public static int attitude(World world, int holder, int subject) {
        return score(world, holder, subject) / SCALE;
    }

    /** Ярлык отношения {@code holder} к {@code subject}. */
    public static Level level(World world, int holder, int subject) {
        AttitudeParams.Levels levels = world.rules().diplomacy().attitude().levels();
        int attitude = attitude(world, holder, subject);
        if (attitude >= levels.gracious()) {
            return Level.GRACIOUS;
        }
        if (attitude >= levels.polite()) {
            return Level.POLITE;
        }
        if (attitude <= levels.furious()) {
            return Level.FURIOUS;
        }
        return attitude <= levels.annoyed() ? Level.ANNOYED : Level.CAUTIOUS;
    }

    /**
     * Конец хода: каждая обида убывает на долю, при которой один случай сходит за срок вида; вечная (срок ноль —
     * за разрушенный город) не убывает. Обида жертвы на агрессора не убывает, пока они воюют. Порядок обхода на итог не влияет: пары независимы.
     */
    public static void endTurn(World world) {
        AttitudeParams params = world.rules().diplomacy().attitude();
        int players = world.playerCount();
        for (Grievance kind : GRIEVANCES) {
            Grudge grudge = params.grudge(kind);
            if (!grudge.fades()) {
                continue;
            }
            int step = Math.max(1, (grudge.points() * SCALE + grudge.turns() - 1) / grudge.turns());
            for (int holder = 0; holder < players; holder++) {
                for (int offender = 0; offender < players; offender++) {
                    int now = world.grievance(kind.ordinal(), holder, offender);
                    if (now > 0 && !(kind == Grievance.WAR && world.atWar(holder, offender))) {
                        world.setGrievance(kind.ordinal(), holder, offender, now - step);
                    }
                }
            }
        }
    }

    /**
     * Мир подписан: обида предложившего на принявшего за войну тает разом — тем больше, чем меньше принявший за мир
     * взял: доля {@link AttitudeParams#peaceReliefPercent} × {@code мерка / (мерка + дань)}, мерка — цена мира
     * ({@code DiplomacyParams.peaceWorth}) за каждый город предложившего. Мир даром — полная доля, дань в мерку —
     * половина. Прочие обиды мир не трогает.
     *
     * @param tribute сколько предложивший отдал за мир, в золоте ({@link DealRules#tribute})
     */
    public static void peaceSigned(World world, int proposer, int acceptor, long tribute) {
        int relief = world.rules().diplomacy().attitude().peaceReliefPercent();
        int now = grievance(world, proposer, acceptor, Grievance.WAR);
        if (relief == 0 || now == 0) {
            return;
        }
        long scale = (long) world.rules().diplomacy().peaceWorth() * Math.max(1, world.cityCountOf(proposer));
        long cut = now * relief / 100 * scale / Math.max(1, scale + Math.max(0, tribute));
        world.setGrievance(Grievance.WAR.ordinal(), proposer, acceptor, (int) (now - cut));
    }

    private static final Grievance[] GRIEVANCES = Grievance.values();
}
