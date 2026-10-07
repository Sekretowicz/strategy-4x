package dev.game4x.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Flic;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3UnitArt;
import dev.game4x.assets.civ3.PcxReader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Анимированные юниты Civ3: по типу юнита и действию отдаёт ролик — два листа кадров (сам юнит
 * и его одежда, которая красится в цвет игрока) — и звуки действия. Всё грузится при первом
 * обращении и остаётся в памяти; чего в установке нет, того нет и здесь, и юнит рисуется значком.
 *
 * <p>Каталог юнита ищется по имени, собранному из id типа («war_elephant» → «War Elephant»):
 * у стандартных юнитов они совпадают. Точное соответствие лежит в {@code PediaIcons.txt}, его
 * пока никто не читает.
 */
final class Civ3UnitSprites implements Disposable {

    /** Ролик одного действия: кадры всех восьми направлений. */
    static final class Clip {
        private final Texture base;
        private final Texture tint;
        private final int width;
        private final int height;
        private final int frames;
        private final int directions;
        private final float frameSeconds;
        /** Сдвиг левого нижнего угла кадра от середины клетки, в мировых координатах (Y вверх). */
        private final float left;
        private final float bottom;

        private Clip(Civ3Flic flic, int[] whitePalette) {
            base = Civ3TerrainRenderer.toTexture(flic.baseSheet());
            tint = Civ3TerrainRenderer.toTexture(flic.tintSheet(whitePalette));
            width = flic.width();
            height = flic.height();
            frames = flic.framesPerDirection();
            directions = flic.directions();
            frameSeconds = flic.frameMillis() / 1000f;
            left = flic.offsetLeft() - flic.canvasWidth() / 2f;
            bottom = flic.canvasHeight() / 2f - flic.offsetTop() - flic.height();
        }

        /** Сколько секунд длится ролик, сыгранный один раз. */
        float duration() {
            return frames * frameSeconds;
        }
    }

    private final Optional<Civ3Install> civ3;
    private final int[] whitePalette;
    /** По id типа юнита; значение {@code null} — каталога юнита в установке нет. */
    private final Map<String, Civ3UnitArt> art = new HashMap<>();
    /** По «id типа/действие»; значение {@code null} — такого ролика нет. */
    private final Map<String, Clip> clips = new HashMap<>();
    private final Color drawColor = new Color();

    Civ3UnitSprites(Optional<Civ3Install> civ3) {
        this.civ3 = civ3;
        // Оттенки одежды берутся из палитры «белой» цивилизации; без неё одежда ровно белая.
        int[] white = new int[256];
        java.util.Arrays.fill(white, 0xFFFFFF);
        civ3.map(install -> install.root().resolve("Art/Units/Palettes/ntp00.pcx"))
                .filter(Files::isRegularFile)
                .ifPresent(file -> System.arraycopy(PcxReader.read(file).paletteRgb(), 0, white, 0, 256));
        this.whitePalette = white;
    }

    /** Палитра «белой» цивилизации: оттенки, которыми рисуется всё, что красится в цвет игрока. */
    int[] whitePalette() {
        return whitePalette;
    }

    private Civ3UnitArt art(String unitId) {
        if (!art.containsKey(unitId)) {
            StringBuilder name = new StringBuilder();
            for (String word : unitId.split("_")) {
                name.append(name.isEmpty() ? "" : " ").append(word);
            }
            art.put(unitId, civ3.flatMap(install -> Civ3UnitArt.find(install.searchRoots(), name.toString())).orElse(null));
        }
        return art.get(unitId);
    }

    /** Ролик действия (названия — в {@link Civ3UnitArt}) или {@code null}, если его нет. */
    Clip clip(String unitId, String action) {
        String key = unitId + "/" + action;
        if (!clips.containsKey(key)) {
            Civ3UnitArt unit = art(unitId);
            Clip clip = null;
            Optional<Path> file = unit == null ? Optional.empty() : unit.animation(action);
            if (file.isPresent()) {
                try {
                    clip = new Clip(Civ3Flic.read(file.get()), whitePalette);
                } catch (RuntimeException e) {
                    // Нечитаемый ролик — не повод падать: юнит останется значком.
                    Gdx.app.error("units", "Cannot load " + file.get() + ": " + e.getMessage());
                }
            }
            clips.put(key, clip);
        }
        return clips.get(key);
    }

    /** Звуки действия; пустой список — беззвучное или юнита в установке нет. */
    List<Civ3UnitArt.Cue> sound(String unitId, String action) {
        Civ3UnitArt unit = art(unitId);
        return unit == null ? List.of() : unit.sound(action);
    }

    /**
     * Рисует кадр ролика так, чтобы середина клетки пришлась на ({@code cx}, {@code cy}).
     *
     * @param direction направление взгляда, константы {@link Civ3Flic}
     * @param seconds   сколько времени ролик уже идёт
     * @param loop      по кругу или остановиться на последнем кадре
     * @param owner     цвет игрока — им красится одежда
     */
    void draw(SpriteBatch batch, Clip clip, int direction, float seconds, boolean loop, float cx, float cy,
              Color owner, float alpha) {
        int frame = (int) (seconds / clip.frameSeconds);
        frame = loop ? Math.floorMod(frame, clip.frames) : Math.max(0, Math.min(clip.frames - 1, frame));
        int row = Math.floorMod(direction, clip.directions);
        float x = cx + clip.left;
        float y = cy + clip.bottom;
        batch.setColor(1, 1, 1, alpha);
        batch.draw(clip.base, x, y, clip.width, clip.height, frame * clip.width, row * clip.height,
                clip.width, clip.height, false, false);
        drawColor.set(owner.r, owner.g, owner.b, alpha);
        batch.setColor(drawColor);
        batch.draw(clip.tint, x, y, clip.width, clip.height, frame * clip.width, row * clip.height,
                clip.width, clip.height, false, false);
        batch.setColor(Color.WHITE);
    }

    @Override
    public void dispose() {
        for (Clip clip : clips.values()) {
            if (clip != null) {
                clip.base.dispose();
                clip.tint.dispose();
            }
        }
    }
}
