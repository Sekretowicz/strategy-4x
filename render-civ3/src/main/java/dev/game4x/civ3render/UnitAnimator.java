package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import dev.game4x.assets.civ3.Civ3Flic;
import dev.game4x.assets.civ3.Civ3UnitArt;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.CombatRules;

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
 * <p>Сцены играются по очереди; перемещения, между которыми ничего другого не случилось, — разом, одной
 * сценой ({@link #step}). Пока очередь не пуста, клиент держит прежний снимок мира (изменения видны, когда
 * всё доиграно), поэтому класс помнит, что стало с участниками уже сыгранных сцен: кто куда пришёл
 * (рисуется стоящим там) и кого больше нет ({@link #hides}). Сцена, начатая не игроком и не задевающая
 * его ({@link #background}), играется, только если её место сейчас на экране, — иначе проходит мгновенно.
 *
 * <p>Заодно класс помнит, куда смотрит каждый юнит: это знание только о картинке, в ядре его нет.
 */
public final class UnitAnimator {

    private static final int MOVE = 0;
    private static final int FIGHT = 1;
    /** Вылет самолёта: туда, дело над целью (бомбы, бой с перехватчиком, гибель от ПВО), обратно. */
    private static final int SORTIE = 2;
    /** Обстрел: стрелок бьёт с места по далёкой клетке. */
    private static final int BOMBARD = 3;
    /** Действие на месте: юнит играет ролик (укрепиться, основать город) и остаётся стоять или исчезает. */
    private static final int ACTION = 4;
    /** Дольше этого путь юнита в общей сцене перемещений не длится: длинный путь идёт быстрее. */
    private static final float MAX_PATH_SECONDS = 1.2f;
    /** Что стало с юнитом в уже сыгранных сценах: ничего, стоит на другой клетке, его не видно. */
    private static final byte PLACED = 1;
    private static final byte GONE = 2;

    /** Что сейчас видно на экране: по этому решается, играть ли сцену, которая игрока не задевает. */
    public interface Screen {
        boolean shows(int tile);
    }

    /** Один идущий в сцене перемещений. */
    private static final class Mover {
         int unit;
         String type;
         int owner;
        int[] tiles = new int[4];
         int count;
        /** Секунд на шаг и виден ли путь на экране: считаются, когда сцена начинается. */
         float step;
         boolean shown;
        /** Груз корабля: едет с ним, сам не рисуется. */
         boolean silent;
    }
    /** Скорость самолёта на экране, точек в секунду. */
    private static final float FLIGHT_SPEED = 250;
    /** За сколько точек экрана до цели самолёт вылета появляется и на сколько улетает за неё: по две с половиной клетки. */
    private static final float LEAD = 320;
    private static final float TRAIL = 320;
    /**
     * Больше этого за кадр сцена не проматывается: кадр после хода ИИ приходит с опозданием в секунды, и без
     * предела сцена, начатая в нём, проскакивала свой подлёт целиком.
     */
    private static final float MAX_FRAME_SECONDS = 0.05f;
    /** На таком расстоянии друг от друга, в точках экрана, держатся самолёты в воздушном бою. */
    private static final float DOGFIGHT_DISTANCE = 56;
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
        /** Перемещения: все, кто идёт в этой сцене разом. */
        final java.util.ArrayList<Mover> movers = new java.util.ArrayList<>();
        /** Перемещения: сцену ещё можно пополнять ({@link #step}). */
         boolean open;
        /** Сцену начал игрок или она его задевает: играется, даже если её место не на экране. */
        boolean always = true;
         boolean started;
        /** Сцена играется (а не проходит мгновенно) и сколько длится. */
         boolean shown;
         float length;
        /** Бой: где после него стоят нападающий и защитник; -1 — погиб. Обстрел: -1 — стрелок израсходован. */
        int endTile = -1;
        int otherEndTile = -1;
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
        /** Вылет: откуда прилетел перехватчик, сколько длится удар по цели, что сорвало вылет, сбит ли самолёт. */
         int otherHome;
         float strike;
         int stopped;
         boolean shotDown;
        /** Действие на месте: название ролика, {@link Civ3UnitArt#FORTIFY} и прочие. */
         String action;
        /** Вылет: сколько точек экрана самолёт летит до цели и за неё. */
         float lead;
         float trail;
        /** Клетка, которую показать, когда сцена начнётся (-1 — не надо), и дело после сцены. */
        int focus = -1;
         Runnable onEnd;
    }

    private final Civ3UnitSprites sprites;
    private final SoundPlayer sounds;
    private final IsoProjection iso;
    private final Color[] playerColors;
    private final ArrayDeque<Scene> scenes = new ArrayDeque<>();
    private int pendingFocus = -1;
    private Screen screen = tile -> true;
    /** Сцены проматываются без звука ({@link #skip}). */
    private boolean quiet;
    /** По номеру юнита: занят в идущей сцене; что с ним стало в сыгранных ({@link #PLACED}, {@link #GONE}). */
    private boolean[] acting = new boolean[0];
    private byte[] placement = new byte[0];
    private int[] placedTile = new int[0];
    private int[] placedOwner = new int[0];
    private String[] placedType = new String[0];
    private boolean anyPlaced;
    private GridTopology grid;
    private float mapWidth;
    private float mapHeight;
    private Set<String> rangedUnits = Set.of();
    /** Куда смотрит юнит, по номеру юнита: направления {@link Civ3Flic}. */
    private byte[] facing = new byte[0];

    public UnitAnimator(Civ3UnitSprites sprites, SoundPlayer sounds, IsoProjection iso, Color[] playerColors) {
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
    public void reset(GridTopology grid, float mapWidthPixels, float mapHeightPixels, Set<String> rangedUnits) {
        this.grid = grid;
        this.mapWidth = mapWidthPixels;
        this.mapHeight = mapHeightPixels;
        this.rangedUnits = rangedUnits;
        scenes.clear();
        facing = new byte[0];
        forgetPlacements();
        Arrays.fill(acting, false);
    }

    public void setScreen(Screen screen) {
        this.screen = screen;
    }

    private void room(int unit) {
        if (unit >= placement.length) {
            int size = Math.max(unit + 1, placement.length * 2);
            acting = Arrays.copyOf(acting, size);
            placement = Arrays.copyOf(placement, size);
            placedTile = Arrays.copyOf(placedTile, size);
            placedOwner = Arrays.copyOf(placedOwner, size);
            placedType = Arrays.copyOf(placedType, size);
        }
    }

    private void act(int unit, boolean on) {
        if (unit >= 0) {
            room(unit);
            acting[unit] = on;
        }
    }

    /** После сцены юнит стоит на клетке ({@code tile} -1 — его больше не видно). */
    private void place(int unit, String type, int owner, int tile) {
        if (unit < 0) {
            return;
        }
        room(unit);
        placement[unit] = tile < 0 ? GONE : PLACED;
        placedTile[unit] = tile;
        placedType[unit] = type;
        placedOwner[unit] = owner;
        anyPlaced = true;
    }

    private void forgetPlacements() {
        if (anyPlaced) {
            Arrays.fill(placement, (byte) 0);
            anyPlaced = false;
        }
    }

    /** Идёт ли сейчас хоть одна сцена: пока идёт, игрок новых приказов не отдаёт. */
    public boolean busy() {
        return !scenes.isEmpty();
    }

    /** Рисует ли юнита сейчас этот класс вместо обычной отрисовки. */
    public boolean hides(int unit) {
        // До своей сцены юнит стоит, где стоял: снимок мира у клиента прежний, пока сцены не доиграны.
        return unit >= 0 && unit < placement.length && (acting[unit] || placement[unit] != 0);
    }

    /**
     * С этой клетки обычная отрисовка юнитов сейчас не рисует никого: на ней бьётся один юнит из стопки, и
     * виден должен быть только он. Это клетка защитника, клетка того, кто бьёт с места (стрелок, обстрел), и
     * клетка того, кто играет действие на месте (укрепиться, основать город).
     */
    public boolean clears(int tile) {
        Scene scene = scenes.peek();
        if (scene == null || !scene.started || !scene.shown) {
            return false;
        }
        return scene.kind == FIGHT && (tile == scene.otherTile || !scene.melee && tile == scene.tile)
                || (scene.kind == BOMBARD || scene.kind == ACTION) && tile == scene.tile;
    }

    /** Куда смотрит юнит. */
    public int facing(int unit) {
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
    public void forget(int unit) {
        face(unit, DEFAULT_FACING);
    }

    /**
     * Юнит прошёл по клеткам; у типа без роликов сцены не будет.
     *
     * @param tiles клетки пути от той, где он стоял, до той, где оказался
     */
    public void move(int unit, String type, int owner, int[] tiles) {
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
        Mover mover = new Mover();
        mover.unit = unit;
        mover.type = type;
        mover.owner = owner;
        mover.tiles = tiles;
        mover.count = tiles.length;
        scene.movers.add(mover);
        scenes.add(scene);
    }

    /**
     * Юнит переставлен не игроком (ход ИИ, приказ «идти» в конце хода). Шаги, между которыми не было боя,
     * копятся в одну сцену и играются разом.
     *
     * @param walk    клетки соседние: юнит идёт; иначе он просто окажется на новой клетке после сцены
     * @param passive юнита везут: он скрыт, пока клиент не возьмёт новый снимок мира
     */
    public void step(int unit, String type, int owner, int from, int to, boolean walk, boolean passive) {
        type = sprites.look(type, owner);
        if (sprites.clip(type, Civ3UnitArt.DEFAULT) == null) {
            return;
        }
        Scene scene = scenes.peekLast();
        Mover mover = null;
        if (scene != null && scene.kind == MOVE && scene.open && !scene.started) {
            for (int i = scene.movers.size() - 1; i >= 0 && mover == null; i--) {
                mover = scene.movers.get(i).unit == unit ? scene.movers.get(i) : null;
            }
            if (mover != null && (!walk || passive || mover.silent || mover.tiles[mover.count - 1] != from)) {
                // Этот юнит в сцене уже есть, а продолжить его путь нельзя: дальше — новая сцена.
                scene.open = false;
                scene = null;
                mover = null;
            }
        } else {
            scene = null;
        }
        if (scene == null) {
            scene = new Scene();
            scene.kind = MOVE;
            scene.open = true;
            scene.always = false;
            scenes.add(scene);
        }
        if (mover == null) {
            mover = new Mover();
            mover.unit = unit;
            mover.type = type;
            mover.owner = owner;
            mover.silent = passive;
            if (walk && !passive) {
                mover.tiles[mover.count++] = from;
            }
            scene.movers.add(mover);
        } else if (mover.count == mover.tiles.length) {
            mover.tiles = Arrays.copyOf(mover.tiles, mover.count * 2);
        }
        mover.tiles[mover.count++] = to;
        if (walk && !passive) {
            face(unit, direction(from, to));
        }
    }

    /**
     * Забирает назад последний записанный шаг юнита, если это шаг с {@code from} на {@code to}: его покажет
     * сцена боя (вход победителя на клетку, отступление), а не сцена перемещений.
     */
    public void unstep(int unit, int from, int to) {
        Scene scene = scenes.peekLast();
        if (scene == null || scene.kind != MOVE || !scene.open || scene.started) {
            return;
        }
        for (int i = scene.movers.size() - 1; i >= 0; i--) {
            Mover mover = scene.movers.get(i);
            if (mover.unit != unit) {
                continue;
            }
            if (!mover.silent && mover.count >= 2 && mover.tiles[mover.count - 2] == from
                    && mover.tiles[mover.count - 1] == to) {
                mover.count--;
                if (mover.count == 1) {
                    scene.movers.remove(i);
                }
            }
            break;
        }
        if (scene.movers.isEmpty()) {
            scenes.pollLast();
        }
    }

    /**
     * Юнит напал на соседнюю клетку, и один из двоих погиб.
     *
     * @param rounds   ход боя по раундам, как его записало ядро
     * @param advanced нападающий победил и занял клетку защитника
     * @param hp       здоровье нападающего до боя, {@code fullHp} — полное; то же для защитника
     * @param nobodyDied бой кончился отступлением одного из двоих
     * @param attackerEnd где нападающий стоит после боя, -1 — погиб; {@code defenderEnd} — то же для защитника
     */
    public boolean fight(int attacker, String attackerType, int attackerOwner, int attackerTile, int hp, int fullHp,
               int defender, String defenderType, int defenderOwner, int defenderTile, int defenderHp,
               int defenderFullHp, CombatRules.Rounds rounds, boolean attackerWon, boolean advanced,
               boolean nobodyDied, int attackerEnd, int defenderEnd) {
        face(attacker, direction(attackerTile, defenderTile));
        face(defender, direction(defenderTile, attackerTile));
        boolean melee = !rangedUnits.contains(attackerType);
        // Дальше типы — облики: у владельца в новой эпохе ролики могут быть другими.
        attackerType = sprites.look(attackerType, attackerOwner);
        defenderType = sprites.look(defenderType, defenderOwner);
        if (sprites.clip(attackerType, Civ3UnitArt.DEFAULT) == null
                || sprites.clip(defenderType, Civ3UnitArt.DEFAULT) == null) {
            return false;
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
        // Раунд длится, пока оба не ударят: бьют и звучат оба.
        scene.round = Math.max(duration(attackerType, Civ3UnitArt.ATTACK), duration(defenderType, Civ3UnitArt.ATTACK));
        scene.endTile = attackerEnd;
        scene.otherEndTile = defenderEnd;
        scene.nobodyDied = nobodyDied;
        scene.death = nobodyDied ? 0 : duration(attackerWon ? defenderType : attackerType, Civ3UnitArt.DEATH);
        // Победитель вбегает на опустевшую клетку; рукопашный, которому её занять нельзя или который
        // отступил, — назад на свою.
        boolean alive = attackerWon || nobodyDied;
        scene.exit = !alive ? 0 : advanced ? step * (1 - contact) : scene.melee ? step * contact : 0;
        scenes.add(scene);
        return true;
    }

    /**
     * Самолёт слетал бомбить клетку. Показывается не весь путь, а пролёт над целью: самолёт появляется на
     * подлёте ({@link #LEAD}), над целью бомбит, бьётся с перехватчиком или гибнет от ПВО, уцелевший уходит
     * дальше тем же курсом ({@link #TRAIL}) и пропадает. Ролики — из описания юнита: полёт — {@code RUN},
     * бомбы и разрывы на земле — {@code VICTORY} (у самолётов оригинала это {@code BomberBomb.flc}; самолёта в
     * нём нет), воздушный бой — {@code ATTACK1}, гибель — {@code DEATH}.
     *
     * @param sortie      чем кончился вылет, как его записало ядро
     * @param returns     самолёт уцелел (ракета и камикадзе — нет: они уходят в удар)
     * @param fighterType тип перехватчика и его владелец; смысл — при перехвате
     * @return появилась ли сцена
     */
    public boolean sortie(int plane, String type, int owner, int base, int target, int fullHp, AirRules.Sortie sortie,
                   boolean returns, String fighterType, int fighterOwner, int fighterFullHp) {
        face(plane, bearing(base, target));
        type = sprites.look(type, owner);
        if (sprites.clip(type, Civ3UnitArt.DEFAULT) == null) {
            return false;
        }
        boolean duel = sortie.stopped == AirRules.Sortie.INTERCEPTOR && fighterType != null;
        if (duel) {
            fighterType = sprites.look(fighterType, fighterOwner);
            duel = sprites.clip(fighterType, Civ3UnitArt.DEFAULT) != null;
        }
        Scene scene = new Scene();
        scene.kind = SORTIE;
        scene.unit = plane;
        scene.type = type;
        scene.owner = owner;
        scene.tile = base;
        scene.otherTile = target;
        scene.fullHp = fullHp;
        scene.stopped = sortie.stopped;
        scene.shotDown = sortie.shotDown;
        scene.otherUnit = -1;
        scene.attackerWon = !sortie.shotDown;
        scene.endTile = returns && !sortie.shotDown ? base : -1;
        scene.lead = LEAD;
        scene.trail = TRAIL;
        scene.approach = LEAD / FLIGHT_SPEED;
        if (duel) {
            scene.otherUnit = sortie.interceptor;
            scene.otherType = fighterType;
            scene.otherOwner = fighterOwner;
            scene.otherHome = sortie.interceptorTile;
            scene.otherEndTile = sortie.interceptorLost ? -1 : sortie.interceptorTile;
            scene.hp = sortie.planeHp;
            scene.otherHp = sortie.interceptorHp;
            scene.otherFullHp = fighterFullHp;
            scene.rounds = sortie.rounds;
            scene.roundsWon = sortie.planeWon;
            scene.round = Math.max(duration(fighterType, Civ3UnitArt.ATTACK), duration(type, Civ3UnitArt.ATTACK));
            scene.death = duration(sortie.shotDown ? type : fighterType, Civ3UnitArt.DEATH);
            face(sortie.interceptor, bearing(sortie.interceptorTile, target));
            // Победитель уходит дальше своим курсом.
            scene.exit = TRAIL / FLIGHT_SPEED;
        } else {
            scene.strike = sortie.stopped == AirRules.Sortie.NOTHING ? duration(type, Civ3UnitArt.VICTORY) : 0;
            scene.death = sortie.shotDown ? duration(type, Civ3UnitArt.DEATH) : 0;
            scene.exit = returns && !sortie.shotDown ? TRAIL / FLIGHT_SPEED : 0;
        }
        scenes.add(scene);
        return true;
    }

    /**
     * Стрелок обстрелял далёкую клетку: бьёт с места, повернувшись к цели.
     *
     * @param survives стрелок остался в мире (ракета — нет)
     * @return появилась ли сцена
     */
    public boolean bombard(int unit, String type, int owner, int from, int target, boolean survives) {
        face(unit, bearing(from, target));
        type = sprites.look(type, owner);
        if (sprites.clip(type, Civ3UnitArt.DEFAULT) == null) {
            return false;
        }
        Scene scene = new Scene();
        scene.kind = BOMBARD;
        scene.unit = unit;
        scene.type = type;
        scene.owner = owner;
        scene.tile = from;
        scene.otherTile = target;
        scene.otherUnit = -1;
        scene.endTile = survives ? from : -1;
        scene.round = duration(type, Civ3UnitArt.ATTACK);
        scenes.add(scene);
        return true;
    }

    /**
     * Юнит сделал что-то на своей клетке: играет ролик действия со звуком. Укрепившийся остаётся стоять, а
     * поселенец, основавший город, исчезает — город появится, когда сцены доиграны.
     *
     * @param action название ролика, {@link Civ3UnitArt#FORTIFY}, {@link Civ3UnitArt#BUILD}
     * @param stays  юнит остался в мире
     * @return появилась ли сцена; нет ролика — нет и сцены, только звук
     */
    public boolean perform(int unit, String type, int owner, int tile, String action, boolean stays) {
        type = sprites.look(type, owner);
        if (sprites.clip(type, Civ3UnitArt.DEFAULT) == null || sprites.clip(type, action) == null) {
            sounds.play(sprites.sound(type, action));
            return false;
        }
        Scene scene = new Scene();
        scene.kind = ACTION;
        scene.unit = unit;
        scene.type = type;
        scene.owner = owner;
        scene.tile = tile;
        scene.otherTile = tile;
        scene.otherUnit = -1;
        scene.action = action;
        scene.endTile = stays ? tile : -1;
        scene.round = duration(type, action);
        scenes.add(scene);
        return true;
    }

    /** Сцена, добавленная последней, игрока не задевает: играется, только если её место на экране. */
    public void background() {
        Scene scene = scenes.peekLast();
        if (scene != null) {
            scene.always = false;
        }
    }

    /** Доигрывает все сцены разом и без звука. */
    public void skip() {
        quiet = true;
        update(Float.MAX_VALUE);
        quiet = false;
    }

    /**
     * Дополняет сцену, добавленную последней: когда до неё дойдёт очередь, клиент покажет её клетку
     * ({@link #takeFocus}), а когда она доиграет — выполнит {@code onEnd}. Так идут бои, начатые не игроком:
     * их может быть несколько подряд в разных местах карты.
     *
     * @param focus клетка, которую показать; -1 — камеру не трогать
     * @param onEnd что сделать после сцены; можно {@code null}
     */
    public void last(int focus, Runnable onEnd) {
        Scene scene = scenes.peekLast();
        if (scene != null) {
            scene.focus = focus;
            scene.onEnd = onEnd;
            scene.always |= focus >= 0;
        }
    }

    /** Клетка, которую пора показать: сцена с ней только что началась; -1 — показывать нечего. Спрашивается раз. */
    public int takeFocus() {
        int tile = pendingFocus;
        pendingFocus = -1;
        return tile;
    }

    /** Куда смотрит летящий с клетки на далёкую клетку: ближайшее из восьми направлений на экране. */
    private int bearing(int from, int to) {
        // Клетка на экране вдвое шире, чем выше: высоту удваиваем, чтобы «северо-восток» был под 45°.
        double angle = Math.atan2(2 * deltaY(from, to), deltaX(from, to));
        int octant = Math.floorMod((int) Math.round(angle / (Math.PI / 4)), 8);
        return switch (octant) {
            case 0 -> Civ3Flic.EAST;
            case 1 -> Civ3Flic.NORTH_EAST;
            case 2 -> Civ3Flic.NORTH;
            case 3 -> Civ3Flic.NORTH_WEST;
            case 4 -> Civ3Flic.WEST;
            case 5 -> Civ3Flic.SOUTH_WEST;
            case 6 -> Civ3Flic.SOUTH;
            default -> Civ3Flic.SOUTH_EAST;
        };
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

    /** Кадр игры: то же, что {@link #update}, но не больше {@link #MAX_FRAME_SECONDS} за раз. */
    public void frame(float dt) {
        update(Math.min(dt, MAX_FRAME_SECONDS));
    }

    /** Сцена дошла до своей очереди: видна ли она, сколько длится, кто в ней занят. */
    private void begin(Scene scene) {
        scene.started = true;
        if (scene.focus >= 0) {
            pendingFocus = scene.focus;
            scene.focus = -1;
        }
        if (scene.kind == MOVE) {
            scene.open = false;
            for (Mover mover : scene.movers) {
                act(mover.unit, true);
                int steps = mover.count - 1;
                if (mover.silent || steps <= 0) {
                    continue;
                }
                mover.shown = scene.always;
                for (int i = 0; i < mover.count && !mover.shown; i++) {
                    mover.shown = screen.shows(mover.tiles[i]);
                }
                mover.step = stepSeconds(mover.type);
                if (!scene.always) {
                    mover.step = Math.min(mover.step, MAX_PATH_SECONDS / steps);
                }
                if (mover.shown) {
                    scene.shown = true;
                    scene.length = Math.max(scene.length, mover.step * steps);
                }
            }
            return;
        }
        act(scene.unit, true);
        act(scene.otherUnit, true);
        scene.shown = scene.always || screen.shows(scene.tile) || screen.shows(scene.otherTile);
        if (!scene.shown) {
            return;
        }
        float fightEnd = scene.approach + scene.rounds * scene.round;
        scene.length = scene.kind == BOMBARD || scene.kind == ACTION ? scene.round
                : scene.kind == SORTIE ? fightEnd + Math.max(scene.strike, Math.max(scene.death, scene.exit))
                : fightEnd + scene.death + scene.exit;
    }

    /** Сцена сыграна: участники свободны, а класс помнит, где они теперь и кого больше нет. */
    private void finish(Scene scene) {
        if (scene.kind == MOVE) {
            for (Mover mover : scene.movers) {
                act(mover.unit, false);
                place(mover.unit, mover.type, mover.owner, mover.silent ? -1 : mover.tiles[mover.count - 1]);
            }
            return;
        }
        act(scene.unit, false);
        act(scene.otherUnit, false);
        if (scene.kind == FIGHT) {
            place(scene.unit, scene.type, scene.owner, scene.endTile);
            place(scene.otherUnit, scene.otherType, scene.otherOwner, scene.otherEndTile);
        } else if (scene.endTile < 0) {
            // Сбитый самолёт, ракета, поселенец, ставший городом: больше не появится. Уцелевший — там, где стоял.
            place(scene.unit, scene.type, scene.owner, -1);
        }
        if (scene.kind == SORTIE && scene.otherUnit >= 0 && scene.otherEndTile < 0) {
            place(scene.otherUnit, scene.otherType, scene.otherOwner, -1);
        }
    }

    /** Звуки сцены: у каждой фазы свои, звучат раз. */
    private void sound(Scene scene) {
         int phase;
        if (scene.kind == MOVE) {
            if (!scene.always) {
                // Общая сцена: шаги звучат раз и не у всех — иначе какофония.
                if (scene.soundedPhase < 0) {
                    String first = null;
                    int played = 0;
                    for (Mover mover : scene.movers) {
                        if (mover.shown && played < 2 && !mover.type.equals(first)) {
                            sounds.play(sprites.sound(mover.type, Civ3UnitArt.RUN));
                            first = mover.type;
                            played++;
                        }
                    }
                }
                scene.soundedPhase = 0;
                return;
            }
            Mover mover = scene.movers.get(0);
            phase = (int) (scene.time / mover.step);
            if (phase != scene.soundedPhase && phase < mover.count - 1) {
                sounds.play(sprites.sound(mover.type, Civ3UnitArt.RUN));
            }
        } else if (scene.kind == BOMBARD) {
            phase = 0;
            if (scene.soundedPhase < 0) {
                sounds.play(sprites.sound(scene.type, Civ3UnitArt.ATTACK));
            }
        } else if (scene.kind == ACTION) {
            phase = 0;
            if (scene.soundedPhase < 0) {
                sounds.play(sprites.sound(scene.type, scene.action));
            }
        } else if (scene.kind == SORTIE) {
            // Фазы вылета: 0 — подлёт к цели, 1..rounds — раунды воздушного боя, затем разом — бомбы,
            // гибель сбитого и уход уцелевшего.
            float fightEnd = scene.approach + scene.rounds * scene.round;
            phase = scene.time < scene.approach ? 0
                    : scene.time < fightEnd ? 1 + roundsDone(scene) : scene.rounds + 1;
            if (phase != scene.soundedPhase) {
                boolean duel = scene.otherUnit >= 0;
                if (phase == 0) {
                    sounds.play(sprites.sound(scene.type, Civ3UnitArt.RUN));
                    if (duel && !scene.otherType.equals(scene.type)) {
                        sounds.play(sprites.sound(scene.otherType, Civ3UnitArt.RUN));
                    }
                } else if (phase <= scene.rounds) {
                    strikeSounds(scene);
                } else {
                    if (scene.strike > 0) {
                        sounds.play(sprites.sound(scene.type, Civ3UnitArt.VICTORY));
                    }
                    if (scene.death > 0) {
                        sounds.play(sprites.sound(scene.shotDown || !duel ? scene.type : scene.otherType,
                                Civ3UnitArt.DEATH));
                    }
                }
            }
        } else {
            // Фазы боя по порядку: 0 — подбег, 1..rounds — раунды, затем гибель, затем уход.
            float fightEnd = scene.approach + scene.rounds * scene.round;
            phase = scene.time < scene.approach ? 0
                    : scene.time < fightEnd ? 1 + roundsDone(scene)
                    : scene.time < fightEnd + scene.death ? scene.rounds + 1 : scene.rounds + 2;
            if (phase != scene.soundedPhase) {
                String loser = scene.attackerWon ? scene.otherType : scene.type;
                String winner = scene.attackerWon ? scene.type : scene.otherType;
                if (phase == 0 && scene.approach > 0 || phase == scene.rounds + 2 && scene.exit > 0) {
                    sounds.play(sprites.sound(scene.type, Civ3UnitArt.RUN));
                } else if (phase >= 1 && phase <= scene.rounds) {
                    strikeSounds(scene);
                } else if (phase == scene.rounds + 1 && !scene.nobodyDied) {
                    sounds.play(sprites.sound(loser, Civ3UnitArt.DEATH));
                    sounds.play(sprites.sound(winner, Civ3UnitArt.VICTORY));
                }
            }
        }
        scene.soundedPhase = phase;
    }

    /** Раунд боя: бьют оба, и слышно обоих. У одинаковых юнитов звук один — дважды разом он не звучит. */
    private void strikeSounds(Scene scene) {
        sounds.play(sprites.sound(scene.type, Civ3UnitArt.ATTACK));
        if (!scene.otherType.equals(scene.type)) {
            sounds.play(sprites.sound(scene.otherType, Civ3UnitArt.ATTACK));
        }
    }

    /** Двигает время текущей сцены, запускает её звуки и снимает сцену, когда она доиграна. */
    public void update(float dt) {
        while (dt > 0 && !scenes.isEmpty()) {
            Scene scene = scenes.peek();
            if (!scene.started) {
                begin(scene);
            }
            if (scene.shown && !quiet) {
                sound(scene);
            }
            float left = scene.length - scene.time;
            if (dt < left) {
                scene.time += dt;
                return;
            }
            dt -= left;
            scenes.poll();
            finish(scene);
            if (scene.onEnd != null) {
                scene.onEnd.run();
            }
        }
        if (scenes.isEmpty()) {
            // Всё доиграно: клиент берёт новый снимок мира, и помнить, кто где стоит, больше незачем.
            forgetPlacements();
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
    public void drawBars(ShapeRenderer shapes, float dx, float dy) {
        Scene scene = scenes.peek();
        if (scene == null || !scene.shown || scene.kind == MOVE || scene.kind == BOMBARD || scene.kind == ACTION) {
            return;
        }
        if (scene.kind == SORTIE) {
            // Полоски — только пока идёт воздушный бой.
            float fightEnd = scene.approach + scene.rounds * scene.round;
            if (scene.otherUnit < 0 || scene.time < scene.approach || scene.time >= fightEnd) {
                return;
            }
            int rounds = roundsDone(scene);
            int planeWon = Long.bitCount(scene.roundsWon & (rounds >= 64 ? -1L : (1L << rounds) - 1));
            float x = centerX(scene.tile) + deltaX(scene.tile, scene.otherTile) + dx;
            float y = centerY(scene.tile) + deltaY(scene.tile, scene.otherTile) + dy;
            if (scene.hp - (rounds - planeWon) > 0) {
                Civ3UnitRenderer.drawHealth(shapes, x - DOGFIGHT_DISTANCE / 2, y, scene.hp - (rounds - planeWon),
                        scene.fullHp);
            }
            if (scene.otherHp - planeWon > 0) {
                Civ3UnitRenderer.drawHealth(shapes, x + DOGFIGHT_DISTANCE / 2, y, scene.otherHp - planeWon,
                        scene.otherFullHp);
            }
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
    public void draw(SpriteBatch batch, float dx, float dy) {
        Scene scene = scenes.peek();
        if (scene == null) {
            return;
        }
        // Участники уже сыгранных сцен стоят там, куда пришли: в снимке мира у клиента они ещё на старом месте.
        for (int unit = 0; anyPlaced && unit < placement.length; unit++) {
            if (placement[unit] == PLACED && !acting[unit] && !clears(placedTile[unit])) {
                Civ3UnitSprites.Clip clip = sprites.clip(placedType[unit], Civ3UnitArt.DEFAULT);
                if (clip != null) {
                    sprites.draw(batch, clip, facing(unit), 0, true, centerX(placedTile[unit]) + dx,
                            centerY(placedTile[unit]) + dy, playerColors[placedOwner[unit] % playerColors.length], 1);
                }
            }
        }
        if (!scene.started || !scene.shown) {
            return;
        }
        if (scene.kind == MOVE) {
            for (Mover mover : scene.movers) {
                if (!mover.shown) {
                    continue;
                }
                Color color = playerColors[mover.owner % playerColors.length];
                int last = mover.tiles[mover.count - 1];
                if (scene.time >= mover.step * (mover.count - 1)) {
                    // Дошёл раньше остальных: стоит и ждёт конца сцены.
                    sprites.draw(batch, sprites.clip(mover.type, Civ3UnitArt.DEFAULT), facing(mover.unit), 0, true,
                            centerX(last) + dx, centerY(last) + dy, color, 1);
                    continue;
                }
                int index = Math.min(mover.count - 2, (int) (scene.time / mover.step));
                float t = Math.min(1, scene.time / mover.step - index);
                int from = mover.tiles[index];
                int to = mover.tiles[index + 1];
                sprites.draw(batch, runClip(mover.type), direction(from, to), scene.time, true,
                        centerX(from) + deltaX(from, to) * t + dx, centerY(from) + deltaY(from, to) * t + dy, color, 1);
            }
            return;
        }
        Color owner = playerColors[scene.owner % playerColors.length];
        if (scene.kind == SORTIE) {
            drawSortie(batch, scene, dx, dy);
            return;
        }
        if (scene.kind == BOMBARD) {
            Civ3UnitSprites.Clip attack = sprites.clip(scene.type, Civ3UnitArt.ATTACK);
            sprites.draw(batch, attack == null ? sprites.clip(scene.type, Civ3UnitArt.DEFAULT) : attack,
                     bearing(scene.tile, scene.otherTile), attack == null ? 0 : scene.time, false,
                    centerX(scene.tile) + dx, centerY(scene.tile) + dy, owner, 1);
            return;
        }
        if (scene.kind == ACTION) {
            sprites.draw(batch, sprites.clip(scene.type, scene.action), facing(scene.unit), scene.time, false,
                    centerX(scene.tile) + dx, centerY(scene.tile) + dy, owner, 1);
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

    /** Где самолёт вылета и насколько он виден: {@code out} — x, y, непрозрачность. */
    private void planeAt(Scene scene, float[] out) {
        float targetX = centerX(scene.tile) + deltaX(scene.tile, scene.otherTile);
        float targetY = centerY(scene.tile) + deltaY(scene.tile, scene.otherTile);
        float length = (float) Math.hypot(deltaX(scene.tile, scene.otherTile), deltaY(scene.tile, scene.otherTile));
        float ux = length == 0 ? 1 : deltaX(scene.tile, scene.otherTile) / length;
        float uy = length == 0 ? 0 : deltaY(scene.tile, scene.otherTile) / length;
        // В бою самолёт держится сбоку от середины клетки, перехватчик — с другого.
        float meetX = targetX - (scene.otherUnit >= 0 ? DOGFIGHT_DISTANCE / 2 : 0);
        float fightEnd = scene.approach + scene.rounds * scene.round;
         float along;
        float alpha = 1;
        if (scene.time < scene.approach) {
            float t = scene.time / scene.approach;
            along = -scene.lead * (1 - t);
        } else if (scene.time < fightEnd || scene.exit <= 0) {
            along = 0;
        } else {
            float t = Math.min(1, (scene.time - fightEnd) / scene.exit);
            along = scene.trail * t;
            // Долетев, самолёт просто пропадает — без растворения (решение пользователя).
            alpha = t >= 1 ? 0 : 1;
        }
        out[0] = meetX + ux * along;
        out[1] = targetY + uy * along;
        out[2] = alpha;
    }

    /**
     * Вылет. Самолёт появляется на подлёте к цели, проходит над ней, улетает дальше и пропадает: ролик бомбёжки
     * оригинала ({@code VICTORY}, {@code BomberBomb.flc}) — только бомбы и разрывы, сам самолёт всё это время
     * летит своим роликом {@code RUN}. При перехвате навстречу со стороны своей базы выходит истребитель врага.
     */
    private void drawSortie(SpriteBatch batch, Scene scene, float dx, float dy) {
        boolean duel = scene.otherUnit >= 0;
        float fightEnd = scene.approach + scene.rounds * scene.round;
        float after = scene.time - fightEnd;
        float targetX = centerX(scene.tile) + deltaX(scene.tile, scene.otherTile);
        float targetY = centerY(scene.tile) + deltaY(scene.tile, scene.otherTile);
        Color owner = playerColors[scene.owner % playerColors.length];
        int out = scene.tile == scene.otherTile ? Civ3Flic.EAST : bearing(scene.tile, scene.otherTile);

        // Бомбы и разрывы — на земле, под самолётами.
        if (scene.strike > 0 && after >= 0 && after < scene.strike) {
            Civ3UnitSprites.Clip bombs = sprites.clip(scene.type, Civ3UnitArt.VICTORY);
            if (bombs != null) {
                sprites.draw(batch, bombs, out, after, false, targetX + dx, targetY + dy, owner, 1);
            }
        }

        if (duel) {
            Color otherOwner = playerColors[scene.otherOwner % playerColors.length];
            // Перехватчик приходит со стороны своей базы; стоит на самой клетке цели — с востока.
            float hx = deltaX(scene.otherHome, scene.otherTile);
            float hy = deltaY(scene.otherHome, scene.otherTile);
            float length = (float) Math.hypot(hx, hy);
            float vx = length == 0 ? -1 : hx / length;
            float vy = length == 0 ? 0 : hy / length;
            int in = length == 0 ? Civ3Flic.WEST : bearing(scene.otherHome, scene.otherTile);
            float x = targetX + DOGFIGHT_DISTANCE / 2;
            float y = targetY;
            float alpha = 1;
            Civ3UnitSprites.Clip clip = runClip(scene.otherType);
            float seconds = scene.time;
            boolean loop = true;
            int direction = Civ3Flic.WEST;
            if (scene.time < scene.approach) {
                float t = scene.time / scene.approach;
                x -= vx * LEAD * (1 - t);
                y -= vy * LEAD * (1 - t);
                direction = in;
            } else if (scene.time < fightEnd) {
                Civ3UnitSprites.Clip attack = sprites.clip(scene.otherType, Civ3UnitArt.ATTACK);
                if (attack != null) {
                    clip = attack;
                    seconds = (scene.time - scene.approach) % scene.round;
                    loop = false;
                }
            } else if (scene.attackerWon) {
                // Сбит: ролик гибели, а потом его нет.
                clip = after < scene.death ? sprites.clip(scene.otherType, Civ3UnitArt.DEATH) : null;
                seconds = after;
                loop = false;
            } else {
                // Победил: уходит дальше своим курсом.
                float t = Math.min(1, after / Math.max(0.01f, scene.exit));
                x += vx * TRAIL * t;
                y += vy * TRAIL * t;
                alpha = t >= 1 ? 0 : 1;
                direction = in;
            }
            if (clip != null && alpha > 0) {
                sprites.draw(batch, clip, direction, seconds, loop, x + dx, y + dy, otherOwner, alpha);
            }
        }

        float[] at = new float[3];
        planeAt(scene, at);
        Civ3UnitSprites.Clip clip = runClip(scene.type);
        float seconds = scene.time;
        boolean loop = true;
        int direction = out;
        if (scene.time >= scene.approach && scene.time < fightEnd) {
            direction = Civ3Flic.EAST;
            Civ3UnitSprites.Clip attack = sprites.clip(scene.type, Civ3UnitArt.ATTACK);
            if (attack != null) {
                clip = attack;
                seconds = (scene.time - scene.approach) % scene.round;
                loop = false;
            }
        } else if (scene.time >= fightEnd && scene.shotDown) {
            clip = after < scene.death ? sprites.clip(scene.type, Civ3UnitArt.DEATH) : null;
            seconds = after;
            loop = false;
        } else if (scene.time >= fightEnd && scene.exit <= 0 && scene.strike > 0) {
            // Израсходованный (камикадзе) в удар и уходит.
            clip = null;
        }
        if (clip != null && at[2] > 0) {
            sprites.draw(batch, clip, direction, seconds, loop, at[0] + dx, at[1] + dy, owner, at[2]);
        }
    }

    private Civ3UnitSprites.Clip runClip(String type) {
        Civ3UnitSprites.Clip run = sprites.clip(type, Civ3UnitArt.RUN);
        return run == null ? sprites.clip(type, Civ3UnitArt.DEFAULT) : run;
    }
}
