package dev.game4x.core.rules;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Правила городов: где можно основать город, какую территорию он получает, какие клетки
 * обрабатывает и сколько они дают. За основу взяты правила Civ3.
 *
 * <p>Проверки ({@code can...}) и расчёты — чистые функции от состояния мира. Мир меняют только
 * {@link #found}, {@link #place} и {@link #assignWorkers}; вызывать их можно лишь последовательно.
 */
public final class CityRules {

    /** Почему нельзя основать город; {@link #OK} — можно. */
    public enum FoundCity {
        OK,
        /** Такого игрока нет. */
        UNKNOWN_PLAYER,
        /** Клетка — вода. */
        WATER,
        /** Рельеф не позволяет: горы, вулкан. */
        TERRAIN,
        /** На клетке уже стоит город. */
        OCCUPIED,
        /** Слишком близко к другому городу. */
        TOO_CLOSE,
        /** Клетка в территории другого игрока. */
        FOREIGN_TERRITORY
    }

    /** Больше клеток в рабочей округе города не бывает: квадрат 5×5. */
    public static final int MAX_WORK_AREA = 25;

    /** Вес еды, щитов и торговли, когда город сам выбирает, какие клетки обрабатывать. */
    private static final int FOOD_WEIGHT = 4;
    private static final int SHIELDS_WEIGHT = 2;
    private static final int COMMERCE_WEIGHT = 1;

    private CityRules() {
    }

    // ---- Основание

    /** Можно ли игроку основать город на клетке. */
    public static FoundCity canFound(World world, int player, int tile) {
        WorldMap map = world.map();
        GridTopology grid = map.grid();
        if (player < 0 || player >= world.playerCount()) {
            return FoundCity.UNKNOWN_PLAYER;
        }
        if (map.isWater(tile)) {
            return FoundCity.WATER;
        }
        if (!map.allowsCity(tile)) {
            return FoundCity.TERRAIN;
        }
        if (world.cityAt(tile) != World.NONE) {
            return FoundCity.OCCUPIED;
        }
        int minDistance = world.rules().minCityDistance();
        for (int city = 0; city < world.cityCount(); city++) {
            if (grid.distance(tile, world.cityTile(city)) < minDistance) {
                return FoundCity.TOO_CLOSE;
            }
        }
        int owner = world.tileOwner(tile);
        if (owner != World.NONE && owner != player) {
            return FoundCity.FOREIGN_TERRITORY;
        }
        return FoundCity.OK;
    }

    /**
     * Основывает город, если это разрешено правилами: первый город игрока становится столицей,
     * город получает территорию вокруг и сразу ставит жителя на лучшую клетку.
     *
     * @return номер нового города или {@link World#NONE}, если основать нельзя (почему — {@link #canFound})
     */
    public static int found(World world, int player, int tile, String name) {
        if (canFound(world, player, tile) != FoundCity.OK) {
            return World.NONE;
        }
        return place(world, player, tile, 1, name, world.cityCountOf(player) == 0);
    }

    /**
     * Ставит город без проверки правил основания — для готовых сценариев, где города уже
     * расставлены автором. Территорию и рабочие клетки город получает как обычно.
     */
    public static int place(World world, int player, int tile, int population, String name, boolean capital) {
        GridTopology grid = world.map().grid();
        int city = world.addCity(tile, player, population, name, capital);
        int[] around = new int[side(world.rules().borderRadius())];
        int count = grid.area(tile, world.rules().borderRadius(), around);
        for (int i = 0; i < count; i++) {
            // Чужую территорию новый город не отбирает; свою клетку получает всегда.
            if (world.tileBorderCity(around[i]) == World.NONE || around[i] == tile) {
                world.claimTile(around[i], city);
            }
        }
        assignWorkers(world, city);
        return city;
    }

    private static int side(int radius) {
        return (2 * radius + 1) * (2 * radius + 1);
    }

    // ---- Рабочая округа

    /**
     * Клетки рабочей округи города, включая его собственную: все в пределах рабочего радиуса, кроме
     * дальних угловых («толстый крест», 21 клетка при радиусе 2).
     *
     * @param out место под {@link #MAX_WORK_AREA} номеров клеток
     * @return сколько клеток записано; порядок стабильный
     */
    public static int workArea(World world, int center, int[] out) {
        GridTopology grid = world.map().grid();
        int radius = world.rules().workRadius();
        int count = grid.area(center, radius, out);
        if (radius < 2) {
            return count;
        }
        // Дальний угол — два шага подряд в одну сторону «через угол клетки».
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            if (!grid.touchesAtCorner(d)) {
                continue;
            }
            int near = neighbors[center * directions + d];
            int far = near == GridTopology.NO_TILE ? GridTopology.NO_TILE : neighbors[near * directions + d];
            for (int i = 0; i < count && far != GridTopology.NO_TILE; i++) {
                if (out[i] == far) {
                    System.arraycopy(out, i + 1, out, i, count - i - 1);
                    count--;
                    break;
                }
            }
        }
        return count;
    }

    /** Может ли город обрабатывать клетку: она в его рабочей округе и в территории его владельца, без города. */
    private static boolean canWork(World world, int city, int tile) {
        return world.tileOwner(tile) == world.cityOwner(city)
                && world.cityAt(tile) == World.NONE
                && (world.tileWorker(tile) == World.NONE || world.tileWorker(tile) == city);
    }

    /**
     * Город сам расставляет жителей по клеткам: каждый берёт лучшую из свободных, еда важнее щитов,
     * щиты важнее торговли. Кому клетки не хватило, тот ничего не обрабатывает.
     */
    public static void assignWorkers(World world, int city) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        for (int i = 0; i < count; i++) {
            if (world.tileWorker(area[i]) == city) {
                world.setTileWorker(area[i], World.NONE);
            }
        }
        for (int citizen = 0; citizen < world.cityPopulation(city); citizen++) {
            int best = GridTopology.NO_TILE;
            int bestScore = -1;
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                if (!canWork(world, city, tile) || world.tileWorker(tile) == city) {
                    continue;
                }
                int score = FOOD_WEIGHT * food(world, tile) + SHIELDS_WEIGHT * shields(world, tile)
                        + COMMERCE_WEIGHT * commerce(world, tile);
                if (score > bestScore) {
                    bestScore = score;
                    best = tile;
                }
            }
            if (best == GridTopology.NO_TILE) {
                break;
            }
            world.setTileWorker(best, city);
        }
    }

    /** Сколько жителей города сейчас обрабатывают клетки. */
    public static int workingCitizens(World world, int city) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        int working = 0;
        for (int i = 0; i < count; i++) {
            working += world.tileWorker(area[i]) == city ? 1 : 0;
        }
        return working;
    }

    /**
     * Игрок сам ставит жителя на клетку или снимает его: клетка, которую город обрабатывал,
     * освобождается; свободную клетку занимает незанятый житель, если такой есть.
     *
     * @return изменилось ли что-нибудь: {@code false}, если клетку обрабатывать нельзя или свободных
     *         жителей нет
     */
    public static boolean toggleWorker(World world, int city, int tile) {
        if (world.tileWorker(tile) == city) {
            world.setTileWorker(tile, World.NONE);
            return true;
        }
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        boolean inArea = false;
        for (int i = 0; i < count; i++) {
            inArea |= area[i] == tile;
        }
        if (!inArea || !canWork(world, city, tile)
                || workingCitizens(world, city) >= world.cityPopulation(city)) {
            return false;
        }
        world.setTileWorker(tile, city);
        return true;
    }

    /** Сколько еды нужно накопить городу такого размера, чтобы вырасти на одного жителя. */
    public static int growthFood(World world, int city) {
        GameRules rules = world.rules();
        return switch (sizeLevel(world, city)) {
            case 0 -> rules.growthFoodTown();
            case 1 -> rules.growthFoodCity();
            default -> rules.growthFoodMetropolis();
        };
    }

    /**
     * Конец хода для города: излишек еды копится, и при полном запасе город вырастает на жителя;
     * при нехватке запас тает, а когда он пуст — город теряет жителя (последнего не теряет).
     */
    public static void endTurn(World world, int city) {
        int stock = world.cityFoodStock(city) + cityFoodSurplus(world, city);
        if (stock >= growthFood(world, city)) {
            world.setCityPopulation(city, world.cityPopulation(city) + 1);
            world.setCityFoodStock(city, 0);
            // Новый житель сам встаёт на лучшую свободную клетку; остальных не трогаем.
            placeIdleCitizen(world, city);
        } else if (stock < 0) {
            world.setCityFoodStock(city, 0);
            if (world.cityPopulation(city) > 1) {
                world.setCityPopulation(city, world.cityPopulation(city) - 1);
                assignWorkers(world, city);
            }
        } else {
            world.setCityFoodStock(city, stock);
        }
    }

    /** Ставит одного незанятого жителя на лучшую свободную клетку, если такие есть. */
    private static void placeIdleCitizen(World world, int city) {
        if (workingCitizens(world, city) >= world.cityPopulation(city)) {
            return;
        }
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        int best = GridTopology.NO_TILE;
        int bestScore = -1;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (!canWork(world, city, tile) || world.tileWorker(tile) == city) {
                continue;
            }
            int score = FOOD_WEIGHT * food(world, tile) + SHIELDS_WEIGHT * shields(world, tile)
                    + COMMERCE_WEIGHT * commerce(world, tile);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        if (best != GridTopology.NO_TILE) {
            world.setTileWorker(best, city);
        }
    }

    // ---- Урожай клетки

    /**
     * Тип рельефа, который определяет урожай клетки: покров, если он есть; иначе высота; иначе грунт.
     * Как в Civ3: лес даёт урожай леса, на чём бы ни рос.
     */
    private static TerrainDef yieldTerrain(WorldMap map, int tile) {
        return map.terrainAt(tile);
    }

    /** Насколько центр города крупнее посёлка: 0 — посёлок, 1 — город, 2 — мегаполис. */
    private static int sizeLevel(World world, int city) {
        GameRules rules = world.rules();
        int population = world.cityPopulation(city);
        return population <= rules.townMaxSize() ? 0 : population <= rules.cityMaxSize() ? 1 : 2;
    }

    /** Еда клетки за ход. Под городом — постоянная, рельеф и ресурс не важны. */
    public static int food(World world, int tile) {
        if (world.cityAt(tile) != World.NONE) {
            return world.rules().cityCenterFood();
        }
        WorldMap map = world.map();
        ResourceDef resource = map.resourceAt(tile);
        return yieldTerrain(map, tile).food() + (resource == null ? 0 : resource.food());
    }

    /** Щиты клетки за ход. Под городом рельеф не важен, но ресурс и размер города прибавляют. */
    public static int shields(World world, int tile) {
        WorldMap map = world.map();
        ResourceDef resource = map.resourceAt(tile);
        int bonus = resource == null ? 0 : resource.shields();
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            return world.rules().cityCenterShields() + sizeLevel(world, city) + bonus;
        }
        return yieldTerrain(map, tile).shields() + bonus;
    }

    /** Торговля клетки за ход. Река прибавляет; под столицей — не меньше столичной. */
    public static int commerce(World world, int tile) {
        WorldMap map = world.map();
        GameRules rules = world.rules();
        ResourceDef resource = map.resourceAt(tile);
        int bonus = (resource == null ? 0 : resource.commerce())
                + (map.rivers().borders(tile) ? rules.riverCommerce() : 0);
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            int regular = rules.cityCenterCommerce() + sizeLevel(world, city) + bonus;
            return world.isCapital(city) ? Math.max(regular, rules.capitalCommerce()) : regular;
        }
        return yieldTerrain(map, tile).commerce() + bonus;
    }

    // ---- Урожай города

    /** Еда города за ход: клетка под городом и клетки, которые обрабатывают жители. */
    public static int cityFood(World world, int city) {
        return cityYield(world, city, 0);
    }

    public static int cityShields(World world, int city) {
        return cityYield(world, city, 1);
    }

    public static int cityCommerce(World world, int city) {
        return cityYield(world, city, 2);
    }

    /** Сколько еды за ход остаётся городу после того, как жители поели; отрицательное — голод. */
    public static int cityFoodSurplus(World world, int city) {
        return cityFood(world, city) - world.cityPopulation(city) * world.rules().foodPerCitizen();
    }

    private static int cityYield(World world, int city, int kind) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        int sum = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile == world.cityTile(city) || world.tileWorker(tile) == city) {
                sum += kind == 0 ? food(world, tile) : kind == 1 ? shields(world, tile) : commerce(world, tile);
            }
        }
        return sum;
    }
}
