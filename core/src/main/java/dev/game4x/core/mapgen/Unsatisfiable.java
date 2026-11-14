package dev.game4x.core.mapgen;

/**
 * Параметры карты невыполнимы на этом seed: суше не вырасти до заданной доли, игрокам не хватает места. Отдельный тип,
 * чтобы серия партий могла пропустить такой seed, не глотая прочие {@link IllegalArgumentException}.
 */
public final class Unsatisfiable extends IllegalArgumentException {

    public Unsatisfiable(String reason) {
        super("Map parameters cannot be satisfied: " + reason);
    }
}
