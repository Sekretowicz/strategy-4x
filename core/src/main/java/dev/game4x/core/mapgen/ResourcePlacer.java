package dev.game4x.core.mapgen;

import dev.game4x.core.grid.Regions;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.util.IndexSort;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;
import java.util.List;

/**
 * Раскладывает ресурсы по готовой карте. Ресурс кладётся только на рельеф, который ему разрешён
 * в данных ({@link ResourceDef#terrains()}).
 *
 * <p>У каждой роли своё правило. Стратегических — столько на игрока, сколько задано в данных,
 * россыпью по своему краю карты. Роскошь лежит гнёздами по нескольку месторождений в одном месте:
 * кто занял гнездо, тому есть чем торговать. Бонусные рассыпаны равномерно, их число задаёт
 * настройка мира.
 *
 * <p>Числа, которых нет в данных ресурса, пока заданы константами здесь и позже переедут в data/.
 */
final class ResourcePlacer {

    /** Какая доля подходящих клеток получает бонусный ресурс при обычной настройке. */
    private static final double BONUS_SHARE = 1 / 60.0;
    /** То же для стратегического ресурса, у которого в данных частота не задана. */
    private static final double STRATEGIC_SHARE = 1 / 180.0;
    /** Если число игроков не задано, считаем по одному на столько клеток суши. */
    private static final double LAND_TILES_PER_PLAYER = 200.0;
    /** Ресурсы на воде — не дальше стольких клеток от места под город: иначе до них не дотянуться. */
    private static final int WATER_RESOURCE_REACH = 2;
    /** Размер пятен, которыми лежат стратегические ресурсы и по которым выбираются места гнёзд. */
    private static final int RARE_PATCH = 9;
    /** Сколько гнёзд каждого вида роскоши приходится на игрока. */
    private static final double LUXURY_NESTS_PER_PLAYER = 0.3;
    /** В гнезде от стольких до стольких месторождений, все не дальше стольких клеток от середины. */
    private static final int NEST_MIN = 3;
    private static final int NEST_MAX = 5;
    private static final int NEST_RADIUS = 2;
    /** Гнёзда роскоши не ближе друг к другу: у каждого своя округа. */
    private static final int NEST_SPACING = 9;
    /** Шанс редкого ресурса на острове посреди внутреннего моря. */
    private static final double INLAND_ISLAND_CHANCE = 0.8;

    private final GridTopology grid;
    private final PositionNoise noise;
    private final long[] land;
    private final List<ResourceDef> resources;
    private final int tileCount;
    private final int[] neighbors;
    private final int directions;
    /** Во сколько раз бонусных ресурсов больше обычного. */
    private final double bonusAmount;
    /** На сколько игроков рассчитаны ресурсы, частота которых задана «на игрока». */
    private final double players;
    /** Самый заметный тип рельефа клетки: по нему ресурс решает, подходит ли ему клетка. */
    private final int[] topType;
    /** Для ресурса {@code r} и типа рельефа {@code t} бит {@code r * типов + t}: подходит ли. */
    private final long[] fits;
    private final int typeCount;
    /** Расстояние от клетки до ближайшей клетки, где можно основать город. */
    private final int[] toCitySite;
    private final Regions landmasses;
    /** Есть ли на массиве суши хоть одна клетка под город. Без неё ресурс оттуда не забрать. */
    private final boolean[] habitable;
    private final byte[] resource;
    /** Середины уже поставленных гнёзд роскоши, всех видов. */
    private int[] nests = new int[16];
    private int nestCount;
    /** Рабочие массивы: оценки клеток и клетки в округе гнезда. */
    private final double[] score;
    private final int[] around = new int[(2 * NEST_RADIUS + 1) * (2 * NEST_RADIUS + 1)];

    private ResourcePlacer(GridTopology grid, MapGenParams params, PositionNoise noise, long[] land,
                           byte[] ground, byte[] relief, byte[] cover, List<TerrainDef> terrainTypes,
                           List<ResourceDef> resources) {
        this.grid = grid;
        this.noise = noise;
        this.land = land;
        this.resources = resources;
        this.tileCount = grid.tileCount();
        this.neighbors = grid.neighborTable();
        this.directions = grid.directions();
        this.bonusAmount = params.bonusResourcesPercent() / 100.0;
        this.players = params.players() > 0 ? params.players() : Bits.count(land) / LAND_TILES_PER_PLAYER;
        this.typeCount = terrainTypes.size();
        this.topType = new int[tileCount];
        for (int tile = 0; tile < tileCount; tile++) {
            byte top = cover[tile] != WorldMap.NONE ? cover[tile] : relief[tile] != WorldMap.NONE ? relief[tile]
                    : ground[tile];
            topType[tile] = top & 0xFF;
        }
        this.fits = Bits.create(resources.size() * typeCount);
        for (int r = 0; r < resources.size(); r++) {
            for (int type = 0; type < typeCount; type++) {
                if (resources.get(r).terrains().contains(terrainTypes.get(type).id())) {
                    Bits.set(fits, r * typeCount + type);
                }
            }
        }
        this.landmasses = Regions.label(grid, tile -> Bits.get(land, tile));
        this.habitable = new boolean[landmasses.count()];
        long[] citySite = Bits.create(tileCount);
        for (int tile = 0; tile < tileCount; tile++) {
            if (Bits.get(land, tile) && terrainTypes.get(ground[tile] & 0xFF).allowsCities()
                    && (relief[tile] == WorldMap.NONE || terrainTypes.get(relief[tile] & 0xFF).allowsCities())
                    && (cover[tile] == WorldMap.NONE || terrainTypes.get(cover[tile] & 0xFF).allowsCities())) {
                habitable[landmasses.regionOf(tile)] = true;
                Bits.set(citySite, tile);
            }
        }
        this.toCitySite = Regions.distanceFrom(grid, tile -> Bits.get(citySite, tile));
        this.resource = new byte[tileCount];
        this.score = new double[tileCount];
        Arrays.fill(resource, WorldMap.NONE);
    }

    /** @return номер ресурса в {@code resources} для каждой клетки или {@link WorldMap#NONE} */
    static byte[] place(GridTopology grid, MapGenParams params, PositionNoise noise, long[] land,
                        byte[] ground, byte[] relief, byte[] cover, List<TerrainDef> terrainTypes,
                        List<ResourceDef> resources) {
        if (resources.size() > 255) {
            throw new IllegalArgumentException("At most 255 resource types per map");
        }
        ResourcePlacer placer = new ResourcePlacer(grid, params, noise, land, ground, relief, cover,
                terrainTypes, resources);
        placer.enrichInlandIslands();
        // Редкому ресурсу место нужнее, поэтому бонусные — последними.
        for (int r = 0; r < resources.size(); r++) {
            if (resources.get(r).kind() == ResourceDef.Kind.STRATEGIC) {
                placer.scatter(r);
            }
        }
        for (int r = 0; r < resources.size(); r++) {
            if (resources.get(r).kind() == ResourceDef.Kind.LUXURY) {
                placer.nest(r);
            }
        }
        for (int r = 0; r < resources.size(); r++) {
            if (resources.get(r).kind() == ResourceDef.Kind.BONUS) {
                placer.scatter(r);
            }
        }
        return placer.resource;
    }

    /**
     * Подходит ли клетка ресурсу: разрешённый рельеф; на суше — массив, где есть место под город
     * (со скалы посреди моря ресурс не забрать); на воде — рядом с местом под город.
     */
    private boolean suits(int r, int tile) {
        return Bits.get(fits, r * typeCount + topType[tile])
                && (Bits.get(land, tile) ? habitable[landmasses.regionOf(tile)]
                : toCitySite[tile] <= WATER_RESOURCE_REACH);
    }

    /**
     * Остров посреди внутреннего моря — награда тому, кто до него доберётся: с большой вероятностью
     * там лежит редкий ресурс — один из тех, которым подходит рельеф острова.
     */
    private void enrichInlandIslands() {
        Regions waters = Regions.label(grid, tile -> !Bits.get(land, tile));
        boolean[] open = waters.openToWorld(grid);
        // Массив суши, у которого есть берег мирового океана, — не остров внутреннего моря.
        boolean[] onOcean = new boolean[landmasses.count()];
        for (int tile = 0; tile < tileCount; tile++) {
            int mass = landmasses.regionOf(tile);
            if (mass == Regions.NONE) {
                continue;
            }
            for (int d = tile * directions, end = d + directions; d < end; d++) {
                int n = neighbors[d];
                if (n == GridTopology.NO_TILE || waters.regionOf(n) != Regions.NONE && open[waters.regionOf(n)]) {
                    onOcean[mass] = true;
                }
            }
        }
        boolean[] done = new boolean[landmasses.count()];
        int[] rare = new int[resources.size()];
        for (int tile = 0; tile < tileCount; tile++) {
            int mass = landmasses.regionOf(tile);
            if (mass == Regions.NONE || onOcean[mass] || done[mass]) {
                continue;
            }
            // Остров в несколько клеток: ресурс получает первая, чей рельеф хоть кому-то подходит.
            int fitting = 0;
            for (int r = 0; r < resources.size(); r++) {
                if (resources.get(r).kind() != ResourceDef.Kind.BONUS && suits(r, tile)) {
                    rare[fitting++] = r;
                }
            }
            if (fitting == 0) {
                continue;
            }
            done[mass] = true;
            int x = grid.x(tile);
            int y = grid.y(tile);
            if (noise.value(Layer.RESOURCE, x, y) < INLAND_ISLAND_CHANCE) {
                resource[tile] = (byte) rare[(int) (noise.value(Layer.RESOURCE + 1, x, y) * fitting)];
            }
        }
    }

    /** Свободные клетки, подходящие ресурсу, по убыванию оценки. */
    private int[] ranked(int r, boolean patches) {
        int[] candidates = new int[tileCount];
        int count = 0;
        // У каждого ресурса свой слой шума, иначе все ресурсы легли бы в одни и те же места.
        int layer = Layer.RESOURCE + 10 + 2 * r;
        for (int tile = 0; tile < tileCount; tile++) {
            if (resource[tile] != WorldMap.NONE || !suits(r, tile)) {
                continue;
            }
            int x = grid.x(tile);
            int y = grid.y(tile);
            score[tile] = patches ? noise.smooth(layer, x, y, RARE_PATCH) + 0.25 * noise.value(layer + 1, x, y)
                    : noise.value(layer, x, y);
            candidates[count++] = tile;
        }
        candidates = Arrays.copyOf(candidates, count);
        IndexSort.byScoreDescending(candidates, score);
        return candidates;
    }

    /**
     * Россыпь: ресурс получает самые удачные по своему шуму клетки, но не рядом с другим ресурсом.
     * Стратегических — сколько задано в данных на игрока; бонусных — доля подходящих клеток.
     */
    private void scatter(int r) {
        ResourceDef def = resources.get(r);
        boolean bonus = def.kind() == ResourceDef.Kind.BONUS;
        int[] candidates = ranked(r, !bonus);
        double amount = bonus ? bonusAmount : 1;
        int wanted = (int) Math.round(def.appearancePercent() > 0
                ? def.appearancePercent() / 100.0 * players * amount
                : candidates.length * (bonus ? BONUS_SHARE : STRATEGIC_SHARE) * amount);
        for (int i = 0; i < candidates.length && wanted > 0; i++) {
            if (!hasOtherResourceNearby(candidates[i], WorldMap.NONE)) {
                resource[candidates[i]] = (byte) r;
                wanted--;
            }
        }
    }

    /**
     * Гнёзда роскоши: несколько месторождений вплотную, чтобы один город брал их все. Гнёзд
     * каждого вида — по числу игроков; гнёзда разных видов держатся порознь.
     */
    private void nest(int r) {
        ResourceDef def = resources.get(r);
        int[] candidates = ranked(r, true);
        double average = (NEST_MIN + NEST_MAX) / 2.0;
        int wantedNests = Math.max(1, (int) Math.round(def.appearancePercent() > 0
                ? def.appearancePercent() / 100.0 * players / average
                : players * LUXURY_NESTS_PER_PLAYER));
        for (int i = 0; i < candidates.length && wantedNests > 0; i++) {
            int center = candidates[i];
            if (resource[center] != WorldMap.NONE || hasOtherResourceNearby(center, r) || nearNest(center)) {
                continue;
            }
            int x = grid.x(center);
            int y = grid.y(center);
            int size = NEST_MIN + (int) (noise.value(Layer.RESOURCE + 2, x, y) * (NEST_MAX - NEST_MIN + 1));
            // Середина — первой, дальше клетки округи по их оценке для этого ресурса.
            resource[center] = (byte) r;
            int placed = 1;
            int n = grid.area(center, NEST_RADIUS, around);
            int[] near = Arrays.copyOf(around, n);
            Arrays.sort(near);
            for (int tile : near) {
                score[tile] = noise.value(Layer.RESOURCE + 3, grid.x(tile), grid.y(tile));
            }
            IndexSort.byScoreDescending(near, score);
            for (int k = 0; k < n && placed < size; k++) {
                int tile = near[k];
                if (resource[tile] == WorldMap.NONE && suits(r, tile) && !hasOtherResourceNearby(tile, r)) {
                    resource[tile] = (byte) r;
                    placed++;
                }
            }
            if (nestCount == nests.length) {
                nests = Arrays.copyOf(nests, nestCount * 2);
            }
            nests[nestCount++] = center;
            wantedNests--;
        }
    }

    private boolean nearNest(int tile) {
        for (int i = 0; i < nestCount; i++) {
            if (grid.distance(tile, nests[i]) < NEST_SPACING) {
                return true;
            }
        }
        return false;
    }

    /**
     * Лежит ли рядом с клеткой чужой ресурс.
     *
     * @param own ресурс, соседство с которым не мешает (месторождения одного гнезда стоят вплотную),
     *            или {@link WorldMap#NONE}, если мешает любой
     */
    private boolean hasOtherResourceNearby(int tile, int own) {
        for (int d = tile * directions, end = d + directions; d < end; d++) {
            int n = neighbors[d];
            if (n != GridTopology.NO_TILE && resource[n] != WorldMap.NONE
                    && (own == WorldMap.NONE || (resource[n] & 0xFF) != own)) {
                return true;
            }
        }
        return false;
    }
}
