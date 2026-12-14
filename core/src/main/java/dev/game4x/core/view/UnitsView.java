package dev.game4x.core.view;

import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.List;

/**
 * Юниты в снимке: тип, владелец, клетка, здоровье, опыт, очки движения, приказ, стопки по клеткам и лагеря варваров.
 * Копия на момент снимка ({@link MapSnapshot#units()}); у снимка одной карты пустая.
 */
public final class UnitsView {
    private static final int NONE = World.NONE;
    private final int playerCount;
    private final List<UnitDef> unitTypes;
    /** Копии данных юнитов по номеру юнита; тип {@link #NONE} — номер свободен. */
    private final short[] unitType;
    private final byte[] unitOwner;
    private final byte[] unitNation;
    private final int[] unitTile;
    private final short[] unitHitPoints;
    /** По два байта на юнита: полное здоровье и уровень опыта. */
    private final byte[] unitExperience;
    private final List<String> experienceNames;
    private final short[] unitMoves;
    private final int[] unitNext;
    /** Корабль, на борту которого юнит, или {@link #NONE}. */
    private final int[] unitCarrier;
    private final int[] tileFirstUnit;
    /** Клетки лагерей варваров. */
    private final int[] campTile;
    private final byte[] unitJob;
    /** Постоянный приказ юнита (номер {@code UnitOrder}) и клетка-цель приказа или {@link #NONE}. */
    private final byte[] unitOrder;
    private final int[] unitGoal;
    private final int moveScale;

    private UnitsView(WorldMap map, World world, int playerCount) {
        this.playerCount = playerCount;
        this.campTile = new int[world == null ? 0 : world.barbarians().campCount()];
        for (int camp = 0; camp < campTile.length; camp++) {
            campTile[camp] = world.barbarians().campTile(camp);
        }
        this.unitTypes = world == null ? List.of() : world.unitTypes();
        int units = world == null ? 0 : world.units().slots();
        this.unitType = new short[units];
        this.unitOwner = new byte[units];
        this.unitTile = new int[units];
        this.unitHitPoints = new short[units];
        this.unitExperience = new byte[units * 2];
        this.experienceNames = world == null ? List.of()
                : world.rules().experience().stream().map(dev.game4x.core.data.ExperienceLevel::name).toList();
        this.unitMoves = new short[units];
        this.unitNext = new int[units];
        this.unitCarrier = new int[units];
        this.unitNation = new byte[units];
        this.tileFirstUnit = new int[map.grid().tileCount()];
        for (int unit = 0; unit < units; unit++) {
            boolean exists = world.units().exists(unit);
            unitType[unit] = (short) (exists ? world.units().type(unit) : NONE);
            unitOwner[unit] = (byte) (exists ? world.units().owner(unit) : NONE);
            unitNation[unit] = (byte) (exists ? world.units().nation(unit) : NONE);
            unitTile[unit] = exists ? world.units().tile(unit) : NONE;
            unitHitPoints[unit] = (short) (exists ? world.units().hitPoints(unit) : 0);
            unitExperience[unit * 2] = (byte) (exists ? world.units().maxHitPoints(unit) : 0);
            unitExperience[unit * 2 + 1] = (byte) (exists ? world.units().level(unit) : 0);
            unitMoves[unit] = (short) (exists ? world.units().moves(unit) : 0);
            unitNext[unit] = exists ? world.units().next(unit) : NONE;
            unitCarrier[unit] = exists ? world.units().carrier(unit) : NONE;
        }
        for (int tile = 0; tile < tileFirstUnit.length; tile++) {
            tileFirstUnit[tile] = world == null ? NONE : world.units().firstAt(tile);
        }
        this.unitJob = new byte[units];
        this.unitOrder = new byte[units];
        this.unitGoal = new int[units];
        this.moveScale = world == null ? 1 : world.moveScale();
        for (int unit = 0; unit < units; unit++) {
            unitJob[unit] = (byte) (world.units().exists(unit) ? world.units().job(unit) : 0);
            unitOrder[unit] = (byte) (world.units().exists(unit) ? world.units().order(unit) : 0);
            unitGoal[unit] = world.units().exists(unit) ? world.units().goal(unit) : NONE;
        }
    }

    static UnitsView of(WorldMap map, World world, int playerCount) {
        return new UnitsView(map, world, playerCount);
    }

    /** Типы юнитов партии; юниты ссылаются на них номером. */
    public List<UnitDef> unitTypes() {
        return unitTypes;
    }


    /** Верхняя граница номеров юнитов; среди них бывают свободные, см. {@link #unitExists}. */
    public int unitSlots() {
        return unitType.length;
    }


    public boolean unitExists(int unit) {
        return unit >= 0 && unit < unitType.length && unitType[unit] != NONE;
    }


    public UnitDef unitDef(int unit) {
        return unitTypes.get(unitType[unit]);
    }


    /** Номер типа юнита в {@link #unitTypes()}. */
    public int unitTypeIndex(int unit) {
        return unitType[unit];
    }


    public int unitOwner(int unit) {
        return unitOwner[unit];
    }


    /** Национальность юнита: держава, в которой он появился; у захваченного она не владельца. */
    public int unitNation(int unit) {
        return unitNation[unit];
    }


    /**
     * Номер, под которым юнитами владеют варвары: следующий за последним игроком. Данных игрока
     * (имя, казна, наука) под этим номером в снимке нет.
     */
    public int barbarianPlayer() {
        return playerCount;
    }


    /** Сколько в мире лагерей варваров. */
    public int campCount() {
        return campTile.length;
    }


    /** Клетка лагеря по его номеру в этом снимке. */
    public int campTile(int camp) {
        return campTile[camp];
    }


    public int unitTile(int unit) {
        return unitTile[unit];
    }


    /** Работа, которой занят юнит, или {@code null}, если он свободен. */
    public Job unitJob(int unit) {
        return Job.of(unitJob[unit]);
    }


    /** Постоянный приказ юнита; {@link UnitOrder#NONE} — приказа нет. */
    public UnitOrder unitOrder(int unit) {
        return UnitOrder.values()[unitOrder[unit]];
    }


    /** Клетка, к которой юнит идёт по приказу, или {@link World#NONE}. */
    public int unitGoal(int unit) {
        return unitGoal[unit];
    }


    /** Во сколько раз очки из {@link #unitMoves} мельче очков движения из описания юнита. */
    public int moveScale() {
        return moveScale;
    }


    public int unitMaxHitPoints(int unit) {
        return unitExperience[unit * 2] & 0xFF;
    }


    /** Название уровня боевого опыта юнита; пустая строка, если опыта в правилах нет. */
    public String unitLevelName(int unit) {
        int level = unitExperience[unit * 2 + 1];
        return level < experienceNames.size() ? experienceNames.get(level) : "";
    }


    public int unitHitPoints(int unit) {
        return unitHitPoints[unit];
    }


    /** Сколько очков движения осталось у юнита в этом ходу. */
    public int unitMoves(int unit) {
        return unitMoves[unit];
    }


    /** Первый юнит на клетке или {@link World#NONE}; остальные — по {@link #nextUnit}. */
    public int firstUnitAt(int tile) {
        return tileFirstUnit[tile];
    }


    public int nextUnit(int unit) {
        return unitNext[unit];
    }


    /** Корабль, на борту которого юнит, или {@link World#NONE}: груз стоит на клетке корабля, в его стопке. */
    public int unitCarrier(int unit) {
        return unitCarrier[unit];
    }
}
