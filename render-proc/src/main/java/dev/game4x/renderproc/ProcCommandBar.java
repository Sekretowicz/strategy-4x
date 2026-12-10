package dev.game4x.renderproc;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.List;

/**
 * Панель команд выбранного юнита для режима с собственной графикой: колонка кнопок слева, на кнопке значок и
 * короткое имя. Какие команды есть сейчас, решает {@code PrototypeGame.abilities()} (его спрашивает ядро),
 * а выполняет их тот же {@code runCommand}, что и клавиши, — панель только рисует и ловит щелчки.
 */
public final class ProcCommandBar {

    /**
     * Кнопка: бит умения в маске {@code abilities}, номер команды, значок (код эмодзи или {@code null}), подпись
     * и клавиша команды для подсказки на кнопке (например {@code "Ctrl+F"}; пустая — клавиши нет).
     */
    public record Entry(int ability, int command, String code, String label, String key) {
    }

    private static final int MARGIN = 12;
    /** Низ колонки: над строкой о клетке в левом нижнем углу. */
    private static final int BOTTOM = 56;
    private static final int W = 74;
    private static final int H = 66;
    private static final int GAP = 5;
    private static final int COLUMNS = 2;
    private static final Color BACK = new Color(0.08f, 0.10f, 0.14f, 0.9f);
    private static final Color KEY = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color BUTTON = new Color(0.22f, 0.30f, 0.40f, 1f);

    private final ProcSprites sprites;
    private final java.util.List<Entry> entries;
    private final int none;

    /**
     * @param entries кнопки в порядке показа; номера умений и команд придумывает хозяин панели
     * @param none    что вернуть, когда под курсором нет кнопки
     */
    public ProcCommandBar(ProcSprites sprites, java.util.List<Entry> entries, int none) {
        this.sprites = sprites;
        this.entries = java.util.List.copyOf(entries);
        this.none = none;
    }

    private List<Entry> visible(int abilities) {
        List<Entry> shown = new ArrayList<>();
        for (Entry entry : entries) {
            if ((abilities & entry.ability) != 0) {
                shown.add(entry);
            }
        }
        return shown;
    }

    /** Левый край кнопки с номером {@code index} в списке видимых. */
    private static int left(int index) {
        return MARGIN + index % COLUMNS * (W + GAP);
    }

    /** Нижний край кнопки: кнопки растут вверх от {@link #BOTTOM}, ряд за рядом. */
    private static int bottom(int index) {
        return BOTTOM + index / COLUMNS * (H + GAP);
    }

    /** Команда под курсором ({@code mouseY} от верхнего края окна) или {@code none}. */
    public int commandAt(int mouseX, int mouseY, int screenHeight, int abilities) {
        List<Entry> shown = visible(abilities);
        int y = screenHeight - mouseY;
        for (int i = 0; i < shown.size(); i++) {
            if (mouseX >= left(i) && mouseX < left(i) + W && y >= bottom(i) && y < bottom(i) + H) {
                return shown.get(i).command;
            }
        }
        return none;
    }

    public void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, int abilities, int hover, int pressed) {
        List<Entry> shown = visible(abilities);
        if (shown.isEmpty()) {
            return;
        }
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (int i = 0; i < shown.size(); i++) {
            boolean down = shown.get(i).command == pressed && pressed == hover;
            float light = down ? 0.7f : shown.get(i).command == hover ? 1.3f : 1f;
            shapes.setColor(0, 0, 0, 0.5f);
            shapes.rect(left(i) + 2, bottom(i) - 2, W, H);
            shapes.setColor(Math.min(1, BUTTON.r * light), Math.min(1, BUTTON.g * light), Math.min(1, BUTTON.b * light), 1f);
            shapes.rect(left(i), bottom(i), W, H);
            shapes.setColor(BACK);
            shapes.rect(left(i), bottom(i), W, 3);
        }
        shapes.end();
        batch.begin();
        for (int i = 0; i < shown.size(); i++) {
            Entry entry = shown.get(i);
            TextureRegion icon = entry.code == null ? null : sprites.emoji(entry.code);
            if (icon != null) {
                batch.draw(icon, left(i) + W / 2f - 12, bottom(i) + 22, 24, 24);
            }
            if (!entry.key.isEmpty()) {
                font.setColor(KEY);
                font.draw(batch, entry.key, left(i), bottom(i) + H - 6, W, Align.center, false);
            }
            font.setColor(Color.WHITE);
            font.draw(batch, entry.label, left(i), bottom(i) + (icon == null ? H / 2f + 8 : 17), W, Align.center, false);
        }
        batch.end();
    }
}
