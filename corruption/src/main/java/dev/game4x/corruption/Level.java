package dev.game4x.corruption;

/**
 * Словесный уровень коррупции для интерфейса: «Minimal», «Nuisance»… Число — первичное, слово выводится из него:
 * подходит первый уровень, чей предел не меньше доли потерь города.
 *
 * @param name  слово для интерфейса
 * @param upToBp до какой доли потерь (включительно, в десятитысячных) город называется так; последний уровень — без предела
 */
public record Level(String name, int upToBp) {

    public Level {
        if (name == null || name.isBlank() || upToBp < 0) {
            throw new IllegalArgumentException("Bad corruption level");
        }
    }
}
