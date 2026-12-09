package dev.game4x.renderproc;

import dev.game4x.core.ai.DealAi;

import java.util.List;

/**
 * Всё, что экрану переговоров нужно от игры: перечень предложений, оценка и подпись сделок, объявление войны.
 * Экран только рисует и спрашивает; правила и ИИ дёргает тот, кто реализует порт (клиент), — рендер живого мира
 * не видит. Порт привязан к паре «мы — собеседник».
 */
public interface DiplomacyPort {
    /** Что может предложить {@code giver} игроку {@code taker}: пункты {@code DealRules}. */
    long[] offerable(int giver, int taker);

    /** Название пункта для списка и стола (без сумм золота: их подписывает экран). */
    String itemName(long item);

    String playerName(int player);

    boolean atWar();

    boolean hasEmbassy();

    /** Как собеседник оценит сделку. */
    DealAi.Verdict judge(long[] items);

    /** Подписывает сделку, если она допустима; {@code true} — подписана. */
    boolean sign(long[] items);

    /** Встречное предложение собеседника (что он просит за это); пусто — нет. */
    long[] counter(long[] asking);

    /** Что собеседник даст за это; пусто — нет. */
    long[] bid(long[] giving);

    boolean canDeclareWar();

    /** Объявляет войну; {@code true} — объявлена. */
    boolean declareWar();

    /** Действующие сделки пары: {@code [номер сделки, пункт]}. */
    List<long[]> activeDeals();

    /** Через сколько ходов сделку можно отменить мирно; 0 — уже можно или срока нет. */
    int turnsLeft(int deal);
}
