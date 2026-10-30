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
 * @param range          радиус действия авиации в клетках; 0 — не летает на задания
 * @param rebase         на сколько клеток самолёт перелетает с базы на базу; 0 — не перелетает
 * @param bombard        сила обстрела ({@code BombardRules}); 0 — не стреляет
 * @param bombardRange   на сколько клеток бьёт обстрел; 0 при ненулевой силе — по клеткам не стреляет
 * @param rateOfFire     сколько выстрелов в одном обстреле
 * @param airDefense     сила ПВО: чем юнит стреляет по самолёту, бомбящему его клетку; 0 — не стреляет
 * @param requiresResources id ресурсов, которые должны дойти до города по торговой сети, чтобы его строить
 *                       (легионеру — железо, всаднику — лошади)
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
        int capacity,
        int range,
        int rebase,
        int bombard,
        int bombardRange,
        int rateOfFire,
        int airDefense,
        List<String> requiresResources
) {
    /** Юнит без нужных ресурсов. */
    public UnitDef(String id, int cost, int attack, int defense, int moves, int hitPoints, Set<String> tags,
                   List<String> upgradesTo, List<Modifier> modifiers, int populationCost, String requiresTech,
                   Set<String> civs, int capacity, int range, int rebase, int bombard, int bombardRange,
                   int rateOfFire, int airDefense) {
        this(id, cost, attack, defense, moves, hitPoints, tags, upgradesTo, modifiers, populationCost, requiresTech,
                civs, capacity, range, rebase, bombard, bombardRange, rateOfFire, airDefense, List.of());
    }

    /** Юнит без ПВО. */
    public UnitDef(String id, int cost, int attack, int defense, int moves, int hitPoints, Set<String> tags,
                   List<String> upgradesTo, List<Modifier> modifiers, int populationCost, String requiresTech,
                   Set<String> civs, int capacity, int range, int rebase, int bombard, int bombardRange,
                   int rateOfFire) {
        this(id, cost, attack, defense, moves, hitPoints, tags, upgradesTo, modifiers, populationCost, requiresTech,
                civs, capacity, range, rebase, bombard, bombardRange, rateOfFire, 0);
    }

    /** Юнит, который не обстреливает. */
    public UnitDef(String id, int cost, int attack, int defense, int moves, int hitPoints, Set<String> tags,
                   List<String> upgradesTo, List<Modifier> modifiers, int populationCost, String requiresTech,
                   Set<String> civs, int capacity, int range, int rebase) {
        this(id, cost, attack, defense, moves, hitPoints, tags, upgradesTo, modifiers, populationCost, requiresTech,
                civs, capacity, range, rebase, 0, 0, 0);
    }

    /** Юнит без авиационных чисел. */
    public UnitDef(String id, int cost, int attack, int defense, int moves, int hitPoints, Set<String> tags,
                   List<String> upgradesTo, List<Modifier> modifiers, int populationCost, String requiresTech,
                   Set<String> civs, int capacity) {
        this(id, cost, attack, defense, moves, hitPoints, tags, upgradesTo, modifiers, populationCost, requiresTech,
                civs, capacity, 0, 0);
    }

    /** Метка короля: в режимах цареубийства держава, потерявшая королей, выбывает. */
    public static final String TAG_KING = "king";
    /** Корабль: ходит по воде. */
    public static final String TAG_SEA = "sea";
    /** Летающий: рельеф ему не важен. */
    public static final String TAG_AIR = "air";
    /** Радар: юнит видит на {@code VisionParams.radarRadius} шагов, и рельеф обзору не мешает. */
    public static final String TAG_RADAR = "radar";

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
        requiresResources = requiresResources == null ? List.of() : List.copyOf(requiresResources);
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
        if (range < 0 || rebase < 0) {
            throw new IllegalArgumentException("UnitDef.range and rebase must not be negative: " + id);
        }
        if (bombard < 0 || bombardRange < 0 || rateOfFire < 0 || airDefense < 0) {
            throw new IllegalArgumentException("UnitDef bombard numbers must not be negative: " + id);
        }
    }
}
