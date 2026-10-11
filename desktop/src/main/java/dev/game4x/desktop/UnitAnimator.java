package dev.game4x.desktop;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import dev.game4x.assets.civ3.Civ3Flic;
import dev.game4x.assets.civ3.Civ3UnitArt;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.CombatRules;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Set;

/**
 * Показывает то, что в ядре уже случилось: ядро меняет мир мгновенно, а здесь юнит ещё бежит
 * по клеткам, бьётся и падает. Пока сцена идёт, её участников рисует этот класс, а обычная
 * отрисовка юнитов их пропускает ({@link #hides}); погибшего в снимке мира уже нет вовсе.
 *
 * <p>Бой играется, как в Civ3: юнит ближнего боя подбегает к цели, затем на каждый раунд оба
 * наносят удар и проигравший раунд теряет деление здоровья, потом проигравший бой падает,
 * а нападающий, если победил, вбегает на опустевшую клетку или возвращается на свою.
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
    /** На таком расстоянии друг от друга, в точках экрана, бьются юниты ближнего боя. */
    private static final float MELEE_DISTANCE = 38;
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
        /** Бой: клетка нападающего, защитник и его клетка. */
        int tile;
        int otherUnit;
        String otherType;
        int otherOwner;
        int otherTile;
        /** Раунды боя: бит на раунд, единица — раунд за нападающим. */
        long roundsWon;
        int rounds;
        boolean attackerWon;
        /** Нападающий подбегает к цели, а не бьёт с места. */
        boolean melee;
        /** Победив, нападающий занял клетку защитника. */
        boolean advanced;
        /** Бой кончился отступлением: никто не падает. */
        boolean nobodyDied;
        /** Здоровье до боя и полное: нападающего и защитника. */
        int hp;
        int fullHp;
        int otherHp;
        int otherFullHp;
        /** Длительности частей боя в секундах: подбег, один раунд, гибель, уход с места боя. */
        float approach;
        float round;
        float death;
        float exit;
    }

    private final Civ3UnitSprites sprites;
    private final SoundPlayer sounds;
    private final IsoProjection iso;
    private final Color[] playerColors;
    private final ArrayDeque<Scene> scenes = new ArrayDeque<>();
    private GridTopology grid;
    private float mapWidth;
    private float mapHeight;
    private Set<String> rangedUnits = Set.of();
    /** Куда смотрит юнит, по номеру юнита: направления {@link Civ3Flic}. */
    private byte[] facing = new byte[0];

    UnitAnimator(Civ3UnitSprites sprites, SoundPlayer sounds, IsoProjection iso, Color[] playerColors) {
        this.sprites = sprites;
        this.sounds = sounds;
        this.iso = iso;
        this.playerColors = playerColors;
    }

    /**
     * Новая карта: сцены и память о направлениях сбрасываются.
     *
     * @param rangedUnits id типов, которые нападают, не сходя с места
     */
    void reset(GridTopology grid, float mapWidthPixels, float mapHeightPixels, Set<String> rangedUnits) {
        this.grid = grid;
        this.mapWidth = mapWidthPixels;
        this.mapHeight = mapHeightPixels;
        this.rangedUnits = rangedUnits;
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
        type = sprites.look(type, owner);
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

    /**
     * Юнит напал на соседнюю клетку, и один из двоих погиб.
     *
     * @param rounds   ход боя по раундам, как его записало ядро
     * @param advanced нападающий победил и занял клетку защитника
     * @param hp       здоровье нападающего до боя, {@code fullHp} — полное; то же для защитника
     * @param nobodyDied бой кончился отступлением одного из двоих
     */
    void fight(int attacker, String attackerType, int attackerOwner, int attackerTile, int hp, int fullHp,
               int defender, String defenderType, int defenderOwner, int defenderTile, int defenderHp,
               int defenderFullHp, CombatRules.Rounds rounds, boolean attackerWon, boolean advanced,
               boolean nobodyDied) {
        face(attacker, direction(attackerTile, defenderTile));
        face(defender, direction(defenderTile, attackerTile));
        boolean melee = !rangedUnits.contains(attackerType);
        // Дальше типы — облики: у владельца в новой эпохе ролики могут быть другими.
        attackerType = sprites.look(attackerType, attackerOwner);
        defenderType = sprites.look(defenderType, defenderOwner);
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
        scene.hp = hp;
        scene.fullHp = fullHp;
        scene.otherUnit = defender;
        scene.otherType = defenderType;
        scene.otherOwner = defenderOwner;
        scene.otherTile = defenderTile;
        scene.otherHp = defenderHp;
        scene.otherFullHp = defenderFullHp;
        scene.rounds = rounds.count();
        for (int round = 0; round < rounds.count(); round++) {
            scene.roundsWon |= (rounds.attackerWon(round) ? 1L : 0L) << round;
        }
        scene.attackerWon = attackerWon;
        scene.advanced = advanced;
        scene.melee = melee;
        float step = stepSeconds(attackerType);
        float contact = contact(scene);
        scene.approach = scene.melee ? step * contact : 0;
        scene.round = duration(attackerType, Civ3UnitArt.ATTACK);
        scene.nobodyDied = nobodyDied;
        scene.death = nobodyDied ? 0 : duration(attackerWon ? defenderType : attackerType, Civ3UnitArt.DEATH);
        // Победитель вбегает на опустевшую клетку; рукопашный, которому её занять нельзя или который
        // отступил, — назад на свою.
        boolean alive = attackerWon || nobodyDied;
        scene.exit = !alive ? 0 : advanced ? step * (1 - contact) : scene.melee ? step * contact : 0;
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

    private float stepSeconds(String type) {
        Civ3UnitSprites.Clip run = sprites.clip(type, Civ3UnitArt.RUN);
        return run == null ? MAX_STEP_SECONDS : Math.min(MAX_STEP_SECONDS, run.duration());
    }

    private float duration(String type, String action) {
        Civ3UnitSprites.Clip clip = sprites.clip(type, action);
        return clip == null ? DEFAULT_ACTION_SECONDS : clip.duration();
    }

    private float centerX(int tile) {
        return iso.worldX(grid.x(tile), grid.y(tile));
    }

    private float centerY(int tile) {
        return iso.worldY(grid.x(tile), grid.y(tile));
    }

    /** Сдвиг по X от клетки к соседней коротким путём: на замкнутой карте сосед бывает «через край». */
    private float deltaX(int from, int to) {
        float delta = centerX(to) - centerX(from);
        return Math.abs(delta) > mapWidth / 2 ? delta - Math.signum(delta) * mapWidth : delta;
    }

    private float deltaY(int from, int to) {
        float delta = centerY(to) - centerY(from);
        return Math.abs(delta) > mapHeight / 2 ? delta - Math.signum(delta) * mapHeight : delta;
    }

    /** Какую долю пути до защитника пробегает рукопашный, чтобы встать к нему вплотную; стрелок — ноль. */
    private float contact(Scene scene) {
        if (!scene.melee) {
            return 0;
        }
        float distance = (float) Math.hypot(deltaX(scene.tile, scene.otherTile), deltaY(scene.tile, scene.otherTile));
        return Math.max(0, 1 - MELEE_DISTANCE / distance);
    }

    /** Сколько раундов боя уже сыграно целиком к этому моменту сцены. */
    private static int roundsDone(Scene scene) {
        float sinceApproach = scene.time - scene.approach;
        return sinceApproach <= 0 ? 0 : Math.min(scene.rounds, (int) (sinceApproach / scene.round));
    }

    /** Двигает время текущей сцены, запускает её звуки и снимает сцену, когда она доиграна. */
    void update(float dt) {
        while (dt > 0 && !scenes.isEmpty()) {
            Scene scene = scenes.peek();
            float length;
            int phase;
            if (scene.kind == MOVE) {
                float step = stepSeconds(scene.type);
                length = step * (scene.tiles.length - 1);
                phase = (int) (scene.time / step);
                if (phase != scene.soundedPhase && phase < scene.tiles.length - 1) {
                    sounds.play(sprites.sound(scene.type, Civ3UnitArt.RUN));
                }
            } else {
                // Фазы боя по порядку: 0 — подбег, 1..rounds — раунды, затем гибель, затем уход.
                float fightEnd = scene.approach + scene.rounds * scene.round;
                length = fightEnd + scene.death + scene.exit;
                phase = scene.time < scene.approach ? 0
                        : scene.time < fightEnd ? 1 + roundsDone(scene)
                        : scene.time < fightEnd + scene.death ? scene.rounds + 1 : scene.rounds + 2;
                if (phase != scene.soundedPhase) {
                    String loser = scene.attackerWon ? scene.otherType : scene.type;
                    String winner = scene.attackerWon ? scene.type : scene.otherType;
                    if (phase == 0 && scene.approach > 0 || phase == scene.rounds + 2 && scene.exit > 0) {
                        sounds.play(sprites.sound(scene.type, Civ3UnitArt.RUN));
                    } else if (phase >= 1 && phase <= scene.rounds) {
                        sounds.play(sprites.sound(scene.type, Civ3UnitArt.ATTACK));
                    } else if (phase == scene.rounds + 1 && !scene.nobodyDied) {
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

    /** Где сейчас нападающий: доля пути от своей клетки к клетке защитника. */
    private float attackerProgress(Scene scene) {
        float contact = contact(scene);
        float fightEnd = scene.approach + scene.rounds * scene.round;
        if (scene.time < scene.approach) {
            return contact * scene.time / scene.approach;
        }
        if (scene.time < fightEnd + scene.death || scene.exit <= 0) {
            return contact;
        }
        float t = Math.min(1, (scene.time - fightEnd - scene.death) / scene.exit);
        return scene.advanced ? contact + (1 - contact) * t : contact * (1 - t);
    }

    /**
     * Полоски здоровья бьющихся: убывают раунд за раундом. Вызывать между
     * {@code shapes.begin(Filled)} и {@code end()}.
     */
    void drawBars(ShapeRenderer shapes, float dx, float dy) {
        Scene scene = scenes.peek();
        if (scene == null || scene.kind != FIGHT) {
            return;
        }
        int done = roundsDone(scene);
        int won = Long.bitCount(scene.roundsWon & (done >= 64 ? -1L : (1L << done) - 1));
        int attackerHp = scene.hp - (done - won);
        int defenderHp = scene.otherHp - won;
        float progress = attackerProgress(scene);
        float ax = centerX(scene.tile) + deltaX(scene.tile, scene.otherTile) * progress + dx;
        float ay = centerY(scene.tile) + deltaY(scene.tile, scene.otherTile) * progress + dy;
        if (attackerHp > 0) {
            Civ3UnitRenderer.drawHealth(shapes, ax, ay, attackerHp, scene.fullHp);
        }
        if (defenderHp > 0) {
            Civ3UnitRenderer.drawHealth(shapes, centerX(scene.tile) + deltaX(scene.tile, scene.otherTile) + dx,
                    centerY(scene.tile) + deltaY(scene.tile, scene.otherTile) + dy, defenderHp, scene.otherFullHp);
        }
    }

    /** Участники текущей сцены; вызывать между {@code batch.begin()} и {@code end()}. */
    void draw(SpriteBatch batch, float dx, float dy) {
        Scene scene = scenes.peek();
        if (scene == null) {
            return;
        }
        Color owner = playerColors[scene.owner % playerColors.length];
        if (scene.kind == MOVE) {
            float step = stepSeconds(scene.type);
            int index = Math.min(scene.tiles.length - 2, (int) (scene.time / step));
            float t = Math.min(1, scene.time / step - index);
            int from = scene.tiles[index];
            int to = scene.tiles[index + 1];
            sprites.draw(batch, runClip(scene.type), direction(from, to), scene.time, true,
                    centerX(from) + deltaX(from, to) * t + dx, centerY(from) + deltaY(from, to) * t + dy, owner, 1);
            return;
        }
        Color otherOwner = playerColors[scene.otherOwner % playerColors.length];
        int toDefender = direction(scene.tile, scene.otherTile);
        int toAttacker = direction(scene.otherTile, scene.tile);
        float fightEnd = scene.approach + scene.rounds * scene.round;
        float progress = attackerProgress(scene);
        float bx = centerX(scene.tile) + deltaX(scene.tile, scene.otherTile);
        float by = centerY(scene.tile) + deltaY(scene.tile, scene.otherTile);
        float ax = centerX(scene.tile) + (bx - centerX(scene.tile)) * progress;
        float ay = centerY(scene.tile) + (by - centerY(scene.tile)) * progress;
        // Тот, кто на экране дальше (выше), рисуется первым, чтобы ближний его перекрывал.
        boolean attackerFirst = ay >= by;
        for (int pass = 0; pass < 2; pass++) {
            boolean attacker = pass == 0 == attackerFirst;
            String type = attacker ? scene.type : scene.otherType;
            boolean wins = attacker == scene.attackerWon;
            int direction = attacker ? toDefender : toAttacker;
            Civ3UnitSprites.Clip clip;
            float seconds = 0;
            boolean loop = false;
            if (scene.time < scene.approach) {
                clip = attacker ? runClip(type) : sprites.clip(type, Civ3UnitArt.DEFAULT);
                seconds = attacker ? scene.time : 0;
                loop = true;
            } else if (scene.time < fightEnd) {
                // Каждый раунд удар играется заново.
                clip = sprites.clip(type, Civ3UnitArt.ATTACK);
                seconds = (scene.time - scene.approach) % scene.round;
            } else if (scene.time < fightEnd + scene.death) {
                clip = sprites.clip(type, wins ? Civ3UnitArt.VICTORY : Civ3UnitArt.DEATH);
                seconds = scene.time - fightEnd;
            } else if (!wins && !scene.nobodyDied) {
                // Победитель уходит с места боя, павший остаётся лежать — последним кадром гибели.
                clip = sprites.clip(type, Civ3UnitArt.DEATH);
                seconds = scene.death;
            } else {
                clip = attacker ? runClip(type) : sprites.clip(type, Civ3UnitArt.DEFAULT);
                seconds = attacker ? scene.time : 0;
                loop = true;
                // Возвращаясь на свою клетку, бежит лицом к ней.
                direction = attacker && !scene.advanced ? toAttacker : direction;
            }
            if (clip == null) {
                // Нечем нападать или нечему радоваться — юнит просто стоит.
                clip = sprites.clip(type, Civ3UnitArt.DEFAULT);
                seconds = 0;
            }
            sprites.draw(batch, clip, direction, seconds, loop, (attacker ? ax : bx) + dx, (attacker ? ay : by) + dy,
                    attacker ? owner : otherOwner, 1);
        }
    }

    private Civ3UnitSprites.Clip runClip(String type) {
        Civ3UnitSprites.Clip run = sprites.clip(type, Civ3UnitArt.RUN);
        return run == null ? sprites.clip(type, Civ3UnitArt.DEFAULT) : run;
    }
}
