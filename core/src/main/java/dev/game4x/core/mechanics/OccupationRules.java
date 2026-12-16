package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.OccupationParams;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Захваченные города и чужие жители по Civ3 (числа — {@link OccupationParams}; формулы и их источники —
 * {@code docs/REFERENCE_CIV3_MECHANICS.md}):
 *
 * <ul>
 *   <li>сопротивление: взятый город помечается ({@link World#cityUnsettled}), и в конце хода каждый житель
 *       прежнего владельца начинает сопротивляться с шансом по отношению культур держав и формам правления
 *       ({@link #resistChance}); сопротивляющийся не работает и не ест, город с ними не ускоряет стройку;
 *       каждый юнит гарнизона за ход усмиряет не больше {@link OccupationParams#quelledPerUnit} — тех, кто
 *       не устоял;</li>
 *   <li>война с родиной: жители, с чьей державой владелец воюет, недовольны ({@link #aggrieved},
 *       {@link MoodRules});</li>
 *   <li>ассимиляция: с шансом формы правления владельца (у экспансионистов — вдвое большим) один чужой
 *       житель за ход становится своим;</li>
 *   <li>переход города: шанс за ход — {@code [(F + T) · Cc · H · (Cte / Cty) − G] / D}
 *       ({@link #flipPressure}, {@link #flipChance}); гарнизон не меньше давления исключает переход
 *       ({@link #safeGarrison}). Перешедший город теряет гарнизон.</li>
 * </ul>
 *
 * <p>Всё случайное — в {@link #endTurn}, явно переданным генератором; остальное — чистые функции от мира.
 */
public final class OccupationRules {

    /** В каких долях считается давление: сотые юнита гарнизона. */
    public static final int PRESSURE_SCALE = 100;
    /** В каких долях возвращается шанс перехода. */
    public static final int CHANCE_SCALE = 1_000_000;

    private OccupationRules() {
    }

    private static OccupationParams params(World world) {
        return world.rules().mood().occupation();
    }

    /** Общая культура державы: сумма по её городам. */
    public static long culture(World world, int player) {
        long sum = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            sum += world.cities().owner(city) == player ? world.cities().culture(city) : 0;
        }
        return sum;
    }

    /**
     * Гарнизон города для усмирения и против перехода: сухопутные юниты владельца с атакой или защитой.
     * Сила юнита не важна; корабли, авиация, поселенцы и рабочие не считаются.
     */
    public static int garrison(World world, int city) {
        int owner = world.cities().owner(city);
        int count = 0;
        for (int unit = world.units().firstAt(world.cities().tile(city)); unit != World.NONE; unit = world.units().next(unit)) {
            UnitDef def = world.units().def(unit);
            count += world.units().owner(unit) == owner && world.units().land(unit) && (def.attack() > 0 || def.defense() > 0)
                    ? 1 : 0;
        }
        return count;
    }

    /**
     * Шанс в процентах, что житель державы {@link World#cityResistNation} сопротивляется владельцу города:
     * по отношению культур держав и с поправкой за формы правления.
     *
     * @param keep {@code false} — начать сопротивляться при захвате; {@code true} — не сдаться, когда усмиряют
     */
    public static int resistChance(World world, int city, boolean keep) {
        OccupationParams params = params(world);
        int nation = world.cities().resistNation(city);
        if (!params.resistance() || nation == World.NONE) {
            return 0;
        }
        int owner = world.cities().owner(city);
        int step = params.step(culture(world, owner), culture(world, nation));
        int chance = keep ? params.keep(step) : params.resist(step);
        int government = world.players().playerGovernment(owner);
        if (government != World.NONE) {
            GovernmentDef def = world.rules().governments().get(government);
            chance += def.resistanceVs(world.players().playerGovernment(nation));
        }
        return Math.max(0, Math.min(100, chance));
    }

    /**
     * Сколько жителей города недовольны войной с родиной: чужие жители, не занятые сопротивлением, с чьей
     * державой владелец города воюет.
     */
    public static int aggrieved(World world, int city) {
        if (!params(world).motherCountry()) {
            return 0;
        }
        int owner = world.cities().owner(city);
        int count = 0;
        for (int nation = 0; nation < world.playerCount(); nation++) {
            if (nation != owner && world.diplomacy().atWar(owner, nation)) {
                count += world.cities().nationals(city, nation)
                        - (world.cities().resistNation(city) == nation ? world.cities().resisters(city) : 0);
            }
        }
        return count;
    }

    /**
     * Давление державы на чужой город, в сотых юнита гарнизона ({@link #PRESSURE_SCALE}):
     * {@code (F + T) · Cc · H · (Cte / Cty)}, где F — её жители в городе (сопротивляющиеся — дважды), T — клетки
     * рабочей округи города в её границах, Cc — 2, если она накопила в этом городе больше культуры, чем
     * владелец, H — 2 при беспорядках и ½ при празднике, Cte / Cty — отношение общих культур держав.
     */
    public static long flipPressure(World world, int city, int rival) {
        int owner = world.cities().owner(city);
        if (params(world).flipDistance() <= 0 || rival == owner || rival >= world.playerCount()
                || !world.playerAlive(rival)) {
            return 0;
        }
        int foreign = world.cities().nationals(city, rival)
                + (world.cities().resistNation(city) == rival ? world.cities().resisters(city) : 0);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        for (int i = 0; i < count; i++) {
            foreign += world.tileOwner(area[i]) == rival ? 1 : 0;
        }
        if (foreign == 0) {
            return 0;
        }
        long theirs = culture(world, rival);
        long ours = Math.max(1, culture(world, owner));
        int local = world.cities().pastCulture(city, rival) > world.cities().culture(city) ? 2 : 1;
        // Настроение удваивает или делит давление пополам: считаем в половинах.
        int halves = MoodRules.disorder(world, city) ? 4 : MoodRules.celebrating(world, city) ? 1 : 2;
        return foreign * local * halves * theirs * PRESSURE_SCALE / (2 * ours);
    }

    /**
     * Знаменатель шанса перехода к державе: {@link OccupationParams#flipDistance}, умноженный на отношение
     * расстояний от города до её столицы и до столицы владельца (не больше чем в
     * {@link OccupationParams#flipSpread} раз в любую сторону): чем ближе чужая столица, тем он меньше.
     */
    public static long flipDivisor(World world, int city, int rival) {
        OccupationParams params = params(world);
        int ownCapital = DiplomacyRules.capital(world, world.cities().owner(city));
        int theirCapital = DiplomacyRules.capital(world, rival);
        long base = params.flipDistance();
        if (ownCapital == World.NONE || theirCapital == World.NONE) {
            return base;
        }
        GridTopology grid = world.map().grid();
        int tile = world.cities().tile(city);
        long own = Math.max(1, grid.distance(tile, world.cities().tile(ownCapital)));
        long their = Math.max(1, grid.distance(tile, world.cities().tile(theirCapital)));
        long divisor = base * their / own;
        return Math.max(Math.max(1, base / params.flipSpread()), Math.min(base * params.flipSpread(), divisor));
    }

    /**
     * Шанс, что город в этот ход перейдёт к державе, в миллионных ({@link #CHANCE_SCALE}); столица не
     * переходит никогда.
     */
    public static int flipChance(World world, int city, int rival) {
        if (world.cities().isCapital(city)) {
            return 0;
        }
        long pressure = flipPressure(world, city, rival) - (long) garrison(world, city) * PRESSURE_SCALE;
        if (pressure <= 0) {
            return 0;
        }
        return (int) Math.min(CHANCE_SCALE, pressure * (CHANCE_SCALE / PRESSURE_SCALE) / flipDivisor(world, city, rival));
    }

    /** Наибольший шанс перехода города среди всех держав, в миллионных. */
    public static int flipRisk(World world, int city) {
        int worst = 0;
        for (int rival = 0; rival < world.playerCount(); rival++) {
            worst = Math.max(worst, flipChance(world, city, rival));
        }
        return worst;
    }

    /** Гарнизон, при котором город не перейдёт ни к кому: наибольшее давление, округлённое вверх. */
    public static int safeGarrison(World world, int city) {
        if (world.cities().isCapital(city)) {
            return 0;
        }
        long worst = 0;
        for (int rival = 0; rival < world.playerCount(); rival++) {
            worst = Math.max(worst, flipPressure(world, city, rival));
        }
        return (int) Math.min(Integer.MAX_VALUE, (worst + PRESSURE_SCALE - 1) / PRESSURE_SCALE);
    }

    /**
     * Гарнизон, при котором шанс перехода города за ход не выше заданного (в миллионных): полная защита
     * ({@link #safeGarrison}) пограничному городу обходится дорого, а малый риск терпим.
     */
    public static int garrisonFor(World world, int city, int maxChance) {
        if (world.cities().isCapital(city)) {
            return 0;
        }
        long worst = 0;
        for (int rival = 0; rival < world.playerCount(); rival++) {
            long pressure = flipPressure(world, city, rival);
            if (pressure > 0) {
                // Давление, которое при таком знаменателе даёт ровно допустимый шанс, гарнизону можно не покрывать.
                long tolerated = maxChance * flipDivisor(world, city, rival) / (CHANCE_SCALE / PRESSURE_SCALE);
                worst = Math.max(worst, pressure - tolerated);
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, (worst + PRESSURE_SCALE - 1) / PRESSURE_SCALE);
    }

    /**
     * Конец хода: во взятых в этом ходу городах жители решают, сопротивляться ли; гарнизоны усмиряют; чужие
     * жители ассимилируются; города переходят к соперникам. Звать после {@link UnitRules#endTurn}.
     */
    public static void endTurn(World world, RandomGenerator random) {
        OccupationParams params = params(world);
        if (!params.active() && world.rules().governments().isEmpty()) {
            return;
        }
        for (int city = 0; city < world.cities().count(); city++) {
            resist(world, city, params, random);
            assimilate(world, city, random);
            // Последним: переход меняет владельца города.
            flip(world, city, params, random);
        }
    }

    /**
     * Жители только что взятого города ({@link World#cityUnsettled}) решают, сопротивляться ли, — сразу, не
     * дожидаясь конца хода: так клиент узнаёт о сопротивлении в миг захвата, как в оригинале. Для уже
     * решившего города ничего не делает.
     *
     * @return сколько жителей сопротивляется
     */
    public static int settle(World world, int city, RandomGenerator random) {
        int nation = world.cities().resistNation(city);
        if (nation == World.NONE || !world.cities().unsettled(city)) {
            return world.cities().resisters(city);
        }
        int chance = resistChance(world, city, false);
        int resisters = 0;
        for (int citizen = world.cities().nationals(city, nation); citizen > 0; citizen--) {
            resisters += random.nextInt(100) < chance ? 1 : 0;
        }
        world.cities().setResistance(city, resisters > 0 ? nation : World.NONE, resisters, false);
        CityWorkers.assignWorkers(world, city);
        return resisters;
    }

    private static void resist(World world, int city, OccupationParams params, RandomGenerator random) {
        int nation = world.cities().resistNation(city);
        if (nation == World.NONE) {
            return;
        }
        if (world.cities().unsettled(city)) {
            settle(world, city, random);
            return;
        }
        int resisters = world.cities().resisters(city);
        int chance = resistChance(world, city, true);
        for (int tries = Math.min(resisters, garrison(world, city) * params.quelledPerUnit()); tries > 0; tries--) {
            resisters -= random.nextInt(100) < chance ? 0 : 1;
        }
        world.cities().setResistance(city, resisters > 0 ? nation : World.NONE, resisters, false);
        CityWorkers.assignWorkers(world, city);
    }

    /**
     * Шанс в процентах, что за ход один чужой житель города этой державы станет своим: число её формы
     * правления, у экспансионистов ({@link CivDef#EXPANSIONIST}) — вдвое больше.
     */
    public static int assimilationChance(World world, int player) {
        int government = world.players().playerGovernment(player);
        int chance = government == World.NONE ? 0 : world.rules().governments().get(government).assimilation();
        CivDef civ = world.players().playerCiv(player);
        return Math.min(100, civ != null && civ.traits().contains(CivDef.EXPANSIONIST) ? chance * 2 : chance);
    }

    private static void assimilate(World world, int city, RandomGenerator random) {
        int owner = world.cities().owner(city);
        int chance = assimilationChance(world, owner);
        if (chance <= 0) {
            return;
        }
        // Своим становится житель самой многочисленной чужой державы; сопротивляющиеся не в счёт.
        int from = World.NONE;
        int most = 0;
        for (int nation = 0; nation <= world.playerCount(); nation++) {
            int count = nation == owner ? 0 : world.cities().nationals(city, nation)
                    - (world.cities().resistNation(city) == nation ? world.cities().resisters(city) : 0);
            if (count > most) {
                most = count;
                from = nation;
            }
        }
        if (from != World.NONE && random.nextInt(100) < chance) {
            world.cities().assimilate(city, from);
        }
    }

    private static void flip(World world, int city, OccupationParams params, RandomGenerator random) {
        if (params.flipDistance() <= 0) {
            return;
        }
        for (int rival = 0; rival < world.playerCount(); rival++) {
            int chance = flipChance(world, city, rival);
            if (chance > 0 && random.nextInt(CHANCE_SCALE) < chance) {
                CityTransfer.defect(world, city, rival);
                return;
            }
        }
    }
}
