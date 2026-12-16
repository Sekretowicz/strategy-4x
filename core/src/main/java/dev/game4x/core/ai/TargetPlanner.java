package dev.game4x.core.ai;

import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;

/**
 * Выбор цели: чужой город, за который больше всего дают при наименьших затратах. Ценность — размер
 * города (столица дороже), затраты — нужная атака ({@code siegePercent} от защиты города вместе с подмогой
 * вокруг него, {@link #relief}) плюс путь — по-настоящему: посуху в обход чужих городов ({@link LandReach}), морем по
 * воде от порта ({@link SeaReach}). Путь в ходах ({@link Campaign#turns}) — для пересмотра застрявшего замысла
 * ({@link #instead}).
 * Город на материке, где у игрока есть свой город, берётся посуху — сбор в ближайшем своём городе.
 * Иначе — морем: высадка на клетку суши рядом с целью, транспорт встаёт на соседнюю с ней воду
 * (лучше — ещё и соседнюю с городом: оттуда бьёт морская пехота), порт — ближайший свой город у того же
 * водоёма; поход за море задумывается, только если транспорт у игрока есть или порт может его построить.
 *
 * <p>Новую цель игрок ищет, когда у него достаточно городов. Своя защита не сравнивается с чужой
 * угрозой: во время войны та растёт с обеих сторон, и сравнение запрещало бы наступать навсегда; города
 * без гарнизона не остаются и так — в поход уходят только лишние бойцы ({@link ForceRecruiter}).
 * Город того, с кем мир, для которого нужной атаки не набрать и полной группой ({@link Forces#groupCapacity}: на
 * каждое место нападающего в {@code maxGroup} — свой боец или лучший тип, какой строят города), целью не бывает: ради
 * неприступного города новой войны ИИ не начинает; ставший таким до выступления — бросается, выступивший поход за это
 * не бросается. Город того, с кем уже война, берётся осадой волнами ({@link #wave}): нужная атака похода — не больше
 * полной группы, группа выступает полной и бьёт, пока не иссякнет, следующий поход — на тот же город, где защитников
 * уже меньше. Ценность цели — по всей нужной атаке ({@link #need}), поэтому крепость выбирается, когда целей легче нет.
 */
public final class TargetPlanner implements WarPlanner {

    private final MilitaryAi.Weights weights;

    public TargetPlanner(MilitaryAi.Weights weights) {
        this.weights = weights;
    }

    @Override
    public Campaign current(World world, int player) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player) {
                continue;
            }
            int order = world.units().order(unit);
            if (order == UnitOrder.ASSAULT.ordinal() || order == UnitOrder.FERRY.ordinal()
                    || order == UnitOrder.ESCORT.ordinal()) {
                int tile = world.units().goal(unit);
                Campaign campaign = describe(world, player, world.cityAt(tile), new LandRoutes(),
                        Forces.groupCapacity(world, player, weights.maxGroup()));
                return campaign != null ? campaign
                        : new Campaign(player, World.NONE, tile, World.NONE, false, World.NONE, World.NONE, World.NONE, 0, 0, 0);
            }
        }
        return null;
    }

    @Override
    public Campaign[] running(World world, int player) {
        Campaign[] found = new Campaign[4];
        int count = 0;
        long capacity = -1;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player) {
                continue;
            }
            int order = world.units().order(unit);
            if (order != UnitOrder.ASSAULT.ordinal() && order != UnitOrder.FERRY.ordinal()
                    && order != UnitOrder.ESCORT.ordinal()) {
                continue;
            }
            int tile = world.units().goal(unit);
            boolean known = false;
            for (int i = 0; i < count; i++) {
                known |= found[i].targetTile() == tile;
            }
            if (known) {
                continue;
            }
            if (count == found.length) {
                found = java.util.Arrays.copyOf(found, count * 2);
            }
            if (capacity < 0) {
                capacity = Forces.groupCapacity(world, player, weights.maxGroup());
            }
            Campaign campaign = describe(world, player, world.cityAt(tile), new LandRoutes(), capacity);
            found[count++] = campaign != null ? campaign
                    : new Campaign(player, World.NONE, tile, World.NONE, false, World.NONE, World.NONE, World.NONE, 0, 0, 0);
        }
        return java.util.Arrays.copyOf(found, count);
    }

    @Override
    public Campaign another(World world, int player, Campaign[] running, int[] busy) {
        return best(world, player, running, true, busy, World.NONE);
    }

    @Override
    public Campaign plan(World world, int player, int rival) {
        Campaign current = current(world, player);
        if (current != null) {
            return current.city() == World.NONE ? null : current;
        }
        return best(world, player, new Campaign[0], false, NO_THEATRES, rival);
    }

    /**
     * Лучшая цель из тех, на которые ещё не идут.
     *
     * @param warOnly только города тех, с кем игрок уже воюет: второй войны разом ИИ не начинает
     * @param busy    места сбора ждущих замыслов: цели на их театрах ({@link Forces#sameTheatre}) не предлагать
     * @param rival   с кем можно начать новую войну ({@link WarPlanner#plan(World, int, int)})
     */
    private Campaign best(World world, int player, Campaign[] running, boolean warOnly, int[] busy, int rival) {
        if (world.cityCountOf(player) < weights.minCities()) {
            return null;
        }
        Campaign best = null;
        long bestScore = 0;
        LandRoutes routes = new LandRoutes();
        int champion = Forces.champion(world, player);
        // Новой целью бывает только город, который по силам полной группе; идущий замысел это не обрывает — его
        // судит MilitaryAi.alive (выступивший за это не бросается).
        long capacity = Forces.groupCapacity(world, player, weights.maxGroup());
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            if (owner == player || owner >= world.playerCount() || !world.playerAlive(owner)) {
                continue;
            }
            boolean war = DiplomacyRules.atWar(world, player, owner);
            boolean taken = false;
            for (Campaign other : running) {
                taken |= other.targetTile() == world.cities().tile(city);
            }
            if (taken || warOnly && !war) {
                continue;
            }
            // Сделок, не отслуживших срок, ИИ войной не срывает.
            // Новую войну — только с тем, на кого выпал кубик войны (WarDecision).
            if (!war && (rival != ANY_RIVAL && owner != rival || !weights.startWars()
                    || DiplomacyRules.canDeclareWar(world, player, owner) != DiplomacyRules.War.OK
                    || DealRules.bound(world, player, owner))) {
                continue;
            }
            Campaign campaign = describe(world, player, city, routes, capacity);
            if (campaign == null || campaign.need() > capacity || busy(world, campaign, busy)) {
                continue;
            }
            // Сумма сил ещё не шансы: город, где даже лучшему нападающему игрока защитника не измотать, новой
            // целью не становится — группа, дойдя, сняла бы осаду на следующий ход. Начатый поход это не
            // обрывает: оборону к его приходу может размягчить обстрел.
            if (champion != World.NONE && CombatRules.odds(world, world.unitTypes().get(champion),
                    world.cities().tile(city)) * 1000 < weights.wearPermille()) {
                continue;
            }
            long score = score(world, campaign, war);
            if (score > bestScore) {
                bestScore = score;
                best = campaign;
            }
        }
        return best;
    }

    /**
     * Цель, ради которой стоит бросить застрявший замысел: лучшая из тех, на которые не идут, если она ценнее его;
     * ценность застрявшего гаснет с просрочкой — {@code терпение / (терпение + просрочка)}.
     */
    @Override
    public Campaign instead(World world, int player, Campaign[] running, Campaign stuck, int overdue, int enemy) {
        if (stuck.city() == World.NONE) {
            return null;
        }
        Campaign rival = best(world, player, running, running.length > 0 && running[0] != stuck, NO_THEATRES, enemy);
        if (rival == null) {
            return null;
        }
        long worth = score(world, stuck, DiplomacyRules.atWar(world, player, stuck.enemy())) * weights.patience()
                / (weights.patience() + overdue);
        return score(world, rival, DiplomacyRules.atWar(world, player, rival.enemy())) > worth ? rival : null;
    }

    private static final int[] NO_THEATRES = new int[0];

    /** На одном ли театре замысел с каким-нибудь из этих мест сбора ({@link Forces#sameTheatre}). */
    private static boolean busy(World world, Campaign campaign, int[] busy) {
        for (int each : busy) {
            if (Forces.sameTheatre(world, each, campaign.muster())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Чем выше, тем лучше цель: ценность за всю нужную атаку ({@link #need}, а не волну похода) и путь (каждый шаг пути
     * стоит {@code distanceCost} атаки).
     */
    private long score(World world, Campaign campaign, boolean war) {
        int value = world.cities().population(campaign.city()) + 2 + (world.cities().isCapital(campaign.city()) ? 2 : 0);
        long score = value * 1_000_000L / (need(world, campaign.city()) + (long) campaign.steps() * weights.distanceCost()
                + 1);
        if (campaign.overseas()) {
            score = score * 100 / weights.overseasPercent();
        }
        return war ? score * weights.warPercent() / 100 : score;
    }

    /**
     * Как добраться до города: замысел с местом сбора, высадкой и нужной атакой.
     *
     * @return {@code null} — города нет, он свой или добраться до него нечем
     */
    Campaign describe(World world, int player, int city) {
        return describe(world, player, city, new LandRoutes(), Forces.groupCapacity(world, player, weights.maxGroup()));
    }

    /**
     * Вся нужная атака на город: {@code siegePercent} от его защиты вместе с подмогой вокруг ({@link #relief}).
     */
    long need(World world, int city) {
        return Math.max(1, (CombatRules.defensePower(world, world.cities().tile(city)) + relief(world, city))
                * weights.siegePercent() / 100);
    }

    /**
     * Нужная атака похода: на город того, с кем уже война, — не больше полной группы ({@code capacity}): осада волнами,
     * каждая группа бьёт, пока не иссякнет, и измотанный ею гарнизон добивает следующая. На город того, с кем мир, —
     * вся: новой войны ради неприступного города ИИ не начинает.
     */
    private static long wave(World world, int player, int city, long need, long capacity) {
        return DiplomacyRules.atWar(world, player, world.cities().owner(city)) ? Math.max(1, Math.min(need, capacity)) : need;
    }

    /**
     * @param routes   память о разливе от места сбора: одна на перебор целей одного игрока
     * @param capacity сколько атаки соберёт полная группа игрока ({@link Forces#groupCapacity}) — предел волны
     */
    private Campaign describe(World world, int player, int city, LandRoutes routes, long capacity) {
        if (city == World.NONE || world.cities().owner(city) == player) {
            return null;
        }
        int tile = world.cities().tile(city);
        long need = wave(world, player, city, need(world, city), capacity);
        GridTopology grid = world.map().grid();
        int continent = world.continentOf(tile);
        int muster = World.NONE;
        for (int own = 0; own < world.cities().count(); own++) {
            int ownTile = world.cities().tile(own);
            if (world.cities().owner(own) == player && world.continentOf(ownTile) == continent
                    && (muster == World.NONE || grid.distance(ownTile, tile) < grid.distance(muster, tile))) {
                muster = ownTile;
            }
        }
        // Плацдарм из одного города армии не выставит, а подкрепления на чужой материк посуху не дойдут: пока своих
        // городов там мало, войска везут из дома морем.
        int footholds = 0;
        for (int own = 0; own < world.cities().count(); own++) {
            footholds += world.cities().owner(own) == player && world.continentOf(world.cities().tile(own)) == continent ? 1 : 0;
        }
        if (muster != World.NONE && footholds < weights.beachheadCities()) {
            Campaign bySea = overseas(world, player, city, need, routes);
            if (bySea == null) {
                // Город в глубине материка: везти к своему плацдарму и идти от него посуху.
                bySea = viaBeachhead(world, player, city, need, muster, routes);
            }
            if (bySea != null) {
                return bySea;
            }
        }
        // Один материк — ещё не дорога: чужой город на перешейке посуху не обойти.
        if (muster != World.NONE && routes.reaches(world, player, muster, tile)) {
            int steps = routes.landSteps(world, player, muster, tile);
            return new Campaign(player, city, tile, world.cities().owner(city), false, muster, World.NONE, World.NONE, need,
                    steps, turns(steps, landMoves(world, player)));
        }
        return overseas(world, player, city, need, routes);
    }

    /** Ходов на путь в столько шагов при такой скорости (в обычных очках движения). */
    private static int turns(int steps, int moves) {
        return (steps + moves - 1) / Math.max(1, moves);
    }

    /** Скорость сухопутной группы: у лучшего нападающего игрока (его ведут в поход первым). */
    private static int landMoves(World world, int player) {
        int champion = Forces.champion(world, player);
        return champion == World.NONE ? 1 : world.unitTypes().get(champion).moves();
    }

    /** Скорость конвоя из порта: у самого быстрого транспорта, какой у игрока есть или какой порт построит. */
    private static int seaMoves(World world, int player, int port) {
        int moves = 1;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && Forces.transport(world.units().def(unit))) {
                moves = Math.max(moves, world.units().def(unit).moves());
            }
        }
        int city = world.cityAt(port);
        for (int type = 0; city != World.NONE && type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (Forces.transport(def) && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                moves = Math.max(moves, def.moves());
            }
        }
        return moves;
    }

    /**
     * Память одного перебора целей игрока: разлив посуху от места сбора (пока оно то же), разливы по воде от портов
     * и силы по материкам.
     */
    private static final class LandRoutes {
        private int from = World.NONE;
        private LandReach reach;
        private SeaReach[] seas = new SeaReach[4];
        private int ports;
        /** Сила свободных нападающих игрока по материкам: номер материка и сумма, парами по порядку появления. */
        private int[] continents = new int[4];
        private long[] powers = new long[4];
        private int known;

        /** Сумма атаки нападающих игрока на материке: свободных и уже набранных в поход на эту цель. */
        long power(World world, int player, int continent, int targetTile) {
            for (int i = 0; i < known; i++) {
                if (continents[i] == continent) {
                    return powers[i];
                }
            }
            long sum = 0;
            for (int unit = 0; unit < world.units().slots(); unit++) {
                // Уже набранные в поход считаются тоже: иначе порт менялся бы, едва бойцы получат приказ.
                boolean enlisted = world.units().exists(unit) && world.units().owner(unit) == player
                        && world.units().order(unit) == UnitOrder.ASSAULT.ordinal() && world.units().goal(unit) == targetTile
                        && world.units().carrier(unit) == World.NONE;
                if ((enlisted || Forces.free(world, player, unit)) && Forces.attacker(world.units().def(unit))
                        && world.continentOf(world.units().tile(unit)) == continent) {
                    sum += CombatRules.attackPower(world, unit);
                }
            }
            if (known == continents.length) {
                continents = java.util.Arrays.copyOf(continents, known * 2);
                powers = java.util.Arrays.copyOf(powers, known * 2);
            }
            continents[known] = continent;
            powers[known++] = sum;
            return sum;
        }

        /** Есть ли у города соседняя клетка, до которой можно дойти от места сбора. */
        boolean reaches(World world, int player, int muster, int target) {
            return land(world, player, muster).nextTo(target);
        }

        /** Шагов от места сбора до соседней с городом клетки и в него. */
        int landSteps(World world, int player, int muster, int target) {
            return land(world, player, muster).stepsNextTo(target);
        }

        private LandReach land(World world, int player, int muster) {
            if (from != muster) {
                from = muster;
                reach = new LandReach(world, player, muster);
            }
            return reach;
        }

        /** Шагов морем от порта до клетки воды; {@link SeaReach#UNREACHED} — не доплыть. */
        int seaSteps(World world, int port, int water) {
            for (int i = 0; i < ports; i++) {
                if (seas[i].port() == port) {
                    return seas[i].steps(water);
                }
            }
            if (ports == seas.length) {
                seas = java.util.Arrays.copyOf(seas, ports * 2);
            }
            seas[ports] = new SeaReach(world, port);
            return seas[ports++].steps(water);
        }
    }

    /**
     * Поход к городу в глубине чужого материка через свой плацдарм: транспорт встаёт у своего города на
     * том материке, войска сходят в него и идут к цели посуху.
     *
     * @return {@code null} — плацдарм не у воды, порта дома нет или везти нечем
     */
    private Campaign viaBeachhead(World world, int player, int city, long need, int beachhead, LandRoutes routes) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int continent = world.continentOf(beachhead);
        int bestDrop = World.NONE;
        int bestPort = World.NONE;
        int bestSteps = SeaReach.UNREACHED;
        for (int d = 0; d < directions; d++) {
            int drop = neighbors[beachhead * directions + d];
            if (drop == GridTopology.NO_TILE || !world.map().isWater(drop) || Forces.foreign(world, player, drop)) {
                continue;
            }
            int port = port(world, player, world.waterBodyOf(drop), drop, continent, world.cities().tile(city), need, routes);
            int steps = port == World.NONE ? SeaReach.UNREACHED : routes.seaSteps(world, port, drop);
            if (steps != SeaReach.UNREACHED && (bestPort == World.NONE || steps < bestSteps)) {
                bestPort = port;
                bestDrop = drop;
                bestSteps = steps;
            }
        }
        int landSteps = routes.landSteps(world, player, beachhead, world.cities().tile(city));
        if (bestPort == World.NONE || landSteps == LandReach.UNREACHED || !canShip(world, player, bestPort)) {
            return null;
        }
        int turns = turns(bestSteps, seaMoves(world, player, bestPort)) + turns(landSteps, landMoves(world, player));
        return new Campaign(player, city, world.cities().tile(city), world.cities().owner(city), true, bestPort, beachhead,
                bestDrop, need, bestSteps + landSteps, turns);
    }

    /**
     * Подмога гарнизону: юниты владельца города вокруг него (не дальше {@code reliefRadius}, на его материке),
     * каждый — здоровье на большее из атаки и защиты: войдёт в город или ударит по стоящей рядом группе. Берётся
     * долей {@code reliefPercent}.
     */
    private long relief(World world, int city) {
        GridTopology grid = world.map().grid();
        int tile = world.cities().tile(city);
        int owner = world.cities().owner(city);
        int continent = world.continentOf(tile);
        long sum = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != owner) {
                continue;
            }
            int at = world.units().tile(unit);
            if (at == tile || grid.distance(at, tile) > weights.reliefRadius() || world.continentOf(at) != continent) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            sum += (long) world.units().hitPoints(unit) * Math.max(def.attack(), def.defense());
        }
        return sum * weights.reliefPercent() / 100;
    }

    /** Поход морем: лучшая высадка и порт к ней; {@code null} — нет ни того, ни другого или нечем везти. */
    private Campaign overseas(World world, int player, int city, long need, LandRoutes routes) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int tile = world.cities().tile(city);
        int continent = world.continentOf(tile);
        int bestLanding = World.NONE;
        int bestDrop = World.NONE;
        int bestPort = World.NONE;
        int bestSteps = SeaReach.UNREACHED;
        int bestCost = Integer.MAX_VALUE;
        for (int d = 0; d < directions; d++) {
            int landing = neighbors[tile * directions + d];
            if (landing == GridTopology.NO_TILE || world.map().isWater(landing) || world.map().impassable(landing)
                    || world.continentOf(landing) != continent || world.cityAt(landing) != World.NONE
                    || Forces.foreign(world, player, landing)) {
                continue;
            }
            for (int e = 0; e < directions; e++) {
                int drop = neighbors[landing * directions + e];
                if (drop == GridTopology.NO_TILE || !world.map().isWater(drop) || Forces.foreign(world, player, drop)) {
                    continue;
                }
                int port = port(world, player, world.waterBodyOf(drop), drop, continent, world.cities().tile(city), need, routes);
                int steps = port == World.NONE ? SeaReach.UNREACHED : routes.seaSteps(world, port, drop);
                if (steps == SeaReach.UNREACHED) {
                    continue;
                }
                // Вода рядом с самим городом лучше: оттуда морская пехота бьёт с борта — за это не жалко
                // пары лишних клеток пути.
                int cost = steps + (grid.distance(drop, tile) == 1 ? 0 : weights.adjacentDrop());
                if (cost < bestCost) {
                    bestCost = cost;
                    bestLanding = landing;
                    bestDrop = drop;
                    bestPort = port;
                    bestSteps = steps;
                }
            }
        }
        if (bestPort == World.NONE || !canShip(world, player, bestPort)) {
            return null;
        }
        return new Campaign(player, city, tile, world.cities().owner(city), true, bestPort, bestLanding, bestDrop, need,
                bestSteps, turns(bestSteps, seaMoves(world, player, bestPort)));
    }

    /**
     * Свой город у этого водоёма, но не на материке цели (оттуда везти незачем): ближайший к клетке из тех,
     * на чьей суше свободных нападающих хватает на поход; если таких нет — тот, где их больше (при равенстве —
     * ближайший). Иначе портом становилась одинокая база у берега врага, где грузить некого.
     * {@link World#NONE} — такого города нет.
     */
    private static int port(World world, int player, int body, int near, int targetContinent, int targetTile,
                            long need, LandRoutes routes) {
        GridTopology grid = world.map().grid();
        int port = World.NONE;
        long portPower = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            int tile = world.cities().tile(city);
            if (world.cities().owner(city) != player || world.continentOf(tile) == targetContinent
                    || !Forces.touches(world, tile, body)) {
                continue;
            }
            long power = Math.min(need, routes.power(world, player, world.continentOf(tile), targetTile));
            if (port == World.NONE || power > portPower
                    || power == portPower && grid.distance(tile, near) < grid.distance(port, near)) {
                port = tile;
                portPower = power;
            }
        }
        return port;
    }

    /**
     * Есть ли чем везти войска из порта: свой транспорт у его воды или порт может такой построить — и есть
     * ли чем его охранять (боевой корабль у той же воды, или порт может его построить): конвой без охраны из
     * порта не выйдет ({@link Convoy}), и войска ждали бы в нём без конца.
     */
    private static boolean canShip(World world, int player, int port) {
        boolean transport = false;
        boolean alone = true;
        boolean escort = false;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            if ((Forces.transport(def) || Forces.warship(def)) && (world.units().tile(unit) == port
                    || world.map().isWater(world.units().tile(unit))
                    && Forces.touches(world, port, world.waterBodyOf(world.units().tile(unit)))
                    && Forces.nearPort(world, world.units().tile(unit), port))) {
                transport |= Forces.transport(def);
                alone &= !Forces.transport(def) || Forces.selfEscorting(def);
                escort |= Forces.warship(def);
            }
        }
        int city = world.cityAt(port);
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if ((Forces.transport(def) || Forces.warship(def))
                    && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                if (Forces.transport(def) && !transport) {
                    transport = true;
                    alone = Forces.selfEscorting(def);
                }
                escort |= Forces.warship(def);
            }
        }
        return transport && (escort || alone);
    }
}
