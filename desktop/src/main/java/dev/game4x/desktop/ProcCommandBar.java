package dev.game4x.desktop;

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
final class ProcCommandBar {

    private record Entry(int ability, int command, String code, String label) {
    }

    private static final Entry[] ENTRIES = {
            new Entry(Civ3Hud.CAN_FOUND_CITY, Civ3Hud.COMMAND_FOUND_CITY, "1f3e0", "Found city"),
            new Entry(Civ3Hud.CAN_COLONY, Civ3Hud.COMMAND_COLONY, "26fa", "Colony"),
            new Entry(Civ3Hud.CAN_JOIN_CITY, Civ3Hud.COMMAND_JOIN_CITY, "1f3db", "Join city"),
            new Entry(Civ3Hud.CAN_ROAD, Civ3Hud.COMMAND_ROAD, "1f9f1", "Road"),
            new Entry(Civ3Hud.CAN_RAILROAD, Civ3Hud.COMMAND_RAILROAD, "2699", "Railroad"),
            new Entry(Civ3Hud.CAN_MINE, Civ3Hud.COMMAND_MINE, "26cf", "Mine"),
            new Entry(Civ3Hud.CAN_IRRIGATE, Civ3Hud.COMMAND_IRRIGATE, "1f4a7", "Irrigate"),
            new Entry(Civ3Hud.CAN_CLEAR_FOREST, Civ3Hud.COMMAND_CLEAR_FOREST, "1f332", "Clear"),
            new Entry(Civ3Hud.CAN_CLEAR_WETLANDS, Civ3Hud.COMMAND_CLEAR_WETLANDS, "1f4a7", "Drain"),
            new Entry(Civ3Hud.CAN_FORTRESS, Civ3Hud.COMMAND_FORTRESS, "1f3f0", "Fortress"),
            new Entry(Civ3Hud.CAN_AIRFIELD, Civ3Hud.COMMAND_AIRFIELD, "2708", "Airfield"),
            new Entry(Civ3Hud.CAN_GOTO, Civ3Hud.COMMAND_GOTO, "1f9ed", "Go to"),
            new Entry(Civ3Hud.CAN_FORTIFY, Civ3Hud.COMMAND_FORTIFY, "1f6e1", "Fortify"),
            new Entry(Civ3Hud.CAN_SENTRY, Civ3Hud.COMMAND_SENTRY, "1f6a9", "Sentry"),
            new Entry(Civ3Hud.CAN_SKIP, Civ3Hud.COMMAND_SKIP, "270b", "Hold"),
            new Entry(Civ3Hud.CAN_WAIT, Civ3Hud.COMMAND_WAIT, "23f3", "Wait"),
            new Entry(Civ3Hud.CAN_BOMBARD, Civ3Hud.COMMAND_BOMBARD, "1f4a3", "Bombard"),
            new Entry(Civ3Hud.CAN_BOMBING, Civ3Hud.COMMAND_BOMBING, "1f4a5", "Bomb"),
            new Entry(Civ3Hud.CAN_INTERCEPT, Civ3Hud.COMMAND_INTERCEPT, "2708", "Intercept"),
            new Entry(Civ3Hud.CAN_REBASE, Civ3Hud.COMMAND_REBASE, "2708", "Rebase"),
            new Entry(Civ3Hud.CAN_UPGRADE, Civ3Hud.COMMAND_UPGRADE, "2b50", "Upgrade"),
            new Entry(Civ3Hud.CAN_PILLAGE, Civ3Hud.COMMAND_PILLAGE, "1f525", "Pillage"),
            new Entry(Civ3Hud.CAN_DISBAND, Civ3Hud.COMMAND_DISBAND, "1f480", "Disband"),
    };

    private static final int MARGIN = 12;
    /** Низ колонки: над строкой о клетке в левом нижнем углу. */
    private static final int BOTTOM = 56;
    private static final int W = 74;
    private static final int H = 50;
    private static final int GAP = 5;
    private static final int COLUMNS = 2;
    private static final Color BACK = new Color(0.08f, 0.10f, 0.14f, 0.9f);
    private static final Color BUTTON = new Color(0.22f, 0.30f, 0.40f, 1f);

    private final ProcSprites sprites;

    ProcCommandBar(ProcSprites sprites) {
        this.sprites = sprites;
    }

    private static List<Entry> visible(int abilities) {
        List<Entry> shown = new ArrayList<>();
        for (Entry entry : ENTRIES) {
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

    /** Команда под курсором ({@code mouseY} от верхнего края окна) или {@link Civ3Hud#NO_COMMAND}. */
    int commandAt(int mouseX, int mouseY, int screenHeight, int abilities) {
        List<Entry> shown = visible(abilities);
        int y = screenHeight - mouseY;
        for (int i = 0; i < shown.size(); i++) {
            if (mouseX >= left(i) && mouseX < left(i) + W && y >= bottom(i) && y < bottom(i) + H) {
                return shown.get(i).command;
            }
        }
        return Civ3Hud.NO_COMMAND;
    }

    void draw(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, int abilities, int hover, int pressed) {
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
                batch.draw(icon, left(i) + W / 2f - 12, bottom(i) + H - 30, 24, 24);
            }
            font.setColor(Color.WHITE);
            font.draw(batch, entry.label, left(i), bottom(i) + (icon == null ? H / 2f + 8 : 17), W, Align.center, false);
        }
        batch.end();
    }
}
