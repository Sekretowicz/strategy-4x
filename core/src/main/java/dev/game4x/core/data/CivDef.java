package dev.game4x.core.data;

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
 */
public record CivDef(String id, String name, String adjective, String leader, Set<String> traits,
                     List<String> cityNames, List<String> startTechs) {

    /** Воинственные: юниты вдвое чаще поднимаются в опыте. */
    public static final String MILITARISTIC = "militaristic";
    /** Трудолюбивые: рабочие работают в полтора раза быстрее. */
    public static final String INDUSTRIOUS = "industrious";

    public CivDef {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("CivDef.id is required");
        }
        traits = traits == null ? Set.of() : Set.copyOf(traits);
        cityNames = cityNames == null ? List.of() : List.copyOf(cityNames);
        startTechs = startTechs == null ? List.of() : List.copyOf(startTechs);
    }
}
