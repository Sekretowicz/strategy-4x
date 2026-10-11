package dev.game4x.core.ai;

import dev.game4x.core.world.World;

/**
 * Что замыслу ({@link Campaign}) не хватает и что поэтому стоит построить: столько-то бойцов, мест на
 * транспортах и кораблей охраны. Считает {@link Recruiter}, читает {@link ProductionPlanner}.
 *
 * @param attackers  сколько ещё нападающих нужно ударной группе
 * @param transport  сколько мест на транспортах не хватает
 * @param escorts    сколько кораблей охраны не хватает
 * @param muster     где группа собирается (клетка своего города или порта); {@link World#NONE} — нигде
 * @param overseas   группа поплывёт: строить её стоит у порта, и морская пехота ценнее
 * @param urgent     бойцы набраны, ждут только кораблей: корабли нужнее всего прочего
 * @param patrols    сколько боевых кораблей не хватает береговой охране ({@link Fleet}); строят любые города у воды
 */
public record MilitaryDemand(int attackers, int transport, int escorts, int muster, boolean overseas,
                             boolean urgent, int patrols) {

    /** Ничего не нужно. */
    public static final MilitaryDemand NONE = new MilitaryDemand(0, 0, 0, World.NONE, false, false, 0);

    /** Нужды замысла без спешки и без охраны берегов. */
    public MilitaryDemand(int attackers, int transport, int escorts, int muster, boolean overseas) {
        this(attackers, transport, escorts, muster, overseas, false, 0);
    }

    /** Те же нужды и столько недостающих кораблей береговой охраны. */
    public MilitaryDemand withPatrols(int patrols) {
        return new MilitaryDemand(attackers, transport, escorts, muster, overseas, urgent, patrols);
    }

    public boolean any() {
        return attackers > 0 || transport > 0 || escorts > 0 || patrols > 0;
    }
}
