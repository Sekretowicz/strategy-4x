package dev.game4x.core.ai;

import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.rules.GovernmentRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Ход компьютерного игрока: города расставляют жителей и выбирают производство, поселенцы идут
 * основывать города (из города — с провожатым), рабочие берутся за улучшения, бойцы встают гарнизоном, а когда
 * игрок ничего не изучает, он выбирает технологию. Что именно делать,
 * решают планировщики ({@link CitySites}, {@link WorkerPlanner}, {@link CitizenPlanner},
 * {@link ProductionPlanner}, {@link MilitaryAi}, {@link ResearchPlanner}); здесь — только порядок и исполнение решений через
 * {@code core.rules}, теми же командами, какими распоряжается человек.
 *
 * <p>Своего состояния у ИИ нет: всё, что он знает, он читает из мира каждый ход, а намерения живут
 * в приказах юнитов. Своей случайности нет: один и тот же мир и тот же генератор боя дают один и тот же
 * ход. Мир меняется, поэтому вызывать только последовательно, в фазе приказов.
 */
public final class AiPlayer {

    private AiPlayer() {
    }

    /**
     * Игрок делает всё, что собирался в этом ходу. Конец хода ({@link UnitRules#endTurn}) — не здесь.
     *
     * @param scratch рабочая память поиска пути этого потока
     * @param reach   рабочая память разлива этого потока
     */
    public static void playTurn(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                Reach reach) {
        playTurn(world, player, pathfinder, scratch, reach, null, MilitaryTrace.NONE);
    }

    /**
     * Ход игрока вместе с войной: военный ИИ ({@link MilitaryAi#DEFAULT}) выбирает цель, набирает и ведёт
     * войска; бои бросают кубики генератором {@code random}.
     *
     * @param random генератор боёв; {@code null} — без военного ИИ: игрок не воюет сам
     * @param trace  кому рассказывать о военных решениях
     */
    public static void playTurn(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                Reach reach, RandomGenerator random, MilitaryTrace trace) {
        playTurn(world, player, pathfinder, scratch, reach, random, trace, UnlockPlanner.DEFAULT);
    }

    /**
     * То же с другой оценкой науки.
     *
     * @param research что изучать, когда игрок ничего не изучает
     */
    public static void playTurn(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                Reach reach, RandomGenerator random, MilitaryTrace trace, ResearchPlanner research) {
        playTurn(world, player, pathfinder, scratch, reach, random, trace, research, WarDecision.Weights.DEFAULT);
    }

    /**
     * То же с другими числами решения о войне.
     *
     * @param war когда начинать новую войну ({@link WarDecision})
     */
    public static void playTurn(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch,
                                Reach reach, RandomGenerator random, MilitaryTrace trace, ResearchPlanner research,
                                WarDecision.Weights war) {
        // Сначала переговоры: заключённый мир меняет и военные планы.
        DealAi.negotiate(world, player, random);
        budget(world, player);
        research(world, player, research);
        // Новую войну — только с тем, на кого в этот ход выпал кубик войны.
        MilitaryDemand demand = random == null ? MilitaryDemand.NONE : MilitaryAi.DEFAULT.prepare(world, player,
                WarDecision.rival(world, player, random, war), trace);
        CitySites sites = new CitySites(world, player);
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        sites.seaSafety(Colonists.safety(world, player, forces));
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player) {
                CitizenPlanner.assign(world, city);
                ProductionPlanner.apply(world, city, sites, forces, demand);
                hurry(world, city);
            }
        }
        if (random != null) {
            MilitaryAi.DEFAULT.command(world, player, pathfinder, scratch, random, trace);
        }
        // Поселенцы раньше рабочих: новый город меняет то, что рабочим стоит улучшать.
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            // На борту поселенца ведёт Colonists: высадит у места за морем.
            if (mine(world, player, unit) && world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)
                    && world.unitCarrier(unit) == World.NONE) {
                settle(world, unit, sites, pathfinder, scratch, reach);
            }
        }
        // Кому места на своём материке нет — за море или жителем в город.
        Colonists.play(world, player, sites, pathfinder, scratch, trace == null ? MilitaryTrace.NONE : trace);
        // Рабочий, до которого дойдёт враг, бросает работу и уходит в безопасное место: рабочего варвары
        // убивают, а новый стоит жителя.
        int[] risk = new int[world.map().grid().tileCount()];
        long[] danger = WorkerPlanner.danger(world, player, reach, risk);
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (mine(world, player, unit) && WorkerPlanner.isWorker(world, unit)
                    && !world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)
                    && !ownCityAt(world, player, world.unitTile(unit))
                    && Bits.get(danger, world.unitTile(unit))) {
                int refuge = refuge(world, unit, danger, reach);
                if (refuge != world.unitTile(unit)) {
                    walk(world, unit, refuge, null, pathfinder, scratch);
                }
            }
        }
        WorkerPlanner works = new WorkerPlanner(world, player, danger, risk, pathfinder, scratch);
        int[] idle = new int[world.unitSlots()];
        int idleCount = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!mine(world, player, unit) || world.unitOrder(unit) != UnitOrder.NONE.ordinal()
                    || world.unitJob(unit) != 0) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            if (def.tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                continue;
            }
            if (WorkerPlanner.isWorker(world, unit)) {
                idle[idleCount++] = unit;
            } else if (UnitRole.garrison(def)) {
                // Боец без дела: в своём городе встаёт гарнизоном, вне города идёт в ближайший свой.
                if (ownCityAt(world, player, world.unitTile(unit))) {
                    UnitRules.fortify(world, unit);
                } else {
                    int home = nearestCity(world, player, world.unitTile(unit));
                    if (home != World.NONE) {
                        UnitRules.goTo(world, unit, world.cityTile(home), pathfinder, scratch);
                    }
                    // Пути домой нет (его перекрыли чужие): боец укрепляется, где стоит, а не ищет путь
                    // каждый ход заново. Укрепившийся остаётся свободным — его возьмут в поход или гарнизон.
                    if (world.unitExists(unit) && world.unitOrder(unit) == UnitOrder.NONE.ordinal()
                            && !ownCityAt(world, player, world.unitTile(unit))) {
                        UnitRules.fortify(world, unit);
                    }
                }
            }
        }
        work(world, idle, idleCount, sites, works, pathfinder, scratch, reach);
    }

    /**
     * Игрок, который ничего не изучает (или изучает то, что изучать уже нельзя), берётся за выбор
     * планировщика. Начатое не бросает: смена технологии сжигает накопленные колбы. Человеку не выбирает.
     */
    private static void research(World world, int player, ResearchPlanner planner) {
        int current = world.playerResearch(player);
        if (world.playerHuman(player)
                || current != World.NONE && ResearchRules.canResearch(world, player, current)) {
            return;
        }
        int tech = planner.choose(world, player);
        if (tech != World.NONE) {
            ResearchRules.setResearch(world, player, tech);
        }
    }

    /**
     * На сколько ходов всей торговли игрока казна считается «полной» наполовину: при казне, равной торговле за
     * столько ходов, наука берёт половину того, что сверх доли по умолчанию.
     */
    static final int RESERVE_TURNS = 20;

    /**
     * Доля науки ИИ — от казны: {@code база + (100 − база − развлечения) × казна / (казна + RESERVE_TURNS × торговля)},
     * база — доля правил по умолчанию ({@code GameRules.scienceRatePercent}), торговля — всех городов игрока за ход.
     * Пустая казна — доля по умолчанию, казна во много раз больше торговли — почти вся торговля в науку; между ними —
     * плавно, без порогов. Растёт казна — растёт наука и падают налоги, и казна перестаёт расти там, где налоги
     * покрывают содержание построек, а траты (сделки, ускорение) сдвигают равновесие обратно. Без этого ИИ всю партию
     * держал долю по умолчанию и копил десятки тысяч золотых (standard3: медиана казны живой державы к 540-му ходу —
     * 6200, верхняя четверть — от 31 600): при деспотии ускорять за золото нельзя, а наука упиралась в половину
     * торговли. Человеку долю не трогает.
     */
    static void budget(World world, int player) {
        if (world.playerHuman(player)) {
            return;
        }
        long commerce = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            commerce += world.cityOwner(city) == player ? CityRules.cityCommerce(world, city) : 0;
        }
        long gold = Math.max(0, world.playerGold(player));
        int base = world.rules().scienceRatePercent();
        int room = Math.max(0, 100 - base - world.playerLuxuryRate(player));
        long reserve = RESERVE_TURNS * commerce;
        int rate = base + (gold + reserve <= 0 ? 0 : (int) (room * gold / (gold + reserve)));
        ResearchRules.setScienceRate(world, player, rate);
    }

    /** За золото ИИ ускоряет стройку, если после платы в казне останется хотя бы столько же. */
    private static final int GOLD_RESERVE_FACTOR = 2;

    /**
     * ИИ ускоряет производство в двух случаях: город без единого защитника строит стража — любой
     * ценой, какую позволяют правила; и за золото, когда казна это легко переносит.
     */
    private static void hurry(World world, int city) {
        if (CityRules.canHurry(world, city) != CityRules.Hurry.OK) {
            return;
        }
        int build = world.cityBuild(city);
        boolean guard = world.cityConstruction(city) == World.NONE && build != World.NONE
                && UnitRole.garrison(world.unitTypes().get(build));
        boolean defended = false;
        for (int unit = world.firstUnitAt(world.cityTile(city)); unit != World.NONE; unit = world.nextUnit(unit)) {
            defended |= world.unitOwner(unit) == world.cityOwner(city) && UnitRole.garrison(world.unitDef(unit));
        }
        int price = CityRules.hurryGold(world, city);
        boolean rich = GovernmentRules.hurry(world, world.cityOwner(city)) == GovernmentDef.Hurry.GOLD
                && price * GOLD_RESERVE_FACTOR <= world.playerGold(world.cityOwner(city));
        if (guard && !defended || rich) {
            CityRules.hurry(world, city);
        }
    }

    /**
     * Наместники городов игрока-человека, которым поручено производство
     * ({@link CityGovernor#PRODUCTION}), выбирают, что строить, — так же, как это делает ИИ.
     * Зовётся в конце хода игрока, перед концом хода мира.
     */
    public static void govern(World world, int player) {
        CitySites sites = null;
        MilitaryPower forces = null;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player && (world.cityGovernor(city) & CityGovernor.PRODUCTION) != 0) {
                if (sites == null) {
                    sites = new CitySites(world, player);
                    forces = ProductionPlanner.Weights.DEFAULT.forces(world);
                }
                ProductionPlanner.apply(world, city, sites, forces);
            }
        }
    }

    private static boolean mine(World world, int player, int unit) {
        return world.unitExists(unit) && world.unitOwner(unit) == player;
    }

    private static boolean ownCityAt(World world, int player, int tile) {
        int city = world.cityAt(tile);
        return city != World.NONE && world.cityOwner(city) == player;
    }

    /**
     * Поселенец идёт к лучшему месту и основывает город, когда дошёл. Идущего не трогаем, пока его
     * цель годится: место могли занять, пока он шёл.
     */
    private static void settle(World world, int unit, CitySites sites, Pathfinder pathfinder,
                               Pathfinder.Scratch scratch, Reach reach) {
        int player = world.unitOwner(unit);
        if (world.unitOrder(unit) == UnitOrder.GO_TO.ordinal()
                && CityRules.canFound(world, player, world.unitGoal(unit)) == CityRules.FoundCity.OK) {
            return;
        }
        int site = sites.best(unit, reach);
        if (site == GridTopology.NO_TILE) {
            // Селиться негде: ждём на месте, не мешая игроку перебирать юнитов.
            UnitRules.sentry(world, unit);
            return;
        }
        int here = world.unitTile(unit);
        if (site != here && ownCityAt(world, player, here)) {
            // Из города поселенец уходит с провожатым; пока город его достраивает — ждёт, а нет так нет.
            int escort = spareGuard(world, player, here);
            if (escort == World.NONE && buildsGuard(world, world.cityAt(here))) {
                sites.reserve(site);
                return;
            }
            if (escort != World.NONE) {
                UnitRules.goTo(world, escort, site, pathfinder, scratch);
            }
        }
        if (site != here) {
            UnitRules.goTo(world, unit, site, pathfinder, scratch);
        }
        if (world.unitTile(unit) == site) {
            UnitRules.foundCity(world, unit, null);
        }
        // Основан город или поселенец ещё в пути — место занято для остальных.
        sites.reserve(site);
    }

    /**
     * Страж, которого город может отпустить с поселенцем: самый дешёвый из стоящих на клетке, если их
     * хотя бы двое — один остаётся городу.
     */
    private static int spareGuard(World world, int player, int tile) {
        int spare = World.NONE;
        int count = 0;
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            // Только свободные: идущий куда-то или ушедший в поход провожатым не станет.
            if (!Forces.free(world, player, unit) || !UnitRole.garrison(world.unitDef(unit))) {
                continue;
            }
            count++;
            if (spare == World.NONE || world.unitDef(unit).cost() < world.unitDef(spare).cost()
                    || world.unitDef(unit).cost() == world.unitDef(spare).cost() && unit < spare) {
                spare = unit;
            }
        }
        return count > 1 ? spare : World.NONE;
    }

    /** Строит ли город сейчас стража. */
    private static boolean buildsGuard(World world, int city) {
        int build = world.cityBuild(city);
        return world.cityConstruction(city) == World.NONE && build != World.NONE
                && UnitRole.garrison(world.unitTypes().get(build));
    }

    /**
     * Рабочий идёт к клетке, сколько хватит хода, но не ступает на опасную клетку ({@code danger}; {@code null} —
     * идёт напролом), и приказа не держит: недошедшего ведёт планировщик в следующем ходу. Приказ «идти»
     * исполнялся бы в конце хода — после варваров и вслепую: рабочий шёл бы под удар, а в свой ход ИИ застал бы
     * его без очков движения.
     */
    private static void walk(World world, int unit, int goal, long[] danger, Pathfinder pathfinder,
                             Pathfinder.Scratch scratch) {
        int[] path = UnitRules.path(world, unit, goal, pathfinder, scratch);
        for (int i = 1; i < path.length && (danger == null || !Bits.get(danger, path[i]))
                && UnitRules.move(world, unit, path[i]) == UnitRules.Move.OK; i++) {
            // Шаги идут, пока не кончатся очки движения.
        }
    }

    /**
     * Куда уйти рабочему от врага: из клеток, куда он дойдёт в этот ход, — свой город, иначе ближайшая
     * безопасная клетка, иначе клетка со своим защитником, иначе самая далёкая от врагов. Бежать к городу
     * издалека опасно: набег идёт как раз к нему, и рабочего ловят под стенами.
     */
    private static int refuge(World world, int unit, long[] danger, Reach reach) {
        int player = world.unitOwner(unit);
        reach.flood(world, unit, world.unitMoves(unit));
        int safe = World.NONE;
        int guarded = World.NONE;
        // Клетки разлива — от ближних к дальним: первая подходящая и есть ближайшая.
        for (int i = 1; i < reach.count(); i++) {
            int tile = reach.tile(i);
            if (ownCityAt(world, player, tile)) {
                return tile;
            }
            if (safe == World.NONE && !Bits.get(danger, tile)) {
                safe = tile;
            }
            if (guarded == World.NONE && defended(world, player, tile)) {
                guarded = tile;
            }
        }
        if (safe != World.NONE) {
            return safe;
        }
        if (guarded != World.NONE) {
            return guarded;
        }
        int farthest = world.unitTile(unit);
        int best = -1;
        for (int i = 0; i < reach.count(); i++) {
            int away = WorkerPlanner.hostileDistance(world, player, reach.tile(i));
            if (away > best) {
                best = away;
                farthest = reach.tile(i);
            }
        }
        return farthest;
    }

    /** Стоит ли на клетке свой юнит, способный защищаться. */
    private static boolean defended(World world, int player, int tile) {
        for (int other = world.firstUnitAt(tile); other != World.NONE; other = world.nextUnit(other)) {
            if (world.unitOwner(other) == player && world.unitDef(other).defense() > 0) {
                return true;
            }
        }
        return false;
    }

    private static int nearestCity(World world, int player, int tile) {
        GridTopology grid = world.map().grid();
        int nearest = World.NONE;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player && (nearest == World.NONE
                    || grid.distance(tile, world.cityTile(city)) < grid.distance(tile, world.cityTile(nearest)))) {
                nearest = city;
            }
        }
        return nearest;
    }

    /**
     * Свободные рабочие разбирают работы: первой отдаётся та, у которой выгода в расчёте на ход выше всех, — её
     * рабочему; чью клетку уже заняли, тот выбирает заново. Раздача по очереди номеров отдавала клетку тому, кто
     * спросил первым, а не тому, кто ближе: двое менялись целями и каждый ход шли навстречу друг другу
     * («Napoleonic Europe»).
     */
    private static void work(World world, int[] idle, int count, CitySites sites, WorkerPlanner works,
                             Pathfinder pathfinder, Pathfinder.Scratch scratch, Reach reach) {
        WorkerPlanner.Task[] tasks = new WorkerPlanner.Task[count];
        int[] jobless = new int[count];
        int out = 0;
        for (int i = 0; i < count; i++) {
            tasks[i] = works.choose(idle[i], reach);
            if (tasks[i] == null) {
                jobless[out++] = idle[i];
            }
        }
        while (true) {
            int best = -1;
            for (int i = 0; i < count; i++) {
                // При равной выгоде — младший номер юнита: порядок раздачи от порядка обхода не зависит.
                if (tasks[i] != null && (best < 0 || tasks[i].score() > tasks[best].score())) {
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            if (works.taken(tasks[best].tile())) {
                tasks[best] = works.choose(idle[best], reach);
                if (tasks[best] == null) {
                    jobless[out++] = idle[best];
                }
                continue;
            }
            work(world, idle[best], tasks[best], works, pathfinder, scratch);
            tasks[best] = null;
        }
        retire(world, jobless, out, sites, pathfinder, scratch);
    }

    /**
     * Рабочие без работы сверх нужного числа ({@link CitySites#workersWanted}) возвращаются жителями в свой город:
     * рабочий стоит жителя, а земля, которую улучшать, кончается. Без этого державы «Napoleonic Europe» держали по
     * два десятка рабочих без дела, взятых у городов в первые ходы. Вливается тот, кто стоит в своём городе, где есть
     * место; остальные идут в ближайший такой город.
     */
    private static void retire(World world, int[] jobless, int count, CitySites sites, Pathfinder pathfinder,
                               Pathfinder.Scratch scratch) {
        if (count == 0) {
            return;
        }
        int player = world.unitOwner(jobless[0]);
        int surplus = -sites.workersWanted();
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            surplus += mine(world, player, unit) && WorkerPlanner.isWorker(world, unit)
                    && !world.unitDef(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY) ? 1 : 0;
        }
        for (int i = 0; i < count && surplus > 0; i++) {
            int unit = jobless[i];
            if (!world.unitDef(unit).tags().contains(UnitRules.TAG_JOINS_CITY)) {
                continue;
            }
            surplus--;
            if (UnitRules.joinCity(world, unit) == UnitRules.Join.OK) {
                continue;
            }
            int home = roomyCity(world, unit);
            if (home != World.NONE) {
                walk(world, unit, world.cityTile(home), null, pathfinder, scratch);
                UnitRules.joinCity(world, unit);
            }
        }
    }

    /** Ближайший свой город, куда юнит может влиться, или {@link World#NONE}. */
    private static int roomyCity(World world, int unit) {
        GridTopology grid = world.map().grid();
        int tile = world.unitTile(unit);
        int added = world.unitDef(unit).populationCost();
        int nearest = World.NONE;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == world.unitOwner(unit)
                    && world.cityPopulation(city) + added <= BuildingRules.maxPopulation(world, city)
                    && (nearest == World.NONE
                    || grid.distance(tile, world.cityTile(city)) < grid.distance(tile, world.cityTile(nearest)))) {
                nearest = city;
            }
        }
        return nearest;
    }

    /** Рабочий берётся за работу: на своей клетке — сразу, иначе идёт к ней. */
    private static void work(World world, int unit, WorkerPlanner.Task task, WorkerPlanner works,
                             Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        works.reserve(task.tile());
        if (task.tile() != world.unitTile(unit)) {
            walk(world, unit, task.tile(), works.danger(), pathfinder, scratch);
        }
        // Дошёл в этом же ходу и ход ещё остался — за работу сразу; иначе возьмётся в следующем.
        if (world.unitTile(unit) == task.tile()) {
            WorkRules.start(world, unit, task.job());
        }
    }
}
