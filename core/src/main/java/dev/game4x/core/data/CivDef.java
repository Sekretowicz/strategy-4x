package dev.game4x.core.data;

import dev.game4x.core.effect.Modifier;

import java.util.List;
import java.util.Set;

/**
 * Цивилизация: то, чем один игрок отличается от другого по правилам.
 *
 * @param name       название («Rome»)
 * @param adjective  прилагательное («Roman»)
 * @param leader     имя правителя
 * @param traits     черты: {@link #MILITARISTIC} и прочие, строчными буквами
 * @param cityNames  названия городов в порядке основания
 * @param startTechs id технологий, известных с начала игры
 * @param buildOften на что цивилизация под управлением ИИ налегает в производстве
 * @param buildNever чего ИИ этой цивилизации не строит, пока есть что строить ещё
 * @param modifiers  что цивилизация меняет в правилах числом: {@code Stat.BUILDING_COST}, {@code Stat.BORDER_CULTURE}
 * @param aggression агрессивность правителя, от {@link #MIN_AGGRESSION} до {@link #MAX_AGGRESSION}, ноль — средняя;
 *                   как в Civ3 (поле RACE): основа отношения к другим ({@code AttitudeRules}) и шанс задумать войну
 *                   ({@code StandardWarFactor.TEMPER})
 */
public record CivDef(String id, String name, String adjective, String leader, Set<String> traits,
                     List<String> cityNames, List<String> startTechs, Set<BuildFocus> buildOften,
                     Set<BuildFocus> buildNever, List<Modifier> modifiers, int aggression) {

    /** Самая миролюбивая цивилизация. */
    public static final int MIN_AGGRESSION = -2;
    /** Самая агрессивная цивилизация. */
    public static final int MAX_AGGRESSION = 2;

    /** Цивилизация средней агрессивности. */
    public CivDef(String id, String name, String adjective, String leader, Set<String> traits,
                  List<String> cityNames, List<String> startTechs, Set<BuildFocus> buildOften,
                  Set<BuildFocus> buildNever, List<Modifier> modifiers) {
        this(id, name, adjective, leader, traits, cityNames, startTechs, buildOften, buildNever, modifiers, 0);
    }

    /** Цивилизация, ничего не меняющая в правилах числом. */
    public CivDef(String id, String name, String adjective, String leader, Set<String> traits,
                  List<String> cityNames, List<String> startTechs, Set<BuildFocus> buildOften,
                  Set<BuildFocus> buildNever) {
        this(id, name, adjective, leader, traits, cityNames, startTechs, buildOften, buildNever, null);
    }

    /** Цивилизация без пристрастий в производстве. */
    public CivDef(String id, String name, String adjective, String leader, Set<String> traits,
                  List<String> cityNames, List<String> startTechs) {
        this(id, name, adjective, leader, traits, cityNames, startTechs, null, null, null);
    }

    /** Воинственные: юниты вдвое чаще поднимаются в опыте. */
    public static final String MILITARISTIC = "militaristic";
    /**
     * Экспансионисты вдвое быстрее делают чужих жителей своими ({@code OccupationRules}); границы у них
     * растут раньше — через {@link #modifiers}.
     */
    public static final String EXPANSIONIST = "expansionist";
    /** Торговые: прибавок в правилах нет, скидку на постройки даёт {@link #modifiers}. */
    public static final String COMMERCIAL = "commercial";
    /** Религиозные быстрее переживают революцию. */
    public static final String RELIGIOUS = "religious";
    /** Трудолюбивые: рабочие работают в полтора раза быстрее. */
    public static final String INDUSTRIOUS = "industrious";
    /** Мореходы: ИИ этой цивилизации охотнее ставит города на морском берегу. */
    public static final String SEAFARING = "seafaring";

    public CivDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("CivDef.id is required");
        }
        traits = traits == null ? Set.of() : Set.copyOf(traits);
        cityNames = cityNames == null ? List.of() : List.copyOf(cityNames);
        startTechs = startTechs == null ? List.of() : List.copyOf(startTechs);
        buildOften = buildOften == null ? Set.of() : Set.copyOf(buildOften);
        buildNever = buildNever == null ? Set.of() : Set.copyOf(buildNever);
        modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
        if (aggression < MIN_AGGRESSION || aggression > MAX_AGGRESSION) {
            throw new IllegalArgumentException("CivDef.aggression must be " + MIN_AGGRESSION + ".." + MAX_AGGRESSION
                    + ": " + aggression);
        }
    }
}
