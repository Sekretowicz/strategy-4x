package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BombardParams;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.mechanics.BombardRules.Bombard;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Авиация по Civ3: самолёт стоит на базе и по карте не ходит — он перелетает с базы на базу
 * ({@link #rebase}). База — свой город или аэродром ({@link Job#AIRFIELD}) на своей или ничьей клетке
 * ({@link #base}); кроме баз самолёт садится на свой авианосец с местом ({@link #canLand},
 * {@link TransportRules#carrierFor}) и ходит вместе с ним.
 *
 * <p>Задания — одно за ход, в радиусе действия ({@link UnitDef#range()}):
 * <ul>
 *   <li><b>Бомбёжка</b> ({@link #bomb}, метка {@link #TAG_BOMBS}) — обстрел клетки по правилам
 *       {@link BombardRules}, но до цели самолёт проходит три проверки по порядку: дежурный истребитель
 *       врага, зенитная батарея города, юниты ПВО на клетке цели.</li>
 *   <li><b>Дежурство</b> ({@link #patrol}, метка {@link #TAG_INTERCEPTS}, приказ {@link UnitOrder#INTERCEPT}) —
 *       истребитель перехватывает бомбёжки по клеткам в половине своего радиуса: раз за ход, с шансом из
 *       правил ({@link BombardParams#interceptPercent()}; по невидимке — свой), бой насмерть — атака
 *       истребителя против защиты бомбящего без прибавок. Перехваченный не бомбит, даже победив.</li>
 * </ul>
 * Батарея ({@link Stat#AIR_DEFENSE}) срабатывает с тем же шансом и сбивает с шансом {@code S / (S + D)};
 * уцелевший всё равно теряет вылет. Юниты ПВО ({@link UnitDef#airDefense()}) стреляют всегда, не больше
 * {@link BombardParams#flakUnits()} и по разу: каждый сбивает с шансом {@code a / (a + D)}, где {@code a} —
 * число типа, делённое на {@link BombardParams#flakDivisor()}.
 *
 * <p>Нет: точной бомбёжки, разведки, переброски войск по воздуху. Наше там, где источники молчат: кто из
 * дежурных перехватывает (у нас — сильнейший в атаке, один бросок на вылет), кто из юнитов ПВО стреляет,
 * когда их больше предела (сильнейшие), и чьи истребители вступаются (любого, кто воюет с бомбящим).
 */
public final class AirRules {

    /** Почему самолёт не может перелететь на клетку; {@link #OK} — может. */
    public enum Rebase {
        OK,
        /** Такого юнита нет или он не летает. */
        NOT_AIR,
        /** В этом ходу самолёт уже летал. */
        NO_MOVES,
        /** Он и так здесь. */
        HERE,
        /** Сесть некуда: ни города игрока, ни доступного ему аэродрома, ни его авианосца с местом. */
        NO_BASE,
        /** База дальше, чем самолёт перелетает за раз ({@link UnitDef#rebase}). */
        TOO_FAR
    }

    /** Самолёт летает бомбить (задание «bombing»). */
    public static final String TAG_BOMBS = "air_bombing";
    /** Самолёт дежурит и перехватывает чужие бомбёжки (задание «air superiority»). */
    public static final String TAG_INTERCEPTS = "air_intercept";
    /** Невидимка: перехватить его труднее. */
    public static final String TAG_STEALTH = "stealth";

    /** Чем кончился вылет на бомбёжку; заполняет {@link #bomb}. */
    public static final class Sortie {
        /** До цели долетел. */
        public static final int NOTHING = 0;
        /** Вылет сорван дежурным истребителем. */
        public static final int INTERCEPTOR = 1;
        /** Вылет сорван зенитной батареей города. */
        public static final int BATTERY = 2;
        /** Самолёт сбит юнитами ПВО на клетке цели. */
        public static final int FLAK = 3;

        /** Что сорвало вылет: {@link #NOTHING}, {@link #INTERCEPTOR}, {@link #BATTERY} или {@link #FLAK}. */
        public int stopped;
        /** Самолёт погиб. */
        public boolean shotDown;
        /** Перехватчик погиб в бою с самолётом. */
        public boolean interceptorLost;
        /** Чей был перехватчик и какого типа (номер в {@code World.unitTypes()}); смысл — при перехвате. */
        public int interceptorOwner;
        public int interceptorType;
        /**
         * Бой с перехватчиком для сцены клиента: номер перехватчика (погибшего уже нет в мире), его клетка,
         * здоровье обоих до боя, число раундов и бит на раунд — единица, если раунд за самолётом.
         */
        public int interceptor;
        public int interceptorTile;
        public int interceptorHp;
        public int planeHp;
        public int rounds;
        public long planeWon;
        /** Что сделали бомбы; пусто, если вылет сорван. */
        public final BombardRules.Result strike = new BombardRules.Result();

        void clear() {
            stopped = NOTHING;
            shotDown = false;
            interceptorLost = false;
            interceptorOwner = World.NONE;
            interceptorType = World.NONE;
            interceptor = World.NONE;
            interceptorTile = World.NONE;
            interceptorHp = 0;
            planeHp = 0;
            rounds = 0;
            planeWon = 0;
            strike.clear();
        }
    }

    private AirRules() {
    }

    /** Летает ли юнит этого типа бомбить: самолёт с заданием, силой обстрела и радиусом действия. */
    public static boolean bomber(UnitDef def) {
        return def.bombard() > 0 && def.range() > 0 && def.tags().contains(UnitRules.TAG_AIR)
                && def.tags().contains(TAG_BOMBS);
    }

    /** Перехватывает ли юнит этого типа: самолёт с заданием, атакой и радиусом действия. */
    public static boolean fighter(UnitDef def) {
        return def.attack() > 0 && def.range() > 0 && def.tags().contains(UnitRules.TAG_AIR)
                && def.tags().contains(TAG_INTERCEPTS);
    }

    /**
     * На сколько клеток от своей базы истребитель этого типа перехватывает: весь радиус действия (решение пользователя
     * от 2026-11-10; прежде — половина, по непроверенному конспекту форумов в {@code REFERENCE_CIV3_MECHANICS.md}).
     */
    public static int interceptRange(UnitDef def) {
        return def.range();
    }

    /** Может ли самолёт сейчас бомбить клетку; причины отказа — те же, что у обстрела. */
    public static Bombard canBomb(World world, int unit, int tile) {
        if (!world.units().exists(unit)) {
            return Bombard.NO_UNIT;
        }
        UnitDef def = world.units().def(unit);
        if (!bomber(def)) {
            return Bombard.CANNOT;
        }
        if (world.units().moves(unit) <= 0) {
            return Bombard.NO_MOVES;
        }
        int distance = world.map().grid().distance(world.units().tile(unit), tile);
        if (distance < 1 || distance > def.range()) {
            return Bombard.TOO_FAR;
        }
        int owner = world.units().owner(unit);
        int target = BombardRules.targetOwner(world, owner, tile);
        if (target == World.NONE) {
            return Bombard.NO_TARGET;
        }
        return DiplomacyRules.lockedPeace(world, owner, target) ? Bombard.ALLY : Bombard.OK;
    }

    /** Дежурит ли юнит: стоит с приказом перехватывать. */
    public static boolean patrolling(World world, int unit) {
        return world.units().exists(unit) && world.units().order(unit) == UnitOrder.INTERCEPT.ordinal();
    }

    /**
     * Истребитель встаёт на дежурство и стоит на нём из хода в ход, пока его не разбудят или не пошлют на
     * другое задание. Перехватывает он, только пока у него есть ход: раз за ход.
     *
     * @return {@code false} — такого юнита нет или он не перехватчик
     */
    public static boolean patrol(World world, int unit) {
        if (!world.units().exists(unit) || !fighter(world.units().def(unit))) {
            return false;
        }
        world.units().setJob(unit, 0);
        world.units().setOrder(unit, UnitOrder.INTERCEPT.ordinal(), World.NONE, 0);
        return true;
    }

    /**
     * Кто перехватит самолёт игрока над клеткой: дежурный истребитель того, кто с игроком воюет, с ходом и
     * клеткой в половине своего радиуса; из нескольких — сильнейший в атаке, при равенстве — с меньшим номером.
     *
     * @return номер юнита; {@link World#NONE} — перехватывать некому
     */
    public static int interceptor(World world, int player, int tile) {
        int best = World.NONE;
        int bestPower = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().order(unit) != UnitOrder.INTERCEPT.ordinal()
                    || world.units().moves(unit) <= 0 || world.units().owner(unit) == player) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            if (!fighter(def) || !DiplomacyRules.atWar(world, player, world.units().owner(unit))
                    || world.map().grid().distance(world.units().tile(unit), tile) > interceptRange(def)) {
                continue;
            }
            int power = CombatRules.attackPower(world, unit);
            if (power > bestPower) {
                bestPower = power;
                best = unit;
            }
        }
        return best;
    }

    /** Сила зенитных батарей города: сумма {@link Stat#AIR_DEFENSE} его построек. */
    public static int battery(World world, int city) {
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            if (!world.cities().hasBuilding(city, building)) {
                continue;
            }
            BuildingDef def = world.buildings().get(building);
            for (Modifier modifier : def.modifiers()) {
                if (modifier.stat() == Stat.AIR_DEFENSE) {
                    sum += modifier.flat();
                }
            }
        }
        return sum;
    }

    /**
     * Шанс юнитов ПВО клетки сбить самолёт этого типа, в тысячных: {@code 1 − Π D / (D + a)} по сильнейшим
     * юнитам ПВО клетки, не больше предела из правил. Груз кораблей в море не стреляет.
     */
    public static int flakPermille(World world, UnitDef plane, int tile) {
        BombardParams params = world.rules().bombard();
        double survive = 1;
        long used = 0;
        for (int shot = 0; shot < params.flakUnits(); shot++) {
            int gun = nextGun(world, tile, used);
            if (gun == World.NONE) {
                break;
            }
            used |= 1L << position(world, tile, gun);
            double strength = (double) world.units().def(gun).airDefense() / params.flakDivisor();
            survive *= plane.defense() / (plane.defense() + strength);
        }
        return (int) Math.round((1 - survive) * 1000);
    }

    /** Сильнейший юнит ПВО клетки из ещё не стрелявших ({@code used} — биты мест в стопке). */
    private static int nextGun(World world, int tile, long used) {
        int best = World.NONE;
        int bestDefense = 0;
        int place = 0;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit), place++) {
            if (place < Long.SIZE && (used >>> place & 1) != 0 || TransportRules.atSea(world, unit)) {
                continue;
            }
            int defense = world.units().def(unit).airDefense();
            if (defense > bestDefense) {
                bestDefense = defense;
                best = unit;
            }
        }
        return best;
    }

    private static int position(World world, int tile, int target) {
        int place = 0;
        for (int unit = world.units().firstAt(tile); unit != target; unit = world.units().next(unit)) {
            place++;
        }
        return Math.min(place, Long.SIZE - 1);
    }

    private static boolean hits(double strength, double defense, RandomGenerator random) {
        return defense <= 0 || random.nextDouble() * (strength + defense) < strength;
    }

    /**
     * Самолёт летит бомбить клетку. Вылет тратит ход, чем бы ни кончился; бомбёжка того, с кем мир, —
     * объявление войны.
     *
     * @param sortie что вышло; можно {@code null}
     * @return {@link Bombard#OK} — вылет состоялся (цел ли самолёт — {@link World#unitExists}); иначе причина
     *         отказа, и ничего не меняется
     */
    public static Bombard bomb(World world, int unit, int tile, RandomGenerator random, Sortie sortie) {
        if (sortie != null) {
            sortie.clear();
        }
        Bombard verdict = canBomb(world, unit, tile);
        if (verdict != Bombard.OK) {
            return verdict;
        }
        UnitDef def = world.units().def(unit);
        int owner = world.units().owner(unit);
        int type = world.units().type(unit);
        int defender = BombardRules.targetOwner(world, owner, tile);
        DiplomacyRules.provoke(world, owner, defender);
        UnitRules.wake(world, unit);
        world.units().setMoves(unit, 0);
        BombardParams params = world.rules().bombard();
        int percent = def.tags().contains(TAG_STEALTH) ? params.stealthInterceptPercent() : params.interceptPercent();

        // 1. Дежурный истребитель: один бросок на вылет, потом бой насмерть.
        int fighter = interceptor(world, owner, tile);
        if (fighter != World.NONE && random.nextInt(100) < percent) {
            int fighterOwner = world.units().owner(fighter);
            int fighterType = world.units().type(fighter);
            double attack = world.units().def(fighter).attack();
            double defense = def.defense();
            int fighterHp = world.units().hitPoints(fighter);
            int planeHp = world.units().hitPoints(unit);
            if (sortie != null) {
                sortie.interceptor = fighter;
                sortie.interceptorTile = world.units().tile(fighter);
                sortie.interceptorHp = fighterHp;
                sortie.planeHp = planeHp;
            }
            int rounds = 0;
            long planeWon = 0;
            while (fighterHp > 0 && planeHp > 0) {
                if (hits(attack, defense, random)) {
                    planeHp--;
                } else {
                    fighterHp--;
                    planeWon |= rounds < Long.SIZE ? 1L << rounds : 0;
                }
                rounds++;
            }
            if (sortie != null) {
                sortie.rounds = Math.min(rounds, Long.SIZE);
                sortie.planeWon = planeWon;
                sortie.stopped = Sortie.INTERCEPTOR;
                sortie.shotDown = planeHp <= 0;
                sortie.interceptorLost = fighterHp <= 0;
                sortie.interceptorOwner = fighterOwner;
                sortie.interceptorType = fighterType;
            }
            if (planeHp <= 0) {
                world.removeUnit(unit);
                world.units().setHitPoints(fighter, fighterHp);
                world.units().setMoves(fighter, 0);
                CombatRules.promote(world, fighter, random);
                VictoryRules.unitDefeated(world, fighterOwner, owner, type);
            } else {
                world.removeUnit(fighter);
                world.units().setHitPoints(unit, planeHp);
                CombatRules.promote(world, unit, random);
                VictoryRules.unitDefeated(world, owner, fighterOwner, fighterType);
            }
            return Bombard.OK;
        }

        // 2. Зенитная батарея города: срабатывает с тем же шансом; уцелевший всё равно теряет вылет.
        int city = world.cityAt(tile);
        int battery = city == World.NONE || world.cities().owner(city) == owner ? 0 : battery(world, city);
        if (battery > 0 && random.nextInt(100) < percent) {
            boolean down = hits(battery, def.defense(), random);
            if (sortie != null) {
                sortie.stopped = Sortie.BATTERY;
                sortie.shotDown = down;
            }
            if (down) {
                world.removeUnit(unit);
                VictoryRules.unitDefeated(world, world.cities().owner(city), owner, type);
            }
            return Bombard.OK;
        }

        // 3. Юниты ПВО на клетке цели: сильнейшие, каждый по разу, без шанса срабатывания.
        long used = 0;
        for (int shot = 0; shot < params.flakUnits(); shot++) {
            int gun = nextGun(world, tile, used);
            if (gun == World.NONE) {
                break;
            }
            used |= 1L << position(world, tile, gun);
            if (hits((double) world.units().def(gun).airDefense() / params.flakDivisor(), def.defense(), random)) {
                int gunOwner = world.units().owner(gun);
                if (sortie != null) {
                    sortie.stopped = Sortie.FLAK;
                    sortie.shotDown = true;
                }
                world.removeUnit(unit);
                VictoryRules.unitDefeated(world, gunOwner, owner, type);
                return Bombard.OK;
            }
        }

        BombardRules.volley(world, unit, tile, random, sortie == null ? null : sortie.strike);
        return Bombard.OK;
    }

    /**
     * Может ли авиация игрока стоять на клетке: там его город или аэродром на его либо ничьей земле, не
     * занятый чужими юнитами.
     */
    public static boolean base(World world, int player, int tile) {
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            return world.cities().owner(city) == player;
        }
        if (!Job.AIRFIELD.in(world.tileImprovements(tile))) {
            return false;
        }
        int owner = world.tileOwner(tile);
        int first = world.units().firstAt(tile);
        return (owner == World.NONE || owner == player) && (first == World.NONE || world.units().owner(first) == player);
    }

    /**
     * Может ли самолёт стоять на клетке: там база его владельца, его авианосец со свободным местом или
     * авианосец, на котором он уже стоит.
     */
    public static boolean canLand(World world, int unit, int tile) {
        int deck = world.units().carrier(unit);
        return base(world, world.units().owner(unit), tile)
                || deck != World.NONE && world.units().tile(deck) == tile
                || TransportRules.carrierFor(world, unit, tile) != World.NONE;
    }

    public static Rebase canRebase(World world, int unit, int tile) {
        if (!world.units().exists(unit) || !world.units().air(unit)) {
            return Rebase.NOT_AIR;
        }
        if (world.units().tile(unit) == tile) {
            return Rebase.HERE;
        }
        if (world.units().moves(unit) <= 0) {
            return Rebase.NO_MOVES;
        }
        if (!base(world, world.units().owner(unit), tile) && TransportRules.carrierFor(world, unit, tile) == World.NONE) {
            return Rebase.NO_BASE;
        }
        return world.map().grid().distance(world.units().tile(unit), tile) > world.units().def(unit).rebase()
                ? Rebase.TOO_FAR : Rebase.OK;
    }

    /**
     * Самолёт перелетает на другую базу или на авианосец и в этом ходу больше не летает.
     *
     * @return {@link Rebase#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Rebase rebase(World world, int unit, int tile) {
        Rebase verdict = canRebase(world, unit, tile);
        if (verdict == Rebase.OK) {
            UnitRules.wake(world, unit);
            TransportRules.relocate(world, unit, tile);
            world.units().setMoves(unit, 0);
        }
        return verdict;
    }
}
