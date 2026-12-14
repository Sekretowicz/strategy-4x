package dev.game4x.core.view;

import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;

/**
 * Дипломатия в снимке: кто с кем знаком, воюет, держит посольство, какое у кого отношение и какие сделки действуют.
 * Копия на момент снимка ({@link MapSnapshot#diplomacy()}); у снимка одной карты пустая.
 */
public final class DiplomacyView {
    private final int playerCount;
    /** Отношения по паре игроков {@code [player * playerCount + other]}: биты {@code REL_*}. */
    private final byte[] relations;
    /** Отношение игрока к другому в очках ({@code AttitudeRules.attitude}) и его ярлык: {@code [player * playerCount + other]}. */
    private final short[] attitude;
    private final byte[] attitudeLevel;
    /** Действующие сделки подряд: стороны, сколько ходов ещё обязательна, пункты (см. {@code DealRules.item}). */
    private final byte[] dealFirst;
    private final byte[] dealSecond;
    private final short[] dealTurnsLeft;
    private final long[][] dealItems;
    /** Номер сделки в мире: по нему её отменяют ({@code DealRules.cancel}). */
    private final int[] dealNumber;

    private static final int REL_CONTACT = 1;
    private static final int REL_WAR = 2;
    /** Посольство игрока у другого (направленное). */
    private static final int REL_EMBASSY = 4;
    private static final int REL_PASSAGE = 8;
    private static final int REL_PROTECTION = 16;
    /** Игрок срывал сделку с другим (направленное). */
    private static final int REL_BROKE = 32;
    /** Война или мир пары заданы сценарием навсегда. */
    private static final int REL_LOCKED = 64;


    private DiplomacyView(World world, int playerCount) {
        this.playerCount = playerCount;
        relations = new byte[playerCount * playerCount];
        this.attitude = new short[playerCount * playerCount];
        this.attitudeLevel = new byte[playerCount * playerCount];
        for (int player = 0; player < playerCount; player++) {
            for (int other = 0; other < playerCount; other++) {
                if (other != player) {
                    relations[player * playerCount + other] = (byte) (
                            (world.diplomacy().hasContact(player, other) ? REL_CONTACT : 0)
                            | (world.diplomacy().atWar(player, other) ? REL_WAR : 0)
                            | (world.diplomacy().hasEmbassy(player, other) ? REL_EMBASSY : 0)
                            | (DiplomacyRules.rightOfPassage(world, player, other) ? REL_PASSAGE : 0)
                            | (DiplomacyRules.mutualProtection(world, player, other) ? REL_PROTECTION : 0)
                            | (world.diplomacy().brokeDeal(player, other) ? REL_BROKE : 0)
                            | (world.diplomacy().relationLocked(player, other) ? REL_LOCKED : 0));
                    attitude[player * playerCount + other] = (short) AttitudeRules.attitude(world, player, other);
                    attitudeLevel[player * playerCount + other] =
                            (byte) AttitudeRules.level(world, player, other).ordinal();
                }
            }
        }
        int deals = 0;
        for (int deal = 0; world != null && deal < world.diplomacy().dealSlots(); deal++) {
            deals += world.diplomacy().dealExists(deal) ? 1 : 0;
        }
        this.dealFirst = new byte[deals];
        this.dealSecond = new byte[deals];
        this.dealTurnsLeft = new short[deals];
        this.dealItems = new long[deals][];
        this.dealNumber = new int[deals];
        for (int deal = 0, n = 0; n < deals; deal++) {
            if (world.diplomacy().dealExists(deal)) {
                dealNumber[n] = deal;
                dealFirst[n] = (byte) world.diplomacy().dealFirst(deal);
                dealSecond[n] = (byte) world.diplomacy().dealSecond(deal);
                dealTurnsLeft[n] = (short) DealRules.turnsLeft(world, deal);
                dealItems[n++] = world.diplomacy().dealItems(deal).clone();
            }
        }
    }

    static DiplomacyView of(World world, int playerCount) {
        return new DiplomacyView(world, playerCount);
    }

    private boolean relation(int player, int other, int bit) {
        return player != other && (relations[player * playerCount + other] & bit) != 0;
    }

    /** Знакомы ли игроки (варвары в снимке дипломатии не участвуют). */
    public boolean hasContact(int player, int other) {
        return relation(player, other, REL_CONTACT);
    }

    /** Записана ли война между игроками; с варварами воюют все и всегда. */
    public boolean atWar(int player, int other) {
        return relation(player, other, REL_WAR);
    }

    /** Есть ли у игрока посольство в столице другого. */
    public boolean hasEmbassy(int player, int host) {
        return relation(player, host, REL_EMBASSY);
    }

    public boolean rightOfPassage(int player, int other) {
        return relation(player, other, REL_PASSAGE);
    }

    public boolean mutualProtection(int player, int other) {
        return relation(player, other, REL_PROTECTION);
    }

    /** Помнит ли другой, что игрок сорвал с ним сделку до срока (обида ещё не сошла). */
    public boolean brokeDeal(int player, int other) {
        return relation(player, other, REL_BROKE);
    }

    /** Отношение игрока к другому в очках: выше нуля — хорошее; к себе — ноль. */
    public int attitude(int player, int other) {
        return player == other ? 0 : attitude[player * playerCount + other];
    }

    /** Ярлык отношения игрока к другому; к себе — {@link AttitudeRules.Level#CAUTIOUS}. */
    public AttitudeRules.Level attitudeLevel(int player, int other) {
        return player == other ? AttitudeRules.Level.CAUTIOUS
                : AttitudeRules.Level.values()[attitudeLevel[player * playerCount + other]];
    }

    /** Заданы ли отношения пары сценарием навсегда: ни войны объявить, ни помириться. */
    public boolean relationLocked(int player, int other) {
        return relation(player, other, REL_LOCKED);
    }

    /** Союзники ли двое против цели. */
    public boolean allied(int player, int other, int target) {
        for (int deal = 0; deal < dealFirst.length; deal++) {
            if ((dealFirst[deal] == player && dealSecond[deal] == other
                    || dealFirst[deal] == other && dealSecond[deal] == player)) {
                for (long item : dealItems[deal]) {
                    if (DealRules.kind(item) == DealRules.Kind.ALLIANCE && DealRules.arg(item) == target) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Сколько действующих сделок; в снимке они идут подряд, без пропусков. */
    public int dealCount() {
        return dealFirst.length;
    }

    /** Номер сделки в мире — для отмены. */
    public int dealNumber(int deal) {
        return dealNumber[deal];
    }

    /** Первая сторона сделки — предложившая. */
    public int dealFirst(int deal) {
        return dealFirst[deal];
    }

    public int dealSecond(int deal) {
        return dealSecond[deal];
    }

    /** Сколько ходов сделка ещё обязательна; ноль — её можно отменить без срыва. */
    public int dealTurnsLeft(int deal) {
        return dealTurnsLeft[deal];
    }

    public int dealItemCount(int deal) {
        return dealItems[deal].length;
    }

    /** Действующий пункт сделки; разбирать — {@code DealRules.kind/giver/arg/amount}. */
    public long dealItem(int deal, int index) {
        return dealItems[deal][index];
    }
}
