package dev.game4x.core.mapgen;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.util.DoubleKeyHeap;

import java.util.Arrays;
import java.util.SplittableRandom;

/**
 * Первая фаза генерации: где суша, а где вода. Число континентов и внутренних морей здесь
 * обеспечивается построением, а не перебором seed до удачного.
 *
 * <p>Шаги глобальные (рост областей, связность), поэтому выполняются в одном потоке.
 * Всё на номерах клеток и массивах примитивов; суша — набор битов ({@link Bits}).
 */
final class LandShaper {

    /** Континент должен быть заметно крупнее самого большого острова, иначе их не различить. */
    private static final int CONTINENT_TO_ISLAND_RATIO = 3;
    private static final int MIN_CONTINENT_TILES = 30;
    /** Суша не подходит к краю карты ближе. */
    private static final int EDGE_MARGIN = 2;
    private static final int SEED_EDGE_MARGIN = 4;
    private static final int SEED_CANDIDATES = 40;
    /** У полюса (верхний и нижний край карты без заворота по Y) столько строк — всегда вода. */
    private static final int POLAR_WATER_ROWS = 6;
    /** Ещё до стольких строк воды добавляет шум, чтобы кромка суши у полюса не шла по линейке. */
    private static final int POLAR_RAGGED_ROWS = 5;
    /** Доля высоты карты у каждого полюса, где суша растёт неохотно, и наименьшее число таких строк. */
    private static final double POLAR_ZONE = 0.14;
    private static final int MIN_POLAR_ZONE_ROWS = 8;
    /** Прибавка к цене роста у самого полюса; к границе приполярной зоны спадает до нуля. */
    private static final double POLAR_COST = 8.0;
    /** Внутренний водоём вырезается только из клеток, вокруг которых сплошная суша. */
    private static final int MIN_INLAND_DEPTH = 2;
    /** Море крупнее любого озера: иначе реки не отличали бы одно от другого. */
    private static final int MIN_SEA_TILES = MapGenParams.LAKE_MAX_TILES + 1;
    private static final int MAX_SEA_TILES = 150;
    /** Внутреннее море занимает около такой доли своего континента. */
    private static final int CONTINENT_TILES_PER_SEA_TILE = 20;
    /** На столько клеток суши приходится одно внутреннее море при обычном числе водоёмов. */
    private static final double LAND_TILES_PER_INLAND_SEA = 4000.0;
    /** Во сколько раз больше суши выращивается, чтобы после размыва берегов её осталось сколько просили. */
    private static final double EROSION_ALLOWANCE = 1.07;
    private static final int EROSION_ROUNDS = 2;
    /** На столько клеток карты приходится один остров в расчёте на «континент плюс один». */
    private static final double TILES_PER_ISLAND_GROUP = 6000.0;
    /** На столько клеток суши приходится одно озеро при обычном числе водоёмов. */
    private static final double LAND_TILES_PER_LAKE = 250.0;

    /** Водоём меньше этого остров не вместит: вокруг острова со всех сторон должна остаться вода. */
    private static final int MIN_WATER_FOR_ISLAND = 16;
    /** Шанс острова на достаточно большом водоёме при обычном числе островов. */
    private static final double INLAND_ISLAND_CHANCE = 0.5;
    private static final int INLAND_ISLAND_MAX_TILES = 3;
    /** На столько клеток водоёма приходится одна клетка острова. */
    private static final int WATER_TILES_PER_ISLAND_TILE = 16;

    private static final int NO_OWNER = -1;
    private static final int NEAR_NOBODY = 0;
    private static final int NEAR_SEVERAL = -1;

    /**
     * @param land  суша ли клетка, набор битов по номеру клетки
     * @param owner номер массива суши, которому принадлежала клетка (у вырезанных озёр он остаётся);
     *              номера меньше числа континентов — континенты, остальные — острова
     */
    record Result(long[] land, int[] owner) {
    }

    private final GridTopology grid;
    private final MapGenParams params;
    /** Чужая суша не подходит ближе: между массивами остаётся минимум столько клеток воды. */
    private final int channel;
    private final int minContinentTiles;
    private final PositionNoise noise;
    private final SplittableRandom random;
    private final int tileCount;
    private final int[] neighbors;
    private final int directions;
    private final int[] owner;
    /** Рядом с чьей сушей клетка: 0 — ни с чьей, id + 1 — только с этой, -1 — с несколькими. */
    private final int[] near;
    private final int[] edgeDistance;
    /** Сколько строк у полюса занимает приполярная зона; 0, если полюсов нет. */
    private final int polarZoneRows;
    /** Клетки у полюсов, где суши не бывает. */
    private final long[] polarWater;
    private final long[] land;
    /** Рабочий массив под клетки в радиусе пролива. */
    private final int[] around;
    /** Рабочий массив под соседей одной клетки. */
    private final int[] ring;
    /** Номер для следующего острова: острова нумеруются после континентов. */
    private int nextIslandId;

    private LandShaper(GridTopology grid, MapGenParams params, PositionNoise noise) {
        this.grid = grid;
        this.params = params;
        this.channel = params.minStraitTiles();
        this.minContinentTiles = Math.max(MIN_CONTINENT_TILES, CONTINENT_TO_ISLAND_RATIO * params.islandMaxTiles());
        this.noise = noise;
        this.random = new SplittableRandom(params.seed() ^ 0x4C414E44L);
        this.tileCount = grid.tileCount();
        this.neighbors = grid.neighborTable();
        this.directions = grid.directions();
        this.owner = new int[tileCount];
        this.near = new int[tileCount];
        this.land = Bits.create(tileCount);
        this.around = new int[(2 * channel + 1) * (2 * channel + 1)];
        this.ring = new int[directions];
        this.nextIslandId = params.continents();
        Arrays.fill(owner, NO_OWNER);
        this.edgeDistance = Regions.distanceFrom(grid, tile -> Regions.atMapEdge(grid, tile));
        this.polarZoneRows = grid.wrapsY() ? 0
                : Math.max(MIN_POLAR_ZONE_ROWS, (int) Math.round(grid.height() * POLAR_ZONE));
        this.polarWater = Bits.create(tileCount);
        for (int tile = 0; tile < tileCount && !grid.wrapsY(); tile++) {
            // Шум зависит только от столбца: тогда полоса воды у полюса сплошная. С шумом и по строкам
            // запрет шёл через строку, и суша с водой чередовались у полюса в шахматном порядке.
            int ragged = (int) (POLAR_RAGGED_ROWS * noise.smooth(Layer.POLAR, grid.x(tile), 0, 10));
            if (rowsToPole(tile) < POLAR_WATER_ROWS + ragged) {
                Bits.set(polarWater, tile);
            }
        }
    }

    /** Сколько строк от клетки до ближайшего полюса. */
    private int rowsToPole(int tile) {
        int y = grid.y(tile);
        return Math.min(y, grid.height() - 1 - y);
    }

    /**
     * Прибавка к цене роста суши в приполярной зоне: чем ближе к полюсу, тем дороже, поэтому
     * континенты туда почти не дотягиваются, а где дотягиваются — берег выходит обычным, неровным.
     */
    private double polarCost(int tile) {
        if (polarZoneRows == 0) {
            return 0;
        }
        double t = Math.max(0, 1 - (double) rowsToPole(tile) / polarZoneRows);
        return POLAR_COST * t * t;
    }

    static Result shape(GridTopology grid, MapGenParams params, PositionNoise noise) {
        LandShaper shaper = new LandShaper(grid, params, noise);
        int totalLand = shaper.tileCount * params.landPercent() / 100;
        // Обычное число островов растёт и с размером карты, и с числом континентов.
        int islandCount = (int) Math.round((params.continents() + 1) * (shaper.tileCount / TILES_PER_ISLAND_GROUP)
                * params.islandsPercent() / 100.0);
        // Размер острова — 1 + (max - 1) * u³, в среднем около четверти наибольшего.
        int islandLand = islandCount * (1 + (params.islandMaxTiles() - 1) / 4);
        // С запасом: часть суши потом съедят заливы.
        shaper.growContinents((int) ((totalLand - islandLand) * EROSION_ALLOWANCE));
        shaper.scatterIslands(islandCount);
        for (int i = 0; i < shaper.tileCount; i++) {
            if (shaper.owner[i] != NO_OWNER) {
                Bits.set(shaper.land, i);
            }
        }
        shaper.fillEnclosedWater();
        shaper.erodeCoasts();
        shaper.fillPinholes();
        shaper.carveInlandSeas();
        shaper.carveLakes();
        return new Result(shaper.land, shaper.owner);
    }

    // ---- Континенты

    private void growContinents(int continentLand) {
        int count = params.continents();
        if (continentLand / count < minContinentTiles) {
            throw impossible(count + " continents need more land than " + continentLand + " tiles");
        }
        double[] weight = new double[count];
        double weightSum = 0;
        for (int c = 0; c < count; c++) {
            weight[c] = 0.6 + 0.8 * random.nextDouble();
            weightSum += weight[c];
        }
        int[] target = new int[count];
        for (int c = 0; c < count; c++) {
            target[c] = Math.max(minContinentTiles, (int) (continentLand * weight[c] / weightSum));
        }

        int[] seeds = placeSeeds(count);
        int[] area = new int[count];
        // Клетки в очереди роста: чем меньше цена, тем раньше будет занята.
        DoubleKeyHeap[] frontier = new DoubleKeyHeap[count];
        for (int c = 0; c < count; c++) {
            frontier[c] = new DoubleKeyHeap(256);
            claim(seeds[c], c);
            area[c] = 1;
        }
        for (int c = 0; c < count; c++) {
            pushNeighbors(frontier[c], seeds[c], 0, c);
        }

        // Каждый раз растёт самый отстающий от своей цели континент: так все успевают занять место.
        while (true) {
            int next = -1;
            for (int c = 0; c < count; c++) {
                if (area[c] < target[c] && !frontier[c].isEmpty()
                        && (next < 0 || (long) area[c] * target[next] < (long) area[next] * target[c])) {
                    next = c;
                }
            }
            if (next < 0) {
                break;
            }
            double cost = frontier[next].minKey();
            int tile = frontier[next].poll();
            if (!canClaim(tile, next)) {
                continue;
            }
            claim(tile, next);
            area[next]++;
            pushNeighbors(frontier[next], tile, cost, next);
        }

        for (int c = 0; c < count; c++) {
            if (area[c] < Math.max(minContinentTiles, target[c] / 2)) {
                throw impossible("continent " + c + " had no room to grow (" + area[c] + " of " + target[c] + " tiles)");
            }
        }
    }

    /** Затравки как можно дальше друг от друга: из нескольких случайных клеток берётся самая удалённая. */
    private int[] placeSeeds(int count) {
        int[] seeds = new int[count];
        for (int c = 0; c < count; c++) {
            int best = -1;
            int bestScore = -1;
            for (int k = 0; k < SEED_CANDIDATES; k++) {
                int tile = random.nextInt(tileCount);
                if (edgeDistance[tile] < SEED_EDGE_MARGIN || polarZoneRows > 0 && rowsToPole(tile) < polarZoneRows) {
                    continue;
                }
                int score = Integer.MAX_VALUE;
                for (int other = 0; other < c; other++) {
                    score = Math.min(score, grid.distance(tile, seeds[other]));
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = tile;
                }
            }
            if (best < 0 || bestScore <= 2 * channel + 2) {
                throw impossible("no room for continent " + c);
            }
            seeds[c] = best;
        }
        return seeds;
    }

    private void pushNeighbors(DoubleKeyHeap queue, int tile, double cost, int id) {
        for (int d = tile * directions, end = d + directions; d < end; d++) {
            int neighbor = neighbors[d];
            if (neighbor != GridTopology.NO_TILE && canClaim(neighbor, id)) {
                queue.add(cost + growthStep(Layer.SHAPE, neighbor, 16) + polarCost(neighbor), neighbor);
            }
        }
    }

    /**
     * Цена захвата клетки растущей областью. Шум возведён в куб: в «долинах» шума рост почти
     * бесплатный, на «гребнях» дорогой, поэтому область вытягивается вдоль долин и получает
     * изрезанный контур. При ровной цене вышел бы шар по метрике сетки, то есть ромб на экране.
     */
    private double growthStep(int layer, int tile, int cell) {
        int x = grid.x(tile);
        int y = grid.y(tile);
        double n = noise.fractal(layer, x, y, cell);
        return 0.03 + 4 * n * n * n + 0.2 * noise.value(Layer.SHAPE_JITTER, x, y);
    }

    private boolean canClaim(int tile, int id) {
        return owner[tile] == NO_OWNER
                && edgeDistance[tile] >= EDGE_MARGIN
                && !Bits.get(polarWater, tile)
                && (near[tile] == NEAR_NOBODY || near[tile] == id + 1);
    }

    private void claim(int tile, int id) {
        owner[tile] = id;
        int count = grid.area(tile, channel, around);
        for (int i = 0; i < count; i++) {
            int t = around[i];
            near[t] = near[t] == NEAR_NOBODY || near[t] == id + 1 ? id + 1 : NEAR_SEVERAL;
        }
    }

    // ---- Острова

    /**
     * Острова: большинство по одной-три клетки, изредка крупные — до наибольшего размера.
     * Сколько поместится: островам, в отличие от континентов, точное число не обещано.
     */
    private void scatterIslands(int count) {
        int id = params.continents();
        int[] members = new int[params.islandMaxTiles()];
        for (int attempts = count * 30; count > 0 && attempts > 0; attempts--) {
            int start = random.nextInt(tileCount);
            if (near[start] != NEAR_NOBODY || !canClaim(start, id)) {
                continue;
            }
            double u = random.nextDouble();
            int size = 1 + (int) ((params.islandMaxTiles() - 1) * u * u * u);
            int memberCount = 0;
            claim(start, id);
            members[memberCount++] = start;
            for (int tries = size * 8; memberCount < size && tries > 0; tries--) {
                int from = members[random.nextInt(memberCount)];
                int ringSize = 0;
                for (int d = from * directions, end = d + directions; d < end; d++) {
                    if (neighbors[d] != GridTopology.NO_TILE) {
                        ring[ringSize++] = neighbors[d];
                    }
                }
                int candidate = ring[random.nextInt(ringSize)];
                if (canClaim(candidate, id)) {
                    claim(candidate, id);
                    members[memberCount++] = candidate;
                }
            }
            id++;
            count--;
        }
        nextIslandId = id;
    }

    /**
     * Рост континента оставляет внутри случайные дыры. Они засыпаются, чтобы озёр было ровно
     * столько, сколько задано параметрами.
     */
    private void fillEnclosedWater() {
        Regions water = Regions.label(grid, tile -> !Bits.get(land, tile));
        boolean[] open = water.openToWorld(grid);
        int[] fillOwner = new int[water.count()];
        Arrays.fill(fillOwner, NO_OWNER);
        for (int tile = 0; tile < tileCount; tile++) {
            int body = water.regionOf(tile);
            if (body == Regions.NONE || fillOwner[body] != NO_OWNER) {
                continue;
            }
            for (int d = tile * directions, end = d + directions; d < end; d++) {
                int neighbor = neighbors[d];
                if (neighbor != GridTopology.NO_TILE && Bits.get(land, neighbor)) {
                    fillOwner[body] = owner[neighbor];
                    break;
                }
            }
        }
        for (int tile = 0; tile < tileCount; tile++) {
            int body = water.regionOf(tile);
            if (body != Regions.NONE && !open[body] && fillOwner[body] != NO_OWNER) {
                Bits.set(land, tile);
                owner[tile] = fillOwner[body];
            }
        }
    }

    /**
     * Размыв берегов континентов: рост даёт местами слишком ровную береговую линию, а размыв
     * выгрызает в ней заливы там, где так выпал шум. Клетка убирается, только если её соседи-суша
     * остаются связаны между собой и без неё — поэтому континент не может распасться на части.
     */
    private void erodeCoasts() {
        for (int round = 0; round < EROSION_ROUNDS; round++) {
            // Берег берётся таким, каким был в начале прохода: за проход уходит не больше одного
            // слоя клеток, иначе размыв шёл бы вглубь вслед за порядком обхода.
            long[] before = land.clone();
            for (int tile = 0; tile < tileCount; tile++) {
                if (!Bits.get(before, tile) || owner[tile] >= params.continents()) {
                    continue;
                }
                if (noise.fractal(Layer.COAST + round * 10, grid.x(tile), grid.y(tile), 5) < 0.56) {
                    continue;
                }
                int landAround = 0;
                boolean coastal = false;
                for (int d = tile * directions, end = d + directions; d < end; d++) {
                    int neighbor = neighbors[d];
                    if (neighbor == GridTopology.NO_TILE) {
                        continue;
                    }
                    coastal |= !Bits.get(before, neighbor);
                    if (Bits.get(land, neighbor)) {
                        ring[landAround++] = neighbor;
                    }
                }
                if (coastal && staysConnected(ring, landAround)) {
                    Bits.clear(land, tile);
                }
            }
        }
    }

    /**
     * Засыпает «проколы» в берегу: клетку воды, у которой суша со всех четырёх сторон. Через углы
     * она соединена с морем и озером не считается, но на карте выглядит озером; вдоль ровного
     * берега такие клетки выстраивались в ряд. Настоящие озёра вырезаются позже и сюда не попадают.
     */
    private void fillPinholes() {
        if (directions != 8) {
            return; // стороны клетки — диагональные направления; у сетки без диагоналей проколов нет
        }
        for (boolean filled = true; filled; ) {
            filled = false;
            for (int tile = 0; tile < tileCount; tile++) {
                if (Bits.get(land, tile) || Bits.get(polarWater, tile) || edgeDistance[tile] < EDGE_MARGIN) {
                    continue;
                }
                int sides = 0;
                int side = GridTopology.NO_TILE;
                for (int d = 1; d < directions; d += 2) {
                    int n = neighbors[tile * directions + d];
                    if (n != GridTopology.NO_TILE && Bits.get(land, n)) {
                        sides++;
                        side = n;
                    }
                }
                if (sides == 4) {
                    Bits.set(land, tile);
                    owner[tile] = owner[side];
                    filled = true;
                }
            }
        }
    }

    /** Связаны ли первые {@code count} клеток между собой напрямую, шагами друг через друга. */
    private boolean staysConnected(int[] tiles, int count) {
        if (count == 0) {
            return false;
        }
        // Клеток не больше, чем направлений, поэтому достигнутые помещаются в биты одного числа.
        int reached = 1;
        for (boolean grew = true; grew; ) {
            grew = false;
            for (int i = 0; i < count; i++) {
                if ((reached & 1 << i) != 0) {
                    continue;
                }
                for (int j = 0; j < count; j++) {
                    if ((reached & 1 << j) != 0 && grid.distance(tiles[i], tiles[j]) == 1) {
                        reached |= 1 << i;
                        grew = true;
                        break;
                    }
                }
            }
        }
        return reached == (1 << count) - 1;
    }

    // ---- Внутренние воды

    private void carveInlandSeas() {
        int continents = params.continents();
        // Моря раздаются континентам по очереди, начиная с самого большого.
        int[] area = new int[continents];
        for (int i = 0; i < tileCount; i++) {
            if (Bits.get(land, i) && owner[i] < continents) {
                area[owner[i]]++;
            }
        }
        // Вставками: континентов единицы. При равной площади раньше идёт меньший номер.
        int[] bySize = new int[continents];
        for (int c = 0; c < continents; c++) {
            int at = c;
            while (at > 0 && area[bySize[at - 1]] < area[c]) {
                bySize[at] = bySize[at - 1];
                at--;
            }
            bySize[at] = c;
        }

        // Число морей — дело случая: ожидаемое растёт с площадью суши и как квадрат «водоёмов»,
        // поэтому на обычной карте море бывает не всегда, а на «мокрой» их несколько.
        double water = params.waterBodiesPercent() / 100.0;
        double expected = Bits.count(land) / LAND_TILES_PER_INLAND_SEA * water * water;
        int seas = (int) expected + (random.nextDouble() < expected - (int) expected ? 1 : 0);
        for (int sea = 0; sea < seas; sea++) {
            int[] depth = Regions.distanceFrom(grid, tile -> !Bits.get(land, tile));
            boolean carved = false;
            for (int shift = 0; shift < continents && !carved; shift++) {
                int continent = bySize[(sea + shift) % continents];
                carved = carveSea(continent, area[continent], depth);
            }
            if (!carved) {
                // Морям, в отличие от континентов, число не обещано: не помещается — значит, нет.
                break;
            }
        }
    }

    /** Море — в самой глубокой точке континента; если желаемый размер не помещается, пробует меньше. */
    private boolean carveSea(int continent, int continentTiles, int[] depth) {
        int start = -1;
        for (int i = 0; i < tileCount; i++) {
            if (Bits.get(land, i) && owner[i] == continent && (start < 0 || depth[i] > depth[start])) {
                start = i;
            }
        }
        if (start < 0 || depth[start] < MIN_INLAND_DEPTH) {
            return false;
        }
        // Размер — по континенту; моря не одинаковые: от 70% до 130% расчётного.
        int typical = Math.min(MAX_SEA_TILES, continentTiles / CONTINENT_TILES_PER_SEA_TILE);
        int wanted = (int) (typical * (0.7 + 0.6 * random.nextDouble()));
        for (int size = Math.max(MIN_SEA_TILES, wanted); size >= MIN_SEA_TILES; size = size * 2 / 3) {
            if (carveBody(continent, start, size, MIN_SEA_TILES, depth)) {
                return true;
            }
        }
        return false;
    }

    private void carveLakes() {
        int landTiles = Bits.count(land);
        int lakes = (int) Math.round(landTiles / LAND_TILES_PER_LAKE * params.waterBodiesPercent() / 100.0);
        int[] depth = Regions.distanceFrom(grid, tile -> !Bits.get(land, tile));
        for (int attempts = lakes * 20; lakes > 0 && attempts > 0; attempts--) {
            int start = random.nextInt(tileCount);
            if (!Bits.get(land, start) || owner[start] >= params.continents()) {
                continue;
            }
            // Чаще лужа в одну-две клетки, изредка большое озеро.
            double u = random.nextDouble();
            int size = 1 + (int) ((MapGenParams.LAKE_MAX_TILES - 1) * u * u * u);
            if (carveBody(owner[start], start, size, 1, depth)) {
                lakes--;
            }
        }
    }

    /**
     * Вырезает водоём, растущий из {@code start}, только из клеток, которые на момент расчёта
     * {@code depth} были окружены сушей со всех сторон — поэтому он не может соединиться с океаном.
     * Отменяет работу, если водоём вышел меньше {@code minSize} или разрезал континент.
     */
    private boolean carveBody(int continent, int start, int targetSize, int minSize, int[] depth) {
        int[] body = new int[targetSize];
        int bodySize = 0;
        DoubleKeyHeap frontier = new DoubleKeyHeap(64);
        frontier.add(0, start);
        while (bodySize < targetSize && !frontier.isEmpty()) {
            double cost = frontier.minKey();
            int tile = frontier.poll();
            if (!Bits.get(land, tile) || owner[tile] != continent || depth[tile] < MIN_INLAND_DEPTH) {
                continue;
            }
            Bits.clear(land, tile);
            body[bodySize++] = tile;
            for (int d = tile * directions, end = d + directions; d < end; d++) {
                int neighbor = neighbors[d];
                if (neighbor != GridTopology.NO_TILE) {
                    frontier.add(cost + growthStep(Layer.INLAND_WATER, neighbor, 8), neighbor);
                }
            }
        }
        boolean ok = bodySize >= minSize
                && Regions.label(grid, tile -> Bits.get(land, tile) && owner[tile] == continent).count() == 1;
        if (!ok) {
            for (int i = 0; i < bodySize; i++) {
                Bits.set(land, body[i]);
            }
        } else {
            raiseInlandIsland(body, bodySize, depth);
        }
        return ok;
    }

    /**
     * На большом внутреннем водоёме иногда остаётся остров в одну-три клетки. Он со всех сторон
     * окружён водой этого водоёма на ширину пролива и считается островом, а не частью континента. Шанс
     * следует настройке островов: при нуле островов нет нигде.
     */
    private void raiseInlandIsland(int[] body, int bodySize, int[] depth) {
        if (bodySize < MIN_WATER_FOR_ISLAND
                || random.nextDouble() >= INLAND_ISLAND_CHANCE * params.islandsPercent() / 100.0) {
            return;
        }
        int id = nextIslandId;
        int size = 1 + random.nextInt(Math.min(INLAND_ISLAND_MAX_TILES, bodySize / WATER_TILES_PER_ISLAND_TILE));
        int raised = 0;
        int last = GridTopology.NO_TILE;
        for (int tries = 16 * size; raised < size && tries > 0; tries--) {
            // Первая клетка — где угодно посреди водоёма, следующие — рядом с уже поднятой.
            int tile = raised == 0 ? body[random.nextInt(bodySize)]
                    : neighbors[last * directions + random.nextInt(directions)];
            if (tile != GridTopology.NO_TILE && canRaise(tile, id, depth)) {
                Bits.set(land, tile);
                owner[tile] = id;
                last = tile;
                raised++;
            }
        }
        if (raised > 0) {
            nextIslandId++;
        }
    }

    /**
     * Можно ли поднять клетку воды: на ширину пролива вокруг неё только вырезанная вода или сам
     * этот остров. Так остров отделён от берега не хуже, чем любая суша от чужой суши.
     */
    private boolean canRaise(int tile, int island, int[] depth) {
        if (Bits.get(land, tile) || depth[tile] < MIN_INLAND_DEPTH) {
            return false;
        }
        int count = grid.area(tile, channel, around);
        if (count < around.length) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            int near = around[i];
            boolean carvedWater = !Bits.get(land, near) && depth[near] >= MIN_INLAND_DEPTH;
            if (!carvedWater && owner[near] != island) {
                return false;
            }
        }
        return true;
    }

    private static IllegalArgumentException impossible(String reason) {
        return new IllegalArgumentException("Map parameters cannot be satisfied: " + reason);
    }
}
