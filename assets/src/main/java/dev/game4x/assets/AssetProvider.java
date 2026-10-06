package dev.game4x.assets;

import java.util.Optional;

/**
 * Единственная точка, через которую рендер получает графику.
 * Реализации: Civ3AssetProvider (временная, из локальной установки Civ3),
 * в будущем — свой набор ассетов от дизайнера.
 *
 * <p>Если спрайта нет — возвращается empty, и рендер рисует заглушку.
 * Отсутствие спрайта НЕ является ошибкой: у Civ3 нет графики для наших уникальных юнитов.
 */
public interface AssetProvider {

    Optional<RgbaImage> sprite(SpriteKey key);
}
