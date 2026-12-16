package dev.game4x.core.ai;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityFounding;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CityWorkers;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.mechanics.WorkRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;

/**
 * Где ИИ ставит города: оценка клетки как места под город и выбор лучшего места для поселенца.
 * Вся логика выбора места — в этом классе и его {@link Weights}: чтобы переписать её, остальной ИИ
 * трогать не нужно, он знает только {@link #score} и {@link #best}.
 *
 * <p>Место ценится по округе, которую город будет обрабатывать: урожай клеток (по правилам,
 * {@link CityYield#food(World, int, int)} и соседние) плюс то, что из них выйдет после рабочих,
 * плюс ресурсы — чем реже ресурс на карте, тем дороже; клетки чужие и уже поделённые между городами
 * не стоят ничего, а поделённые ещё и штрафуются: округи городов стараются не пересекаться. Вода у самой клетки города
 * умножает оценку: река — сильнее всего, озеро — слабее, морской берег — немного, а мореходам
 * заметно. Проценты воды складываются и прикладываются один раз. Далеко от своих городов — хуже.
 *
 * <p>Один экземпляр — на один ход одного игрока: он помнит, какие клетки уже заняты городами и
 * какие места обещаны другим поселенцам ({@link #reserve}).
 */
public final class CitySites {

    /** Оценка клетки, где город основать нельзя. */
    public static final int NO_SITE = Integer.MIN_VALUE;

    /**
     * Числа оценки места. Оценка — сумма цен клеток округи в весах урожая, поэтому остальные числа
     * соизмеримы с ценой клетки: луг без улучшений стоит {@code 2 * food}.
     *
     * @param food             цена единицы еды клетки округи; так же щиты и торговля
     * @param potentialPercent какая доля будущей прибавки от шахты или орошения идёт в цену клетки
     * @param sharedPenalty    штраф за клетку округи, которую уже может обрабатывать другой город:
     *                         такая клетка месту ничего не даёт и ещё отнимает столько — округи
     *                         городов не должны пересекаться
     * @param riverPercent     на сколько процентов оценка места больше, если вдоль клетки города течёт
     *                         река: пресная вода, торговля, орошение
     * @param lakePercent      то же для озера по соседству, когда реки нет: пресная вода без остального
     * @param coastPercent     то же для морского берега: гавань и корабли
     * @param seafaringCoastPercent берег для цивилизации мореходов ({@link CivDef#SEAFARING}) — вместо
     *                         {@code coastPercent}
     * @param resource         прибавка за ресурс в округе сверх его урожая, когда он встречается на карте
     *                         так же часто, как ресурсы в среднем; ресурс вдвое реже стоит вдвое дороже
     * @param resourceMaxPercent предел этой прибавки для самых редких, в процентах от {@code resource}
     * @param spacing          на таком расстоянии от ближайшего своего города место ещё не «далеко»
     * @param sprawl           штраф за каждый шаг дальше этого
     * @param turn             штраф за каждый ход пути поселенца
     * @param firstCityTurn    тот же штраф для первого города игрока: в начале партии ход дороже
     * @param minScore         место с оценкой ниже этой города не стоит
     * @param searchTurns      дальше стольких ходов пути поселенец место не ищет
     */
    public record Weights(int food, int shields, int commerce, int potentialPercent, int sharedPenalty,
                          int riverPercent, int lakePercent, int coastPercent, int seafaringCoastPercent,
                          int resource, int resourceMaxPercent, int spacing, int sprawl, int turn,
                          int firstCityTurn, int minScore, int searchTurns) {

        public static final Weights DEFAULT = new Weights(4, 3, 2, 50, 8, 60, 25, 25, 50, 10, 400, 5, 6, 6, 30,
                90, 12);
    }

    private final World world;
    private final int player;
    private final Weights weights;
    private final WorldMap map;
    private final GridTopology grid;
    /** Клетки, которые уже может обрабатывать какой-нибудь город — стоящий или обещанный поселенцу. */
    private final long[] shared;
    /** Клетки слишком близко к стоящим городам ({@link CityFounding#markTooClose}) и состав городов, для которого они отмечены. */
    private final long[] tooClose;
    private int tooCloseVersion;
    /** Клетки своих городов и мест, обещанных своим поселенцам. */
    private int[] anchors = new int[8];
    private int anchorCount;
    /** Сколько из них — обещанные места: они в конце списка. */
    private int reserved;
    private final int[] area = new int[CityWorkers.MAX_WORK_AREA];
    private final boolean canMine;
    private final boolean canIrrigate;
    /** Прибавка месту за ресурс каждого типа: по редкости на карте. */
    private final int[] resourceValue;
    /** На сколько процентов морской берег увеличивает оценку для этого игрока. */
    private final int coastPercent;

    public CitySites(World world, int player) {
        this(world, player, Weights.DEFAULT);
    }

    public CitySites(World world, int player, Weights weights) {
        this(world, player, weights, true);
    }

    /**
     * Оценка мест без мест, обещанных поселенцам: каждое место — как если бы туда никто не шёл. Для разбора партии:
     * сравнить место, где поселенец основал город, с тем, что ему предлагалось, — своё обещанное место иначе
     * закрыто и для самого поселенца.
     */
    public static CitySites unreserved(World world, int player) {
        return new CitySites(world, player, Weights.DEFAULT, false);
    }

    private CitySites(World world, int player, Weights weights, boolean holdGoals) {
        this.world = world;
        this.player = player;
        this.weights = weights;
        this.map = world.map();
        this.grid = map.grid();
        this.shared = Bits.create(grid.tileCount());
        this.tooClose = Bits.create(grid.tileCount());
        CityFounding.markTooClose(world, tooClose);
        this.tooCloseVersion = world.cityVersion();
        this.canMine = world.rules().job(Job.MINE) != null;
        this.canIrrigate = world.rules().job(Job.IRRIGATION) != null;
        CivDef civ = world.players().playerCiv(player);
        this.coastPercent = civ != null && civ.traits().contains(CivDef.SEAFARING)
                ? weights.seafaringCoastPercent() : weights.coastPercent();
        this.resourceValue = resourceValues();
        for (int city = 0; city < world.cities().count(); city++) {
            share(world.cities().tile(city));
            if (world.cities().owner(city) == player) {
                anchor(world.cities().tile(city));
            }
        }
        // Поселенцы, которые уже идут основывать город, своё место держат.
        for (int unit = 0; holdGoals && unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player
                    && world.units().order(unit) == UnitOrder.GO_TO.ordinal()
                    && world.units().def(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)
                    && canFound(world.units().goal(unit))) {
                reserve(world.units().goal(unit));
            }
            // И транспорты, везущие поселенцев за море ({@link Colonists}), — место, куда плывут.
            if (holdGoals && world.units().exists(unit) && world.units().owner(unit) == player
                    && world.units().order(unit) == UnitOrder.COLONIZE.ordinal() && canFound(world.units().goal(unit))) {
                reserve(world.units().goal(unit));
            }
        }
    }

    /**
     * Цена ресурса каждого типа: обратно пропорциональна числу его месторождений на карте. Ресурс,
     * которого столько же, сколько в среднем приходится на тип, стоит {@code weights.resource}.
     */
    private int[] resourceValues() {
        int types = map.resourceTypes().size();
        int[] count = new int[types];
        int total = 0;
        int present = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int resource = map.resourceIndex(tile);
            if (resource >= 0 && resource < types) {
                present += count[resource]++ == 0 ? 1 : 0;
                total++;
            }
        }
        int[] value = new int[types];
        int limit = weights.resource() * weights.resourceMaxPercent() / 100;
        for (int type = 0; type < types; type++) {
            if (count[type] > 0) {
                // resource * (total / present) / count — средняя частота, делённая на свою.
                value[type] = (int) Math.min(limit, (long) weights.resource() * total / ((long) present * count[type]));
            }
        }
        return value;
    }

    /** Место обещано поселенцу: другим оно и клетки рядом уже не подходят, а его округа поделена. */
    public void reserve(int tile) {
        share(tile);
        anchor(tile);
        reserved++;
    }

    /** Можно ли игроку основать город на клетке — по правилам, но без перебора городов на каждую клетку. */
    private boolean canFound(int tile) {
        if (tooCloseVersion != world.cityVersion()) {
            // За ход игрока город мог появиться или пропасть.
            CityFounding.markTooClose(world, tooClose);
            tooCloseVersion = world.cityVersion();
        }
        return CityFounding.canFound(world, player, tile, tooClose) == CityFounding.FoundCity.OK;
    }

    private void share(int center) {
        int count = CityWorkers.workArea(world, center, area);
        for (int i = 0; i < count; i++) {
            Bits.set(shared, area[i]);
        }
    }

    private void anchor(int tile) {
        if (anchorCount == anchors.length) {
            anchors = Arrays.copyOf(anchors, anchorCount * 2);
        }
        anchors[anchorCount++] = tile;
    }

    /**
     * Оценка клетки как места под город игрока, без оглядки на то, кто и сколько будет туда идти.
     *
     * @return оценка — чем больше, тем лучше — или {@link #NO_SITE}, если город здесь основать нельзя
     */
    public int score(int tile) {
        return score(tile, false);
    }

    /**
     * Оценка места за морем: та же, но «далеко от своих городов» считается только от своих городов и обещанных мест
     * на материке самого места. Первый город на чужом берегу ничем не дальше первого города партии: путь туда — ходы
     * плавания, их вычитает {@link #overseas}, а не шаги по карте до ближнего своего города.
     */
    public int overseasScore(int tile) {
        return score(tile, true);
    }

    private int score(int tile, boolean overseas) {
        if (!canFound(tile)) {
            return NO_SITE;
        }
        int minDistance = world.rules().minCityDistance();
        int nearest = Integer.MAX_VALUE;
        int continent = world.continentOf(tile);
        int counted = 0;
        for (int i = 0; i < anchorCount; i++) {
            int distance = grid.distance(tile, anchors[i]);
            // Обещанное место — уже почти город: вплотную к нему не селимся.
            if (i >= anchorCount - reserved && distance < minDistance) {
                return NO_SITE;
            }
            if (overseas && world.continentOf(anchors[i]) != continent) {
                continue;
            }
            counted++;
            nearest = Math.min(nearest, distance);
        }
        int score = resourceValue(tile);
        int count = CityWorkers.workArea(world, tile, area);
        for (int i = 0; i < count; i++) {
            if (area[i] != tile) {
                score += tileValue(area[i]);
            }
        }
        score = score * (100 + waterPercent(tile)) / 100;
        if (counted > 0 && nearest > weights.spacing()) {
            score -= weights.sprawl() * (nearest - weights.spacing());
        }
        return score;
    }

    /** Сколько клетка округи прибавляет месту. */
    private int tileValue(int tile) {
        int owner = world.tileOwner(tile);
        if (owner != World.NONE && owner != player || world.cityAt(tile) != World.NONE) {
            return 0;
        }
        if (Bits.get(shared, tile)) {
            return -weights.sharedPenalty();
        }
        int improvements = world.tileImprovements(tile);
        int value = weights.food() * CityYield.food(world, tile, improvements)
                + weights.shields() * CityYield.shields(world, tile, improvements)
                + weights.commerce() * CityYield.commerce(world, tile, improvements);
        // Что с клетки получится, когда до неё дойдут рабочие: лучшее из шахты и орошения.
        int mine = canMine && !Job.MINE.in(improvements) ? weights.shields() * WorkRules.bonus(world, tile, Job.MINE) : 0;
        int irrigation = canIrrigate && !Job.IRRIGATION.in(improvements)
                ? weights.food() * WorkRules.bonus(world, tile, Job.IRRIGATION) : 0;
        value += Math.max(mine, irrigation) * weights.potentialPercent() / 100;
        value += resourceValue(tile);
        return value;
    }

    private int resourceValue(int tile) {
        int resource = map.resourceIndex(tile);
        return resource >= 0 && resource < resourceValue.length ? resourceValue[resource] : 0;
    }

    /**
     * На сколько процентов вода у клетки города увеличивает оценку места: река или, без неё, озеро,
     * плюс морской берег. Урожай клетки под городом от рельефа не зависит и в оценку не идёт.
     */
    private int waterPercent(int tile) {
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        boolean lake = false;
        boolean sea = false;
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && map.isWater(next)) {
                lake |= world.freshWater(next);
                sea |= !world.freshWater(next);
            }
        }
        return (map.rivers().borders(tile) ? weights.riverPercent() : lake ? weights.lakePercent() : 0)
                + (sea ? coastPercent : 0);
    }

    /**
     * Лучшее место под город для юнита-поселенца: оценка места минус цена пути до него.
     *
     * @param reach рабочая память разлива этого потока
     * @return номер клетки (может быть та, где юнит стоит) или {@link GridTopology#NO_TILE}, если
     *         в пределах поиска нет места, которое стоит города
     */
    public int best(int unit, Reach reach) {
        int full = world.units().def(unit).moves() * world.moveScale();
        boolean homeless = world.cityCountOf(player) == 0;
        // Державе, у которой были города и не осталось ни одного, любой город лучше никакого: нижней оценки места
        // для неё нет, и место она ищет дальше обычного — по всему, куда дойдёт. Иначе поселенец последней державы
        // стоял часовым сотни ходов в чужих границах (standard3: 23 державы без городов к концу партии). Первый
        // город партии по-прежнему ищет место не хуже нижней оценки и не дальше searchTurns.
        boolean lost = homeless && world.players().playerCitiesFounded(player) > 0;
        reach.flood(world, unit, lost ? Integer.MAX_VALUE / 2 : weights.searchTurns() * full);
        int turnCost = homeless ? weights.firstCityTurn() : weights.turn();
        int minScore = minScore();
        int best = GridTopology.NO_TILE;
        int bestScore = NO_SITE;
        for (int i = 0; i < reach.count(); i++) {
            int tile = reach.tile(i);
            int score = score(tile);
            if (score == NO_SITE || score < minScore) {
                continue;
            }
            score -= turnCost * Reach.turns(world, unit, reach.cost(tile));
            // Клетки идут от ближних к дальним: при равной оценке остаётся ближняя.
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /**
     * Сколько рабочих игроку держать ({@link WorkerNeed}): считается один раз на ход игрока, спрашивает каждый
     * его город.
     */
    public int workersWanted() {
        if (workersWanted < 0) {
            workersWanted = WorkerNeed.wanted(world, player,
                    WorkerPlanner.danger(world, player, new Reach(world.map().grid())));
        }
        return workersWanted;
    }

    private int workersWanted = -1;

    /**
     * Есть ли рядом с клеткой место, которое стоит города, — чтобы решить, нужен ли городу поселенец.
     * Дойдёт ли туда поселенец, здесь не проверяется.
     *
     * @param radius на сколько шагов от клетки смотреть
     */
    public boolean anyNear(int center, int radius) {
        int[] around = new int[(2 * radius + 1) * (2 * radius + 1)];
        int count = grid.area(center, radius, around);
        boolean ferry = canFerry();
        int continent = world.continentOf(center);
        for (int i = 0; i < count; i++) {
            // Место на другом берегу — только когда есть на чём туда плыть ({@link Colonists}): иначе поселенец
            // стоял бы часовым без дела.
            if (!ferry && world.continentOf(around[i]) != continent) {
                continue;
            }
            if (Colonists.occupied(world, player, around[i])) {
                // На месте чужой юнит — поселенцу туда не встать. Без этой проверки шесть городов Египта строили
                // поселенцев ради клетки, где стоял немецкий поселенец, и те вливались обратно: 310 за партию
                // (standard3 v4, seed 53).
                continue;
            }
            int score = score(around[i]);
            if (score != NO_SITE && score >= weights.minScore()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Лучшее место под город за морем для поселенцев из порта: на другом материке, у воды, что касается порта,
     * по {@link #overseasScore} минус ходы плавания ({@code turn} за ход по прямой со скоростью {@code speed} клеток за
     * ход). Пути корабля не проверяет — это дело {@link Colonists}.
     *
     * @param skip место, которое уже пробовали и куда не доплыть, или {@link GridTopology#NO_TILE}
     * @return клетка или {@link GridTopology#NO_TILE}
     */
    public int overseas(int port, int speed, int skip) {
        int[] candidates = overseasCandidates();
        int continent = world.continentOf(port);
        int best = GridTopology.NO_TILE;
        int bestScore = NO_SITE;
        for (int candidate : candidates) {
            if (candidate == skip || world.continentOf(candidate) == continent || !Forces.sharesWater(world, port, candidate)
                    || Colonists.occupied(world, player, candidate)) {
                continue;
            }
            int score = overseasScore(candidate);
            if (score == NO_SITE) {
                continue;
            }
            // Место за морем стоит столько, сколько стоит, если доплыть: на долю риска потерять транспорт меньше.
            score = (int) ((long) score * seaSafePercent / 100);
            if (score < minScore()) {
                continue;
            }
            int distance = grid.distance(port, candidate);
            score -= weights.turn() * ((distance + Math.max(1, speed) - 1) / Math.max(1, speed));
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Ниже какой оценки место города не стоит: {@code minScore}, а державе, у которой были города и не осталось ни
     * одного, — любое место, где город основать можно.
     */
    private int minScore() {
        return world.cityCountOf(player) == 0 && world.players().playerCitiesFounded(player) > 0 ? NO_SITE + 1
                : weights.minScore();
    }

    /**
     * Какая доля мест за морем доходит до берега: {@code 100 − риск} в процентах ({@link Colonists#safety}). По
     * умолчанию — все.
     */
    public void seaSafety(int percent) {
        seaSafePercent = Math.max(0, Math.min(100, percent));
    }

    private int seaSafePercent = 100;

    /** Клетки суши, где город игрока стоит своих денег по {@link #overseasScore}; считаются раз на ход игрока. */
    private int[] overseasCandidates() {
        if (overseasCandidates == null) {
            int[] found = new int[16];
            int count = 0;
            for (int tile = 0; tile < grid.tileCount(); tile++) {
                if (map.isWater(tile)) {
                    continue;
                }
                int score = overseasScore(tile);
                if (score != NO_SITE && score >= minScore()) {
                    if (count == found.length) {
                        found = Arrays.copyOf(found, count * 2);
                    }
                    found[count++] = tile;
                }
            }
            overseasCandidates = Arrays.copyOf(found, count);
        }
        return overseasCandidates;
    }

    private int[] overseasCandidates;

    /**
     * Может ли игрок возить поселенцев морем: у него есть транспорт ИИ ({@link Forces#transport}) или его город может
     * такой построить.
     */
    public boolean canFerry() {
        if (canFerry == 0) {
            canFerry = 2;
            for (int unit = 0; unit < world.units().slots() && canFerry == 2; unit++) {
                if (world.units().exists(unit) && world.units().owner(unit) == player && Forces.transport(world.units().def(unit))) {
                    canFerry = 1;
                }
            }
            for (int type = 0; type < world.unitTypes().size() && canFerry == 2; type++) {
                if (Forces.transport(world.unitTypes().get(type))) {
                    for (int city = 0; city < world.cities().count(); city++) {
                        if (world.cities().owner(city) == player && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                            canFerry = 1;
                            break;
                        }
                    }
                }
            }
        }
        return canFerry == 1;
    }

    /** 0 — не считали, 1 — да, 2 — нет. */
    private byte canFerry;
}
