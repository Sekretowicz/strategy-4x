package dev.game4x.assets;

/**
 * Логическое имя спрайта. Код игры запрашивает «юнит spearman, кадр стояния»,
 * а не конкретный файл. Какой файл за этим стоит — решает AssetProvider.
 *
 * @param category например "terrain", "unit", "city", "ui"
 * @param id       id из игровых данных: "grassland", "spearman"
 * @param variant  вариант/кадр: "default", "idle_0", "attack_3"
 */
public record SpriteKey(String category, String id, String variant) {

    public static SpriteKey of(String category, String id) {
        return new SpriteKey(category, id, "default");
    }
}
