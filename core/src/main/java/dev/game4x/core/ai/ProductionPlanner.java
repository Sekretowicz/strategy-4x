package dev.game4x.core.ai;

import dev.game4x.core.data.BuildFocus;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.MoodRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

import java.util.Set;

/**
 * Что ИИ строит в городе — набросок. У каждого, что город может строить, есть нужда (0–100: защитник
 * пустому городу нужнее всего) и род ({@link BuildFocus}); нужда умножается на пристрастие
 * цивилизации ({@link CivDef#buildOften}, {@link CivDef#buildNever}) и уценивается сроком постройки.
 *
 * <p>Порядок в молодом городе: самый дешёвый страж; потом всё остальное, пока город растёт; когда
 * он может отдать жителей, не пересохнув ({@link GrowthPlan}), и есть куда селиться — второй страж
 * в провожатые и за ним поселенец. Кто из юнитов страж, поселенец, рабочий — говорит {@link UnitRole}.
 *
 * <p>Нужда в постройке считается по тому, что постройка городу даёт: проценты — от нынешнего урожая
 * города, прибавки клеткам — по числу подходящих клеток округи, довольные лица — по числу жителей,
 * которых они успокоят (недовольных и снятых с клеток в развлекатели). Кораблей, авиации, разведчиков и
 * орудий ИИ пока не строит: пользоваться ими он не умеет.
 */
public final class ProductionPlanner {

    /** Выбор города: тип юнита или постройка; другое — {@link World#NONE}. Оба пусты — строить нечего. */
    public record Choice(int unitType, int building) {

        public static final Choice NOTHING = new Choice(World.NONE, World.NONE);
    }

    /** Нужда в защитнике у города без защитников; такую нужду «build never» не отменяет. */
    private static final int URGENT = 100;
    /** Нужда в провожатом для поселенца, которого город готов строить. */
    private static final int NEED_ESCORT = 90;
    private static final int NEED_SECOND_DEFENDER = 15;
    private static final int NEED_SECOND_DEFENDER_BIG = 40;
    private static final int NEED_SETTLER = 80;
    private static final int NEED_WORKER = 60;
    private static final int NEED_ATTACKER = 20;
    /** На столько процентов «build often» поднимает нужду. */
    private static final int OFTEN_PERCENT = 150;
    /** Нужда в постройке ради настроения: в спокойном городе, за первого и каждого следующего успокоенного. */
    private static final int NEED_CALM_SPARE = 5;
    private static final int NEED_CALM = 25;
    private static final int NEED_CALM_EACH = 20;
    private static final int NEED_CALM_MOST = 90;
    /** Срок, за который цена ожидания удваивается: нужда делится на {@code 1 + ходы / это}. */
    private static final int PATIENCE_TURNS = 20;
    /** На сколько шагов от города искать место под новый город, решая, нужен ли поселенец. */
    private static final int SETTLE_RADIUS = 7;

    private ProductionPlanner() {
    }

    /**
     * Город берётся за то, что выбрал планировщик. Начатое больше чем наполовину не бросает.
     *
     * @return изменилось ли производство
     */
    public static boolean apply(World world, int city, CitySites sites) {
        int cost = CityRules.buildCost(world, city);
        if (cost > 0 && world.cityShieldStock(city) * 2 >= cost && allowed(world, city)) {
            return false;
        }
        Choice choice = choose(world, city, sites);
        if (choice.building() != World.NONE) {
            return world.cityConstruction(city) != choice.building()
                    && BuildingRules.setConstruction(world, city, choice.building());
        }
        if (choice.unitType() == World.NONE) {
            return false;
        }
        return world.cityBuild(city) != choice.unitType() && CityRules.setProduction(world, city, choice.unitType());
    }

    /** Можно ли городу и дальше строить то, что он строит. */
    private static boolean allowed(World world, int city) {
        int construction = world.cityConstruction(city);
        return construction != World.NONE
                ? BuildingRules.canConstruct(world, city, construction) == BuildingRules.Construct.OK
                : CityRules.canBuild(world, city, world.cityBuild(city)) == CityRules.Build.OK;
    }

    /**
     * Что городу строить.
     *
     * @param sites оценка мест под города этого игрока: по ней решается, нужен ли поселенец
     */
    public static Choice choose(World world, int city, CitySites sites) {
        int owner = world.cityOwner(city);
        CivDef civ = world.playerCiv(owner);
        Set<BuildFocus> often = civ == null ? Set.of() : civ.buildOften();
        Set<BuildFocus> never = civ == null ? Set.of() : civ.buildNever();
        int stock = world.cityShieldStock(city);
        int shields = CityRules.cityShields(world, city);
        int population = world.cityPopulation(city);

        // Что у игрока уже есть и что уже строится в других городах.
        int tile = world.cityTile(city);
        int settlers = 0;
        int workers = 0;
        int defenders = 0;
        boolean waiting = false;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != owner) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            if (def.tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                settlers++;
                // Поселенец, который стоит в городе, ждёт провожатого.
                waiting |= world.unitTile(unit) == tile;
            } else if (WorkerPlanner.isWorker(world, unit)) {
                workers++;
            } else if (world.unitTile(unit) == tile && UnitRole.garrison(def)) {
                defenders++;
            }
        }
        int cities = 0;
        for (int other = 0; other < world.cityCount(); other++) {
            if (world.cityOwner(other) != owner) {
                continue;
            }
            cities++;
            int build = world.cityBuild(other);
            if (other != city && world.cityConstruction(other) == World.NONE && build != World.NONE) {
                UnitDef def = world.unitTypes().get(build);
                settlers += def.tags().contains(UnitRules.TAG_FOUNDS_CITY) ? 1 : 0;
                workers += !def.tags().contains(UnitRules.TAG_FOUNDS_CITY) && UnitRole.TERRAFORM.of(def) ? 1 : 0;
            }
        }

        int best = World.NONE;
        boolean bestIsBuilding = false;
        long bestScore = 0;
        // От каждой роли в спор идёт один тип: самый дешёвый страж, поселенец и рабочий, сильнейший нападающий.
        int guard = World.NONE;
        int attacker = World.NONE;
        int settler = World.NONE;
        int worker = World.NONE;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            if (CityRules.canBuild(world, city, type) != CityRules.Build.OK) {
                continue;
            }
            UnitDef def = world.unitTypes().get(type);
            if (UnitRole.garrison(def) && (guard == World.NONE || cheaperGuard(def, world.unitTypes().get(guard)))) {
                guard = type;
            }
            if (UnitRole.OFFENSE.of(def) && land(def) && def.attack() > 0 && (attacker == World.NONE
                    || stronger(def, world.unitTypes().get(attacker)))) {
                attacker = type;
            }
            if (UnitRole.SETTLE.of(def) && def.tags().contains(UnitRules.TAG_FOUNDS_CITY) && land(def)
                    && (settler == World.NONE || def.cost() < world.unitTypes().get(settler).cost())) {
                settler = type;
            }
            if (UnitRole.TERRAFORM.of(def) && land(def)
                    && (worker == World.NONE || def.cost() < world.unitTypes().get(worker).cost())) {
                worker = type;
            }
        }
        // Поселенец нужен, когда есть куда селиться и город может отдать жителей, не пересохнув.
        boolean settle = settler != World.NONE && !never.contains(BuildFocus.SETTLERS)
                && settlers < 1 + cities / 2 && sites.anyNear(tile, SETTLE_RADIUS)
                && GrowthPlan.ready(world, city, settler);
        int[] types = {guard, settler, worker, attacker};
        BuildFocus[] focuses = {BuildFocus.DEFENSE, BuildFocus.SETTLERS, BuildFocus.WORKERS, BuildFocus.OFFENSE};
        int[] needs = {
                // Пустому городу страж нужнее всего; второй — провожатый поселенцу, который вот-вот выйдет.
                defenders == 0 ? URGENT : defenders > 1 ? 0 : settle || waiting ? NEED_ESCORT
                        : population > world.rules().townMaxSize() ? NEED_SECOND_DEFENDER_BIG : NEED_SECOND_DEFENDER,
                // Из незащищённого города поселенец не выходит: нужны страж городу и провожатый ему.
                settle && defenders > 1 ? NEED_SETTLER : 0,
                defenders > 0 && workers < cities && worker != World.NONE && GrowthPlan.ready(world, city, worker)
                        ? NEED_WORKER : 0,
                attacker == guard || defenders == 0 ? 0 : NEED_ATTACKER};
        for (int i = 0; i < types.length; i++) {
            if (types[i] == World.NONE) {
                continue;
            }
            long score = score(needs[i], focuses[i], often, never,
                    CityRules.turnsToBuild(world.unitTypes().get(types[i]).cost(), stock, shields));
            if (score > bestScore) {
                bestScore = score;
                best = types[i];
            }
        }
        for (int building = 0; building < world.buildings().size(); building++) {
            if (BuildingRules.canConstruct(world, city, building) != BuildingRules.Construct.OK) {
                continue;
            }
            BuildingDef def = world.buildings().get(building);
            int packed = buildingNeed(world, city, building);
            long score = score(packed >>> 4, BuildFocus.values()[packed & 0xF], often, never,
                    CityRules.turnsToBuild(def.cost(), stock, shields));
            if (score > bestScore) {
                bestScore = score;
                best = building;
                bestIsBuilding = true;
            }
        }
        if (best == World.NONE) {
            // Ни в чём нет нужды или город не даёт щитов: то же, что выбрали бы правила.
            int fallback = CityRules.defaultProduction(world, city);
            return fallback == World.NONE ? Choice.NOTHING : new Choice(fallback, World.NONE);
        }
        return bestIsBuilding ? new Choice(World.NONE, best) : new Choice(best, World.NONE);
    }

    /** Нужда с пристрастием цивилизации, уценённая сроком; ноль — не строить. */
    private static long score(int need, BuildFocus focus, Set<BuildFocus> often, Set<BuildFocus> never, int turns) {
        if (need <= 0 || turns < 0 || never.contains(focus) && need < URGENT) {
            return 0;
        }
        long wanted = often.contains(focus) ? (long) need * OFTEN_PERCENT / 100 : need;
        return wanted * 1000 * PATIENCE_TURNS / (PATIENCE_TURNS + turns);
    }

    private static boolean land(UnitDef def) {
        return !def.tags().contains(UnitRules.TAG_SEA) && !def.tags().contains(UnitRules.TAG_AIR);
    }

    /**
     * Лучше ли первый тип второго как страж города: дешевле — значит, город защищён раньше; при равной
     * цене — тот, кому защита отведена ролью, затем тот, кто защищается сильнее.
     */
    private static boolean cheaperGuard(UnitDef first, UnitDef second) {
        if (first.cost() != second.cost()) {
            return first.cost() < second.cost();
        }
        boolean a = UnitRole.DEFENSE.of(first);
        boolean b = UnitRole.DEFENSE.of(second);
        return a != b ? a : first.defense() > second.defense();
    }

    /** Сильнее ли первый тип второго в нападении; при равенстве — дешевле. */
    private static boolean stronger(UnitDef first, UnitDef second) {
        return first.attack() > second.attack() || first.attack() == second.attack() && first.cost() < second.cost();
    }

    /**
     * Нужда города в постройке и её род, одним числом: нужда в старших битах, номер {@link BuildFocus}
     * в младших четырёх. У постройки с несколькими действиями берётся то, в котором нужда больше.
     */
    static int buildingNeed(World world, int city, int building) {
        BuildingDef def = world.buildings().get(building);
        if (def.tags().contains(BuildingDef.TAG_CAPITAL)) {
            return 0;
        }
        int population = world.cityPopulation(city);
        boolean capped = YieldWeights.capped(world, city);
        int packed = 0;
        if (def.culture() > 0) {
            // Первое расширение границ даёт городу всю рабочую округу.
            boolean cramped = CityRules.borderLevel(world.rules(), world.cityCulture(city)) == 0
                    && BuildingRules.cultureGain(world, city) == 0;
            packed = more(packed, 20 + 6 * def.culture() + (cramped ? 25 : 0), BuildFocus.CULTURE);
        }
        // Кого довольные лица успокоят: недовольных и тех, кого ради порядка сняли с клеток.
        long mood = MoodRules.mood(world, city);
        int troubled = world.rules().mood().active() ? MoodRules.unhappy(mood) + MoodRules.entertainers(mood) : 0;
        if (def.happy() > 0) {
            int calmed = Math.min(troubled, MoodRules.buildingFaces(world, city, building));
            packed = more(packed, calmed == 0 ? NEED_CALM_SPARE
                    : Math.min(NEED_CALM_MOST, NEED_CALM + NEED_CALM_EACH * (calmed - 1)), BuildFocus.HAPPINESS);
        }
        if (def.tags().contains(BuildingDef.TAG_SIZE_CITY) && capped
                && population <= world.rules().townMaxSize()
                || def.tags().contains(BuildingDef.TAG_SIZE_METROPOLIS) && capped) {
            packed = more(packed, 80, BuildFocus.GROWTH);
        }
        if (def.tags().contains(BuildingDef.TAG_VETERAN_LAND)) {
            packed = more(packed, 25, BuildFocus.OFFENSE);
        }
        int[] area = null;
        int count = 0;
        for (Modifier modifier : def.modifiers()) {
            switch (modifier.stat()) {
                case SHIELDS -> packed = more(packed,
                        15 + CityRules.cityShields(world, city) * modifier.percent() / 10, BuildFocus.PRODUCTION);
                case SCIENCE -> packed = more(packed,
                        15 + CityRules.cityScience(world, city) * modifier.percent() / 10, BuildFocus.SCIENCE);
                case TAXES -> packed = more(packed,
                        15 + CityRules.cityTaxes(world, city) * modifier.percent() / 10, BuildFocus.WEALTH);
                case LUXURY -> packed = more(packed, troubled > 0 ? 15 : 0, BuildFocus.HAPPINESS);
                case FOOD_KEPT -> packed = more(packed, capped ? 10 : 40, BuildFocus.GROWTH);
                case DEFENSE -> packed = more(packed, 10, BuildFocus.DEFENSE);
                case TILE_FOOD, TILE_SHIELDS, TILE_COMMERCE -> {
                    if (area == null) {
                        area = new int[CityRules.MAX_WORK_AREA];
                        count = CityRules.workArea(world, world.cityTile(city), area);
                    }
                    int tiles = 0;
                    for (int i = 0; i < count; i++) {
                        tiles += world.tileOwner(area[i]) == world.cityOwner(city) && area[i] != world.cityTile(city)
                                && modifier.vs().matches(world.map().terrainAt(area[i]).tags()) ? 1 : 0;
                    }
                    boolean food = modifier.stat() == Stat.TILE_FOOD;
                    packed = more(packed, tiles == 0 ? 0 : 10 + (food ? 5 : 3) * tiles * modifier.flat(),
                            food ? BuildFocus.GROWTH : modifier.stat() == Stat.TILE_SHIELDS ? BuildFocus.PRODUCTION
                                    : BuildFocus.TRADE);
                }
                default -> {
                }
            }
        }
        int need = Math.max(0, (packed >>> 4) - 4 * def.maintenance());
        return need << 4 | packed & 0xF;
    }

    private static int more(int packed, int need, BuildFocus focus) {
        return need > packed >>> 4 ? need << 4 | focus.ordinal() : packed;
    }
}
