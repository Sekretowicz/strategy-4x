package dev.game4x.core.effect;

import java.util.List;
import java.util.Set;

/**
 * Условие по тегам. Пустые списки означают «не проверять».
 * Пример JSON: { "anyTag": ["cavalry"], "noneTag": ["chariot"] }
 */
public record TagQuery(List<String> anyTag, List<String> allTag, List<String> noneTag) {

    public TagQuery {
        anyTag = anyTag == null ? List.of() : List.copyOf(anyTag);
        allTag = allTag == null ? List.of() : List.copyOf(allTag);
        noneTag = noneTag == null ? List.of() : List.copyOf(noneTag);
    }

    public static TagQuery any(String... tags) {
        return new TagQuery(List.of(tags), List.of(), List.of());
    }

    public boolean matches(Set<String> tags) {
        if (!anyTag.isEmpty() && anyTag.stream().noneMatch(tags::contains)) {
            return false;
        }
        if (!tags.containsAll(allTag)) {
            return false;
        }
        return noneTag.stream().noneMatch(tags::contains);
    }
}
