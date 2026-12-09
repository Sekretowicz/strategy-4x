package dev.game4x.civ3render;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3PediaIcons;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Значки построек Civ3 из листа {@code Art/city screen/buildings-small.pcx}: клетки 32×32 через
 * пиксель, первая — с отступом в такую же клетку от левого верхнего угла листа. Строку постройки
 * называет её запись в {@code PediaIcons.txt} ({@code #ICON_BLDG_Granary}): слово {@code SINGLE},
 * {@code ERA} или {@code CULTURE} и номер строки. Столбец — по слову: единственный, эпоха владельца
 * или культурная группа его цивилизации.
 */
public final class BuildingIcons implements Disposable {

    private static final int CELL = 32;
    private static final int STEP = 33;
    private static final int ERAS = 4;
    private static final int GROUPS = 5;
    private static final int BY_ERA = 1;
    private static final int BY_CULTURE = 2;

    /**
     * Крупные картинки тех же построек — {@code buildings-large.pcx}: клетки 50×40 через пиксель, те
     * же строки и столбцы. Ими рисуется кнопка производства: мелкий значок, растянутый до её размера,
     * выходит угловатым.
     */
    public static final int LARGE_W = 50;
    public static final int LARGE_H = 40;
    private static final int LARGE_LEFT = 33;
    private static final int LARGE_TOP = 33;
    private static final int LARGE_STEP_X = 51;
    private static final int LARGE_STEP_Y = 41;

    private final Optional<Civ3Install> civ3;
    private final Optional<Texture> sheet;
    private final Optional<Texture> large;
    /** По id постройки: строка в листе и то, чем выбирается столбец; без записи — {@code null}. */
    private final Map<String, int[]> places = new HashMap<>();

    public BuildingIcons(Optional<Civ3Install> civ3) {
        this.civ3 = civ3;
        this.sheet = civ3.flatMap(install -> install.art("Art/city screen/buildings-small.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
        this.large = civ3.flatMap(install -> install.art("Art/city screen/buildings-large.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
    }

    /**
     * Рисует крупную картинку постройки ({@link #LARGE_W}×{@link #LARGE_H}, умноженные на
     * {@code scale}), левый нижний угол — {@code (x, y)}.
     *
     * @return {@code false}, если крупной картинки нет: вызывающий берёт мелкий значок
     */
    public boolean drawLarge(SpriteBatch batch, String id, int era, int culture, float x, float y, float scale) {
        int[] place = places.get(id);
        if (place == null || large.isEmpty()
                || LARGE_TOP + LARGE_STEP_Y * place[0] + LARGE_H > large.get().getHeight()) {
            return false;
        }
        int column = place[1] == BY_ERA ? Math.max(0, Math.min(ERAS - 1, era))
                : place[1] == BY_CULTURE ? Math.max(0, Math.min(GROUPS - 1, culture)) : 0;
        batch.draw(large.get(), x, y, LARGE_W * scale, LARGE_H * scale, LARGE_LEFT + LARGE_STEP_X * column,
                LARGE_TOP + LARGE_STEP_Y * place[0], LARGE_W, LARGE_H, false, false);
        return true;
    }

    /**
     * Задаёт постройки партии; вызывать после выбора сценария, у которого свой {@code PediaIcons.txt}.
     *
     * @param pediaKeys ключ записи цивилопедии по id постройки (например {@code BLDG_Granary})
     */
    public void setPediaKeys(Map<String, String> pediaKeys) {
        places.clear();
        if (civ3.isEmpty() || sheet.isEmpty()) {
            return;
        }
        Civ3PediaIcons pedia = Civ3PediaIcons.read(civ3.get().searchRoots());
        for (Map.Entry<String, String> entry : pediaKeys.entrySet()) {
            List<String> lines = pedia.lines("ICON_" + entry.getValue());
            if (lines.size() < 2) {
                continue;
            }
            try {
                int row = Integer.parseInt(lines.get(1).trim());
                int mode = lines.get(0).equalsIgnoreCase("ERA") ? BY_ERA
                        : lines.get(0).equalsIgnoreCase("CULTURE") ? BY_CULTURE : 0;
                if (row >= 0 && STEP * (row + 2) <= sheet.get().getHeight()) {
                    places.put(entry.getKey(), new int[] {row, mode});
                }
            } catch (NumberFormatException e) {
                // Запись без номера строки: значка у постройки нет.
            }
        }
    }

    /**
     * Рисует значок постройки в квадрате со стороной {@code size}, левый нижний угол — {@code (x, y)}.
     *
     * @param era     эпоха владельца города
     * @param culture культурная группа его цивилизации
     * @return {@code false}, если значка нет: вызывающий обходится подписью
     */
    public boolean draw(SpriteBatch batch, String id, int era, int culture, float x, float y, float size) {
        int[] place = places.get(id);
        if (place == null) {
            return false;
        }
        int column = place[1] == BY_ERA ? Math.max(0, Math.min(ERAS - 1, era))
                : place[1] == BY_CULTURE ? Math.max(0, Math.min(GROUPS - 1, culture)) : 0;
        batch.draw(sheet.get(), x, y, size, size, STEP * (column + 1), STEP * (place[0] + 1), CELL, CELL, false, false);
        return true;
    }

    @Override
    public void dispose() {
        large.ifPresent(Texture::dispose);
        sheet.ifPresent(Texture::dispose);
    }
}
