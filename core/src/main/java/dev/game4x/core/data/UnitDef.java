package dev.game4x.core.data;

import dev.game4x.core.effect.Modifier;

import java.util.List;
import java.util.Set;

/**
 * Неизменяемое описание типа юнита, загружаемое из data/units/*.json.
 * Это ОПРЕДЕЛЕНИЕ, а не экземпляр юнита на карте.
 *
 * @param cost           цена постройки в щитах; 0 и меньше — построить нельзя
 * @param populationCost сколько жителей уходит из города вместе с построенным юнитом (поселенец)
 * @param requiresTech   id технологии, без которой юнита не построить; {@code null} — не нужна
 * @param civs           id цивилизаций, которым юнит доступен; пусто — всем
 * @param capacity       сколько сухопутных юнитов корабль берёт на борт; 0 — не перевозит
 */
public record UnitDef(
        String id,
        int cost,
        int attack,
        int defense,
        int moves,
        int hitPoints,
        Set<String> tags,
        List<String> upgradesTo,
        List<Modifier> modifiers,
        int populationCost,
        String requiresTech,
        Set<String> civs,
        int capacity
) {
    /** Метка короля: в режимах цареубийства держава, потерявшая королей, выбывает. */
    public static final String TAG_KING = "king";
    /** Корабль: ходит по воде. */
    public static final String TAG_SEA = "sea";
    /** Летающий: рельеф ему не важен. */
    public static final String TAG_AIR = "air";

    /** Юнит, который никого не перевозит. */
    public UnitDef(String id, int cost, int attack, int defense, int moves, int hitPoints, Set<String> tags,
                   List<String> upgradesTo, List<Modifier> modifiers, int populationCost, String requiresTech,
                   Set<String> civs) {
        this(id, cost, attack, defense, moves, hitPoints, tags, upgradesTo, modifiers, populationCost, requiresTech,
                civs, 0);
    }

    /** Юнит, доступный всем и без технологий. */
    public UnitDef(String id, int cost, int attack, int defense, int moves, int hitPoints, Set<String> tags,
                   List<String> upgradesTo, List<Modifier> modifiers, int populationCost) {
        this(id, cost, attack, defense, moves, hitPoints, tags, upgradesTo, modifiers, populationCost, null, null, 0);
    }

    /** Юнит, который не забирает жителей из города. */
    public UnitDef(String id, int cost, int attack, int defense, int moves, int hitPoints, Set<String> tags,
                   List<String> upgradesTo, List<Modifier> modifiers) {
        this(id, cost, attack, defense, moves, hitPoints, tags, upgradesTo, modifiers, 0, null, null, 0);
    }

    public UnitDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("UnitDef.id is required");
        }
        tags = tags == null ? Set.of() : Set.copyOf(tags);
        civs = civs == null ? Set.of() : Set.copyOf(civs);
        upgradesTo = upgradesTo == null ? List.of() : List.copyOf(upgradesTo);
        modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
        if (hitPoints <= 0) {
            hitPoints = 3;
        }
        if (moves <= 0) {
            moves = 1;
        }
        if (populationCost < 0) {
            throw new IllegalArgumentException("UnitDef.populationCost must not be negative: " + id);
        }
        if (capacity < 0) {
            throw new IllegalArgumentException("UnitDef.capacity must not be negative: " + id);
        }
    }
}
