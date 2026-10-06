package dev.game4x.core.effect;

/** Какой параметр меняет боевой модификатор. */
public enum Stat {
    /** Только когда юнит атакует. */
    ATTACK,
    /** Только когда юнит защищается. */
    DEFENSE,
    /** В обоих случаях. */
    STRENGTH
}
