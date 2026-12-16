package dev.game4x.core.world;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.util.Bits;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Юниты: параллельные массивы по номеру юнита (тип, владелец, клетка, здоровье, приказ, путь, корабль-носитель),
 * стопки юнитов по клеткам, свободные номера и счёт юнитов у владельцев. Обзор, победу и события здесь не
 * трогают: заводит, убирает и переставляет юнитов {@link World}, тут — только строки массивов.
 */
public final class UnitState {
    private static final int NONE = World.NONE;
    private final transient List<UnitDef> unitTypes;
    private final transient GameRules rules;
    private final transient IntSupplier turn;
    private final int playerCount;
    /** Стихия типа юнита: бит на тип — корабль ({@code sea}) и летающий ({@code air}); остальные сухопутные. */
    private final transient long[] unitTypeSea;
    private final transient long[] unitTypeAir;
    /** Первый юнит на клетке или {@code NONE}. */
    private final int[] tileFirstUnit;
    /** Сколько номеров юнитов занято или было занято: данные юнитов лежат в {@code [0, unitSlots)}. */
    private int unitSlots;
    /** Тип юнита — номер в {@code unitTypes}; {@code NONE} — номер свободен. */
    private short[] unitType = new short[16];
    private byte[] unitOwner = new byte[16];
    /** Национальность юнита: держава, в которой он появился; захват и передача её не меняют. */
    private byte[] unitNation = new byte[16];
    private int[] unitTile = new int[16];
    private short[] unitHitPoints = new short[16];
    /** Уровень боевого опыта: номер в {@code rules.experience()}. */
    private byte[] unitLevel = new byte[16];
    /** Работа, которой занят юнит: номер {@code Job} плюс один; ноль — свободен. */
    private byte[] unitJob = new byte[16];
    /** Сколько мелких очков движения осталось у юнита в этом ходу, см. {@code moveScale()}. */
    private short[] unitMoves = new short[16];
    /** Постоянный приказ юнита: номер {@code UnitOrder}; ноль — приказа нет. */
    private byte[] unitOrder = new byte[16];
    /** Работа приказа «тянуть до клетки»: номер {@code Job} плюс один; у прочих приказов ноль. */
    private byte[] unitOrderJob = new byte[16];
    /** Клетка, к которой юнит идёт по приказу, или {@code NONE}. */
    private int[] unitGoal = new int[16];
    /** Ход, когда приказ юнита, его цель или работа сменились последний раз. */
    private int[] unitOrderTurn = new int[16];
    /** Следующий юнит на той же клетке или {@code NONE}. */
    private int[] unitNext = new int[16];
    /** Корабль, на борту которого юнит, или {@code NONE}. Груз стоит на клетке корабля, в той же стопке. */
    private int[] unitCarrier = new int[16];
    /**
     * Путь, проложенный юниту по приказу идти ({@code UnitOrders}), и номер клетки в нём, где юнит стоит;
     * {@code null} — пути нет. Смена приказа или цели его стирает.
     */
    private int[][] unitPath = new int[16][];
    private int[] unitPathAt = new int[16];
    /** Сколько юнитов у владельца (варвары — под своим номером): считается при каждом появлении и уходе юнита. */
    private final int[] playerUnits;
    /** Свободные номера юнитов: стек. */
    private int[] freeUnits = new int[16];
    private int freeUnitCount;

    UnitState(List<UnitDef> unitTypes, GameRules rules, int playerCount, int tiles, IntSupplier turn) {
        this.unitTypes = unitTypes;
        this.rules = rules;
        this.playerCount = playerCount;
        this.turn = turn;
        this.playerUnits = new int[playerCount + 1];
        this.tileFirstUnit = new int[tiles];
        Arrays.fill(tileFirstUnit, NONE);
        this.unitTypeSea = Bits.create(Math.max(1, unitTypes.size()));
        this.unitTypeAir = Bits.create(Math.max(1, unitTypes.size()));
        for (int type = 0; type < unitTypes.size(); type++) {
            if (unitTypes.get(type).tags().contains(UnitDef.TAG_SEA)) {
                Bits.set(unitTypeSea, type);
            }
            if (unitTypes.get(type).tags().contains(UnitDef.TAG_AIR)) {
                Bits.set(unitTypeAir, type);
            }
        }
    }

    /** Берёт номер для нового юнита (свободный или следующий; массивы растут) и заполняет его строку. */
    int open(int type, int owner, int tile) {
        int unit;
        if (freeUnitCount > 0) {
            unit = freeUnits[--freeUnitCount];
        } else {
            if (unitSlots == unitType.length) {
                int size = unitSlots * 2;
                unitType = Arrays.copyOf(unitType, size);
                unitOwner = Arrays.copyOf(unitOwner, size);
                unitNation = Arrays.copyOf(unitNation, size);
                unitTile = Arrays.copyOf(unitTile, size);
                unitHitPoints = Arrays.copyOf(unitHitPoints, size);
                unitLevel = Arrays.copyOf(unitLevel, size);
                unitJob = Arrays.copyOf(unitJob, size);
                unitMoves = Arrays.copyOf(unitMoves, size);
                unitOrder = Arrays.copyOf(unitOrder, size);
                unitOrderJob = Arrays.copyOf(unitOrderJob, size);
                unitGoal = Arrays.copyOf(unitGoal, size);
                unitOrderTurn = Arrays.copyOf(unitOrderTurn, size);
                unitNext = Arrays.copyOf(unitNext, size);
                unitCarrier = Arrays.copyOf(unitCarrier, size);
                unitPath = Arrays.copyOf(unitPath, size);
                unitPathAt = Arrays.copyOf(unitPathAt, size);
            }
            unit = unitSlots++;
        }
        UnitDef def = unitTypes.get(type);
        unitType[unit] = (short) type;
        unitOwner[unit] = (byte) owner;
        playerUnits[owner]++;
        unitNation[unit] = (byte) owner;
        // Варвары — всегда низший уровень опыта.
        unitLevel[unit] = (byte) (owner == playerCount ? 0 : rules.startExperience());
        unitHitPoints[unit] = (short) maxHitPoints(unit);
        unitMoves[unit] = (short) (def.moves() * rules.roadMoveDivisor());
        unitJob[unit] = 0;
        unitOrder[unit] = 0;
        unitOrderJob[unit] = 0;
        unitGoal[unit] = NONE;
        unitOrderTurn[unit] = turn.getAsInt();
        unitCarrier[unit] = NONE;
        unitPath[unit] = null;
        return unit;
    }

    /** Освобождает номер юнита: клетка должна быть уже отвязана ({@link #unlink}). */
    void release(int unit) {
        playerUnits[unitOwner[unit]]--;
        unitPath[unit] = null;
        unitType[unit] = (short) NONE;
        if (freeUnitCount == freeUnits.length) {
            freeUnits = Arrays.copyOf(freeUnits, freeUnitCount * 2);
        }
        freeUnits[freeUnitCount++] = unit;
    }

    /** Меняет тип юнита, пересчитывая здоровье: урон в очках остаётся прежним, но не ниже одного. */
    void retype(int unit, int type) {
        int lost = maxHitPoints(unit) - unitHitPoints[unit];
        unitType[unit] = (short) type;
        int max = maxHitPoints(unit);
        unitHitPoints[unit] = (short) (max == 0 ? 0 : Math.max(1, max - lost));
    }

    /** Передаёт юнита другому владельцу в счёте и в массиве; национальность прежняя. */
    void reown(int unit, int owner) {
        playerUnits[unitOwner[unit]]--;
        playerUnits[owner]++;
        unitOwner[unit] = (byte) owner;
    }

    /** Убирает путь юнита. */
    void clearPath(int unit) {
        unitPath[unit] = null;
    }

    /** Отпечаток стопки на клетке. */
    int mixFirst(int tile) {
        return tileFirstUnit[tile];
    }

    /** Часть отпечатка мира по юнитам. */
    long mix(long hash) {
        hash = World.mix(hash, unitSlots);
        for (int unit = 0; unit < unitSlots; unit++) {
            if (unitType[unit] == NONE) {
                continue;
            }
            hash = World.mix(hash, (long) unit << 32 | (long) (unitType[unit] & 0xFFFF) << 16 | (unitOwner[unit] & 0xFF) << 8
                    | unitNation[unit] & 0xFF);
            hash = World.mix(hash, (long) unitTile[unit] << 32 | (long) (unitHitPoints[unit] & 0xFFFF) << 16
                    | unitMoves[unit] & 0xFFFF);
            hash = World.mix(hash, (long) (unitLevel[unit] & 0xFF) << 24 | (unitJob[unit] & 0xFF) << 16
                    | (unitOrder[unit] & 0xFF) << 8 | unitOrderJob[unit] & 0xFF);
            hash = World.mix(hash, (long) unitGoal[unit] << 32 | unitNext[unit] & 0xFFFFFFFFL);
            hash = World.mix(hash, (long) unitCarrier[unit] << 32 | unitOrderTurn[unit] & 0xFFFFFFFFL);
            if (unitPath[unit] != null) {
                hash = World.mix(hash, unitPathAt[unit]);
                hash = World.mix(hash, unitPath[unit]);
            }
        }
        for (int i = 0; i < freeUnitCount; i++) {
            hash = World.mix(hash, freeUnits[i]);
        }
        return hash;
    }

    /** Верхняя граница номеров юнитов; среди номеров меньше неё бывают свободные, см. {@code unitExists}. */
    public int slots() {
        return unitSlots;
    }


    public boolean exists(int unit) {
        return unit >= 0 && unit < unitSlots && unitType[unit] != NONE;
    }


    /** Номер типа юнита в {@code unitTypes()}. */
    public int type(int unit) {
        return unitType[unit];
    }


    public UnitDef def(int unit) {
        return unitTypes.get(unitType[unit]);
    }


    /** Корабль ли юнит (метка типа {@link UnitDef#TAG_SEA}): то же, что спросить метку, но без поиска в наборе. */
    public boolean sea(int unit) {
        return Bits.get(unitTypeSea, unitType[unit]);
    }


    /** Летающий ли юнит (метка типа {@link UnitDef#TAG_AIR}). */
    public boolean air(int unit) {
        return Bits.get(unitTypeAir, unitType[unit]);
    }


    /** Сухопутный ли юнит: не корабль и не летающий. */
    public boolean land(int unit) {
        return !Bits.get(unitTypeSea, unitType[unit]) && !Bits.get(unitTypeAir, unitType[unit]);
    }


    public int owner(int unit) {
        return unitOwner[unit];
    }


    public int tile(int unit) {
        return unitTile[unit];
    }


    public int hitPoints(int unit) {
        return unitHitPoints[unit];
    }


    /** Уровень боевого опыта юнита: номер в {@code rules().experience()}; без опыта в правилах — ноль. */
    public int level(int unit) {
        return unitLevel[unit];
    }


    /** Меняет уровень опыта; здоровье не трогает. */
    public void setLevel(int unit, int level) {
        unitLevel[unit] = (byte) level;
    }


    /**
     * Полное здоровье юнита: у типа записано здоровье юнита стартового уровня, а каждый уровень
     * опыта выше или ниже сдвигает его на разницу между уровнями. У гражданского юнита (атака и защита
     * нулевые) здоровья нет вовсе — ноль: в бою ему нечего терять, он гибнет без единого раунда.
     */
    public int maxHitPoints(int unit) {
        UnitDef def = unitTypes.get(unitType[unit]);
        if (def.attack() <= 0 && def.defense() <= 0) {
            return 0;
        }
        int base = def.hitPoints();
        if (rules.experience().isEmpty()) {
            return base;
        }
        return Math.max(1, base + rules.experience().get(unitLevel[unit]).hitPoints()
                - rules.experience().get(rules.startExperience()).hitPoints());
    }


    /** Работа, которой занят юнит: номер {@code Job} плюс один; ноль — свободен. */
    public int job(int unit) {
        return unitJob[unit];
    }


    public void setJob(int unit, int job) {
        unitJob[unit] = (byte) job;
    }


    /** Постоянный приказ юнита: номер {@code UnitOrder}; ноль — приказа нет. */
    public int order(int unit) {
        return unitOrder[unit];
    }


    /** Клетка, к которой юнит идёт по приказу, или {@code NONE}. */
    public int goal(int unit) {
        return unitGoal[unit];
    }


    /** Работа приказа «тянуть до клетки»: номер {@code Job} плюс один; у прочих приказов ноль. */
    public int orderJob(int unit) {
        return unitOrderJob[unit];
    }


    /**
     * Ход, с которого приказ юнита, его цель и работа (у замыслов ИИ — стадия) не менялись: по нему видно, сколько
     * приказ ждёт без продвижения.
     */
    public int orderTurn(int unit) {
        return unitOrderTurn[unit];
    }


    /**
     * Записывает приказ юнита без проверки правил.
     *
     * @param order номер {@code UnitOrder}
     * @param goal  клетка-цель или {@code NONE}
     * @param job   работа, которую юнит тянет до цели: номер {@code Job} плюс один, или ноль
     */
    public void setOrder(int unit, int order, int goal, int job) {
        if (unitOrder[unit] != order || unitGoal[unit] != goal) {
            unitPath[unit] = null;
        }
        if (unitOrder[unit] != order || unitGoal[unit] != goal || unitOrderJob[unit] != (byte) job) {
            unitOrderTurn[unit] = turn.getAsInt();
        }
        unitOrder[unit] = (byte) order;
        unitGoal[unit] = goal;
        unitOrderJob[unit] = (byte) job;
    }


    /**
     * Сколько очков движения осталось у юнита в этом ходу — в мелких очках: одно очко из описания
     * юнита равно {@code moveScale()} мелким.
     */
    public int moves(int unit) {
        return unitMoves[unit];
    }


    /** Первый юнит на клетке или {@code NONE}; остальные — по {@code nextUnit}. */
    public int firstAt(int tile) {
        return tileFirstUnit[tile];
    }


    /** Следующий юнит на той же клетке или {@code NONE}. */
    public int next(int unit) {
        return unitNext[unit];
    }


    /** Корабль, на борту которого юнит, или {@code NONE}. Груз стоит на клетке своего корабля. */
    public int carrier(int unit) {
        return unitCarrier[unit];
    }


    /**
     * Сажает юнита на корабль или ({@code NONE}) снимает с него без проверки правил. Клетку юнита не
     * меняет: корабль должен стоять там же.
     */
    public void setCarrier(int unit, int carrier) {
        unitCarrier[unit] = carrier;
    }


    /** Сколько юнитов на борту корабля. */
    public int cargoCount(int carrier) {
        int count = 0;
        for (int unit = tileFirstUnit[unitTile[carrier]]; unit != NONE; unit = unitNext[unit]) {
            count += unitCarrier[unit] == carrier ? 1 : 0;
        }
        return count;
    }


    /** Путь юнита по приказу идти: клетки от начала до цели; {@code null} — не проложен. Массив не менять. */
    public int[] path(int unit) {
        return unitPath[unit];
    }


    /** Номер клетки пути, на которой юнит стоял, когда путь записывали. */
    public int pathAt(int unit) {
        return unitPathAt[unit];
    }


    /** Запоминает путь юнита; {@code null} — забыть. Массив хранится как есть: после передачи его не менять. */
    public void setPath(int unit, int[] path, int at) {
        unitPath[unit] = path;
        unitPathAt[unit] = at;
    }


    /** Сколько юнитов у владельца; номер варваров — {@code barbarianPlayer()}. */
    public int countOf(int owner) {
        return playerUnits[owner];
    }


    /** Национальность юнита: держава, в которой он появился. У захваченного рабочего она не владельца. */
    public int nation(int unit) {
        return unitNation[unit];
    }


    public void setNation(int unit, int nation) {
        unitNation[unit] = (byte) nation;
    }


    public void setHitPoints(int unit, int hitPoints) {
        unitHitPoints[unit] = (short) hitPoints;
    }


    public void setMoves(int unit, int moves) {
        unitMoves[unit] = (short) moves;
    }


    /** Ставит юнита в конец списка клетки: первым остаётся тот, кто пришёл раньше. */
    void link(int unit, int tile) {
        unitTile[unit] = tile;
        unitNext[unit] = NONE;
        int last = tileFirstUnit[tile];
        if (last == NONE) {
            tileFirstUnit[tile] = unit;
            return;
        }
        while (unitNext[last] != NONE) {
            last = unitNext[last];
        }
        unitNext[last] = unit;
    }


    void unlink(int unit) {
        int tile = unitTile[unit];
        if (tileFirstUnit[tile] == unit) {
            tileFirstUnit[tile] = unitNext[unit];
            return;
        }
        int previous = tileFirstUnit[tile];
        while (unitNext[previous] != unit) {
            previous = unitNext[previous];
        }
        unitNext[previous] = unitNext[unit];
    }
}
