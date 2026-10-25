package dev.game4x.core.ai;

import dev.game4x.core.world.World;

/**
 * Что замыслу ({@link Campaign}) не хватает и что поэтому стоит построить: столько-то бойцов, мест на
 * транспортах и кораблей охраны. Считает {@link Recruiter}, читает {@link ProductionPlanner}.
 *
 * <p>Нужды замыслов на разных театрах (материках места сбора, {@link Forces#sameTheatre}) — цепочкой через {@code next}: город строит
 * для того, кому может помочь ({@link #serving}), — Австралия для своего похода, Бирма для своего.
 *
 * @param attackers  сколько ещё нападающих нужно ударной группе
 * @param transport  сколько мест на транспортах не хватает
 * @param escorts    сколько кораблей охраны не хватает
 * @param muster     где группа собирается (клетка своего города или порта); {@link World#NONE} — нигде
 * @param overseas   группа поплывёт: строить её стоит у порта, и морская пехота ценнее
 * @param urgent     бойцы набраны, ждут только кораблей: корабли нужнее всего прочего
 * @param patrols    сколько боевых кораблей не хватает береговой охране ({@link Fleet}); строят любые города у воды
 * @param next       нужды замысла на другом театре; {@code null} — их нет
 */
public record MilitaryDemand(int attackers, int transport, int escorts, int muster, boolean overseas,
                             boolean urgent, int patrols, MilitaryDemand next) {

    /** Ничего не нужно. */
    public static final MilitaryDemand NONE = new MilitaryDemand(0, 0, 0, World.NONE, false, false, 0);

    /** Нужды одного замысла. */
    public MilitaryDemand(int attackers, int transport, int escorts, int muster, boolean overseas, boolean urgent,
                          int patrols) {
        this(attackers, transport, escorts, muster, overseas, urgent, patrols, null);
    }

    /** Нужды замысла без спешки и без охраны берегов. */
    public MilitaryDemand(int attackers, int transport, int escorts, int muster, boolean overseas) {
        this(attackers, transport, escorts, muster, overseas, false, 0);
    }

    /** Те же нужды и столько недостающих кораблей береговой охраны. */
    public MilitaryDemand withPatrols(int patrols) {
        return new MilitaryDemand(attackers, transport, escorts, muster, overseas, urgent, patrols, next);
    }

    /** Те же нужды и в конце цепочки — нужды замысла на ещё одном театре. */
    public MilitaryDemand and(MilitaryDemand other) {
        if (!other.any()) {
            return this;
        }
        if (!any() && next == null) {
            return other.withPatrols(patrols);
        }
        return new MilitaryDemand(attackers, transport, escorts, muster, overseas, urgent, patrols,
                next == null ? other : next.and(other));
    }

    /**
     * Нужды, которые может закрыть город на этой клетке: первого в цепочке замысла, чьё место сбора на том же
     * материке или у той же воды не дальше {@code shipyardReach}; береговая охрана — общая. Никому не помочь —
     * первый в цепочке (город сам увидит, что его нужды не для него).
     */
    public MilitaryDemand serving(World world, int tile, int shipyardReach) {
        for (MilitaryDemand each = this; each != null; each = each.next) {
            if (each.muster != World.NONE && Forces.serves(world, tile, each.muster, shipyardReach)) {
                return each == this ? this : each.withPatrols(patrols);
            }
        }
        return this;
    }

    public boolean any() {
        return attackers > 0 || transport > 0 || escorts > 0 || patrols > 0;
    }
}
