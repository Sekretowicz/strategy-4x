package dev.game4x.core.ai;

import dev.game4x.core.world.World;

/**
 * Кто идёт в поход и чего для него не хватает. {@link #recruit} отдаёт приказы свободным юнитам,
 * {@link #demand} — чистая функция. Реализация по умолчанию — {@link ForceRecruiter}.
 */
public interface Recruiter {

    /** Свободные бойцы, транспорты и корабли охраны получают приказы замысла. */
    void recruit(World world, Campaign campaign);

    /** Чего замыслу не хватает: это строят города. */
    MilitaryDemand demand(World world, Campaign campaign);

    /** Замысел окончен: его юниты снова свободны. */
    void release(World world, Campaign campaign);
}
