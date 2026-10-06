package dev.game4x.desktop;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import dev.game4x.assets.civ3.Civ3Flic;
import dev.game4x.assets.civ3.Civ3UnitArt;
import dev.game4x.core.grid.GridTopology;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Показывает то, что в ядре уже случилось: ядро меняет мир мгновенно, а здесь юнит ещё бежит
 * по клеткам, бьётся и падает. Пока сцена идёт, её участников рисует этот класс, а обычная
 * отрисовка юнитов их пропускает ({@link #hides}); погибшего в снимке мира уже нет вовсе.
 *
 * <p>Сцены играются по очереди. Заодно класс помнит, куда смотрит каждый юнит: это знание только
 * о картинке, в ядре его нет.
 */
final class UnitAnimator {

    private static final int MOVE = 0;
    private static final int FIGHT = 1;
    /** Дольше этого шаг на клетку не длится, каким бы длинным ни был ролик бега. */
    private static final float MAX_STEP_SECONDS = 0.45f;
    private static final float DEFAULT_ACTION_SECONDS = 0.6f;
    private static final byte DEFAULT_FACING = Civ3Flic.SOUTH_EAST;

    /** Одна сцена; поля без дела у сцены другого рода пустуют. */
    private static final class Scene {
        int kind;
        float time;
        /** Номер шага пути или фазы боя, для которой уже запущен звук; -1 — ещё ни для какой. */
        int soundedPhase = -1;
        /** Тот, кто идёт или нападает. */
        int unit;
        String type;
        int owner;
        /** Путь: клетки от старта до финиша. */
        int[] tiles;
        /** Бой: клетка нападающего, защитник и его клетка, исход. */
        int tile;
        int otherUnit;
        String otherType;
        int otherOwner;
        int otherTile;
        boolean attackerWon;
    }

    private final Civ3UnitSprites sprites;
    private final SoundPlayer sounds;
    private final IsoProjection iso;
    private final Color[] playerColors;
    private final ArrayDeque<Scene> scenes = new ArrayDeque<>();
    private GridTopology grid;
    private float mapWidth;
    private float mapHeight;
    /** Куда смотрит юнит, по номеру юнита: направления {@link Civ3Flic}. */
    private byte[] facing = new byte[0];

    UnitAnimator(Civ3UnitSprites sprites, SoundPlayer sounds, IsoProjection iso, Color[] playerColors) {
        this.sprites = sprites;
        this.sounds = sounds;
        this.iso = iso;
        this.playerColors = playerColors;
    }

    /** Новая карта: сцены и память о направлениях сбрасываются. */
    void reset(GridTopology grid, float mapWidthPixels, float mapHeightPixels) {
        this.grid = grid;
        this.mapWidth = mapWidthPixels;
        this.mapHeight = mapHeightPixels;
        scenes.clear();
        facing = new byte[0];
    }

    /** Идёт ли сейчас хоть одна сцена: пока идёт, игрок новых приказов не отдаёт. */
    boolean busy() {
        return !scenes.isEmpty();
    }

    /** Рисует ли юнита сейчас этот класс вместо обычной отрисовки. */
    boolean hides(int unit) {
        for (Scene scene : scenes) {
            if (scene.unit == unit || scene.kind == FIGHT && scene.otherUnit == unit) {
                return true;
            }
        }
        return false;
    }

    /** Куда смотрит юнит. */
    int facing(int unit) {
        return unit >= 0 && unit < facing.length ? facing[unit] : DEFAULT_FACING;
    }

    private void face(int unit, int direction) {
        if (unit < 0) {
            return;
        }
        if (unit >= facing.length) {
            int old = facing.length;
            facing = Arrays.copyOf(facing, Math.max(unit + 1, old * 2));
            Arrays.fill(facing, old, facing.length, DEFAULT_FACING);
        }
        facing[unit] = (byte) direction;
    }

    /** Новый юнит на месте погибшего не должен унаследовать его взгляд. */
    void forget(int unit) {
        face(unit, DEFAULT_FACING);
    }

    /**
     * Юнит прошёл по клеткам; у типа без роликов сцены не будет.
     *
     * @param tiles клетки пути от той, где он стоял, до той, где оказался
     */
    void move(int unit, String type, int owner, int[] tiles) {
        if (tiles.length < 2) {
            return;
        }
        face(unit, direction(tiles[tiles.length - 2], tiles[tiles.length - 1]));
        if (sprites.clip(type, Civ3UnitArt.DEFAULT) == null) {
            return;
        }
        Scene scene = new Scene();
        scene.kind = MOVE;
        scene.unit = unit;
        scene.type = type;
        scene.owner = owner;
        scene.tiles = tiles;
        scenes.add(scene);
    }

    /** Юнит напал на соседнюю клетку, и один из двоих погиб. */
    void fight(int attacker, String attackerType, int attackerOwner, int attackerTile,
               int defender, String defenderType, int defenderOwner, int defenderTile, boolean attackerWon) {
        face(attacker, direction(attackerTile, defenderTile));
        face(defender, direction(defenderTile, attackerTile));
        if (sprites.clip(attackerType, Civ3UnitArt.DEFAULT) == null
                || sprites.clip(defenderType, Civ3UnitArt.DEFAULT) == null) {
            return;
        }
        Scene scene = new Scene();
        scene.kind = FIGHT;
        scene.unit = attacker;
        scene.type = attackerType;
        scene.owner = attackerOwner;
        scene.tile = attackerTile;
        scene.otherUnit = defender;
        scene.otherType = defenderType;
        scene.otherOwner = defenderOwner;
        scene.otherTile = defenderTile;
        scene.attackerWon = attackerWon;
        scenes.add(scene);
    }

    /** Направление взгляда при шаге с клетки на соседнюю. Карта может заворачиваться: сосед «через край» — тоже сосед. */
    private int direction(int from, int to) {
        int dx = grid.x(to) - grid.x(from);
        int dy = grid.y(to) - grid.y(from);
        dx = dx > 2 ? -1 : dx < -2 ? 1 : dx;
        dy = dy > 2 ? -1 : dy < -2 ? 1 : dy;
        if (dy == 0) {
            return dx >= 0 ? Civ3Flic.EAST : Civ3Flic.WEST;
        }
        if (dx == 0) {
            return dy > 0 ? Civ3Flic.SOUTH : Civ3Flic.NORTH;
        }
        return dx > 0 ? (dy > 0 ? Civ3Flic.SOUTH_EAST : Civ3Flic.NORTH_EAST)
                : (dy > 0 ? Civ3Flic.SOUTH_WEST : Civ3Flic.NORTH_WEST);
    }

    private float stepSeconds(Scene scene) {
        Civ3UnitSprites.Clip run = sprites.clip(scene.type, Civ3UnitArt.RUN);
        return run == null ? MAX_STEP_SECONDS : Math.min(MAX_STEP_SECONDS, run.duration());
    }

    private float duration(String type, String action) {
        Civ3UnitSprites.Clip clip = sprites.clip(type, action);
        return clip == null ? DEFAULT_ACTION_SECONDS : clip.duration();
    }

    /** Двигает время текущей сцены, запускает её звуки и снимает сцену, когда она доиграна. */
    void update(float dt) {
        while (dt > 0 && !scenes.isEmpty()) {
            Scene scene = scenes.peek();
            float length;
            int phase;
            if (scene.kind == MOVE) {
                float step = stepSeconds(scene);
                length = step * (scene.tiles.length - 1);
                phase = (int) (scene.time / step);
                if (phase != scene.soundedPhase && phase < scene.tiles.length - 1) {
                    sounds.play(sprites.sound(scene.type, Civ3UnitArt.RUN));
                }
            } else {
                float attack = duration(scene.type, Civ3UnitArt.ATTACK);
                String loser = scene.attackerWon ? scene.otherType : scene.type;
                String winner = scene.attackerWon ? scene.type : scene.otherType;
                length = attack + duration(loser, Civ3UnitArt.DEATH);
                phase = scene.time < attack ? 0 : 1;
                if (phase != scene.soundedPhase) {
                    if (phase == 0) {
                        sounds.play(sprites.sound(scene.type, Civ3UnitArt.ATTACK));
                    } else {
                        sounds.play(sprites.sound(loser, Civ3UnitArt.DEATH));
                        sounds.play(sprites.sound(winner, Civ3UnitArt.VICTORY));
                    }
                }
            }
            scene.soundedPhase = phase;
            float left = length - scene.time;
            if (dt < left) {
                scene.time += dt;
                return;
            }
            dt -= left;
            scenes.poll();
        }
    }

    private float centerX(int tile) {
        return iso.worldX(grid.x(tile), grid.y(tile));
    }

    private float centerY(int tile) {
        return iso.worldY(grid.x(tile), grid.y(tile));
    }

    /** Участники текущей сцены; вызывать между {@code batch.begin()} и {@code end()}. */
    void draw(SpriteBatch batch, float dx, float dy) {
        Scene scene = scenes.peek();
        if (scene == null) {
            return;
        }
        Color owner = playerColors[scene.owner % playerColors.length];
        if (scene.kind == MOVE) {
            float step = stepSeconds(scene);
            int index = Math.min(scene.tiles.length - 2, (int) (scene.time / step));
            float t = Math.min(1, scene.time / step - index);
            int from = scene.tiles[index];
            int to = scene.tiles[index + 1];
            float ax = centerX(from);
            float ay = centerY(from);
            float bx = centerX(to);
            float by = centerY(to);
            // Шаг через край замкнутой карты: идти коротким путём, а не через весь мир.
            if (Math.abs(bx - ax) > mapWidth / 2) {
                bx -= Math.signum(bx - ax) * mapWidth;
            }
            if (Math.abs(by - ay) > mapHeight / 2) {
                by -= Math.signum(by - ay) * mapHeight;
            }
            Civ3UnitSprites.Clip clip = sprites.clip(scene.type, Civ3UnitArt.RUN);
            if (clip == null) {
                clip = sprites.clip(scene.type, Civ3UnitArt.DEFAULT);
            }
            sprites.draw(batch, clip, direction(from, to), scene.time, true, ax + (bx - ax) * t + dx,
                    ay + (by - ay) * t + dy, owner, 1);
            return;
        }
        Color otherOwner = playerColors[scene.otherOwner % playerColors.length];
        int toDefender = direction(scene.tile, scene.otherTile);
        int toAttacker = direction(scene.otherTile, scene.tile);
        float attack = duration(scene.type, Civ3UnitArt.ATTACK);
        // Тот, кто на экране дальше (выше), рисуется первым, чтобы ближний его перекрывал.
        boolean attackerFirst = centerY(scene.tile) >= centerY(scene.otherTile);
        for (int pass = 0; pass < 2; pass++) {
            boolean attacker = pass == 0 == attackerFirst;
            String type = attacker ? scene.type : scene.otherType;
            int tile = attacker ? scene.tile : scene.otherTile;
            boolean wins = attacker == scene.attackerWon;
            String action;
            float seconds;
            if (scene.time < attack) {
                action = Civ3UnitArt.ATTACK;
                seconds = scene.time;
            } else {
                action = wins ? Civ3UnitArt.VICTORY : Civ3UnitArt.DEATH;
                seconds = scene.time - attack;
            }
            Civ3UnitSprites.Clip clip = sprites.clip(type, action);
            if (clip == null) {
                // Нечем нападать или нечему радоваться — юнит просто стоит.
                clip = sprites.clip(type, Civ3UnitArt.DEFAULT);
                seconds = 0;
            }
            sprites.draw(batch, clip, attacker ? toDefender : toAttacker, seconds, false,
                    centerX(tile) + dx, centerY(tile) + dy, attacker ? owner : otherOwner, 1);
        }
    }
}
