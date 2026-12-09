package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3UnitArt;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Звуки из установки Civ3: звуки действий юнитов (с задержками, как велит их сценарий) и звуки
 * интерфейса из каталога {@code Sounds}. Файл читается при первом проигрывании и остаётся в памяти.
 * Чего нет или что не читается — молча пропускается: игра без звука остаётся игрой.
 */
public final class SoundPlayer implements Disposable {

    /** Звуки интерфейса: имена файлов в каталоге {@code Sounds} установки. */
    public static final String CLICK = "Button1.wav";
    public static final String CANCEL = "ButtonCancelX .wav";
    public static final String SELECT = "Select.wav";
    public static final String END_TURN = "EnterTurn.wav";
    public static final String CITY = "City View.wav";
    public static final String CHOOSE = "WhatToBuild.wav";
    public static final String ERROR = "Buzzer.wav";

    private final Optional<Path> root;
    private final boolean muted;
    /** По пути файла; значение {@code null} — файл не удалось прочитать. */
    private final Map<Path, Sound> sounds = new HashMap<>();
    /** Звуки, которым ещё не пришло время: путь и сколько секунд осталось ждать. */
    private final List<Path> waitingFiles = new ArrayList<>();
    private final List<Float> waitingTimes = new ArrayList<>();

    /** @param muted не издавать ни звука: для запусков ради кадра и по {@code -Ds4x.sound=off} */
    public SoundPlayer(Optional<Civ3Install> civ3, boolean muted) {
        this.root = civ3.map(Civ3Install::root);
        this.muted = muted;
    }

    /** Звук интерфейса по имени файла, см. константы класса. */
    public void ui(String name) {
        root.ifPresent(path -> {
            for (String expansion : new String[] {"Conquests", "civ3PTW", ""}) {
                Path file = path.resolve(expansion).resolve("Sounds").resolve(name);
                if (Files.isRegularFile(file)) {
                    play(file);
                    return;
                }
            }
        });
    }

    /** Звуки действия юнита: каждый прозвучит через свою задержку. */
    public void play(List<Civ3UnitArt.Cue> cues) {
        for (Civ3UnitArt.Cue cue : cues) {
            if (cue.delaySeconds() <= 0) {
                play(cue.file());
            } else if (!muted) {
                waitingFiles.add(cue.file());
                waitingTimes.add(cue.delaySeconds());
            }
        }
    }

    /** Двигает время: звуки, чья задержка вышла, звучат. */
    public void update(float dt) {
        for (int i = waitingFiles.size() - 1; i >= 0; i--) {
            float left = waitingTimes.get(i) - dt;
            if (left <= 0) {
                play(waitingFiles.remove(i));
                waitingTimes.remove(i);
            } else {
                waitingTimes.set(i, left);
            }
        }
    }

    private void play(Path file) {
        if (muted) {
            return;
        }
        if (!sounds.containsKey(file)) {
            Sound sound = null;
            try {
                sound = Gdx.audio.newSound(Gdx.files.absolute(file.toString()));
            } catch (RuntimeException e) {
                Gdx.app.error("sound", "Cannot load " + file + ": " + e.getMessage());
            }
            sounds.put(file, sound);
        }
        Sound sound = sounds.get(file);
        if (sound != null) {
            sound.play();
        }
    }

    @Override
    public void dispose() {
        for (Sound sound : sounds.values()) {
            if (sound != null) {
                sound.dispose();
            }
        }
    }
}
