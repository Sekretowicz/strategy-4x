package dev.game4x.core.ai;

import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.mechanics.GovernmentRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityHurry;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.mechanics.UnitCommands;
import dev.game4x.core.mechanics.UnitMovement;
import dev.game4x.core.mechanics.UnitOrders;
import dev.game4x.core.mechanics.UnitTags;
import dev.game4x.core.mechanics.UnitTurn;
import dev.game4x.core.mechanics.WorkRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

import java.util.random.RandomGenerator;

/**
 * Ход компьютерного игрока: города расставляют жителей и выбирают производство, поселенцы идут
 * основывать города (из города — с провожатым), рабочие берутся за улучшения, бойцы встают гарнизоном, а когда
 * игрок ничего не изучает, он выбирает технологию. Что именно делать,
 * решают планировщики ({@link CitySites}, {@link WorkerPlanner}, {@link CitizenPlanner},
 * {@link ProductionPlanner}, {@link MilitaryAi}, {@link ResearchPlanner}); здесь — только порядок и исполнение решений через
 * {@code core.mechanics}, теми же командами, какими распоряжается человек.
 *
 * <p>Своего состояния у ИИ нет: всё, что он знает, он читает из мира каждый ход, а намерения живут
 * в приказах юнитов. Своей случайности нет: один и тот же мир и тот же генератор боя дают один и тот же
 * ход. Мир меняется, поэтому вызывать только последовательно, в фазе приказов.
 */
public final class AiPlayer {

    private AiPlayer() {
    }

    /**
     * Игрок делает всё, что собирался в этом ходу. Конец хода ({@link UnitTurn#endTurn}) — не здесь.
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
        research(world, player, research);
        budget(world, player);
        // Новую войну — только с тем, на кого в этот ход выпал кубик войны.
        MilitaryDemand demand = random == null ? MilitaryDemand.NONE : MilitaryAi.DEFAULT.prepare(world, player,
                WarDecision.rival(world, player, random, war), trace);
        CitySites sites = new CitySites(world, player);
        MilitaryPower forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        sites.seaSafety(Colonists.safety(world, player, forces));
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player) {
                CitizenPlanner.assign(world, city);
                ProductionPlanner.apply(world, city, sites, forces, demand);
                hurry(world, city);
            }
        }
        if (random != null) {
            MilitaryAi.DEFAULT.command(world, player, pathfinder, scratch, random, trace);
        }
        // Поселенцы раньше рабочих: новый город меняет то, что рабочим стоит улучшать.
        for (int unit = 0; unit < world.units().slots(); unit++) {
            // На борту поселенца ведёт Colonists: высадит у места за морем.
            if (mine(world, player, unit) && world.units().def(unit).tags().contains(UnitTags.TAG_FOUNDS_CITY)
                    && world.units().carrier(unit) == World.NONE) {
                settle(world, unit, sites, pathfinder, scratch, reach);
            }
        }
        // Кому места на своём материке нет — за море или жителем в город.
        Colonists.play(world, player, sites, pathfinder, scratch, trace == null ? MilitaryTrace.NONE : trace);
        // Рабочий, до которого дойдёт враг, бросает работу и уходит в безопасное место: рабочего варвары
        // убивают, а новый стоит жителя.
        int[] risk = new int[world.map().grid().tileCount()];
        long[] danger = WorkerPlanner.danger(world, player, reach, risk);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (mine(world, player, unit) && WorkerPlanner.isWorker(world, unit)
                    && !world.units().def(unit).tags().contains(UnitTags.TAG_FOUNDS_CITY)
                    && !ownCityAt(world, player, world.units().tile(unit))
                    && Bits.get(danger, world.units().tile(unit))) {
                int refuge = refuge(world, unit, danger, reach);
                if (refuge != world.units().tile(unit)) {
                    walk(world, unit, refuge, null, pathfinder, scratch);
                }
            }
        }
        WorkerPlanner works = new WorkerPlanner(world, player, danger, risk, pathfinder, scratch);
        int[] idle = new int[world.units().slots()];
        int idleCount = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!mine(world, player, unit) || world.units().order(unit) != UnitOrder.NONE.ordinal()
                    || world.units().job(unit) != 0) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            if (def.tags().contains(UnitTags.TAG_FOUNDS_CITY)) {
                continue;
            }
            if (WorkerPlanner.isWorker(world, unit)) {
                idle[idleCount++] = unit;
            } else if (UnitRole.garrison(def)) {
                // Боец без дела: в своём городе встаёт гарнизоном, вне города идёт в ближайший свой.
                if (ownCityAt(world, player, world.units().tile(unit))) {
                    UnitOrders.fortify(world, unit);
                } else {
                    int home = nearestCity(world, player, world.units().tile(unit));
                    if (home != World.NONE) {
                        UnitOrders.goTo(world, unit, world.cities().tile(home), pathfinder, scratch);
                    }
                    // Пути домой нет (его перекрыли чужие): боец укрепляется, где стоит, а не ищет путь
                    // каждый ход заново. Укрепившийся остаётся свободным — его возьмут в поход или гарнизон.
                    if (world.units().exists(unit) && world.units().order(unit) == UnitOrder.NONE.ordinal()
                            && !ownCityAt(world, player, world.units().tile(unit))) {
                        UnitOrders.fortify(world, unit);
                    }
                }
            }
        }
        work(world, idle, idleCount, sites, works, pathfinder, scratch, reach);
        toBarracks(world, player, pathfinder, scratch);
        // В конце хода: улучшение кончает ход юнита, а так оно достаётся тем, кто и так остался в городе.
        upgrade(world, player);
    }

    /** Улучшает ли ИИ юниты при нынешней форме правления: не тогда, когда стройку ускоряют золотом. */
    private static boolean upgrades(World world, int player) {
        return !world.players().playerHuman(player) && GovernmentRules.hurry(world, player) != GovernmentDef.Hurry.GOLD;
    }

    /**
     * Устаревший сухопутный юнит без дела (без приказа или укрепившийся) идёт в ближайший свой город на том же
     * материке, где его улучшат ({@link UnitCommands#upgradeTarget(World, int, int)}: казармы, технология, ресурсы),
     * если на цену хватает казны за вычетом тех, кто уже идёт на улучшение. Гарнизон уходит, только если в городе
     * остаётся другой защитник. Улучшается юнит уже там, в {@link #upgrade}; домой не возвращается — дальше его, как
     * любого свободного бойца, берут в гарнизон или поход.
     */
    static void toBarracks(World world, int player, Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        if (!upgrades(world, player)) {
            return;
        }
        int budget = world.players().playerGold(player);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            int goal = mine(world, player, unit) && world.units().order(unit) == UnitOrder.GO_TO.ordinal()
                    ? world.cityAt(world.units().goal(unit)) : World.NONE;
            int target = goal == World.NONE ? World.NONE : UnitCommands.upgradeTarget(world, unit, goal);
            if (target != World.NONE && UnitCommands.upgradesIn(world, unit, goal)) {
                budget -= UnitCommands.upgradeCost(world, unit, target);
            }
        }
        GridTopology grid = world.map().grid();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!mine(world, player, unit) || !world.units().land(unit) || world.units().carrier(unit) != World.NONE
                    || !world.units().def(unit).tags().contains(UnitTags.TAG_UPGRADES)
                    || world.units().order(unit) != UnitOrder.NONE.ordinal()
                    && world.units().order(unit) != UnitOrder.FORTIFY.ordinal()) {
                continue;
            }
            int tile = world.units().tile(unit);
            int here = world.cityAt(tile);
            if (here != World.NONE && (UnitCommands.upgradesIn(world, unit, here)
                    && UnitCommands.upgradeTarget(world, unit, here) != World.NONE || !otherDefender(world, unit))) {
                continue;
            }
            int best = World.NONE;
            int bestCost = 0;
            for (int city = 0; city < world.cities().count(); city++) {
                if (city == here || world.cities().owner(city) != player
                        || world.continentOf(world.cities().tile(city)) != world.continentOf(tile)
                        || !UnitCommands.upgradesIn(world, unit, city)) {
                    continue;
                }
                int target = UnitCommands.upgradeTarget(world, unit, city);
                int cost = target == World.NONE ? 0 : UnitCommands.upgradeCost(world, unit, target);
                if (target != World.NONE && cost <= budget && (best == World.NONE
                        || grid.distance(tile, world.cities().tile(city)) < grid.distance(tile, world.cities().tile(best)))) {
                    best = city;
                    bestCost = cost;
                }
            }
            if (best != World.NONE) {
                budget -= bestCost;
                UnitOrders.goTo(world, unit, world.cities().tile(best), pathfinder, scratch);
            }
        }
    }

    /** Остаётся ли в клетке юнита другой свой защитник, который никуда не идёт. */
    private static boolean otherDefender(World world, int unit) {
        for (int other = world.units().firstAt(world.units().tile(unit)); other != World.NONE; other = world.units().next(other)) {
            if (other != unit && world.units().owner(other) == world.units().owner(unit) && UnitRole.garrison(world.units().def(other))
                    && world.units().order(other) != UnitOrder.GO_TO.ordinal()) {
                return true;
            }
        }
        return false;
    }

    /**
     * ИИ улучшает все устаревшие юниты, какие может ({@link UnitCommands#upgrade}: свой город с казармами, гаванью или
     * аэропортом, очки движения, золото на цену — казна в минус не уходит), по порядку номеров. Кроме форм правления,
     * при которых стройку ускоряют золотом ({@link GovernmentDef.Hurry#GOLD}): там золото нужнее городам. Когда
     * выгоднее распустить устаревший юнит ради щитов городу, ИИ пока не решает.
     */
    static void upgrade(World world, int player) {
        if (!upgrades(world, player)) {
            return;
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (mine(world, player, unit)) {
                UnitCommands.upgrade(world, unit);
            }
        }
    }

    /**
     * Игрок, который ничего не изучает (или изучает то, что изучать уже нельзя), берётся за выбор
     * планировщика. Начатое не бросает: смена технологии сжигает накопленные колбы. Человеку не выбирает.
     */
    private static void research(World world, int player, ResearchPlanner planner) {
        int current = world.players().playerResearch(player);
        if (world.players().playerHuman(player)
                || current != World.NONE && ResearchRules.canResearch(world, player, current)) {
            return;
        }
        int tech = planner.choose(world, player);
        if (tech != World.NONE) {
            ResearchRules.setResearch(world, player, tech);
        }
    }

    /**
     * Доли торговли ИИ: сначала развлечения ({@link #luxury}), потом наука ({@link #science}) из того, что осталось.
     * Человеку доли не трогает. Зовётся после выбора технологии: доля науки зависит от того, что изучается.
     */
    static void budget(World world, int player) {
        if (world.players().playerHuman(player)) {
            return;
        }
        luxury(world, player);
        science(world, player);
    }

    /**
     * Доля науки: наибольшая, при которой казна не уходит в минус ({@link ResearchRules#income} не меньше нуля, —
     * значит, небольшой плюс меньше шага доли), а потом наименьшая, при которой изучаемая технология выходит за то же
     * число ходов: последний ход-два, когда колбы почти набраны, торговля уходит в казну, а не в пропадающий излишек
     * колб. Если и без науки казна в минусе — вся торговля в налоги. Прежде доля росла с казной
     * ({@code база + свободное × казна / (казна + 20 × торговля)}) — и при полной казне наука шла в минус к ней, а при
     * пустой стояла на доле по умолчанию, оставляя торговлю в казне без дела.
     */
    static void science(World world, int player) {
        int step = ResearchRules.RATE_STEP;
        int rate = 0;
        for (int percent = (100 - world.players().playerLuxuryRate(player)) / step * step; percent > 0; percent -= step) {
            ResearchRules.setScienceRate(world, player, percent);
            if (ResearchRules.income(world, player) >= 0) {
                rate = percent;
                break;
            }
        }
        ResearchRules.setScienceRate(world, player, rate);
        int tech = world.players().playerResearch(player);
        if (rate == 0 || tech == World.NONE) {
            return;
        }
        int turns = ResearchRules.turnsLeft(world, player, tech);
        int lowest = rate;
        for (int percent = rate - step; percent >= 0; percent -= step) {
            ResearchRules.setScienceRate(world, player, percent);
            if (ResearchRules.turnsLeft(world, player, tech) != turns) {
                break;
            }
            lowest = percent;
        }
        ResearchRules.setScienceRate(world, player, lowest);
    }

    /**
     * Доля развлечений: та, при которой урожай всех городов в весах {@link YieldWeights#BALANCED} больше всего —
     * торговля за вычетом развлечений плюс еда и щиты жителей, которых не пришлось снимать с клеток. Сравниваются
     * не формулы, а настоящие расстановки: при каждой доле города, которым без развлечений нужны были развлекатели
     * (или которые всё равно в беспорядках), расставляют жителей заново ({@link CitizenPlanner#assign}, с
     * усмирением), и считается, что вышло. Так в начале партии, когда торговли мало, а каждый житель на клетке дорог,
     * пять–десять процентов развлечений выгоднее развлекателя; а беспорядки от войны (обиженные жители захваченных
     * городов) гасятся долей, если она дешевле. Перебор идёт с нуля шагами {@link ResearchRules#RATE_STEP} и кончается,
     * когда потеря торговли больше, чем могли бы дать все снятые жители на лучших клетках своих городов.
     * Расстановку жителей оставляет как есть: ход ИИ всё равно расставляет их заново при выбранной доле.
     */
    static void luxury(World world, int player) {
        ResearchRules.setLuxuryRate(world, player, 0);
        if (!world.rules().mood().active()) {
            return;
        }
        int weights = YieldWeights.BALANCED;
        int[] troubled = new int[world.cities().count()];
        int troubledCount = 0;
        long calmCommerce = 0;
        long maxGain = 0;
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != player) {
                continue;
            }
            CitizenPlanner.assign(world, city);
            int idle = MoodRules.entertainers(MoodRules.mood(world, city));
            if (idle == 0 && !MoodRules.disorder(world, city)) {
                calmCommerce += CityYield.cityCommerce(world, city);
                continue;
            }
            troubled[troubledCount++] = city;
            int best = 0;
            int count = CityWorkers.workArea(world, world.cities().tile(city), area);
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                best = Math.max(best, YieldWeights.value(weights,
                        CityYield.food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0),
                        CityYield.shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1),
                        CityYield.commerce(world, tile) + BuildingRules.tileBonus(world, city, tile, 2)));
            }
            // Снятые жители и, если город в беспорядках, клетка под ним — больше доля не вернёт.
            maxGain += (long) (idle + 1) * best;
        }
        if (troubledCount == 0) {
            return;
        }
        int step = ResearchRules.RATE_STEP;
        long base = troubledValue(world, troubled, troubledCount, 0, weights);
        long bestValue = base;
        int bestRate = 0;
        for (int percent = step; percent <= 100; percent += step) {
            // Спокойные города расставлять заново незачем: им доля стоит только торговли.
            long calmLoss = YieldWeights.commerce(weights) * (calmCommerce * percent / 100);
            // Дальше доля могла бы обогнать лучшую, только вернув больше, чем снято.
            if (calmLoss >= maxGain - (bestValue - base)) {
                break;
            }
            ResearchRules.setLuxuryRate(world, player, percent);
            for (int i = 0; i < troubledCount; i++) {
                CitizenPlanner.assign(world, troubled[i]);
            }
            long value = troubledValue(world, troubled, troubledCount, percent, weights) - calmLoss;
            if (value > bestValue) {
                bestValue = value;
                bestRate = percent;
            }
        }
        ResearchRules.setLuxuryRate(world, player, bestRate);
    }

    /** Урожай городов при нынешней расстановке в весах: торговля — без доли развлечений; в беспорядках — ничего. */
    private static long troubledValue(World world, int[] cities, int count, int luxuryPercent, int weights) {
        long sum = 0;
        for (int i = 0; i < count; i++) {
            int city = cities[i];
            if (MoodRules.disorder(world, city)) {
                continue;
            }
            int commerce = CityYield.cityCommerce(world, city);
            sum += YieldWeights.value(weights, CityYield.cityFood(world, city), CityYield.cityShields(world, city),
                    commerce - commerce * luxuryPercent / 100);
        }
        return sum;
    }

    /** За золото ИИ ускоряет стройку, если после платы в казне останется хотя бы столько же. */
    private static final int GOLD_RESERVE_FACTOR = 2;

    /**
     * ИИ ускоряет производство в двух случаях: город без единого защитника строит стража — любой
     * ценой, какую позволяют правила; и за золото, когда казна это легко переносит.
     */
    private static void hurry(World world, int city) {
        if (CityHurry.canHurry(world, city) != CityHurry.Hurry.OK) {
            return;
        }
        int build = world.cities().build(city);
        boolean guard = world.cities().construction(city) == World.NONE && build != World.NONE
                && UnitRole.garrison(world.unitTypes().get(build));
        boolean defended = false;
        for (int unit = world.units().firstAt(world.cities().tile(city)); unit != World.NONE; unit = world.units().next(unit)) {
            defended |= world.units().owner(unit) == world.cities().owner(city) && UnitRole.garrison(world.units().def(unit));
        }
        int price = CityHurry.hurryGold(world, city);
        boolean rich = GovernmentRules.hurry(world, world.cities().owner(city)) == GovernmentDef.Hurry.GOLD
                && price * GOLD_RESERVE_FACTOR <= world.players().playerGold(world.cities().owner(city));
        if (guard && !defended || rich) {
            CityHurry.hurry(world, city);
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
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && (world.cities().governor(city) & CityGovernor.PRODUCTION) != 0) {
                if (sites == null) {
                    sites = new CitySites(world, player);
                    forces = ProductionPlanner.Weights.DEFAULT.forces(world);
                }
                ProductionPlanner.apply(world, city, sites, forces);
            }
        }
    }

    private static boolean mine(World world, int player, int unit) {
        return world.units().exists(unit) && world.units().owner(unit) == player;
    }

    private static boolean ownCityAt(World world, int player, int tile) {
        int city = world.cityAt(tile);
        return city != World.NONE && world.cities().owner(city) == player;
    }

    /**
     * Поселенец идёт к лучшему месту и основывает город, когда дошёл. Идущего не трогаем, пока его
     * цель годится: место могли занять, пока он шёл.
     */
    private static void settle(World world, int unit, CitySites sites, Pathfinder pathfinder,
                               Pathfinder.Scratch scratch, Reach reach) {
        int player = world.units().owner(unit);
        if (world.units().order(unit) == UnitOrder.GO_TO.ordinal()
                && CityFounding.canFound(world, player, world.units().goal(unit)) == CityFounding.FoundCity.OK) {
            return;
        }
        int site = sites.best(unit, reach);
        if (site == GridTopology.NO_TILE) {
            // Селиться негде: ждём на месте, не мешая игроку перебирать юнитов.
            UnitOrders.sentry(world, unit);
            return;
        }
        int here = world.units().tile(unit);
        if (site != here && ownCityAt(world, player, here)) {
            // Из города поселенец уходит с провожатым; пока город его достраивает — ждёт, а нет так нет.
            int escort = spareGuard(world, player, here);
            if (escort == World.NONE && buildsGuard(world, world.cityAt(here))) {
                sites.reserve(site);
                return;
            }
            if (escort != World.NONE) {
                UnitOrders.goTo(world, escort, site, pathfinder, scratch);
            }
        }
        if (site != here) {
            UnitOrders.goTo(world, unit, site, pathfinder, scratch);
        }
        if (world.units().tile(unit) == site) {
            UnitCommands.foundCity(world, unit, null);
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
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            // Только свободные: идущий куда-то или ушедший в поход провожатым не станет.
            if (!Forces.free(world, player, unit) || !UnitRole.garrison(world.units().def(unit))) {
                continue;
            }
            count++;
            if (spare == World.NONE || world.units().def(unit).cost() < world.units().def(spare).cost()
                    || world.units().def(unit).cost() == world.units().def(spare).cost() && unit < spare) {
                spare = unit;
            }
        }
        return count > 1 ? spare : World.NONE;
    }

    /** Строит ли город сейчас стража. */
    private static boolean buildsGuard(World world, int city) {
        int build = world.cities().build(city);
        return world.cities().construction(city) == World.NONE && build != World.NONE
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
        int[] path = UnitMovement.path(world, unit, goal, pathfinder, scratch);
        for (int i = 1; i < path.length && (danger == null || !Bits.get(danger, path[i]))
                && UnitMovement.move(world, unit, path[i]) == UnitMovement.Move.OK; i++) {
            // Шаги идут, пока не кончатся очки движения.
        }
    }

    /**
     * Куда уйти рабочему от врага: из клеток, куда он дойдёт в этот ход, — свой город, иначе ближайшая
     * безопасная клетка, иначе клетка со своим защитником, иначе самая далёкая от врагов. Бежать к городу
     * издалека опасно: набег идёт как раз к нему, и рабочего ловят под стенами.
     */
    private static int refuge(World world, int unit, long[] danger, Reach reach) {
        int player = world.units().owner(unit);
        reach.flood(world, unit, world.units().moves(unit));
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
        int farthest = world.units().tile(unit);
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
        for (int other = world.units().firstAt(tile); other != World.NONE; other = world.units().next(other)) {
            if (world.units().owner(other) == player && world.units().def(other).defense() > 0) {
                return true;
            }
        }
        return false;
    }

    private static int nearestCity(World world, int player, int tile) {
        GridTopology grid = world.map().grid();
        int nearest = World.NONE;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == player && (nearest == World.NONE
                    || grid.distance(tile, world.cities().tile(city)) < grid.distance(tile, world.cities().tile(nearest)))) {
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
        int player = world.units().owner(jobless[0]);
        int surplus = -sites.workersWanted();
        for (int unit = 0; unit < world.units().slots(); unit++) {
            surplus += mine(world, player, unit) && WorkerPlanner.isWorker(world, unit)
                    && !world.units().def(unit).tags().contains(UnitTags.TAG_FOUNDS_CITY) ? 1 : 0;
        }
        for (int i = 0; i < count && surplus > 0; i++) {
            int unit = jobless[i];
            if (!world.units().def(unit).tags().contains(UnitTags.TAG_JOINS_CITY)) {
                continue;
            }
            surplus--;
            if (UnitCommands.joinCity(world, unit) == UnitCommands.Join.OK) {
                continue;
            }
            int home = roomyCity(world, unit);
            if (home != World.NONE) {
                walk(world, unit, world.cities().tile(home), null, pathfinder, scratch);
                UnitCommands.joinCity(world, unit);
            }
        }
    }

    /** Ближайший свой город, куда юнит может влиться, или {@link World#NONE}. */
    private static int roomyCity(World world, int unit) {
        GridTopology grid = world.map().grid();
        int tile = world.units().tile(unit);
        int added = world.units().def(unit).populationCost();
        int nearest = World.NONE;
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) == world.units().owner(unit)
                    && world.cities().population(city) + added <= BuildingRules.maxPopulation(world, city)
                    && (nearest == World.NONE
                    || grid.distance(tile, world.cities().tile(city)) < grid.distance(tile, world.cities().tile(nearest)))) {
                nearest = city;
            }
        }
        return nearest;
    }

    /** Рабочий берётся за работу: на своей клетке — сразу, иначе идёт к ней. */
    private static void work(World world, int unit, WorkerPlanner.Task task, WorkerPlanner works,
                             Pathfinder pathfinder, Pathfinder.Scratch scratch) {
        works.reserve(task.tile());
        if (task.tile() != world.units().tile(unit)) {
            walk(world, unit, task.tile(), works.danger(), pathfinder, scratch);
        }
        // Дошёл в этом же ходу и ход ещё остался — за работу сразу; иначе возьмётся в следующем.
        if (world.units().tile(unit) == task.tile()) {
            WorkRules.start(world, unit, task.job());
        }
    }
}
