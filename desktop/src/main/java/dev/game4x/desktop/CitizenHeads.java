package dev.game4x.desktop;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;

import java.util.Optional;

/**
 * Лица жителей из листа {@code Art/SmallHeads/popHeads.pcx} (клетки 50×50). Лист устроен так:
 * столбцы 0–4 — мужчины пяти культурных групп (американская, европейская, средиземноморская,
 * ближневосточная, азиатская), столбцы 5–9 — женщины тех же групп; строки идут четвёрками по
 * эпохам, внутри четвёрки — настроение (счастлив, доволен, недоволен, сопротивляется). Ниже —
 * три строки специалистов (артист, сборщик налогов, учёный), где столбец — эпоха.
 *
 * <p>Культурная группа игрока — знание о картинке: её задают снаружи, в ядре её нет.
 */
final class CitizenHeads implements Disposable {

    static final int CELL = 50;
    private static final int GROUPS = 5;
    private static final int MOODS = 4;
    private static final int CONTENT = 1;
    private static final int ENTERTAINER_ROW = 16;
    private static final int ERAS = 4;

    private final Optional<Texture> texture;
    /** Культурная группа каждого игрока; у игрока без цивилизации — нулевая. */
    private int[] playerCulture = new int[0];

    CitizenHeads(Optional<Civ3Install> civ3) {
        texture = civ3.flatMap(install -> install.art("Art/SmallHeads/popHeads.pcx")).map(Civ3TerrainRenderer::toTexture);
    }

    void setPlayerCultures(int[] cultures) {
        playerCulture = cultures;
    }

    /** Культурная группа игрока, 0..4. */
    int culture(int player) {
        return player >= 0 && player < playerCulture.length ? Math.max(0, Math.min(GROUPS - 1, playerCulture[player])) : 0;
    }

    boolean available() {
        return texture.isPresent();
    }

    /**
     * Рисует лицо жителя: мужчины и женщины идут через одного.
     *
     * @param citizen номер жителя в городе: чётные — мужчины, нечётные — женщины
     * @param idle    житель не обрабатывает клетку: он артист
     * @param size    сторона картинки на экране
     */
    void draw(SpriteBatch batch, int player, int era, int citizen, boolean idle, float x, float y, float size) {
        if (texture.isEmpty()) {
            return;
        }
        int age = Math.max(0, Math.min(ERAS - 1, era));
        int female = citizen % 2 * GROUPS;
        int column = idle ? age + female : culture(player) + female;
        int row = idle ? ENTERTAINER_ROW : age * MOODS + CONTENT;
        batch.draw(texture.get(), x, y, size, size, column * CELL, row * CELL, CELL, CELL, false, false);
    }

    @Override
    public void dispose() {
        texture.ifPresent(Texture::dispose);
    }
}
