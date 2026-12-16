package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BombardParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Обстрел по Civ3 (Conquests): нападение без ответа. Стрелок — юнит с силой обстрела и дальностью
 * ({@link UnitDef#bombard()}, {@link UnitDef#bombardRange()}) — бьёт по клетке не дальше своей дальности, на
 * неё не входит и урона не получает. Выстрелов за обстрел — {@link UnitDef#rateOfFire()}; каждый — обычный
 * раунд боя, где вместо атаки сила обстрела: попадание с шансом {@code B / (B + D)}, {@code D} — защита цели
 * с её прибавками (рельеф, город, стены, крепость, укрепление). Попадание снимает одно очко здоровья.
 *
 * <ul>
 *   <li>Пока на клетке есть юнит, которого выстрел может ранить, цель — юнит. Обычный обстрел не убивает:
 *       юнит с одним очком здоровья ему не цель. Убивают типы с метками {@link #TAG_LETHAL_LAND} и
 *       {@link #TAG_LETHAL_SEA} — сухопутных (и самолёты на земле) и корабли порознь.</li>
 *   <li>Когда ранить некого, в городе выстрел идёт по жителям или постройкам (поровну), вне города — по
 *       улучшениям клетки. Защита их — числа правил ({@link BombardParams}). Город в одного жителя жителей не
 *       теряет; дворец и великие чудеса не уничтожаются; сооружения клетки (крепость, колония, аэродром)
 *       тоже. Выпала цель, которой нет, — промах, как в оригинале.</li>
 *   <li>Обстрел тратит весь ход стрелка. Ракета ({@link #TAG_ONE_SHOT}: крылатая ракета, камикадзе)
 *       после обстрела пропадает.</li>
 *   <li>С борта корабля в море стреляет только тактическая ракета ({@link TransportRules#TAG_TACTICAL}) —
 *       её и возят ради этого ракетоносцы ({@link TransportRules#TAG_CARRIES_MISSILES}).</li>
 *   <li>Обстрел того, с кем мир, — объявление войны, как и удар ({@link DiplomacyRules#provoke}).</li>
 * </ul>
 *
 * <p>Самолёты обстрел ведут заданием «бомбёжка» — {@link AirRules#bomb}: те же выстрелы, но до цели ещё
 * надо долететь. Нет: защитного обстрела (сила при нулевой дальности), ядерных ракет, обстрела
 * береговой крепостью. Кто из стопки получает выстрел, в оригинале не выяснено: у нас — сильнейший в
 * защите из тех, кого можно ранить.
 */
public final class BombardRules {

    /** Расходуется обстрелом: крылатая ракета. */
    public static final String TAG_ONE_SHOT = "one_shot";
    /** Обстрел убивает сухопутных юнитов (и самолёты на земле). */
    public static final String TAG_LETHAL_LAND = "lethal_land";
    /** Обстрел топит корабли. */
    public static final String TAG_LETHAL_SEA = "lethal_sea";

    /** Почему юнит не может обстрелять клетку; {@link #OK} — может. */
    public enum Bombard {
        OK,
        /** Такого юнита нет. */
        NO_UNIT,
        /** Юнит не стреляет: нет силы обстрела или дальности; самолёт — не бомбит ({@link AirRules#bomb}). */
        CANNOT,
        /** Очков движения не осталось. */
        NO_MOVES,
        /** Юнит на борту корабля в море, а стрелять оттуда может только тактическая ракета. */
        FROM_SHIP,
        /** Клетка дальше дальности обстрела (у самолёта — радиуса действия) или это клетка самого стрелка. */
        TOO_FAR,
        /** На клетке нет цели: ни чужих юнитов с атакой или защитой, ни города, ни улучшений в чужих границах. */
        NO_TARGET,
        /** Мир с хозяином цели зафиксирован сценарием. */
        ALLY
    }

    /** Что обстрел сделал; заполняет {@link #bombard}. */
    public static final class Result {
        /** Сколько выстрелов сделано. */
        public int shots;
        /** Сколько очков здоровья снято с юнитов. */
        public int unitHits;
        /** Сколько юнитов убито (летальным обстрелом). */
        public int unitsKilled;
        /** Сколько жителей города погибло. */
        public int citizens;
        /** Сколько построек города уничтожено. */
        public int buildings;
        /** Сколько улучшений клетки уничтожено. */
        public int improvements;
        /** Стрелок израсходован (ракета). */
        public boolean spent;

        /** Попал ли хоть один выстрел. */
        public boolean hit() {
            return unitHits + citizens + buildings + improvements > 0;
        }

        void clear() {
            shots = 0;
            unitHits = 0;
            unitsKilled = 0;
            citizens = 0;
            buildings = 0;
            improvements = 0;
            spent = false;
        }
    }

    private BombardRules() {
    }

    /** Стреляет ли юнит этого типа по клеткам: сухопутный или корабль с силой обстрела и дальностью. */
    public static boolean shooter(UnitDef def) {
        return def.bombard() > 0 && def.bombardRange() > 0 && !def.tags().contains(UnitRules.TAG_AIR);
    }

    /**
     * По чьему имуществу придётся обстрел клетки игроком. Цель, как в оригинале (сверено пользователем по игре), —
     * клетка с чужими юнитами, у которых есть атака или защита, с чужим городом или с любым улучшением в чужих
     * границах; по клетке без цели стрелять нельзя. Одни рабочие или пушки на голой клетке — не цель.
     *
     * @return номер игрока (или варваров); {@link World#NONE} — цели на клетке нет
     */
    public static int targetOwner(World world, int player, int tile) {
        int first = world.units().firstAt(tile);
        if (first != World.NONE && world.units().owner(first) == player) {
            return World.NONE;
        }
        for (int unit = first; unit != World.NONE; unit = world.units().next(unit)) {
            UnitDef def = world.units().def(unit);
            if (def.attack() > 0 || def.defense() > 0) {
                return world.units().owner(unit);
            }
        }
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            return world.cities().owner(city) == player ? World.NONE : world.cities().owner(city);
        }
        int owner = world.tileOwner(tile);
        return owner != World.NONE && owner != player && world.tileImprovements(tile) != 0 ? owner : World.NONE;
    }

    /** Может ли юнит прямо сейчас обстрелять клетку. */
    public static Bombard canBombard(World world, int unit, int tile) {
        if (!world.units().exists(unit)) {
            return Bombard.NO_UNIT;
        }
        UnitDef def = world.units().def(unit);
        if (!shooter(def)) {
            return Bombard.CANNOT;
        }
        if (world.units().moves(unit) <= 0) {
            return Bombard.NO_MOVES;
        }
        if (TransportRules.atSea(world, unit) && !def.tags().contains(TransportRules.TAG_TACTICAL)) {
            return Bombard.FROM_SHIP;
        }
        int distance = world.map().grid().distance(world.units().tile(unit), tile);
        if (distance < 1 || distance > def.bombardRange()) {
            return Bombard.TOO_FAR;
        }
        int owner = world.units().owner(unit);
        int target = targetOwner(world, owner, tile);
        if (target == World.NONE) {
            return Bombard.NO_TARGET;
        }
        return DiplomacyRules.lockedPeace(world, owner, target) ? Bombard.ALLY : Bombard.OK;
    }

    /** Убивает ли обстрел этого типа такого юнита: корабль — «по морю», остальных — «по суше». */
    private static boolean lethal(UnitDef shooter, UnitDef target) {
        return shooter.tags().contains(target.tags().contains(UnitRules.TAG_SEA) ? TAG_LETHAL_SEA : TAG_LETHAL_LAND);
    }

    /**
     * Кому из стопки достанется выстрел этого типа: сильнейшему в защите (с прибавками клетки) из тех, кого
     * выстрел может ранить; при равенстве — вставшему на клетку раньше. Груз корабля в море не цель.
     *
     * @return номер юнита; {@link World#NONE} — ранить некого
     */
    public static int victim(World world, UnitDef shooter, int tile) {
        int best = World.NONE;
        long bestDefense = -1;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            if (TransportRules.atSea(world, unit)
                    || world.units().hitPoints(unit) <= 1 && !lethal(shooter, world.units().def(unit))) {
                continue;
            }
            long defense = defense(world, tile, unit);
            if (defense > bestDefense) {
                bestDefense = defense;
                best = unit;
            }
        }
        return best;
    }

    /** Защита юнита от выстрела в сотых: его защита с прибавками клетки; река не в счёт — через неё не идут. */
    private static long defense(World world, int tile, int unit) {
        return (long) world.units().def(unit).defense() * (100 + CombatRules.defenseBonusPercent(world, tile, tile, unit));
    }

    /**
     * Шанс одного выстрела юнита попасть по тому, кто примет его на клетке, в тысячных.
     *
     * @return 0..1000; -1 — ранить на клетке некого
     */
    public static int hitPermille(World world, int unit, int tile) {
        UnitDef def = world.units().def(unit);
        int victim = victim(world, def, tile);
        if (victim == World.NONE) {
            return -1;
        }
        long strength = def.bombard() * 100L;
        return (int) (strength * 1000 / (strength + defense(world, tile, victim)));
    }

    private static boolean hits(long strength, long defense, RandomGenerator random) {
        // Беззащитная цель поражается каждым выстрелом, не тратя случайных чисел.
        return defense <= 0 || random.nextDouble() * (strength + defense) < strength;
    }

    /**
     * Юнит обстреливает клетку.
     *
     * @param result что вышло; можно {@code null}
     * @return {@link Bombard#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Bombard bombard(World world, int unit, int tile, RandomGenerator random, Result result) {
        if (result != null) {
            result.clear();
        }
        Bombard verdict = canBombard(world, unit, tile);
        if (verdict == Bombard.OK) {
            volley(world, unit, tile, random, result);
        }
        return verdict;
    }

    /**
     * Сам обстрел, без проверки, может ли юнит стрелять: им же бомбит самолёт ({@link AirRules#bomb}).
     * Клетка должна быть целью ({@link #targetOwner}).
     */
    static void volley(World world, int unit, int tile, RandomGenerator random, Result result) {
        UnitDef def = world.units().def(unit);
        int owner = world.units().owner(unit);
        DiplomacyRules.provoke(world, owner, targetOwner(world, owner, tile));
        BombardParams params = world.rules().bombard();
        long strength = def.bombard() * 100L;
        int shots = Math.max(1, def.rateOfFire());
        int unitHits = 0;
        int citizens = 0;
        int buildings = 0;
        int improvements = 0;
        // Убитых сообщаем правилам победы в самом конце: выбывание державы стирает её юниты и города.
        int[] killed = new int[shots * 2];
        int kills = 0;
        for (int shot = 0; shot < shots; shot++) {
            int victim = victim(world, def, tile);
            int city = world.cityAt(tile);
            if (victim != World.NONE) {
                if (!hits(strength, defense(world, tile, victim), random)) {
                    continue;
                }
                unitHits++;
                int left = world.units().hitPoints(victim) - 1;
                if (left <= 0) {
                    killed[kills * 2] = world.units().owner(victim);
                    killed[kills * 2 + 1] = world.units().type(victim);
                    kills++;
                    world.removeUnit(victim);
                    continue;
                }
                world.units().setHitPoints(victim, left);
                // В поле попадание выбивает из укрытия; в городе юнит остаётся укреплённым.
                if (city == World.NONE && world.units().order(victim) == UnitOrder.FORTIFY.ordinal()) {
                    UnitRules.wake(world, victim);
                }
            } else if (city != World.NONE && world.cities().owner(city) != owner) {
                if (random.nextInt(2) == 0) {
                    if (params.citizens() && world.cities().population(city) > 1
                            && hits(strength, params.citizenDefense() * 100L, random)) {
                        world.cities().setPopulation(city, world.cities().population(city) - 1);
                        CityWorkers.assignWorkers(world, city);
                        citizens++;
                    }
                } else if (params.buildings()) {
                    int building = randomBuilding(world, city, random);
                    if (building != World.NONE && hits(strength, params.buildingDefense() * 100L, random)) {
                        world.removeBuilding(city, building);
                        buildings++;
                    }
                }
            } else if (city == World.NONE && params.buildings()) {
                int before = world.tileImprovements(tile);
                int after = Job.bombed(before);
                if (after != before && world.tileOwner(tile) != owner && hits(strength,
                        params.buildingDefense() * (100L + world.map().defenseBonusPercent(tile)), random)) {
                    world.setTileImprovements(tile, after);
                    improvements++;
                }
            }
        }
        UnitRules.wake(world, unit);
        world.units().setMoves(unit, 0);
        boolean spent = def.tags().contains(TAG_ONE_SHOT);
        if (spent) {
            world.removeUnit(unit);
        }
        if (result != null) {
            result.shots = shots;
            result.unitHits = unitHits;
            result.unitsKilled = kills;
            result.citizens = citizens;
            result.buildings = buildings;
            result.improvements = improvements;
            result.spent = spent;
        }
        for (int i = 0; i < kills; i++) {
            VictoryRules.unitDefeated(world, owner, killed[i * 2], killed[i * 2 + 1]);
        }
    }

    /**
     * Случайная постройка города под выстрел. Дворец и великие чудеса выпасть могут, но не уничтожаются —
     * тогда, как и в городе без построек, выстрел пропадает.
     *
     * @return номер постройки; {@link World#NONE} — промах
     */
    private static int randomBuilding(World world, int city, RandomGenerator random) {
        int count = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            count += world.cities().hasBuilding(city, building) ? 1 : 0;
        }
        if (count == 0) {
            return World.NONE;
        }
        int pick = random.nextInt(count);
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.cities().hasBuilding(city, building) && pick-- == 0) {
                BuildingDef def = world.buildings().get(building);
                return def.tags().contains(BuildingDef.TAG_CAPITAL) || def.kind() == BuildingDef.Kind.WONDER
                        ? World.NONE : building;
            }
        }
        return World.NONE;
    }
}
