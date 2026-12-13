package dev.game4x.core.world;

import dev.game4x.core.data.AttitudeParams;
import dev.game4x.core.util.Bits;

import java.util.Arrays;
import java.util.function.IntSupplier;

/**
 * Дипломатия: кто с кем знаком и воюет, посольства и шпионы, обиды и расположение, счёт войн и их память, союзы и мир за
 * партию, зафиксированные сценарием отношения, предложения ИИ и действующие сделки. Хранилище для {@code DiplomacyRules},
 * {@code DealRules} и {@code WarRules}. Выделено из {@link World}: мир держит состояние полем {@code diplomacy()}.
 */
public final class DiplomacyState {
    private final int playerCount;
    private final transient IntSupplier turn;
    private final transient TradeState trade;

    /** Кто с кем воюет: бит на пару игроков, отмечены обе стороны. Хранилище для DiplomacyRules. */
    private final long[] wars;
    /** Отношения пары заданы сценарием и не меняются: ни объявить войну, ни помириться. */
    private final long[] lockedRelations;
    /**
     * Союзники сценария: бит на пару, отмечены обе стороны. Мир между ними тоже зафиксирован ({@link #lockedRelations}),
     * но не всякий зафиксированный мир — союз: мир партии без войн ({@code PlaytestSpec.peace}) союзом не делает.
     */
    private final long[] scenarioAllies;
    /**
     * С чем ИИ последний раз сам приходил к человеку: отпечаток сделки на направленную пару {@code [ai * owners + human]}
     * (ноль — не приходил) и ход ({@code proposalTurn}). Хранилище для {@code DealAi.proposal}.
     */
    private final long[] proposalPrint;
    private final int[] proposalTurn;
    private final long[] contacts;
    /** Посольства: бит на направленную пару {@code [player * owners + host]} — посольство игрока в столице host. */
    private final long[] embassies;
    /** Внедрённые шпионы: бит на направленную пару {@code [player * owners + host]} — шпион игрока у host. */
    private final long[] spies;
    /** Провалил внедрение к host и пока не может пытаться снова: бит на направленную пару, как {@link #spies}. */
    private final long[] spyBars;
    /**
     * Обиды в сотых долях очка отношения: {@code [(вид * owners + обиженный) * owners + обидчик]}, вид —
     * {@link AttitudeParams.Grievance}. Хранилище для {@code AttitudeRules}.
     */
    private final int[] grievances;
    /** Расположение по видам ({@link AttitudeParams.Favor}) на направленную пару, в сотых очка. */
    private final int[] favors;
    /**
     * Счёт идущей (или последней) войны пары: {@code [игрок * owners + другой]}. Ход начала — один на пару; прочее —
     * от лица первого: клеток в его границах на начало войны, сухопутных юнитов второго, им убитых, городов второго,
     * им взятых, и им разрушенных. Начинается заново с каждой войной. Хранилище для {@code WarRules}. Ход последней
     * перемены ({@code warChangeTurn}) — тоже один на пару: начало войны или последний взятый либо разрушенный город.
     */
    private final int[] warSince;
    private final int[] warChangeTurn;
    private final int[] warTilesAtStart;
    private final int[] warKills;
    private final int[] warCaptures;
    private final int[] warRazed;
    /**
     * История войн пары за всю партию, с новой войной не сбрасывается: {@code [игрок * owners + другой]}. Сколько
     * войн у пары было (одно число на пару, записано с обеих сторон), ход последнего мира (тоже на пару; ноль — мира
     * после войны ещё не было) и сколько второму первый причинил за все войны: городов взял силой, разрушил,
     * сухопутных юнитов убил. Это постоянная память ущерба: она не тает и на отношение не влияет. Хранилище для
     * {@code WarRules}; читает ИИ ({@code core.ai.WarDecision}: реванш, лёгкая добыча, вражда за ущерб).
     */
    private final int[] warsEver;
    private final int[] warPeaceTurn;
    private final int[] warCapturesEver;
    private final int[] warRazedEver;
    private final int[] warKillsEver;
    /**
     * Что пару связывало за всю партию: {@code [игрок * owners + другой]}, с обеих сторон. Сколько раз подписывала
     * союз против кого-то, мир и обмен (сделку, где дали обе стороны). Память: не тает и с концом сделки не
     * сбрасывается. Хранилище для {@code WarRules}; читает ИИ ({@code core.ai.WarDecision}: с соратником, с тем, с кем
     * мирились и торговали, воюют неохотнее).
     */
    private final int[] alliancesEver;
    private final int[] peacesEver;
    private final int[] tradesEver;
    /**
     * Действующие сделки по номеру: стороны, ход подписания и пункты, которые действуют, пока сделка жива
     * (см. {@code DealRules}). Сторона {@link #World.NONE} — номер свободен; свободный номер достаётся следующей сделке.
     */
    private int dealSlots;
    private byte[] dealFirst = new byte[4];
    private byte[] dealSecond = new byte[4];
    private int[] dealSigned = new int[4];
    private long[][] dealItems = new long[4][];

    DiplomacyState(int playerCount, TradeState trade, IntSupplier turn) {
        this.playerCount = playerCount;
        this.trade = trade;
        this.turn = turn;
        int owners = playerCount + 1;
        this.wars = Bits.create(owners * owners);
        this.lockedRelations = Bits.create(owners * owners);
        this.scenarioAllies = Bits.create(owners * owners);
        this.proposalPrint = new long[owners * owners];
        this.proposalTurn = new int[owners * owners];
        this.contacts = Bits.create(owners * owners);
        this.embassies = Bits.create(owners * owners);
        this.spies = Bits.create(owners * owners);
        this.spyBars = Bits.create(owners * owners);
        this.grievances = new int[AttitudeParams.Grievance.COUNT * owners * owners];
        this.favors = new int[AttitudeParams.Favor.COUNT * owners * owners];
        this.warSince = new int[owners * owners];
        this.warChangeTurn = new int[owners * owners];
        this.warTilesAtStart = new int[owners * owners];
        this.warKills = new int[owners * owners];
        this.warCaptures = new int[owners * owners];
        this.warRazed = new int[owners * owners];
        this.warsEver = new int[owners * owners];
        this.warPeaceTurn = new int[owners * owners];
        this.warCapturesEver = new int[owners * owners];
        this.warRazedEver = new int[owners * owners];
        this.warKillsEver = new int[owners * owners];
        this.alliancesEver = new int[owners * owners];
        this.peacesEver = new int[owners * owners];
        this.tradesEver = new int[owners * owners];
    }


    /** Знакомы ли игроки. */
    public boolean hasContact(int player, int other) {
        return Bits.get(contacts, player * (playerCount + 1) + other);
    }

    /** Записывает знакомство двух игроков — для обеих сторон разом. */
    public void setContact(int player, int other) {
        int owners = playerCount + 1;
        Bits.set(contacts, player * owners + other);
        Bits.set(contacts, other * owners + player);
    }

    /** Есть ли у игрока посольство в столице другого. */
    public boolean hasEmbassy(int player, int host) {
        return Bits.get(embassies, player * (playerCount + 1) + host);
    }

    public void setEmbassy(int player, int host) {
        Bits.set(embassies, player * (playerCount + 1) + host);
    }

    /** Обида {@code holder} на {@code offender} вида {@code kind} ({@link AttitudeParams.Grievance}) в сотых очка. */
    public int grievance(int kind, int holder, int offender) {
        return grievances[(kind * (playerCount + 1) + holder) * (playerCount + 1) + offender];
    }

    public void setGrievance(int kind, int holder, int offender, int hundredths) {
        grievances[(kind * (playerCount + 1) + holder) * (playerCount + 1) + offender] = Math.max(0, hundredths);
    }

    /** Расположение {@code holder} к {@code subject} вида {@code kind} ({@link AttitudeParams.Favor}) в сотых очка. */
    public int favor(int kind, int holder, int subject) {
        return favors[(kind * (playerCount + 1) + holder) * (playerCount + 1) + subject];
    }

    public void setFavor(int kind, int holder, int subject, int hundredths) {
        favors[(kind * (playerCount + 1) + holder) * (playerCount + 1) + subject] = Math.max(0, hundredths);
    }

    /** Ход, когда началась война пары (идущая или последняя); ноль — не воевали. */
    public int warSince(int player, int other) {
        return warSince[player * (playerCount + 1) + other];
    }

    /** Ход последней перемены в войне пары: её начало или последний взятый либо разрушенный город любой стороной. */
    public int warChangeTurn(int player, int other) {
        return warChangeTurn[player * (playerCount + 1) + other];
    }

    /** Сколько клеток было в границах {@code player} на начало войны с {@code other}. */
    public int warTilesAtStart(int player, int other) {
        return warTilesAtStart[player * (playerCount + 1) + other];
    }

    /** Сколько сухопутных юнитов {@code other} убил {@code player} за эту войну. */
    public int warKills(int player, int other) {
        return warKills[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} взял {@code player} за эту войну. */
    public int warCaptures(int player, int other) {
        return warCaptures[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} разрушил {@code player} за эту войну. */
    public int warRazed(int player, int other) {
        return warRazed[player * (playerCount + 1) + other];
    }

    /** Новая война пары: ход начала и клетки сторон на её начало; прочий счёт — с нуля. */
    public void startWarRecord(int player, int other, int tilesOfPlayer, int tilesOfOther) {
        int owners = playerCount + 1;
        int forward = player * owners + other;
        int back = other * owners + player;
        warSince[forward] = turn.getAsInt();
        warSince[back] = turn.getAsInt();
        warChangeTurn[forward] = turn.getAsInt();
        warChangeTurn[back] = turn.getAsInt();
        warTilesAtStart[forward] = tilesOfPlayer;
        warTilesAtStart[back] = tilesOfOther;
        warKills[forward] = 0;
        warKills[back] = 0;
        warCaptures[forward] = 0;
        warCaptures[back] = 0;
        warRazed[forward] = 0;
        warRazed[back] = 0;
        warsEver[forward]++;
        warsEver[back]++;
    }

    /** Пара помирилась: ход мира для истории войн. */
    public void endWarRecord(int player, int other) {
        int owners = playerCount + 1;
        warPeaceTurn[player * owners + other] = turn.getAsInt();
        warPeaceTurn[other * owners + player] = turn.getAsInt();
    }

    /** Сколько войн было у пары за партию, включая идущую. */
    public int warsEver(int player, int other) {
        return warsEver[player * (playerCount + 1) + other];
    }

    /** Ход последнего мира пары; ноль — мира после войны ещё не было. */
    public int warPeaceTurn(int player, int other) {
        return warPeaceTurn[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} взял силой {@code player} за все войны партии. */
    public int warCapturesEver(int player, int other) {
        return warCapturesEver[player * (playerCount + 1) + other];
    }

    /** Сколько городов {@code other} разрушил {@code player} за все войны партии. */
    public int warRazedEver(int player, int other) {
        return warRazedEver[player * (playerCount + 1) + other];
    }

    /** Сколько сухопутных юнитов {@code other} убил {@code player} за все войны партии. */
    public int warKillsEver(int player, int other) {
        return warKillsEver[player * (playerCount + 1) + other];
    }

    /** Сколько раз пара подписывала союз против кого-то за партию. */
    public int alliancesEver(int player, int other) {
        return alliancesEver[player * (playerCount + 1) + other];
    }

    /** Сколько раз пара подписывала мир за партию. */
    public int peacesEver(int player, int other) {
        return peacesEver[player * (playerCount + 1) + other];
    }

    /** Сколько обменов пара подписала за партию. */
    public int tradesEver(int player, int other) {
        return tradesEver[player * (playerCount + 1) + other];
    }

    /** Пара подписала союз против кого-то: в память соратничества. */
    public void addAllianceRecord(int player, int other) {
        addPairRecord(alliancesEver, player, other);
    }

    /** Пара подписала мир. */
    public void addPeaceRecord(int player, int other) {
        addPairRecord(peacesEver, player, other);
    }

    /** Пара подписала обмен. */
    public void addTradeRecord(int player, int other) {
        addPairRecord(tradesEver, player, other);
    }

    private void addPairRecord(int[] record, int player, int other) {
        int owners = playerCount + 1;
        record[player * owners + other]++;
        record[other * owners + player]++;
    }

    public void addWarKill(int player, int other) {
        warKills[player * (playerCount + 1) + other]++;
        warKillsEver[player * (playerCount + 1) + other]++;
    }

    public void addWarCapture(int player, int other) {
        warCaptures[player * (playerCount + 1) + other]++;
        warCapturesEver[player * (playerCount + 1) + other]++;
        markWarChange(player, other);
    }

    public void addWarRazed(int player, int other) {
        warRazed[player * (playerCount + 1) + other]++;
        warRazedEver[player * (playerCount + 1) + other]++;
        markWarChange(player, other);
    }

    private void markWarChange(int player, int other) {
        warChangeTurn[player * (playerCount + 1) + other] = turn.getAsInt();
        warChangeTurn[other * (playerCount + 1) + player] = turn.getAsInt();
    }

    /** Помнит ли {@code victim} сорванную игроком сделку: обида за срыв ещё не сошла. */
    public boolean brokeDeal(int breaker, int victim) {
        return grievance(AttitudeParams.Grievance.BROKEN_DEAL.ordinal(), victim, breaker) > 0;
    }

    /** Внедрён ли у {@code host} шпион игрока. */
    public boolean hasSpy(int player, int host) {
        return Bits.get(spies, player * (playerCount + 1) + host);
    }

    public void setSpy(int player, int host, boolean planted) {
        if (planted) {
            Bits.set(spies, player * (playerCount + 1) + host);
        } else {
            Bits.clear(spies, player * (playerCount + 1) + host);
        }
    }

    /** Закрыта ли игроку новая попытка внедрить шпиона к {@code host} после провала. */
    public boolean spyBarred(int player, int host) {
        return Bits.get(spyBars, player * (playerCount + 1) + host);
    }

    public void setSpyBarred(int player, int host, boolean barred) {
        if (barred) {
            Bits.set(spyBars, player * (playerCount + 1) + host);
        } else {
            Bits.clear(spyBars, player * (playerCount + 1) + host);
        }
    }

    /** Помнит ли {@code victim}, что ловил шпионов или дипломатов игрока: обида за это ещё не сошла. */
    public boolean caughtSpying(int player, int victim) {
        return grievance(AttitudeParams.Grievance.CAUGHT_SPYING.ordinal(), victim, player) > 0;
    }

    /** Верхняя граница номеров сделок; среди номеров меньше неё бывают свободные, см. {@link #dealExists}. */
    public int dealSlots() {
        return dealSlots;
    }

    public boolean dealExists(int deal) {
        return deal >= 0 && deal < dealSlots && dealFirst[deal] != World.NONE;
    }

    /** Первая сторона сделки — та, что её предложила. */
    public int dealFirst(int deal) {
        return dealFirst[deal];
    }

    public int dealSecond(int deal) {
        return dealSecond[deal];
    }

    /** Ход, на котором сделка подписана. */
    public int dealSigned(int deal) {
        return dealSigned[deal];
    }

    /** Действующие пункты сделки; массив не менять. */
    public long[] dealItems(int deal) {
        return dealItems[deal];
    }

    /**
     * Записывает сделку без проверки правил; торговая сеть после этого пересчитывается.
     *
     * @return номер сделки: первый свободный
     */
    public int addDeal(int first, int second, long[] items) {
        int deal = 0;
        while (deal < dealSlots && dealFirst[deal] != World.NONE) {
            deal++;
        }
        if (deal == dealSlots) {
            if (dealSlots == dealFirst.length) {
                int size = dealSlots * 2;
                dealFirst = Arrays.copyOf(dealFirst, size);
                dealSecond = Arrays.copyOf(dealSecond, size);
                dealSigned = Arrays.copyOf(dealSigned, size);
                dealItems = Arrays.copyOf(dealItems, size);
            }
            dealSlots++;
        }
        dealFirst[deal] = (byte) first;
        dealSecond[deal] = (byte) second;
        dealSigned[deal] = turn.getAsInt();
        dealItems[deal] = items.clone();
        trade.markStale();
        return deal;
    }

    /** Убирает сделку; её номер освобождается. */
    public void removeDeal(int deal) {
        dealFirst[deal] = (byte) World.NONE;
        dealSecond[deal] = (byte) World.NONE;
        dealItems[deal] = null;
        trade.markStale();
    }


    /** Записана ли война между игроками. О варварах здесь ничего нет: с ними воюют все и всегда. */
    public boolean atWar(int player, int other) {
        return Bits.get(wars, player * (playerCount + 1) + other);
    }

    /** Записывает войну или мир между двумя игроками — для обеих сторон разом. */
    public void setWar(int player, int other, boolean war) {
        int owners = playerCount + 1;
        if (war) {
            Bits.set(wars, player * owners + other);
            Bits.set(wars, other * owners + player);
        } else {
            Bits.clear(wars, player * owners + other);
            Bits.clear(wars, other * owners + player);
        }
    }

    /** Зафиксированы ли отношения пары: война или мир между ними заданы сценарием навсегда. */
    public boolean relationLocked(int player, int other) {
        return Bits.get(lockedRelations, player * (playerCount + 1) + other);
    }

    /** Фиксирует нынешние отношения двух игроков — для обеих сторон разом. */
    public void lockRelation(int player, int other) {
        int owners = playerCount + 1;
        Bits.set(lockedRelations, player * owners + other);
        Bits.set(lockedRelations, other * owners + player);
    }

    /** Союзники ли игроки по сценарию (их мир при этом зафиксирован — {@link #relationLocked}). */
    public boolean scenarioAllied(int player, int other) {
        return Bits.get(scenarioAllies, player * (playerCount + 1) + other);
    }

    /** Отмечает игроков союзниками сценария — для обеих сторон разом. */
    public void setScenarioAllies(int player, int other) {
        int owners = playerCount + 1;
        Bits.set(scenarioAllies, player * owners + other);
        Bits.set(scenarioAllies, other * owners + player);
    }

    /** Отпечаток сделки, с которой ИИ {@code ai} последний раз сам приходил к {@code human}; ноль — не приходил. */
    public long proposalPrint(int ai, int human) {
        return proposalPrint[ai * (playerCount + 1) + human];
    }

    /** Ход, когда ИИ {@code ai} последний раз сам приходил к {@code human}. */
    public int proposalTurn(int ai, int human) {
        return proposalTurn[ai * (playerCount + 1) + human];
    }

    /** Запоминает, с чем ИИ {@code ai} пришёл к {@code human} в этот ход. */
    public void setProposal(int ai, int human, long print) {
        proposalPrint[ai * (playerCount + 1) + human] = print;
        proposalTurn[ai * (playerCount + 1) + human] = turn.getAsInt();
    }

    // ---- Отпечаток мира

    long mix(long hash) {
        hash = World.mix(hash, wars);
        hash = World.mix(hash, lockedRelations);
        hash = World.mix(hash, scenarioAllies);
        hash = World.mix(hash, proposalPrint);
        hash = World.mix(hash, proposalTurn);
        hash = World.mix(hash, contacts);
        hash = World.mix(hash, embassies);
        hash = World.mix(hash, spies);
        hash = World.mix(hash, spyBars);
        hash = World.mix(hash, grievances);
        hash = World.mix(hash, favors);
        hash = World.mix(hash, warSince);
        hash = World.mix(hash, warChangeTurn);
        hash = World.mix(hash, warTilesAtStart);
        hash = World.mix(hash, warKills);
        hash = World.mix(hash, warCaptures);
        hash = World.mix(hash, warRazed);
        hash = World.mix(hash, warsEver);
        hash = World.mix(hash, warPeaceTurn);
        hash = World.mix(hash, warCapturesEver);
        hash = World.mix(hash, warRazedEver);
        hash = World.mix(hash, warKillsEver);
        hash = World.mix(hash, alliancesEver);
        hash = World.mix(hash, peacesEver);
        hash = World.mix(hash, tradesEver);
        hash = World.mix(hash, dealSlots);
        for (int deal = 0; deal < dealSlots; deal++) {
        if (dealFirst[deal] == World.NONE) {
        continue;
        }
        hash = World.mix(hash, (long) deal << 32 | (dealFirst[deal] & 0xFF) << 8 | dealSecond[deal] & 0xFF);
        hash = World.mix(hash, dealSigned[deal]);
        hash = World.mix(hash, dealItems[deal]);
        }
        return hash;
    }
}
